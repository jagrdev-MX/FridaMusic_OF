// RecapScenes.kt

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.resize
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// shared

/** everything a scene needs to know about the screen it's drawn on */
@Immutable
internal class SceneFrame(
    val geo: StoryGeometry,
    val topSafe: Dp,
    val bottomSafe: Dp,
    /** the closing page's card, the same size and left edge as the mochy page's card */
    val cardLeft: Float,
    val cardWidth: Float,
)

/** the concept's 401 x 874 frame, put on the real screen */
@Immutable
internal class Mock(val w: Float, val h: Float) {
    fun x(v: Float): Float = v / 401f * w
    fun y(v: Float): Float = v / 874f * h
    fun s(v: Float): Float = v / 401f * w
}

// every picture in the recap is fetched at one size, so the prefetch and the export warm the very same files
internal const val RecapArtPx = 720
internal fun recapArt(url: String?): String? = url?.resize(RecapArtPx, RecapArtPx)

// how big each kind of picture is decoded: a big hero, the tiles and circles, the blurred stream, the little list ones
internal const val ArtFull = 720
internal const val ArtTile = 480
internal const val ArtStream = 240
internal const val ArtSmall = 160

internal fun editorialText(
    sizeSp: Float,
    weight: FontWeight = FontWeight.Bold,
    color: Color = Color.White,
    trackingEm: Float = -0.035f,
    lineHeightRatio: Float = 1.08f,
) = TextStyle(
    fontFamily = InterFontFamily,
    fontWeight = weight,
    fontSize = sizeSp.sp,
    lineHeight = (sizeSp * lineHeightRatio).sp,
    letterSpacing = (sizeSp * trackingEm).sp,
    color = color,
)

internal fun formatNumber(value: Long): String = NumberFormat.getIntegerInstance(Locale.getDefault()).format(value)

/** puts a child at the parent's top-left so its graphicsLayer translation is where it goes on screen */
internal fun Modifier.placeOrigin(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(p.width, p.height) { p.place(0, 0) }
}

/** like [placeOrigin], but as wide as it likes, so a big word can run off the screen and still know its own width */
internal fun Modifier.placeFree(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = Constraints.Infinity))
    layout(p.width.coerceAtMost(constraints.maxWidth), p.height) { p.place(0, 0) }
}

/** a blur on the thing itself while it moves in or out; nothing at rest */
internal fun GraphicsLayerScope.motionBlur(radius: Float) {
    renderEffect = softElementBlur(radius)
}

/** directional horizontal motion blur, optimized & quantized for fast side-to-side sweeps */
internal fun GraphicsLayerScope.motionBlurX(radius: Float) {
    renderEffect = directionalBlurX(radius)
}

/** directional vertical motion blur for upward/downward slides */
internal fun GraphicsLayerScope.motionBlurY(radius: Float) {
    renderEffect = directionalBlurY(radius)
}

@Composable
internal fun RecapArtwork(
    url: String?,
    decodePx: Int,
    shape: Shape,
    modifier: Modifier = Modifier,
    fallbackTint: Color = Color(0x30FFFFFF),
) {
    val context = LocalContext.current
    val request = remember(url, decodePx) { ImageRequest.Builder(context).data(recapArt(url)).size(decodePx).build() }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        placeholder = ColorPainter(fallbackTint),
        error = ColorPainter(fallbackTint),
        modifier = modifier
            .clip(shape)
            .background(fallbackTint),
    )
}

