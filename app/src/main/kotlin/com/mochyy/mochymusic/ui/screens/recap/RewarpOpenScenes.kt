// the yearly story's first and last pages: Rewrap 2026, the year rows and the Recap band, a small part of them, your minutes, and the close

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import com.mochyy.mochymusic.R
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

// routes a page to its scene; [seconds] is the page's own clock, read only in layers
@Composable
internal fun RewarpChapterContent(
    chapter: RewarpChapter,
    bundle: RewarpBundle,
    m: Mock,
    seconds: () -> Float,
    previous: RewarpChapter?,
    next: RewarpChapter?,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        when (chapter) {
            RewarpChapter.INTRO -> RewarpIntroScene(bundle, m, seconds)
            RewarpChapter.SMALL_PART -> RewarpSmallPartScene(m, seconds)
            RewarpChapter.MINUTES -> RewarpMinutesScene(bundle, m, seconds)
            RewarpChapter.ARTIST -> RewarpArtistScene(bundle, m, seconds)
            RewarpChapter.ARTIST_LIST -> RewarpArtistListScene(bundle, m, seconds, handsOffStreak = next == RewarpChapter.STREAK)
            RewarpChapter.STREAK -> RewarpStreakScene(bundle, m, seconds, fromList = previous == RewarpChapter.ARTIST_LIST)
            RewarpChapter.SONGS -> RewarpSongsScene(bundle, m, seconds)
            RewarpChapter.TOP_SONG -> RewarpTopSongScene(bundle, m, seconds)
            RewarpChapter.ALBUM_INTRO -> RewarpAlbumIntroScene(bundle, m, seconds)
            RewarpChapter.TOP_ALBUM -> RewarpTopAlbumScene(bundle, m, seconds)
            RewarpChapter.GENRE -> RewarpGenreScene(bundle, m, seconds)
            RewarpChapter.OUTRO -> RewarpOutroScene(bundle, m, seconds)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// the opening: "Rewrap 2026", then the year rows and the "Recap" band, then "a year can have a lot of stories"

// one of the four year rows: its baseline, how see-through it is, when and how fast it slides, and the gaps to its covers
@Immutable
private class YearRow(val baseline: Float, val alpha: Float, val start: Float, val speed: Float, val gap: Float, val gap2: Float)

private fun yearRows(year: Int): List<YearRow> {
    val rng = Random(year * 7919L)
    fun pace(base: Float) = base * (0.9f + rng.nextFloat() * 0.2f)
    return listOf(
        YearRow(252f, 1.00f, 6.5f, pace(58f), 58f, 40f),
        YearRow(376f, 0.84f, 6.1f, pace(84f), 40f, 30f),
        YearRow(491f, 0.64f, 5.9f, pace(100f), 70f, 26f),
        YearRow(616f, 0.44f, 6.0f, pace(118f), 24f, 64f),
    )
}

private const val HeroYearX = 36f
private const val HeroYearBaseline = 777f
private const val RowX = 118f
private const val RowCover = 98f

// how far a row has slid left: it eases into its pace, then whooshes off as the next page comes in
private fun rowSlide(row: YearRow, s: Float): Float {
    val u = (s - row.start).coerceAtLeast(0f)
    val cruise = row.speed * (u - (1f - exp(-2.2f * u)) / 2.2f)
    return cruise + 640f * outAt(s, 12.5f, 1.7f)
}

private fun rowBlur(row: YearRow, s: Float): Float {
    val u = (s - row.start).coerceAtLeast(0f)
    val cruise = row.speed * (1f - exp(-2.2f * u)) / 30f
    return cruise + sin(PI.toFloat() * seg(s, 12.5f, 14.2f)) * 16f
}

@Composable
private fun RewarpIntroScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float) {
    val density = LocalDensity.current
    val year = bundle.year.toString()
    val yearStyle = m.type(130f, density)
    val measurer = rememberTextMeasurer()
    val yearWidth = remember(year, yearStyle, m) {
        measurer.measure(year, yearStyle, softWrap = false, maxLines = 1).size.width / m.s(1f)
    }
    val rows = remember(bundle.year) { yearRows(bundle.year) }
    val covers = bundle.yearCovers
    val coverShape = cachedRecapCornerShape(m.s(20f))
    val d = RewarpChapter.INTRO.durationSec

    HeroMark(m, density, seconds, enterAt = 0.1f, leaveAt = 4.95f)

    // the hero year flies up into the top row; the others fan out from under it, so they're drawn first
    for (i in rows.indices.reversed()) {
        val row = rows[i]
        val fanAt = 5.45f + 0.12f * i

        fun baselineAt(s: Float): Float = when (i) {
            0 -> lerpF(HeroYearBaseline, row.baseline, moveAt(s, 5.0f, 1.1f))
            else -> lerpF(rows[0].baseline, row.baseline, moveAt(s, fanAt, 0.9f))
        }

        fun leftAt(s: Float): Float = when (i) {
            0 -> lerpF(HeroYearX, RowX, moveAt(s, 5.0f, 1.1f))
            else -> RowX
        } - rowSlide(row, s)

        for (j in 0 until 2) {
            val url = covers.getOrNull((i * 2 + j) % covers.size.coerceAtLeast(1))
            RwArt(url, m, density, RowCover, coverShape, ArtStream) {
                val s = seconds()
                val shown = if (i == 0) seg(moveAt(s, 5.0f, 1.1f), 0.95f, 1f) else inAt(s, fanAt, 0.6f)
                val x = leftAt(s) + yearWidth + row.gap + j * (RowCover + row.gap2)
                val offScreen = x > 410f || x < -RowCover - 10f
                if (!showing(if (offScreen) 0f else shown * (1f - seg(s, 14.0f, 14.8f)))) return@RwArt
                translationX = m.x(x)
                translationY = m.y(baselineAt(s) - 100f)
                blurAlong(rowBlur(row, s), 0f)
            }
        }

        RwText(year, yearStyle.copy(color = Color.White.copy(alpha = row.alpha))) {
            val s = seconds()
            val shown = if (i == 0) inAt(s, 0.3f, 1.0f) else inAt(s, fanAt, 0.6f)
            val x = leftAt(s)
            if (!showing(if (x < -yearWidth - 10f) 0f else shown * (1f - seg(s, 14.0f, 14.8f)))) return@RwText
            translationX = m.x(x)
            translationY = m.y(baselineAt(s) + if (i == 0) (1f - shown) * 44f else 0f)
            val fly = if (i == 0) sin(PI.toFloat() * moveAt(s, 5.0f, 1.1f)) * 12f else sin(PI.toFloat() * moveAt(s, fanAt, 0.9f)) * 8f
            blurAlong(rowBlur(row, s), if (i == 0) (1f - shown) * 14f else 0f, fly)
        }
    }

    // the white band rising from the bottom with "Rewrap" sweeping across it
    Box(
        modifier = Modifier
            .placeOrigin()
            .graphicsLayer {
                val s = seconds()
                val raised = moveAt(s, 5.6f, 0.9f) * (1f - moveAt(s, 8.7f, 0.9f))
                if (!showing(if (raised > 0.001f) 1f else 0f)) return@graphicsLayer
                translationY = m.y(874f - 222f * raised)
            }
            .fillMaxWidth()
            .height(with(density) { m.y(230f).toDp() })
            .background(Color.White),
    ) {
        RwText(stringResource(R.string.rw_brand_name), m.type(234f, density, color = Color(0xFF8C8C8C))) {
            val s = seconds()
            translationX = m.x(30f - 440f * seg(s, 5.6f, 9.6f))
            translationY = m.y(198f)
        }
    }

    RwText(stringResource(R.string.rw_year_stories), m.type(31f, density, lineHeight = 1.29f)) {
        val s = seconds()
        val e = inAt(s, 9.6f)
        val l = outAt(s, d, 0.8f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(43f)
        translationY = m.y(769f + (1f - e) * 34f - l * 44f)
        blurAlong(0f, (1f - e) * 12f + l * 12f)
    }
}

// the mochy mark and "Rewrap" above the year, bottom left, as the story opens and as it closes
@Composable
private fun HeroMark(m: Mock, density: Density, seconds: () -> Float, enterAt: Float, leaveAt: Float) {
    Icon(
        painter = painterResource(R.drawable.ic_mochy_mark),
        contentDescription = null,
        tint = Color.White.copy(alpha = 0.62f),
        modifier = Modifier
            .placeOrigin()
            .graphicsLayer {
                val s = seconds()
                val e = inAt(s, enterAt)
                val l = outAt(s, leaveAt, 0.8f)
                if (!showing(e * (1f - l))) return@graphicsLayer
                translationX = m.x(33f)
                translationY = m.y(481f + (1f - e) * 40f + l * 70f)
                blurAlong(0f, (1f - e) * 14f + l * 14f)
            }
            .requiredSize(m.dp(76f, density), m.dp(83f, density)),
    )
    RwText(stringResource(R.string.rw_brand_name), m.type(62f, density, alpha = RwSoft)) {
        val s = seconds()
        val e = inAt(s, enterAt + 0.1f)
        val l = outAt(s, leaveAt + 0.1f, 0.8f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(37f)
        translationY = m.y(648f + (1f - e) * 40f + l * 70f)
        blurAlong(0f, (1f - e) * 14f + l * 14f)
    }
}

// ---------------------------------------------------------------------------------------------
// "and this is a small part of them", coming in the same way the rows left

@Composable
private fun RewarpSmallPartScene(m: Mock, seconds: () -> Float) {
    val density = LocalDensity.current
    val d = RewarpChapter.SMALL_PART.durationSec

    RwText(stringResource(R.string.rw_small_part_eyebrow), m.type(32f, density, alpha = RwSoft)) {
        val s = seconds()
        val e = inAt(s, 0.15f, 1.1f)
        val l = outAt(s, d, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(362f) - size.width + m.s(140f) * (1f - e) - m.s(220f) * l
        translationY = m.y(168f)
        blurAlong((1f - e) * 14f + l * 16f, 0f)
    }
    RwText(stringResource(R.string.rw_small_part_title), m.type(64f, density, align = TextAlign.End)) {
        val s = seconds()
        val e = inAt(s, 0.28f, 1.1f)
        val l = outAt(s, d + 0.06f, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(372f) - size.width + m.s(160f) * (1f - e) - m.s(240f) * l
        translationY = m.y(232f)
        blurAlong((1f - e) * 16f + l * 18f, 0f)
    }
}

// ---------------------------------------------------------------------------------------------
// the minutes: the giant number and MINUTES sweep through, "My minutes" docks top left, then the biggest day

@Composable
private fun RewarpMinutesScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float) {
    val density = LocalDensity.current
    val minutes = remember(bundle.totalMinutes) { formatNumber(bundle.totalMinutes) }
    val numberStyle = m.type(116f, density)
    val measurer = rememberTextMeasurer()
    val numberBaseline = remember(minutes, numberStyle) {
        measurer.measure(minutes, numberStyle.copy(fontFeatureSettings = "tnum"), softWrap = false, maxLines = 1).firstBaseline
    }
    val d = RewarpChapter.MINUTES.durationSec

    RwText(stringResource(R.string.rw_minutes_giant), m.type(200f, density, alpha = 0.82f)) {
        val s = seconds()
        val e = inAt(s, 0.15f, 1.3f)
        val sweep = moveAt(s, 3.0f, 2.3f)
        if (!showing(if (sweep >= 0.999f) 0f else e)) return@RwText
        translationX = m.x(62f) + m.s(520f) * (1f - e) - (size.width + m.s(140f)) * sweep
        translationY = m.y(771f)
        blurAlong((1f - e) * 18f + sin(PI.toFloat() * sweep) * 22f, 0f)
    }

    // the number rolls in with the word and lingers a moment after it
    OdometerText(
        text = minutes,
        style = numberStyle,
        progress = { seg(seconds(), 0.2f, 1.9f) },
        modifier = Modifier
            .placeOrigin()
            .graphicsLayer {
                val s = seconds()
                val e = inAt(s, 0.1f, 1.3f)
                val l = outAt(s, 3.7f, 1.3f)
                if (!showing(if (l >= 0.999f) 0f else e)) return@graphicsLayer
                translationX = m.x(39f) + m.s(420f) * (1f - e) - (size.width + m.s(100f)) * l
                translationY = m.y(591f) - numberBaseline
                blurAlong((1f - e) * 16f + sin(PI.toFloat() * l) * 18f, 0f)
            },
    )

    // "My minutes" comes in top right during the sweep, then slides over to the left
    fun dockX(s: Float): Float = lerpF(158f, 41f, moveAt(s, 4.8f, 1.2f)) + 90f * (1f - inAt(s, 3.5f))

    fun dockBlur(s: Float): Float = (1f - inAt(s, 3.5f)) * 12f + sin(PI.toFloat() * moveAt(s, 4.8f, 1.2f)) * 10f

    RwText(stringResource(R.string.rw_my_minutes), m.type(31f, density, alpha = RwSoft)) {
        val s = seconds()
        val l = outAt(s, d, 0.8f)
        if (!showing(inAt(s, 3.5f) * (1f - l))) return@RwText
        translationX = m.x(dockX(s))
        translationY = m.y(168f - l * 36f)
        blurAlong(dockBlur(s), l * 12f)
    }
    RwText(minutes, m.type(65f, density)) {
        val s = seconds()
        val l = outAt(s, d + 0.05f, 0.8f)
        if (!showing(inAt(s, 3.6f) * (1f - l))) return@RwText
        translationX = m.x(dockX(s - 0.1f))
        translationY = m.y(233f - l * 36f)
        blurAlong(dockBlur(s - 0.1f), l * 12f)
    }

    // the biggest day rises in bottom right
    RwText(
        text = bundle.biggestDayLabel,
        style = m.type(96f, density, align = TextAlign.End),
        width = m.dp(330f, density),
        minSize = m.sp(56f, density),
    ) {
        val s = seconds()
        val e = inAt(s, 5.9f, 1.1f)
        val l = outAt(s, d, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(353f) - size.width
        translationY = m.y(706f + (1f - e) * 56f + l * 70f)
        blurAlong(0f, (1f - e) * 14f + l * 14f)
    }
    RwText(stringResource(R.string.rw_biggest_day), m.type(31f, density, alpha = RwSoft, lineHeight = 1.06f, align = TextAlign.End)) {
        val s = seconds()
        val e = inAt(s, 6.05f, 1.1f)
        val l = outAt(s, d + 0.05f, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(360f) - size.width
        translationY = m.y(760f + (1f - e) * 56f + l * 70f)
        blurAlong(0f, (1f - e) * 14f + l * 14f)
    }
}

// ---------------------------------------------------------------------------------------------
// the close: "see you next year" over the picture, "Rewrap" and the year running huge off the bottom

private const val OutroYearSize = 300f

@Composable
private fun RewarpOutroScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float) {
    val density = LocalDensity.current
    RwText(stringResource(R.string.rw_outro_title), m.type(64f, density, alpha = 0.82f, lineHeight = 0.88f)) {
        val s = seconds()
        val e = inAt(s, 0.3f, 1.1f)
        if (!showing(e)) return@RwText
        translationX = m.x(28f)
        translationY = m.y(187f + (1f - e) * 46f)
        blurAlong(0f, (1f - e) * 16f)
    }
    RwText(stringResource(R.string.rw_outro_hint), m.type(26f, density, alpha = 0.6f, lineHeight = 0.9f)) {
        val s = seconds()
        val e = inAt(s, 0.65f)
        if (!showing(e)) return@RwText
        translationX = m.x(28f)
        translationY = m.y(290f + (1f - e) * 30f)
        blurAlong(0f, (1f - e) * 12f)
    }
    RwText(stringResource(R.string.rw_brand_name), m.type(62f, density, alpha = RwSoft)) {
        val s = seconds()
        val e = inAt(s, 0.9f)
        if (!showing(e)) return@RwText
        translationX = m.x(28f)
        translationY = m.y(601f + (1f - e) * 40f)
        blurAlong(0f, (1f - e) * 14f)
    }
    // the year rises out of the bottom edge and keeps drifting left, too big to ever fit
    RwText(bundle.year.toString(), m.type(OutroYearSize, density)) {
        val s = seconds()
        val e = inAt(s, 1.05f, 1.3f)
        if (!showing(e)) return@RwText
        translationX = m.x(-6f - (s - 1.05f).coerceAtLeast(0f) * 7f)
        translationY = m.y(870f + (1f - e) * 160f)
        blurAlong(0f, (1f - e) * 18f)
    }
}
