// SongInfoRow.kt

package com.mochyy.mochymusic.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PlayerHorizontalPadding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import com.mochyy.mochymusic.constants.ShowFormatBadgeKey
import com.mochyy.mochymusic.constants.ShowFormatSampleRateKey
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.utils.AppMotion
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

@Composable
fun SongInfoRow(
    modifier: Modifier = Modifier,
    // read by the chevron alone, so opening its menu doesn't recompose this row or the player around it
    isExpandMenuOpen: () -> Boolean = { false },
    // hides this row's chevron while the lyrics page's (the same control, moved) is up; read while drawing
    hideChevron: () -> Boolean = { false },
    onToggleExpandMenu: () -> Unit = {},
    onTitlePositioned: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    onChevronPositioned: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    /** Sends a heart flying when the like button likes the song. */
    likeBurst: LikeBurstState? = null,
    /** What the round button beside the chevron does (set in the editor's menu); a like out of the box. */
    sideAction: com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction = com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.LIKE,
    /** [sideAction] is on (repeat on, shuffle on, a sleep timer running...), for its highlight. */
    sideActive: Boolean = false,
    onSideAction: (com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction) -> Unit = {},
    /** Where the two round buttons sit, for the editor, which pulls copies of them forward. */
    onSidePlaced: ((androidx.compose.ui.layout.LayoutCoordinates) -> Unit)? = null,
    onChevronPlaced: ((androidx.compose.ui.layout.LayoutCoordinates) -> Unit)? = null,
    /** On the two round buttons themselves: the editor lifts them off the row to edit them. */
    sideModifier: Modifier = Modifier,
    chevronModifier: Modifier = Modifier,
    /** A tap on the title and artist: the song's details sheet (its artists, album, about). */
    onSongInfoClick: (() -> Unit)? = null,
    /** A tap on the format badge: the playing stream's info, straight away. */
    onStreamInfoClick: (() -> Unit)? = null,
    // how much of the title and artist shows, the page header's title takes their place as a page opens drawn exactly like them so this hides them the moment it does, read while drawing
    infoAlpha: () -> Float = { 1f },
    // how far the format badge has tucked into the title's end, 0 to 1; it has nowhere to go in the header, so it slides away as a page opens
    badgeTuck: () -> Float = { 0f },
    /** Where the side button goes as a page opens (into the page's button column, or behind the chevron). */
    sideLayer: (androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit)? = null,
    onSidePositioned: (androidx.compose.ui.geometry.Rect) -> Unit = {},
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val trackInfo by playerConnection.uiState.trackInfo.collectAsState()
    // the player's row of songs: the title rides it with the cover
    val carousel = LocalSongCarousel.current

    val (showFormatBadge) = rememberPreference(ShowFormatBadgeKey, defaultValue = true)
    val (showSampleRate) = rememberPreference(ShowFormatSampleRateKey, defaultValue = false)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PlayerHorizontalPadding)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .onGloballyPositioned { onTitlePositioned(it.boundsInRoot()) }
                .then(
                    if (onSongInfoClick != null) {
                        Modifier.clickable(
                            interactionSource = null,
                            indication = RemoteFocus,
                            onClick = onSongInfoClick,
                        )
                    } else Modifier
                )

                // only the last few dp fade here to soften what slides past the edge on a sogn change, each line fades its own overflow so the format badge stays crisp, and the left edge fades only while a title is crossing it or the outgoing title's first letters were sliced off
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val edge = (TitleEdgeFade.toPx() / size.width).coerceIn(0f, 1f)
                    val fade = Brush.horizontalGradient(
                        0f to Color.Black,
                        (1f - edge) to Color.Black,
                        1f to Color.Transparent,
                    )
                    val leftFadeWidth = TitleEdgeFade.toPx() * 2f
                    val leftFade = Brush.horizontalGradient(
                        0f to Color.Black,
                        1f to Color.Transparent,
                        endX = leftFadeWidth,
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(brush = fade, blendMode = BlendMode.DstIn)
                        val crossing = carousel?.let { row ->
                            // strongest half way between two songs, none at either end
                            val between = row.position - kotlin.math.floor(row.position)
                            (minOf(between, 1f - between) * 8f).coerceIn(0f, 1f)
                        } ?: 0f
                        if (crossing > 0f) {
                            drawRect(
                                brush = leftFade,
                                size = androidx.compose.ui.geometry.Size(leftFadeWidth, size.height),
                                alpha = crossing,
                                blendMode = BlendMode.DstOut,
                            )
                        }
                    }
                }
        ) {
            // the leaving and arriving songs' lines, riding the row with the cover
            Box(modifier = Modifier.fillMaxWidth()) {
                if (carousel == null) {
                    SongLines(
                        mediaId = trackInfo.mediaId,
                        title = trackInfo.title,
                        artist = trackInfo.artist,
                        showFormatBadge = showFormatBadge,
                        showSampleRate = showSampleRate,
                        infoAlpha = infoAlpha,
                        badgeTuck = badgeTuck,
                        onBadgeClick = onStreamInfoClick,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    for (slot in rememberTextSlots(carousel)) {
                        key(slot.uid) {
                            SongLines(
                                mediaId = slot.mediaId,
                                title = slot.title,
                                artist = slot.artist,
                                showFormatBadge = showFormatBadge,
                                showSampleRate = showSampleRate,
                                infoAlpha = infoAlpha,
                                badgeTuck = badgeTuck,
                                onBadgeClick = onStreamInfoClick,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .carouselText(carousel, slot),
                            )
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            val sidePlaced = (onSidePlaced?.let { Modifier.onGloballyPositioned(it) } ?: Modifier)
                .onGloballyPositioned { onSidePositioned(it.boundsInRoot()) }
                .then(sideModifier)
                .then(if (sideLayer != null) Modifier.graphicsLayer(sideLayer) else Modifier)
            if (sideAction == com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.LIKE) {
                PressScaleActionButton(
                    icon = if (trackInfo.liked) R.drawable.ic_untitled_heart else R.drawable.ic_untitled_heart_unfill,
                    tint = if (trackInfo.liked) Color.White else Color.White.copy(alpha = 0.85f),
                    containerColor = if (trackInfo.liked) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.15f),
                    onClick = {
                        if (likeBurst != null) {
                            likeBurst.likeFromButton(LikeSlot.PLAYER, trackInfo.liked, playerConnection::toggleLike)
                        } else {
                            playerConnection.toggleLike()
                        }
                    },
                    hasShadow = false,
                    modifier = sidePlaced.likeButtonTarget(likeBurst, LikeSlot.PLAYER),
                )
            } else {
                PressScaleActionButton(
                    icon = sideAction.icon,
                    tint = if (sideActive) Color.White else Color.White.copy(alpha = 0.85f),
                    containerColor = if (sideActive) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.15f),
                    onClick = { onSideAction(sideAction) },
                    hasShadow = false,
                    modifier = sidePlaced,
                )
            }
            RowChevron(
                open = isExpandMenuOpen,
                hidden = hideChevron,
                onClick = onToggleExpandMenu,
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        onChevronPositioned(coords.boundsInRoot())
                        onChevronPlaced?.invoke(coords)
                    }
                    .then(chevronModifier),
            )
        }
    }
}

