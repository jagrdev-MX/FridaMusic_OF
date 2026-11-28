// the yearly story's artist pages: artists floating past again and again, the winner, the top five, and the one that stayed on top for months

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.mochyy.mochymusic.R
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

// the bubbles as the concept has them mid-rise: left, top, size
private val BubbleSpots = arrayOf(
    floatArrayOf(195f, 22f, 181f),
    floatArrayOf(40f, 287f, 155f),
    floatArrayOf(207f, 352f, 181f),
    floatArrayOf(63f, 473f, 155f),
    floatArrayOf(233f, 643f, 155f),
    floatArrayOf(55f, 762f, 181f),
)

// smaller artists far behind the words, out of focus and rising slower: left, top, size, how soft
private val FarBubbleSpots = arrayOf(
    floatArrayOf(300f, 120f, 92f, 9f),
    floatArrayOf(118f, 196f, 78f, 11f),
    floatArrayOf(318f, 470f, 104f, 8f),
    floatArrayOf(8f, 560f, 86f, 10f),
    floatArrayOf(172f, 690f, 96f, 9f),
    floatArrayOf(304f, 820f, 80f, 11f),
    floatArrayOf(150f, 40f, 70f, 12f),
)

// the winner's circle once it's in, which is also where the list's first row starts from
private const val HeroCircleX = 156f
private const val HeroCircleY = 337f
private const val HeroCircle = 208f

// the top five's settled column, and the zigzag and stretch they fly in on
private const val ListX = 35f
private const val ListCircle = 90f
private val ListTops = floatArrayOf(198f, 302f, 410f, 518f, 630f)
private val ListZig = floatArrayOf(31f, 143f, 23f, 156f, 26f)
private val ListStretch = floatArrayOf(-46f, -22f, 6f, 61f, 109f)

// the streak page's circle
private const val StreakX = 41f
private const val StreakY = 201f
private const val StreakCircle = 209f

