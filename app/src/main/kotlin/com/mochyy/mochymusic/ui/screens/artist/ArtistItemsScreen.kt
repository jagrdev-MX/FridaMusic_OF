// ArtistItemsScreen.kt

package com.mochyy.mochymusic.ui.screens.artist

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource


import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.HomeCardHighlight
import com.mochyy.mochymusic.ui.component.HomeVideoCard
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.SongSwipeBox
import com.mochyy.mochymusic.ui.component.containerTransformSource
import com.mochyy.mochymusic.ui.component.detail.CreatorUi
import com.mochyy.mochymusic.ui.component.detail.PlaylistDetailScaffold
import com.mochyy.mochymusic.ui.component.detail.PlaylistEndOfLine
import com.mochyy.mochymusic.ui.component.detail.PlaylistHeader
import com.mochyy.mochymusic.ui.component.detail.PlaylistInset
import com.mochyy.mochymusic.ui.component.detail.PlaylistStatsStyle
import com.mochyy.mochymusic.ui.component.detail.PlaylistTrackBones
import com.mochyy.mochymusic.ui.component.detail.PlaylistTrackRow
import com.mochyy.mochymusic.ui.component.detail.playlistCoverHeight
import com.mochyy.mochymusic.ui.component.librarySwipeAction
import com.mochyy.mochymusic.ui.component.queueSwipeAction
import com.mochyy.mochymusic.ui.component.rememberRevealSeenState
import com.mochyy.mochymusic.ui.component.revealOnAppear
import com.mochyy.mochymusic.ui.menu.YouTubeAlbumMenu
import com.mochyy.mochymusic.ui.menu.YouTubeArtistMenu
import com.mochyy.mochymusic.ui.menu.YouTubePlaylistMenu
import com.mochyy.mochymusic.ui.menu.YouTubeSongMenu
import com.mochyy.mochymusic.ui.screens.library.LibraryIndexRail
import com.mochyy.mochymusic.ui.screens.library.indexLandingUnderBar
import com.mochyy.mochymusic.ui.screens.library.indexSections
import com.mochyy.mochymusic.ui.screens.library.rememberIndexGlide
import com.mochyy.mochymusic.ui.utils.backToMain
import com.mochyy.mochymusic.utils.ArtistVideos
import com.mochyy.mochymusic.utils.makeTimeString
import com.mochyy.mochymusic.viewmodels.ArtistItemsViewModel
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.module.catalog.CatalogItem

/** what a shelf's page holds, read off its items: YouTube's titles are in the account's language */
private enum class ItemsKind(val labelRes: Int, val countRes: Int) {
    Songs(R.string.supplemental_kind_songs, R.string.supplemental_count_songs),
    Albums(R.string.supplemental_kind_albums, R.string.supplemental_count_albums),
    Videos(R.string.supplemental_kind_videos, R.string.supplemental_count_videos),
    Playlists(R.string.supplemental_kind_playlists, R.string.supplemental_count_playlists),
    Artists(R.string.supplemental_kind_artists, R.string.supplemental_count_artists),
}