// the row as it sits in the player, drawn from the same parts with a made-up song, for setup's tutorial where nothing is playing
@Composable
internal fun SongInfoStill(
    title: String,
    artist: String,
    modifier: Modifier = Modifier,
    chevronHidden: Boolean = false,
    onChevronClick: (() -> Unit)? = null,
    onChevronPlaced: ((LayoutCoordinates) -> Unit)? = null,
    chevronOverlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PlayerHorizontalPadding),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            FadingOverflowText(
                text = title,
                style = androidx.compose.material3.MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
            Text(
                text = artist,
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            PressScaleActionButton(
                icon = R.drawable.ic_untitled_heart_unfill,
                tint = Color.White.copy(alpha = 0.85f),
                containerColor = Color.White.copy(alpha = 0.15f),
                onClick = {},
            )
            Box(contentAlignment = Alignment.Center) {
                PressScaleActionButton(
                    icon = R.drawable.expand_less,
                    tint = Color.White.copy(alpha = 0.90f),
                    containerColor = Color.White.copy(alpha = 0.15f),
                    onClick = { onChevronClick?.invoke() },
                    modifier = Modifier
                        .onGloballyPositioned { onChevronPlaced?.invoke(it) }
                        .graphicsLayer { alpha = if (chevronHidden) 0f else 1f },
                )
                chevronOverlay?.invoke(this)
            }
        }
    }
}

