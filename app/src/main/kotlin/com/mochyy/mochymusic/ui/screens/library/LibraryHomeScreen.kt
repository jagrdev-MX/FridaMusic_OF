// the library tab's landing page, a collapsing title and search then the all, local, cached, history, genres and imported tabs, all has the import banner, pinned, the four category cards, recently added and liked, and a progress card sits at the top of all and local whlie songs download or files come in

package com.mochyy.mochymusic.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.ui.menu.rememberResyncAll
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.constants.HideLibraryImportBannerKey
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.TransferBatch
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.LikedCover
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.navigateToTab
import com.mochyy.mochymusic.ui.menu.SongMenu
import com.mochyy.mochymusic.ui.screens.search.SearchAvatar
import com.mochyy.mochymusic.ui.screens.search.SearchHorizontalPadding
import com.mochyy.mochymusic.ui.screens.search.rememberCollapseProgress
import com.mochyy.mochymusic.ui.screens.settings.importsync.ImportProgressRoute
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.HistoryViewModel
import com.mochyy.mochymusic.viewmodels.LibraryHomeViewModel
import com.mochyy.mochymusic.viewmodels.LocalGenresViewModel
import com.mochyy.mochymusic.viewmodels.LibraryImportViewModel
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.CatalogItem
import kotlin.math.ceil

// the biggest a pinned cover gets before another one fits in its row
private val PinnedTileMax = 150.dp
private val PinnedGap = 12.dp