/** routes a chapter to its scene; [progress] is read only in draw and layer lambdas */
@Composable
internal fun RecapChapterContent(
    chapter: RecapChapter,
    bundle: RecapBundle,
    progress: () -> Float,
    fluidSeconds: () -> Float,
    frame: SceneFrame,
    receiptScrollState: ScrollState = rememberScrollState(),
    onReceiptInteracting: (Boolean) -> Unit = {},
    interactive: Boolean = true,
) {
    val seconds = { progress() * chapter.durationSec }
    when (chapter) {
        RecapChapter.HELLO, RecapChapter.JOURNEY, RecapChapter.MONTH, RecapChapter.WEEKDAY ->
            GreyChapterScene(chapter, bundle.story, frame.geo, seconds, fluidSeconds)
        RecapChapter.MONTH_MINUTES -> {
            // the weekday page and the avatar are still leaving as the minutes come in
            GreyChapterScene(chapter, bundle.story, frame.geo, seconds, fluidSeconds)
            MonthMinutesScene(bundle, progress)
        }
        RecapChapter.TOP_ARTIST -> TopArtistScene(bundle, progress, fluidSeconds)
        RecapChapter.TOP_ARTISTS_LIST -> TopArtistsListScene(bundle, progress)
        RecapChapter.TOP_SONG -> TopSongScene(bundle, progress, fluidSeconds)
        RecapChapter.TOP_GENRE -> TopGenreScene(bundle, progress)
        RecapChapter.TOP_GENRES_LIST -> TopGenresListScene(bundle, progress)
        RecapChapter.RECEIPT -> RecapReceiptScene(
            bundle = bundle,
            progress = progress,
            topSafe = frame.topSafe,
            bottomSafe = frame.bottomSafe,
            scrollState = receiptScrollState,
            onInteracting = onReceiptInteracting,
            interactive = interactive,
        )
        RecapChapter.END -> EndScene(bundle.story, frame.geo, frame.cardLeft, frame.cardWidth, seconds)
    }
}

// ---------------------------------------------------------------------------------------------
// the column of artist circles, shared by the minutes page's last beat and the artist page's first

// slot k shows artist (k - HeroSlot) mod n, so this slot is always #1
private const val HeroSlot = 6

// how far the column already rolled by the end of MONTH_MINUTES, handing off seamlessly to TOP_ARTIST
private const val ArtistBridgeRoll = 2.15f

// how far the column rolls until #1 reaches vertical centre (m.y(420f))
private const val HeroRoll = HeroSlot - 1f

// when #1 arrives at vertical centre in TOP_ARTIST and begins peeling out to stay
private const val ArtistPickT = 0.28f

/** continuous roll during the MONTH_MINUTES bridge: eases up to the exact velocity TOP_ARTIST continues at */
private fun artistBridgeRoll(t: Float): Float {
    val u = seg(t, 0.70f, 1.0f)
    val v = ArtistBridgeRoll / 0.875f
    return if (u < 0.25f) v * u * u / 0.5f else v * (u - 0.125f)
}

/** continuous non-stop roll during TOP_ARTIST: never pauses or stops even after #1 is picked */
private fun topArtistRoll(t: Float): Float =
    ArtistBridgeRoll + t * ((HeroRoll - ArtistBridgeRoll) / ArtistPickT)

/** C1-smooth catch so #1 rides the live stream, then gently decelerates to rest right as it peels out */
private fun smoothCatch(x: Float): Float = when {
    x <= 0.72f -> x
    x >= 1.28f -> 1f
    else -> 1f - (1.28f - x) * (1.28f - x) / (2f * 0.56f)
}

/** slot [k]'s centre with the column scrolled by [roll] slots and bent into an arc by [spread] */
private fun artistSlot(k: Int, roll: Float, spread: Float, m: Mock, into: FloatArray) {
    val pitch = lerpF(m.s(171f), m.s(185f), spread)
    val cy = m.y(420f) + (k - 1 - roll) * pitch
    val dy = (cy - m.y(420f)) / m.h
    into[0] = m.x(297f) + spread * 0.58f * m.w * dy * dy
    into[1] = cy
}

private fun RecapStoryData.artistInSlot(k: Int): RecapArtist? =
    artists.takeIf { it.isNotEmpty() }?.let { it[Math.floorMod(k - HeroSlot, it.size)] }

