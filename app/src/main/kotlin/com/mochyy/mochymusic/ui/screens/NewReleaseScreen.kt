package com.mochyy.mochymusic.ui.screens

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.GridItemSize
import com.mochyy.mochymusic.constants.GridItemsSizeKey
import com.mochyy.mochymusic.constants.GridThumbnailHeight
import com.mochyy.mochymusic.ui.component.IconButton
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.YouTubeGridItem
import com.mochyy.mochymusic.ui.component.shimmer.GridItemPlaceHolder
import com.mochyy.mochymusic.ui.component.shimmer.ShimmerHost
import com.mochyy.mochymusic.ui.menu.YouTubeAlbumMenu
import com.mochyy.mochymusic.ui.menu.YouTubePlaylistMenu
import com.mochyy.mochymusic.ui.utils.backToMain
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.viewmodels.HomeViewModel
import com.mochyy.mochymusic.viewmodels.NewReleaseViewModel

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NewReleaseScreen(
    navController: NavController,
    homeViewModel: HomeViewModel,
    viewModel: NewReleaseViewModel = hiltViewModel(),
) {
    val remote by viewModel.newReleaseAlbums.collectAsState()
    val failed by viewModel.failed.collectAsState()
    val explorePage by homeViewModel.explorePage.collectAsState()
    val homeAlbums = explorePage?.newReleaseAlbums.orEmpty()
    val albums = (remote.orEmpty() + homeAlbums).distinctBy { it.id }
    val releaseMix by homeViewModel.releaseMix.collectAsState()
    val homePage by homeViewModel.homePage.collectAsState()
    val loadingMore by homeViewModel.isLoadingMore.collectAsState()
    val menuState = LocalMenuState.current
    val scope = rememberCoroutineScope()
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = GridThumbnailHeight + if (gridItemSize == GridItemSize.BIG) 24.dp else (-24).dp),
        contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
    ) {
        if (failed) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text(stringResource(R.string.releases_provider_error))
                    TextButton(onClick = viewModel::reload) { Text(stringResource(R.string.retry)) }
                }
            }
        }
        releaseMix?.let { playlist ->
            item(key = "release_mix_${playlist.id}") {
                YouTubeGridItem(
                    item = playlist,
                    fillMaxWidth = true,
                    coroutineScope = scope,
                    modifier = Modifier.combinedClickable(
                        onClick = { navController.navigate("online_playlist/${Uri.encode(playlist.id)}") },
                        onLongClick = {
                            menuState.show {
                                YouTubePlaylistMenu(
                                    playlist = playlist,
                                    coroutineScope = scope,
                                    onDismiss = menuState::dismiss,
                                    onImportedPlaylist = { id -> navController.navigate("local_playlist/$id") },
                                )
                            }
                        },
                    ),
                )
            }
        }
        items(albums, key = { "release_album_${it.id}" }) { album ->
            YouTubeGridItem(
                item = album,
                fillMaxWidth = true,
                coroutineScope = scope,
                modifier = Modifier.combinedClickable(
                    onClick = { navController.navigate("album/${Uri.encode(album.id)}") },
                    onLongClick = {
                        menuState.show {
                            YouTubeAlbumMenu(albumItem = album, navController = navController,
                                onDismiss = menuState::dismiss)
                        }
                    },
                ),
            )
        }
        homePage?.continuation?.let { continuation ->
            item(key = "more_releases", span = { GridItemSpan(maxLineSpan) }) {
                TextButton(
                    enabled = !loadingMore,
                    onClick = { homeViewModel.loadMoreYouTubeItems(continuation) },
                ) {
                    if (loadingMore) androidx.compose.material3.CircularProgressIndicator()
                    else Text(stringResource(R.string.find_more_releases))
                }
            }
        }
        if (albums.isEmpty() && releaseMix == null && remote == null && !failed) {
            items(8) { ShimmerHost { GridItemPlaceHolder(fillMaxWidth = true) } }
        } else if (albums.isEmpty() && releaseMix == null && !failed) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text(stringResource(R.string.no_results_found))
                    TextButton(onClick = viewModel::reload) { Text(stringResource(R.string.retry)) }
                }
            }
        }
    }
    TopAppBar(
        title = { Text(stringResource(R.string.albums_and_singles)) },
        navigationIcon = {
            IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
                Icon(painterResource(R.drawable.arrow_back_ios), contentDescription = null)
            }
        },
    )
}