@Composable
fun LibraryHomeScreen(
    navController: NavController,
    modifier: Modifier = Modifier,
    pureBlack: Boolean = false,
) {
    val viewModel: LibraryHomeViewModel = hiltViewModel()
    val importViewModel: LibraryImportViewModel = hiltViewModel()
    val playerConnection = LocalPlayerConnection.current
    val menuState = LocalMenuState.current

    val pinnedItems by viewModel.pinnedItems.collectAsState()
    val songs by viewModel.songs.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val likedSongs by viewModel.likedSongs.collectAsState()
    val importedSources by viewModel.importedSources.collectAsState()
    val playlistSources by viewModel.playlistSources.collectAsState()
    val importedAlbums by viewModel.importedAlbums.collectAsState()
    val importProgress by viewModel.importProgress.collectAsState()
    val downloads by importViewModel.downloads.collectAsState()
    val localImports by importViewModel.localImports.collectAsState()

    var tab by rememberSaveable { mutableStateOf(LibraryTab.All) }
    // only the open tab's shelf is collected; null while it is first read
    val shelfData = tab.shelf?.let { collectShelfTabData(viewModel, it) }
    val localActions = rememberLocalImportActions(importViewModel)

    // read inside the Cached and History tabs' rows only, so playback changes don't recompose this screen
    val nowPlaying = playerConnection?.mediaMetadata?.collectAsState()
    val isPlaying = playerConnection?.isEffectivelyPlaying?.collectAsState()

    // the History and Genres tabs only load once they're opened: one reads every play, the other every local song's genre
    val historyEvents = if (tab == LibraryTab.History) {
        hiltViewModel<HistoryViewModel>().events.collectAsState().value
    } else {
        null
    }
    val genres = if (tab == LibraryTab.Genres) {
        hiltViewModel<LocalGenresViewModel>().genres.collectAsState().value
    } else {
        null
    }

    val profilePicStr by rememberPreference(ProfilePicUriKey, defaultValue = "")
    val (libraryAvatar, openLibraryProfile) = com.mochyy.mochymusic.ui.screens.profiles.rememberProfilePopupAnchor(
        "library", navController, menuState, showEditHome = false,
    )
    val (hideImportBanner, onHideImportBannerChange) = rememberPreference(HideLibraryImportBannerKey, defaultValue = false)

    var query by remember { mutableStateOf(TextFieldValue()) }
    // filtered off the main thread so typing in a large library never stalls the keyboard frame
    val results by produceState(
        initialValue = emptyList(),
        query.text,
        songs,
        artists,
        albums,
        playlists,
        tab,
        shelfData,
    ) {
        val q = query.text.trim()
        if (q.isBlank()) {
            value = emptyList()
            return@produceState
        }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            if (tab.shelf != null) {
                shelfData?.let { searchShelf(q, it.songs, it.artists, it.albums, it.playlists) }.orEmpty()
            } else {
                searchLibrary(q, songs, artists, albums, playlists)
            }
        }
    }
    val services = remember(importedSources, playlists, playlistSources, importedAlbums) {
        importedServices(importedSources, playlists, playlistSources, importedAlbums)
    }

    val listState = rememberLazyListState()
    val glassState = remember { GlassState() }
    val collapse = rememberCollapseProgress(listState)
    val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

    val openImportSheet = { menuState.showLibraryImportSheet() }
    val openImportProgress = { navController.navigate(ImportProgressRoute) }
    val resyncAll = rememberResyncAll(navController)
    val openTransfer = { kind: TransferKind -> menuState.showTransferSheet(kind, importViewModel) }

    Box(modifier = modifier.fillMaxSize()) {
        LibraryScaffold(
            title = stringResource(R.string.filter_library),
            subtitle = null,
            searchPlaceholder = when (tab) {
                LibraryTab.Local -> stringResource(R.string.library_local_search)
                LibraryTab.Cached -> stringResource(R.string.library_cached_search)
                else -> stringResource(R.string.library_all_search)
            },
            query = query,
            onQueryChange = { query = it },
            listState = listState,
            glassState = glassState,
            collapseProvider = { collapse.value },
            pureBlack = pureBlack,
            trailing = {
                SearchAvatar(
                    imageUrl = profilePicStr.ifBlank { null },
                    onClick = openLibraryProfile,
                    modifier = libraryAvatar,
                )
            },
            bottomInset = bottomInset,
        ) {
            item(key = "tabs") {
                LibraryTabChips(
                    selected = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.padding(horizontal = SearchHorizontalPadding),
                )
                Spacer(modifier = Modifier.height(14.dp))
            }

            if (query.text.isNotBlank()) {
                librarySearchResults(
                    results = results,
                    query = query.text,
                    onOpen = { item ->
                        if (shelfData != null) {
                            openShelfResult(item, shelfData, navController, playerConnection)
                        } else {
                            openLibraryItem(item, navController, playerConnection, songs)
                        }
                    },
                )
                return@LibraryScaffold
            }

            when (tab) {
                LibraryTab.All -> {
                    libraryProgressCards(downloads, localImports, openTransfer)
                    libraryAllTab(
                        pinnedItems = pinnedItems,
                        songs = songs,
                        artists = artists.size,
                        artistCovers = artists.take(4).map { it.artist.thumbnailUrl },
                        albums = albums.size,
                        albumCovers = albums.take(4).map { it.album.thumbnailUrl },
                        playlists = playlists.size,
                        playlistCovers = playlists.take(2).flatMap { it.thumbnails },
                        likedSongs = likedSongs,
                        importBanner = if (!hideImportBanner || importProgress.isRunning) {
                            {
                                LibraryImportBanner(
                                    progress = importProgress,
                                    onOpenSheet = openImportSheet,
                                    onOpenProgress = openImportProgress,
                                    onDismiss = { onHideImportBannerChange(true) },
                                    modifier = Modifier.padding(horizontal = SearchHorizontalPadding),
                                )
                            }
                        } else {
                            null
                        },
                        onOpen = { item -> openLibraryItem(item, navController, playerConnection, songs) },
                        onUnpin = viewModel::unpin,
                        navController = navController,
                    )
                }

                LibraryTab.Local -> {
                    val local = shelfData ?: return@LibraryScaffold
                    libraryProgressCards(downloads, localImports, openTransfer)
                    libraryLocalTab(
                        data = local,
                        hasStorageAccess = localActions.hasStorageAccess,
                        onImport = localActions::importFromPhone,
                        onScan = localActions::scanPhone,
                        onManage = {
                            menuState.showManageLocalSheet(
                                viewModel = importViewModel,
                                onRescan = localActions::rescan,
                                onAddFolder = localActions::pickFolder,
                                onRemoveFromList = { menuState.showRemoveLocalSheet(local.files, importViewModel) },
                            )
                        },
                        navController = navController,
                    )
                }

                LibraryTab.Cached -> {
                    val cached = shelfData ?: return@LibraryScaffold
                    libraryCachedTab(
                        data = cached,
                        nowPlayingId = { nowPlaying?.value?.id },
                        isPlaying = { isPlaying?.value == true },
                        onPlay = { song -> playShelf(cached, cached.songs.indexOf(song), playerConnection) },
                        onMenu = { song ->
                            menuState.show {
                                SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss)
                            }
                        },
                        onManage = {
                            menuState.showManageCachedSheet(
                                cachedSongs = cached.songs,
                                onClearCache = viewModel::clearCache,
                                onRemove = viewModel::removeFromCache,
                            )
                        },
                        navController = navController,
                    )
                }

                LibraryTab.History -> libraryHistoryTab(historyEvents, nowPlaying, isPlaying, playerConnection, navController)

                LibraryTab.Genres -> libraryGenresTab(genres, navController)

                LibraryTab.Imported -> libraryImportedTab(
                    importProgress = importProgress,
                    services = services,
                    onOpenImportSheet = openImportSheet,
                    onOpenImportProgress = openImportProgress,
                    onOpenSongs = { navController.navigate("library/imported/${it.key}") },
                    onOpenPlaylists = { navController.navigate("library/imported/${it.key}/playlists") },
                    onOpenAlbums = { navController.navigate("library/imported/${it.key}/albums") },
                    onManage = {
                        menuState.showManageImportsSheet(
                            sources = services.filterNot { it.isEmpty }.map { it.source },
                            viewModel = importViewModel,
                            onResyncAll = resyncAll,
                        )
                    },
                )
            }
        }
    }
}

