// RecapSongGenreScenes.kt

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// shared song -> genre bridge constants (TOP_SONG's last frame == TOP_GENRE's first frame)

private const val SongTilt = -15f
private const val TopSongTitleY = 438f
private const val TopSongPlaysY = 574f
private const val TopSongExitTitleY = 38f
private const val TopSongExitPlaysY = 182f

// the winning genre's line in the roll; lines before it scroll past first
private const val GenreFocusLine = 10
private const val GenreLineMockH = 66f
private const val GenreStartBottomY = 900f
private const val GenreRestY = 226f
private const val GenreEdgeX = -22f
// how many lines have already scrolled up from bottom-left by TOP_SONG t = 1.0
private const val GenreBridgeRoll = 7.2f
// total roll where GenreFocusLine lands at GenreRestY
private const val GenrePickRoll = GenreFocusLine + (GenreStartBottomY - GenreRestY) / GenreLineMockH
private const val GenrePickT = 0.34f

/** smooth launch during TOP_SONG's tail (0.78..1.00) into steady upward velocity */
private fun genreBridgeRoll(t: Float): Float {
    val u = seg(t, 0.78f, 1.0f)
    val v = GenreBridgeRoll / 0.85f
    return if (u < 0.30f) v * u * u / 0.60f else v * (u - 0.15f)
}

/** continuous non-stop upward genre roll in TOP_GENRE */
private fun genreContRoll(t: Float): Float =
    GenreBridgeRoll + t * ((GenrePickRoll - GenreBridgeRoll) / GenrePickT)

/** C1-smooth deceleration so the winning genre gently catches at GenreRestY without halting the other lines */
private fun genreWinnerCatch(x: Float): Float = when {
    x <= 0.70f -> x
    x >= 1.30f -> 1f
    else -> 1f - (1.30f - x) * (1.30f - x) / (2f * 0.60f)
}