@Composable
private fun AgainLines(modifier: Modifier) {
    Column(modifier = modifier) {
        Text(stringResource(R.string.rc_new_again_line1), style = editorialText(28f), maxLines = 1, softWrap = false)
        Text(stringResource(R.string.rc_new_again_line2), style = editorialText(28f), maxLines = 1, softWrap = false)
    }
}

@Immutable
private class MonthStreamItem(
    val url: String?,
    val isCircle: Boolean,
    val sizeMock: Float,
    val yMock: Float,
)

private fun buildMonthStream(story: RecapStoryData): List<MonthStreamItem> {
    val songUrls = story.songs.mapNotNull { it.thumbnailUrl }.distinct()
    val artistUrls = story.artists.mapNotNull { it.thumbnailUrl }.distinct()
    if (songUrls.isEmpty() && artistUrls.isEmpty()) return emptyList()
    fun songAt(idx: Int): String? =
        songUrls.takeIf { it.isNotEmpty() }?.let { it[idx % it.size] } ?: artistUrls.getOrNull(idx % artistUrls.size)
    fun artistAt(idx: Int): String? =
        artistUrls.takeIf { it.isNotEmpty() }?.let { it[idx % it.size] } ?: songUrls.getOrNull(idx % songUrls.size)
    // organic staggered rhythm matching the concept: rounded song covers mixed with circular artist profiles
    return listOf(
        MonthStreamItem(songAt(0), isCircle = false, sizeMock = 126f, yMock = 382f),
        MonthStreamItem(songAt(1), isCircle = false, sizeMock = 134f, yMock = 434f),
        MonthStreamItem(artistAt(0), isCircle = true, sizeMock = 140f, yMock = 342f),
        MonthStreamItem(songAt(2), isCircle = false, sizeMock = 128f, yMock = 418f),
        MonthStreamItem(artistAt(1), isCircle = true, sizeMock = 130f, yMock = 358f),
        MonthStreamItem(songAt(3), isCircle = false, sizeMock = 134f, yMock = 436f),
        MonthStreamItem(artistAt(2), isCircle = true, sizeMock = 126f, yMock = 374f),
    )
}

// ---------------------------------------------------------------------------------------------
// minutes: "This october" -> flowing profiles & covers -> the minutes -> "Again and again."

