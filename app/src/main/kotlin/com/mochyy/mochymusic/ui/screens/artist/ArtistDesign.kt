// the artist page's own pieces, the banner with apple's motion over youtube's photo, the round photo and name or logo, the play, like and subscribe row, the release card that slides over to the bio, and the top bar

package com.mochyy.mochymusic.ui.screens.artist

import android.graphics.Shader
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.BlurDirection
import com.mochyy.mochymusic.ui.component.BlurEffectCache
import com.mochyy.mochymusic.ui.component.BoneColor
import com.mochyy.mochymusic.ui.component.DownscaledBlur
import com.mochyy.mochymusic.ui.component.damageBoundary
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.ProgressiveGlassBackground
import com.mochyy.mochymusic.ui.component.ScrollAwayCover
import com.mochyy.mochymusic.ui.component.containerTransformSource
import com.mochyy.mochymusic.ui.component.detail.CircleAction
import com.mochyy.mochymusic.ui.component.detail.PillContent
import com.mochyy.mochymusic.ui.component.detail.PillFill
import com.mochyy.mochymusic.ui.component.detail.PlayPill
import com.mochyy.mochymusic.ui.component.detail.PlaylistInset
import com.mochyy.mochymusic.ui.component.detail.PlaylistStatsStyle
import com.mochyy.mochymusic.ui.component.detail.PlaylistTracking
import com.mochyy.mochymusic.ui.component.detail.SectionTitleStyle
import com.mochyy.mochymusic.ui.component.detail.TrackShape
import com.mochyy.mochymusic.ui.component.detail.TrackSubtitleStyle
import com.mochyy.mochymusic.ui.component.detail.TrackTitleStyle
import com.mochyy.mochymusic.ui.component.lookCover
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.player.CanvasArtworkPlayer
import com.mochyy.mochymusic.ui.screens.search.SearchAvatar
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.FlickerEasing
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.squarable
import com.mochyy.mochymusic.viewmodels.ArtistRelease
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import com.mochyy.mochymusic.ui.utils.stableStatusBarsPadding
import com.mochyy.mochymusic.ui.component.RemoteFocus

// the round photo sits this far down the banner, and the page's header starts there
internal const val ArtistAvatarAt = 0.45f
internal val ArtistAvatarSize = 96.dp

private val ArtistNameStyleCache = com.mochyy.mochymusic.ui.theme.headingTextStyle(
    TextStyle(fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = PlaylistTracking),
)
internal val ArtistNameStyle: TextStyle get() = ArtistNameStyleCache.current()

private val ArtistBarTitleStyleCache = com.mochyy.mochymusic.ui.theme.headingTextStyle(
    TextStyle(fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 22.sp, letterSpacing = (-0.04).em),
)
private val ArtistBarTitleStyle: TextStyle get() = ArtistBarTitleStyleCache.current()

private val CardLabelStyleCache = com.mochyy.mochymusic.ui.theme.globalTextStyle(
    TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = (-0.02).em),
)
private val CardLabelStyle: TextStyle get() = CardLabelStyleCache.current()

private val AboutTitleStyleCache = com.mochyy.mochymusic.ui.theme.headingTextStyle(
    TextStyle(fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 25.sp, letterSpacing = (-0.04).em),
)
internal val AboutTitleStyle: TextStyle get() = AboutTitleStyleCache.current()

private val AboutBodyStyleCache = com.mochyy.mochymusic.ui.theme.globalTextStyle(
    TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = (-0.01).em),
)
internal val AboutBodyStyle: TextStyle get() = AboutBodyStyleCache.current()

private val ArtistCardShape by squarable { RoundedCornerShape(22.dp) }

