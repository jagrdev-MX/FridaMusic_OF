// GenreScreen.kt

package com.mochyy.mochymusic.ui.screens.search

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.BlurDirection
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.ProgressiveGlassBackground
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.ui.component.lookCover
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import com.mochyy.mochymusic.viewmodels.CommunityPlaylistItem
import com.mochyy.mochymusic.viewmodels.GenreViewModel
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.CatalogItem

private val HeaderHeight = 300.dp

@Composable
fun GenreScreen(
    navController: NavController,
    pureBlack: Boolean = false,
    viewModel: GenreViewModel = hiltViewModel(),
) {
    val browseResult by viewModel.result.collectAsState()
    val community by viewModel.communityPlaylists.collectAsState()
    val playerConnection = LocalPlayerConnection.current

    val listState = rememberLazyListState()
    val glassState = remember { GlassState() }
    val density = LocalDensity.current
    val statusBar = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

    val enterPx = with(density) { (HeaderHeight - statusBar - 96.dp).toPx().coerceAtLeast(1f) }
    val latch = remember(listState) { booleanArrayOf(false) }
    val collapsed by remember(listState, enterPx) {
        derivedStateOf {
            val offset = listState.firstVisibleItemScrollOffset.toFloat()
            val next =
                when {
                    listState.firstVisibleItemIndex > 0 -> true
                    offset > enterPx -> true
                    offset < enterPx * 0.55f -> false
                    else -> latch[0]
                }
            latch[0] = next
            next
        }
    }
    val collapse =
        animateFloatAsState(
            targetValue = if (collapsed) 1f else 0f,
            animationSpec =
                tween(
                    durationMillis = SearchCollapseDurationMs,
                    easing = SearchCollapseEasing,
                ),
            label = "genreCollapse",
        )
    val progressProvider = remember(collapse) { { collapse.value } }

    val title = browseResult?.title.orEmpty()
    val headerArt =
        remember(browseResult) {
            browseResult
                ?.items
                ?.asSequence()
                ?.flatMap { it.items.asSequence() }
                ?.mapNotNull(CatalogItem::thumbnail)
                ?.firstOrNull()
        }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(SearchColors.page(pureBlack)),
    ) {
        Box(modifier = Modifier.fillMaxSize().glassRoot(glassState)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
            ) {
                item(key = "header") {
                    GenreHeader(
                        title = title,
                        artworkUrl = headerArt,
                        pureBlack = pureBlack,
                        progressProvider = progressProvider,
                    )
                }

                val sections = browseResult?.items?.filter { it.items.isNotEmpty() }
                if (sections == null) {
                    item(key = "loading") {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(240.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            SearchLoadingDots()
                        }
                    }
                } else {
                    if (sections.isEmpty()) {
                        item(key = "empty") {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(200.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.genre_nothing_here),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                    color = SearchColors.Secondary,
                                )
                            }
                        }
                    }
                    sections.forEachIndexed { index, section ->
                        item(key = "section_${index}_${section.title}") {
                            if (index == 0) Spacer(modifier = Modifier.height(10.dp))
                            SearchSectionHeader(
                                title = section.title ?: stringResource(R.string.genre_featured),
                                ruleAbove = false,
                                ruleBelow = false,
                                large = false,
                            )
                        }
                        item(key = "row_$index") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = SearchHorizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                items(
                                    items = section.items,
                                    key = { it.id },
                                    contentType = { "genreCard" },
                                ) { item ->
                                    GenreItemCard(
                                        item = item,
                                        onClick = {
                                            when (item) {
                                                is SongItem -> {
                                                    playerConnection?.playQueue(
                                                        YouTubeQueue.radio(item.toMediaMetadata()),
                                                    )
                                                }

                                                is AlbumItem -> {
                                                    navController.navigate("album/${item.id}")
                                                }

                                                is ArtistItem -> {
                                                    navController.navigate("artist/${item.id}")
                                                }

                                                is PlaylistItem -> {
                                                    navController.navigate("online_playlist/${item.id}")
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        item(key = "gap_$index") { Spacer(modifier = Modifier.height(26.dp)) }

                        if (index == 0) {
                            val cards = community
                            if (cards == null || cards.isNotEmpty()) {
                                item(key = "community_header") {
                                    SearchSectionHeader(
                                        title = stringResource(R.string.genre_from_the_community),
                                        ruleAbove = false,
                                        ruleBelow = false,
                                        large = false,
                                    )
                                }
                                item(key = "community_row") {
                                    if (cards == null) {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().height(300.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            SearchLoadingDots()
                                        }
                                    } else {
                                        LazyRow(
                                            contentPadding =
                                                PaddingValues(
                                                    horizontal = SearchHorizontalPadding,
                                                ),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            items(
                                                items = cards,
                                                key = { it.playlist.id },
                                                contentType = { "communityCard" },
                                            ) { card ->
                                                GenreCommunityCard(
                                                    item = card,
                                                    onClick = {
                                                        navController.navigate(
                                                            "online_playlist/${card.playlist.id}",
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                item(key = "community_gap") { Spacer(modifier = Modifier.height(26.dp)) }
                            }
                        }
                    }
                }
            }
        }

        GenreTopBar(
            glassState = glassState,
            progressProvider = progressProvider,
            title = title,
            pureBlack = pureBlack,
            onBack = { navController.navigateUp() },
        )
    }
}

@Composable
private fun GenreHeader(
    title: String,
    artworkUrl: String?,
    pureBlack: Boolean,
    progressProvider: () -> Float,
) {
    val pageColor = SearchColors.page(pureBlack)
    val density = LocalDensity.current
    val parallaxPx = with(density) { 90.dp.toPx() }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(HeaderHeight)
                .clipToBounds(),
    ) {
        if (artworkUrl != null) {
            AsyncImage(
                model = artworkUrl.resize(720, 720),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .lookCover()
                        .fillMaxSize()
                        .graphicsLayer {
                            translationY = progressProvider() * parallaxPx

                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                renderEffect =
                                    com.mochyy.mochymusic.ui.component.BlurEffectCache.get(
                                        60f,
                                        android.graphics.Shader.TileMode.CLAMP,
                                    )
                            }
                            alpha = 1f - progressProvider() * 0.5f
                        },
            )
        } else {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF3A3A44), Color(0xFF1A1A1F), pageColor),
                            ),
                        ),
            )
        }

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val brush =
                            Brush.verticalGradient(
                                0f to pageColor.copy(alpha = 0.55f),
                                0.35f to pageColor.copy(alpha = 0.25f),
                                0.72f to pageColor.copy(alpha = 0.85f),
                                1f to pageColor,
                            )
                        onDrawBehind { drawRect(brush = brush) }
                    },
        )

        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = SearchHorizontalPadding, end = SearchHorizontalPadding, bottom = 28.dp)
                    .graphicsLayer {
                        val p = progressProvider()

                        alpha = (1f - p * 1.8f).coerceIn(0f, 1f)
                        val scale = 1f - p * 0.12f
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 1f)
                    },
        ) {
            Text(
                text = title,
                style =
                    MaterialTheme.typography.displaySmall.copy(
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                color = SearchColors.Primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (title.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = genreDescription(title),
                    style =
                        MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        ),
                    color = SearchColors.Secondary,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun GenreTopBar(
    glassState: GlassState,
    progressProvider: () -> Float,
    title: String,
    pureBlack: Boolean,
    onBack: () -> Unit,
) {
    val statusBar = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val pageColor = SearchColors.page(pureBlack)
    val density = LocalDensity.current
    val risePx = with(density) { 18.dp.toPx() }

    Box(modifier = Modifier.fillMaxWidth()) {
        val showGlass by remember { derivedStateOf { progressProvider() > 0.01f } }
        if (showGlass) {
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = progressProvider().coerceIn(0f, 1f) },
            ) {
                ProgressiveGlassBackground(
                    state = glassState,
                    maxBlurRadius = { 42f * progressProvider().coerceIn(0f, 1f) },
                    foundationColor = pageColor,
                    direction = BlurDirection.BottomToTop,
                    steps = 3,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            val progressiveBar =
                com.mochyy.mochymusic.ui.component
                    .rememberProgressiveBlur()
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .drawWithCache {
                            onDrawBehind {
                                val p = progressProvider().coerceIn(0f, 1f)
                                if (!progressiveBar) {
                                    drawRect(pageColor.copy(alpha = p * com.mochyy.mochymusic.ui.component.FlatBarScrimAlpha))
                                    return@onDrawBehind
                                }
                                drawRect(
                                    brush =
                                        Brush.verticalGradient(
                                            0f to pageColor.copy(alpha = p * 0.95f),
                                            0.6f to pageColor.copy(alpha = p * 0.6f),
                                            1f to Color.Transparent,
                                        ),
                                )
                            }
                        },
            )
        }

        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = statusBar + SearchTopClearance)
                    .height(56.dp)
                    .padding(horizontal = SearchHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = RemoteFocus,
                            onClick = onBack,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = title,
                style =
                    MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                color = SearchColors.Primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier.graphicsLayer {
                        val p = progressProvider()
                        alpha = ((p - 0.55f) / 0.45f).coerceIn(0f, 1f)
                        translationY = (1f - alpha) * risePx
                    },
            )
        }
    }
}

