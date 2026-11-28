// NewRecapScenes.kt
//
// All seven continuous morphing scenes for the redesigned monthly recap:
//   1. MonthMinutesScene   — horizontal kinetic "This {Month}" -> odometer minutes -> "Again / And again."
//   2. TopArtistScene      — curved artist circle arc -> giant hero morph -> First play -> rounded-square song + badge morph
//   3. TopArtistsListScene — ranked #1..#8 Top artist list + 3 bottom artwork cards
//   4. TopSongScene        — tilted cover mosaic -> un-tilted hero square morph + plays reveal
//   5. TopGenreScene       — vertical editorial genre marquee -> focus lock -> header morph + 2-row highlighted collage
//   6. TopGenresListScene  — ranked #1..#8 Top Genre list + 3 bottom circular artist portraits
//   7. NewReceiptScene     — torn-edge Mochy thermal receipt ("struk") with live DstIn top/bottom fading scroll edges
//
// Every animated property is read inside graphicsLayer / draw lambdas so running scenes stay at
// 60/120fps without recomposing, and no element ever snaps or disappears instantaneously.

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.BlurEffectCache
import com.mochyy.mochymusic.ui.component.rememberDeviceTilt
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.resize
import java.text.NumberFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Shared typography, formatting & layout primitives

private fun editorialText(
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

private fun formatNumber(value: Long): String = NumberFormat.getIntegerInstance(Locale.getDefault()).format(value)

private fun Modifier.placeOrigin(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(p.width, p.height) { p.place(0, 0) }
}

/**
 * Offscreen vertical alpha mask (BlendMode.DstIn) so scrolling content dissolves transparently
 * into the fluid liquid backdrop at the top and bottom edges without opaque overlay bars.
 */
internal fun Modifier.fadingVerticalEdges(
    topFadeFraction: () -> Float,
    bottomFadeFraction: () -> Float,
): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val topF = topFadeFraction().coerceIn(0f, 0.45f)
        val botF = bottomFadeFraction().coerceIn(0f, 0.45f)
        if (topF > 0.002f || botF > 0.002f) {
            val stops = buildList {
                if (topF > 0.002f) {
                    add(0f to Color.Transparent)
                    add((topF * 0.42f) to Color.Black.copy(alpha = 0.45f))
                    add(topF to Color.Black)
                } else {
                    add(0f to Color.Black)
                }
                if (botF > 0.002f) {
                    val bStart = (1f - botF).coerceAtLeast(topF)
                    add(bStart to Color.Black)
                    add((1f - botF * 0.42f).coerceAtLeast(bStart) to Color.Black.copy(alpha = 0.45f))
                    add(1f to Color.Transparent)
                } else {
                    add(1f to Color.Black)
                }
            }.toTypedArray()
            drawRect(
                brush = Brush.verticalGradient(colorStops = stops),
                blendMode = BlendMode.DstIn,
            )
        }
    }

@Composable
private fun RecapArtwork(
    url: String?,
    px: Int,
    shape: Shape,
    modifier: Modifier = Modifier,
    fallbackTint: Color = Color(0x30FFFFFF),
) {
    AsyncImage(
        model = url?.resize(px, px),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        placeholder = ColorPainter(fallbackTint),
        error = ColorPainter(fallbackTint),
        modifier = modifier
            .clip(shape)
            .background(fallbackTint),
    )
}