@Composable
private fun TopSongTitleBlock(hero: RecapSong, modifier: Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 44.dp),
    ) {
        BasicText(
            text = hero.title,
            style = editorialText(50f, FontWeight.ExtraBold, lineHeightRatio = 1.0f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = 50.sp),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = hero.artistName,
            style = editorialText(18f, color = Color.White.copy(alpha = 0.8f)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TopSongPlaysBlock(plays: Int, odometerProgress: () -> Float, modifier: Modifier) {
    Column(horizontalAlignment = Alignment.End, modifier = modifier) {
        PlaysCount(plays = plays, sizeSp = 52f, color = Color.White, progress = odometerProgress, modifier = Modifier)
        Text(
            text = stringResource(R.string.rc_new_your_top_song),
            style = editorialText(16f, color = Color.White.copy(alpha = 0.6f)),
            maxLines = 1,
            softWrap = false,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// top song

@Composable
internal fun TopSongScene(bundle: RecapBundle, progress: () -> Float, fluidSeconds: () -> Float) {
    val hero = bundle.story.heroSong ?: return
    val songs = bundle.story.songs
    val n = songs.size.coerceAtLeast(1)
    val genres = bundle.genres
    val bridgeToGenre = genres.isNotEmpty()
    val genreNames = remember(genres) { genres.take(6).map { it.name } }
    val density = LocalDensity.current
    val scrimColor = bundle.songPalette.deep

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val m = Mock(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        // tighter tile spacing matching the concept wall
        val tile = m.s(234f)
        val pitch = m.s(246f)
        val tileDp = with(density) { tile.toDp() }
        val tileCorner = with(density) { m.s(34f).toDp() }
        val cx = m.x(190f)
        val cy = m.y(330f)
        val rad = Math.toRadians(SongTilt.toDouble())
        val cosT = cos(rad).toFloat()
        val sinT = sin(rad).toFloat()
        // alternate columns creep up and down while you look for it
        fun drift(c: Int, t: Float) = (if (c % 2 == 0) -1f else 1f) * pitch * 0.35f * seg(t, 0f, 0.56f)

        for (c in -2..2) {
            for (r in -3..3) {
                if (c == 0 && r == 0) continue
                key(c, r) {
                    val song = songs[Math.floorMod(c * 7 + r + 3, n)]
                    RecapArtwork(
                        url = song.thumbnailUrl,
                        decodePx = ArtTile,
                        shape = RoundedCornerShape(tileCorner),
                        modifier = Modifier
                            .requiredSize(tileDp)
                            .placeOrigin()
                            .graphicsLayer {
                                val t = progress()
                                val fadeOut = 1f - smootherStep(seg(t, 0.42f, 0.62f))
                                if (fadeOut <= 0.004f) {
                                    alpha = 0f
                                    return@graphicsLayer
                                }
                                val enter = smoothSeg(t, abs(c) * 0.028f, 0.24f + abs(c) * 0.028f)
                                val disperse = morphSeg(t, 0.42f, 0.66f)
                                val gx = c * pitch
                                val gy = (r + if (c % 2 != 0) 0.5f else 0f) * pitch + drift(c, t)
                                val bx = cx + gx * cosT - gy * sinT
                                val by = cy + gx * sinT + gy * cosT
                                val dist = hypot(bx - cx, by - cy).coerceAtLeast(1f)
                                translationX = bx - tile / 2f + (1f - enter) * m.w * 0.5f + (bx - cx) / dist * m.w * 0.9f * disperse
                                translationY = by - tile / 2f + (by - cy) / dist * m.h * 0.6f * disperse
                                rotationZ = SongTilt + disperse * (if (c >= 0) 8f else -8f)
                                val sc = lerpF(0.88f, 1f, enter) * (1f - 0.15f * disperse)
                                scaleX = sc
                                scaleY = sc
                                alpha = enter * fadeOut * 0.94f
                            },
                    )
                }
            }
        }

        // the centre tile is the one: straightens up and grows into the top-left, then slides up off-screen when genres arrive
        val heroSize = m.s(322f)
        Box(
            modifier = Modifier
                .requiredSize(with(density) { heroSize.toDp() })
                .placeOrigin()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0f, 0.22f)
                    val morph = morphSeg(t, 0.42f, 0.66f)
                    val slideUp = if (bridgeToGenre) morphSeg(t, 0.78f, 1.0f) else 0f
                    val coverOut = if (bridgeToGenre) 1f - smootherStep(seg(t, 0.78f, 0.92f)) else 1f
                    val gy = drift(0, t)
                    val gridX = cx - gy * sinT
                    val gridY = cy + gy * cosT
                    val breathe = 1f + 0.01f * sin(fluidSeconds() * 1.8f) * morph * (1f - slideUp)
                    val now = lerpF(tile, heroSize, morph) * breathe
                    translationX = lerpF(gridX, m.x(137f), morph) - heroSize / 2f + (1f - enter) * m.w * 0.5f
                    translationY = lerpF(gridY, m.y(248f), morph) - heroSize / 2f - slideUp * m.h * 0.56f
                    scaleX = now / heroSize
                    scaleY = now / heroSize
                    rotationZ = SongTilt * (1f - morph)
                    shape = cachedRecapCornerShape(lerpF(34f / 234f, 42f / 322f, morph) * heroSize)
                    clip = true
                    alpha = enter * coverOut
                    motionBlurY(slideUp * 14f)
                },
        ) {
            RecapArtwork(url = hero.thumbnailUrl, decodePx = ArtFull, shape = cachedRecapCornerShape(0f), modifier = Modifier.fillMaxSize())
        }

        // soft gradient fade behind "Which one…" so it reads effortlessly over any cover art
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.04f, 0.22f)
                    val exit = smootherStep(seg(t, 0.42f, 0.58f))
                    alpha = enter * (1f - exit)
                }
                .drawBehind {
                    val startY = size.height * 0.60f
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to Color.Transparent,
                                0.34f to scrimColor.copy(alpha = 0.42f),
                                0.70f to scrimColor.copy(alpha = 0.80f),
                                1f to scrimColor.copy(alpha = 0.94f),
                            ),
                            startY = startY,
                            endY = size.height,
                        ),
                        topLeft = Offset(0f, startY),
                        size = Size(size.width, size.height - startY),
                    )
                },
        )

        Text(
            text = stringResource(R.string.rc_new_which_one),
            style = editorialText(28f),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .placeFree()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.08f, 0.24f)
                    val exit = morphSeg(t, 0.42f, 0.54f)
                    translationX = m.x(44f) - exit * m.w * 0.3f
                    translationY = m.y(762f) + (1f - enter) * 24.dp.toPx()
                    alpha = enter * (1f - smootherStep(seg(t, 0.42f, 0.53f)))
                    motionBlurX((1f - enter) * 8f + exit * 12f)
                },
        )

        TopSongTitleBlock(
            hero = hero,
            modifier = Modifier
                .placeOrigin()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.50f, 0.68f)
                    val slideUp = if (bridgeToGenre) morphSeg(t, 0.78f, 1.0f) else 0f
                    translationX = (1f - enter) * m.w * 0.14f
                    translationY = lerpF(m.y(TopSongTitleY), m.y(TopSongExitTitleY), slideUp) + (1f - enter) * 18.dp.toPx()
                    alpha = enter * lerpF(1f, 0.85f, slideUp)
                    motionBlurY((1f - enter) * 10f + slideUp * 11f)
                },
        )

        TopSongPlaysBlock(
            plays = hero.plays,
            odometerProgress = { seg(progress(), 0.54f, 0.74f) },
            modifier = Modifier
                .placeFree()
                .graphicsLayer {
                    val t = progress()
                    val enter = smoothSeg(t, 0.56f, 0.74f)
                    val slideUp = if (bridgeToGenre) morphSeg(t, 0.78f, 1.0f) else 0f
                    translationX = m.x(375f) - size.width + (1f - enter) * m.w * 0.2f
                    translationY = lerpF(m.y(TopSongPlaysY), m.y(TopSongExitPlaysY), slideUp)
                    alpha = enter * lerpF(1f, 0.88f, slideUp)
                    motionBlurY((1f - enter) * 8f + slideUp * 11f)
                },
        )

        // genres begin sliding in smoothly from bottom-left while the top song glides to the top (no cut into TOP_GENRE)
        if (bridgeToGenre) {
            val lineH = m.y(GenreLineMockH)
            val startBottomY = m.y(GenreStartBottomY)
            for (i in 0..8) {
                key("bridgeGenre$i") {
                    Text(
                        text = genreNames[Math.floorMod(i - GenreFocusLine, genreNames.size)],
                        style = editorialText(52f, color = Color.White.copy(alpha = 0.55f)),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .placeFree()
                            .graphicsLayer {
                                val t = progress()
                                if (t < 0.77f) {
                                    alpha = 0f
                                    return@graphicsLayer
                                }
                                val roll = genreBridgeRoll(t)
                                val y = startBottomY + (i - roll) * lineH
                                if (y > m.h + lineH || y < -lineH) {
                                    alpha = 0f
                                    return@graphicsLayer
                                }
                                val sweepIn = smoothSeg(t, 0.78f, 0.90f)
                                translationX = lerpF(m.x(-64f), m.x(GenreEdgeX), sweepIn)
                                translationY = y
                                alpha = seg(y, m.y(-40f), m.y(140f)) * sweepIn
                            },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// top genre

@Composable
internal fun TopGenreScene(bundle: RecapBundle, progress: () -> Float) {
    val genres = bundle.genres
    val top = genres.firstOrNull() ?: return
    val heroSong = bundle.story.heroSong
    // only genres you actually listened to; with one, it simply repeats
    val names = remember(genres) { genres.take(6).map { it.name } }
    val covers = remember(bundle.topGenreCovers, bundle.story.songs) {
        val all = (bundle.topGenreCovers + bundle.story.songs.map { it.thumbnailUrl }).filterNotNull().distinct()
        List(8) { all.getOrNull(it % all.size.coerceAtLeast(1)) }
    }
    val density = LocalDensity.current
    val showLeavingSong = remember { derivedStateOf { progress() < 0.24f } }.value

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val m = Mock(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val lineH = m.y(GenreLineMockH)
        val startBottomY = m.y(GenreStartBottomY)

        // the top song finishes sliding off the top seamlessly from TOP_SONG's final frame
        if (heroSong != null && showLeavingSong) {
            TopSongTitleBlock(
                hero = heroSong,
                modifier = Modifier
                    .placeOrigin()
                    .graphicsLayer {
                        val leave = morphSeg(progress(), 0.0f, 0.22f)
                        translationX = 0f
                        translationY = m.y(TopSongExitTitleY) - leave * m.h * 0.34f
                        alpha = 0.85f * (1f - smootherStep(leave))
                        motionBlurY(11f + leave * 8f)
                    },
            )
            TopSongPlaysBlock(
                plays = heroSong.plays,
                odometerProgress = { 1f },
                modifier = Modifier
                    .placeFree()
                    .graphicsLayer {
                        val leave = morphSeg(progress(), 0.0f, 0.22f)
                        translationX = m.x(375f) - size.width
                        translationY = m.y(TopSongExitPlaysY) - leave * m.h * 0.34f
                        alpha = 0.88f * (1f - smootherStep(leave))
                        motionBlurY(11f + leave * 8f)
                    },
            )
        }

        // non-winning genres keep rolling upward AND flowing to the top-left out of sight even after the winner is picked
        for (i in 0..GenreFocusLine + 6) {
            if (i == GenreFocusLine) continue
            key(i) {
                Text(
                    text = names[Math.floorMod(i - GenreFocusLine, names.size)],
                    style = editorialText(52f, color = Color.White.copy(alpha = 0.55f)),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .placeFree()
                        .graphicsLayer {
                            val t = progress()
                            val hideAlpha = 1f - smootherStep(seg(t, 0.44f, 0.66f))
                            if (hideAlpha <= 0.004f) {
                                alpha = 0f
                                renderEffect = null
                                return@graphicsLayer
                            }
                            val y = startBottomY + (i - genreContRoll(t)) * lineH
                            if (y < -lineH || y > m.h + lineH) {
                                alpha = 0f
                                renderEffect = null
                                return@graphicsLayer
                            }
                            val driftLeft = morphSeg(t, 0.28f, 0.66f)
                            translationX = m.x(GenreEdgeX) - driftLeft * m.w * 0.55f
                            translationY = y
                            // fading out smoothly as they climb toward the top-left
                            alpha = seg(y, m.y(-40f), m.y(140f)) * hideAlpha
                            motionBlurX(driftLeft * 8f)
                        },
                )
            }
        }

        // the winner: rides the live stream, catches gently at restY, pulls right into the headline, then lifts over its covers
        Text(
            text = top.name,
            style = editorialText(52f, FontWeight.ExtraBold),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .placeFree()
                .graphicsLayer {
                    val t = progress()
                    val winnerRoll = GenreBridgeRoll + (GenrePickRoll - GenreBridgeRoll) * genreWinnerCatch(t / GenrePickT)
                    val liveY = startBottomY + (GenreFocusLine - winnerRoll) * lineH
                    val focus = morphSeg(t, 0.28f, 0.44f)
                    val lift = morphSeg(t, 0.60f, 0.76f)
                    // as big as the concept's headline, but never wider than the screen
                    val grown = minOf(1.5f, m.w * 0.84f / size.width.coerceAtLeast(1f)).coerceAtLeast(1f)
                    val sc = lerpF(1f, grown, focus)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = sc
                    scaleY = sc
                    translationX = lerpF(m.x(GenreEdgeX), m.x(44f), focus)
                    translationY = lerpF(liveY, m.y(136f), lift)
                    alpha = seg(liveY, m.y(-40f), m.y(140f)) * lerpF(0.55f, 1f, focus)
                },
        )

        val tile = m.s(168f)
        val tileDp = with(density) { tile.toDp() }
        val corner = with(density) { m.s(22f).toDp() }
        for (row in 0..1) {
            for (col in 0..3) {
                key(row, col) {
                    RecapArtwork(
                        url = covers[row * 4 + col],
                        decodePx = ArtTile,
                        shape = RoundedCornerShape(corner),
                        modifier = Modifier
                            .requiredSize(tileDp)
                            .placeOrigin()
                            .graphicsLayer {
                                val t = progress()
                                val start = 0.62f + col * 0.03f + row * 0.04f
                                val enter = smoothSeg(t, start, start + 0.22f)
                                val dir = if (row == 0) 1f else -1f
                                // the two rows keep sliding gently past each other
                                val drift = -dir * seg(t, 0.62f, 1f) * m.s(30f)
                                val left = (if (row == 0) m.x(-18f) else m.x(-116f)) + col * m.s(183f)
                                translationX = left + drift + (1f - enter) * m.w * 0.6f * dir
                                translationY = if (row == 0) m.y(258f) else m.y(444f)
                                alpha = enter
                            },
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .placeFree()
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0.68f, 0.86f)
                    translationX = m.x(349f) - size.width + (1f - enter) * m.w * 0.14f
                    translationY = m.y(700f) + (1f - enter) * 20.dp.toPx()
                    alpha = enter
                    motionBlurY((1f - enter) * 10f)
                },
        ) {
            Text(stringResource(R.string.rc_new_your_top_genre_line1), style = editorialText(30f), maxLines = 1, softWrap = false)
            Text(stringResource(R.string.rc_new_your_top_genre_line2), style = editorialText(30f), maxLines = 1, softWrap = false)
        }
    }
}