// the banner pinned behind the list, the youtube photo is there from the first frame with apple's still and loop fading in over it so nothing pops, the media is recorded once and drawn blurred into top and bottom bands like home's hero and rides up, zooms and softens with the scroll
@Composable
internal fun ArtistBanner(
    photoUrl: String?,
    stillUrl: String?,
    motionUrl: String?,
    playMotion: () -> Boolean,
    edgeBlur: Boolean,
    height: Dp,
    scrollProgress: () -> Float,
    background: State<Color>,
) {
    val context = LocalContext.current
    val mediaLayer = rememberGraphicsLayer()
    val photoRequest = remember(photoUrl) {
        ImageRequest.Builder(context).data(photoUrl).crossfade(250).build()
    }
    var stillShown by remember(stillUrl) { mutableStateOf(false) }
    val stillAlpha by animateFloatAsState(
        targetValue = if (stillShown) 1f else 0f,
        animationSpec = tween(450),
        label = "artistStill",
    )
    // only a flip of the answer recomposes here, not each change of the scroll or the player sheet behind it
    val latestPlayMotion = rememberUpdatedState(playMotion)
    val motionPlaying by remember { derivedStateOf { latestPlayMotion.value() } }

    ScrollAwayCover(
        progress = scrollProgress,
        follow = -0.8f,
        // the loop is still once the page moves, so the soft copy blurs a still frame
        softFrom = 0.02f,
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        // each video frame would repaint the whole window and both glass bars; bounded, only the banner repaints
        Box(modifier = Modifier.fillMaxSize().damageBoundary()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (edgeBlur) {
                            Modifier.drawWithContent {
                                mediaLayer.record { this@drawWithContent.drawContent() }
                                drawLayer(mediaLayer)
                            }
                        } else {
                            Modifier
                        }
                    )
            ) {
                if (photoUrl != null) {
                    AsyncImage(
                        model = photoRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.lookCover().fillMaxSize(),
                    )
                }
                if (stillUrl != null && stillUrl != photoUrl) {
                    AsyncImage(
                        model = stillUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onSuccess = { stillShown = true },
                        modifier = Modifier.lookCover()
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = stillAlpha
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                            },
                    )
                }
                if (motionUrl != null) {
                    CanvasArtworkPlayer(
                        primaryUrl = motionUrl,
                        fallbackUrl = null,
                        isPlaying = motionPlaying,
                        modifier = Modifier.lookCover().fillMaxSize(),
                    )
                }
            }
            if (edgeBlur) {
                BannerBlurBand(mediaLayer, atTop = true, heightFraction = 0.4f, radius = 22f)
                BannerBlurBand(mediaLayer, atTop = false, heightFraction = 0.55f, radius = 30f)
            }
            BannerScrims(background)
        }
    }
}

@Composable
private fun BoxScope.BannerBlurBand(
    mediaLayer: GraphicsLayer,
    atTop: Boolean,
    heightFraction: Float,
    radius: Float,
) {
    val mask = remember(atTop) {
        if (atTop) {
            Brush.verticalGradient(0f to Color.Black, 0.35f to Color.Black.copy(alpha = 0.85f), 1f to Color.Transparent)
        } else {
            Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Black.copy(alpha = 0.85f), 1f to Color.Black)
        }
    }
    // high quality on android 13+ grows the blur toward the edge in one pass; a faded fixed blur bloomed around bright parts
    val smooth = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
        com.mochyy.mochymusic.ui.component.LocalBlurQuality.current == com.mochyy.mochymusic.constants.BlurQuality.HIGH
    DownscaledBlur(
        radius = { BlurEffectCache.effectiveRadius(radius) },
        tileMode = Shader.TileMode.CLAMP,
        mask = mask,
        growDown = if (smooth) !atTop else null,
        modifier = Modifier
            .align(if (atTop) Alignment.TopCenter else Alignment.BottomCenter)
            .fillMaxWidth()
            .fillMaxHeight(heightFraction),
    ) { fullSize ->
        val dy = if (atTop) 0f else fullSize.height - mediaLayer.size.height.toFloat()
        translate(top = dy) { drawLayer(mediaLayer) }
    }
}

/** a little dim for the white text, darker under the status bar, and the foot sinking into the page */
@Composable
private fun BoxScope.BannerScrims(background: State<Color>) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val h = size.height
                val top = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.5f),
                    1f to Color.Transparent,
                    endY = h * 0.3f,
                )
                onDrawBehind {
                    val bg = background.value
                    drawRect(Color.Black.copy(alpha = 0.14f))
                    drawRect(top, size = Size(size.width, h * 0.3f))
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.5f to bg.copy(alpha = 0.55f),
                            0.82f to bg.copy(alpha = 0.92f),
                            1f to bg,
                            startY = h * 0.42f,
                            endY = h,
                        ),
                        topLeft = Offset(0f, h * 0.42f),
                        size = Size(size.width, h * 0.58f),
                    )
                }
            }
    )
}

