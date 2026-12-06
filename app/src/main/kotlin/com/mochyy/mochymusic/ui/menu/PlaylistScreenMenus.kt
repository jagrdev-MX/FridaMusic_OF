// PlaylistScreenMenus.kt

package com.mochyy.mochymusic.ui.menu

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.db.entities.PlaylistSong
import com.mochyy.mochymusic.playback.AutoDownloads
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.Material3MenuGroup
import com.mochyy.mochymusic.ui.component.Material3MenuItemData
import com.mochyy.mochymusic.ui.component.SheetActionCard
import com.mochyy.mochymusic.ui.component.SheetActionCardRow
import com.mochyy.mochymusic.ui.component.SheetDownloadCard
import com.mochyy.mochymusic.ui.component.SheetSearchLauncher
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.theme.CircleShape
import kotlinx.coroutines.launch

// the menu behind a playlist screen's more button laid out as in the mock, a search that opens the screen's own song search, download and edit playlist as two cards with re-sync as a third for imported playlists, then play next, sort by, edit order and add to playlist
@Composable
fun LocalPlaylistMenu(
    playlist: Playlist,
    songs: List<PlaylistSong>,
    context: Context,
    downloadState: Int,
    onEdit: () -> Unit,
    onSync: () -> Unit,
    onDelete: () -> Unit,
    onDownload: () -> Unit,
    onQueue: () -> Unit,
    onDismiss: () -> Unit,
    locked: Boolean = true,
    onToggleLock: () -> Unit = {},
    onShowSortDialog: () -> Unit = {},
    onSearch: () -> Unit = {},
    onPlayNext: () -> Unit = {},
    /** Mix It DJ transition customization for this playlist */
    mixItEnabled: Boolean = false,
    mixItCustomCount: Int = 0,
    mixItFallbackLabel: String = "CrossMix",
    onMixIt: (() -> Unit)? = null,
    /** Lets Re-sync open a service's sign-in page; without it, it can only run the ones that need none. */
    navController: NavController? = null,
    // opens the review of songs that are in here more than once
    onRemoveDuplicates: (() -> Unit)? = null,
) {
    val database = LocalDatabase.current
    val isYouTubePlaylist = playlist.playlist.browseId != null
    val imported by remember(database, playlist.id) { database.importedPlaylist(playlist.id) }.collectAsState(initial = null)
    val shareUrl = remember(playlist.playlist.browseId, imported) {
        when {
            !playlist.playlist.browseId.isNullOrBlank() ->
                "https://music.youtube.com/playlist?list=${playlist.playlist.browseId}"
            !imported?.remoteUrl.isNullOrBlank() -> imported?.remoteUrl
            !imported?.remoteId.isNullOrBlank() -> when (imported?.source) {
                "spotify" -> "https://open.spotify.com/playlist/${imported?.remoteId}"
                "tidal" -> "https://tidal.com/browse/playlist/${imported?.remoteId}"
                "deezer" -> "https://www.deezer.com/playlist/${imported?.remoteId}"
                "youtube_music" -> "https://music.youtube.com/playlist?list=${imported?.remoteId}"
                "apple_music" -> imported?.remoteId?.takeIf { it.startsWith("pl.") }?.let { "https://music.apple.com/playlist/$it" }
                else -> null
            }
            else -> null
        }
    }
    val resync = rememberPlaylistResync(playlist.id, playlist.playlist.browseId, navController, onDismiss)
    var showAddToPlaylist by remember { mutableStateOf(false) }
    val topSong = remember(songs) {
        songs.minWithOrNull(compareBy({ it.map.position }, { it.map.id }))?.song
    }

    // adds every song of this playlist to another one, opens over this menu which comes back forward behind it
    AddToPlaylistDialog(
        isVisible = showAddToPlaylist,
        onGetSong = { songs.map { it.song.id } },
        onDismiss = { showAddToPlaylist = false },
        topSongId = topSong?.id,
        topSongArtworkUrl = topSong?.song?.thumbnailUrl,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // the sheet only caps its height so a short screen or a large font scrolls instead of cutting the last options off
            .verticalScroll(rememberScrollState())
            .padding(bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()),
    ) {
        SheetSearchLauncher(
            placeholder = stringResource(R.string.pc_search_playlist_songs),
            onClick = {
                onDismiss()
                onSearch()
            },
        )

        Spacer(Modifier.height(16.dp))

        SheetActionCardRow {
            // The screen's onDownload starts, cancels or removes, whichever fits the state.
            SheetDownloadCard(
                downloadState = downloadState,
                onDownload = {
                    onDownload()
                    onDismiss()
                },
                onRemove = {
                    onDownload()
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
            )
            // Over this menu rather than closing it: Done comes back here.
            SheetActionCard(
                icon = R.drawable.edit,
                title = stringResource(R.string.edit_playlist),
                onClick = onEdit,
                modifier = Modifier.weight(1f),
            )
            resync.title?.let { title ->
                SheetActionCard(
                    icon = R.drawable.sync,
                    title = title,
                    onClick = resync::start,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        AutoDownloadRow(playlist.id)

        Spacer(Modifier.height(10.dp))

        Material3MenuGroup(
            items = listOfNotNull(
                if (onMixIt != null) {
                    val gold = Color(0xFFF5D64B)
                    Material3MenuItemData(
                        title = { Text(stringResource(R.string.mixit_title)) },
                        description = {
                            Text(
                                when {
                                    songs.size < 2 -> stringResource(R.string.mixit_need_two_songs)
                                    mixItEnabled && mixItCustomCount > 0 -> stringResource(R.string.mixit_menu_active_desc, mixItCustomCount)
                                    mixItEnabled -> stringResource(R.string.mixit_menu_active_default_desc, mixItFallbackLabel)
                                    else -> stringResource(R.string.mixit_menu_desc)
                                }
                            )
                        },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_mix_it),
                                contentDescription = null,
                                tint = gold,
                            )
                        },
                        trailingContent = {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (mixItEnabled) gold.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.08f))
                                    .border(1.dp, if (mixItEnabled) gold else gold.copy(alpha = 0.5f), CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = if (mixItEnabled) "ON" else stringResource(R.string.mixit_beta),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = gold,
                                )
                            }
                        },
                        onClick = if (songs.size >= 2) {
                            {
                                onDismiss()
                                onMixIt()
                            }
                        } else null,
                    )
                } else null,
                Material3MenuItemData(
                    title = { Text(stringResource(R.string.play_next)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.playlist_play),
                            contentDescription = null
                        )
                    },
                    onClick = if (songs.isNotEmpty()) {
                        {
                            onPlayNext()
                            onDismiss()
                        }
                    } else null,
                ),
                Material3MenuItemData(
                    title = { Text(stringResource(R.string.menu_sort_by)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.drag_handle),
                            contentDescription = null
                        )
                    },
                    onClick = {
                        onShowSortDialog()
                        onDismiss()
                    },
                ),
                if (playlist.playlist.isEditable) {
                    Material3MenuItemData(
                        title = { Text(stringResource(if (locked) R.string.pc_mode_edit_order else R.string.pc_lock_order)) },
                        icon = {
                            Icon(
                                painter = painterResource(if (locked) R.drawable.lock_open else R.drawable.lock),
                                contentDescription = null
                            )
                        },
                        onClick = {
                            onToggleLock()
                            onDismiss()
                        },
                    )
                } else null,
                Material3MenuItemData(
                    title = { Text(stringResource(R.string.add_to_playlist)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.playlist_add),
                            contentDescription = null
                        )
                    },
                    onClick = if (songs.isNotEmpty()) {
                        { showAddToPlaylist = true }
                    } else null,
                ),
                if (onRemoveDuplicates != null && playlist.playlist.isEditable) {
                    Material3MenuItemData(
                        title = { Text(stringResource(R.string.playlist_menu_duplicates)) },
                        description = { Text(stringResource(R.string.playlist_menu_duplicates_desc)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.content_copy),
                                contentDescription = null
                            )
                        },
                        onClick = if (songs.size >= 2) onRemoveDuplicates else null,
                    )
                } else null,
            )
        )

        Spacer(Modifier.height(12.dp))

        Material3MenuGroup(
            items = buildList {
                if (isYouTubePlaylist) {
                    add(
                        Material3MenuItemData(
                            title = { Text(stringResource(R.string.action_sync)) },
                            description = { Text(stringResource(R.string.sync_playlist_desc)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.sync),
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                onSync()
                                onDismiss()
                            }
                        )
                    )
                }

                add(
                    Material3MenuItemData(
                        title = { Text(stringResource(R.string.add_to_queue)) },
                        description = { Text(stringResource(R.string.add_to_queue_desc)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.queue_music),
                                contentDescription = null
                            )
                        },
                        onClick = {
                            onQueue()
                            onDismiss()
                        }
                    )
                )

                if (shareUrl != null) {
                    add(
                        Material3MenuItemData(
                            title = { Text(stringResource(R.string.copy_link)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.link),
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText(playlist.playlist.name, shareUrl))
                                TopToaster.show(text = context.getString(R.string.link_copied), iconRes = R.drawable.link)
                                onDismiss()
                            }
                        )
                    )
                }

                add(
                    Material3MenuItemData(
                        title = { Text(stringResource(R.string.share)) },
                        description = { Text(stringResource(R.string.share_playlist_desc)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.share),
                                contentDescription = null
                            )
                        },
                        onClick = {
                            val shareText = shareUrl ?: songs.joinToString("\n") { item ->
                                val artists = item.song.artists.joinToString(", ") { it.name }
                                if (artists.isNotBlank()) "${item.song.song.title} — $artists" else item.song.song.title
                            }
                            val sendIntent: Intent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_TEXT, shareText)
                                type = "text/plain"
                            }
                            val shareIntent = Intent.createChooser(sendIntent, null)
                            context.startActivity(shareIntent)
                            onDismiss()
                        }
                    )
                )

                add(
                    Material3MenuItemData(
                        title = { Text(stringResource(R.string.delete)) },
                        description = { Text(stringResource(R.string.delete_playlist_desc)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.delete),
                                contentDescription = null
                            )
                        },
                        onClick = {
                            onDelete()
                            onDismiss()
                        }
                    )
                )
            }
        )
    }
}

