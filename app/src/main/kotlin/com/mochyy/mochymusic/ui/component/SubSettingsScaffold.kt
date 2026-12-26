// SubSettingsScaffold.kt

package com.mochyy.mochymusic.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.util.lerp
import coil3.compose.rememberAsyncImagePainter
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.screens.search.rememberScrollCollapseProgress
import kotlin.math.PI
import kotlin.math.sin
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.theme.lookFill
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.stableStatusBars

private val PagePadding = 20.dp
private val BackButtonSize = 40.dp

private val HeaderTopPadding = 16.dp

private val BackButtonCenterY = HeaderTopPadding + BackButtonSize / 2

private val ExpandedTitleTop = HeaderTopPadding + BackButtonSize + 12.dp

private val CollapsedTitleX = BackButtonSize + 14.dp

private val ExpandedHeaderHeight = 118.dp

private const val CollapsedTitleScale = 0.62f

private const val TitleMorphMaxBlurPx = 26f

private val OverlayEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private val SearchBarHeight = 52.dp

@Composable
fun SubSettingsScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    headerGlassOpacity: Float = 0.55f,
    searchBar: (@Composable () -> Unit)? = null,
    /** the page this one sits under, written beside the back button ("‹ Audio Lab") */
    backLabel: String? = null,
    /** a small mark beside the title, like a beta tag; it fades as the title shrinks into the bar */
    titleBadge: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    val glassState = remember { GlassState() }

    val headerFoundationColor = Color.Black

    // latch and settle collapse like library and search, once the threshold is crossed the morph always finishes smoothly even after the finger lifts mid scroll
    val collapse = rememberScrollCollapseProgress(scrollState)
    // only ever read in layout, draw or a snapshot flow, so the 900 ms morph doesn't recompose the scaffold every frame
    val collapseProgress by collapse

    var titleHeightPx by remember { mutableIntStateOf(0) }

    val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues()

    val statusBarTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val totalHeaderHeight = statusBarTop + ExpandedHeaderHeight
    // a highlighted row lands a little under the collapsed header, where it's in plain view
    val settingsScroll = remember(scrollState, statusBarTop) {
        SettingsScroll(scrollState, statusBarTop + HeaderTopPadding + BackButtonSize + 20.dp)
    }

    var searchOverlayVisible by remember { mutableStateOf(false) }

    // the search pill is a single element that really resizes with real layout constraints and slides from its resting spot below the header to the icon slot at top right, so it reads as one shape warping into a circle, and the two rects are plain layout constants with no live measurement feeding back into the captured content
    val expandedBarX = PagePadding
    val expandedBarY = totalHeaderHeight
    val collapsedBarY = statusBarTop + HeaderTopPadding

    LaunchedEffect(collapse) {
        snapshotFlow { collapse.value < 0.5f }.collect { opened -> if (opened) searchOverlayVisible = false }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()

                // keep capturing live while collapsed instead of freezing during scroll, and skip completely while uncollapsed at rest
                .glassRoot(glassState, isActive = { collapse.value > 0.01f })
                .verticalScroll(scrollState)
                .padding(horizontal = PagePadding)
        ) {
            Spacer(modifier = Modifier.height(totalHeaderHeight))

            if (searchBar != null) {
                // reserves the pill's resting space in the normal flow, the pill itself is drawn as an overlay below so it can slide out over the header instead of being clipped by the scrolling column
                Spacer(modifier = Modifier.height(SearchBarHeight + 16.dp))
            }

            CompositionLocalProvider(LocalSettingsScroll provides settingsScroll) { content() }

            Spacer(modifier = Modifier.height(bottomInset.calculateBottomPadding() + 24.dp))
        }

        com.mochyy.mochymusic.ui.utils.OwnScope {
            val headerBlurVisible by remember { derivedStateOf { collapse.value > 0.01f } }
            if (headerBlurVisible) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(totalHeaderHeight)
                        .align(Alignment.TopCenter)
                        .graphicsLayer { alpha = collapseProgress }
                ) {
                    ProgressiveGlassBackground(
                        state = glassState,
                        maxBlurRadius = { 50f * collapseProgress },
                        foundationColor = headerFoundationColor.copy(alpha = headerGlassOpacity.coerceIn(0f, 1f)),
                        direction = BlurDirection.BottomToTop,
                        steps = 2,
                        modifier = Modifier.fillMaxSize()
                    )

                    val progressive = rememberProgressiveBlur()
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .drawWithCache {
                                val gradient = if (progressive) {
                                    Brush.verticalGradient(
                                        0f to Color.Black.copy(alpha = 0.90f),
                                        0.20f to Color.Black.copy(alpha = 0.50f),
                                        0.45f to Color.Black.copy(alpha = 0.18f),
                                        0.75f to Color.Transparent,
                                    )
                                } else {
                                    SolidColor(Color.Black.copy(alpha = FlatBarScrimAlpha))
                                }
                                onDrawBehind { drawRect(brush = gradient) }
                            }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeaderHeight)
                .align(Alignment.TopCenter)
                .padding(top = statusBarTop, start = PagePadding, end = PagePadding)
        ) {
            Box(
                modifier = Modifier
                    .padding(top = HeaderTopPadding)
                    .size(BackButtonSize)
                    .clip(CircleShape)
                    .lookFill(Color(0xFF2C2C2E), CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back_ios),
                    contentDescription = stringResource(R.string.back_content_desc),
                    tint = LookTheme.ink ?: Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (backLabel != null) {
                // gives way to the title, which slides into this spot as the page collapses
                Text(
                    text = backLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(top = HeaderTopPadding, start = BackButtonSize + 10.dp)
                        .height(BackButtonSize)
                        .wrapContentHeight(Alignment.CenterVertically)
                        .graphicsLayer { alpha = (1f - collapseProgress * 2.5f).coerceIn(0f, 1f) }
                        .clickable(onClick = onBack)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .onSizeChanged { titleHeightPx = it.height }
                    .graphicsLayer {

                        val p = collapseProgress

                        transformOrigin = TransformOrigin(0f, 0f)
                        val scale = lerp(1f, CollapsedTitleScale, p)
                        scaleX = scale
                        scaleY = scale

                        val collapsedTop =
                            BackButtonCenterY.toPx() - (titleHeightPx * CollapsedTitleScale) / 2f
                        translationX = lerp(0f, CollapsedTitleX.toPx(), p)
                        translationY = lerp(ExpandedTitleTop.toPx(), collapsedTop, p)

                        val blurPx = sin(p.coerceIn(0f, 1f) * PI.toFloat()) * TitleMorphMaxBlurPx
                        // decal is api 31 and the argument is read befor the blur cache can return early, so naming it outside this check threw nosuchfielderror on android 11 and older and every settings page crashed on opening, below 31 there's no blur either way
                        renderEffect = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            BlurEffectCache.element(blurPx, android.graphics.Shader.TileMode.DECAL)
                        } else {
                            null
                        }
                    },
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (titleBadge != null) {
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.graphicsLayer { alpha = (1f - collapseProgress * 2.5f).coerceIn(0f, 1f) }) { titleBadge() }
                }
            }
        }

        if (searchBar != null) {
            com.mochyy.mochymusic.ui.utils.OwnScope {
            val iconTappable by remember { derivedStateOf { collapse.value > 0.6f } }

            // one element whose real layout size and position are animated, a true warp and not a scaled copy, the search field fades out as it shrinks and an icon fades in on top so they read as one shape deforming into a circle
            Box(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        // the page's own width, not the screen's: beside the settings list the screen-wide pill spilt over the list and the icon slot sat off the page
                        val pageWidth = constraints.maxWidth.toDp()
                        val expandedBarWidth = pageWidth - PagePadding * 2
                        val collapsedBarX = pageWidth - PagePadding - BackButtonSize
                        val p = collapse.value
                        val width = lerpDp(expandedBarWidth, BackButtonSize, p).roundToPx()
                        val height = lerpDp(SearchBarHeight, BackButtonSize, p).roundToPx()
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout(width, height) {
                            placeable.place(
                                lerpDp(expandedBarX, collapsedBarX, p).roundToPx(),
                                lerpDp(expandedBarY, collapsedBarY, p).roundToPx(),
                            )
                        }
                    }
                    .graphicsLayer {
                        // both heights use half their own height as corner radius, so CircleShape matches every frame with zero allocation
                        shape = CircleShape
                        clip = true
                    }
                    .background(LookTheme.cardFill(Color(0xFF2C2C2E)))
                    .then(LookTheme.border?.let { Modifier.border(it) } ?: Modifier)
            ) {
                if (!iconTappable && !searchOverlayVisible) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = (1f - collapse.value / 0.6f).coerceIn(0f, 1f) }
                    ) {
                        searchBar()
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = ((collapse.value - 0.45f) / 0.55f).coerceIn(0f, 1f) }
                        .clip(CircleShape)
                        // only attach clickable once collapsed so the invisible circle doesn't swallow taps on the open search field
                        .then(
                            if (iconTappable) {
                                Modifier.clickable { searchOverlayVisible = !searchOverlayVisible }
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = if (searchOverlayVisible) {
                            painterResource(R.drawable.close)
                        } else {
                            rememberAsyncImagePainter(model = R.raw.search)
                        },
                        contentDescription = stringResource(if (searchOverlayVisible) R.string.pc_hide_search else R.string.search),
                        tint = Color.White,
                        modifier = Modifier.size(if (searchOverlayVisible) 18.dp else 16.dp)
                    )
                }
            }
            }

            BackHandler(enabled = searchOverlayVisible) { searchOverlayVisible = false }

            AnimatedVisibility(
                visible = searchOverlayVisible,
                enter = fadeIn(tween(260, easing = OverlayEasing)) +
                    slideInVertically(tween(260, easing = OverlayEasing)) { -it / 2 },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        top = statusBarTop + HeaderTopPadding + BackButtonSize + 10.dp,
                        start = PagePadding,
                        end = PagePadding,
                    ),
            ) {
                searchBar()
            }
        }
    }
}

@Composable
fun SubSettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
        val barShape = com.mochyy.mochymusic.ui.theme.RoundedCornerShape(26.dp)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(barShape)
                .lookFill(Color(0xFF1C1C1E), barShape)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.foundation.text.BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = com.mochyy.mochymusic.ui.theme.InterFontFamily,
                    fontSize = 16.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Normal
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.settings_search_placeholder),
                            fontFamily = com.mochyy.mochymusic.ui.theme.InterFontFamily,
                            fontSize = 16.sp,
                            color = Color.White.copy(alpha = 0.5f)
                        )
                    }
                    innerTextField()
                }
            )

            if (query.isNotEmpty()) {
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(8.dp))
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = stringResource(R.string.settings_clear_search),
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable { onQueryChange("") }
                )
            }
        }
    }
}