// the chevron on its own, so its menu opening and its colour fade recompose this button and nothing around it
@Composable
private fun RowChevron(open: () -> Boolean, hidden: () -> Boolean, onClick: () -> Unit, modifier: Modifier) {
    val isOpen = open()
    val arrowRotation by animateFloatAsState(
        targetValue = if (isOpen) 180f else 0f,
        label = "arrowRot",
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 380f)
    )
    val arrowScale by animateFloatAsState(
        targetValue = if (isOpen) 0.86f else 1f,
        label = "arrowScale",
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 380f)
    )
    val chevronBgColor by animateColorAsState(
        targetValue = if (isOpen) Color.White.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.15f),
        label = "chevronBgColor",
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
    )
    val chevronTint by animateColorAsState(
        targetValue = if (isOpen) Color.White else Color.White.copy(alpha = 0.90f),
        label = "chevronTint",
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
    )
    PressScaleActionButton(
        icon = R.drawable.expand_less,
        tint = chevronTint,
        containerColor = chevronBgColor,
        onClick = onClick,
        hasShadow = false,
        modifier = modifier.graphicsLayer {
            rotationZ = arrowRotation
            scaleX = arrowScale
            scaleY = arrowScale
            alpha = if (isOpen || hidden()) 0f else 1f
        }
    )
}

/** One song's title, format badge and artist. */
@Composable
private fun SongLines(
    mediaId: String,
    title: String,
    artist: String,
    showFormatBadge: Boolean,
    showSampleRate: Boolean,
    infoAlpha: () -> Float,
    badgeTuck: () -> Float,
    onBadgeClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    Column(modifier = modifier) {
        // each song keeps its own badge through the slide
        val facts by remember(mediaId) {
            playerConnection.streamFacts(mediaId)
        }.collectAsState(initial = null)
        val larp = rememberLarpMode()
        val badge = when {
            larp != null -> larpBadgeText(larp)
            showFormatBadge -> streamBadgeText(facts, showSampleRate)
            else -> null
        }
        // what the badge said, so it can still say it while it leaves
        val lastBadge = remember { arrayOfNulls<String>(1) }
        if (badge != null) lastBadge[0] = badge

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            // a long title gives way to the badge, it ends short of it, fades out where it's cut and scrolls by as it did against the buttons
            FadingOverflowText(
                text = title,
                style = androidx.compose.material3.MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .graphicsLayer { alpha = infoAlpha() },
            )
            // toward the title's end, which is the right side on an rtl title
            val tuckSide = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
            AnimatedVisibility(
                visible = badge != null,
                // cut at the title's end, so the badge slides into it and disappears instead of drifting over the words
                modifier = Modifier.clipToBounds(),
                enter = fadeIn(tween(220)) + expandHorizontally(tween(280, easing = FastOutSlowInEasing), expandFrom = Alignment.Start),
                exit = fadeOut(tween(160)) + shrinkHorizontally(tween(240, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Start),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.graphicsLayer {
                        val tuck = badgeTuck()
                        translationX = tuckSide * size.width * tuck
                        // a little fade near the end, so its last sliver doesn't blink out at the edge
                        alpha = 1f - tuck * tuck
                    },
                ) {
                    Spacer(Modifier.width(8.dp))
                    StreamFormatBadge(
                        text = badge ?: lastBadge[0].orEmpty(),
                        modifier = if (onBadgeClick != null) {
                            Modifier.clickable(interactionSource = null, indication = RemoteFocus, onClick = onBadgeClick)
                        } else Modifier,
                    )
                    // clear of the row's edge fade
                    Spacer(Modifier.width(TitleEdgeFade))
                }
            }
        }
        if (artist.isNotBlank()) {
            FadingOverflowText(
                text = artist,
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = infoAlpha() },
            )
        }
    }
}

/** How much of the song info's right edge fades, softening what slides past it. */
private val TitleEdgeFade = 10.dp

