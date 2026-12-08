// PlayerActionMenu.kt

package com.mochyy.mochymusic.ui.player.menu

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalDownloadUtil
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.CanvasBestQualityKey
import com.mochyy.mochymusic.constants.DisableAiFilterKey
import com.mochyy.mochymusic.constants.KeepScreenOn
import com.mochyy.mochymusic.constants.HidePlayerLyricsKey
import com.mochyy.mochymusic.constants.PlayVideoBackgroundKey
import com.mochyy.mochymusic.constants.VideoQuality
import com.mochyy.mochymusic.constants.VideoQualityKey
import com.mochyy.mochymusic.ui.menu.songedit.SongEditSheet
import com.mochyy.mochymusic.ui.menu.songedit.VideoPickerSheet
import com.mochyy.mochymusic.ui.player.PlayerCanvasPlayback
import com.mochyy.mochymusic.ui.player.hasFoundVideo
import com.mochyy.mochymusic.ui.player.video.TrailingValue
import com.mochyy.mochymusic.ui.player.video.VideoQualitySheet
import com.mochyy.mochymusic.ui.player.video.YouTubeVideoSessions
import com.mochyy.mochymusic.ui.player.video.qualityLabel
import com.mochyy.mochymusic.playback.ExoDownloadService
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.SheetActionCard
import com.mochyy.mochymusic.ui.component.SheetActionCardRow
import com.mochyy.mochymusic.ui.component.SheetDownloadCard
import com.mochyy.mochymusic.ui.component.SheetHeaderGap
import com.mochyy.mochymusic.ui.component.SheetIcon
import com.mochyy.mochymusic.ui.menu.AddToPlaylistDialog
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.ui.screens.devices.rememberDevicesLink
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.flow.flowOf
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.sheetHandleRoom

