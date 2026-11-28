// RecapGreyScenes.kt

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.rememberDeviceTilt
import com.mochyy.mochymusic.ui.screens.setup.onboarding.IdCardAspect
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProfileIdCard
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import java.time.DayOfWeek
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------------------------
// geometry

/** sizes on the actual screen, plus a mapping from the 852dp-tall mock the grey pages were drawn on */
internal class StoryGeometry(val width: Float, val height: Float, val top: Float, val density: Float) {
    fun dp(v: Float): Float = v * density

    /** a y from the mock (an 852dp-tall phone), proportionally on this one */
    fun fy(mockDp: Float): Float = mockDp / 852f * height

    val inset: Float get() = dp(36f)
}

internal enum class AvatarSlot { Hey, Journey, Month, Weekday }

/** avatar centre x, centre y and diameter for a slot, written into [into] */
private fun StoryGeometry.avatar(slot: AvatarSlot, into: FloatArray) {
    when (slot) {
        AvatarSlot.Hey -> {
            into[0] = width / 2f
            into[1] = height * 0.43f
            into[2] = dp(127f)
        }
        AvatarSlot.Journey -> slot(dp(33f), top + dp(95f), dp(91f), into)
        AvatarSlot.Month -> slot(dp(33f), top + dp(106f), dp(143f), into)
        AvatarSlot.Weekday -> slot(dp(33f), top + dp(91f), dp(85f), into)
    }
}

private fun slot(left: Float, top: Float, d: Float, into: FloatArray) {
    into[0] = left + d / 2f
    into[1] = top + d / 2f
    into[2] = d
}

internal const val GiantWord = "MOCHY"

// the order the outer rows slide in as the columns turn into rows
private val HelloRows = intArrayOf(-2, 2, -3, 3, -4, 4)

// ---------------------------------------------------------------------------------------------
// the script

/** what the backdrop, the giant words and the avatar do in each chapter, by seconds into it */
internal object GreyScript {
    private val Slide = FastOutSlowInEasing

    /** how much of the liquid colour shows over the grey page, 0..1 */
    fun colour(chapter: RecapChapter, s: Float): Float = when {
        chapter.grey -> 0f
        chapter == RecapChapter.MONTH_MINUTES -> Slide.over(s, 0f, 1.4f)
        else -> 1f
    }

    /** the dot grid fades with the grey */
    fun dots(chapter: RecapChapter, s: Float): Float = when {
        chapter.grey -> 1f
        chapter == RecapChapter.MONTH_MINUTES -> 1f - Emphasized.over(s, 0f, 0.9f)
        else -> 0f
    }

    /** the single column the mochy page shows: where the story starts and where it goes home to */
    fun headerColumn(look: GiantLook) {
        look.plane(90f, GiantTextState.PageColumnCenterX, 0f, 1f, 1f)
        look.clearRows()
        look.row(0, GiantWord, 1f, 1f)
    }

    fun giant(chapter: RecapChapter, s: Float, month: String, day: String, liftPx: Float, look: GiantLook) {
        look.clearRows()
        when (chapter) {
            RecapChapter.HELLO -> {
                val warp = Slide.over(s, 0f, 1.2f)
                look.plane(lerpF(90f, 0f, warp), 0.5f, 0f, lerpF(1f, 0.74f, warp), 1f)
                for (i in -1..1) look.row(i, GiantWord, 1f, 1f)
                HelloRows.forEachIndexed { j, i -> look.row(i, GiantWord, Slide.over(s, 0.07f * j, 1f), 1f) }
            }
            RecapChapter.JOURNEY -> {
                look.plane(0f, 0.5f, -liftPx * Emphasized.over(s, 0f, 1.1f), 0.74f, 1f)
                for (i in -4..-2) look.row(i, GiantWord, 1f, 1f)
                for (i in -1..4) look.row(i, GiantWord, 1f - Slide.over(s, 0.06f * (i + 1), 0.62f), -1f)
            }
            RecapChapter.MONTH -> {
                look.plane(0f, 0.5f, -liftPx, 0.74f, 1f)
                for (i in -4..-2) look.row(i, GiantWord, 1f, 1f)
                for (i in -1..3) look.row(i, month, Slide.over(s, 0.26f + 0.08f * (i + 1), 1f), 1f)
            }
            RecapChapter.WEEKDAY -> weekday(s, month, day, liftPx, alpha = 1f, look)
            // the colour comes in and the day's rows fade under it
            RecapChapter.MONTH_MINUTES -> weekday(RecapChapter.WEEKDAY.durationSec, month, day, liftPx, 1f - Slide.over(s, 0f, 0.9f), look)
            RecapChapter.END -> {
                look.plane(0f, 0.5f, 0f, 0.74f, 0.9f * Emphasized.over(s, 0.3f, 1.2f))
                for (i in -4..4) look.row(i, GiantWord, Slide.over(s, 0.05f * (i + 4), 1f), 1f)
            }
            else -> look.plane(0f, 0.5f, 0f, 0.74f, 0f)
        }
    }

