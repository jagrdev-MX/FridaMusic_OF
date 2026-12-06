// LocalPlaylistScreen.kt

package com.mochyy.mochymusic.ui.screens.playlist

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEachReversed
import androidx.compose.ui.util.fastSumBy
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AccountNameKey
import com.mochyy.mochymusic.constants.CrossfadeDurationKey
import com.mochyy.mochymusic.constants.CrossmixModeKey
import com.mochyy.mochymusic.constants.DefaultTransitionMode
import com.mochyy.mochymusic.constants.PlaylistEditLockKey
import com.mochyy.mochymusic.constants.PlaylistSongSortDescendingKey
import com.mochyy.mochymusic.constants.PlaylistSongSortType
import com.mochyy.mochymusic.constants.PlaylistSongSortTypeKey
import com.mochyy.mochymusic.constants.PlaylistSortType
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.mixit.MixItFallbackMode
import com.mochyy.mochymusic.ui.mixit.MixItActiveBanner
import com.mochyy.mochymusic.ui.mixit.MixItTransitionConnectorRow
import com.mochyy.mochymusic.ui.mixit.fallbackDisplayLabel
import com.mochyy.mochymusic.ui.mixit.showMixItPlaylistOptions
import com.mochyy.mochymusic.ui.mixit.showMixItTransitionEditor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.mochyy.mochymusic.db.entities.PlaylistEvent
import com.mochyy.mochymusic.extensions.move
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.playback.ExoDownloadService
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.HomeCardHighlight
import com.mochyy.mochymusic.ui.component.BoneColor
import com.mochyy.mochymusic.ui.component.DefaultDialog
import com.mochyy.mochymusic.ui.component.DraggableScrollbar
import com.mochyy.mochymusic.ui.component.EmptyPlaceholder
import com.mochyy.mochymusic.playlistcover.PlaylistCoverStore
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.showEditPlaylistSheet
import com.mochyy.mochymusic.ui.component.SongSwipeBox
import com.mochyy.mochymusic.ui.component.TextFieldDialog
import com.mochyy.mochymusic.ui.component.librarySwipeAction
import com.mochyy.mochymusic.ui.component.queueSwipeAction
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.ui.component.removeFromPlaylistSwipeAction
import com.mochyy.mochymusic.ui.menu.showDuplicateSongsSheet
import com.mochyy.mochymusic.ui.component.detail.CreatorUi
import com.mochyy.mochymusic.ui.component.detail.rememberFeaturedArtists
import com.mochyy.mochymusic.ui.component.detail.FeaturedArtistsRow
import com.mochyy.mochymusic.ui.component.detail.PlaylistDetailScaffold
import com.mochyy.mochymusic.ui.component.detail.PlaylistEndOfLine
import com.mochyy.mochymusic.ui.component.detail.PlaylistHeader
import com.mochyy.mochymusic.ui.component.detail.PlaylistSearchBar
import com.mochyy.mochymusic.ui.component.detail.PlaylistModeBar
import com.mochyy.mochymusic.ui.component.detail.PlaylistSectionTitle
import com.mochyy.mochymusic.ui.component.detail.PlaylistSelectTick
import com.mochyy.mochymusic.ui.component.detail.PlaylistSortControl
import com.mochyy.mochymusic.ui.component.detail.PlaylistTrackBones
import com.mochyy.mochymusic.ui.component.detail.PlaylistTrackRow
import com.mochyy.mochymusic.ui.component.detail.playlistCoverHeight
import com.mochyy.mochymusic.ui.component.rememberRevealSeenState
import com.mochyy.mochymusic.ui.component.revealOnAppear
import com.mochyy.mochymusic.ui.menu.LocalPlaylistMenu
import com.mochyy.mochymusic.ui.menu.SelectionSongMenu
import com.mochyy.mochymusic.ui.menu.SongMenu
import com.mochyy.mochymusic.ui.utils.backToMain
import com.mochyy.mochymusic.utils.makeTimeString
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.LocalPlaylistViewModel
import com.mochyy.mochymusic.backend.CatalogBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.time.LocalDateTime

private val YouTubeChannelRegex = Regex("music\\.youtube\\.com/channel/([A-Za-z0-9_-]+)")

