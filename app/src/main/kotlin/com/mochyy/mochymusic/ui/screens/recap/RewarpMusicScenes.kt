// the yearly story's music pages: the song deck that becomes the top song's carousel, the album cascade, and the genre reel

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import com.mochyy.mochymusic.R
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// the song deck and the top song

// every deck card is drawn at the carousel's size and scaled, so a card is the very same picture on both pages
private const val CarouselCard = 273f
private const val TopRowCard = 190f

// bottom row card j (-2..4): which song it shows; the middle one is your top song
private fun deckSong(j: Int): Int = when (j) {
    0 -> 0
    -1 -> 1
    1 -> 2
    -2 -> 3
    2 -> 4
    3 -> 5
    else -> 6
}

// the bottom row drawn edges first, so the middle card sits on top
private val DeckOrder = intArrayOf(4, 3, -2, 2, -1, 1, 0)

// the rows drift left the whole time until the deck zooms, then come to rest
private const val ZoomAt = 3.7f
private const val TopRowPace = 24f
private const val BottomRowPace = 30f
private const val DriftSettle = 0.35f

// how far a row has drifted left by local second [s]: steady, then easing to a stop as the deck zooms
private fun deckDrift(pace: Float, s: Float): Float {
    val settle = if (s > ZoomAt) DriftSettle * (1f - exp(-(s - ZoomAt) / DriftSettle)) else 0f
    return pace * (s.coerceIn(0f, ZoomAt) + settle)
}

// the whole drift, so a row starts that far right and arrives where the concept has it
private fun deckReach(pace: Float): Float = pace * (ZoomAt + DriftSettle)