    // the month leaves first, then every row becomes the day (rows still showing a word slide it out before)
    private fun weekday(s: Float, month: String, day: String, liftPx: Float, alpha: Float, look: GiantLook) {
        look.plane(0f, 0.5f, -liftPx * (1f - Emphasized.over(s, 0.3f, 1.2f)), 0.74f, alpha)
        for (i in -4..4) {
            val j = i + 4
            val old: String?
            val outStart: Float
            val inStart: Float
            when {
                i <= -2 -> {
                    old = GiantWord
                    outStart = 0.63f + 0.06f * j
                    inStart = outStart + 0.52f
                }
                i <= 3 -> {
                    old = month
                    outStart = 0.05f * (3 - i)
                    inStart = max(0.63f + 0.06f * j, outStart + 0.52f)
                }
                else -> {
                    old = null
                    outStart = 0f
                    inStart = 0.63f + 0.06f * j
                }
            }
            if (old != null && s < inStart) {
                look.row(i, old, 1f - Slide.over(s, outStart, 0.52f), -1f)
            } else {
                look.row(i, day, Slide.over(s, inStart, 0.95f), 1f)
            }
        }
    }

    // the avatar into [into] as centre x, centre y, diameter, pop, ring (0 white, 1 grey) and alpha: pops in, climbs the pages, shrinks away with the colour
    fun avatar(chapter: RecapChapter, s: Float, geo: StoryGeometry, from: FloatArray, to: FloatArray, into: FloatArray) {
        fun between(a: AvatarSlot, b: AvatarSlot, m: Float) {
            geo.avatar(a, from)
            geo.avatar(b, to)
            into[0] = lerpF(from[0], to[0], m)
            into[1] = lerpF(from[1], to[1], m)
            into[2] = lerpF(from[2], to[2], m)
        }
        into[3] = 1f
        into[4] = 1f
        into[5] = 1f
        when (chapter) {
            RecapChapter.HELLO -> {
                between(AvatarSlot.Hey, AvatarSlot.Hey, 0f)
                into[3] = springFromRest(s - 0.52f, damping = 0.5f, stiffness = 200f)
                into[4] = 0f
                into[5] = if (s >= 0.52f) 1f else 0f
            }
            RecapChapter.JOURNEY -> {
                val m = Emphasized.over(s, 0f, 0.95f)
                between(AvatarSlot.Hey, AvatarSlot.Journey, m)
                into[4] = m
            }
            RecapChapter.MONTH -> between(AvatarSlot.Journey, AvatarSlot.Month, Emphasized.over(s, 0.12f, 0.95f))
            RecapChapter.WEEKDAY -> between(AvatarSlot.Month, AvatarSlot.Weekday, Emphasized.over(s, 0.10f, 0.95f))
            RecapChapter.MONTH_MINUTES -> {
                between(AvatarSlot.Weekday, AvatarSlot.Weekday, 0f)
                val leave = Slide.over(s, 0f, 0.7f)
                into[3] = 1f - 0.3f * leave
                into[5] = 1f - leave
            }
            else -> into[5] = 0f
        }
    }
}

/** a spring let go from rest at 0 towards 1, [t] seconds later */
internal fun springFromRest(t: Float, damping: Float, stiffness: Float): Float {
    if (t <= 0f) return 0f
    val w = sqrt(stiffness)
    val zw = damping * w
    val wd = w * sqrt(1f - damping * damping)
    return 1f - exp(-zw * t) * (cos(wd * t) + zw / wd * sin(wd * t))
}

