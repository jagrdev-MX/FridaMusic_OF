// OnlineSearchResult.kt

package com.mochyy.mochymusic.ui.screens.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.Dp
import com.mochyy.mochymusic.ui.utils.isWideLayout
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import android.os.Build
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ServiceLinkResolver
import com.mochyy.mochymusic.module.IntegrationAlbum
import com.mochyy.mochymusic.module.IntegrationArtist
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.catalog.SearchFilter.Companion.FILTER_ALBUM
import com.mochyy.mochymusic.module.catalog.SearchFilter.Companion.FILTER_ARTIST
import com.mochyy.mochymusic.module.catalog.SearchFilter.Companion.FILTER_COMMUNITY_PLAYLIST
import com.mochyy.mochymusic.module.catalog.SearchFilter.Companion.FILTER_FEATURED_PLAYLIST
import com.mochyy.mochymusic.module.catalog.SearchFilter.Companion.FILTER_SONG
import com.mochyy.mochymusic.module.catalog.SearchFilter.Companion.FILTER_VIDEO
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PauseSearchHistoryKey
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.db.entities.SearchHistory
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.extensions.togglePlayPause
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.RoundedHighlight
import com.mochyy.mochymusic.ui.component.SongSwipeBox
import com.mochyy.mochymusic.ui.component.librarySwipeAction
import com.mochyy.mochymusic.ui.component.queueSwipeAction
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.ui.menu.YouTubeAlbumMenu
import com.mochyy.mochymusic.ui.menu.YouTubeArtistMenu
import com.mochyy.mochymusic.ui.menu.YouTubePlaylistMenu
import com.mochyy.mochymusic.ui.menu.YouTubeSongMenu
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.OnlineSearchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.mochyy.mochymusic.ui.component.navigateToTab
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.RevealSeenState
import com.mochyy.mochymusic.ui.component.rememberRevealSeenState
import com.mochyy.mochymusic.ui.component.revealOnAppear
import com.jagr.fridamusic.features.voice.VoiceSearchSheet
import com.jagr.fridamusic.features.voice.rememberVoiceSearch

private val SearchCategories = listOf(
    R.string.search_category_all to null,
    R.string.search_category_music to FILTER_SONG,
    R.string.search_category_artist to FILTER_ARTIST,
    R.string.search_category_video to FILTER_VIDEO,
    R.string.search_category_album to FILTER_ALBUM,
    R.string.search_category_playlist to FILTER_COMMUNITY_PLAYLIST,
    R.string.search_category_featured to FILTER_FEATURED_PLAYLIST,
)

private val ServiceSearchCategories = listOf(
    R.string.search_category_all to null,
    R.string.search_category_music to FILTER_SONG,
    R.string.search_category_artist to FILTER_ARTIST,
    R.string.search_category_album to FILTER_ALBUM,
    R.string.search_category_playlist to FILTER_COMMUNITY_PLAYLIST,
)