private fun kindOf(items: List<CatalogItem>): ItemsKind? {
    val first = items.firstOrNull() ?: return null
    return when (first) {
        is SongItem -> {
            val songs = items.filterIsInstance<SongItem>()
            if (songs.count { it.album != null } * 2 >= songs.size) ItemsKind.Songs else ItemsKind.Videos
        }
        is AlbumItem -> ItemsKind.Albums
        is PlaylistItem -> ItemsKind.Playlists
        is ArtistItem -> ItemsKind.Artists
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ArtistItemsScreen(
    navController: NavController,
    @Suppress("UNUSED_PARAMETER") scrollBehavior: TopAppBarScrollBehavior,
    viewModel: ArtistItemsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val queueTitle by playerConnection.queueTitle.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    val pageTitle by viewModel.title.collectAsState()
    val itemsPage by viewModel.itemsPage.collectAsState()
    val loadFailed by viewModel.loadFailed.collectAsState()
    val items = remember(itemsPage) { itemsPage?.items.orEmpty().distinctBy { it.id } }
    val kind = remember(items) { kindOf(items) }

    val (bannerName, bannerUrl) = rememberArtistBanner(viewModel.artistId)
    val artistName = bannerName.orEmpty()
    // the videos page wears a video's own frame instead of the artist's banner
    val coverUrl = if (kind == ItemsKind.Videos) {
        items.firstOrNull()?.id?.let { "https://i.ytimg.com/vi/$it/hq720.jpg" }
    } else {
        bannerUrl
    }

    // "Albums" -> "twenty one pilots albums"; a page titled with the artist's own name says what it holds
    val heading = when {
        kind == ItemsKind.Songs -> if (artistName.isNotBlank()) stringResource(R.string.supplemental_artist_top_songs, artistName) else pageTitle
        artistName.isBlank() -> pageTitle
        pageTitle.isBlank() || pageTitle.equals(artistName, ignoreCase = true) -> stringResource(R.string.supplemental_artist_category, artistName, kind?.let { stringResource(it.labelRes) }.orEmpty())
        else -> stringResource(R.string.supplemental_artist_category, artistName, pageTitle.replaceFirstChar { it.lowercase() })
    }

    var isGrid by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val gridMode = isGrid ?: (kind == ItemsKind.Albums || kind == ItemsKind.Playlists || kind == ItemsKind.Artists)

    val lazyListState = rememberLazyListState()
    val glide = rememberIndexGlide(lazyListState, landing = indexLandingUnderBar())
    val revealSeen = rememberRevealSeenState()
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp

    LaunchedEffect(lazyListState) {
        snapshotFlow { lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading_more" } }
            .collect { if (it) viewModel.loadMore() }
    }

    val songs = remember(items) { items.filterIsInstance<SongItem>() }
    val isThisQueue = heading.isNotBlank() && queueTitle == heading

    fun playSongs(start: SongItem? = null, shuffled: Boolean = false) {
        if (songs.isEmpty()) return
        val list = if (shuffled) songs.shuffled() else songs
        playerConnection.playQueue(
            ListQueue(
                title = heading,
                items = list.map { it.toMediaItem() },
                startIndex = start?.let { list.indexOf(it).coerceAtLeast(0) } ?: 0,
            )
        )
    }

    fun showMenu(item: CatalogItem) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            when (item) {
                is SongItem -> YouTubeSongMenu(song = item, navController = navController, onDismiss = menuState::dismiss)
                is AlbumItem -> YouTubeAlbumMenu(albumItem = item, navController = navController, onDismiss = menuState::dismiss)
                is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss)
                is PlaylistItem -> YouTubePlaylistMenu(
                    playlist = item,
                    coroutineScope = coroutineScope,
                    onDismiss = menuState::dismiss,
                    onImportedPlaylist = { navController.navigate("local_playlist/$it") },
                )
            }
        }
    }

    fun open(item: CatalogItem) {
        when (item) {
            is SongItem -> if (item.id == mediaMetadata?.id) {
                playerConnection.togglePlayPause()
            } else if (kind == ItemsKind.Songs) {
                playSongs(start = item)
            } else {
                playerConnection.playQueue(YouTubeQueue(item.endpoint ?: WatchEndpoint(videoId = item.id), item.toMediaMetadata()))
            }
            is AlbumItem -> navController.navigate("album/${item.id}")
            is ArtistItem -> navController.navigate("artist/${item.id}")
            is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
        }
    }

    // the A-Z list: rows in index order, and where each letter starts for the rail
    val indexed = remember(items, gridMode, kind) {
        if (!gridMode && (kind == ItemsKind.Albums || kind == ItemsKind.Playlists)) indexSections(items) { it.title } else null
    }
    val rows = remember(indexed, items) { indexed?.flatMap { it.second } ?: items }
    val sectionStarts = remember(indexed) {
        buildMap {
            var position = 0
            indexed?.forEach { (section, entries) ->
                // +1 for the header item above the rows
                put(section.key, position + 1)
                position += entries.size
            }
        }
    }

    PlaylistDetailScaffold(
        sharedElementKey = null,
        coverUrl = coverUrl,
        lazyListState = lazyListState,
        onBackClick = { navController.navigateUp() },
        onBackLongClick = { navController.backToMain() },
        contentPadding = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).asPaddingValues(),
        overlay = {
            if (indexed != null && rows.size >= 12) {
                LibraryIndexRail(
                    sections = indexed.map { it.first },
                    onSectionSelected = { key ->
                        sectionStarts[key]?.let(glide::glideTo)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
    ) {
        if (itemsPage == null) {
            item(key = "loading_header") {
                Spacer(Modifier.height(playlistCoverHeight() * 0.975f))
            }
            item(key = "loading_rows") {
                if (loadFailed) ItemsRetry(onRetry = viewModel::retry) else PlaylistTrackBones()
            }
            return@PlaylistDetailScaffold
        }

        item(key = "header", contentType = "header") {
            if (kind == ItemsKind.Songs) {
                PlaylistHeader(
                    title = heading,
                    creators = listOfNotNull(
                        artistName.takeIf { it.isNotBlank() }?.let {
                            CreatorUi(name = it, avatarUrl = viewModel.artistId?.let { id -> com.mochyy.mochymusic.utils.ArtistPageCache.header(id)?.avatarUrl }, artistId = viewModel.artistId)
                        }
                    ),
                    stats = pluralStringResource(R.plurals.supplemental_song_count, songs.size, songs.size),
                    isPlaying = isThisQueue && isPlaying,
                    onPlayClick = { if (isThisQueue) playerConnection.togglePlayPause() else playSongs() },
                    onShuffleClick = { playSongs(shuffled = true) },
                    onCreatorClick = { creator -> creator.artistId?.let { navController.navigate("artist/$it") } },
                )
            } else {
                ArtistSubpageHeader(
                    title = heading,
                    subtitle = kind?.let { stringResource(it.countRes, "${items.size}${if (itemsPage?.continuation != null) "+" else ""}") } ?: items.size.toString(),
                    // the artists' page is a grid of faces only
                    isGrid = if (kind == ItemsKind.Artists) null else gridMode,
                    onGridChange = { isGrid = it },
                )
            }
        }

        when {
            kind == ItemsKind.Songs -> itemsIndexed(rows, key = { _, it -> it.id }, contentType = { _, _ -> "track" }) { position, item ->
                val song = item as SongItem
                SongSwipeBox(
                    modifier = Modifier.animateItem(),
                    library = { librarySwipeAction(song) },
                    queue = { queueSwipeAction { song.toMediaItem() } },
                ) {
                    val active = song.id == mediaMetadata?.id
                    PlaylistTrackRow(
                        thumbnailUrl = song.thumbnail,
                        songId = song.id,
                        title = song.title,
                        subtitle = listOfNotNull(
                            song.album?.name ?: song.artists.joinToString { it.name },
                            song.duration?.let { makeTimeString(it * 1000L) },
                        ).joinToString(" • "),
                        isActive = active,
                        isPlaying = active && isPlaying,
                        modifier = Modifier.revealOnAppear(key = "song_${song.id}", seenState = revealSeen, delayMillis = minOf(position, 8) * 28),
                        onClick = { open(song) },
                        onLongClick = { showMenu(song) },
                        onMenuClick = { showMenu(song) },
                    )
                }
            }

            kind == ItemsKind.Videos && !gridMode -> items(rows, key = { it.id }, contentType = { "video_card" }) { item ->
                val video = item as SongItem
                val tidy = remember(video.id, artistName) { ArtistVideos.homeVideo(video, artistName) }
                val active = video.id == mediaMetadata?.id
                HomeVideoCard(
                    title = tidy.title,
                    subtitle = listOfNotNull(
                        tidy.subtitle.ifBlank { null },
                        video.duration?.let { makeTimeString(it * 1000L) },
                    ).joinToString(" · "),
                    videoId = video.id,
                    fallbackThumbnailUrl = video.thumbnail,
                    width = screenWidth - PlaylistInset * 2,
                    isActive = active,
                    isPlaying = active && isPlaying,
                    modifier = Modifier
                        .padding(horizontal = PlaylistInset, vertical = 7.dp)
                        .animateItem()
                        .revealOnAppear(key = "video_${video.id}", seenState = revealSeen)
                        .combinedClickable(
                            interactionSource = null,
                            indication = HomeCardHighlight,
                            onClick = { open(video) },
                            onLongClick = { showMenu(video) },
                        ),
                )
            }

            gridMode -> items(rows.chunked(2), key = { pair -> pair.joinToString("|") { it.id } }, contentType = { "grid_row" }) { pair ->
                SubpageGridRow(
                    items = pair,
                    modifier = Modifier
                        .padding(vertical = 6.dp)
                        .animateItem()
                        .revealOnAppear(key = "grid_${pair.first().id}", seenState = revealSeen),
                ) { item ->
                    when (item) {
                        is SongItem -> {
                            val tidy = remember(item.id, artistName) { ArtistVideos.homeVideo(item, artistName) }
                            val active = item.id == mediaMetadata?.id
                            SubpageVideoCell(
                                title = tidy.title,
                                subtitle = item.duration?.let { makeTimeString(it * 1000L) },
                                videoId = item.id,
                                fallbackThumbnailUrl = item.thumbnail,
                                isActive = active,
                                isPlaying = active && isPlaying,
                                onClick = { open(item) },
                                onLongClick = { showMenu(item) },
                            )
                        }
                        else -> {
                            val active = item is AlbumItem && item.id == mediaMetadata?.album?.id
                            SubpageSquareCell(
                                title = item.title,
                                subtitle = cellSubtitle(item),
                                thumbnailUrl = item.thumbnail,
                                round = item is ArtistItem,
                                sharedElementKey = com.mochyy.mochymusic.ui.component.coverTransitionKey(item),
                                isActive = active,
                                isPlaying = active && isPlaying,
                                onClick = { open(item) },
                                onLongClick = { showMenu(item) },
                            )
                        }
                    }
                }
            }

            else -> itemsIndexed(rows, key = { _, it -> it.id }, contentType = { _, _ -> "row" }) { position, item ->
                val active = item is AlbumItem && item.id == mediaMetadata?.album?.id
                PlaylistTrackRow(
                    thumbnailUrl = item.thumbnail,
                    songId = (item as? SongItem)?.id,
                    title = item.title,
                    subtitle = cellSubtitle(item).orEmpty(),
                    isActive = active,
                    isPlaying = active && isPlaying,
                    coverShape = if (item is ArtistItem) CircleShape else com.mochyy.mochymusic.ui.component.detail.TrackShape,
                    coverModifier = Modifier.containerTransformSource(
                        key = com.mochyy.mochymusic.ui.component.coverTransitionKey(item),
                        cornerRadius = 9.dp,
                        coverUrl = item.thumbnail,
                    ),
                    modifier = Modifier
                        .animateItem()
                        .revealOnAppear(key = "row_${item.id}", seenState = revealSeen, delayMillis = minOf(position, 8) * 28),
                    onClick = { open(item) },
                    onLongClick = { showMenu(item) },
                    onMenuClick = { showMenu(item) },
                )
            }
        }

        if (itemsPage?.continuation != null) {
            item(key = "loading_more") {
                PlaylistTrackBones(rows = 2)
            }
        } else if (kind == ItemsKind.Songs && songs.isNotEmpty()) {
            item(key = "end_of_line") {
                PlaylistEndOfLine(songCount = songs.size, totalSeconds = songs.sumOf { it.duration ?: 0 })
            }
        }

        item(key = "bottom_spacer") {
            Spacer(Modifier.height(50.dp))
        }
    }
}

private fun cellSubtitle(item: CatalogItem): String? = when (item) {
    is AlbumItem -> item.year?.toString()
    is PlaylistItem -> listOfNotNull(item.author?.name, item.songCountText).joinToString(" · ").ifBlank { null }
    is SongItem -> item.artists.joinToString { it.name }.ifBlank { null }
    is ArtistItem -> null
}

@Composable
private fun ItemsRetry(onRetry: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp)
    ) {
        Text(
            text = stringResource(R.string.supplemental_items_retry),
            style = PlaylistStatsStyle,
            color = Color.White.copy(alpha = 0.7f),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onRetry)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}