// ---------------------------------------------------------------------------------------------
// shared text bits

internal fun recapBold(
    size: Float,
    lineHeight: Float = size * 1.1f,
    tracking: Float = -0.035f * size,
    weight: FontWeight = FontWeight.Bold,
) = TextStyle(
    fontFamily = InterFontFamily,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
    color = Color.White,
)

private val MonoHint = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 20.sp, color = Color.White)

private fun Modifier.at(x: Float, y: Float): Modifier = offset { IntOffset(x.roundToInt(), y.roundToInt()) }

/** puts a fixed-size child at the parent's top-left so graphicsLayer translations are absolute */
internal fun Modifier.layoutAtOrigin(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(p.width, p.height) { p.place(0, 0) }
}

/** line [index] of [count]: rises in (or slides in from [enterFromDp]) and slides out to [exitToDp] */
private fun Modifier.lineMotion(
    enter: () -> Float,
    exit: () -> Float,
    index: Int,
    count: Int,
    enterFromDp: Float = 0f,
    exitToDp: Float = -110f,
    riseDp: Float = 26f,
): Modifier = graphicsLayer {
    val e = easeOutCubic(stagger(enter(), index, count))
    val x = easeInCubic(stagger(exit(), index, count, length = 0.7f))
    alpha = e * (1f - x)
    translationX = (1f - e) * enterFromDp.dp.toPx() + x * exitToDp.dp.toPx()
    translationY = (1f - e) * riseDp.dp.toPx()
}

/** true while [still] holds; flips once, so a page leaves composition when it's done leaving */
@Composable
private fun showing(still: () -> Boolean): Boolean {
    val state = remember { derivedStateOf(still) }
    return state.value
}

// ---------------------------------------------------------------------------------------------
// the grey chapters

// a grey chapter's pages and avatar; a leaving page belongs to the next chapter, so each starts on the frame the last one ended
@Composable
internal fun GreyChapterScene(
    chapter: RecapChapter,
    data: RecapStoryData,
    geo: StoryGeometry,
    seconds: () -> Float,
    sheenSeconds: () -> Float,
) {
    val done = { 1f }
    val still = { 0f }
    Box(modifier = Modifier.fillMaxSize()) {
        when (chapter) {
            RecapChapter.HELLO -> HeyPage(data, geo, enter = { Emphasized.over(seconds(), 0.76f, 0.8f) }, exit = still)
            RecapChapter.JOURNEY -> {
                if (showing { seconds() < 0.45f }) HeyPage(data, geo, enter = done, exit = { Emphasized.over(seconds(), 0f, 0.42f) })
                JourneyPage(data, geo, enter = { seg(seconds(), 0.38f, 2.58f) }, exit = still)
            }
            RecapChapter.MONTH -> {
                if (showing { seconds() < 0.75f }) JourneyPage(data, geo, enter = done, exit = { FastOutSlowInEasing.over(seconds(), 0f, 0.7f) })
                MonthPage(data, geo, enter = { seg(seconds(), 0.42f, 2.42f) }, exit = still, sheenSeconds = sheenSeconds)
            }
            RecapChapter.WEEKDAY -> {
                if (showing { seconds() < 0.7f }) {
                    MonthPage(data, geo, enter = done, exit = { FastOutSlowInEasing.over(seconds(), 0f, 0.65f) }, sheenSeconds = sheenSeconds)
                }
                WeekdayPage(data, geo, enter = { seg(seconds(), 0.56f, 2.56f) }, exit = still)
            }
            RecapChapter.MONTH_MINUTES -> {
                if (showing { seconds() < 0.65f }) {
                    WeekdayPage(data, geo, enter = done, exit = { FastOutSlowInEasing.over(seconds(), 0f, 0.6f) })
                }
            }
            else -> Unit
        }
        if (showing { chapter.grey || seconds() < 0.75f }) StoryAvatar(data, geo, chapter, seconds)
    }
}