@Composable
internal fun RewarpSongsScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float) {
    val density = LocalDensity.current
    val d = RewarpChapter.SONGS.durationSec
    val songs = bundle.stats.topSongs
    val cardShape = cachedRecapCornerShape(m.s(30f))
    val count = bundle.stats.songCount

    // the top row: overlapping covers that slide in drifting left, stop as they zoom, then lift away as the carousel forms
    for (k in 4 downTo 0) {
        val url = songs.getOrNull(5 + k)?.thumbnailUrl ?: bundle.songCovers.getOrNull((5 + k) % bundle.songCovers.size.coerceAtLeast(1))
        RwArt(url, m, density, TopRowCard, cardShape, ArtTile) {
            val s = seconds()
            val e = inAt(s, 0.08f + 0.05f * k, 1.4f)
            val spread = moveAt(s, ZoomAt, 1.2f)
            val l = outAt(s, d, 1.0f)
            if (!showing(e * (1f - l))) return@RwArt
            transformOrigin = TransformOrigin(0f, 0f)
            val sc = lerpF(148f, TopRowCard, spread) / TopRowCard
            scaleX = sc
            scaleY = sc
            val drifting = 74f + 110f * k + deckReach(TopRowPace) - deckDrift(TopRowPace, s)
            translationX = m.x(lerpF(drifting, -65f + 140f * k, spread) + 330f * (1f - e))
            translationY = m.y(142f - 260f * l)
            blurAlong((1f - e) * 16f + sin(PI.toFloat() * spread) * 6f + 2f, l * 16f)
        }
    }

    // the bottom row: the carousel's cards, handed to the top song page the moment it starts
    for (j in DeckOrder) {
        val url = songs.getOrNull(deckSong(j))?.thumbnailUrl ?: bundle.songCovers.getOrNull(deckSong(j) % bundle.songCovers.size.coerceAtLeast(1))
        RwArt(url, m, density, CarouselCard, cardShape, if (j == 0) ArtFull else ArtTile) {
            val s = seconds()
            val e = inAt(s, 0.04f * (j + 2), 1.4f)
            if (!showing(if (s >= d) 0f else e)) return@RwArt
            val spread = moveAt(s, ZoomAt, 1.2f)
            transformOrigin = TransformOrigin(0f, 0f)
            val sc = lerpF(148f, TopRowCard, spread) / CarouselCard
            scaleX = sc
            scaleY = sc
            val drifting = 87f + 110f * j + deckReach(BottomRowPace) - deckDrift(BottomRowPace, s)
            translationX = m.x(lerpF(drifting, 119f + 211f * j, spread) + 330f * (1f - e))
            translationY = m.y(lerpF(304f, 349f, spread))
            blurAlong((1f - e) * 16f + sin(PI.toFloat() * spread) * 6f + 2f, 0f)
        }
    }

    // "in total you listened to 1,234 songs this year" slides in with the deck
    val totalLines = listOf(
        Triple(stringResource(R.string.rw_songs_total_lead), 23f, 668f),
        Triple(formatNumber(count.toLong()), 65f, 730f),
        Triple(pluralStringResource(R.plurals.rw_songs_this_year, count), 23f, 761f),
    )
    totalLines.forEachIndexed { i, (text, px, baseline) ->
        RwText(text, m.type(px, density)) {
            val s = seconds()
            val e = inAt(s, 0.15f + 0.08f * i, 1.2f)
            val l = outAt(s, ZoomAt - 0.1f + 0.05f * i, 0.8f)
            if (!showing(e * (1f - l))) return@RwText
            translationX = m.x((if (px > 30f) 46f else 44f) + 200f * (1f - e))
            translationY = m.y(baseline - 30f * l)
            blurAlong((1f - e) * 16f, l * 12f)
        }
    }

    // "1 became your fav" as the deck zooms
    RwText("1", m.type(63f, density)) {
        val s = seconds()
        val e = inAt(s, 4.2f)
        val l = outAt(s, d, 0.7f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(48f)
        translationY = m.y(648f + (1f - e) * 30f - l * 80f)
        blurAlong(0f, (1f - e) * 12f + l * 12f)
    }
    RwText(stringResource(R.string.rw_became_fav), m.type(23f, density)) {
        val s = seconds()
        val e = inAt(s, 4.3f)
        val l = outAt(s, d + 0.04f, 0.7f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(46f)
        translationY = m.y(686f + (1f - e) * 30f - l * 80f)
        blurAlong(0f, (1f - e) * 12f + l * 12f)
    }
}

@Composable
internal fun RewarpTopSongScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float) {
    val hero = bundle.heroSong ?: return
    val density = LocalDensity.current
    val d = RewarpChapter.TOP_SONG.durationSec
    val songs = bundle.stats.topSongs
    val cardShape = cachedRecapCornerShape(m.s(30f))

    // the deck's bottom row grows into the carousel, then the whole carousel drops away
    for (j in DeckOrder) {
        val url = songs.getOrNull(deckSong(j))?.thumbnailUrl ?: bundle.songCovers.getOrNull(deckSong(j) % bundle.songCovers.size.coerceAtLeast(1))
        RwArt(url, m, density, CarouselCard, cardShape, if (j == 0) ArtFull else ArtTile) {
            val s = seconds()
            val l = outAt(s, d, 1.2f)
            if (!showing(if (s < 0f) 0f else 1f - seg(l, 0.85f, 1f))) return@RwArt
            val p = moveAt(s, 0f, 1.3f)
            transformOrigin = TransformOrigin(0f, 0f)
            val card = lerpF(TopRowCard, CarouselCard, p) * lerpF(1f, 0.7f, l)
            val sc = card / CarouselCard
            scaleX = sc
            scaleY = sc
            translationX = m.x(lerpF(119f + 211f * j, 69f + 277f * j, p) + (CarouselCard - card) * 0.5f * l)
            translationY = m.y(lerpF(349f, 151f, p) + 700f * l)
            blurAlong(sin(PI.toFloat() * p) * 6f, l * 20f)
        }
    }

    RwText(stringResource(R.string.rw_top_song), m.type(23f, density)) {
        val s = seconds()
        val e = inAt(s, 0.6f)
        val l = outAt(s, d - 0.05f, 0.8f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(34f)
        translationY = m.y(488f + (1f - e) * 40f + l * 180f)
        blurAlong(0f, (1f - e) * 12f + l * 14f)
    }
    RwText(hero.title, m.type(63f, density), width = m.dp(340f, density), minSize = m.sp(32f, density)) {
        val s = seconds()
        val e = inAt(s, 0.72f)
        val l = outAt(s, d - 0.02f, 0.8f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(41f)
        translationY = m.y(557f + (1f - e) * 40f + l * 180f)
        blurAlong(0f, (1f - e) * 14f + l * 14f)
    }
    RwText(pluralStringResource(R.plurals.rw_song_plays, hero.plays, formatNumber(hero.plays.toLong())), m.type(63f, density)) {
        val s = seconds()
        val e = inAt(s, 0.95f)
        val l = outAt(s, d, 0.8f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(358f) - size.width + m.s(60f) * (1f - e)
        translationY = m.y(681f + l * 180f)
        blurAlong((1f - e) * 14f, l * 14f)
    }
    RwText(
        text = stringResource(R.string.rw_by_artist, hero.artistName),
        style = m.type(23f, density, align = TextAlign.End),
        width = m.dp(330f, density),
    ) {
        val s = seconds()
        val e = inAt(s, 1.05f)
        val l = outAt(s, d + 0.03f, 0.8f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(357f) - size.width + m.s(60f) * (1f - e)
        translationY = m.y(719f + l * 180f)
        blurAlong((1f - e) * 12f, l * 14f)
    }
}

// ---------------------------------------------------------------------------------------------
// the album: covers cascading down two diagonal lanes, then your top album dropping in

private const val CascadeCard = 186f
private const val CascadeStep = 107f
private const val CascadeCards = 6
private const val CascadeDirX = 0.61f
private const val CascadeDirY = 0.79f
private val CascadeJitter = floatArrayOf(0f, 9f, -6f, 14f, -3f, 8f)

// where each lane's first card is centred once the cascade has settled
private val CascadeLanes = arrayOf(floatArrayOf(226f, 198f), floatArrayOf(-12f, 647f))

// how far the cascade has flowed along its line: dealt in quickly, a steady drift, then drained away
private fun cascadeFlow(s: Float): Float {
    val d = RewarpChapter.ALBUM_INTRO.durationSec
    return 150f * (s - 2.2f) - 560f * (1f - inAt(s, 0f, 2.0f)) + 520f * outAt(s, d - 0.3f, 1.7f)
}

@Composable
internal fun RewarpAlbumIntroScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float) {
    val density = LocalDensity.current
    val d = RewarpChapter.ALBUM_INTRO.durationSec
    val covers = bundle.cascadeCovers
    val cardShape = cachedRecapCornerShape(m.s(32f))

    for (lane in CascadeLanes.indices) {
        for (k in 0 until CascadeCards) {
            val url = covers.getOrNull((lane * CascadeCards + k) % covers.size.coerceAtLeast(1))
            RwArt(url, m, density, CascadeCard, cardShape, ArtTile) {
                val s = seconds()
                val u = k * CascadeStep + cascadeFlow(s)
                val card = lerpF(132f, CascadeCard, inAt(s, 0f, 2.2f))
                val cx = CascadeLanes[lane][0] + u * CascadeDirX - CascadeJitter[k] * CascadeDirY
                val cy = CascadeLanes[lane][1] + u * CascadeDirY + CascadeJitter[k] * CascadeDirX
                val left = cx - card / 2f
                val top = cy - card / 2f
                val onScreen = left < 410f && top < 884f && left + card > -10f && top + card > -10f
                if (!showing(if (onScreen && s > -0.5f) 1f else 0f)) return@RwArt
                transformOrigin = TransformOrigin(0f, 0f)
                val sc = card / CascadeCard
                scaleX = sc
                scaleY = sc
                translationX = m.x(left)
                translationY = m.y(top)
                val rush = (1f - inAt(s, 0f, 2.0f)) * 14f + sin(PI.toFloat() * seg(s, d - 0.3f, d + 1.4f)) * 16f
                blurAlong(0f, 0f, rush)
            }
        }
    }

    RwText(stringResource(R.string.rw_album_made_year), m.type(39f, density, lineHeight = 1.05f)) {
        val s = seconds()
        val e = inAt(s, 0.9f, 1.1f)
        val l = outAt(s, d, 1.4f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(48f)
        translationY = m.y(414f - (1f - e) * 40f + 420f * l)
        blurAlong(0f, (1f - e) * 12f + sin(PI.toFloat() * l) * 14f)
    }
}

@Composable
internal fun RewarpTopAlbumScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float) {
    val album = bundle.extras.topAlbum ?: return
    val density = LocalDensity.current
    val d = RewarpChapter.TOP_ALBUM.durationSec
    val firstPlay = remember(album) {
        album.firstPlay?.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))?.lowercase(Locale.getDefault())
    }

    RwArt(album.coverUrl, m, density, 342f, cachedRecapCornerShape(m.s(36f)), ArtFull) {
        val s = seconds()
        val e = inAt(s, 0.15f, 1.3f)
        val l = outAt(s, d, 0.9f)
        if (!showing(e * (1f - l))) return@RwArt
        val sc = lerpF(0.92f, 1f, e)
        scaleX = sc
        scaleY = sc
        translationX = m.x(29f)
        translationY = m.y(126f - 520f * (1f - e) + 760f * l)
        blurAlong(0f, (1f - e) * 20f + l * 22f)
    }

    AlbumLine(stringResource(R.string.rw_top_album), 23f, 35f, 521f, 0.7f, m, seconds)
    AlbumLine(album.title, 38f, 36f, 565f, 0.82f, m, seconds, width = 340f)
    AlbumLine(pluralStringResource(R.plurals.rw_album_plays, album.plays, formatNumber(album.plays.toLong())), 20f, 35f, 600f, 0.95f, m, seconds)

    if (firstPlay != null) {
        RwText(stringResource(R.string.rw_first_play, firstPlay), m.type(20f, density)) {
            val s = seconds()
            val e = inAt(s, 1.4f)
            val l = outAt(s, d + 0.1f, 0.9f)
            if (!showing(e * (1f - l))) return@RwText
            translationX = m.x(353f) - size.width + m.s(50f) * (1f - e)
            translationY = m.y(799f + 200f * l)
            blurAlong((1f - e) * 12f, l * 16f)
        }
    }
}

// a line under the album cover, rising in at [at] and dropping away a beat after the one above it
@Composable
private fun AlbumLine(
    text: String,
    px: Float,
    x: Float,
    baseline: Float,
    at: Float,
    m: Mock,
    seconds: () -> Float,
    width: Float = 0f,
) {
    val density = LocalDensity.current
    val d = RewarpChapter.TOP_ALBUM.durationSec
    RwText(
        text = text,
        style = m.type(px, density),
        width = if (width > 0f) m.dp(width, density) else Dp.Unspecified,
        minSize = if (width > 0f) m.sp(24f, density) else TextUnit.Unspecified,
    ) {
        val s = seconds()
        val e = inAt(s, at)
        val l = outAt(s, d + (at - 0.7f) * 0.3f, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(x)
        translationY = m.y(baseline + (1f - e) * 30f + 420f * l)
        blurAlong(0f, (1f - e) * 12f + l * 18f)
    }
}

// ---------------------------------------------------------------------------------------------
// the genre: covers circling over a reel of your genres that lands on the favourite, the ring zooming away, then the stack

// where your favourite lands, which is where it stays
private const val GenreX = 47f
private const val GenreBaseline = 669f
private const val ReelGap = 82f
private const val ReelLandAt = 4.6f

// the ring: its middle, how far out the covers circle, how big they are, how fast it turns (radians a second)
private const val RingX = 200.5f
private const val RingY = 437f
private const val RingRadius = 150f
private const val RingCover = 104f
private const val RingCovers = 8
private const val RingTurn = 0.5f
private const val RingZoomAt = 3.6f

// every ring cover is drawn at its biggest and scaled down, so the zoom stays sharp
private const val RingBase = 330f

private const val StackCard = 172f
private val GenreStack = arrayOf(floatArrayOf(-22f, 135f), floatArrayOf(55f, 197f), floatArrayOf(181f, 292f), floatArrayOf(288f, 405f))

@Composable
internal fun RewarpGenreScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float) {
    val genres = bundle.genres ?: return
    if (genres.shares.isEmpty()) return
    val density = LocalDensity.current
    val d = RewarpChapter.GENRE.durationSec
    val covers = genres.covers
    val reelStyle = m.type(63f, density)
    val measurer = rememberTextMeasurer()
    val names = remember(genres, reelStyle) {
        genres.shares.map { measurer.measure(it.name, reelStyle, softWrap = false, maxLines = 1) }
    }
    // how many lines the reel runs past before it stops on the favourite, a couple of turns of the whole list
    val spins = (names.size * 2 + 3).coerceAtLeast(9)

    // the reel: line 0 is the favourite; every line moves down until line 0 sits where the page ends up
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val s = seconds()
                val l = outAt(s, d, 0.9f)
                if (!showing(inAt(s, 0f, 0.8f) * (1f - l))) return@graphicsLayer
                translationY = m.y(120f * l)
                val p = seg(s, 0.1f, ReelLandAt)
                val linesPerSecond = spins * 3f * (1f - p) * (1f - p) / (ReelLandAt - 0.1f)
                blurAlong(0f, (linesPerSecond * ReelGap / 60f).coerceAtMost(20f) + l * 12f)
            }
            .drawBehind {
                val s = seconds()
                val u = -spins * (1f - easeOutCubic(seg(s, 0.1f, ReelLandAt)))
                val landed = smoothSeg(s, ReelLandAt - 0.2f, ReelLandAt + 0.6f)
                val first = floor(u - (900f - GenreBaseline) / ReelGap).toInt() - 1
                val last = ceil(u + GenreBaseline / ReelGap).toInt() + 1
                for (i in first..last) {
                    val alpha = if (i == 0) lerpF(0.5f, 1f, landed) else 0.5f * (1f - landed)
                    if (alpha <= 0.003f) continue
                    val line = names[Math.floorMod(i, names.size)]
                    val baseline = m.y(GenreBaseline + (u - i) * ReelGap)
                    drawText(line, topLeft = Offset(m.x(GenreX), baseline - line.firstBaseline), alpha = alpha)
                }
            },
    )

    // the ring, circling over the reel, then zooming into its middle until the covers fly past the edges
    for (c in 0 until RingCovers) {
        RwArt(covers.getOrNull(c % covers.size.coerceAtLeast(1)), m, density, RingBase, cachedRecapCornerShape(m.s(RingBase * 0.17f)), ArtTile) {
            val s = seconds()
            val e = inAt(s, 0.1f + 0.04f * c, 1.1f)
            val zoom = outAt(s, RingZoomAt, 1.4f)
            if (!showing(e * (1f - seg(zoom, 0.75f, 1f)))) return@RwArt
            val angle = 2f * PI.toFloat() * c / RingCovers + RingTurn * s - PI.toFloat() / 2f
            val radius = lerpF(70f, RingRadius, e) * (1f + 3.6f * zoom)
            val cover = lerpF(70f, RingCover, e) * (1f + 2.2f * zoom)
            transformOrigin = TransformOrigin(0f, 0f)
            val sc = cover / RingBase
            scaleX = sc
            scaleY = sc
            translationX = m.x(RingX) + m.s(radius * cos(angle) - cover / 2f)
            translationY = m.y(RingY) + m.s(radius * sin(angle) - cover / 2f)
            blurAlong(0f, 0f, (1f - e) * 10f + zoom * 18f)
        }
    }

    // once the ring is gone, the stack slides in from the top left
    for (c in GenreStack.indices) {
        RwArt(covers.getOrNull(c % covers.size.coerceAtLeast(1)), m, density, StackCard, cachedRecapCornerShape(m.s(30f)), ArtTile) {
            val s = seconds()
            val e = inAt(s, 4.9f + 0.08f * c, 1.2f)
            val drain = outAt(s, d, 1.3f)
            if (!showing(e * (1f - seg(drain, 0.8f, 1f)))) return@RwArt
            translationX = m.x(GenreStack[c][0] - 360f * (1f - e) + 360f * drain)
            translationY = m.y(GenreStack[c][1] - 360f * (1f - e) + 480f * drain)
            blurAlong(0f, 0f, (1f - e) * 16f + sin(PI.toFloat() * drain) * 16f)
        }
    }

    RwText(stringResource(R.string.rw_fav_genre), m.type(23f, density)) {
        val s = seconds()
        val e = inAt(s, 5.0f)
        val l = outAt(s, d + 0.05f, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(45f)
        translationY = m.y(705f + (1f - e) * 24f + 120f * l)
        blurAlong(0f, (1f - e) * 10f + l * 12f)
    }
}