@Composable
private fun GenreItemCard(
    item: CatalogItem,
    onClick: () -> Unit,
) {
    val subtitle =
        when (item) {
            is SongItem -> {
                item.artists.joinToString { it.name }
            }

            is AlbumItem -> {
                item.artists
                    ?.joinToString { it.name }
                    .orEmpty()
                    .ifEmpty { stringResource(R.string.item_kind_album) }
            }

            is ArtistItem -> {
                stringResource(R.string.item_kind_artist)
            }

            is PlaylistItem -> {
                item.author?.name ?: stringResource(R.string.item_kind_playlist)
            }
        }

    Column(
        modifier =
            Modifier
                .width(146.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick),
    ) {
        SearchArtwork(
            url = item.thumbnail,
            size = 146.dp,
            circle = item is ArtistItem,
            corner = 10.dp,
            sharedElementKey =
                com.mochyy.mochymusic.ui.component
                    .coverTransitionKey(item),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = item.title,
            style =
                MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            color = SearchColors.Primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = SearchColors.Secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GenreCommunityCard(
    item: CommunityPlaylistItem,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .width(268.dp)
                .height(320.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF151519))
                .searchCardBorder(20.dp)
                .clickable(onClick = onClick),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .graphicsLayer {
                        rotationZ = 35f
                        scaleX = 1.3f
                        scaleY = 1.3f
                        translationX = 40.dp.toPx()
                        translationY = -26.dp.toPx()
                    },
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize().wrapContentSize(Alignment.Center),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.songs.take(3).forEach { song ->
                        AsyncImage(
                            model = song.thumbnail.resize(256, 256),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.lookCover().size(82.dp).clip(RoundedCornerShape(12.dp)),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.songs.drop(3).take(2).forEach { song ->
                        AsyncImage(
                            model = song.thumbnail.resize(256, 256),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.lookCover().size(82.dp).clip(RoundedCornerShape(12.dp)),
                        )
                    }
                }
            }
        }

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.45f to Color.Transparent,
                            0.75f to Color.Black.copy(alpha = 0.72f),
                            1f to Color.Black.copy(alpha = 0.92f),
                        ),
                    ),
        )

        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 20.dp, end = 16.dp, bottom = 22.dp),
        ) {
            Text(
                text = item.playlist.title,
                style =
                    MaterialTheme.typography.titleLarge.copy(
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            item.playlist.songCountText?.let { count ->
                Text(
                    text = count,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 1,
                )
            }
        }
    }
}