@Composable
private fun StoryAvatar(data: RecapStoryData, geo: StoryGeometry, chapter: RecapChapter, seconds: () -> Float) {
    val base = 160.dp
    val pose = remember { FloatArray(6) }
    val from = remember { FloatArray(3) }
    val to = remember { FloatArray(3) }
    val ringPose = remember { FloatArray(6) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .requiredSize(base)
            .layoutAtOrigin()
            .graphicsLayer {
                GreyScript.avatar(chapter, seconds(), geo, from, to, pose)
                val basePx = base.toPx()
                translationX = pose[0] - basePx / 2f
                translationY = pose[1] - basePx / 2f
                val k = pose[2] / basePx * pose[3]
                scaleX = k
                scaleY = k
                alpha = pose[5]
            }
            .drawBehind {
                GreyScript.avatar(chapter, seconds(), geo, from, to, ringPose)
                drawCircle(lerp(Color.White, Color(0xFF626262), ringPose[4]))
            }
            .padding(base * 0.075f)
            .clip(CircleShape)
            .background(Color(0xFFE8E8E8)),
    ) {
        if (data.photo != null) {
            AsyncImage(
                model = data.photo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = data.name.first().uppercase(),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 64.sp,
                color = Color(0xFF2C2C2E),
            )
        }
    }
}

@Composable
private fun HeyPage(data: RecapStoryData, geo: StoryGeometry, enter: () -> Float, exit: () -> Float) {
    val av = remember(geo) { FloatArray(3).also { geo.avatar(AvatarSlot.Hey, it) } }
    Text(
        text = stringResource(R.string.rc_story_hey, data.name),
        style = recapBold(26f),
        textAlign = TextAlign.Center,
        maxLines = 2,
        modifier = Modifier
            .fillMaxWidth()
            .at(0f, av[1] + av[2] / 2f + geo.dp(34f))
            .padding(horizontal = 36.dp)
            .graphicsLayer {
                val e = easeOutCubic(enter())
                val x = easeInCubic(exit())
                alpha = e * (1f - x)
                translationY = (1f - e) * 22.dp.toPx() - x * 36.dp.toPx()
            },
    )
}

@Composable
private fun JourneyPage(data: RecapStoryData, geo: StoryGeometry, enter: () -> Float, exit: () -> Float) {
    val av = remember(geo) { FloatArray(3).also { geo.avatar(AvatarSlot.Journey, it) } }
    val n = 5
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .at(0f, av[1] + av[2] / 2f + geo.dp(44f))
            .padding(horizontal = 36.dp),
    ) {
        Text(
            stringResource(R.string.rc_story_journey_started, data.name),
            style = recapBold(22f),
            modifier = Modifier.lineMotion(enter, exit, 0, n),
        )
        Spacer(Modifier.height(4.dp))
        OdometerText(
            text = DateLong.format(data.joinedDate),
            style = recapBold(44f),
            progress = { stagger(enter(), 1, n) },
            modifier = Modifier.lineMotion(enter, exit, 1, n),
        )
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.rc_story_journey_listening),
            style = recapBold(22f),
            modifier = Modifier.lineMotion(enter, exit, 2, n),
        )
        Spacer(Modifier.height(4.dp))
        OdometerText(
            text = formatHoursMinutes(data.allTimeMs),
            style = recapBold(44f),
            progress = { stagger(enter(), 3, n) },
            modifier = Modifier.lineMotion(enter, exit, 3, n),
        )
        Spacer(Modifier.height(22.dp))
        Text(stringResource(R.string.rc_story_journey_bye), style = recapBold(22f), modifier = Modifier.lineMotion(enter, exit, 4, n))
    }
}

