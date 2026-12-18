package com.mochyy.mochymusic.ui.screens

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.playback.queues.YouTubePlaylistQueue
import com.mochyy.mochymusic.ui.component.IconButton
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.YouTubeGridItem
import com.mochyy.mochymusic.ui.menu.YouTubePlaylistMenu
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.backToMain
import com.mochyy.mochymusic.viewmodels.HomeFeedCache
import com.mochyy.mochymusic.viewmodels.HomeViewModel

/** Uses the actual Home shelf as a durable fallback if its browse endpoint returns unrelated items. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RecapsScreen(navController: NavController, sectionIndex: Int, browseId: String?) {
    val context = LocalContext.current
    val homeEntry = remember(navController) { navController.getBackStackEntry(Screens.Home.route) }
    val homeViewModel: HomeViewModel = hiltViewModel(homeEntry)
    val homePage by homeViewModel.homePage.collectAsState()
    val cached = remember(context) { HomeFeedCache(context).loadHomePage() }
    val section = listOfNotNull(homePage?.sections?.getOrNull(sectionIndex), cached?.sections?.getOrNull(sectionIndex))
        .firstOrNull { it.endpoint?.browseId == browseId }
        ?: homePage?.sections?.firstOrNull { it.endpoint?.browseId == browseId }
        ?: cached?.sections?.firstOrNull { it.endpoint?.browseId == browseId }
    val homePlaylists = remember(section) {
        section?.items?.filterIsInstance<PlaylistItem>()
            ?.filter { it.id.isNotBlank() && it.id != "null" }
            ?.distinctBy { it.id }.orEmpty()
    }
    val endpoint = section?.endpoint
    var remote by remember(endpoint) { mutableStateOf<List<PlaylistItem>?>(null) }
    var failed by remember(endpoint) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(endpoint, retry) {
        val id = endpoint?.browseId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        failed = false
        CatalogBackend.browse(id, endpoint.params)
            .onSuccess { result ->
                val homeIds = homePlaylists.map { it.id }.toSet()
                remote = result.items.flatMap { it.items }.filterIsInstance<PlaylistItem>()
                    .filter { it.id.isNotBlank() && it.id != "null" &&
                        (it.id in homeIds || it.title.contains("recap", ignoreCase = true)) }
                    .distinctBy { it.id }
            }
            .onFailure { failed = true }
    }
    val playlists = remote?.takeIf { it.isNotEmpty() } ?: homePlaylists
    val featured = playlists.firstOrNull {
        it.thumbnail != null && Regex("\\b20\\d{2}\\b").containsMatchIn(it.title) &&
            it.title.contains("recap", ignoreCase = true)
    }
    val menu = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val player = LocalPlayerConnection.current
    val open: (PlaylistItem) -> Unit = { navController.navigate("online_playlist/${Uri.encode(it.id)}") }
    val showMenu: (PlaylistItem) -> Unit = { playlist ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menu.show {
            YouTubePlaylistMenu(playlist = playlist, coroutineScope = scope,
                onDismiss = menu::dismiss,
                onImportedPlaylist = { navController.navigate("local_playlist/$it") })
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(76.dp)) }
        if (featured != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("TU MÚSICA DEL AÑO", style = MaterialTheme.typography.titleMedium)
                    AsyncImage(model = featured.thumbnail, contentDescription = featured.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .combinedClickable(onClick = { open(featured) }, onLongClick = { showMenu(featured) }))
                    Text(featured.title, style = MaterialTheme.typography.headlineSmall)
                    featured.author?.name?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }
                    Button(onClick = {
                        player?.playQueue(YouTubePlaylistQueue(playlistId = featured.id, playlistTitle = featured.title))
                    }) { Text("▶ REPRODUCIR") }
                }
            }
        }
        if (playlists.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Tus listas del Recap", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
            items(playlists, key = { it.id }) { playlist ->
                YouTubeGridItem(item = playlist, fillMaxWidth = true, coroutineScope = scope,
                    modifier = Modifier.combinedClickable(onClick = { open(playlist) },
                        onLongClick = { showMenu(playlist) }))
            }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(20.dp)) {
                    Text(if (failed) stringResource(R.string.error_unknown) else stringResource(R.string.no_results_found))
                    TextButton(onClick = { retry++ }) { Text(stringResource(R.string.retry)) }
                }
            }
        }
    }
    TopAppBar(title = { Text("Recaps") }, navigationIcon = {
        IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
            androidx.compose.material3.Icon(painterResource(R.drawable.arrow_back_ios), contentDescription = null)
        }
    })
}