/** the round YouTube photo, a bone until it loads */
@Composable
internal fun ArtistAvatar(url: String?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(ArtistAvatarSize)
            .clip(CircleShape)
            .background(BoneColor),
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.lookCover().fillMaxSize(),
            )
        }
    }
}

// the artist's name or apple's drawing of it when there is one, the logo is fitted inside 260dp by 72dp at its own proportions and the name stays until the logo has loaded
@Composable
internal fun ArtistName(
    name: String,
    logoUrl: String?,
    logoAspect: Float?,
    modifier: Modifier = Modifier,
) {
    var logoLoaded by remember(logoUrl) { mutableStateOf(false) }
    // under a theme that flickers, the drawing comes on like an old screen catching instead of a plain fade
    val logoAlpha by animateFloatAsState(
        if (logoLoaded) 1f else 0f,
        if (LookTheme.flickerMotion) tween(520, easing = FlickerEasing) else tween(350),
        label = "artistLogo",
    )
    Box(modifier = modifier.animateContentSize(spring(dampingRatio = 0.9f, stiffness = 380f))) {
        if (logoUrl != null) {
            val aspect = (logoAspect ?: 3f).coerceIn(0.6f, 12f)
            val width = min(260.dp, 72.dp * aspect)
            AsyncImage(
                model = logoUrl,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                onSuccess = { logoLoaded = true },
                modifier = Modifier.lookCover()
                    .size(width = width, height = width / aspect)
                    .graphicsLayer { alpha = logoAlpha },
            )
        }
        if (!logoLoaded) {
            Text(
                text = name,
                style = ArtistNameStyle,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "12.3M subscribers · 21.4M monthly audience" */
@Composable
internal fun artistStats(subscribers: String?, monthly: String?): String {
    return listOfNotNull(
        subscribers?.trim()?.takeIf { it.isNotEmpty() }?.let { text ->
            if (text.any { it.isLetter() && it !in "KMBkmb" }) text else stringResource(R.string.platform_artist_subscribers, text)
        },
        monthly?.trim()?.takeIf { it.isNotEmpty() }?.let { text ->
            if (text.count { it.isLetter() } > 2) text else stringResource(R.string.platform_artist_monthly_listeners, text)
        },
    ).joinToString(" · ")
}

// play and the heart, signed in to youtube a subscribe pill joins them and play gives up its label to make room, the pill shrinks to a round button and the new one grows in beside it
@Composable
internal fun ArtistActions(
    isPlaying: Boolean,
    liked: Boolean,
    subscribed: Boolean?,
    showSubscribe: Boolean,
    onPlay: () -> Unit,
    onLike: () -> Unit,
    onSubscribe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        if (showSubscribe) {
            CircleAction(
                icon = if (isPlaying) R.drawable.ic_untitled_pause else R.drawable.ic_untitled_play,
                contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                onClick = onPlay,
            )
        } else {
            PlayPill(isPlaying = isPlaying, onClick = onPlay)
        }
        Spacer(Modifier.width(if (showSubscribe) 4.dp else 9.dp))
        CircleAction(
            icon = if (liked) R.drawable.ic_untitled_heart else R.drawable.ic_untitled_heart_unfill,
            contentDescription = stringResource(if (liked) R.string.liked else R.string.like),
            onClick = onLike,
        )
        AnimatedVisibility(
            visible = showSubscribe,
            enter = expandHorizontally(spring(dampingRatio = 0.8f, stiffness = 420f)) + fadeIn(tween(160)),
            exit = shrinkHorizontally(tween(180)) + fadeOut(tween(120)),
        ) {
            Row {
                Spacer(Modifier.width(9.dp))
                SubscribePill(subscribed = subscribed == true, onClick = onSubscribe)
            }
        }
    }
}

@Composable
private fun SubscribePill(subscribed: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val fill by androidx.compose.animation.animateColorAsState(
        if (subscribed) Color.White.copy(alpha = 0.16f) else PillFill,
        tween(220),
        label = "subscribeFill",
    )
    val content = if (subscribed) Color.White else PillContent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .pressBounce(interaction)
            .height(33.dp)
            .clip(RoundedCornerShape(50))
            .drawBehind { drawRect(fill) }
            .border(1.dp, Color.White.copy(alpha = if (subscribed) 0.22f else 0f), RoundedCornerShape(50))
            .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onClick)
            .animateContentSize(spring(dampingRatio = 0.7f, stiffness = 500f))
            .padding(start = 14.dp, end = 17.dp)
    ) {
        Icon(
            painter = painterResource(if (subscribed) R.drawable.subscribed else R.drawable.subscribe),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = stringResource(if (subscribed) R.string.subscribed else R.string.subscribe),
            style = TrackTitleStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
            color = content,
        )
    }
}

// the release card and a swipe right to the bio, the next card peeks in at the edge so it's plain there's more, and a tap on the bio card goes down to the full text at the foot of the page
@Composable
internal fun ArtistReleasePager(
    release: ArtistRelease?,
    bio: String?,
    artistName: String,
    releaseSaved: Boolean,
    isReleasePlaying: Boolean,
    onReleaseClick: () -> Unit,
    onReleasePlay: () -> Unit,
    onReleaseSave: () -> Unit,
    onBioClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pages = buildList {
        if (release != null) add(0)
        if (!bio.isNullOrBlank()) add(1)
    }
    if (pages.isEmpty()) return
    val pagerState = rememberPagerState { pages.size }
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(start = PlaylistInset - 3.dp, end = if (pages.size > 1) 44.dp else PlaylistInset - 3.dp),
        pageSpacing = 12.dp,
        verticalAlignment = Alignment.Top,
        modifier = modifier.fillMaxWidth(),
    ) { index ->
        when (pages[index]) {
            0 -> ReleaseCard(
                release = release!!,
                saved = releaseSaved,
                isPlaying = isReleasePlaying,
                onClick = onReleaseClick,
                onPlay = onReleasePlay,
                onSave = onReleaseSave,
            )
            else -> BioCard(name = artistName, bio = bio.orEmpty(), onClick = onBioClick)
        }
    }
}

