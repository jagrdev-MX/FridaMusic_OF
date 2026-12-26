// SearchScreen.kt

package com.mochyy.mochymusic.ui.screens.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.unit.Dp
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.MediaUrlParser
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PauseSearchHistoryKey
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.db.entities.SearchHistory
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.MoodAndGenresViewModel
import com.mochyy.mochymusic.viewmodels.coverKey
import com.mochyy.mochymusic.viewmodels.OnlineSearchSuggestionViewModel
import com.mochyy.mochymusic.viewmodels.SearchSuggestionViewState
import com.mochyy.mochymusic.viewmodels.SearchSuggestionStatus
import com.mochyy.mochymusic.ui.component.RevealSeenState
import com.mochyy.mochymusic.ui.component.rememberRevealSeenState
import com.mochyy.mochymusic.ui.component.revealOnAppear
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.mochyy.mochymusic.ui.component.navigateToTab
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.jagr.fridamusic.features.voice.VoiceSearchSheet
import com.jagr.fridamusic.features.voice.rememberVoiceSearch

/** set on the search page's entry to open its field with the keyboard up */
internal const val SearchFocusKey = "focusSearch"

/** opens the search page's field, ready to type (the Search tab's double tap) */
fun NavController.requestSearchFocus() {
    runCatching { getBackStackEntry(Screens.Search.route) }.getOrNull()
        ?.savedStateHandle?.set(SearchFocusKey, true)
}