// One continuous offset drives both the text and its edge mask; no independent timer can flash at either end.
@Composable
internal fun FadingOverflowText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    var fullWidth by remember(text) { mutableIntStateOf(0) }
    var shownWidth by remember { mutableIntStateOf(0) }
    val scroll = remember(text) { Animatable(0f) }
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val motionEnabled = AppMotion.durationScale.scaleFactor > 0f
    LaunchedEffect(text, fullWidth, shownWidth, density.density, rtl, motionEnabled) {
        scroll.snapTo(0f)
        if (!motionEnabled || shownWidth <= 0 || fullWidth <= shownWidth) return@LaunchedEffect
        delay(3_000)
        val pixelsPerSecond = with(density) { 30.dp.toPx() }
        val travel = fullWidth + shownWidth / 3f
        val durationMillis = (travel / pixelsPerSecond * 1_000f)
            .roundToLong().coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        scroll.animateTo(
            travel,
            tween(durationMillis, easing = LinearEasing),
        )
        // The following copy is already at the starting point at travel, so resetting is seamless.
        scroll.snapTo(0f)
    }
    Text(
        text = text,
        style = style,
        maxLines = 1,
        softWrap = false,
        color = color,
        onTextLayout = { fullWidth = it.size.width },
        modifier = modifier
            .onSizeChanged { shownWidth = it.width }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                if (fullWidth <= size.width + 0.5f || size.width <= 0f) {
                    drawContent()
                    return@drawWithContent
                }
                val travel = fullWidth + size.width / 3f
                val position = scroll.value.coerceIn(0f, travel)
                clipRect {
                    translate(left = if (rtl) position else -position) { this@drawWithContent.drawContent() }
                    if (position > fullWidth - size.width) {
                        translate(left = if (rtl) position - travel else travel - position) {
                            this@drawWithContent.drawContent()
                        }
                    }
                }
                // Both fades reach zero exactly at the start/end of this same scroll position.
                val edge = 0.18f
                val fadeIn = (minOf(position, travel - position) / (size.width * edge)).coerceIn(0f, 1f)
                val fade = if (rtl) Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.18f to Color.Black,
                    (1f - edge) to Color.Black,
                    1f to Color.Black.copy(alpha = 1f - fadeIn),
                ) else Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 1f - fadeIn),
                    edge to Color.Black,
                    (1f - edge) to Color.Black,
                    1f to Color.Transparent,
                )
                drawRect(brush = fade, blendMode = BlendMode.DstIn)
            }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                layout(
                    width = placeable.width.coerceIn(constraints.minWidth, constraints.maxWidth),
                    height = placeable.height.coerceIn(constraints.minHeight, constraints.maxHeight),
                ) {
                    placeable.placeRelative(0, 0)
                }
            },
    )
}

/** Shared with the lyrics page, so its repeat/like pair matches the player's exactly. */
@Composable
fun PressScaleActionButton(
    icon: Int,
    tint: Color,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    boldIcon: Boolean = false,
    badgeText: String? = null,
    hasShadow: Boolean = false,
    size: androidx.compose.ui.unit.Dp = 34.dp,
    hapticPattern: com.mochyy.mochymusic.ui.player.ipod.IpodHaptics.Interaction = com.mochyy.mochymusic.ui.player.ipod.IpodHaptics.Interaction.SELECT,
) {
    val interactionTick = com.mochyy.mochymusic.ui.component.rememberInteractionHaptic(hapticPattern)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.54f, stiffness = 720f),
        label = "pressScaleActionButton"
    )

    // the tap is taken on a box that holds still and the press only shrinks what's drawn inside it, with the click on the shrinking layer its bounds shrank under a resting finger and on some screens a tap near the edge was dropped, the chevron that wouldn't open on some phones
    Box(
        modifier = modifier
            .size(size)
            .clickable(
                indication = RemoteFocus,
                interactionSource = interactionSource,
                onClick = { interactionTick(); onClick() }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { scaleX = scale; scaleY = scale }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (hasShadow) Modifier.shadow(elevation = 6.dp, shape = CircleShape, clip = false)
                        else Modifier
                    )
                    .clip(CircleShape)
                    .background(containerColor)
            ) {

                if (boldIcon) {
                    androidx.compose.foundation.Image(
                        painter = painterResource(icon),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(tint),
                        modifier = Modifier
                            .size(18.dp)
                            .offset(x = 0.45.dp)
                    )
                }
                androidx.compose.foundation.Image(
                    painter = painterResource(icon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(tint),
                    modifier = Modifier.size(18.dp)
                )
            }
            // outside the round clip, sitting on the rim: inside it the circle cut the 1 in half
            if (badgeText != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                        .size(12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(tint)
                ) {
                    Text(
                        text = badgeText,
                        color = Color.Black,
                        fontSize = 7.sp,
                        lineHeight = 7.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}