@Composable
private fun ArtistCard(onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(98.dp)
            .clip(ArtistCardShape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.13f), ArtistCardShape)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        content = content,
    )
}

@Composable
private fun ReleaseCard(
    release: ArtistRelease,
    saved: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onSave: () -> Unit,
) {
    ArtistCard(onClick = onClick) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = release.label,
                    style = CardLabelStyle,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (release.dateLabel != null) {
                    Text(
                        text = release.dateLabel,
                        style = PlaylistStatsStyle,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        // the album opens growing out of this cover, as from Home
                        .containerTransformSource(
                            key = release.album?.let { "album-${it.id}" },
                            cornerRadius = 9.dp,
                            coverUrl = release.thumbnailUrl,
                        )
                        .clip(TrackShape)
                        .background(BoneColor)
                ) {
                    AsyncImage(
                        model = release.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.lookCover().fillMaxSize(),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 11.dp)
                ) {
                    Text(
                        text = release.title,
                        style = TrackTitleStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = release.subtitle,
                        style = TrackSubtitleStyle,
                        color = Color.White.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                CircleAction(
                    icon = if (isPlaying) R.drawable.ic_untitled_pause else R.drawable.ic_untitled_play,
                    contentDescription = stringResource(R.string.play),
                    onClick = onPlay,
                )
                if (release.album != null) {
                    Spacer(Modifier.width(4.dp))
                    CircleAction(
                        icon = if (saved) R.drawable.library_add_check else R.drawable.add,
                        contentDescription = stringResource(if (saved) R.string.pc_in_library else R.string.add_to_library),
                        onClick = onSave,
                    )
                }
            }
        }
    }
}