@Composable
fun SearchScreen(
    navController: NavController,
    pureBlack: Boolean,
) {
    // on its side the field and its history stay in the pane at the left (SearchSidePane), so this side shows the categories
    if (com.mochyy.mochymusic.ui.utils.isLandscapeLayout()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SearchColors.page(pureBlack))
        ) {
            SearchBrowseContent(
                listState = rememberLazyListState(),
                navController = navController,
                columns = 3,
                topPadding = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding() + SearchTopClearance,
            )
        }
        return
    }
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val playerConnection = LocalPlayerConnection.current
    val pauseSearchHistory by rememberPreference(PauseSearchHistoryKey, defaultValue = false)
    val offlineMode by rememberPreference(com.mochyy.mochymusic.constants.OfflineModeKey, defaultValue = false)
    val catalogAvailable by com.mochyy.mochymusic.backend.CatalogBackend.isAvailable.collectAsState()
    val homeProviderPref by rememberPreference(com.mochyy.mochymusic.constants.HomeSearchProviderKey, defaultValue = "")
    val legacySpotifyPref by rememberPreference(com.mochyy.mochymusic.constants.SpotifyClientModeKey, defaultValue = false)
    val svcVersion by com.mochyy.mochymusic.backend.ServiceIntegrationBackend.stateVersion.collectAsState()
    val activeServiceName = remember(homeProviderPref, legacySpotifyPref, svcVersion) {
        val id = homeProviderPref.ifBlank { if (legacySpotifyPref) com.mochyy.mochymusic.module.ServiceIds.SPOTIFY else "" }
        id.takeIf { it.isNotBlank() && com.mochyy.mochymusic.backend.ServiceIntegrationBackend.isSignedIn(it) }
            ?.let { com.mochyy.mochymusic.backend.ServiceIntegrationBackend.module(it)?.info?.name }
    }
    val localOnlySearch = offlineMode || (!catalogAvailable && activeServiceName == null)
    val profilePicStr by rememberPreference(ProfilePicUriKey, defaultValue = "")
    val (searchAvatar, openSearchProfile) = com.mochyy.mochymusic.ui.screens.profiles.rememberProfilePopupAnchor(
        "search", navController, com.mochyy.mochymusic.ui.component.LocalMenuState.current, showEditHome = false,
    )

    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    var active by rememberSaveable { mutableStateOf(false) }

    val suggestionViewModel: OnlineSearchSuggestionViewModel = hiltViewModel()
    val suggestionState by suggestionViewModel.viewState.collectAsState()

    LaunchedEffect(active, query.text) {
        if (active) suggestionViewModel.query.value = query.text
    }

    val browseListState = rememberLazyListState()
    val activeListState = rememberLazyListState()
    val glassState = remember { GlassState() }

    val collapse = rememberCollapseProgress(browseListState)

    val activeProgress = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(
            durationMillis = SearchCollapseDurationMs,
            easing = SearchCollapseEasing,
        ),
        label = "searchActive",
    )

    val progressProvider = remember(collapse, activeProgress) {
        { maxOf(collapse.value, activeProgress.value) }
    }

    val commit: (String) -> Unit = remember(navController, pauseSearchHistory, localOnlySearch) {
        { raw ->
            val text = raw.trim()
            if (localOnlySearch && text.isNotEmpty()) {
                // local-only mode: library matches stay on screen with zero online queries
                focusManager.clearFocus()
            } else if (text.isNotEmpty()) {
                focusManager.clearFocus()
                active = false
                when (val parsed = MediaUrlParser.parse(text)) {
                    is MediaUrlParser.ParsedUrl.Track ->
                        playerConnection?.playQueue(YouTubeQueue.radio(parsed.id))

                    is MediaUrlParser.ParsedUrl.Artist ->
                        navController.navigate("artist/${parsed.id}")

                    is MediaUrlParser.ParsedUrl.Album ->
                        navController.navigate("album/${parsed.id}")

                    is MediaUrlParser.ParsedUrl.Playlist ->
                        navController.navigate("online_playlist/${parsed.id}")

                    null ->
                        navController.navigate(searchRoute(text))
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
        commit(spoken)
    }
    val openVoice = {
        keyboardController?.hide()
        showVoiceSheet = true
        voice.start()
    }
    val microphoneWidth by animateDpAsState(
        targetValue = if (active) 0.dp else 48.dp,
        animationSpec = tween(260),
        label = "searchMicrophoneWidth",
    )

    BackHandler(enabled = active) {
        voice.cancel()
        active = false
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    LaunchedEffect(active) {
        if (active) {
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            keyboardController?.hide()
        }
    }

    // two taps on the search tab ask for the field, read from this page's own entry which the tab flags so other pages opening don't recompose the search page
    val backStackEntry = androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current
        as? androidx.navigation.NavBackStackEntry
    val focusAsked = remember(backStackEntry) {
        backStackEntry?.savedStateHandle?.getStateFlow(SearchFocusKey, false)
    }?.collectAsState()
    LaunchedEffect(focusAsked?.value) {
        if (focusAsked?.value != true) return@LaunchedEffect
        backStackEntry?.savedStateHandle?.set(SearchFocusKey, false)
        if (active) {
            // already open: just bring the keyboard back
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            active = true
        }
    }

    DisposableEffect(Unit) {
        onDispose { focusManager.clearFocus() }
    }

    val showBrowse by remember { derivedStateOf { activeProgress.value < 0.995f } }
    val showActive by remember { derivedStateOf { activeProgress.value > 0.005f } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SearchColors.page(pureBlack))
    ) {

        Box(
            modifier = Modifier
                .fillMaxSize()
                // recorded while scrolling too, so the bar's blur never drops out mid-scroll
                .glassRoot(glassState, isActive = { progressProvider() > 0.01f })
        ) {
            if (showBrowse) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - activeProgress.value }
                ) {
                    SearchBrowseContent(
                        listState = browseListState,
                        navController = navController,
                        activeServiceName = activeServiceName,
                    )
                }
            }
            if (showActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = activeProgress.value }
                ) {
                    SearchActiveContent(
                        listState = activeListState,
                        query = query.text,
                        state = suggestionState,
                        onFill = { text ->
                            query = TextFieldValue(text, TextRange(text.length))
                        },
                        onSubmit = commit,
                        onRetry = suggestionViewModel::retry,
                        onDeleteHistory = { entry ->
                            coroutineScope.launch(Dispatchers.IO) {
                                database.query { delete(entry) }
                            }
                        },
                        navController = navController,
                    )
                }
            }
        }

        SearchGlassTopBar(
            glassState = glassState,
            progressProvider = progressProvider,
            pureBlack = pureBlack,
            title = stringResource(R.string.search),
            trailing = {
                SearchAvatar(imageUrl = profilePicStr.ifBlank { null }, onClick = openSearchProfile, modifier = searchAvatar)
            },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            SearchField(
                value = query,
                onValueChange = { query = it },
                onSearch = commit,
                placeholder = if (activeServiceName != null) {
                    stringResource(R.string.search_service_placeholder, activeServiceName)
                } else {
                    stringResource(R.string.search_tracks_placeholder)
                },
                focused = active,
                leading = if (active) {
                    {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = null,
                            tint = SearchColors.Secondary,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = RemoteFocus,
                                ) {
                                    active = false
                                    focusManager.clearFocus()
                                },
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.weight(1f),
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                    if (query.text.isNotEmpty()) {
                        Icon(
                            painter = painterResource(R.drawable.close),
                            contentDescription = null,
                            tint = SearchColors.Secondary,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = RemoteFocus,
                                ) { query = TextFieldValue("") },
                        )
                    }
                    if (active && microphoneWidth <= 2.dp) {
                        IconButton(onClick = openVoice, modifier = Modifier.size(40.dp)) {
                            Icon(painterResource(R.drawable.mic), stringResource(R.string.voice_search), Modifier.size(20.dp))
                        }
                    }
                    }
                },
                focusRequester = focusRequester,
                onFocusChanged = { focused -> if (focused) active = true },
                readOnlyClick = if (!active) {
                    { active = true }
                } else {
                    null
                },
            )
            if (microphoneWidth > 2.dp) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.width(microphoneWidth).height(SearchFieldHeight)
                        .clip(CircleShape).background(SearchColors.Field),
                    contentAlignment = Alignment.Center,
                ) {
                    if (microphoneWidth >= 40.dp) IconButton(onClick = openVoice, modifier = Modifier.fillMaxSize()) {
                        Icon(painterResource(R.drawable.mic), stringResource(R.string.voice_search), Modifier.size(20.dp))
                    }
                }
            }
            }
        }
        if (showVoiceSheet) VoiceSearchSheet(voice) {
            voice.cancel()
            showVoiceSheet = false
        }
    }
}