@Composable
private fun MonthMinutesScene(bundle: RecapBundle, progress: () -> Float) {
    val story = bundle.story
    val totalMinutes = (story.stats.totalMs / 60_000L).coerceAtLeast(1L)
    val minutes = remember(totalMinutes) { formatNumber(totalMinutes) }
    val streamItems = remember(story) { buildMonthStream(story) }
    // the circles and "Again" lead into the artist page, so they only come when there is one
    val bridge = story.heroArtist != null
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val m = Mock(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())

        // flowing top artist profiles & song covers: tight on entry from right, loosening as they sweep left, then gone
        streamItems.forEachIndexed { i, item ->
            key("stream$i") {
                val itemPx = m.s(item.sizeMock)
                val itemDp = with(density) { itemPx.toDp() }
                val shape = if (item.isCircle) CircleShape else cachedRecapCornerShape(m.s(26f))
                RecapArtwork(
                    url = item.url,
                    decodePx = ArtStream,
                    shape = shape,
                    modifier = Modifier
                        .requiredSize(itemDp)
                        .placeOrigin()
                        .graphicsLayer {
                            val t = progress()
                            val flow = seg(t, 0.25f, 0.66f)
                            if (flow <= 0.001f || flow >= 0.999f) {
                                alpha = 0f
                                renderEffect = null
                                return@graphicsLayer
                            }
                            val spread = smootherStep(seg(t, 0.26f, 0.62f))
                            val gap = lerpF(m.s(106f), m.s(210f), spread)
                            val travel = lerpF(flow, AppleEaseInOut.transform(flow), 0.42f)
                            val headX = lerpF(m.w + m.s(90f), -m.s(1480f), travel)
                            val x = headX + i * gap
                            if (x > m.w + m.s(48f) || x + itemPx < -m.s(48f)) {
                                alpha = 0f
                                renderEffect = null
                                return@graphicsLayer
                            }
                            val y = m.y(item.yMock) + (if (i % 2 == 0) -1f else 1f) * spread * m.s(12f)
                            translationX = x
                            translationY = y
                            val sc = lerpF(0.92f, 1.04f, spread)
                            scaleX = sc
                            scaleY = sc
                            val leftFade = seg(x + itemPx, -m.s(36f), m.s(96f))
                            val rightFade = seg(m.w + m.s(36f) - x, 0f, m.s(104f))
                            alpha = 0.78f * leftFade * rightFade
                            val edgeBoost = (1f - seg(flow, 0.14f, 0.34f)) + seg(flow, 0.68f, 0.94f)
                            motionBlurX((12f + 9f * edgeBoost).coerceAtMost(24f))
                        },
                )
            }
        }

        Text(
            text = stringResource(R.string.rc_new_this),
            style = editorialText(38f),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .placeFree()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.05f, 0.26f)
                    val leave = morphSeg(t, 0.30f, 0.46f)
                    translationX = lerpF(m.x(62f) + m.w * 0.5f, m.x(62f), enter) - leave * m.w * 0.18f
                    translationY = m.y(500f)
                    alpha = enter * (1f - smootherStep(seg(t, 0.30f, 0.45f)))
                    motionBlurX((1f - enter) * 14f + leave * 12f)
                },
        )

        // the month: comes in under "This", stays at the same vertical line while panning left so only its tail shows
        Text(
            text = story.monthName,
            style = editorialText(112f, FontWeight.ExtraBold, trackingEm = -0.045f, lineHeightRatio = 0.95f),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .placeFree()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.07f, 0.28f)
                    val pan = morphSeg(t, 0.32f, 0.60f)
                    val out = exitSeg(t, 0.70f, 0.88f)
                    val restX = m.x(62f)
                    // its tail ends at the same spot whatever the month, and a short one still tucks under the edge
                    val panX = minOf(m.x(334f) - size.width, -m.w * 0.08f)
                    translationX = lerpF(restX + m.w * 0.55f, restX, enter) + (panX - restX) * pan - out * m.w * 1.15f
                    translationY = m.y(552f)
                    alpha = enter * (1f - smootherStep(seg(t, 0.76f, 0.90f)))
                    motionBlurX((1f - enter) * 16f + out * 20f)
                },
        )

        // the minutes, hanging off the right edge, then drifting left out of focus
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .placeFree()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.36f, 0.60f)
                    val slide = morphSeg(t, 0.70f, 0.92f)
                    val restX = m.w * 1.13f - size.width
                    translationX = restX + (1f - enter) * m.w * 0.5f - slide * m.w * 0.82f
                    translationY = m.y(132f)
                    alpha = enter * (1f - 0.15f * slide) * (1f - smootherStep(seg(t, 0.88f, 0.99f)))
                    motionBlurX((1f - enter) * 16f + slide * 13f)
                },
        ) {
            OdometerText(
                text = minutes,
                style = editorialText(112f, FontWeight.ExtraBold, trackingEm = -0.045f, lineHeightRatio = 0.96f),
                progress = { seg(progress(), 0.38f, 0.65f) },
            )
            Text(
                text = stringResource(R.string.rc_new_minutes_unit),
                style = editorialText(36f, color = Color.White.copy(alpha = 0.75f)),
                maxLines = 1,
                softWrap = false,
            )
        }

        Column(
            modifier = Modifier
                .placeFree()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.40f, 0.60f)
                    val slide = morphSeg(t, 0.70f, 0.92f)
                    translationX = m.x(44f) + (1f - enter) * m.w * 0.38f - slide * m.w * 0.16f
                    translationY = m.y(706f)
                    alpha = enter * (1f - 0.2f * slide) * (1f - smootherStep(seg(t, 0.88f, 0.99f)))
                    motionBlurX((1f - enter) * 14f + slide * 13f)
                },
        ) {
            Text(stringResource(R.string.rc_new_you_listened_for), style = editorialText(24f, color = Color.White.copy(alpha = 0.72f)))
            Text(stringResource(R.string.rc_new_minutes_value, minutes), style = editorialText(24f, color = Color.White.copy(alpha = 0.72f)))
        }

        if (bridge) {
            AgainLines(
                Modifier
                    .placeFree()
                    .graphicsLayer {
                        val enter = smoothSeg(progress(), 0.72f, 0.92f)
                        translationX = lerpF(m.x(44f) + m.w * 0.58f, m.x(44f), enter)
                        translationY = m.y(495f)
                        alpha = enter
                        motionBlurX((1f - enter) * 16f)
                    },
            )
            val d = m.s(148f)
            val dDp = with(density) { d.toDp() }
            for (k in 0..HeroSlot) {
                key(k) {
                    val c = remember { FloatArray(2) }
                    RecapArtwork(
                        url = story.artistInSlot(k)?.thumbnailUrl,
                        decodePx = ArtTile,
                        shape = CircleShape,
                        modifier = Modifier
                            .requiredSize(dDp)
                            .placeOrigin()
                            .graphicsLayer {
                                val t = progress()
                                val roll = artistBridgeRoll(t)
                                artistSlot(k, roll, 0f, m, c)
                                if (c[1] + d < -40f || c[1] - d > m.h + 40f || t < 0.69f) {
                                    alpha = 0f
                                    renderEffect = null
                                    return@graphicsLayer
                                }
                                val staggerIdx = k.coerceAtMost(3)
                                val e = smoothSeg(t, 0.70f + staggerIdx * 0.03f, 0.88f + staggerIdx * 0.03f)
                                translationX = c[0] - d / 2f + (1f - e) * m.w * 0.52f
                                translationY = c[1] - d / 2f
                                val sc = 0.88f + 0.12f * e
                                scaleX = sc
                                scaleY = sc
                                alpha = e
                                motionBlurX((1f - e) * 14f)
                            },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// top artist: the column rolls non-stop, #1 peels out to stay, its first play, then its top song

@Composable
private fun TopArtistScene(bundle: RecapBundle, progress: () -> Float, fluidSeconds: () -> Float) {
    val story = bundle.story
    val hero = story.heroArtist ?: return
    val favSong = hero.topSong
    val heroMinutes = remember(hero.playTimeMs) { formatNumber((hero.playTimeMs / 60_000L).coerceAtLeast(1L)) }
    val firstPlay = remember(bundle.heroArtistFirstPlay, story.stats.range) {
        DateLong.format(bundle.heroArtistFirstPlay ?: story.stats.range.start)
    }
    val favPlays = favSong?.plays ?: hero.plays
    val density = LocalDensity.current
    val muted = Color.White.copy(alpha = 0.72f)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val m = Mock(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val d = m.s(148f)
        val dDp = with(density) { d.toDp() }
        fun spread(t: Float) = morphSeg(t, 0.04f, 0.27f)

        AgainLines(
            Modifier
                .placeFree()
                .graphicsLayer {
                    val t = progress()
                    val lift = morphSeg(t, 0f, 0.22f)
                    val exit = morphSeg(t, 0.25f, 0.36f)
                    translationX = m.x(44f)
                    translationY = lerpF(m.y(495f), m.y(108f), lift) - exit * m.h * 0.06f
                    alpha = 1f - smootherStep(seg(t, 0.25f, 0.35f))
                    motionBlurY(exit * 12f)
                },
        )

        // "Your ♥ artist" stays through the hero, its first play and its song
        Column(
            modifier = Modifier
                .placeFree()
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0.28f, 0.42f)
                    translationX = m.x(44f)
                    translationY = m.y(120f) + (1f - enter) * 30.dp.toPx()
                    alpha = enter
                    motionBlurY((1f - enter) * 10f)
                },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.rc_new_your), style = editorialText(56f, FontWeight.ExtraBold), maxLines = 1, softWrap = false)
                Icon(painter = painterResource(R.drawable.ic_heart), contentDescription = null, tint = Color.White, modifier = Modifier.size(46.dp))
            }
            Text(stringResource(R.string.rc_new_artist_label), style = editorialText(18f), maxLines = 1, softWrap = false)
        }

        // every other artist bubble keeps rolling non-stop upward along the arc, even as #1 detaches to stay
        for (k in 0..13) {
            if (k == HeroSlot) continue
            key(k) {
                val c = remember { FloatArray(2) }
                RecapArtwork(
                    url = story.artistInSlot(k)?.thumbnailUrl,
                    decodePx = ArtTile,
                    shape = CircleShape,
                    modifier = Modifier
                        .requiredSize(dDp)
                        .placeOrigin()
                        .graphicsLayer {
                            val t = progress()
                            val fadeOut = 1f - smootherStep(seg(t, 0.38f, 0.64f))
                            if (fadeOut <= 0.004f) {
                                alpha = 0f
                                renderEffect = null
                                return@graphicsLayer
                            }
                            val roll = topArtistRoll(t)
                            artistSlot(k, roll, spread(t), m, c)
                            if (c[1] + d < -40f || c[1] - d > m.h + 40f) {
                                alpha = 0f
                                renderEffect = null
                                return@graphicsLayer
                            }
                            val recede = morphSeg(t, 0.34f, 0.62f)
                            translationX = c[0] - d / 2f + recede * m.w * 0.24f
                            translationY = c[1] - d / 2f
                            val sc = 1f - 0.14f * recede
                            scaleX = sc
                            scaleY = sc
                            alpha = fadeOut
                            motionBlurY(recede * 6f)
                        },
                )
            }
        }

        // #1 is one picture all the way: rides the live stream, peels out into a big circle, then morphs into its top song
        val base = m.s(322f)
        val baseDp = with(density) { base.toDp() }
        val heroPos = remember { FloatArray(2) }
        Box(
            modifier = Modifier
                .requiredSize(baseDp)
                .placeOrigin()
                .graphicsLayer {
                    val t = progress()
                    val heroRoll = ArtistBridgeRoll + (HeroRoll - ArtistBridgeRoll) * smoothCatch(t / ArtistPickT)
                    artistSlot(HeroSlot, heroRoll, spread(t), m, heroPos)
                    val toCenter = morphSeg(t, 0.28f, 0.48f)
                    val toSquare = if (favSong != null) morphSeg(t, 0.72f, 0.88f) else 0f
                    val breathe = 1f + 0.012f * sin(fluidSeconds() * 1.9f) * toCenter * (1f - toSquare)
                    val cx = lerpF(lerpF(heroPos[0], m.x(203f), toCenter), m.x(196.5f), toSquare)
                    val cy = lerpF(lerpF(heroPos[1], m.y(419f), toCenter), m.y(424.5f), toSquare)
                    val now = lerpF(lerpF(d, base, toCenter), m.s(297f), toSquare) * breathe
                    translationX = cx - base / 2f
                    translationY = cy - base / 2f
                    scaleX = now / base
                    scaleY = now / base
                    shape = cachedRecapCornerShape(lerpF(0.5f, 0.135f, toSquare) * base)
                    clip = true
                    alpha = 1f
                },
        ) {
            if (favSong != null) {
                RecapArtwork(
                    url = favSong.thumbnailUrl ?: hero.thumbnailUrl,
                    decodePx = ArtFull,
                    shape = cachedRecapCornerShape(0f),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val toSquare = morphSeg(progress(), 0.72f, 0.88f)
                            val sc = lerpF(1.16f, 1f, toSquare)
                            scaleX = sc
                            scaleY = sc
                            alpha = toSquare
                        },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val toSquare = if (favSong != null) morphSeg(progress(), 0.72f, 0.88f) else 0f
                        val badge = 79f / 297f
                        val inset = 25f / 297f
                        val sc = lerpF(1f, badge, toSquare)
                        translationX = (inset + badge / 2f - 0.5f) * size.width * toSquare
                        translationY = (0.5f - inset - badge / 2f) * size.height * toSquare
                        scaleX = sc
                        scaleY = sc
                        shape = CircleShape
                        clip = true
                        shadowElevation = toSquare * 10f
                    },
            ) {
                RecapArtwork(url = hero.thumbnailUrl, decodePx = ArtFull, shape = CircleShape, modifier = Modifier.fillMaxSize())
            }
        }

        // the name and the minutes, then the first play, then the song: each leaves before the next comes in
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .padding(horizontal = 48.dp)
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.36f, 0.50f)
                    val exit = morphSeg(t, 0.54f, 0.62f)
                    translationX = (1f - enter) * m.w * 0.16f - exit * m.w * 0.4f
                    translationY = m.y(640f)
                    alpha = enter * (1f - smootherStep(seg(t, 0.54f, 0.61f)))
                    motionBlur((1f - enter) * 10f + exit * 12f)
                },
        ) {
            BasicText(
                text = hero.name,
                style = editorialText(50f, FontWeight.ExtraBold, lineHeightRatio = 1.0f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = 50.sp),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.rc_new_minutes_value, heroMinutes), style = editorialText(28f, color = muted))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .padding(horizontal = 48.dp)
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.56f, 0.66f)
                    val exit = if (favSong != null) morphSeg(t, 0.72f, 0.80f) else 0f
                    translationX = (1f - enter) * m.w * 0.24f - exit * m.w * 0.4f
                    translationY = m.y(682f)
                    alpha = enter * (1f - smootherStep(exit))
                    motionBlur((1f - enter) * 10f + exit * 12f)
                },
        ) {
            Text(stringResource(R.string.rc_new_first_play), style = editorialText(28f, color = muted))
            Text(firstPlay, style = editorialText(28f, color = muted), maxLines = 1)
        }

        if (favSong != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .placeOrigin()
                    .padding(horizontal = 48.dp)
                    .graphicsLayer {
                        val enter = smoothSeg(progress(), 0.76f, 0.90f)
                        translationX = (1f - enter) * m.w * 0.2f
                        translationY = m.y(596f) + (1f - enter) * 18.dp.toPx()
                        alpha = enter
                        motionBlur((1f - enter) * 10f)
                    },
            ) {
                BasicText(
                    text = favSong.title,
                    style = editorialText(30f, color = Color.White.copy(alpha = 0.78f)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = 30.sp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.rc_new_your_fav_from, hero.name),
                    style = editorialText(14f, color = muted, trackingEm = -0.02f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            PlaysCount(
                plays = favPlays,
                sizeSp = 30f,
                color = Color.White.copy(alpha = 0.78f),
                progress = { seg(progress(), 0.80f, 0.97f) },
                modifier = Modifier
                    .placeFree()
                    .graphicsLayer {
                        val enter = smoothSeg(progress(), 0.80f, 0.94f)
                        translationX = m.x(355f) - size.width + (1f - enter) * m.w * 0.14f
                        translationY = m.y(722f)
                        alpha = enter
                        motionBlur((1f - enter) * 10f)
                    },
            )
        }
    }
}

/** "213 Plays", the number rolling in */
@Composable
internal fun PlaysCount(plays: Int, sizeSp: Float, color: Color, progress: () -> Float, modifier: Modifier) {
    val style = editorialText(sizeSp, FontWeight.ExtraBold, color = color, trackingEm = -0.04f)
    Row(verticalAlignment = Alignment.Bottom, modifier = modifier) {
        OdometerText(text = remember(plays) { formatNumber(plays.toLong()) }, style = style, progress = progress)
        Spacer(Modifier.width((sizeSp * 0.22f).dp))
        Text(pluralStringResource(R.plurals.rc_new_plays_word, plays), style = style, maxLines = 1, softWrap = false)
    }
}
