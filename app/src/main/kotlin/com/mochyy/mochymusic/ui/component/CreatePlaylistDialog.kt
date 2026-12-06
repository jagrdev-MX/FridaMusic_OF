// CreatePlaylistDialog.kt

package com.mochyy.mochymusic.ui.component

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalSyncUtils
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.InnerTubeCookieKey
import com.mochyy.mochymusic.constants.YtSyncNewPlaylistsKey
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.extensions.isSyncEnabled
import com.mochyy.mochymusic.module.catalog.parseCookieString
import com.mochyy.mochymusic.playlistcover.CoverChoice
import com.mochyy.mochymusic.playlistcover.PlaylistCoverStyle
import com.mochyy.mochymusic.playlistcover.PlaylistCovers
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime

// creating a playlist as a sheet like the create playlist mock, a carousel of generated covers or a picture of the user's own then the title and description, the name is kept for the old dialog this replaces and it's shown through the popup system, and the top song is the one the playlist is made for so the covers take their colours from its artwork and without one they take a colour of their own
@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    initialTextFieldValue: String? = null,
    allowSyncing: Boolean = true,
    onPlaylistCreated: ((String) -> Unit)? = null,
    topSongId: String? = null,
    topSongArtworkUrl: String? = null,
) {
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val context = LocalContext.current
    val appContext = context.applicationContext

    val innerTubeCookie by rememberPreference(InnerTubeCookieKey, "")
    val isSignedIn = remember(innerTubeCookie) {
        val parsed = runCatching { parseCookieString(innerTubeCookie) }.getOrDefault(emptyMap())
        "SAPISID" in parsed || "__Secure-3PAPISID" in parsed
    }
    val syncNewPlaylists by rememberPreference(YtSyncNewPlaylistsKey, false)

    // Decided up front so the cover's file, its seeded colours and the playlist all agree on it.
    val playlistId = remember { PlaylistEntity.generatePlaylistId() }
    val form = remember { PlaylistFormState(initialTextFieldValue.orEmpty(), "") }
    LaunchedEffect(allowSyncing, syncNewPlaylists, isSignedIn) {
        form.sync = allowSyncing && syncNewPlaylists && isSignedIn
    }

    // the sheet's content is composed later by the popup host from lambdas made here, so what can change after that is read through these
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnCreated by rememberUpdatedState(onPlaylistCreated)
    val signedIn by rememberUpdatedState(isSignedIn)

    DisposableEffect(menuState) {
        var closed = false
        // Set by the show() below, before anything here can run: the sheet is composed afterwards.
        var sheet: PopupSheetHandle? = null
        sheet = menuState.showWithHandle(
            buttonBar = {
                val scope = rememberCoroutineScope()
                val toastContext = LocalContext.current
                SheetPillButton(
                    text = stringResource(if (form.busy) R.string.pc_creating else R.string.pc_create_playlist),
                    enabled = form.name.isNotBlank() && !form.busy,
                    onClick = {
                        form.busy = true
                        // Nothing may close the sheet under the work below.
                        sheet?.setLocked(true)
                        scope.launch(Dispatchers.IO) {
                            try {
                                val name = form.name.trim()
                                val browseId = when {
                                    form.sync && signedIn ->
                                        // a failed YouTube create still leaves the user a local playlist
                                        runCatching { CatalogBackend.createPlaylist(name) }.getOrNull()
                                    form.sync -> {
                                        Timber.tag("CreatePlaylistDialog").w("Not signed in")
                                        form.busy = false
                                        sheet?.setLocked(false)
                                        return@launch
                                    }
                                    else -> null
                                }

                                val choice = form.choice ?: CoverChoice.Generated(PlaylistCoverStyle.GRADIENT_TOP)
                                val cover = PlaylistCovers.create(
                                    context = appContext,
                                    playlistId = playlistId,
                                    title = name,
                                    choice = choice,
                                    topSongId = topSongId,
                                    artworkUrl = topSongArtworkUrl,
                                )

                                val playlist = PlaylistEntity(
                                    id = playlistId,
                                    name = name,
                                    browseId = browseId,
                                    bookmarkedAt = LocalDateTime.now(),
                                    isEditable = true,
                                    thumbnailUrl = cover,
                                    description = form.description.trim().ifBlank { null },
                                )
                                database.query { insert(playlist) }
                                // if syncing was requested but offline/YouTube failed, queue it so the next sync creates & mirrors it automatically
                                if (form.sync && signedIn && browseId == null) {
                                    syncUtils.queuePlaylistCreate(playlistId, name)
                                }

                                withContext(Dispatchers.Main) {
                                    currentOnCreated?.invoke(playlistId)
                                    sheet?.dismiss()
                                    TopToaster.show(toastContext.getString(R.string.pc_playlist_created), thumbnail = cover, iconRes = R.drawable.playlist_add)
                                }
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.tag("CreatePlaylistDialog").e(e, "Creating the playlist failed")
                                form.busy = false
                                sheet?.setLocked(false)
                            }
                        }
                    },
                )
            },
            onClosed = {
                closed = true
                currentOnDismiss()
            },
        ) {
            PlaylistFormContent(
                form = form,
                seed = playlistId,
                artworkUrl = topSongArtworkUrl,
                startPage = 0,
                existingImage = null,
                keepAllowed = false,
                extra = if (allowSyncing) {
                    {
                        val ctx = LocalContext.current
                        SheetOptionRow(
                            title = stringResource(R.string.sync_playlist),
                            subtitle = stringResource(R.string.allows_for_sync_witch_youtube),
                            leading = { SheetIcon(R.drawable.sync) },
                            trailing = {
                                AppSwitch(
                                    checked = form.sync,
                                    onCheckedChange = null,
                                )
                            },
                            onClick = {
                                if (form.sync) {
                                    // switching off is always allowed
                                    form.sync = false
                                } else if (!signedIn) {
                                    Toast.makeText(ctx, ctx.getString(R.string.not_logged_in_youtube), Toast.LENGTH_SHORT).show()
                                } else if (!ctx.isSyncEnabled()) {
                                    Toast.makeText(ctx, ctx.getString(R.string.sync_disabled), Toast.LENGTH_SHORT).show()
                                } else {
                                    form.sync = true
                                }
                            },
                        )
                    }
                } else {
                    null
                },
            )
        }
        // The caller took the dialog away with the sheet still up: take the sheet away with it.
        onDispose { if (!closed) sheet?.dismiss() }
    }
}