@SuppressLint("RememberReturnType")
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LocalPlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: LocalPlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val downloadUtil = com.mochyy.mochymusic.LocalDownloadUtil.current
    val database = LocalDatabase.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val syncUtils = com.mochyy.mochymusic.LocalSyncUtils.current
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val queueTitle by playerConnection.queueTitle.collectAsState()
    val activePlaylistId by playerConnection.activePlaylistId.collectAsState()

    val playlist by viewModel.playlist.collectAsState()
    val imported by viewModel.imported.collectAsState()
    val songs by viewModel.playlistSongs.collectAsState()
    val transitions by viewModel.transitions.collectAsState()
    val mutableSongs = remember { mutableStateListOf<com.mochyy.mochymusic.db.entities.PlaylistSong>() }
    val playlistLength = remember(songs) { songs.fastSumBy { it.song.song.duration } }
    val (sortType, onSortTypeChange) = rememberEnumPreference(PlaylistSongSortTypeKey, PlaylistSongSortType.CUSTOM)
    val (sortDescending, onSortDescendingChange) = rememberPreference(PlaylistSongSortDescendingKey, true)
    // Date added should start newest-first; the direction control can still switch it to ascending.
    val selectSortType: (PlaylistSongSortType) -> Unit = { selected ->
        onSortTypeChange(selected)
        if (selected == PlaylistSongSortType.CREATE_DATE) onSortDescendingChange(true)
    }
    var locked by rememberPreference(PlaylistEditLockKey, defaultValue = true)
    val (appTransitionMode) = rememberEnumPreference(CrossmixModeKey, defaultValue = DefaultTransitionMode)
    val (manualCrossfadeDuration) = rememberPreference(CrossfadeDurationKey, defaultValue = 5f)
    var showSortDialog by remember { mutableStateOf(false) }
    var isMixItMode by rememberSaveable { mutableStateOf(viewModel.startInMixIt) }
    val (accountName) = rememberPreference(AccountNameKey, "")
    val (profilePicUri) = rememberPreference(ProfilePicUriKey, "")

    val mixItEnabled = playlist?.playlist?.mixItEnabled == true
    val mixItFallback = remember(playlist?.playlist?.mixItFallback) {
        MixItFallbackMode.fromName(playlist?.playlist?.mixItFallback)
    }
    val fallbackLabel = remember(mixItFallback, appTransitionMode, manualCrossfadeDuration) {
        fallbackDisplayLabel(mixItFallback, appTransitionMode, manualCrossfadeDuration.roundToInt())
    }
    val activeCustomCount = remember(songs, transitions) {
        if (songs.size < 2 || transitions.isEmpty()) 0
        else (0 until songs.lastIndex).count { i ->
            transitions.containsKey(songs[i].song.id to songs[i + 1].song.id)
        }
    }

    LaunchedEffect(viewModel.startInMixIt) {
        if (viewModel.startInMixIt) {
            onSortTypeChange(PlaylistSongSortType.CUSTOM)
            viewModel.setMixItEnabled(true)
            playerConnection.notifyMixItChanged(viewModel.playlistId)
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val revealSeen = rememberRevealSeenState()

    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }

    val filteredSongs = remember(songs, query) {
        if (query.text.isEmpty()) {
            songs
        } else {
            songs.filter { song ->
                song.song.song.title.contains(query.text, ignoreCase = true) ||
                    song.song.artists.fastAny { it.name.contains(query.text, ignoreCase = true) }
            }
        }
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearching) {
        if (isSearching) focusRequester.requestFocus()
    }

    var inSelectMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(
        saver = listSaver<MutableList<Int>, Int>(
            save = { it.toList() },
            restore = { it.toMutableStateList() }
        )
    ) { mutableStateListOf() }
    val onExitSelectionMode = {
        inSelectMode = false
        selection.clear()
    }

    val downloadState = rememberSongsDownloadState(remember(songs) { songs.map { it.song.id } })

    val editable: Boolean = playlist?.playlist?.isEditable == true
    // unlocking from the menu turns the rows into drag handles; the bar's tick locks them again
    val isEditingOrder = sortType == PlaylistSongSortType.CUSTOM && !locked && !isSearching && editable && !inSelectMode && !isMixItMode

    fun enterMixItMode() {
        isSearching = false
        query = TextFieldValue()
        inSelectMode = false
        selection.clear()
        locked = true
        onSortTypeChange(PlaylistSongSortType.CUSTOM)
        if (!mixItEnabled) {
            viewModel.setMixItEnabled(true)
            playerConnection.notifyMixItChanged(viewModel.playlistId)
        }
        isMixItMode = true
    }

    if (isSearching) {
        BackHandler {
            isSearching = false
            query = TextFieldValue()
        }
    } else if (inSelectMode) {
        BackHandler(onBack = onExitSelectionMode)
    } else if (isMixItMode) {
        BackHandler { isMixItMode = false }
    } else if (isEditingOrder) {
        BackHandler { locked = true }
    }

    LaunchedEffect(songs) {
        if (selection.isEmpty()) return@LaunchedEffect
        val validIds = HashSet<Int>(songs.size)
        songs.forEach { validIds.add(it.map.id) }
        selection.fastForEachReversed { mapId ->
            if (mapId !in validIds) {
                selection.remove(Integer.valueOf(mapId))
            }
        }
    }

    LaunchedEffect(songs) {
        mutableSongs.apply {
            clear()
            addAll(songs)
        }
    }

    var showRemoveDownloadDialog by remember { mutableStateOf(false) }
    if (showRemoveDownloadDialog) {
        DefaultDialog(
            onDismiss = { showRemoveDownloadDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.remove_download_playlist_confirm, playlist?.playlist?.name.orEmpty()),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(onClick = { showRemoveDownloadDialog = false }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
                TextButton(
                    onClick = {
                        showRemoveDownloadDialog = false
                        if (!editable) {
                            database.transaction {
                                playlist?.id?.let { clearPlaylist(it) }
                            }
                        }
                        songs.forEach { song ->
                            DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, song.song.id, false)
                        }
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }

    var showDeletePlaylistDialog by remember { mutableStateOf(false) }
    if (showDeletePlaylistDialog) {
        DefaultDialog(
            onDismiss = { showDeletePlaylistDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.delete_playlist_confirm, playlist?.playlist?.name.orEmpty()),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            },
            buttons = {
                TextButton(onClick = { showDeletePlaylistDialog = false }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
                TextButton(
                    onClick = {
                        showDeletePlaylistDialog = false
                        playlist?.playlist?.let { entity ->
                            syncUtils.deleteSyncedPlaylist(entity, deleteLocally = true)
                        }
                        navController.popBackStack()
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        )
    }

    // the header is the only item above the songs, and only while not searching
    val headerItems by rememberUpdatedState(if (isSearching) 0 else 1)
    val lazyListState = rememberLazyListState()
    // each new search shows its matches from the first, not from wherever the last one was scrolled (#128)
    LaunchedEffect(query.text) {
        if (isSearching) lazyListState.scrollToItem(0)
    }
    var dragInfo by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val reorderableState = rememberReorderableLazyListState(
        lazyListState = lazyListState,
        scrollThresholdPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()
    ) { from, to ->
        if (to.index >= headerItems && from.index >= headerItems) {
            val currentDragInfo = dragInfo
            dragInfo = if (currentDragInfo == null) {
                (from.index - headerItems) to (to.index - headerItems)
            } else {
                currentDragInfo.first to (to.index - headerItems)
            }
            mutableSongs.move(from.index - headerItems, to.index - headerItems)
        }
    }

    LaunchedEffect(reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) {
            dragInfo?.let { (from, to) ->
                val browseId = viewModel.playlist.value?.playlist?.browseId
                // capture moved song and its new successor from the already-reordered UI list before mutating DB
                val movedSetVideoId = mutableSongs.getOrNull(to)?.map?.setVideoId
                val successorSetVideoId = mutableSongs.getOrNull(to + 1)?.map?.setVideoId
                database.transaction {
                    move(viewModel.playlistId, from, to)
                }
                if (browseId != null && movedSetVideoId != null) {
                    syncUtils.reorderSyncedPlaylist(
                        playlistId = viewModel.playlistId,
                        browseId = browseId,
                        setVideoId = movedSetVideoId,
                        successorSetVideoId = successorSetVideoId,
                    )
                }
                dragInfo = null
            }
        }
    }

    val coverUrl = remember(playlist, songs) {
        playlist?.thumbnails?.firstOrNull()
            ?: songs.firstOrNull { !it.song.song.thumbnailUrl.isNullOrEmpty() }?.song?.song?.thumbnailUrl
    }
    val featuredArtists = rememberFeaturedArtists(songs, { songs.flatMap { it.song.artists } }, id = { it.id }, name = { it.name })
    val creatorAvatar = profilePicUri.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" }
    val uriHandler = LocalUriHandler.current
    // a playlist imported from a service credits whoever made it there, the rest are the user's own
    val creators = remember(imported, accountName, creatorAvatar) {
        val author = imported?.authorName
        when {
            author != null -> listOf(CreatorUi(name = author, avatarUrl = imported?.authorAvatarUrl))
            accountName.isNotBlank() -> listOf(CreatorUi(name = accountName, avatarUrl = creatorAvatar))
            else -> emptyList()
        }
    }
    val onCreatorClick: ((CreatorUi) -> Unit)? = imported?.authorUrl?.let { url ->
        { _: CreatorUi ->
            // a youtube channel opens in the app, anything else on its own site
            val channel = YouTubeChannelRegex.find(url)?.groupValues?.get(1)
            if (channel != null) navController.navigate("artist/$channel") else runCatching { uriHandler.openUri(url) }
        }
    }

    fun play(
        items: List<com.mochyy.mochymusic.db.entities.PlaylistSong>,
        startIndex: Int = 0,
        shuffled: Boolean = false,
    ) {
        val current = playlist ?: return
        playerConnection.playQueue(
            ListQueue(
                title = current.playlist.name,
                items = items.map { it.song.toMediaItem() },
                startIndex = startIndex,
                playlistId = if (shuffled) null else current.id,
                disableShuffle = !shuffled && current.playlist.mixItEnabled,
            )
        )
        database.query { insert(PlaylistEvent(playlistId = current.id, timestamp = LocalDateTime.now())) }
    }

    val openPlaylistMenu: (() -> Unit)? = playlist?.let { currentPlaylist ->
        {
            menuState.show {
                LocalPlaylistMenu(
                    playlist = currentPlaylist,
                    songs = songs,
                    context = context,
                    downloadState = downloadState,
                    // Over the menu, not instead of it: Done comes back to it.
                    onEdit = {
                        val top = songs.minWithOrNull(compareBy({ it.map.position }, { it.map.id }))?.song
                        menuState.showEditPlaylistSheet(
                            playlist = currentPlaylist.playlist,
                            database = database,
                            context = context,
                            topSongId = top?.id,
                            topSongArtworkUrl = top?.song?.thumbnailUrl,
                            syncUtils = syncUtils,
                        )
                    },
                    onSync = {
                        coroutineScope.launch {
                            val synced = viewModel.syncNow()
                            snackbarHostState.showSnackbar(context.getString(if (synced) R.string.playlist_synced else R.string.playlist_sync_failed))
                        }
                    },
                    onDelete = { showDeletePlaylistDialog = true },
                    onDownload = {
                        when (downloadState) {
                            Download.STATE_COMPLETED -> showRemoveDownloadDialog = true
                            Download.STATE_DOWNLOADING -> {
                                // cancel stops what's still on its way, songs that already finished (here or from another playlist) stay downloaded
                                val finished = downloadUtil.downloads.value
                                songs.filterNot { finished[it.song.id]?.state == Download.STATE_COMPLETED }.forEach { song ->
                                    DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, song.song.id, false)
                                }
                            }
                            else -> {
                                // imported files are already on the phone, with nothing online to download
                                songs.filterNot { it.song.song.isLocal }.forEach { song ->
                                    val downloadRequest = DownloadRequest
                                        .Builder(song.song.id, song.song.id.toUri())
                                        .setCustomCacheKey(song.song.id)
                                        .setData(song.song.song.title.toByteArray())
                                        .build()
                                    DownloadService.sendAddDownload(context, ExoDownloadService::class.java, downloadRequest, false)
                                }
                            }
                        }
                    },
                    onQueue = {
                        playerConnection.addToQueue(items = songs.map { it.song.toMediaItem() })
                    },
                    onDismiss = { menuState.dismiss() },
                    locked = locked,
                    onToggleLock = {
                        locked = !locked
                        // dragging only means something in your own order
                        if (!locked) onSortTypeChange(PlaylistSongSortType.CUSTOM)
                    },
                    onShowSortDialog = { showSortDialog = true },
                    onSearch = { isSearching = true },
                    onPlayNext = {
                        playerConnection.playNext(songs.map { it.song.toMediaItem() })
                    },
                    // instead of the menu, so nothing behind the review still holds the songs from before
                    onRemoveDuplicates = {
                        menuState.dismiss()
                        menuState.showDuplicateSongsSheet(currentPlaylist, songs, database, context)
                    },
                    mixItEnabled = mixItEnabled,
                    mixItCustomCount = activeCustomCount,
                    mixItFallbackLabel = fallbackLabel,
                    onMixIt = { enterMixItMode() },
                    navController = navController,
                )
            }
        }
    }

    PlaylistDetailScaffold(
        sharedElementKey = "playlist-${viewModel.playlistId}",
        coverUrl = coverUrl,
        lazyListState = lazyListState,
        onBackClick = { navController.navigateUp() },
        onBackLongClick = { navController.backToMain() },
        contentPadding = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)
            .union(WindowInsets.ime).asPaddingValues(),
        onMoreClick = openPlaylistMenu,
        topBarOverride = if (isSearching) {
            {
                PlaylistSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = stringResource(R.string.search_in_playlist),
                    focusRequester = focusRequester,
                    onClose = {
                        isSearching = false
                        query = TextFieldValue()
                    },
                )
            }
        } else null,
        modeBar = when {
            inSelectMode -> PlaylistModeBar.Select(
                count = selection.size,
                allSelected = selection.size == songs.size && selection.isNotEmpty(),
                onToggleAll = {
                    val selectAll = selection.size != songs.size
                    selection.clear()
                    if (selectAll) selection.addAll(songs.map { it.map.id })
                },
                onMore = {
                    val byMapId = songs.associateBy { it.map.id }
                    val selectedSongs = selection.mapNotNull { byMapId[it]?.song }
                    val selectedMaps = selection.mapNotNull { byMapId[it]?.map }
                    menuState.show {
                        SelectionSongMenu(
                            songSelection = selectedSongs,
                            songPosition = selectedMaps,
                            onDismiss = menuState::dismiss,
                            clearAction = onExitSelectionMode
                        )
                    }
                },
                onClose = onExitSelectionMode,
            )
            isMixItMode -> PlaylistModeBar.MixIt(
                customCount = activeCustomCount,
                onOptions = {
                    menuState.showMixItPlaylistOptions(
                        mixItEnabled = mixItEnabled,
                        currentFallback = mixItFallback,
                        customCount = activeCustomCount,
                        onToggleEnabled = { enabled ->
                            viewModel.setMixItEnabled(enabled)
                            playerConnection.notifyMixItChanged(viewModel.playlistId)
                        },
                        onSelectFallback = { fallback ->
                            viewModel.setMixItFallback(fallback)
                            playerConnection.notifyMixItChanged(viewModel.playlistId)
                        },
                        onClearAll = {
                            viewModel.clearAllTransitions()
                            playerConnection.notifyMixItChanged(viewModel.playlistId)
                        },
                    )
                },
                onDone = { isMixItMode = false },
            )
            isEditingOrder -> PlaylistModeBar.EditOrder(
                onMore = openPlaylistMenu,
                onDone = { locked = true },
            )
            else -> null
        },
        overlay = {
            DraggableScrollbar(
                modifier = Modifier
                    .padding(LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues())
                    .align(Alignment.CenterEnd),
                scrollState = lazyListState,
                headerItems = headerItems
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime))
                    .align(Alignment.BottomCenter),
            )
        },
    ) {
        val currentPlaylist = playlist
        if (currentPlaylist == null) {
            item(key = "loading_header") {
                Spacer(Modifier.height(playlistCoverHeight() * 0.975f))
            }
            item(key = "loading_tracks") {
                PlaylistTrackBones()
            }
            return@PlaylistDetailScaffold
        }

        if (songs.isEmpty() && currentPlaylist.playlist.remoteSongCount == 0) {
            item(key = "empty_placeholder") {
                EmptyPlaceholder(
                    icon = R.drawable.music_note,
                    text = stringResource(R.string.playlist_is_empty),
                    modifier = Modifier.animateItem()
                )
            }
        } else if (!isSearching) {
            item(key = "playlist_header") {
                val isThisQueue = queueTitle == currentPlaylist.playlist.name &&
                    (!mixItEnabled || activePlaylistId == currentPlaylist.id)
                val savedRemote = currentPlaylist.playlist.browseId != null && !currentPlaylist.playlist.isEditable
                Column(modifier = Modifier.fillMaxWidth()) {
                    PlaylistHeader(
                        onSearchClick = { isSearching = true },
                        title = currentPlaylist.playlist.name,
                        creators = creators,
                        onCreatorClick = onCreatorClick,
                        stats = playlistStats(
                            context.resources.getQuantityString(R.plurals.n_song, songs.size, songs.size),
                            playlistLength,
                        ),
                        isPlaying = isThisQueue && isPlaying,
                        onPlayClick = {
                            if (isThisQueue && (!mixItEnabled || queueMatchesPlaylistOrder(playerConnection, songs))) {
                                playerConnection.togglePlayPause()
                            } else {
                                play(songs)
                            }
                        },
                        onShuffleClick = { play(songs.shuffled(), shuffled = true) },
                        isSaved = if (savedRemote) currentPlaylist.playlist.bookmarkedAt != null else null,
                        onSaveClick = {
                            database.query { update(currentPlaylist.playlist.toggleLike()) }
                        },
                        sortControl = {
                            PlaylistSortControl(
                                current = sortType,
                                descending = sortDescending,
                                options = PlaylistSongSortType.entries,
                                label = { stringResource(playlistSortLabel(it)) },
                                onSelect = selectSortType,
                                onToggleDirection = { onSortDescendingChange(!sortDescending) },
                                showDirection = { it != PlaylistSongSortType.CUSTOM },
                            )
                        },
                    )
                    if (mixItEnabled && !isMixItMode && !inSelectMode && songs.size >= 2) {
                        MixItActiveBanner(
                            customCount = activeCustomCount,
                            fallbackLabel = fallbackLabel,
                            onOpenMixIt = { enterMixItMode() },
                        )
                    }
                }
            }
        }

        val displayedSongs = if (isSearching) filteredSongs else mutableSongs
        itemsIndexed(
            items = displayedSongs,
            key = { _, song -> song.map.id },
            contentType = { _, _ -> "track" },
        ) { index, song ->
            ReorderableItem(
                state = reorderableState,
                key = song.map.id,
            ) {
                val currentItem by rememberUpdatedState(song)
                val nextSong = if (isMixItMode && index < displayedSongs.lastIndex) displayedSongs[index + 1] else null
                val cachedBpm by produceState<Int?>(initialValue = null, key1 = song.song.id, key2 = isMixItMode) {
                    value = if (isMixItMode) {
                        withContext(Dispatchers.IO) {
                            playerConnection.cachedTrackBpm(song.song.id)
                        }
                    } else null
                }

                fun deleteFromPlaylist() {
                    val browseId = playlist?.playlist?.browseId
                    database.transaction {
                        move(currentItem.map.playlistId, currentItem.map.position, Int.MAX_VALUE)
                        delete(currentItem.map.copy(position = Int.MAX_VALUE))
                    }
                    if (browseId != null) {
                        syncUtils.removeSongsFromSyncedPlaylist(
                            playlistId = currentItem.map.playlistId,
                            browseId = browseId,
                            songs = listOf(currentItem.map.songId to currentItem.map.setVideoId),
                        )
                    }
                }

                // takes the song out, with a few seconds to put it back exactly where it was
                fun removeWithUndo() {
                    val removed = currentItem
                    deleteFromPlaylist()
                    val targetPlaylist = playlist
                    com.mochyy.mochymusic.ui.component.TopToaster.show(
                        text = context.getString(
                            R.string.playlist_removed_song_from,
                            removed.song.song.title,
                            targetPlaylist?.playlist?.name ?: context.getString(R.string.playlist_fallback_name),
                        ),
                        thumbnail = removed.song.song.thumbnailUrl,
                        iconRes = R.drawable.playlist_add,
                        actionLabel = context.getString(R.string.undo),
                        onAction = {
                            coroutineScope.launch(Dispatchers.IO) {
                                // clear invalidated setVideoId so sync fills the fresh one from YouTube
                                database.withTransaction {
                                    insert(removed.map.copy(position = Int.MAX_VALUE, setVideoId = null))
                                    move(removed.map.playlistId, Int.MAX_VALUE, removed.map.position)
                                }
                                val browseId = targetPlaylist?.playlist?.browseId
                                if (browseId != null) {
                                    com.mochyy.mochymusic.importer.PlaylistAddedHere.add(
                                        context.applicationContext,
                                        removed.map.playlistId,
                                        listOf(removed.map.songId),
                                    )
                                    CatalogBackend.addVideosToPlaylistWithSetVideoIds(browseId, listOf(removed.map.songId))
                                        .onSuccess { pairs ->
                                            com.mochyy.mochymusic.importer.PlaylistAddedHere.confirmAdded(
                                                context.applicationContext,
                                                removed.map.playlistId,
                                                pairs.map { it.first },
                                            )
                                            pairs.firstOrNull { it.first == removed.map.songId }?.second?.let { freshSvid ->
                                                val maps = database.playlistSongs(removed.map.playlistId).first()
                                                    .map { it.map }
                                                maps.firstOrNull { it.songId == removed.map.songId && it.setVideoId == null }?.let { m ->
                                                    database.update(m.copy(setVideoId = freshSvid))
                                                }
                                            }
                                        }
                                }
                            }
                        },
                    )
                }

                val onCheckedChange: (Boolean) -> Unit = {
                    if (it) selection.add(song.map.id) else selection.remove(Integer.valueOf(song.map.id))
                }

                val content: @Composable () -> Unit = {
                    val active = song.song.id == mediaMetadata?.id
                    val baseSubtitle = remember(song.song.artists, song.song.song.duration) {
                        "${song.song.artists.joinToString { it.name }} • ${makeTimeString(song.song.song.duration * 1000L)}"
                    }
                    val bpmSuffix = if (isMixItMode && cachedBpm != null) " • $cachedBpm BPM" else ""
                    PlaylistTrackRow(
                        thumbnailUrl = song.song.song.thumbnailUrl,
                        songId = song.song.id,
                        title = song.song.song.title,
                        subtitle = "$baseSubtitle$bpmSuffix",
                        isActive = active,
                        isPlaying = active && isPlaying,
                        modifier = Modifier.revealOnAppear(
                            key = "track_${song.map.id}",
                            seenState = revealSeen,
                            delayMillis = minOf(index, 8) * 28,
                        ),
                        onClick = {
                            if (inSelectMode) {
                                onCheckedChange(!selection.contains(song.map.id))
                            } else if (isMixItMode && nextSong != null) {
                                // Tapping a track in Mix It mode jumps straight into editing its outgoing transition
                                val existing = transitions[song.song.id to nextSong.song.id]
                                menuState.showMixItTransitionEditor(
                                    playlistId = viewModel.playlistId,
                                    outSong = song.song,
                                    inSong = nextSong.song,
                                    existing = existing,
                                )
                            } else if (
                                song.song.id == mediaMetadata?.id &&
                                (!mixItEnabled || (activePlaylistId == currentPlaylist.id && queueMatchesPlaylistOrder(playerConnection, songs)))
                            ) {
                                playerConnection.togglePlayPause()
                            } else {
                                play(songs, startIndex = songs.indexOfFirst { it.map.id == song.map.id })
                            }
                        },
                        onLongClick = {
                            if (!inSelectMode && !isMixItMode) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                inSelectMode = true
                                onCheckedChange(true)
                            }
                        },
                        onMenuClick = {
                            menuState.show {
                                SongMenu(
                                    originalSong = song.song,
                                    playlistSong = song,
                                    playlistBrowseId = playlist?.playlist?.browseId,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                        selected = inSelectMode && selection.contains(song.map.id),
                        trailing = when {
                            inSelectMode -> {
                                { PlaylistSelectTick(checked = selection.contains(song.map.id)) }
                            }
                            // only the handle while reordering or arranging your Mix It DJ order
                            isEditingOrder || (isMixItMode && editable) -> {
                                {
                                    IconButton(
                                        onClick = { },
                                        modifier = Modifier.draggableHandle(),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.drag_handle),
                                            contentDescription = stringResource(R.string.playlist_drag_to_move),
                                            tint = Color.White.copy(alpha = 0.78f),
                                        )
                                    }
                                }
                            }
                            else -> null
                        },
                    )
                }

                Column(modifier = Modifier.animateItem()) {
                    SongSwipeBox(
                        enabled = !inSelectMode && !isMixItMode,
                        // in your own playlist the library action takes the song out, a saved one you can't edit adds it to your library instead, and settings gesture sets the side
                        library = {
                            if (editable) {
                                removeFromPlaylistSwipeAction { removeWithUndo() }
                            } else {
                                librarySwipeAction(song.song.song)
                            }
                        },
                        queue = { queueSwipeAction { song.song.toMediaItem() } },
                    ) {
                        content()
                    }
                    if (isMixItMode && nextSong != null) {
                        val existing = transitions[song.song.id to nextSong.song.id]
                        MixItTransitionConnectorRow(
                            transition = existing,
                            fallbackLabel = fallbackLabel,
                            onEditClick = {
                                menuState.showMixItTransitionEditor(
                                    playlistId = viewModel.playlistId,
                                    outSong = song.song,
                                    inSong = nextSong.song,
                                    existing = existing,
                                )
                            },
                        )
                    }
                }
            }
        }

        if (!isSearching && editable) {
            item(key = "add_music_row") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(onClick = {
                            menuState.showAddMusicSheet(
                                playlistId = viewModel.playlistId,
                                startInLibrary = songs.isEmpty(),
                            )
                        })
                        .padding(start = 36.dp, end = 24.dp, top = 9.dp, bottom = 9.dp)
                        .animateItem(),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(39.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(BoneColor),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.add),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.add_music),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.padding(horizontal = 11.dp),
                    )
                }
            }
        }

        if (!isSearching && songs.isNotEmpty()) {
            item(key = "end_of_line") {
                PlaylistEndOfLine(songCount = songs.size, totalSeconds = playlistLength)
            }
            if (featuredArtists.isNotEmpty()) {
                item(key = "featured_artists") {
                    FeaturedArtistsRow(
                        artists = featuredArtists,
                        onArtistClick = { navController.navigate("artist/${it.id}") },
                        modifier = Modifier.padding(top = 25.dp),
                    )
                }
            }
        }

        if (!isSearching) {
            item(key = "related_playlists") {
                val allPlaylists by remember(database) { database.playlists(PlaylistSortType.CREATE_DATE, true) }.collectAsState(initial = emptyList())
                val relatedPlaylists = remember(allPlaylists, playlist) {
                    allPlaylists.filter { it.id != playlist?.id }.shuffled().take(5)
                }

                if (relatedPlaylists.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 28.dp)
                    ) {
                        PlaylistSectionTitle(title = stringResource(R.string.playlist_related))
                        Spacer(Modifier.height(9.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 36.dp),
                            horizontalArrangement = Arrangement.spacedBy(15.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(relatedPlaylists, key = { it.id }) { related ->
                                // no clip on the whole card since its rounded corner cut into the song count under the cover, the press shows home's highlight around it instead
                                Column(
                                    modifier = Modifier
                                        .width(137.dp)
                                        .clickable(interactionSource = null, indication = HomeCardHighlight) {
                                            navController.navigate("local_playlist/${related.id}")
                                        }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(BoneColor)
                                    ) {
                                        val thumbUrl = related.playlist.thumbnailUrl ?: related.thumbnails.firstOrNull()
                                        if (thumbUrl != null) {
                                            AsyncImage(
                                                model = thumbUrl.resize(320, 320),
                                                contentDescription = null,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            Icon(
                                                painter = painterResource(R.drawable.music_note),
                                                contentDescription = null,
                                                tint = Color.White.copy(alpha = 0.6f),
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .align(Alignment.Center)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = related.playlist.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White.copy(alpha = 0.92f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = pluralStringResource(R.plurals.n_song, related.songCount, related.songCount),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.5f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(Modifier.height(50.dp))
        }
    }

    if (showSortDialog) {
        AlertDialog(
            onDismissRequest = { showSortDialog = false },
            title = { Text(stringResource(R.string.playlist_sort_order)) },
            text = {
                Column {
                    PlaylistSongSortType.entries.forEach { type ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (sortType != type) selectSortType(type)
                                    showSortDialog = false
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = sortType == type,
                                onClick = {
                                    if (sortType != type) selectSortType(type)
                                    showSortDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(playlistSortLabel(type)) +
                                    if (sortType == type) (if (sortDescending) stringResource(
                                                        R.string.playlist_sort_desc,
                                                    ) else stringResource(R.string.playlist_sort_asc)) else "",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSortDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

private fun queueMatchesPlaylistOrder(
    playerConnection: com.mochyy.mochymusic.playback.PlayerConnection,
    songs: List<com.mochyy.mochymusic.db.entities.PlaylistSong>,
): Boolean {
    val p = playerConnection.player
    if (p.shuffleModeEnabled || p.mediaItemCount < songs.size) return false
    for (i in songs.indices) {
        if (p.getMediaItemAt(i).mediaId != songs[i].song.id) return false
    }
    return true
}

private fun playlistSortLabel(type: PlaylistSongSortType): Int = when (type) {
    PlaylistSongSortType.CUSTOM -> R.string.sort_by_custom
    PlaylistSongSortType.CREATE_DATE -> R.string.sort_by_create_date
    PlaylistSongSortType.NAME -> R.string.sort_by_name
    PlaylistSongSortType.ARTIST -> R.string.sort_by_artist
    PlaylistSongSortType.PLAY_TIME -> R.string.sort_by_play_time
}