/** Routes a [NewRecapChapter] to its pure progress-driven scene composable. */
@Composable
internal fun NewRecapChapterContent(
    chapter: NewRecapChapter,
    bundle: NewRecapBundle,
    progress: () -> Float,
    fluidSeconds: () -> Float,
    topSafeDp: Dp,
    bottomSafeDp: Dp,
    receiptScrollState: ScrollState = rememberScrollState(),
    onReceiptInteracting: (Boolean) -> Unit = {},
    interactive: Boolean = true,
) {
    when (chapter) {
        NewRecapChapter.MONTH_MINUTES -> MonthMinutesScene(bundle, progress, topSafeDp, bottomSafeDp)
        NewRecapChapter.TOP_ARTIST -> TopArtistScene(bundle, progress, fluidSeconds, topSafeDp, bottomSafeDp)
        NewRecapChapter.TOP_ARTISTS_LIST -> TopArtistsListScene(bundle, progress, topSafeDp, bottomSafeDp)
        NewRecapChapter.TOP_SONG -> TopSongScene(bundle, progress, fluidSeconds, topSafeDp, bottomSafeDp)
        NewRecapChapter.TOP_GENRE -> TopGenreScene(bundle, progress, topSafeDp, bottomSafeDp)
        NewRecapChapter.TOP_GENRES_LIST -> TopGenresListScene(bundle, progress, topSafeDp, bottomSafeDp)
        NewRecapChapter.RECEIPT -> NewReceiptScene(
            bundle = bundle,
            progress = progress,
            topSafeDp = topSafeDp,
            bottomSafeDp = bottomSafeDp,
            scrollState = receiptScrollState,
            onInteracting = onReceiptInteracting,
            interactive = interactive,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Scene 1 — Month & Listening Minutes (Figma Frames 1 -> 2 -> 3)

@Composable
private fun MonthMinutesScene(
    bundle: NewRecapBundle,
    progress: () -> Float,
    topSafeDp: Dp,
    bottomSafeDp: Dp,
) {
    val story = bundle.story
    val totalMinutes = (story.stats.totalMs / 60_000L).coerceAtLeast(1L)
    val minutesFormatted = remember(totalMinutes) { formatNumber(totalMinutes) }
    val monthWord = story.monthName
    val previewArtists = remember(story.artists) { story.artists.take(5) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val topPx = with(density) { topSafeDp.toPx() }
        val botPx = with(density) { bottomSafeDp.toPx() }
        val insetPx = with(density) { 26.dp.toPx() }

        // 1. Giant horizontal kinetic "This {Month}" ribbon:
        //    Beat 0A (0..0.34): glides cleanly into Frame 1 ("This / Octob")
        //    Beat 0B (0.34..0.72): smoothly pans left so tail ("ctober") frames the lower canvas
        //    Beat 0C (0.72..1.00): glides gently off the left edge with soft motion blur
        Column(
            modifier = Modifier
                .placeOrigin()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.0f, 0.24f)
                    val pan1 = morphSeg(t, 0.30f, 0.56f)
                    val panOut = exitSeg(t, 0.72f, 0.96f)

                    val startX = w * 0.42f
                    val rest1X = insetPx
                    val rest2X = -w * 0.44f
                    val exitX = -w * 1.38f

                    val x = when {
                        t < 0.30f -> lerpF(startX, rest1X, enter)
                        t < 0.72f -> lerpF(rest1X, rest2X, pan1)
                        else -> lerpF(rest2X, exitX, panOut)
                    }
                    translationX = x
                    translationY = h * 0.48f - pan1 * h * 0.03f
                    alpha = enter * (1f - smootherStep(seg(t, 0.76f, 0.96f)))
                    val blur = panOut * 16f
                    renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                },
        ) {
            Text(
                text = stringResource(R.string.rc_new_this),
                style = editorialText(24f, FontWeight.Bold, Color.White.copy(alpha = 0.92f)),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    val t = progress()
                    // "This" gently trails slightly faster as the giant month word glides left
                    val shift = morphSeg(t, 0.30f, 0.52f)
                    translationX = -shift * w * 0.16f
                    alpha = 1f - smootherStep(seg(t, 0.32f, 0.50f))
                },
            )
            Text(
                text = monthWord,
                style = editorialText(104f, FontWeight.ExtraBold, Color.White, trackingEm = -0.045f, lineHeightRatio = 0.95f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
        }

        // 2. Massive upper-right odometer minutes ("2,324 / minutes") — Figma Frame 2 -> Frame 3
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .padding(end = 24.dp)
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.34f, 0.58f)
                    val drift = morphSeg(t, 0.72f, 0.98f)
                    val x = lerpF(w * 0.65f, 0f, enter) - drift * w * 0.88f
                    translationX = x
                    translationY = topPx + h * 0.12f
                    alpha = enter * (1f - smootherStep(seg(t, 0.76f, 0.98f)))
                    val blur = drift * 18f
                    renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                },
        ) {
            OdometerText(
                text = minutesFormatted,
                style = editorialText(84f, FontWeight.ExtraBold, Color.White, trackingEm = -0.045f, lineHeightRatio = 0.96f),
                progress = { seg(progress(), 0.36f, 0.64f) },
            )
            Text(
                text = stringResource(R.string.rc_new_minutes_unit),
                style = editorialText(22f, FontWeight.SemiBold, Color.White.copy(alpha = 0.74f)),
                maxLines = 1,
            )
        }

        // 3. Bottom-left listening summary ("you listened for / 2,324 minutes") — Figma Frame 2 -> 3
        Column(
            modifier = Modifier
                .placeOrigin()
                .padding(horizontal = 26.dp)
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.40f, 0.62f)
                    val exit = morphSeg(t, 0.72f, 0.96f)
                    translationX = lerpF(w * 0.24f, 0f, enter) - exit * w * 0.52f
                    translationY = h - botPx - with(density) { 126.dp.toPx() } + (1f - enter) * 28f
                    alpha = enter * (1f - smootherStep(seg(t, 0.74f, 0.95f)))
                    val blur = exit * 14f
                    renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                },
        ) {
            Text(
                text = stringResource(R.string.rc_new_you_listened_for),
                style = editorialText(17f, FontWeight.SemiBold, Color.White.copy(alpha = 0.76f)),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.rc_new_minutes_value, minutesFormatted),
                style = editorialText(24f, FontWeight.Bold, Color.White),
            )
        }

        // 4. Seamless Frame 3 bridge into Top Artist:
        //    "Again / And again." glides in on mid-left while the edge of the artist circle arc peeks in on right!
        if (previewArtists.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .placeOrigin()
                    .graphicsLayer {
                        val t = progress()
                        val enter = smoothSeg(t, 0.74f, 0.98f)
                        translationX = insetPx + (1f - enter) * w * 0.18f
                        translationY = lerpF(h * 0.54f, h * 0.46f, enter)
                        alpha = enter
                    },
            ) {
                Text(
                    text = stringResource(R.string.rc_new_again_line1),
                    style = editorialText(26f, FontWeight.Bold, Color.White),
                )
                Text(
                    text = stringResource(R.string.rc_new_again_line2),
                    style = editorialText(26f, FontWeight.Bold, Color.White.copy(alpha = 0.88f)),
                )
            }

            val circlePx = minOf(w * 0.29f, h * 0.145f)
            val circleDp = with(density) { circlePx.toDp() }
            val stepY = circlePx * 1.12f
            val baseCenterY = h * 0.24f
            for (i in 0 until 4) {
                val artist = previewArtists[i % previewArtists.size]
                key("intro_arc_$i") {
                    RecapArtwork(
                        url = artist.thumbnailUrl,
                        px = 320,
                        shape = CircleShape,
                        modifier = Modifier
                            .requiredSize(circleDp)
                            .placeOrigin()
                            .graphicsLayer {
                                val t = progress()
                                val itemEnter = smoothSeg(t, 0.74f + i * 0.03f, 0.99f)
                                val arcIndent = sin(i * 0.58f) * w * 0.035f
                                val targetCx = w - circlePx * 0.46f - arcIndent
                                val cx = lerpF(w + circlePx * 0.75f, targetCx, itemEnter)
                                val cy = baseCenterY + i * stepY + (1f - itemEnter) * circlePx * 0.6f
                                translationX = cx - circlePx / 2f
                                translationY = cy - circlePx / 2f
                                val sc = 0.82f + 0.18f * itemEnter
                                scaleX = sc
                                scaleY = sc
                                alpha = itemEnter
                            },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Scene 2 — Top Artist Continuous Morph (Figma Frames 4 -> 5 -> 6 -> 7)

@Composable
private fun TopArtistScene(
    bundle: NewRecapBundle,
    progress: () -> Float,
    fluidSeconds: () -> Float,
    topSafeDp: Dp,
    bottomSafeDp: Dp,
) {
    val hero = bundle.story.heroArtist ?: return
    val artists = bundle.story.artists
    val n = artists.size.coerceAtLeast(1)
    val heroMinutes = (hero.playTimeMs / 60_000L).coerceAtLeast(1L)
    val heroMinutesText = remember(heroMinutes) { formatNumber(heroMinutes) }
    val firstPlayFormatted = remember(bundle.heroArtistFirstPlay, bundle.story.stats.range) {
        val date = bundle.heroArtistFirstPlay ?: bundle.story.stats.range.start
        DateLong.format(date)
    }
    val favSong = hero.topSong
    val favPlaysFormatted = remember(favSong) { formatNumber((favSong?.plays ?: hero.plays).toLong()) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val topPx = with(density) { topSafeDp.toPx() }
        val botPx = with(density) { bottomSafeDp.toPx() }
        val insetPx = with(density) { 26.dp.toPx() }

        // Hero geometry constants across the 4 continuous beats
        val arcDiameter = minOf(w * 0.30f, h * 0.15f)
        val heroDiameter = minOf(w * 0.68f, h * 0.34f)
        val heroSquareSize = minOf(w * 0.72f, h * 0.36f)
        val heroBaseDp = with(density) { heroSquareSize.toDp() }
        val arcPitch = arcDiameter * 1.16f

        val heroArcIndex = 5 // where hero settles on the curved right arc before morphing to center
        val heroCenterX = w * 0.5f
        val heroCircleCenterY = h * 0.485f
        val heroSquareCenterY = h * 0.455f

        // 1. Beat 1A Header: "Again / And again." lifts smoothly to top-left, then glides gracefully up & out
        Column(
            modifier = Modifier
                .placeOrigin()
                .graphicsLayer {
                    val t = progress()
                    val lift = morphSeg(t, 0.0f, 0.22f)
                    val exit = morphSeg(t, 0.24f, 0.40f)
                    translationX = insetPx
                    translationY = lerpF(h * 0.46f, topPx + with(density) { 36.dp.toPx() }, lift) - exit * h * 0.14f
                    alpha = (1f - smootherStep(seg(t, 0.25f, 0.38f)))
                    val blur = exit * 12f
                    renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                },
        ) {
            Text(stringResource(R.string.rc_new_again_line1), style = editorialText(26f, FontWeight.Bold))
            Text(stringResource(R.string.rc_new_again_line2), style = editorialText(26f, FontWeight.Bold, Color.White.copy(alpha = 0.88f)))
        }

        // 2. Persistent Beats 1B–1D Header: "Your ❤️ / artist" (stays anchored across Frames 5, 6, 7!)
        Column(
            modifier = Modifier
                .placeOrigin()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.27f, 0.44f)
                    translationX = insetPx
                    translationY = topPx + with(density) { 34.dp.toPx() } + (1f - enter) * with(density) { 34.dp.toPx() }
                    alpha = enter
                    val blur = (1f - enter) * 10f
                    renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rc_new_your), style = editorialText(34f, FontWeight.ExtraBold))
                Icon(
                    painter = painterResource(R.drawable.ic_heart),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                text = stringResource(R.string.rc_new_artist_label),
                style = editorialText(18f, FontWeight.SemiBold, Color.White.copy(alpha = 0.80f)),
            )
        }

        // 3. Curved vertical arc of companion artist circles (Beat 1A -> smoothly glide off top & bottom in Beat 1B)
        val arcDp = with(density) { arcDiameter.toDp() }
        for (slot in 0..8) {
            if (slot == heroArcIndex) continue
            val artist = artists[(slot + 1) % n]
            key("artist_arc_slot_$slot") {
                RecapArtwork(
                    url = artist.thumbnailUrl,
                    px = 320,
                    shape = CircleShape,
                    modifier = Modifier
                        .requiredSize(arcDp)
                        .placeOrigin()
                        .graphicsLayer {
                            val t = progress()
                            val roll = AppleSmooth.transform(seg(t, 0.0f, 0.30f))
                            val spinPos = lerpF(1.4f, heroArcIndex.toFloat(), roll)
                            val disperse = morphSeg(t, 0.28f, 0.52f)
                            val rel = slot - spinPos
                            val pushDir = if (slot < heroArcIndex) -1f else 1f
                            val cy = h * 0.50f + rel * arcPitch + pushDir * disperse * h * 0.72f
                            // Elegant curved C-arc along the right edge matching Figma Frame 4
                            val normY = ((cy / h) - 0.5f) * 2f
                            val arcCurve = (1f - (normY * normY).coerceIn(0f, 1.3f)) * w * 0.14f
                            val cx = w - arcDiameter * 0.36f - arcCurve + disperse * w * 0.42f
                            translationX = cx - arcDiameter / 2f
                            translationY = cy - arcDiameter / 2f
                            val scale = (0.94f + 0.06f * (1f - abs(normY).coerceAtMost(1f))) * (1f - 0.20f * disperse)
                            scaleX = scale
                            scaleY = scale
                            alpha = (1f - smootherStep(seg(t, 0.30f, 0.50f)))
                        },
                )
            }
        }

        // 4. THE PERSISTENT HERO MORPH ELEMENT (ONE composable across Frames 4 -> 5 -> 6 -> 7!):
        //    - Beat 1A: rides along the curved right arc as a circle
        //    - Beat 1B: glides & scales smoothly into the giant centered hero circle (Frame 5)
        //    - Beat 1C: breathes calmly in center (Frame 6)
        //    - Beat 1D: morphs corner radius 50% -> 28dp rounded square showing fav song cover,
        //               while the artist portrait shrinks smoothly into the bottom-left circular badge (Frame 7)!
        Box(
            modifier = Modifier
                .requiredSize(heroBaseDp)
                .placeOrigin()
                .graphicsLayer {
                    val t = progress()
                    val roll = AppleSmooth.transform(seg(t, 0.0f, 0.30f))
                    val spinPos = lerpF(1.4f, heroArcIndex.toFloat(), roll)
                    val rel = heroArcIndex - spinPos
                    val arcCy = h * 0.50f + rel * arcPitch
                    val normY = ((arcCy / h) - 0.5f) * 2f
                    val arcCurve = (1f - (normY * normY).coerceIn(0f, 1.3f)) * w * 0.14f
                    val arcCx = w - arcDiameter * 0.36f - arcCurve

                    val toCenter = morphSeg(t, 0.27f, 0.48f)
                    val toSquare = morphSeg(t, 0.72f, 0.90f)
                    val breathe = 1f + 0.012f * sin(fluidSeconds() * 1.9f) * toCenter * (1f - toSquare * 0.5f)

                    val curCx = lerpF(arcCx, heroCenterX, toCenter)
                    val curCy = lerpF(lerpF(arcCy, heroCircleCenterY, toCenter), heroSquareCenterY, toSquare)
                    val curSize = lerpF(lerpF(arcDiameter, heroDiameter, toCenter), heroSquareSize, toSquare) * breathe
                    val k = curSize / heroSquareSize

                    translationX = curCx - heroSquareSize / 2f
                    translationY = curCy - heroSquareSize / 2f
                    scaleX = k
                    scaleY = k

                    // Continuous corner radius morph: perfect circle (50%) -> sleek 28.dp rounded square!
                    val cornerPx = lerpF(heroSquareSize * 0.5f, with(density) { 28.dp.toPx() }, toSquare)
                    shape = cachedRecapCornerShape(cornerPx)
                    clip = true
                },
        ) {
            // Favorite song album cover fades & unzooms cleanly into the morphing square in Beat 1D
            if (favSong != null) {
                RecapArtwork(
                    url = favSong.thumbnailUrl ?: hero.thumbnailUrl,
                    px = 720,
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val toSquare = morphSeg(progress(), 0.72f, 0.90f)
                            val sc = lerpF(1.16f, 1f, toSquare)
                            scaleX = sc
                            scaleY = sc
                            alpha = toSquare
                        },
                )
            }

            // Hero Artist portrait: full-bleed inside the circle in Beats 1A–1C, then smoothly
            // shrinks & glides into the crisp circular badge at the bottom-left inside corner of the square!
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val toSquare = morphSeg(progress(), 0.72f, 0.90f)
                        val badgeFrac = 0.25f
                        val scale = lerpF(1f, badgeFrac, toSquare)
                        val inset = heroSquareSize * 0.065f
                        // Transform around center, shifting to bottom-left corner of the square
                        val targetCx = inset + (heroSquareSize * badgeFrac) * 0.5f
                        val targetCy = heroSquareSize - inset - (heroSquareSize * badgeFrac) * 0.5f
                        translationX = (targetCx - heroSquareSize * 0.5f) * toSquare
                        translationY = (targetCy - heroSquareSize * 0.5f) * toSquare
                        scaleX = scale
                        scaleY = scale
                        shape = CircleShape
                        clip = true
                        shadowElevation = toSquare * 18f
                    },
            ) {
                RecapArtwork(
                    url = hero.thumbnailUrl,
                    px = 720,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxSize(),
                )
                // Crisp subtle white ring appears organically as it becomes the circular corner badge
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = morphSeg(progress(), 0.76f, 0.92f)
                        }
                        .border(8.dp, Color.White.copy(alpha = 0.88f), CircleShape),
                )
            }
        }

        val infoTopY = heroCircleCenterY + heroDiameter * 0.5f + with(density) { 26.dp.toPx() }
        val squareInfoTopY = heroSquareCenterY + heroSquareSize * 0.5f + with(density) { 22.dp.toPx() }

        // 5. Beat 1B Footer (Frame 5): "{Artist Name} / {N} minutes"
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .padding(horizontal = 28.dp)
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.34f, 0.50f)
                    val exit = morphSeg(t, 0.52f, 0.65f)
                    translationX = lerpF(w * 0.16f, 0f, enter) - exit * w * 0.42f
                    translationY = infoTopY + (1f - enter) * 26f
                    alpha = enter * (1f - smootherStep(seg(t, 0.52f, 0.63f)))
                    val blur = exit * 12f
                    renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                },
        ) {
            BasicText(
                text = hero.name,
                style = editorialText(34f, FontWeight.ExtraBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 34.sp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.rc_new_minutes_value, heroMinutesText),
                style = editorialText(18f, FontWeight.SemiBold, Color.White.copy(alpha = 0.80f)),
            )
        }

        // 6. Beat 1C Footer (Frame 6): "First play / {date}"
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .padding(horizontal = 28.dp)
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.54f, 0.68f)
                    val exit = morphSeg(t, 0.72f, 0.84f)
                    translationX = lerpF(w * 0.28f, 0f, enter) - exit * w * 0.42f
                    translationY = infoTopY
                    alpha = enter * (1f - smootherStep(seg(t, 0.72f, 0.82f)))
                    val blur = exit * 12f
                    renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                },
        ) {
            Text(
                text = stringResource(R.string.rc_new_first_play),
                style = editorialText(18f, FontWeight.SemiBold, Color.White.copy(alpha = 0.74f)),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = firstPlayFormatted,
                style = editorialText(30f, FontWeight.ExtraBold),
                maxLines = 2,
            )
        }

        // 7. Beat 1D Footer (Frame 7): "{song name} / Your fav from {artist}" + bottom-right "{N} Plays"
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .padding(horizontal = 28.dp)
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.76f, 0.92f)
                    translationX = lerpF(w * 0.24f, 0f, enter)
                    translationY = squareInfoTopY + (1f - enter) * 20f
                    alpha = enter
                },
        ) {
            BasicText(
                text = favSong?.title ?: hero.name,
                style = editorialText(24f, FontWeight.ExtraBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 24.sp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = stringResource(R.string.rc_new_your_fav_from, hero.name),
                style = editorialText(14f, FontWeight.SemiBold, Color.White.copy(alpha = 0.74f)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Bottom-right plays count for Frame 7
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .padding(end = 28.dp)
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.80f, 0.95f)
                    translationX = lerpF(w * 0.14f, 0f, enter)
                    translationY = h - botPx - with(density) { 64.dp.toPx() } + (1f - enter) * 22f
                    alpha = enter
                },
        ) {
            OdometerText(
                text = favPlaysFormatted,
                style = editorialText(24f, FontWeight.ExtraBold),
                progress = { seg(progress(), 0.80f, 0.96f) },
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.rc_new_plays_count, "").trim(),
                style = editorialText(20f, FontWeight.Bold, Color.White.copy(alpha = 0.86f)),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Scene 3 — Top Artists Leaderboard (Figma Row 2 under Frame 7)

@Composable
private fun TopArtistsListScene(
    bundle: NewRecapBundle,
    progress: () -> Float,
    topSafeDp: Dp,
    bottomSafeDp: Dp,
) {
    val topArtists = remember(bundle.story.artists) { bundle.story.artists.take(8) }
    val bottomCovers = remember(bundle.story) {
        val fromArtists = bundle.story.artists.mapNotNull { it.topSong?.thumbnailUrl ?: it.thumbnailUrl }
        val fromSongs = bundle.story.songs.mapNotNull { it.thumbnailUrl }
        (fromArtists + fromSongs).distinct().take(3)
    }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val topPx = with(density) { topSafeDp.toPx() }
        val cardSizeDp = (with(density) { (w * 0.30f).toDp() }).coerceIn(92.dp, 134.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topSafeDp + 30.dp, start = 26.dp, end = 26.dp),
        ) {
            // Header "Top / artist"
            Column(
                modifier = Modifier.graphicsLayer {
                    val enter = smoothSeg(progress(), 0.0f, 0.24f)
                    translationY = (1f - enter) * 26f
                    alpha = enter
                },
            ) {
                Text(stringResource(R.string.rc_new_top), style = editorialText(32f, FontWeight.ExtraBold))
                Text(
                    stringResource(R.string.rc_new_artist_label),
                    style = editorialText(17f, FontWeight.SemiBold, Color.White.copy(alpha = 0.78f)),
                )
            }

            Spacer(Modifier.height(18.dp))

            // Ranked #1..#8 artist rows with Apple staggered entrance
            val compactRow = h < with(density) { 740.dp.toPx() }
            val rowSpacing = if (compactRow) 8.dp else 11.dp
            val avatarSize = if (compactRow) 28.dp else 34.dp
            Column(
                verticalArrangement = Arrangement.spacedBy(rowSpacing),
                modifier = Modifier.fillMaxWidth(),
            ) {
                topArtists.forEachIndexed { idx, artist ->
                    val mins = (artist.playTimeMs / 60_000L).coerceAtLeast(1L)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val start = 0.06f + idx * 0.045f
                                val enter = smoothSeg(progress(), start, (start + 0.26f).coerceAtMost(0.95f))
                                translationX = (1f - enter) * w * 0.16f
                                translationY = (1f - enter) * 14f
                                alpha = enter
                            },
                    ) {
                        Text(
                            text = "#${idx + 1}",
                            style = editorialText(
                                sizeSp = if (idx == 0) 20f else 17f,
                                weight = FontWeight.ExtraBold,
                                color = Color.White.copy(alpha = if (idx == 0) 1f else 0.72f),
                            ).copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.width(38.dp),
                        )
                        RecapArtwork(
                            url = artist.thumbnailUrl,
                            px = 160,
                            shape = CircleShape,
                            modifier = Modifier.size(avatarSize),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = artist.name,
                            style = editorialText(
                                sizeSp = if (idx == 0) 18f else 16f,
                                weight = if (idx == 0) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${formatNumber(mins)}m",
                            style = editorialText(13f, FontWeight.SemiBold, Color.White.copy(alpha = 0.62f))
                                .copy(fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
        }

        // Bottom 3 sleek rounded-rectangle cover tiles rising cleanly along the bottom edge
        if (bottomCovers.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = (bottomSafeDp - 12.dp).coerceAtLeast(0.dp)),
            ) {
                bottomCovers.forEachIndexed { idx, url ->
                    RecapArtwork(
                        url = url,
                        px = 360,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(cardSizeDp)
                            .graphicsLayer {
                                val enter = smoothSeg(progress(), 0.20f + idx * 0.06f, 0.54f + idx * 0.06f)
                                translationY = (1f - enter) * with(density) { 120.dp.toPx() }
                                val sc = 0.90f + 0.10f * enter
                                scaleX = sc
                                scaleY = sc
                                alpha = enter
                            },
                    )
                }
            }
        }
        // Keep topPx referenced cleanly if layout needs adjustments
        if (topPx < 0f) Unit
    }
}

// ---------------------------------------------------------------------------------------------
// Scene 4 — Top Song Tilted Mosaic -> Hero Cover Morph (Figma Frames 8 -> 9)

private const val SongGridTiltDeg = -22f
private const val SongGridHalfCols = 2
private const val SongGridHalfRows = 3

@Composable
private fun TopSongScene(
    bundle: NewRecapBundle,
    progress: () -> Float,
    fluidSeconds: () -> Float,
    topSafeDp: Dp,
    bottomSafeDp: Dp,
) {
    val hero = bundle.story.heroSong ?: return
    val songs = bundle.story.songs
    val n = songs.size.coerceAtLeast(1)
    val playsFormatted = remember(hero.plays) { formatNumber(hero.plays.toLong()) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val topPx = with(density) { topSafeDp.toPx() }
        val botPx = with(density) { bottomSafeDp.toPx() }
        val insetPx = with(density) { 26.dp.toPx() }

        val tileSize = minOf(w * 0.38f, h * 0.19f)
        val tilePitch = tileSize * 1.13f
        val heroSize = minOf(w * 0.66f, h * 0.34f)
        val tileDp = with(density) { tileSize.toDp() }
        val heroDp = with(density) { heroSize.toDp() }

        val cx = w * 0.50f
        val cy = h * 0.48f
        val rad = Math.toRadians(SongGridTiltDeg.toDouble())
        val cosT = cos(rad).toFloat()
        val sinT = sin(rad).toFloat()

        val heroEndCx = insetPx + heroSize * 0.5f
        val heroEndCy = topPx + with(density) { 52.dp.toPx() } + heroSize * 0.5f

        // 1. Surrounding tilted mosaic tiles: sweep in organically, drift smoothly along alternating columns,
        //    then glide radially outward off-screen as the hero tile claims the canvas (NEVER pop away!)
        for (c in -SongGridHalfCols..SongGridHalfCols) {
            for (r in -SongGridHalfRows..SongGridHalfRows) {
                if (c == 0 && r == 0) continue
                val idx = Math.floorMod((c + 7) * 5 + (r + 11), n)
                val song = songs[idx]
                key("song_grid_${c}_$r") {
                    RecapArtwork(
                        url = song.thumbnailUrl,
                        px = 340,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .requiredSize(tileDp)
                            .placeOrigin()
                            .graphicsLayer {
                                val t = progress()
                                val enter = smoothSeg(t, 0.0f + abs(c) * 0.04f, 0.28f + abs(c) * 0.04f)
                                val disperse = morphSeg(t, 0.44f, 0.72f)
                                val dir = if (c % 2 == 0) -1f else 1f
                                val colDrift = dir * tilePitch * 0.85f * seg(t, 0.0f, 0.54f)

                                val gx = c * tilePitch
                                val gy = (r + if (c % 2 != 0) 0.5f else 0f) * tilePitch + colDrift
                                val baseX = cx + gx * cosT - gy * sinT
                                val baseY = cy + gx * sinT + gy * cosT

                                val dist = hypot(baseX - cx, baseY - cy).coerceAtLeast(1f)
                                val pushX = ((baseX - cx) / dist) * w * 0.85f * disperse
                                val pushY = ((baseY - cy) / dist) * h * 0.55f * disperse

                                translationX = baseX - tileSize / 2f + (1f - enter) * w * 0.45f + pushX
                                translationY = baseY - tileSize / 2f + pushY
                                rotationZ = SongGridTiltDeg + disperse * (if (c >= 0) 10f else -10f)
                                val sc = lerpF(0.84f, 1f, enter) * (1f - 0.16f * disperse)
                                scaleX = sc
                                scaleY = sc
                                alpha = enter * (1f - smootherStep(seg(t, 0.46f, 0.68f))) * 0.86f
                            },
                    )
                }
            }
        }

        // 2. Beat 3A Caption ("Which one…") over subtle soft bottom framing
        Text(
            text = stringResource(R.string.rc_new_which_one),
            style = editorialText(24f, FontWeight.Bold),
            modifier = Modifier
                .placeOrigin()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.10f, 0.30f)
                    val exit = morphSeg(t, 0.44f, 0.60f)
                    translationX = insetPx - exit * w * 0.36f
                    translationY = h - botPx - with(density) { 84.dp.toPx() } + (1f - enter) * 26f
                    alpha = enter * (1f - smootherStep(seg(t, 0.44f, 0.58f)))
                    val blur = exit * 12f
                    renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                },
        )

        // 3. THE PERSISTENT HERO COVER MORPH:
        //    Starts as the center tile (c=0, r=0) tilted at -22 deg, then smoothly un-tilts, scales up,
        //    and glides into the upper-left large rounded square (exact Figma Frame 9)!
        RecapArtwork(
            url = hero.thumbnailUrl,
            px = 720,
            shape = RoundedCornerShape(26.dp),
            modifier = Modifier
                .requiredSize(heroDp)
                .placeOrigin()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.0f, 0.24f)
                    val morph = morphSeg(t, 0.45f, 0.72f)
                    val colDrift = -tilePitch * 0.85f * seg(t, 0.0f, 0.50f)
                    val gridX = cx - colDrift * sinT
                    val gridY = cy + colDrift * cosT

                    val breathe = 1f + 0.01f * sin(fluidSeconds() * 1.8f) * morph
                    val curCx = lerpF(gridX, heroEndCx, morph)
                    val curCy = lerpF(gridY, heroEndCy, morph)
                    val curSize = lerpF(tileSize, heroSize, morph) * breathe
                    val k = curSize / heroSize

                    translationX = curCx - heroSize / 2f + (1f - enter) * w * 0.45f * (1f - morph)
                    translationY = curCy - heroSize / 2f
                    scaleX = k
                    scaleY = k
                    rotationZ = SongGridTiltDeg * (1f - morph)
                    alpha = enter
                    shadowElevation = morph * 22f
                },
        )

        // 4. Beat 3B Metadata: "{title} / {artist}" below the cover on left (Figma Frame 9)
        val metaTopY = heroEndCy + heroSize * 0.5f + with(density) { 22.dp.toPx() }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .padding(horizontal = 26.dp)
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0.58f, 0.78f)
                    translationX = (1f - enter) * w * 0.14f
                    translationY = metaTopY + (1f - enter) * 18f
                    alpha = enter
                },
        ) {
            BasicText(
                text = hero.title,
                style = editorialText(32f, FontWeight.ExtraBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = 32.sp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = hero.artistName,
                style = editorialText(18f, FontWeight.SemiBold, Color.White.copy(alpha = 0.78f)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 5. Beat 3B Highlight Stat: right-aligned massive "{N} Plays / your top song" (Figma Frame 9)
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .padding(horizontal = 26.dp)
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0.64f, 0.86f)
                    translationX = (1f - enter) * w * 0.22f
                    translationY = h - botPx - with(density) { 148.dp.toPx() } + (1f - enter) * 20f
                    alpha = enter
                },
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                OdometerText(
                    text = playsFormatted,
                    style = editorialText(46f, FontWeight.ExtraBold, trackingEm = -0.04f),
                    progress = { seg(progress(), 0.65f, 0.90f) },
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.rc_new_plays_count, "").trim(),
                    style = editorialText(38f, FontWeight.ExtraBold, Color.White.copy(alpha = 0.92f)),
                )
            }
            Text(
                text = stringResource(R.string.rc_new_your_top_song),
                style = editorialText(17f, FontWeight.SemiBold, Color.White.copy(alpha = 0.76f)),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Scene 5 — Top Genre Kinetic Marquee -> Focus -> Collage (Figma Frames 10 -> 11 -> 12)

@Composable
private fun TopGenreScene(
    bundle: NewRecapBundle,
    progress: () -> Float,
    topSafeDp: Dp,
    bottomSafeDp: Dp,
) {
    val genres = bundle.genres
    val topGenre = genres.firstOrNull() ?: return
    val tickerPool = remember(genres) {
        val base = genres.map { it.name }.ifEmpty { listOf(topGenre.name) }
        val extras = listOf("Pop", "Indie", "Electronic", "Jazz", "Classic", "R&B", "Alternative")
        val combined = (base + extras.filter { e -> base.none { it.equals(e, ignoreCase = true) } }).take(6)
        combined
    }
    val collageCovers = remember(bundle.topGenreCovers, bundle.story.songs) {
        val src = (bundle.topGenreCovers + bundle.story.songs.map { it.thumbnailUrl }).filterNotNull().distinct()
        List(6) { i -> src.getOrNull(i % src.size.coerceAtLeast(1)) }
    }
    val density = LocalDensity.current
    val highlightColor = bundle.genrePalette.highlight

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val topPx = with(density) { topSafeDp.toPx() }
        val botPx = with(density) { bottomSafeDp.toPx() }
        val insetPx = with(density) { 26.dp.toPx() }

        val linePitch = with(density) { 62.dp.toPx() }
        val focusSlot = 9 // winner index in the rolling vertical ticker
        val focusRestY = h * 0.34f
        val headerTopY = topPx + with(density) { 44.dp.toPx() }

        // 1. Companion vertical marquee genre lines (Frame 10 -> Frame 11 -> smoothly drift up & out in Frame 12)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalEdges(
                    topFadeFraction = { 0.14f },
                    bottomFadeFraction = { 0.16f },
                ),
        ) {
            for (slot in 0..15) {
                if (slot == focusSlot) continue
                val label = tickerPool[(slot + 1) % tickerPool.size]
                key("genre_ticker_$slot") {
                    Text(
                        text = label,
                        style = editorialText(46f, FontWeight.ExtraBold, Color.White.copy(alpha = 0.44f)),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible,
                        modifier = Modifier
                            .placeOrigin()
                            .graphicsLayer {
                                val t = progress()
                                val roll = AppleSmooth.transform(seg(t, 0.0f, 0.46f))
                                val alignIn = morphSeg(t, 0.24f, 0.48f)
                                val clearOut = morphSeg(t, 0.56f, 0.78f)
                                val currentSlot = lerpF(2.5f, focusSlot.toFloat(), roll)
                                val rel = slot - currentSlot
                                val pushDir = if (slot < focusSlot) -1f else 1f
                                // Frame 10: cropped dramatically at the left edge -> slides inward as it slows down
                                val x = lerpF(-w * 0.14f, insetPx, alignIn)
                                val y = focusRestY + rel * linePitch + pushDir * clearOut * h * 0.38f
                                translationX = x
                                translationY = y
                                alpha = (1f - smootherStep(seg(t, 0.44f, 0.70f))) * (1f - abs(rel * 0.14f).coerceIn(0f, 0.65f))
                                val blur = clearOut * 12f
                                renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                            },
                    )
                }
            }
        }

        // 2. THE PERSISTENT #1 GENRE WORD MORPH (ONE composable across Frames 10 -> 11 -> 12!):
        //    Rolls vertically into center-left focus, glows bold pure white, then glides smoothly UP
        //    to become the top-left editorial headline over the 2-row album collage!
        BasicText(
            text = topGenre.name,
            style = editorialText(52f, FontWeight.ExtraBold, Color.White),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 30.sp, maxFontSize = 52.sp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 26.dp)
                .placeOrigin()
                .graphicsLayer {
                    val t = progress()
                    val roll = AppleSmooth.transform(seg(t, 0.0f, 0.46f))
                    val alignIn = morphSeg(t, 0.24f, 0.48f)
                    val liftToHeader = morphSeg(t, 0.58f, 0.80f)
                    val currentSlot = lerpF(2.5f, focusSlot.toFloat(), roll)
                    val rel = focusSlot - currentSlot

                    val x = lerpF(-w * 0.14f, insetPx, alignIn)
                    val y = lerpF(focusRestY + rel * linePitch, headerTopY, liftToHeader)
                    translationX = x
                    translationY = y
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    val sc = lerpF(0.92f, 1.06f, alignIn) * lerpF(1f, 0.88f, liftToHeader)
                    scaleX = sc
                    scaleY = sc
                },
        )

        // 3. Beat 4C Collage (Figma Frame 12): 2 rows x 3 sleek rounded-square album tiles sliding in
        //    from the right with the focal cover framed in a luminous glowing accent outline!
        val tileGap = 10.dp
        val tileSide = with(density) { ((w - 28.dp.toPx()) / 3.1f).toDp() }.coerceIn(88.dp, 134.dp)
        val collageTopY = headerTopY + with(density) { 86.dp.toPx() }

        Column(
            verticalArrangement = Arrangement.spacedBy(tileGap),
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0.64f, 0.88f)
                    translationY = collageTopY
                    alpha = enter
                },
        ) {
            for (row in 0..1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(tileGap),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .graphicsLayer {
                            val rowEnter = smoothSeg(progress(), 0.64f + row * 0.06f, 0.88f + row * 0.06f)
                            val dir = if (row == 0) 1f else -1f
                            translationX = dir * (1f - rowEnter) * w * 0.35f + (if (row == 1) -14f else 6f)
                        },
                ) {
                    for (col in 0..2) {
                        val idx = row * 3 + col
                        val isFocusTile = row == 0 && col == 1
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(tileSide)
                                .clip(RoundedCornerShape(18.dp))
                                .then(
                                    if (isFocusTile) {
                                        Modifier.border(2.5.dp, highlightColor, RoundedCornerShape(18.dp))
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            RecapArtwork(
                                url = collageCovers[idx],
                                px = 360,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }

        // 4. Bottom-right editorial caption: "Your top / genre" (exact match to Figma Frame 12!)
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .fillMaxWidth()
                .placeOrigin()
                .padding(end = 28.dp)
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0.72f, 0.92f)
                    translationX = (1f - enter) * w * 0.14f
                    translationY = h - botPx - with(density) { 104.dp.toPx() } + (1f - enter) * 20f
                    alpha = enter
                },
        ) {
            Text(
                text = stringResource(R.string.rc_new_your_top_genre_line1),
                style = editorialText(24f, FontWeight.ExtraBold),
            )
            Text(
                text = stringResource(R.string.rc_new_your_top_genre_line2),
                style = editorialText(24f, FontWeight.ExtraBold, Color.White.copy(alpha = 0.86f)),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Scene 6 — Top Genres Leaderboard (Figma Row 2 under Frame 12)

@Composable
private fun TopGenresListScene(
    bundle: NewRecapBundle,
    progress: () -> Float,
    topSafeDp: Dp,
    bottomSafeDp: Dp,
) {
    val topGenres = remember(bundle.genres) { bundle.genres.take(8) }
    val bottomArtists = remember(bundle.story.artists) { bundle.story.artists.take(3) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val circleDp = with(density) { (w * 0.30f).toDp() }.coerceIn(90.dp, 132.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topSafeDp + 30.dp, start = 26.dp, end = 26.dp),
        ) {
            Column(
                modifier = Modifier.graphicsLayer {
                    val enter = smoothSeg(progress(), 0.0f, 0.24f)
                    translationY = (1f - enter) * 26f
                    alpha = enter
                },
            ) {
                Text(stringResource(R.string.rc_new_top), style = editorialText(32f, FontWeight.ExtraBold))
                Text(
                    stringResource(R.string.rc_new_genre_label),
                    style = editorialText(17f, FontWeight.SemiBold, Color.White.copy(alpha = 0.78f)),
                )
            }

            Spacer(Modifier.height(18.dp))

            val compactRow = h < with(density) { 740.dp.toPx() }
            Column(
                verticalArrangement = Arrangement.spacedBy(if (compactRow) 10.dp else 13.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                topGenres.forEachIndexed { idx, genre ->
                    val swatch = GenreColors.getOrElse(idx) { GenreOther }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val start = 0.06f + idx * 0.045f
                                val enter = smoothSeg(progress(), start, (start + 0.26f).coerceAtMost(0.95f))
                                translationX = (1f - enter) * w * 0.16f
                                translationY = (1f - enter) * 14f
                                alpha = enter
                            },
                    ) {
                        Text(
                            text = "#${idx + 1}",
                            style = editorialText(
                                sizeSp = if (idx == 0) 20f else 17f,
                                weight = FontWeight.ExtraBold,
                                color = Color.White.copy(alpha = if (idx == 0) 1f else 0.72f),
                            ).copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.width(38.dp),
                        )
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(swatch),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = genre.name,
                            style = editorialText(
                                sizeSp = if (idx == 0) 19f else 17f,
                                weight = if (idx == 0) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${(genre.fraction * 100f).roundToInt().coerceAtLeast(1)}%",
                            style = editorialText(14f, FontWeight.SemiBold, Color.White.copy(alpha = 0.66f))
                                .copy(fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
        }

        // Bottom 3 large circular artist portraits rising smoothly (exact match to Figma Row 2 under Frame 12!)
        if (bottomArtists.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = (bottomSafeDp - 14.dp).coerceAtLeast(0.dp)),
            ) {
                bottomArtists.forEachIndexed { idx, artist ->
                    RecapArtwork(
                        url = artist.thumbnailUrl,
                        px = 360,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(circleDp)
                            .graphicsLayer {
                                val enter = smoothSeg(progress(), 0.20f + idx * 0.06f, 0.54f + idx * 0.06f)
                                translationY = (1f - enter) * with(density) { 120.dp.toPx() }
                                val sc = 0.88f + 0.12f * enter
                                scaleX = sc
                                scaleY = sc
                                alpha = enter
                            },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Scene 7 — The Thermal Receipt ("Struk") with Cool Dynamic Top & Bottom Scroll Edge Fades

private val ReceiptPaper = Color(0xFFF2F0EA)
private val ReceiptInk = Color(0xFF191919)
private val ReceiptMonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.5.sp,
    lineHeight = 17.sp,
    color = ReceiptInk,
    textAlign = TextAlign.Center,
)

private object NewReceiptZigzagShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val tooth = with(density) { 28.dp.toPx() }
        val depth = with(density) { 12.dp.toPx() }
        val teeth = (size.width / tooth).roundToInt().coerceAtLeast(6)
        val step = size.width / teeth
        val path = Path().apply {
            moveTo(0f, depth)
            for (i in 0 until teeth) {
                lineTo(i * step + step * 0.5f, 0f)
                lineTo((i + 1) * step, depth)
            }
            lineTo(size.width, size.height - depth)
            for (i in teeth downTo 1) {
                lineTo(i * step - step * 0.5f, size.height)
                lineTo((i - 1) * step, size.height - depth)
            }
            close()
        }
        return Outline.Generic(path)
    }
}

@Composable
private fun NewReceiptScene(
    bundle: NewRecapBundle,
    progress: () -> Float,
    topSafeDp: Dp,
    bottomSafeDp: Dp,
    scrollState: ScrollState,
    onInteracting: (Boolean) -> Unit,
    interactive: Boolean,
) {
    val density = LocalDensity.current
    val deviceTilt = rememberDeviceTilt()

    // Pause auto-advance cleanly as soon as the user scrolls their receipt
    if (interactive) {
        LaunchedEffect(scrollState) {
            snapshotFlow { scrollState.isScrollInProgress || scrollState.value > 8 }.collect { active ->
                if (active) onInteracting(true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topSafeDp + 28.dp),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 26.dp)
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0.0f, 0.22f)
                    translationY = (1f - enter) * 24f
                    alpha = enter
                },
        ) {
            Text(
                text = stringResource(R.string.rc_new_receipt_title),
                style = editorialText(30f, FontWeight.ExtraBold),
            )
            Text(
                text = "${bundle.story.monthName} · ${stringResource(R.string.rc_new_receipt_subtitle)}",
                style = editorialText(13.5f, FontWeight.SemiBold, Color.White.copy(alpha = 0.68f)),
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        Spacer(Modifier.height(10.dp))

        // Scrollable receipt viewport with dynamic DstIn top & bottom edge fades!
        // As you scroll down, the top edge feathers transparently into the liquid backdrop;
        // while more content exists below, the bottom edge feathers smoothly until you hit the bottom!
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(bottom = bottomSafeDp + 34.dp)
                .fadingVerticalEdges(
                    topFadeFraction = {
                        if (!interactive) {
                            val autoPan = smoothSeg(progress(), 0.34f, 0.94f)
                            lerpF(0.03f, 0.16f, smootherStep((autoPan * 3f).coerceIn(0f, 1f)))
                        } else {
                            val scrolled = (scrollState.value / with(density) { 56.dp.toPx() }).coerceIn(0f, 1f)
                            lerpF(0.03f, 0.16f, smootherStep(scrolled))
                        }
                    },
                    bottomFadeFraction = {
                        if (!interactive) {
                            val autoPan = smoothSeg(progress(), 0.34f, 0.94f)
                            lerpF(0.18f, 0.04f, smootherStep(autoPan))
                        } else {
                            val max = scrollState.maxValue
                            if (max <= 0) {
                                0.04f
                            } else {
                                val remaining = ((max - scrollState.value) / with(density) { 72.dp.toPx() }).coerceIn(0f, 1f)
                                lerpF(0.02f, 0.18f, smootherStep(remaining))
                            }
                        }
                    },
                )
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0.04f, 0.34f)
                    translationY = (1f - enter) * size.height * 0.72f
                    val sc = 0.94f + 0.06f * enter
                    scaleX = sc
                    scaleY = sc
                    rotationX = if (interactive) deviceTilt.rotationX * 0.35f else 0f
                    rotationY = if (interactive) deviceTilt.rotationY * 0.35f else 0f
                    cameraDistance = 18f * this.density
                    alpha = enter
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState, enabled = interactive),
            ) {
                NewRecapReceiptPaper(
                    bundle = bundle,
                    modifier = Modifier
                        .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 52.dp)
                        .graphicsLayer {
                            if (!interactive) {
                                val autoPan = morphSeg(progress(), 0.34f, 0.94f)
                                translationY = -autoPan * (size.height * 0.36f)
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun NewRecapReceiptPaper(
    bundle: NewRecapBundle,
    modifier: Modifier = Modifier,
) {
    val data = bundle.story
    val now = remember { LocalDateTime.now() }
    val dashes = remember { "-".repeat(48) }
    val totalMinutes = (data.stats.totalMs / 60_000L).coerceAtLeast(1L)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ReceiptPaper, NewReceiptZigzagShape)
            .padding(horizontal = 22.dp, vertical = 32.dp),
    ) {
        ReceiptCenterLine(dashes)
        Text(
            text = "MOCHY",
            style = editorialText(20f, FontWeight.ExtraBold, ReceiptInk, trackingEm = 0.12f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        )
        ReceiptCenterLine(stringResource(R.string.rc_story_receipt_recap, data.monthName).uppercase())
        ReceiptCenterLine(
            stringResource(
                R.string.rc_story_receipt_printed,
                now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                now.format(DateTimeFormatter.ofPattern("HH:mm")),
            ),
        )
        ReceiptCenterLine(dashes)

        if (data.artists.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            ReceiptSectionTitle(stringResource(R.string.rc_story_receipt_top_artist))
            data.artists.take(6).forEachIndexed { i, artist ->
                ReceiptEntryRow(
                    url = artist.thumbnailUrl,
                    shape = CircleShape,
                    label = "${i + 1}. ${artist.name}",
                    value = "${formatHoursDecimal(artist.playTimeMs)}h",
                )
            }
        }

        if (data.songs.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            ReceiptSectionTitle(stringResource(R.string.rc_story_receipt_top_music))
            data.songs.take(6).forEachIndexed { i, song ->
                ReceiptEntryRow(
                    url = song.thumbnailUrl,
                    shape = RoundedCornerShape(5.dp),
                    label = "${i + 1}. ${song.title}",
                    value = "${song.plays}x",
                )
            }
        }

        if (bundle.genres.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            ReceiptSectionTitle(stringResource(R.string.rc_new_receipt_top_genres))
            bundle.genres.take(4).forEachIndexed { i, genre ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(GenreColors.getOrElse(i) { GenreOther }),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = genre.name,
                        style = editorialText(13f, FontWeight.SemiBold, Color(0xFF2E2E2E), trackingEm = -0.01f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${(genre.fraction * 100f).roundToInt().coerceAtLeast(1)}%",
                        style = ReceiptMonoStyle.copy(textAlign = TextAlign.End, fontWeight = FontWeight.Bold),
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        ReceiptCenterLine(dashes)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "TOTAL",
                style = ReceiptMonoStyle.copy(textAlign = TextAlign.Start, fontWeight = FontWeight.Bold),
            )
            Text(
                text = "${formatNumber(totalMinutes)} MIN · ${formatHoursMinutes(data.stats.totalMs)}",
                style = ReceiptMonoStyle.copy(textAlign = TextAlign.End, fontWeight = FontWeight.Bold),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.rc_story_receipt_counts, data.stats.plays, data.stats.songCount, data.stats.artistCount),
            style = ReceiptMonoStyle.copy(textAlign = TextAlign.Start, color = ReceiptInk.copy(alpha = 0.62f)),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))

        // Crisp decorative receipt barcode generated deterministically from the user's card & month
        val barcodeSeed = remember(data.cardNumber, data.monthName) {
            (data.cardNumber + data.monthName).hashCode()
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(horizontal = 10.dp),
        ) {
            val bars = 46
            val unitW = size.width / (bars * 1.45f)
            var x = 0f
            var state = barcodeSeed xor 0x5A3C91
            for (i in 0 until bars) {
                state = state * 1664525 + 1013904223
                val thick = ((state ushr 16) and 3)
                val barW = unitW * when (thick) {
                    0 -> 0.55f
                    1 -> 1.0f
                    2 -> 1.45f
                    else -> 0.8f
                }
                if (x + barW <= size.width) {
                    drawRect(
                        color = ReceiptInk.copy(alpha = 0.88f),
                        topLeft = Offset(x, 0f),
                        size = Size(barW, size.height),
                    )
                }
                x += barW + unitW * (if (((state ushr 8) and 1) == 0) 0.55f else 0.95f)
            }
        }

        Spacer(Modifier.height(10.dp))
        ReceiptCenterLine(stringResource(R.string.rc_story_receipt_end))
        ReceiptCenterLine(dashes)
    }
}

@Composable
private fun ReceiptCenterLine(text: String) {
    Text(
        text = text,
        style = ReceiptMonoStyle,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        softWrap = false,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ReceiptSectionTitle(text: String) {
    Text(
        text = text,
        style = editorialText(16.5f, FontWeight.ExtraBold, ReceiptInk, trackingEm = -0.02f),
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun ReceiptEntryRow(
    url: String?,
    shape: Shape,
    label: String,
    value: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.5.dp),
    ) {
        RecapArtwork(
            url = url,
            px = 96,
            shape = shape,
            fallbackTint = Color(0xFFD6D3CB),
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = editorialText(13.5f, FontWeight.SemiBold, Color(0xFF2B2B2B), trackingEm = -0.01f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = ReceiptMonoStyle.copy(textAlign = TextAlign.End, fontWeight = FontWeight.Bold, color = Color(0xFF3A3A3A)),
        )
    }
}