@Composable
private fun MonthPage(data: RecapStoryData, geo: StoryGeometry, enter: () -> Float, exit: () -> Float, sheenSeconds: () -> Float) {
    val density = LocalDensity.current
    val n = 4
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { geo.fy(702f).toDp() })
            .padding(horizontal = 30.dp),
    ) {
        Column(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
            Text(
                stringResource(R.string.rc_story_month_is, data.monthName),
                style = recapBold(44f),
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().padding(end = 6.dp).lineMotion(enter, exit, 0, n, enterFromDp = 70f),
            )
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                OdometerText(
                    text = "${data.monthProgress}%",
                    style = recapBold(104f, lineHeight = 112f, tracking = -4f, weight = FontWeight.ExtraBold),
                    progress = { stagger(enter(), 1, n) },
                    modifier = Modifier.lineMotion(enter, exit, 1, n, enterFromDp = 70f),
                )
            }
            Text(
                stringResource(R.string.rc_story_out_of_100),
                style = recapBold(15f),
                modifier = Modifier.padding(start = 6.dp).lineMotion(enter, exit, 2, n),
            )
            Spacer(Modifier.height(12.dp))
            MonthBar(
                fraction = data.monthProgress / 100f,
                progress = { easeInOutCubic(((enter() - 0.4f) / 0.6f).coerceIn(0f, 1f)) },
                sheenSeconds = sheenSeconds,
                modifier = Modifier.lineMotion(enter, exit, 3, n),
            )
        }
    }
}

/** the month bar: a white track and a green fill that grows in, with a sheen that never stops moving */
@Composable
private fun MonthBar(fraction: Float, progress: () -> Float, sheenSeconds: () -> Float, modifier: Modifier) {
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .drawWithCache {
                val r = CornerRadius(size.height / 2f)
                val fill = Brush.horizontalGradient(listOf(Color(0xFF46E68F), Color(0xFF88FF76), Color(0xFFD4FF73)))
                onDrawBehind {
                    drawRoundRect(Color.White, cornerRadius = r)
                    val f = fraction * progress()
                    if (f <= 0.001f) return@onDrawBehind
                    val w = maxOf(size.height, size.width * f)
                    val bar = Size(w, size.height)
                    drawRoundRect(fill, size = bar, cornerRadius = r)
                    val sweep = (((sheenSeconds() * 0.55f) % 1.5f) - 0.25f) * w
                    drawRoundRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                            start = Offset(sweep - size.height * 1.6f, 0f),
                            end = Offset(sweep + size.height * 0.4f, size.height),
                        ),
                        size = bar,
                        cornerRadius = r,
                    )
                    drawRoundRect(
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent), endY = size.height * 0.6f),
                        size = bar,
                        cornerRadius = r,
                    )
                    // a soft glow at the leading edge while it's still growing
                    val growing = 1f - progress()
                    if (growing > 0.01f) {
                        drawCircle(Color.White, radius = size.height * 0.32f, center = Offset(w - size.height / 2f, size.height / 2f), alpha = 0.5f * growing)
                    }
                }
            },
    )
}