@Composable
private fun BioCard(name: String, bio: String, onClick: () -> Unit) {
    ArtistCard(onClick = onClick) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = stringResource(R.string.artist_about, name),
                style = CardLabelStyle,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = bio,
                style = AboutBodyStyle.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = Color.White.copy(alpha = 0.74f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// the top songs lien opens the shelf's own page and the dots open a small menu of what the old header buttons did, shuffle, radio and the link
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ArtistShelfTitle(
    title: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    menu: (@Composable (dismiss: () -> Unit) -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(start = PlaylistInset - 4.dp, end = PlaylistInset),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = onClick != null) { onClick?.invoke() }
                .padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Text(text = title, style = SectionTitleStyle, color = Color.White, maxLines = 1)
            if (menu == null && onClick != null) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (menu != null) {
            Box {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable { menuOpen = true }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.more_horiz),
                        contentDescription = stringResource(R.string.more_label),
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(18.dp),
                    )
                }
                com.mochyy.mochymusic.ui.component.LookDropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    defaultShape = RoundedCornerShape(18.dp),
                    defaultContainerColor = Color(0xFF1E1F23),
                ) {
                    menu { menuOpen = false }
                }
            }
            if (onClick != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClick)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = stringResource(R.string.platform_artist_see_all),
                        tint = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ArtistMenuItem(text: String, icon: Int, onClick: () -> Unit) {
    val ink = com.mochyy.mochymusic.ui.theme.LookTheme.ink ?: Color.White
    DropdownMenuItem(
        text = { Text(text = text, style = TrackTitleStyle, color = ink) },
        leadingIcon = {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = ink.copy(alpha = 0.8f),
                modifier = Modifier.size(18.dp),
            )
        },
        onClick = onClick,
    )
}

// the bar over the page, at rest the back button and your avatar on the banner, once the name has gone under it it frosts over and the name settles in beside the back button
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ArtistTopBar(
    glassState: GlassState,
    morph: () -> Float,
    title: String,
    background: State<Color>,
    profileImage: String?,
    onBackClick: () -> Unit,
    onBackLongClick: () -> Unit,
    onProfileClick: () -> Unit,
) {
    val density = LocalDensity.current
    val showChrome by remember { derivedStateOf { morph() > 0.01f } }
    val statusBarTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()

    Box(modifier = Modifier.fillMaxWidth()) {
        if (showChrome) {
            ProgressiveGlassBackground(
                state = glassState,
                maxBlurRadius = { 34f * morph().coerceIn(0f, 1f) },
                tint = background.value.copy(alpha = 0.4f),
                foundationColor = background.value,
                direction = BlurDirection.BottomToTop,
                steps = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(statusBarTop + 96.dp)
                    .graphicsLayer { alpha = morph().coerceIn(0f, 1f) }
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .stableStatusBarsPadding()
                .padding(top = 6.dp)
                .height(47.dp)
                .padding(start = 26.dp, end = 28.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .drawBehind {
                        val m = morph().coerceIn(0f, 1f)
                        drawCircle(Color.Black.copy(alpha = 0.28f + 0.1f * m))
                    }
                    .combinedClickable(onClick = onBackClick, onLongClick = onBackLongClick)
            ) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back_ios),
                    contentDescription = stringResource(R.string.back_button_desc),
                    tint = Color.White,
                    modifier = Modifier
                        .size(16.dp)
                        .offset(x = 2.dp),
                )
            }
            Text(
                text = title,
                style = ArtistBarTitleStyle,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 12.dp)
                    .graphicsLayer {
                        val m = morph()
                        alpha = m.coerceIn(0f, 1f)
                        translationY = with(density) { 10.dp.toPx() } * (1f - m)
                    },
            )
            SearchAvatar(imageUrl = profileImage, onClick = onProfileClick, size = 32.dp)
        }
    }
}

/** stand-ins for the header while YouTube answers */
@Composable
internal fun ArtistHeaderBones(modifier: Modifier = Modifier) {
    com.mochyy.mochymusic.ui.component.BonesHost(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = PlaylistInset - 4.dp)) {
            com.mochyy.mochymusic.ui.component.Bone(width = ArtistAvatarSize, height = ArtistAvatarSize, shape = CircleShape)
            Spacer(Modifier.height(16.dp))
            com.mochyy.mochymusic.ui.component.Bone(width = 190.dp, height = 30.dp)
            Spacer(Modifier.height(8.dp))
            com.mochyy.mochymusic.ui.component.Bone(width = 150.dp, height = 10.dp)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                com.mochyy.mochymusic.ui.component.Bone(width = 92.dp, height = 33.dp, shape = RoundedCornerShape(50))
                com.mochyy.mochymusic.ui.component.Bone(width = 33.dp, height = 33.dp, shape = CircleShape)
            }
        }
    }
}