@Composable
fun OnlineSearchResult(
    navController: NavController,
    viewModel: OnlineSearchViewModel = hiltViewModel(),
    pureBlack: Boolean = false,
) {
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val pauseSearchHistory by rememberPreference(PauseSearchHistoryKey, defaultValue = false)
    val profilePicStr by rememberPreference(ProfilePicUriKey, defaultValue = "")
    val (resultAvatar, openResultProfile) = com.mochyy.mochymusic.ui.screens.profiles.rememberProfilePopupAnchor(
        "search_result", navController, menuState, showEditHome = false,
    )

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val searchFilter by viewModel.filter.collectAsState()
    val activeServiceName = viewModel.activeServiceName
    val catalogAvailable by CatalogBackend.isAvailable.collectAsState()
    val summary = viewModel.summaryPage
    val serviceResult = viewModel.serviceResult
    val activeCategories = if (activeServiceName != null) ServiceSearchCategories else SearchCategories
    val itemsPage by remember(searchFilter) {
        derivedStateOf { searchFilter?.value?.let { viewModel.viewStateMap[it] } }
    }

    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(viewModel.query, TextRange(viewModel.query.length)))
    }

    val listState = rememberLazyListState()
    val revealSeen = rememberRevealSeenState()
    val glassState = remember { GlassState() }
    val collapse = rememberCollapseProgress(listState)
    val progressProvider = remember(collapse) { { collapse.value } }

    val selectedIndex = remember(searchFilter, activeCategories) {
        activeCategories.indexOfFirst { it.second?.value == searchFilter?.value }.coerceAtLeast(0)
    }

    LaunchedEffect(searchFilter) { listState.scrollToItem(0) }

    LaunchedEffect(listState, itemsPage) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= info.totalItemsCount - 4
        }.collect { nearEnd ->
            if (nearEnd && itemsPage?.continuation != null) viewModel.loadMore()
        }
    }

    BackHandler { navController.navigateUp() }

    val submit: (String) -> Unit = remember(navController, pauseSearchHistory) {
        { raw ->
            val text = raw.trim()
            if (text.isNotEmpty() && text != viewModel.query) {
                focusManager.clearFocus()
                navController.navigate(searchRoute(text)) {
                    popUpTo(searchRoute(viewModel.query)) {
                        inclusive = true
                    }
                }
                if (!pauseSearchHistory) {
                    coroutineScope.launch(Dispatchers.IO) {
                        database.query { insert(SearchHistory(query = text)) }
                    }
                }
            }
        }
    }
    var showVoiceSheet by remember { mutableStateOf(false) }
    val voice = rememberVoiceSearch { spoken ->
        query = TextFieldValue(spoken, TextRange(spoken.length))
        showVoiceSheet = false
        submit(spoken)
    }

    val recentContext = androidx.compose.ui.platform.LocalContext.current
    val onItemClick: (CatalogItem) -> Unit = { item ->
        // kept for the search page's recent searches
        RecentSearches.add(recentContext, item)
        when (item) {
            is SongItem -> {
                if (item.id == mediaMetadata?.id) {
                    playerConnection.player.togglePlayPause()
                } else {
                    playerConnection.playQueue(YouTubeQueue.radio(item.toMediaMetadata()))
                }
            }

            is AlbumItem -> navController.navigate("album/${item.id}")
            is ArtistItem -> navController.navigate("artist/${item.id}")
            is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
        }
    }

    val onItemLongClick: (CatalogItem) -> Unit = { item ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            when (item) {
                is SongItem -> YouTubeSongMenu(item, navController, menuState::dismiss)
                is AlbumItem -> YouTubeAlbumMenu(item, navController, menuState::dismiss)
                is ArtistItem -> YouTubeArtistMenu(item, menuState::dismiss)
                is PlaylistItem -> YouTubePlaylistMenu(
                    playlist = item,
                    coroutineScope = coroutineScope,
                    onDismiss = menuState::dismiss,
                )
            }
        }
    }

    val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    // on its side the field is in the pane at the left (SearchSidePane): only the kinds of result sit over the list
    val landscape = com.mochyy.mochymusic.ui.utils.isLandscapeLayout()
    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()

    val top = remember(summary, viewModel.query) {
        summary?.let { pickTopResult(it.summaries.flatMap { section -> section.items }, viewModel.query) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SearchColors.page(pureBlack))
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                // recorded while scrolling too, so the bar's blur never drops out mid-scroll
                .glassRoot(glassState, isActive = { progressProvider() > 0.01f })
        ) {
            // wide screens show the results two to a row, so the rows aren't mostly empty space
            val columns = if (maxWidth >= 600.dp) 2 else 1
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = if (landscape) statusTop + SearchTopClearance + 34.dp + 18.dp else searchTopBarHeight(withTitle = true, extra = 46.dp),
                    bottom = bottomInset + 24.dp,
                ),
            ) {
                if (activeServiceName != null) {
                    val result = serviceResult
                    if (viewModel.serviceSearching && result == null) {
                        item(key = "service_loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(220.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                SearchLoadingDots()
                            }
                        }
                    } else if (viewModel.serviceError) {
                        item(key = "service_error") { SearchResultsRetry(viewModel::retry) }
                    } else if (result == null || (result.tracks.isEmpty() && result.artists.isEmpty() && result.albums.isEmpty() && result.playlists.isEmpty())) {
                        item(key = "service_empty") {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(220.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.search_no_results),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                    color = SearchColors.Secondary,
                                )
                            }
                        }
                    } else {
                        val showTracks = searchFilter == null || searchFilter == FILTER_SONG
                        val showArtists = searchFilter == null || searchFilter == FILTER_ARTIST
                        val showAlbums = searchFilter == null || searchFilter == FILTER_ALBUM
                        val showPlaylists = searchFilter == null || searchFilter == FILTER_COMMUNITY_PLAYLIST

                        // Native Top Result card on "All" tab
                        if (searchFilter == null) {
                            val topTrack = result.tracks.firstOrNull()
                            val topArtist = result.artists.firstOrNull()?.takeIf {
                                it.name.equals(viewModel.query.trim(), ignoreCase = true)
                            }
                            if (topArtist != null) {
                                item(key = "svc_top_header") {
                                    SearchSectionHeader(title = stringResource(R.string.search_top_results), ruleAbove = false)
                                }
                                item(key = "svc_top_card") {
                                    ServiceTopResultCard(
                                        title = topArtist.name,
                                        subtitle = listOfNotNull("Artist", topArtist.genres.firstOrNull(), activeServiceName).joinToString(" · "),
                                        artworkUrl = topArtist.artworkUrl,
                                        circle = true,
                                        onClick = { viewModel.startArtistRadio(topArtist, playerConnection) },
                                        onSecondaryAction = { submit(topArtist.name) },
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                }
                            } else if (topTrack != null) {
                                item(key = "svc_top_header") {
                                    SearchSectionHeader(title = stringResource(R.string.search_top_results), ruleAbove = false)
                                }
                                item(key = "svc_top_card") {
                                    ServiceTopResultCard(
                                        title = topTrack.title,
                                        subtitle = listOfNotNull(topTrack.artist.takeIf { it.isNotBlank() }, activeServiceName).joinToString(" · "),
                                        artworkUrl = topTrack.artworkUrl,
                                        circle = false,
                                        onClick = { viewModel.playServiceTrack(topTrack, playerConnection) },
                                        onSecondaryAction = { viewModel.startServiceRadio(topTrack, playerConnection) },
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                }
                            }
                        }

                        var renderedAny = searchFilter == null && (result.tracks.isNotEmpty() || result.artists.isNotEmpty())
                        if (showTracks && result.tracks.isNotEmpty()) {
                            val tracksToShow = if (searchFilter == null) result.tracks.take(10) else result.tracks
                            item(key = "svc_tracks_header") {
                                SearchSectionHeader(
                                    title = stringResource(R.string.search_category_music),
                                    ruleAbove = renderedAny,
                                )
                            }
                            renderedAny = true
                            items(
                                items = tracksToShow,
                                key = { t -> "svc_track_${t.id ?: "${t.title}_${t.artist}"}" },
                            ) { track ->
                                ServiceSearchTrackRow(
                                    track = track,
                                    busy = viewModel.serviceBusyTrackKey == viewModel.trackKey(track),
                                    onPlay = { viewModel.playServiceTrack(track, playerConnection) },
                                    onRadio = { viewModel.startServiceRadio(track, playerConnection) },
                                    onCopyLink = {
                                        val url = track.shareUrl ?: return@ServiceSearchTrackRow
                                        if (ServiceLinkResolver.copyToClipboard(recentContext, track.title, url)) {
                                            TopToaster.show(
                                                recentContext.getString(R.string.song_share_service_link_copied, activeServiceName),
                                                thumbnail = track.artworkUrl,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                        if (showArtists && result.artists.isNotEmpty()) {
                            val artistsToShow = if (searchFilter == null) result.artists.take(6) else result.artists
                            item(key = "svc_artists_header") {
                                SearchSectionHeader(title = stringResource(R.string.search_category_artist), ruleAbove = renderedAny)
                            }
                            renderedAny = true
                            items(
                                items = artistsToShow,
                                key = { a -> "svc_artist_${a.id}" },
                            ) { artist ->
                                ServiceSearchMetaRow(
                                    title = artist.name,
                                    subtitle = artist.genres.take(2).joinToString(" · ").ifBlank { activeServiceName },
                                    artworkUrl = artist.artworkUrl,
                                    circle = true,
                                    shareUrl = artist.shareUrl,
                                    onClick = { submit(artist.name) },
                                    onRadio = { viewModel.startArtistRadio(artist, playerConnection) },
                                    onCopyLink = { url ->
                                        if (ServiceLinkResolver.copyToClipboard(recentContext, artist.name, url)) {
                                            TopToaster.show(
                                                recentContext.getString(R.string.song_share_service_link_copied, activeServiceName),
                                                thumbnail = artist.artworkUrl,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                        if (showAlbums && result.albums.isNotEmpty()) {
                            val albumsToShow = if (searchFilter == null) result.albums.take(6) else result.albums
                            item(key = "svc_albums_header") {
                                SearchSectionHeader(title = stringResource(R.string.search_category_album), ruleAbove = renderedAny)
                            }
                            renderedAny = true
                            items(
                                items = albumsToShow,
                                key = { a -> "svc_album_${a.id}" },
                            ) { album ->
                                ServiceSearchMetaRow(
                                    title = album.name,
                                    subtitle = listOfNotNull(album.artist.takeIf { it.isNotBlank() }, album.releaseYear).joinToString(" · "),
                                    artworkUrl = album.artworkUrl,
                                    circle = false,
                                    shareUrl = album.shareUrl,
                                    onClick = { submit("${album.name} ${album.artist}".trim()) },
                                    onCopyLink = { url ->
                                        if (ServiceLinkResolver.copyToClipboard(recentContext, album.name, url)) {
                                            TopToaster.show(
                                                recentContext.getString(R.string.song_share_service_link_copied, activeServiceName),
                                                thumbnail = album.artworkUrl,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                        if (showPlaylists && result.playlists.isNotEmpty()) {
                            val playlistsToShow = if (searchFilter == null) result.playlists.take(6) else result.playlists
                            item(key = "svc_playlists_header") {
                                SearchSectionHeader(title = stringResource(R.string.search_category_playlist), ruleAbove = renderedAny)
                            }
                            items(
                                items = playlistsToShow,
                                key = { p -> "svc_playlist_${p.id}" },
                            ) { playlist ->
                                ServiceSearchMetaRow(
                                    title = playlist.name,
                                    subtitle = listOfNotNull(playlist.ownerName, playlist.trackCount?.let { "$it tracks" }).joinToString(" · "),
                                    artworkUrl = playlist.artworkUrl,
                                    circle = false,
                                    shareUrl = playlist.shareUrl,
                                    onClick = {
                                        playlist.shareUrl?.let { url ->
                                            if (ServiceLinkResolver.copyToClipboard(recentContext, playlist.name, url)) {
                                                TopToaster.show(
                                                    recentContext.getString(R.string.song_share_service_link_copied, activeServiceName),
                                                    thumbnail = playlist.artworkUrl,
                                                )
                                            }
                                        }
                                    },
                                    onCopyLink = { url ->
                                        if (ServiceLinkResolver.copyToClipboard(recentContext, playlist.name, url)) {
                                            TopToaster.show(
                                                recentContext.getString(R.string.song_share_service_link_copied, activeServiceName),
                                                thumbnail = playlist.artworkUrl,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                } else if (!catalogAvailable) {
                    item(key = "byos_online_search_notice") {
                        com.mochyy.mochymusic.ui.screens.ByosOfflineBanner(
                            onOpenModules = {
                                navController.navigate(com.mochyy.mochymusic.ui.screens.settings.modules.ModulesRoute)
                            },
                            modifier = Modifier.padding(horizontal = SearchHorizontalPadding, vertical = 16.dp),
                        )
                    }
                } else if (searchFilter == null) {

                    val page = summary
                    if (page == null) {
                        item(key = "loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(220.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (viewModel.summaryError) SearchResultsRetry(viewModel::retry)
                                else SearchLoadingDots()
                            }
                        }
                    } else {
                        if (page.summaries.all { it.items.isEmpty() }) {
                            item(key = "summary_empty") {
                                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                                    Text(stringResource(R.string.search_no_results), color = SearchColors.Secondary)
                                }
                            }
                        }
                        if (top != null) {
                            item(key = "top_header") {
                                Box(Modifier.revealOnAppear("top_header_${viewModel.query}", revealSeen)) {
                                    SearchSectionHeader(title = stringResource(R.string.search_top_results), ruleAbove = false)
                                }
                            }
                            item(key = "top_card") {
                                val active = mediaMetadata?.id == top.id
                                Box(Modifier.revealOnAppear("top_card_${viewModel.query}", revealSeen)) { TopResultCard(
                                    item = top,
                                    isActive = active,
                                    isPlaying = active && isPlaying,
                                    onClick = { onItemClick(top) },
                                    onLongClick = { onItemLongClick(top) },
                                ) }
                                Spacer(modifier = Modifier.height(22.dp))
                            }
                        }

                        var renderedSection = false
                        page.summaries.forEachIndexed { index, section ->
                            val rows = section.items.filter { it.id != top?.id }
                            if (rows.isNotEmpty()) {
                                // a row's own rule already closes the previous section
                                val ruleAbove = !renderedSection
                                renderedSection = true
                                item(key = "summary_header_${index}_${section.title}") {
                                    Box(Modifier.revealOnAppear("summary_header_${viewModel.query}_$index", revealSeen)) { SearchSectionHeader(
                                        title = if (index == 0) stringResource(R.string.search_exact_matches) else section.title,
                                        ruleAbove = ruleAbove,
                                    ) }
                                }
                                val chunked = rows.chunked(columns)
                                items(
                                    items = chunked,
                                    key = { chunk -> "c${columns}_summary_${index}_${chunk.first().id}" },
                                    contentType = { "resultRow" },
                                ) { rowItems ->
                                    ResultArrivingRow("summary_${viewModel.query}_${index}_${rowItems.first().id}", revealSeen) { ResultRowChunk(
                                        items = rowItems,
                                        columns = columns,
                                        mediaMetadataId = mediaMetadata?.id,
                                        onItemClick = onItemClick,
                                        onItemLongClick = onItemLongClick,
                                    ) }
                                }
                                item(key = "summary_gap_$index") {
                                    Spacer(modifier = Modifier.height(18.dp))
                                }
                            }
                        }
                    }
                } else {
                    val page = itemsPage
                    if (page == null) {
                        item(key = "filter_loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(220.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (searchFilter?.value?.let { viewModel.filterErrors[it] } == true) SearchResultsRetry(viewModel::retry)
                                else SearchLoadingDots()
                            }
                        }
                    } else if (page.items.isEmpty()) {
                        item(key = "filter_empty") {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(220.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.search_no_results),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                    color = SearchColors.Secondary,
                                )
                            }
                        }
                    } else {
                        val chunked = page.items.chunked(columns)
                        items(
                            items = chunked,
                            key = { chunk -> "c${columns}_${chunk.first().id}" },
                            contentType = { "resultRow" },
                        ) { rowItems ->
                            ResultArrivingRow("filter_${viewModel.query}_${searchFilter?.value}_${rowItems.first().id}", revealSeen) { ResultRowChunk(
                                items = rowItems,
                                columns = columns,
                                mediaMetadataId = mediaMetadata?.id,
                                onItemClick = onItemClick,
                                onItemLongClick = onItemLongClick,
                            ) }
                        }
                    }
                }
            }
        }

        if (landscape) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to SearchColors.page(pureBlack),
                            0.7f to SearchColors.page(pureBlack).copy(alpha = 0.9f),
                            1f to Color.Transparent,
                        )
                    )
                    .padding(top = statusTop + SearchTopClearance - 4.dp, bottom = 14.dp),
            ) {
                SearchCategoryRow(
                    categories = activeCategories.map { stringResource(it.first) },
                    selectedIndex = selectedIndex,
                    onSelect = { index -> viewModel.filter.value = activeCategories[index].second },
                )
            }
        } else SearchGlassTopBar(
            glassState = glassState,
            progressProvider = progressProvider,
            pureBlack = pureBlack,
            title = stringResource(R.string.search),
            trailing = {
                SearchAvatar(imageUrl = profilePicStr.ifBlank { null }, onClick = openResultProfile, modifier = resultAvatar)
            },
            below = {
                SearchCategoryRow(
                    categories = activeCategories.map { stringResource(it.first) },
                    selectedIndex = selectedIndex,
                    onSelect = { index -> viewModel.filter.value = activeCategories[index].second },
                )
            },
        ) {
            SearchField(
                value = query,
                onValueChange = { query = it },
                onSearch = submit,
                placeholder = if (activeServiceName != null) {
                    stringResource(R.string.search_service_placeholder, activeServiceName)
                } else {
                    stringResource(R.string.search_placeholder_tracks_albums)
                },
                leading = {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = null,
                        tint = SearchColors.Secondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = RemoteFocus,
                            ) { navController.navigateUp() },
                    )
                },
                trailing = {
                    IconButton(onClick = {
                        keyboardController?.hide()
                        showVoiceSheet = true
                        voice.start()
                    }, modifier = Modifier.size(40.dp)) {
                        Icon(painterResource(R.drawable.mic), stringResource(R.string.voice_search), Modifier.size(20.dp))
                    }
                },
            )
        }
        if (showVoiceSheet) VoiceSearchSheet(voice) {
            voice.cancel()
            showVoiceSheet = false
        }
    }
}

@Composable
private fun LazyItemScope.ResultArrivingRow(key: String, seen: RevealSeenState, content: @Composable () -> Unit) {
    Box(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
        .revealOnAppear(key, seen, cascade = true)) { content() }
}

@Composable
private fun SearchResultsRetry(onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.search_suggestions_error), color = SearchColors.Secondary)
        Text(
            stringResource(R.string.retry),
            modifier = Modifier.clickable(onClick = onRetry).padding(12.dp),
            color = SearchColors.Primary,
        )
    }
}

// youtube's own first pick, unless another result matches the typed words clearly better; taking the first song anywhere showed songs nobody searched for
private fun pickTopResult(items: List<CatalogItem>, query: String): CatalogItem? {
    if (items.isEmpty()) return null
    val words = searchWords(query)
    if (words.isEmpty()) return items.first()
    val typed = words.joinToString(" ")

    items.filterIsInstance<ArtistItem>()
        .firstOrNull { searchWords(it.title).joinToString(" ") == typed }
        ?.let { return it }

    // the highest score wins, and on a tie the one youtube put first
    var best: CatalogItem? = null
    var bestScore = 0
    items.forEach { item ->
        val score = matchScore(item, words, typed)
        if (score > bestScore) {
            best = item
            bestScore = score
        }
    }
    return best ?: items.first()
}

// how well an item's title and credits cover the typed words: all of them beats some, the exact title beats both, and a music video gives way to the song
private fun matchScore(item: CatalogItem, words: List<String>, typed: String): Int {
    val title = searchWords(item.title)
    val credits = when (item) {
        is SongItem -> item.artists.flatMap { searchWords(it.name) }
        is AlbumItem -> item.artists.orEmpty().flatMap { searchWords(it.name) }
        is PlaylistItem -> item.author?.name?.let(::searchWords).orEmpty()
        else -> emptyList()
    }
    val known = (title + credits).toHashSet()
    val found = words.count { it in known }
    if (found == 0) return 0
    var score = found * 100 / words.size
    if (title.joinToString(" ") == typed) score += 100 else if (found == words.size) score += 40
    if (item is SongItem && item.isVideoSong) score -= 5
    return score.coerceAtLeast(1)
}

// lowercase words without accents, so "Beyoncé" and "beyonce" match
private fun searchWords(text: String): List<String> =
    AccentMarks.replace(java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD), "")
        .split(WordBreaks)
        .filter { it.isNotEmpty() }

private val AccentMarks = Regex("\\p{M}+")
private val WordBreaks = Regex("[^\\p{L}\\p{N}]+")

@Composable
private fun TopResultCard(
    item: CatalogItem,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val kind = when (item) {
        is SongItem -> if (item.isVideoSong) stringResource(R.string.item_kind_video) else stringResource(R.string.item_kind_song)
        is AlbumItem -> stringResource(R.string.item_kind_album)
        is ArtistItem -> stringResource(R.string.item_kind_artist)
        is PlaylistItem -> stringResource(R.string.item_kind_playlist)
    }
    val detail = when (item) {
        is SongItem -> listOfNotNull(
            kind,
            item.artists.joinToString { it.name }.takeIf { it.isNotBlank() }?.let { stringResource(R.string.search_by_artist, it) },
            item.duration?.let { formatDuration(it) },
        ).joinToString("  •  ")

        is AlbumItem -> listOfNotNull(
            kind,
            item.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.search_by_artist, it) },
            item.year?.toString(),
        ).joinToString("  •  ")

        is ArtistItem -> kind
        is PlaylistItem -> listOfNotNull(kind, item.author?.name?.let { stringResource(R.string.search_by_artist, it) }, item.songCountText)
            .joinToString("  •  ")
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SearchHorizontalPadding)
            .clip(RoundedCornerShape(16.dp))
            .background(SearchColors.Tile)
            .searchCardBorder(16.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {

        if (item.thumbnail != null) {
            AsyncImage(
                model = item.thumbnail?.resize(256, 256),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = 0.55f
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            renderEffect = com.mochyy.mochymusic.ui.component.BlurEffectCache.get(
                                70f,
                                android.graphics.Shader.TileMode.CLAMP
                            )
                        }
                    },
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.35f),
                            0.55f to Color.Black.copy(alpha = 0.62f),
                            1f to Color.Black.copy(alpha = 0.88f),
                        )
                    )
            )
        }

        Column(modifier = Modifier.padding(16.dp)) {
        SearchArtwork(
            url = item.thumbnail,
            size = 108.dp,
            circle = item is ArtistItem,
            corner = 8.dp,
            sharedElementKey = com.mochyy.mochymusic.ui.component.coverTransitionKey(item),
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = SearchColors.Primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = SearchColors.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (item !is ArtistItem) {
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(onClick = onClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(
                            if (isActive && isPlaying) R.drawable.ic_untitled_pause else R.drawable.play
                        ),
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ResultRowChunk(
    items: List<CatalogItem>,
    columns: Int,
    mediaMetadataId: String?,
    onItemClick: (CatalogItem) -> Unit,
    onItemLongClick: (CatalogItem) -> Unit,
) {
    if (columns > 1) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SearchHorizontalPadding - 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items.forEach { item ->
                ResultRow(
                    item = item,
                    isActive = mediaMetadataId == item.id,
                    onClick = { onItemClick(item) },
                    onLongClick = { onItemLongClick(item) },
                    onMenu = { onItemLongClick(item) },
                    horizontalPadding = 8.dp,
                    modifier = Modifier.weight(1f),
                )
            }
            repeat(columns - items.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    } else {
        val item = items.first()
        ResultRow(
            item = item,
            isActive = mediaMetadataId == item.id,
            onClick = { onItemClick(item) },
            onLongClick = { onItemLongClick(item) },
            onMenu = { onItemLongClick(item) },
        )
    }
}

// no play state here: rows only tint the active title, so a play or pause leaves every row alone
@Composable
private fun ResultRow(
    item: CatalogItem,
    isActive: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = SearchHorizontalPadding,
) {
    val albumLabel = stringResource(R.string.item_kind_album)
    val artistLabel = stringResource(R.string.item_kind_artist)
    val playlistLabel = stringResource(R.string.item_kind_playlist)
    val subtitle = when (item) {
        is SongItem -> listOfNotNull(
            item.artists.joinToString { it.name }.takeIf { it.isNotBlank() },
            item.duration?.let { formatDuration(it) },
        ).joinToString("  •  ")

        is AlbumItem -> listOfNotNull(
            albumLabel,
            item.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() },
        ).joinToString("  •  ")

        is ArtistItem -> artistLabel
        is PlaylistItem -> listOfNotNull(playlistLabel, item.author?.name).joinToString("  •  ")
    }

    val row: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = null,
                    indication = ResultRowHighlight,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
                .padding(horizontal = horizontalPadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchArtwork(
                url = item.thumbnail,
                size = 46.dp,
                circle = item is ArtistItem,
                sharedElementKey = com.mochyy.mochymusic.ui.component.coverTransitionKey(item),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),

                    color = if (isActive) Color(0xFF7FD1FF) else SearchColors.Primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = SearchColors.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            SearchOverflowDots(onClick = onMenu)
        }
    }

    Column(modifier = modifier) {
        // songs slide to queue or save to the library; Settings > Gesture sets which side does which
        if (item is SongItem) {
            SongSwipeBox(
                library = { librarySwipeAction(item) },
                queue = { queueSwipeAction { item.toMediaItem() } },
            ) {
                row()
            }
        } else {
            row()
        }
        SearchRule(horizontalPadding = horizontalPadding)
    }
}

// pressing a result lights a pill from one side of the screen to the other
private val ResultRowHighlight = RoundedHighlight(cornerRadius = 100.dp, spillX = (-10).dp)

private fun formatDuration(seconds: Int): String {
    val minutes = seconds / 60
    val remainder = seconds % 60
    return "$minutes:${remainder.toString().padStart(2, '0')}"
}

@Composable
private fun ServiceTopResultCard(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    circle: Boolean,
    onClick: () -> Unit,
    onSecondaryAction: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SearchHorizontalPadding)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = RemoteFocus,
                onClick = onClick,
            )
            .padding(14.dp),
    ) {
        AsyncImage(
            model = artworkUrl?.resize(240, 240),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(64.dp)
                .clip(if (circle) CircleShape else RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = SearchColors.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = RemoteFocus,
                    onClick = onSecondaryAction,
                ),
        ) {
            Icon(
                painter = painterResource(R.drawable.radio),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ServiceSearchTrackRow(
    track: IntegrationTrack,
    busy: Boolean,
    onPlay: () -> Unit,
    onRadio: () -> Unit,
    onCopyLink: () -> Unit,
) {
    val subtitle = buildString {
        append(track.artist)
        track.durationMs?.takeIf { it > 0 }?.let { ms ->
            if (isNotEmpty()) append(" · ")
            append(formatDuration((ms / 1000L).toInt()))
        }
    }
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    enabled = !busy,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ResultRowHighlight,
                    onClick = onPlay,
                )
                .padding(horizontal = SearchHorizontalPadding, vertical = 8.dp),
        ) {
            AsyncImage(
                model = track.artworkUrl?.resize(144, 144),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    color = if (busy) Color.White.copy(alpha = 0.55f) else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = SearchColors.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (track.id != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = !busy,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = RemoteFocus,
                            onClick = onRadio,
                        ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.radio),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (track.shareUrl != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = RemoteFocus,
                            onClick = onCopyLink,
                        ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.link),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        SearchRule(horizontalPadding = SearchHorizontalPadding)
    }
}

@Composable
private fun ServiceSearchMetaRow(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    circle: Boolean,
    shareUrl: String?,
    onClick: () -> Unit,
    onRadio: (() -> Unit)? = null,
    onCopyLink: (String) -> Unit,
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ResultRowHighlight,
                    onClick = onClick,
                )
                .padding(horizontal = SearchHorizontalPadding, vertical = 8.dp),
        ) {
            AsyncImage(
                model = artworkUrl?.resize(144, 144),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(if (circle) CircleShape else RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = SearchColors.Secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onRadio != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = RemoteFocus,
                            onClick = onRadio,
                        ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.radio),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (shareUrl != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = RemoteFocus,
                            onClick = { onCopyLink(shareUrl) },
                        ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.link),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        SearchRule(horizontalPadding = SearchHorizontalPadding)
    }
}