// fromlyrics is true when the menu was opened from the lyrics page, the lyrics tools only make sense there since offering edit or refetch lyrics from the player has no visible consequence
@Composable
fun PlayerActionMenu(
    onDismiss: () -> Unit,
    onEditPlayer: () -> Unit,
    modifier: Modifier = Modifier,
    fromLyrics: Boolean = false,

    onReveal: ((Float) -> Unit)? = null,
    // turns the player into the full video mode; no row without it
    onFullVideo: (() -> Unit)? = null,
    // opens the equalizer page; no row without it
    onEqualizer: (() -> Unit)? = null,
    // opens a page of the app for a module's row (its own page, a search)
    onOpenRoute: ((String) -> Unit)? = null,
    // opens song details for the playing song
    onSongDetails: (() -> Unit)? = null,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val trackInfo by playerConnection.uiState.trackInfo.collectAsState()
    val context = LocalContext.current
    val density = LocalDensity.current

    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current

    // The song playing right now - what add to playlist, library and download act on.
    val currentMetadata by playerConnection.mediaMetadata.collectAsState()
    val songId = currentMetadata?.id
    val download by remember(downloadUtil, songId) {
        if (songId != null) downloadUtil.getDownload(songId) else flowOf(null)
    }.collectAsState(initial = null)
    val librarySong by remember(database, songId) { database.song(songId) }.collectAsState(initial = null)
    // only a song autoplay picked is ours to stop recommending, a song you chose yourself stays as it is
    val queue by playerConnection.queueSnapshot.collectAsState()
    val isAutoplaySong = queue.items.getOrNull(queue.currentIndex)?.isAutoplay == true
    val (aiFilterOff) = rememberPreference(DisableAiFilterKey, defaultValue = false)

    var showChoosePlaylistDialog by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showAudioDevices by remember { mutableStateOf(false) }
    var showPlaybackSpeed by remember { mutableStateOf(false) }
    var showLyricsEditor by remember { mutableStateOf(false) }
    var showLyricsProvider by remember { mutableStateOf(false) }
    var showLyricsTranslation by remember { mutableStateOf(false) }
    var showLyricsOffset by remember { mutableStateOf(false) }
    var showSkinCustomise by remember { mutableStateOf(false) }
    var showVideoQuality by remember { mutableStateOf(false) }
    var showCanvasQuality by remember { mutableStateOf(false) }
    // the song as it was when the row was tapped, so a skip doesn't swap the sheet's song under you
    var songToEdit by remember { mutableStateOf<com.mochyy.mochymusic.models.MediaMetadata?>(null) }
    var songForVideo by remember { mutableStateOf<com.mochyy.mochymusic.models.MediaMetadata?>(null) }
    val (videoBackgroundOn, setVideoBackgroundOn) = rememberPreference(PlayVideoBackgroundKey, defaultValue = false)
    val (canvasBestQuality, setCanvasBestQuality) = rememberPreference(CanvasBestQualityKey, defaultValue = true)
    val devicesLink = rememberDevicesLink()
    val steered by devicesLink.remote.target.collectAsState()
    val steeredNow by devicesLink.remote.now.collectAsState()

    // only touched by the lyrics section, the flows are collected lazily so a menu opened from the player does no lyrics work at all
    val lyricsMenuViewModel: com.mochyy.mochymusic.viewmodels.LyricsMenuViewModel = hiltViewModel()
    val lyricsMetadata by playerConnection.mediaMetadata.collectAsState()
    val lyricsEntity by playerConnection.currentLyrics.collectAsState(initial = null)

    // shared by this menu and every sheet it opens so they stack, the menu shrinks back and peeks above the sheet on top of it instead of being dimmed under it
    val sheetStack = rememberMenuSheetStack()

    CompositionLocalProvider(LocalMenuSheetStack provides sheetStack) {
    MenuSheetSurface(
        onDismiss = onDismiss,
        modifier = modifier,
        revealProvider = onReveal,
    ) { _ ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = sheetHandleRoom())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 24.dp)
            ) {

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(trackInfo.thumbnailUrl?.resize(240, 240))
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.08f)),
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = trackInfo.title,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = trackInfo.artist.ifBlank { stringResource(R.string.ps_menu_unknown) }.let { artist ->
                                if (trackInfo.album.isNotBlank()) {
                                    stringResource(R.string.ps_menu_by_artist_on_album, artist, trackInfo.album)
                                } else {
                                    stringResource(R.string.ps_menu_by_artist, artist)
                                }
                            },
                            color = Color(0xFFB3B3B3),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(SheetHeaderGap))

                // while steering a desktop, phone or tv, keep the phone's sheet design but show only the items that apply to the steered player
                if (steered != null) {
                    SheetActionCardRow {
                        if (currentMetadata?.id?.startsWith("LOCAL_") != true) SheetDownloadCard(
                            downloadState = download?.state,
                            onDownload = {
                                currentMetadata?.let { metadata ->
                                    database.transaction { insert(metadata) }
                                    val request = DownloadRequest.Builder(metadata.id, metadata.id.toUri())
                                        .setCustomCacheKey(metadata.id)
                                        .setData(metadata.title.toByteArray())
                                        .build()
                                    DownloadService.sendAddDownload(
                                        context, ExoDownloadService::class.java, request, false,
                                    )
                                }
                            },
                            onRemove = {
                                currentMetadata?.let { metadata ->
                                    DownloadService.sendRemoveDownload(
                                        context, ExoDownloadService::class.java, metadata.id, false,
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SheetActionCard(
                            icon = R.drawable.playlist_play,
                            title = stringResource(R.string.play_next),
                            enabled = currentMetadata != null,
                            onClick = {
                                currentMetadata?.let { playerConnection.playNext(it.toMediaItem()) }
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(modifier = Modifier.height(SectionGap))

                    // the steered device's own volume, missing for a device too old to say it
                    val steeredVolume = steeredNow?.volume
                    val steeredName = steered?.name
                    if (steeredVolume != null && steeredName != null) {
                        VolumeCard(
                            icon = R.drawable.volume_up,
                            title = steeredName,
                            value = steeredVolume,
                            onValueChange = { next -> devicesLink.remote.setVolume(next) },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    MenuRow(
                        icon = R.drawable.cast,
                        title = stringResource(R.string.menu_change_output),
                        onClick = { showAudioDevices = true },
                    )

                    Spacer(modifier = Modifier.height(SectionGap))

                    MenuRow(
                        icon = R.drawable.playlist_add,
                        title = stringResource(R.string.add_to_playlist),
                        enabled = currentMetadata != null,
                        onClick = { showChoosePlaylistDialog = true },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MenuRow(
                        icon = R.drawable.share,
                        title = stringResource(R.string.share),
                        enabled = currentMetadata != null,
                        onClick = {
                            currentMetadata?.let { metadata ->
                                onDismiss()
                                com.mochyy.mochymusic.ui.player.share.song.SongShare.open(metadata)
                            }
                        },
                    )
                    val albumId = currentMetadata?.album?.id
                    if (!albumId.isNullOrBlank() && onOpenRoute != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        MenuRow(
                            icon = R.drawable.album,
                            title = stringResource(R.string.view_album),
                            onClick = {
                                onDismiss()
                                onOpenRoute("album/$albumId")
                            },
                        )
                    }
                    val artistId = currentMetadata?.artists?.firstOrNull { !it.id.isNullOrBlank() }?.id
                    if (!artistId.isNullOrBlank() && onOpenRoute != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        MenuRow(
                            icon = R.drawable.artist,
                            title = stringResource(R.string.view_artist),
                            onClick = {
                                onDismiss()
                                onOpenRoute("artist/$artistId")
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(SectionGap))

                    MenuRow(
                        icon = R.drawable.radio,
                        title = stringResource(R.string.start_radio),
                        enabled = currentMetadata != null && currentMetadata?.localUri == null,
                        onClick = {
                            playerConnection.startRadioSeamlessly()
                            onDismiss()
                        },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MenuRow(
                        icon = R.drawable.queue_music,
                        title = stringResource(R.string.add_to_queue),
                        enabled = currentMetadata != null,
                        onClick = {
                            currentMetadata?.let { playerConnection.addToQueue(it.toMediaItem()) }
                            onDismiss()
                        },
                    )

                    Spacer(modifier = Modifier.height(SectionGap))

                    if (onSongDetails != null) {
                        MenuRow(
                            icon = R.drawable.info,
                            title = stringResource(R.string.remote_menu_song_details),
                            enabled = currentMetadata != null,
                            onClick = {
                                onDismiss()
                                onSongDetails()
                            },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    MenuRow(
                        icon = R.drawable.play,
                        title = stringResource(R.string.remote_menu_youtube_video),
                        onClick = { setVideoBackgroundOn(!videoBackgroundOn) },
                        trailing = { AppSwitch(checked = videoBackgroundOn, onCheckedChange = setVideoBackgroundOn) },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MenuRow(
                        icon = R.drawable.star,
                        title = stringResource(R.string.remote_menu_high_quality_covers),
                        onClick = { setCanvasBestQuality(!canvasBestQuality) },
                        trailing = { AppSwitch(checked = canvasBestQuality, onCheckedChange = setCanvasBestQuality) },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SleepTimerRow(onClick = { showSleepTimer = true })
                } else {
                // opened from the lyrics page the lyrics tools are what the menu is for, so they come first and take the two big cards
                if (fromLyrics) {
                    SheetActionCardRow {
                        SheetActionCard(
                            icon = R.drawable.translate,
                            title = stringResource(R.string.menu_ai_translation),
                            // greyed out until the ai translation settings are filled in, an enabled button that silently does nothing is worse than a disabled one that says so
                            enabled = false,
                            onClick = {},
                            modifier = Modifier.weight(1f),
                        )
                        SheetActionCard(
                            icon = R.drawable.edit,
                            title = stringResource(R.string.edit_lyrics),
                            onClick = { showLyricsEditor = true },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // refetch removed since picking a provider already re-fetches and a separate button that re-ran the same query had no visible outcome
                    MenuRow(
                        icon = R.drawable.lyrics,
                        title = stringResource(R.string.video_mode_lyrics_provider),
                        onClick = { showLyricsProvider = true },
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    MenuRow(
                        icon = R.drawable.fast_forward,
                        title = stringResource(R.string.video_mode_lyrics_offset),
                        onClick = { showLyricsOffset = true },
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    MenuRow(
                        icon = R.drawable.translate,
                        title = stringResource(R.string.video_mode_lyrics_translation),
                        onClick = { showLyricsTranslation = true },
                    )

                    Spacer(modifier = Modifier.height(SectionGap))
                }

                // what people open this menu for most, as a two by two grid of big cards
                SheetActionCardRow {
                    // the song keeps playing and everything after it becomes songs like it, as spotify and apple music do; a file on the phone has no station
                    SheetActionCard(
                        icon = R.drawable.radio,
                        title = androidx.compose.ui.res.stringResource(R.string.start_radio),
                        enabled = currentMetadata != null && currentMetadata?.localUri == null,
                        onClick = {
                            playerConnection.startRadioSeamlessly()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    SheetActionCard(
                        icon = R.drawable.playlist_add,
                        title = stringResource(R.string.add_to_playlist),
                        enabled = currentMetadata != null,
                        onClick = { showChoosePlaylistDialog = true },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                SheetActionCardRow {
                    // a song imported from the phone is already a file here; downloading it only looked it up online by name
                    if (currentMetadata?.id?.startsWith("LOCAL_") != true) SheetDownloadCard(
                        downloadState = download?.state,
                        onDownload = {
                            currentMetadata?.let { metadata ->
                                // the song has to be in the database for the download to be listed and played back from there
                                database.transaction { insert(metadata) }
                                val request = DownloadRequest.Builder(metadata.id, metadata.id.toUri())
                                    .setCustomCacheKey(metadata.id)
                                    .setData(metadata.title.toByteArray())
                                    .build()
                                DownloadService.sendAddDownload(
                                    context, ExoDownloadService::class.java, request, false,
                                )
                            }
                        },
                        // Done, or on its way: tapping takes it back out.
                        onRemove = {
                            currentMetadata?.let { metadata ->
                                DownloadService.sendRemoveDownload(
                                    context, ExoDownloadService::class.java, metadata.id, false,
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    // opens the song share over everything: a card, its lyrics, a video with the song, or the link
                    SheetActionCard(
                        icon = R.drawable.share,
                        title = androidx.compose.ui.res.stringResource(R.string.share),
                        enabled = currentMetadata != null,
                        onClick = {
                            currentMetadata?.let { metadata ->
                                onDismiss()
                                com.mochyy.mochymusic.ui.player.share.song.SongShare.open(metadata)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (onFullVideo != null) {
                    Spacer(modifier = Modifier.height(SectionGap))
                    MenuRow(
                        icon = R.drawable.fullscreen,
                        title = androidx.compose.ui.res.stringResource(R.string.video_mode),
                        onClick = {
                            onDismiss()
                            onFullVideo()
                        },
                    )
                }

                var videoRowsShown = onFullVideo != null
                // with videos on, the song's video can be put right: "wrong video?" once one was found, "find video" when none was
                val videoSong = currentMetadata
                if (videoSong != null && (videoBackgroundOn || videoSong.isVideoSong)) {
                    val found = remember(videoSong.id) { hasFoundVideo(videoSong.id, videoSong.isVideoSong) }
                    Spacer(modifier = Modifier.height(if (videoRowsShown) 8.dp else SectionGap))
                    MenuRow(
                        icon = R.drawable.slow_motion_video,
                        title = androidx.compose.ui.res.stringResource(if (found) R.string.video_wrong else R.string.video_find),
                        onClick = { songForVideo = videoSong },
                    )
                    videoRowsShown = true
                }

                // how sharp the cover plays, only while it really plays something: the youtube video over it, or else its animated cover
                val coverVideo = YouTubeVideoSessions.showing?.takeIf { it.hasFrame }
                val canvasSide = PlayerCanvasPlayback.playingSide
                if (coverVideo != null) {
                    val (videoQuality) = rememberEnumPreference(VideoQualityKey, VideoQuality.AUTO)
                    Spacer(modifier = Modifier.height(if (videoRowsShown) 8.dp else SectionGap))
                    MenuRow(
                        icon = R.drawable.tune,
                        title = stringResource(R.string.video_quality),
                        onClick = { showVideoQuality = true },
                        trailing = { TrailingValue(qualityLabel(videoQuality, coverVideo)) },
                    )
                } else if (canvasSide > 0) {
                    val (canvasBest) = rememberPreference(CanvasBestQualityKey, defaultValue = true)
                    Spacer(modifier = Modifier.height(if (videoRowsShown) 8.dp else SectionGap))
                    MenuRow(
                        icon = R.drawable.tune,
                        title = stringResource(R.string.canvas_quality),
                        onClick = { showCanvasQuality = true },
                        trailing = { TrailingValue(canvasQualityLabel(canvasBest, canvasSide)) },
                    )
                }

                Spacer(modifier = Modifier.height(SectionGap))

                DeviceVolumeRow()
                Spacer(modifier = Modifier.height(8.dp))
                MenuRow(
                    icon = R.drawable.cast,
                    title = stringResource(R.string.menu_change_output),
                    onClick = { showAudioDevices = true },
                )
                // a linked tv with mochy open: play there, line it up there, or work it as a remote
                DeviceMenuRows(onDismiss = onDismiss)
                Spacer(modifier = Modifier.height(8.dp))
                SleepTimerRow(onClick = { showSleepTimer = true })
                Spacer(modifier = Modifier.height(8.dp))
                KeepScreenOnRow()
                Spacer(modifier = Modifier.height(8.dp))
                FloatingLyricsRow()
                Spacer(modifier = Modifier.height(8.dp))
                HidePlayerLyricsRow()
                Spacer(modifier = Modifier.height(8.dp))
                MenuRow(
                    icon = R.drawable.speed,
                    title = stringResource(R.string.video_mode_speed),
                    onClick = { showPlaybackSpeed = true },
                )
                if (onEqualizer != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    MenuRow(
                        icon = R.drawable.equalizer,
                        title = androidx.compose.ui.res.stringResource(R.string.player_menu_equalizer),
                        onClick = {
                            onDismiss()
                            onEqualizer()
                        },
                    )
                }

                Spacer(modifier = Modifier.height(SectionGap))

                MenuRow(
                    icon = if (trackInfo.liked) R.drawable.ic_untitled_heart else R.drawable.ic_untitled_heart_unfill,
                    title = if (trackInfo.liked) stringResource(R.string.menu_remove_from_liked) else stringResource(R.string.menu_add_to_liked),
                    onClick = { playerConnection.toggleLike() },
                )
                Spacer(modifier = Modifier.height(8.dp))
                val inLibrary = librarySong?.song?.inLibrary != null
                MenuRow(
                    icon = if (inLibrary) R.drawable.library_add_check else R.drawable.library_add,
                    title = if (inLibrary) stringResource(R.string.remove_from_library) else stringResource(R.string.add_to_library),
                    enabled = currentMetadata != null,
                    onClick = { playerConnection.toggleLibrary() },
                )
                Spacer(modifier = Modifier.height(8.dp))
                MenuRow(
                    icon = R.drawable.edit,
                    title = androidx.compose.ui.res.stringResource(R.string.song_edit_menu),
                    enabled = currentMetadata != null,
                    onClick = { songToEdit = currentMetadata },
                )
                if (isAutoplaySong) {
                    Spacer(modifier = Modifier.height(8.dp))
                    MenuRow(
                        icon = R.drawable.thumb_down,
                        title = androidx.compose.ui.res.stringResource(R.string.not_recommended_menu),
                        onClick = {
                            onDismiss()
                            playerConnection.stopRecommendingCurrent()
                        },
                    )
                }
                // any online song can be called out as ai, its artists then stay out of what youtube picks for you
                if (!aiFilterOff && steered == null && currentMetadata?.id?.startsWith("LOCAL_") == false) {
                    Spacer(modifier = Modifier.height(8.dp))
                    MenuRow(
                        icon = R.drawable.sparks,
                        title = stringResource(R.string.ai_music_menu),
                        onClick = {
                            onDismiss()
                            playerConnection.markCurrentAsAi()
                        },
                    )
                }

                Spacer(modifier = Modifier.height(SectionGap))

                MenuRow(
                    icon = R.drawable.edit,
                    title = stringResource(R.string.menu_edit_player),
                    onClick = {
                        onDismiss()
                        onEditPlayer()
                    },
                )

                ModuleMenuRows(currentMetadata, onDismiss, onOpenRoute, onCustomise = { showSkinCustomise = true })
                }
            }
    }

    // Outside the menu surface, like the sheets below: the picker is a sheet of its own.
    currentMetadata?.let { metadata ->
        AddToPlaylistDialog(
            isVisible = showChoosePlaylistDialog,
            onGetSong = {
                // The playlist stores the song by id; it has to exist in the database first.
                database.transaction { insert(metadata) }
                listOf(metadata.id)
            },
            onDismiss = { showChoosePlaylistDialog = false },
            // A playlist made from here starts with this song, so its cover takes the song's colours.
            topSongId = metadata.id,
            topSongArtworkUrl = metadata.thumbnailUrl,
        )
    }
    if (showSleepTimer) {
        SleepTimerSheet(onDismiss = { showSleepTimer = false })
    }
    if (showAudioDevices) {
        DeviceOutputSheet(onDismiss = { showAudioDevices = false })
    }
    if (showPlaybackSpeed) {
        PlaybackSpeedSheet(onDismiss = { showPlaybackSpeed = false })
    }
    if (showLyricsEditor) {
        LyricsEditorSheet(onDismiss = { showLyricsEditor = false })
    }
    if (showLyricsProvider) {
        LyricsProviderSheet(onDismiss = { showLyricsProvider = false })
    }
    if (showSkinCustomise) {
        SkinCustomiseSheet(onDismiss = { showSkinCustomise = false })
    }
    if (showVideoQuality) {
        VideoQualitySheet(session = YouTubeVideoSessions.showing, onDismiss = { showVideoQuality = false })
    }
    if (showCanvasQuality) {
        CanvasQualitySheet(onDismiss = { showCanvasQuality = false })
    }
    if (showLyricsOffset) {
        LyricsOffsetSheet(onDismiss = { showLyricsOffset = false })
    }
    if (showLyricsTranslation) {
        LyricsTranslationSheet(onDismiss = { showLyricsTranslation = false })
    }
    songToEdit?.let { song ->
        SongEditSheet(metadata = song, onDismiss = { songToEdit = null })
    }
    songForVideo?.let { song ->
        VideoPickerSheet(
            songId = song.id,
            title = song.title,
            artist = song.artists.joinToString { it.name },
            onDismiss = { songForVideo = null },
        )
    }
    }
}

/** Space between the menu's groups of rows. It used to be a line; the sheets don't draw lines any more. */
private val SectionGap = 16.dp

@Composable
internal fun MenuRow(
    icon: Int,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val contentAlpha = if (enabled) 1f else 0.35f
    val rowBg = resolvedSheetRowSurface()
    val rowCorner = resolvedSheetRowCorner()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(rowCorner))
            .background(rowBg)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = RemoteFocus,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        SheetIcon(icon, tint = Color.White.copy(alpha = contentAlpha))
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = title,
            color = Color.White.copy(alpha = contentAlpha),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing?.invoke()
    }
}

/** The phone doesn't sleep while Mochy is open: for following lyrics, or a phone on a car mount. */
@Composable
private fun KeepScreenOnRow() {
    val (keepScreenOn, setKeepScreenOn) = rememberPreference(KeepScreenOn, defaultValue = false)
    MenuRow(
        icon = R.drawable.lock_open,
        title = stringResource(R.string.menu_keep_screen_on),
        onClick = { setKeepScreenOn(!keepScreenOn) },
        trailing = { AppSwitch(checked = keepScreenOn, onCheckedChange = setKeepScreenOn) },
    )
}

// the line being sung floating over other apps once mochy is out of sight
@Composable
private fun FloatingLyricsRow() {
    val (floating, setFloating) = com.mochyy.mochymusic.floating.rememberFloatingLyricsSwitch()
    MenuRow(
        icon = R.drawable.lyrics,
        title = androidx.compose.ui.res.stringResource(R.string.settings_floating_lyrics),
        onClick = { setFloating(!floating) },
        trailing = { AppSwitch(checked = floating, onCheckedChange = setFloating) },
    )
}

@Composable
private fun HidePlayerLyricsRow() {
    val (hidden, setHidden) = rememberPreference(HidePlayerLyricsKey, defaultValue = false)
    MenuRow(
        icon = R.drawable.lyrics,
        title = stringResource(R.string.hide_player_lyrics),
        onClick = { setHidden(!hidden) },
        trailing = { AppSwitch(checked = hidden, onCheckedChange = setHidden) },
    )
}

@Composable
private fun SleepTimerRow(onClick: () -> Unit) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val sleepTimer = playerConnection.service.sleepTimer

    val endsWithSongLabel = stringResource(R.string.ps_menu_ends_with_song)
    var remainingLabel by remember { mutableStateOf("") }
    LaunchedEffect(sleepTimer.triggerTime, sleepTimer.pauseWhenSongEnd, endsWithSongLabel) {
        while (true) {
            remainingLabel = when {
                sleepTimer.pauseWhenSongEnd -> endsWithSongLabel
                sleepTimer.triggerTime > 0L -> {
                    val left = sleepTimer.triggerTime - System.currentTimeMillis()
                    if (left <= 0L) "" else formatRemaining(left)
                }
                else -> ""
            }
            if (remainingLabel.isEmpty() || sleepTimer.pauseWhenSongEnd) break
            kotlinx.coroutines.delay(1000)
        }
    }
    // a paused timer doesn't count down, so it needs no ticking label
    val pausedLabel = if (sleepTimer.isPaused) {
        stringResource(R.string.sleep_timer_paused_left, formatRemaining(sleepTimer.remainingMillisWhenPaused))
    } else null

    MenuRow(
        icon = R.drawable.sleep_timer,
        title = stringResource(R.string.sleep_timer),
        onClick = onClick,
        trailing = {
            val label = pausedLabel ?: when {
                remainingLabel.isEmpty() -> null
                sleepTimer.pauseWhenSongEnd -> remainingLabel
                else -> stringResource(R.string.ps_menu_remaining, remainingLabel)
            }
            if (label != null) {
                Text(
                    text = label,
                    color = Color(0xFF9A9A9A),
                    fontSize = 12.sp,
                )
            }
        },
    )
}

internal fun formatRemaining(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return when {
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m}m ${s}s"
        else -> "${s}s"
    }
}

@Composable
private fun DeviceVolumeRow() {
    val context = LocalContext.current
    val audioManager = remember {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
    }
    val maxVolume = remember {
        audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    var volume by remember {
        mutableStateOf(
            audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / maxVolume
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MenuRowSurface)
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SheetIcon(R.drawable.volume_up)
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = android.os.Build.MODEL ?: stringResource(R.string.ps_device_this_device),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.volume_down),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp),
            )
            LineSlider(
                value = volume,
                onValueChange = { next ->
                    volume = next
                    audioManager.setStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        (next * maxVolume).toInt(),
                        0,
                    )
                },
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.volume_up),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