@Composable
internal fun RewarpArtistScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float) {
    val hero = bundle.heroArtist ?: return
    val density = LocalDensity.current
    val d = RewarpChapter.ARTIST.durationSec
    // with a list after it, the list takes the winner's circle over; on its own the circle leaves with the words
    val handsOff = bundle.stats.topArtists.size >= 2
    val minutes = remember(hero.playTimeMs) { (hero.playTimeMs / 60_000L).toInt() }
    val bubbles = bundle.bubbleArtists

    // the far artists go first so the words and the near circles pass in front of them
    for (k in FarBubbleSpots.indices) {
        val spot = FarBubbleSpots[k]
        RwArt(bubbles.getOrNull((BubbleSpots.size + k) % bubbles.size.coerceAtLeast(1)), m, density, spot[2], CircleShape, ArtStream) {
            val s = seconds()
            val appear = inAt(s, 0.1f + 0.07f * k, 1.1f)
            val fly = outAt(s, 3.2f, 2.0f)
            val y = spot[1] + (2.4f - s) * 66f + (1f - appear) * 70f - 900f * fly
            if (!showing(if (y > 880f || y < -spot[2] - 20f) 0f else appear * 0.82f)) return@RwArt
            translationX = m.x(spot[0] + sin(s * 0.7f + k * 2.1f) * 4f)
            translationY = m.y(y)
            val rise = sin(PI.toFloat() * fly) * 14f
            blurAlong(0f, rise, both = maxOf(spot[3], rise))
        }
    }

    RwText(stringResource(R.string.rw_again_and_again), m.type(32f, density, alpha = RwSoft, lineHeight = 1.03f)) {
        val s = seconds()
        val e = inAt(s, 0.1f)
        val l = outAt(s, d, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(lerpF(80f, 36f, moveAt(s, 0.5f, 3.9f)) + 70f * (1f - e) - 300f * l)
        translationY = m.y(193f)
        blurAlong((1f - e) * 12f + l * 16f, 0f)
    }

    // the year's other artists rise slowly, then float off the top
    for (k in BubbleSpots.indices) {
        val spot = BubbleSpots[k]
        RwArt(bubbles.getOrNull(k % bubbles.size.coerceAtLeast(1)), m, density, spot[2], CircleShape, ArtTile) {
            val s = seconds()
            val appear = inAt(s, 0.05f + 0.08f * k, 0.9f)
            val fly = outAt(s, 3.1f, 2.0f)
            val y = spot[1] + (2.4f - s) * 110f + (1f - appear) * 120f - 1050f * fly
            if (!showing(if (y > 880f || y < -spot[2] - 20f) 0f else appear)) return@RwArt
            val sc = lerpF(0.7f, 1f, appear)
            scaleX = sc
            scaleY = sc
            translationX = m.x(spot[0] + sin(s * 0.9f + k * 1.3f) * 5f)
            translationY = m.y(y)
            blurAlong(0f, sin(PI.toFloat() * fly) * 18f + (1f - appear) * 8f)
        }
    }

    // the winner rises in from below as its picture fills the background
    RwArt(hero.thumbnailUrl, m, density, HeroCircle, CircleShape, ArtTile) {
        val s = seconds()
        val e = inAt(s, 4.9f, 1.3f)
        val l = if (handsOff) 0f else outAt(s, d, 0.9f)
        if (!showing(if (handsOff && s >= d) 0f else e * (1f - l))) return@RwArt
        val sc = lerpF(0.86f, 1f, e)
        scaleX = sc
        scaleY = sc
        translationX = m.x(HeroCircleX - 320f * l)
        translationY = m.y(HeroCircleY + (1f - e) * 560f)
        blurAlong(l * 16f, (1f - e) * 18f)
    }

    RwText(hero.name, m.type(63f, density, align = TextAlign.End), width = m.dp(330f, density), minSize = m.sp(34f, density)) {
        val s = seconds()
        val e = inAt(s, 5.5f)
        val l = outAt(s, d, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(362f) - size.width - m.s(320f) * l
        translationY = m.y(624f + (1f - e) * 40f)
        blurAlong(l * 16f, (1f - e) * 14f)
    }
    RwText(pluralStringResource(R.plurals.rw_plays_this_year, hero.plays, formatNumber(hero.plays.toLong())), m.type(23f, density)) {
        val s = seconds()
        val e = inAt(s, 5.65f)
        val l = outAt(s, d + 0.04f, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(364f) - size.width - m.s(320f) * l
        translationY = m.y(667f + (1f - e) * 36f)
        blurAlong(l * 16f, (1f - e) * 12f)
    }
    RwText(pluralStringResource(R.plurals.rw_minutes_count, minutes, formatNumber(minutes.toLong())), m.type(23f, density)) {
        val s = seconds()
        val e = inAt(s, 5.8f)
        val l = outAt(s, d + 0.08f, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(363f) - size.width - m.s(320f) * l
        translationY = m.y(703f + (1f - e) * 36f)
        blurAlong(l * 16f, (1f - e) * 12f)
    }
}

// ---------------------------------------------------------------------------------------------
// the top five

// how far row [i] is on its way into the column
private fun listMove(i: Int, s: Float): Float = moveAt(s, 0.09f * i, 1.5f)

// row [i]'s circle: the first one shrinks out of the winner's circle, the rest fly in from the right on a zigzag
private fun listLeft(i: Int, s: Float): Float {
    val p = listMove(i, s)
    val from = if (i == 0) HeroCircleX else ListX + 420f
    return lerpF(from, ListX, p) + ListZig[i] * sin(PI.toFloat() * p)
}

private fun listTop(i: Int, s: Float): Float {
    val p = listMove(i, s)
    return if (i == 0) lerpF(HeroCircleY, ListTops[0], p) else ListTops[i] + ListStretch[i] * (1f - p)
}

private fun listSize(i: Int, s: Float): Float = if (i == 0) lerpF(HeroCircle, ListCircle, listMove(0, s)) else ListCircle

@Composable
internal fun RewarpArtistListScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float, handsOffStreak: Boolean) {
    val density = LocalDensity.current
    val d = RewarpChapter.ARTIST_LIST.durationSec
    val artists = bundle.listArtists
    // the streak's artist keeps its circle where it is; the streak page grows it from there
    val keep = if (handsOffStreak) bundle.streakListIndex else -1

    RwText(stringResource(R.string.rw_top_artists), m.type(34f, density)) {
        val s = seconds()
        val e = inAt(s, 0.8f)
        val l = outAt(s, d, 0.8f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(37f)
        translationY = m.y(163f - (1f - e) * 24f - l * 40f)
        blurAlong(0f, (1f - e) * 12f + l * 12f)
    }

    artists.forEachIndexed { i, artist ->
        fun leave(s: Float): Float = outAt(s, d - 0.1f + 0.06f * i, 0.9f)
        val base = if (i == 0) HeroCircle else ListCircle

        RwArt(artist.thumbnailUrl, m, density, base, CircleShape, ArtTile) {
            val s = seconds()
            if (i == keep && s >= d) {
                showing(0f)
                return@RwArt
            }
            val appear = if (i == 0) (if (s >= 0f) 1f else 0f) else inAt(s, 0.09f * i, 0.6f)
            val l = if (i == keep) 0f else leave(s)
            if (!showing(appear * (1f - l))) return@RwArt
            transformOrigin = TransformOrigin(0f, 0f)
            val sc = listSize(i, s) / base
            scaleX = sc
            scaleY = sc
            translationX = m.x(listLeft(i, s) - 360f * l)
            translationY = m.y(listTop(i, s))
            blurAlong(sin(PI.toFloat() * listMove(i, s)) * (if (i == 0) 6f else 14f) + l * 16f, 0f)
        }

        // the rank and name ride along beside their circle
        fun labelIn(s: Float): Float = if (i == 0) inAt(s, 0.9f, 0.6f) else inAt(s, 0.09f * i + 0.2f, 0.7f)

        RwText("${i + 1}", m.type(32f, density)) {
            val s = seconds()
            val l = leave(s)
            if (!showing(labelIn(s) * (1f - l))) return@RwText
            val circle = listSize(i, s)
            translationX = m.x(listLeft(i, s) + circle + 31f - 360f * l)
            translationY = m.y(listTop(i, s) + circle * 0.52f)
            blurAlong(sin(PI.toFloat() * listMove(i, s)) * 12f + l * 16f, 0f)
        }
        RwText(artist.name, m.type(20f, density), width = m.dp(220f, density)) {
            val s = seconds()
            val l = leave(s)
            if (!showing(labelIn(s) * (1f - l))) return@RwText
            val circle = listSize(i, s)
            translationX = m.x(listLeft(i, s) + circle + 31f - 360f * l)
            translationY = m.y(listTop(i, s) + circle * 0.52f + 24f)
            blurAlong(sin(PI.toFloat() * listMove(i, s)) * 12f + l * 16f, 0f)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// "2 in a row": the artist on top of consecutive months

@Composable
internal fun RewarpStreakScene(bundle: RewarpBundle, m: Mock, seconds: () -> Float, fromList: Boolean) {
    val streak = bundle.extras.streak ?: return
    val density = LocalDensity.current
    val d = RewarpChapter.STREAK.durationSec
    val slot = if (fromList) bundle.streakListIndex else -1
    val span = remember(streak) {
        fun short(month: Int) = Month.of(month).getDisplayName(TextStyle.SHORT, Locale.getDefault()).lowercase(Locale.getDefault())
        "${short(streak.firstMonth)}–${short(streak.lastMonth)}"
    }

    RwArt(streak.thumbnailUrl, m, density, StreakCircle, CircleShape, ArtTile) {
        val s = seconds()
        val l = outAt(s, d, 0.9f)
        if (slot >= 0) {
            // grows out of its row in the list, which hands it over right at this page's start
            if (!showing(if (s < 0f) 0f else 1f - l)) return@RwArt
            val p = moveAt(s, 0f, 1.3f)
            transformOrigin = TransformOrigin(0f, 0f)
            val sc = lerpF(ListCircle, StreakCircle, p) / StreakCircle
            scaleX = sc
            scaleY = sc
            translationX = m.x(lerpF(ListX, StreakX, p) - 320f * l)
            translationY = m.y(lerpF(ListTops[slot], StreakY, p))
            blurAlong(l * 16f, 0f, sin(PI.toFloat() * p) * 8f)
        } else {
            val e = inAt(s, 0.2f, 1.2f)
            if (!showing(e * (1f - l))) return@RwArt
            val sc = lerpF(0.86f, 1f, e)
            scaleX = sc
            scaleY = sc
            translationX = m.x(StreakX - 320f * l)
            translationY = m.y(StreakY + (1f - e) * 560f)
            blurAlong(l * 16f, (1f - e) * 18f)
        }
    }

    RwText(stringResource(R.string.rw_streak_in_a_row, streak.months), m.type(24f, density)) {
        val s = seconds()
        val e = inAt(s, 0.4f)
        val l = outAt(s, d, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(46f - 320f * l)
        translationY = m.y(156f - (1f - e) * 20f)
        blurAlong(l * 16f, (1f - e) * 10f)
    }
    RwText(streak.name, m.type(63f, density), width = m.dp(330f, density), minSize = m.sp(34f, density)) {
        val s = seconds()
        val e = inAt(s, 0.7f)
        val l = outAt(s, d + 0.04f, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(42f - 320f * l)
        translationY = m.y(489f + (1f - e) * 36f)
        blurAlong(l * 16f, (1f - e) * 14f)
    }
    RwText(stringResource(R.string.rw_streak_fav_in, span), m.type(23f, density)) {
        val s = seconds()
        val e = inAt(s, 0.85f)
        val l = outAt(s, d + 0.08f, 0.9f)
        if (!showing(e * (1f - l))) return@RwText
        translationX = m.x(45f - 320f * l)
        translationY = m.y(532f + (1f - e) * 30f)
        blurAlong(l * 16f, (1f - e) * 12f)
    }
}