@Composable
private fun SearchBrowseContent(
    listState: LazyListState,
    navController: NavController,
    viewModel: MoodAndGenresViewModel = hiltViewModel(),
    // tiles in a row: two upright, three in the wider pane on its side
    columns: Int = 2,
    topPadding: Dp = searchTopBarHeight(withTitle = true),
    activeServiceName: String? = null,
) {
    val sections by viewModel.moodAndGenres.collectAsState()
    val catalogAvailable by com.mochyy.mochymusic.backend.CatalogBackend.isAvailable.collectAsState()
    val bottomInset = LocalPlayerAwareWindowInsets.current
        .asPaddingValues()
        .calculateBottomPadding()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = topPadding,
            bottom = bottomInset + 24.dp,
        ),
    ) {
        val list = sections
        if (!catalogAvailable && activeServiceName == null) {
            item(key = "byos_search_notice") {
                com.mochyy.mochymusic.ui.screens.ByosOfflineBanner(
                    onOpenModules = {
                        navController.navigate(com.mochyy.mochymusic.ui.screens.settings.modules.ModulesRoute)
                    },
                    modifier = Modifier.padding(horizontal = SearchHorizontalPadding, vertical = 16.dp),
                )
            }
        } else if (!catalogAvailable && activeServiceName != null) {
            item(key = "service_search_ready") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = SearchHorizontalPadding, vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.svc_integration_search_empty, activeServiceName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SearchColors.Secondary,
                    )
                }
            }
        } else if (list == null) {
            item(key = "loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SearchLoadingDots()
                }
            }
        } else {
            list.forEachIndexed { sectionIndex, section ->
                item(key = "header_${sectionIndex}_${section.title}") {
                    SearchSectionHeader(
                        title = section.title,
                        ruleAbove = false,
                        ruleBelow = true,
                    )
                }
                val rows = section.items.chunked(columns)
                itemsIndexed(
                    items = rows,
                    key = { rowIndex, _ -> "row_${sectionIndex}_$rowIndex" },
                    contentType = { _, _ -> "moodRow" },
                ) { _, row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SearchHorizontalPadding, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEach { item ->

                            LaunchedEffect(item.endpoint.browseId, item.endpoint.params) {
                                viewModel.requestCovers(item.endpoint.browseId, item.endpoint.params)
                            }
                            MoodTile(
                                title = item.title,
                                stripeColor = item.stripeColor,
                                covers = viewModel.covers[
                                    coverKey(item.endpoint.browseId, item.endpoint.params)
                                ].orEmpty(),
                                onClick = {
                                    navController.navigate(
                                        "genre/${item.endpoint.browseId}?params=${item.endpoint.params}"
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                }
                item(key = "gap_${sectionIndex}") { Spacer(modifier = Modifier.height(22.dp)) }
            }
        }
    }
}

@Composable
internal fun SearchActiveContent(
    listState: LazyListState,
    query: String,
    state: com.mochyy.mochymusic.viewmodels.SearchSuggestionViewState,
    onFill: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onRetry: () -> Unit,
    onDeleteHistory: (SearchHistory) -> Unit,
    navController: NavController,
    topPadding: Dp = searchTopBarHeight(withTitle = false),
) {
    val shownState = if (state.query == query) state else SearchSuggestionViewState(query = query, status = SearchSuggestionStatus.Loading)
    val revealSeen = rememberRevealSeenState()
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val offlineMode by rememberPreference(com.mochyy.mochymusic.constants.OfflineModeKey, defaultValue = false)
    // offline the matches are library songs: they play from the phone, a youtube radio can't find their files and stopped at the first pause
    val playFromLibrary: (SongItem) -> Unit = { picked ->
        coroutineScope.launch {
            val ids = (shownState.topMatches + shownState.items.filterIsInstance<SongItem>())
                .distinctBy { it.id }.map { it.id }
            val found = database.getSongsByIds(ids).associateBy { it.id }
            val items = ids.mapNotNull { found[it]?.toMediaItem() }
            val start = items.indexOfFirst { it.mediaId == picked.id }
            if (start < 0) {
                playerConnection?.playQueue(YouTubeQueue.radio(picked.toMediaMetadata()))
            } else {
                playerConnection?.playQueue(
                    ListQueue(title = context.getString(R.string.queue_searched_songs), items = items, startIndex = start),
                )
            }
        }
    }
    val openItem: (CatalogItem) -> Unit = { item ->
        when (item) {
            is SongItem -> if (offlineMode || shownState.status == SearchSuggestionStatus.Offline) playFromLibrary(item)
                else playerConnection?.playQueue(YouTubeQueue.radio(item.toMediaMetadata()))
            is AlbumItem -> navController.navigate("album/${item.id}")
            is ArtistItem -> navController.navigate("artist/${item.id}")
            is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
        }
    }
    val bottomInset = LocalPlayerAwareWindowInsets.current
        .asPaddingValues()
        .calculateBottomPadding()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = topPadding,
            bottom = bottomInset + 24.dp,
        ),
    ) {
        if (query.isEmpty()) {
            if (shownState.history.isNotEmpty()) {
                item(key = "history_header") {
                    SearchSectionHeader(title = stringResource(R.string.search_history))
                }
                items(
                    items = shownState.history,
                    key = { "history_${it.query}" },
                    contentType = { "history" },
                ) { entry ->
                    SearchSimpleRow(
                        text = entry.query,
                        leadingIcon = R.drawable.history,
                        onClick = { onSubmit(entry.query) },
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RowGlyph(R.drawable.close) { onDeleteHistory(entry) }
                                Spacer(modifier = Modifier.width(4.dp))
                                RowGlyph(R.drawable.arrow_top_left) { onFill(entry.query) }
                            }
                        },
                    )
                }
            }
            if (shownState.recommendedSongs.isNotEmpty()) {
                item(key = "empty_recs_header") {
                    SearchSectionHeader(title = stringResource(R.string.settings_section_recommendations))
                }
                items(shownState.recommendedSongs, key = { "empty_rec_${it.id}" }) { song ->
                    ArrivingRow("empty_rec_${song.id}", revealSeen) {
                        SuggestionResultRow(song) { openItem(song) }
                    }
                }
            }
        } else {
            if (shownState.topMatches.isNotEmpty()) {
                item(key = "top_result_header") {
                    SearchSectionHeader(title = stringResource(R.string.search_top_result))
                }
                items(shownState.topMatches, key = { "top_${it.id}" }) { song ->
                    ArrivingRow("top_${query}_${song.id}", revealSeen) {
                        SuggestionResultRow(song) { openItem(song) }
                    }
                }
            }
            if (shownState.suggestions.isNotEmpty()) {
                item(key = "suggestion_header") {
                    SearchSectionHeader(title = stringResource(R.string.suggestions))
                }
                items(
                    items = shownState.suggestions,
                    key = { "suggestion_$it" },
                    contentType = { "suggestion" },
                ) { suggestion ->
                    ArrivingRow("suggestion_${query}_$suggestion", revealSeen) {
                        SearchSimpleRow(
                            text = suggestion,
                            pill = true,
                            onClick = { onSubmit(suggestion) },
                            trailing = { RowGlyph(R.drawable.arrow_top_left) { onFill(suggestion) } },
                        )
                    }
                }
            }

            if (shownState.items.isNotEmpty()) {
                item(key = "other_result_header") {
                    Spacer(modifier = Modifier.height(10.dp))
                    SearchSectionHeader(title = stringResource(R.string.search_top_results))
                }
                items(
                    items = shownState.items,
                    key = { "item_${it.id}" },
                    contentType = { "ytItem" },
                ) { item ->
                    ArrivingRow("item_${query}_${item.id}", revealSeen) {
                        SuggestionResultRow(item) { openItem(item) }
                    }
                }
            }
            if (shownState.recommendedSongs.isNotEmpty()) {
                item(key = "typing_recs_header") {
                    SearchSectionHeader(title = stringResource(R.string.settings_section_recommendations))
                }
                items(shownState.recommendedSongs, key = { "typing_rec_${it.id}" }) { song ->
                    ArrivingRow("typing_rec_${query}_${song.id}", revealSeen) {
                        SuggestionResultRow(song) { openItem(song) }
                    }
                }
            }

            if (shownState.suggestions.isEmpty() && shownState.items.isEmpty() &&
                shownState.topMatches.isEmpty() && shownState.recommendedSongs.isEmpty()) {
                item(key = "suggest_status") {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        // offline or without a catalog pack, nothing online is coming back
                        if (shownState.status == SearchSuggestionStatus.Loading) {
                            SearchLoadingDots()
                        } else if (shownState.status == SearchSuggestionStatus.Error) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stringResource(R.string.search_suggestions_error), color = SearchColors.Secondary)
                                Text(
                                    stringResource(R.string.retry),
                                    modifier = Modifier.clickable(onClick = onRetry).padding(12.dp),
                                    color = SearchColors.Primary,
                                )
                            }
                        } else if (shownState.status == SearchSuggestionStatus.Offline) {
                            Text(
                                text = stringResource(R.string.search_offline_no_matches),
                                color = SearchColors.Secondary,
                                fontSize = 13.sp,
                            )
                        } else {
                            Text(stringResource(R.string.search_no_results), color = SearchColors.Secondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LazyItemScope.ArrivingRow(key: String, seen: RevealSeenState, content: @Composable () -> Unit) {
    Box(modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
        .revealOnAppear(key, seen, cascade = true)) { content() }
}

@Composable
private fun RowGlyph(icon: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = SearchColors.Secondary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun SuggestionResultRow(
    item: CatalogItem,
    onClick: () -> Unit,
) {
    val subtitle = when (item) {
        is SongItem -> item.artists.joinToString { it.name }
        is AlbumItem -> "Album" + (item.artists?.takeIf { it.isNotEmpty() }
            ?.let { " • " + it.joinToString { a -> a.name } } ?: "")

        is ArtistItem -> "Artist"
        is PlaylistItem -> "Playlist" + (item.author?.name?.let { " • $it" } ?: "")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = SearchHorizontalPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchArtwork(
            url = item.thumbnail,
            size = 44.dp,
            circle = item is ArtistItem,
            sharedElementKey = com.mochyy.mochymusic.ui.component.coverTransitionKey(item),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = SearchColors.Primary,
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
    }
}
