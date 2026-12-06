// EditPlaylistSheet.kt

package com.mochyy.mochymusic.ui.component

import android.content.Context
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.importer.PendingYouTubePlaylists
import com.mochyy.mochymusic.importer.ServiceSyncEngine
import com.mochyy.mochymusic.playlistcover.CoverChoice
import com.mochyy.mochymusic.playlistcover.PlaylistCoverStore
import com.mochyy.mochymusic.playlistcover.PlaylistCoverStyle
import com.mochyy.mochymusic.playlistcover.PlaylistCovers
import com.mochyy.mochymusic.utils.SyncUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime

// pushes the edit playlist sheet with the same carousel, title and description as creating one filled in from the playlist and done to save, called from inside the playlist menu so it opens over it and the menu comes back forward behind it, the cover is only touched if the user touched the carousel except that a generated one is redrawn when the title changed since the title is part of the picture
fun PopupSheetState.showEditPlaylistSheet(
    playlist: PlaylistEntity,
    database: MusicDatabase,
    context: Context,
    topSongId: String?,
    topSongArtworkUrl: String?,
    syncUtils: SyncUtils? = null,
) {
    val appContext = context.applicationContext
    var sheet: PopupSheetHandle? = null
    val form = PlaylistFormState(playlist.name, playlist.description.orEmpty())

    // which card the carousel opens on, the style this cover was drawn in or the picture card for one of the user's own pictures, and anything else like a song collage or youtube's image has no card
    val styles = PlaylistCoverStyle.entries
    val generated = PlaylistCoverStore.parse(playlist.thumbnailUrl)
    val ownImage = playlist.thumbnailUrl.takeIf { generated == null && PlaylistCoverStore.isManaged(it) }
    val startPage = when {
        generated != null -> styles.indexOf(generated.style)
        ownImage != null -> styles.size
        else -> 0
    }

    sheet = showWithHandle(
        buttonBar = {
            val scope = rememberCoroutineScope()
            SheetPillButton(
                text = stringResource(if (form.busy) R.string.pc_saving else R.string.done),
                enabled = form.name.isNotBlank() && !form.busy,
                onClick = {
                    form.busy = true
                    // Nothing may close the sheet under the work below.
                    sheet?.setLocked(true)
                    scope.launch(Dispatchers.IO) {
                        try {
                            // the playlist as it is now: a cover redrawn while the sheet was open would otherwise be pointed back at a file that's gone
                            val current = database.playlistEntity(playlist.id) ?: playlist
                            val currentGenerated = PlaylistCoverStore.parse(current.thumbnailUrl)
                            val name = form.name.trim()
                            val titleChanged = name != current.name
                            var thumbnail = current.thumbnailUrl

                            val choice = form.choice
                            val redraw = when {
                                choice != null -> choice
                                currentGenerated != null && titleChanged -> CoverChoice.Generated(currentGenerated.style)
                                else -> null
                            }
                            if (redraw != null) {
                                PlaylistCovers.create(
                                    context = appContext,
                                    playlistId = playlist.id,
                                    title = name,
                                    choice = redraw,
                                    topSongId = topSongId,
                                    artworkUrl = topSongArtworkUrl,
                                )?.let { thumbnail = it }
                            }

                            val saved = current.copy(
                                name = name,
                                description = form.description.trim().ifBlank { null },
                                thumbnailUrl = thumbnail,
                                lastUpdateTime = LocalDateTime.now(),
                            )
                            database.update(saved)
                            if (thumbnail != current.thumbnailUrl) {
                                PlaylistCoverStore.deleteStale(appContext, playlist.id, thumbnail)
                            }
                            if (titleChanged) {
                                val bid = current.browseId
                                if (bid != null && current.isEditable) {
                                    if (syncUtils != null) {
                                        syncUtils.renameSyncedPlaylist(current.id, bid, current.isEditable, name)
                                    } else {
                                        PendingYouTubePlaylists.addRename(appContext, current.id, bid, name)
                                        if (CatalogBackend.renamePlaylist(bid, name).isSuccess) {
                                            PendingYouTubePlaylists.confirmRename(appContext, bid)
                                            PendingYouTubePlaylists.invalidateFingerprint(appContext, bid)
                                        }
                                    }
                                } else {
                                    ServiceSyncEngine.from(appContext)?.pushPlaylistRenameIfLinked(current.id, name)
                                }
                            }

                            withContext(Dispatchers.Main) { sheet?.dismiss() }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Timber.tag("EditPlaylistSheet").e(e, "Saving the playlist failed")
                            form.busy = false
                            sheet?.setLocked(false)
                        }
                    }
                },
            )
        },
    ) {
        PlaylistFormContent(
            form = form,
            seed = playlist.id,
            artworkUrl = topSongArtworkUrl,
            startPage = startPage,
            existingImage = ownImage,
            keepAllowed = true,
        )
    }
}