/** The download and local import cards; each only shows while its job runs. */
private fun LazyListScope.libraryProgressCards(
    downloads: TransferBatch,
    localImports: TransferBatch,
    onOpen: (TransferKind) -> Unit,
) {
    item(key = "progress_cards") {
        Column(modifier = Modifier.padding(horizontal = SearchHorizontalPadding)) {
            LibraryProgressCard(stringResource(TransferKind.Downloads.title), downloads, onClick = { onOpen(TransferKind.Downloads) })
            LibraryProgressCard(stringResource(TransferKind.LocalImport.title), localImports, onClick = { onOpen(TransferKind.LocalImport) })
        }
    }
}

private fun LazyListScope.libraryAllTab(
    pinnedItems: List<CatalogItem>,
    songs: List<Song>,
    artists: Int,
    artistCovers: List<String?>,
    albums: Int,
    albumCovers: List<String?>,
    playlists: Int,
    playlistCovers: List<String?>,
    likedSongs: List<Song>,
    importBanner: (@Composable () -> Unit)?,
    onOpen: (CatalogItem) -> Unit,
    onUnpin: (String) -> Unit,
    navController: NavController,
) {
    // even in a library with nothing in it since that's when it matters most, it opens the import sheet and is the import's progress bar while one runs
    if (importBanner != null) {
        item(key = "import_banner") {
            importBanner()
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    // A completely empty library gets one honest message instead of four zero-count cards.
    if (songs.isEmpty() && albums == 0 && artists == 0 && playlists == 0 && pinnedItems.isEmpty()) {
        item(key = "empty") { LibraryEmptyState(text = stringResource(R.string.library_empty_import)) }
        return
    }

    // pinned disappears entirely when nothing is pinned instead of showing an empty grid of placeholders which on a fresh install would be the frist thing on screen
    if (pinnedItems.isNotEmpty()) {
        item(key = "pinned_header") {
            LibrarySectionTitle(stringResource(R.string.library_pinned))
            Spacer(modifier = Modifier.height(12.dp))
            LibraryRule()
            Spacer(modifier = Modifier.height(16.dp))
        }
        item(key = "pinned_grid") {
            // chunked rows rather than a nested lazy grid, a scrolling grid inside a scrolling column has no bounded height and nine items never need their own scroller
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(horizontal = SearchHorizontalPadding)) {
                // three across on a phone held upright; on its side three filled the width and each tile was taller than the screen
                val columns = ceil((maxWidth + PinnedGap) / (PinnedTileMax + PinnedGap)).toInt().coerceIn(3, 9)
                Column(verticalArrangement = Arrangement.spacedBy(PinnedGap)) {
                    pinnedItems.take(9).chunked(columns).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(PinnedGap)) {
                            row.forEach { item ->
                                LibraryPinnedTile(
                                    thumbnailUrl = item.thumbnail,
                                    sharedElementKey = com.mochyy.mochymusic.ui.component.coverTransitionKey(item),
                                    onClick = { onOpen(item) },
                                    onLongClick = { onUnpin(item.id) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            // Keeps the last row's tiles the same size as a full row's.
                            repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            LibraryRule()
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    item(key = "categories") {
        LibraryCardGrid(
            listOf(
                LibraryCardEntry(stringResource(R.string.songs), songs.size, songs.take(4).map { it.song.thumbnailUrl }, {
                    navController.navigate("library/songs")
                }),
                LibraryCardEntry(stringResource(R.string.playlists), playlists, playlistCovers, { navController.navigate("library/playlists") }),
                LibraryCardEntry(stringResource(R.string.albums), albums, albumCovers, { navController.navigate("library/albums") }),
                LibraryCardEntry(stringResource(R.string.artists), artists, artistCovers, { navController.navigate("library/artists") }, roundCovers = true),
            ),
        )
        Spacer(modifier = Modifier.height(10.dp))
    }

    if (songs.isNotEmpty()) {
        item(key = "recently_added") {
            LibraryWideCard(
                title = stringResource(R.string.library_recently_added),
                count = songs.size,
                covers = songs.take(4).map { it.song.thumbnailUrl },
                onClick = { navController.navigate("library/added") },
                modifier = Modifier.padding(horizontal = SearchHorizontalPadding),
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    if (likedSongs.isNotEmpty()) {
        item(key = "liked_songs") {
            LibraryWideCard(
                title = stringResource(R.string.liked),
                count = likedSongs.size,
                covers = likedSongs.take(4).map { it.song.thumbnailUrl },
                onClick = { navController.navigate("auto_playlist/liked") },
                sharedElementKey = "playlist-liked",
                art = { LikedCover(it) },
                modifier = Modifier.padding(horizontal = SearchHorizontalPadding),
            )
        }
    }
}

// a song found on the local or cached tab plays among that tab's songs from what's on this phone, not as a radio that needs a connection
private fun openShelfResult(
    item: CatalogItem,
    shelf: ShelfTabData,
    navController: NavController,
    playerConnection: com.mochyy.mochymusic.playback.PlayerConnection?,
) {
    val index = if (item is SongItem) shelf.songs.indexOfFirst { it.id == item.id } else -1
    if (index < 0) {
        openLibraryItem(item, navController, playerConnection, shelf.songs)
        return
    }
    playShelf(shelf, index, playerConnection)
}

/** The shelf's songs as one queue, in the order the tab shows them, starting at [startIndex]. */
private fun playShelf(
    shelf: ShelfTabData,
    startIndex: Int,
    playerConnection: com.mochyy.mochymusic.playback.PlayerConnection?,
) {
    playerConnection?.playQueue(
        ListQueue(
            title = shelf.kind.label,
            items = shelf.songs.map { it.toMediaItem() },
            startIndex = startIndex.coerceAtLeast(0),
        ),
    )
}
