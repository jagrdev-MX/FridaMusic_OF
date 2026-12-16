// RewrapHero.kt

package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.player.flagship.downscaledLayer
import com.mochyy.mochymusic.ui.screens.recap.FluidLiquidBackdrop
import com.mochyy.mochymusic.ui.screens.recap.MonthlyFluidPalette
import com.mochyy.mochymusic.ui.screens.recap.RewarpBundle
import com.mochyy.mochymusic.ui.screens.recap.loadRewarpYear
import com.mochyy.mochymusic.ui.screens.recap.rewarpExtras
import com.mochyy.mochymusic.ui.screens.recap.rewrapYearFor
import com.mochyy.mochymusic.ui.screens.recap.smoothSeg
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.resize
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.LocalDate
import kotlin.math.sin

// the year that's out, for the hero card and the year card it shares
class RewrapHeroCard internal constructor(internal val bundle: RewarpBundle) {
    val year: Int get() = bundle.year
    val covers: List<String> get() = bundle.songCovers.take(4)
}

/** the hero card that opens your yearly rewrap, there from the 1st of december to the 6th of january */
@Immutable
data class RewrapHeroItem(val card: RewrapHeroCard) : HeroCarouselItem {
    override fun label(isPlaying: Boolean): HeroLabel = HeroLabel("Frida Chirp", textRes = R.string.rw_brand_name)
    override val mainText: String = "Your year in Frida Chirp"
    override val subText: String = ""
    override val thumbnailUrl: String? = null
    override val mediaId: String? = null
    override val songTitle: String? = null
    override val artistName: String? = null
    override val albumTitle: String? = null
    override val opensPage: Boolean = true
    override fun onPlay(playerConnection: PlayerConnection, navController: NavController) = Unit
}

/** the year's story when it's out and the year had enough in it, read once when home opens */
@Composable
fun rememberRewrapHero(): RewrapHeroCard? {
    val database = LocalDatabase.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val today by produceState(LocalDate.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                value = LocalDate.now()
                delay(60_000L)
            }
        }
    }
    val card by produceState<RewrapHeroCard?>(null, database, today) {
        if (rewrapYearFor(today) == null) return@produceState
        val (stats, plays) = loadRewarpYear(database, today) ?: return@produceState
        value = RewrapHeroCard(RewarpBundle(stats, rewarpExtras(plays, stats.topArtists), genres = null))
    }
    return card
}

// the concept's wash: teal on the left, warm peach at the top right, settling to near black
private val RewrapHeroPalette = MonthlyFluidPalette(
    deep = Color(0xFF12191C),
    mid = Color(0xFF2E6168),
    glow = Color(0xFFD69A62),
    secondary = Color(0xFF6A4630),
    highlight = Color(0xFF9FD6DC),
)

// the big year, teal into peach like the wash behind it
private val RewrapYearBrush = Brush.linearGradient(listOf(Color(0xFFA9E1E6).copy(alpha = 0.92f), Color(0xFFE6B07A).copy(alpha = 0.78f)))

// the cover staircase: each step's top-left as shares of the card, stepping down to the left
private val StairSteps = arrayOf(floatArrayOf(0.90f, 0.23f), floatArrayOf(0.75f, 0.33f), floatArrayOf(0.55f, 0.45f), floatArrayOf(0.38f, 0.58f))
private const val StairShare = 0.62f
private val StairBlank = Color(0xFFD9D9D9)

@Composable
internal fun RewrapHeroPage(
    item: RewrapHeroItem,
    pageOffset: () -> Float,
    wipeCurve: () -> Float,
    transitionBlur: Boolean,
    held: () -> Boolean,
    onView: () -> Unit,
    onShare: (RewrapHeroCard) -> Unit,
) {
    val peek = LocalHeroPeek.current
    val seconds = rememberHeroClock(running = { !held() })
    PageWipe(pageOffset = pageOffset, curve = wipeCurve, blur = transitionBlur, peek = peek) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(interactionSource = null, indication = null, onClick = onView)
                .pageMediaDrift(pageOffset, peek),
        ) {
            RewrapHeroArt(item.card, seconds)
        }

        HeroScrims()

        Box(
            modifier = Modifier
                .matchParentSize()
                .pageTextDrift(pageOffset, peek),
        ) {
            Column(Modifier.align(Alignment.BottomStart).padding(start = HomeContentInset, end = HomeContentInset, bottom = 64.dp)) {
                Text(text = stringResource(R.string.rw_hero_title), style = HomeTitleStyle, color = Color.White, maxLines = 2)
                Spacer(Modifier.height(11.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    HeroPill(kind = HeroPillKind.View, onClick = onView)
                    HeroPill(kind = HeroPillKind.Share, onClick = { onShare(item.card) })
                }
            }
        }
    }
}

// the wash drifting, the year breathing behind a staircase of your top songs that steps in each time the card comes round
@Composable
private fun RewrapHeroArt(card: RewrapHeroCard, seconds: () -> Float) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth
        val h = maxHeight
        val yearStyle = remember(w) {
            TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = with(density) { (w * 0.78f).toSp() },
                letterSpacing = (-0.06).em,
                brush = RewrapYearBrush,
            )
        }
        FluidLiquidBackdrop(
            palette = { RewrapHeroPalette },
            seconds = seconds,
            modifier = Modifier.fillMaxSize().downscaledLayer(),
        )
        BasicText(
            text = (card.year % 100).toString().padStart(2, '0'),
            style = yearStyle,
            softWrap = false,
            overflow = TextOverflow.Visible,
            modifier = Modifier
                .offset(x = -w * 0.07f, y = h * 0.25f - w * 0.2f)
                .graphicsLayer {
                    val t = seconds()
                    translationX = sin(t * 0.22f) * 6.dp.toPx()
                    alpha = smoothSeg(t, 0f, 0.9f)
                },
        )
        val stair = w * StairShare
        val shape = remember(stair) { RoundedCornerShape(stair * 0.12f) }
        val blank = remember { ColorPainter(StairBlank) }
        StairSteps.forEachIndexed { k, step ->
            AsyncImage(
                model = card.covers.getOrNull(k % card.covers.size.coerceAtLeast(1))?.resize(480, 480),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholder = blank,
                error = blank,
                fallback = blank,
                modifier = Modifier
                    .offset(x = w * step[0], y = h * step[1])
                    .requiredSize(stair)
                    .graphicsLayer {
                        val t = seconds()
                        val e = smoothSeg(t, 0.15f + 0.12f * k, 1.15f + 0.12f * k)
                        alpha = e
                        translationX = (1f - e) * 40.dp.toPx()
                        translationY = (1f - e) * 30.dp.toPx() + sin(t * 0.6f + k * 1.1f) * 3.dp.toPx()
                    }
                    .clip(shape),
            )
        }
    }
}

// the card's own clock; it stands still while home is covered or moving, so nothing redraws under the player
@Composable
private fun rememberHeroClock(running: () -> Boolean): () -> Float {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = -1L
        while (isActive) {
            if (!running()) {
                snapshotFlow { running() }.first { it }
                last = -1L
            }
            withInfiniteAnimationFrameNanos { now ->
                if (last >= 0L) time.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                last = now
            }
        }
    }
    return { time.floatValue }
}