@Composable
private fun WeekdayPage(data: RecapStoryData, geo: StoryGeometry, enter: () -> Float, exit: () -> Float) {
    val av = remember(geo) { FloatArray(3).also { geo.avatar(AvatarSlot.Weekday, it) } }
    val n = 5
    val day = DayOfWeek.of(data.favouriteDay + 1).displayName()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .at(0f, av[1] + av[2] / 2f + geo.dp(22f))
            .padding(horizontal = 36.dp),
    ) {
        Text(
            stringResource(R.string.rc_story_weekday_at_this_time),
            style = recapBold(34f),
            modifier = Modifier.lineMotion(enter, exit, 0, n),
        )
        BasicText(
            text = day.uppercase(),
            style = recapBold(62f, lineHeight = 66f, tracking = -2.4f, weight = FontWeight.ExtraBold),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 30.sp, maxFontSize = 62.sp),
            modifier = Modifier.fillMaxWidth().lineMotion(enter, exit, 1, n),
        )
        Text(
            stringResource(R.string.rc_story_weekday_favourite),
            style = recapBold(22f),
            modifier = Modifier.lineMotion(enter, exit, 2, n),
        )
    }
    val dayMs = data.favouriteDayMs
    val isHours = dayMs >= 3_600_000L
    val timeCount = if (isHours) (dayMs / 3_600_000L).toInt() else (dayMs / 60_000L).coerceAtLeast(1L).toInt()
    val unit = " " + if (isHours) {
        pluralStringResource(R.plurals.rc_story_hours, timeCount)
    } else {
        pluralStringResource(R.plurals.rc_story_minutes, timeCount)
    }
    val more = if (data.runnerUpMs > 0L) ((data.favouriteDayMs - data.runnerUpMs) * 100f / data.runnerUpMs).roundToInt() else -1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .at(0f, geo.fy(546f))
            .padding(horizontal = 36.dp),
    ) {
        val big = recapBold(36f)
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.lineMotion(enter, exit, 3, n)) {
            OdometerText("$timeCount", big, progress = { stagger(enter(), 3, n) })
            Text(if (more >= 0) "$unit," else unit, style = big)
            if (more >= 0) {
                Spacer(Modifier.width(10.dp))
                OdometerText("$more%", big, progress = { stagger(enter(), 4, n) })
            }
        }
        Text(
            if (more >= 0) stringResource(R.string.rc_story_more_than_second) else stringResource(R.string.rc_story_nothing_close),
            style = big,
            modifier = Modifier.lineMotion(enter, exit, 4, n),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// the last page: the card comes back

/** where the closing page's card rests, from the top of the screen */
internal fun endCardTop(geo: StoryGeometry): Float = geo.top + geo.dp(175f)

/** the closing page's card at [s] seconds: its top (px) and its turn (degrees) */
internal fun endCardPose(s: Float, geo: StoryGeometry, into: FloatArray) {
    into[0] = lerpF(geo.height + geo.dp(40f), endCardTop(geo), Emphasized.over(s, 0.35f, 1.1f))
    into[1] = -8f * (1f - springFromRest(s, damping = 0.55f, stiffness = 50f))
}

// "there you go", the card dropping back in, "that's your october recap!"; the story's own card takes over from this one on the way out
@Composable
internal fun EndScene(
    data: RecapStoryData,
    geo: StoryGeometry,
    cardLeft: Float,
    cardWidth: Float,
    seconds: () -> Float,
) {
    val density = LocalDensity.current
    val enter = { seg(seconds(), 0.25f, 1.85f) }
    val still = { 0f }
    val cardBottom = endCardTop(geo) + cardWidth / IdCardAspect
    val tilt = rememberDeviceTilt()
    val pose = remember { FloatArray(2) }
    Box(modifier = Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.rc_story_there_you_go),
            style = recapBold(34f).copy(color = Color.White.copy(alpha = 0.72f)),
            modifier = Modifier.at(geo.inset, geo.top + geo.dp(112f)).lineMotion(enter, still, 0, 4, exitToDp = 0f),
        )
        val cardWidthDp = with(density) { cardWidth.toDp() }
        Box(
            modifier = Modifier
                .requiredSize(cardWidthDp, cardWidthDp / IdCardAspect)
                .layoutAtOrigin()
                .graphicsLayer {
                    endCardPose(seconds(), geo, pose)
                    translationX = cardLeft
                    translationY = pose[0]
                    rotationZ = pose[1]
                    rotationX = tilt.rotationX * 0.6f
                    rotationY = tilt.rotationY * 0.6f
                    cameraDistance = 16f * this.density
                },
        ) {
            ProfileIdCard(
                username = data.username,
                photo = data.photo,
                cardNumber = data.cardNumber,
                joinedText = data.joinedText,
                showIdCardOf = true,
            )
        }
        Text(
            stringResource(R.string.rc_story_thats_your, data.monthName),
            style = recapBold(44f, lineHeight = 46f),
            modifier = Modifier.at(geo.inset, cardBottom + geo.dp(34f)).padding(end = 36.dp).lineMotion(enter, still, 1, 4, exitToDp = 0f),
        )
        Text(
            stringResource(R.string.rc_story_tap_finish),
            style = MonoHint,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .at(0f, geo.fy(782f))
                .lineMotion(enter, still, 3, 4, exitToDp = 0f),
        )
    }
}

/** the grey page's own colours, shared with the mochy page header it starts from and goes back to */
internal fun greyBackground(toHeader: Float): Color = lerp(StoryDark, HeaderGrey, toHeader)

internal fun greyDots(toHeader: Float): Color = lerp(StoryDots, HeaderDots, toHeader)

/** the giant words: dark on the grey page, a faint white over the colour */
internal fun giantColor(toHeader: Float, colour: Float): Color =
    lerp(lerp(StoryTextDark, HeaderText, toHeader), Color.White.copy(alpha = 0.06f), colour)

// used by the backdrop so the bottom of the grey page fades darker, like the old story's vignette
internal val GreyVignette = listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