@Composable
fun AutoPlaylistMenu(
    downloadState: Int,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    /** opens the list's own song search, as on a playlist's menu */
    onSearch: (() -> Unit)? = null,
    // the list whose new songs can download by themselves (liked songs), or none
    autoDownloadId: String? = null,
) = QueueAndDownloadCards(downloadState, onQueue, onDownload, onDismiss, onSearch, autoDownloadId)

@Composable
fun TopPlaylistMenu(
    downloadState: Int,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) = QueueAndDownloadCards(downloadState, onQueue, onDownload, onDismiss)

@Composable
fun CachePlaylistMenu(
    downloadState: Int,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) = QueueAndDownloadCards(downloadState, onQueue, onDownload, onDismiss)

// the menu of a playlist the app makes for you like auto, top and cache, queueing it up and saving it offline are the two things it offers so both are big cards, and with on search a search for its songs leads
@Composable
private fun QueueAndDownloadCards(
    downloadState: Int,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    onSearch: (() -> Unit)? = null,
    autoDownloadId: String? = null,
) {
    val bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
    if (onSearch != null) {
        SheetSearchLauncher(
            placeholder = stringResource(R.string.pc_search_songs_here),
            onClick = {
                onDismiss()
                onSearch()
            },
        )
        Spacer(Modifier.height(16.dp))
    }
    SheetActionCardRow(
        modifier = Modifier.padding(bottom = if (autoDownloadId != null) 10.dp else bottom),
    ) {
        SheetActionCard(
            icon = R.drawable.queue_music,
            title = stringResource(R.string.add_to_queue),
            onClick = {
                onQueue()
                onDismiss()
            },
            modifier = Modifier.weight(1f),
        )
        // The screen's onDownload starts, cancels or removes, whichever fits the state.
        SheetDownloadCard(
            downloadState = downloadState,
            onDownload = {
                onDownload()
                onDismiss()
            },
            onRemove = {
                onDownload()
                onDismiss()
            },
            modifier = Modifier.weight(1f),
        )
    }
    if (autoDownloadId != null) {
        AutoDownloadRow(autoDownloadId)
        Spacer(Modifier.height(bottom))
    }
}

// "download new songs": songs added to this list from now on download by themselves
@Composable
private fun AutoDownloadRow(playlistId: String) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val enabled = AutoDownloads.rememberEnabled(playlistId)
    val toggle = { scope.launch { AutoDownloads.setEnabled(context, database, playlistId, !enabled) } }
    Material3MenuGroup(
        items = listOf(
            Material3MenuItemData(
                title = { Text(stringResource(R.string.auto_download_new_songs)) },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.download),
                        contentDescription = null,
                    )
                },
                onClick = { toggle() },
                trailingContent = { AppSwitch(checked = enabled, onCheckedChange = { toggle() }) },
            ),
        ),
    )
}
