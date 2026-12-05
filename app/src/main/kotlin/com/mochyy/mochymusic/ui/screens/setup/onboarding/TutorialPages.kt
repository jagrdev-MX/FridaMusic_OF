// two short tutorial pages over a copy of the player: holding the cover for the editor, then the cover and card swipes and opening and closing the lyrics

package com.mochyy.mochymusic.ui.screens.setup.onboarding

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.damageBoundary
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.squarable
import com.mochyy.mochymusic.ui.utils.HighRefreshWhile
import kotlinx.coroutines.delay

internal const val TutorialPageCount = 3

private enum class TutorialTask { HoldCover, SwipeCover, SwitchCard, OpenLyrics, CloseLyrics, TapChevron, TapOtherMenu }

private fun tasksOf(page: Int): List<TutorialTask> = when (page) {
    0 -> listOf(TutorialTask.HoldCover)
    1 -> listOf(TutorialTask.SwipeCover, TutorialTask.SwitchCard, TutorialTask.OpenLyrics, TutorialTask.CloseLyrics)
    else -> listOf(TutorialTask.TapChevron, TutorialTask.TapOtherMenu)
}

// where the whoel phone sits for each step, 0 rests its top bezel below the header with the bottom fading behind the buttons and 1 glides the whole phone up so its bottom bezel rises clear of the buttons with the top fading under the header
private fun frameFor(page: Int, task: TutorialTask?): Float = when (task) {
    TutorialTask.HoldCover, TutorialTask.SwipeCover, TutorialTask.CloseLyrics, TutorialTask.TapOtherMenu -> 0f
    TutorialTask.SwitchCard, TutorialTask.OpenLyrics, TutorialTask.TapChevron -> 1f
    null -> if (page == 1) 0f else 1f
}

// the phone frame around the scaled player: matte edge with concentric outer and inner corners, like the concept
private val PhoneBezel = 8.dp
private val PhoneOuterCorner = 38.dp
private val PhoneInnerCorner = PhoneOuterCorner - PhoneBezel
private val PhoneOuterShape by squarable { RoundedCornerShape(PhoneOuterCorner) }
private val PhoneInnerShape by squarable { RoundedCornerShape(PhoneInnerCorner) }
private val PhoneBezelColor = Color(0xFF3B3B3B)
private val PhoneTopRestGap = 16.dp
private val PhoneBottomRestGap = 18.dp

// a little longer than setup's page slide
private const val StageMountDelayMillis = 420L

// how long each note covers the phone before it gets out of the way
private const val NoteMillis = 2000L

// a beat to see what a gesture did before the next note covers it
private const val NoteAfterTaskMillis = 500L
private const val NoteAfterCardMillis = 1000L
private const val NoteAfterDoneMillis = 900L

private val ButtonSize = 50.dp
private val ButtonsBottomGap = 18.dp

// the same slow start and long soft landing as the mascots, no bounce
private val RiseEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
internal fun TutorialPage(page: Int, onNext: () -> Unit, onSkip: () -> Unit) {
    val tasks = remember(page) { tasksOf(page) }
    var done by rememberSaveable(page) { mutableIntStateOf(0) }
    val task = tasks.getOrNull(done)
    val label = stringResource(
        when (page) {
            0 -> R.string.tutorial_editor_label
            1 -> R.string.tutorial_gesture_label
            else -> R.string.tutorial_menu_label
        },
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val side = rememberSidePadding(maxWidth)
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val buttonsFootprint = navBottom + ButtonsBottomGap + ButtonSize
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = Onb.MaxContentWidth)
                .fillMaxSize()
                .padding(top = Onb.TopClearance + 10.dp),
        ) {
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = side)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.tutorial_title), color = Onb.Title, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = OnbTitleTracking)
                    Text(stringResource(R.string.tutorial_subtitle), color = Onb.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    stringResource(R.string.tutorial_step, page + 1, TutorialPageCount, label),
                    color = Onb.Muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            TutorialStage(
                page = page,
                task = task,
                onTaskDone = { finished -> if (finished == task) done++ },
                buttonsHeight = buttonsFootprint,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = side),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = Onb.MaxContentWidth)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = side + 10.dp)
                .padding(bottom = ButtonsBottomGap),
        ) {
            OnbButton(stringResource(R.string.onb_skip), onClick = onSkip, style = OnbButtonStyle.Secondary, modifier = Modifier.weight(1f))
            NextButton(enabled = task == null, onClick = onNext)
        }
    }
}

// the round next button beside skip; it wakes up once the page's gestures are done
@Composable
private fun NextButton(enabled: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(ButtonSize)
            // sunk back like every button that can't be pressed yet
            .graphicsLayer { alpha = if (enabled) 1f else 0.25f }
            .clip(CircleShape)
            .background(Onb.ButtonSecondary)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = RemoteFocus, enabled = enabled, onClick = onClick),
    ) {
        Icon(painterResource(R.drawable.navigate_next), contentDescription = stringResource(R.string.onb_next), tint = Color.White, modifier = Modifier.size(26.dp))
    }
}

// the whole phone: the real-sized player shrunk inside a rounded bezel, gliding up and down as one piece while deep fades melt whichever end runs past the header or behind the buttons
@Composable
private fun TutorialStage(
    page: Int,
    task: TutorialTask?,
    onTaskDone: (TutorialTask) -> Unit,
    buttonsHeight: Dp,
    modifier: Modifier,
) {
    val songs = rememberTutorialSongs()
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val screenHeight = configuration.screenHeightDp.dp
    // the player copy is a heavy first frame, so it waits for the page's slide to land, then the phone rises in
    var mounted by remember { mutableStateOf(false) }
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(StageMountDelayMillis)
        mounted = true
        withFrameNanos { }
        withFrameNanos { }
        rise.animateTo(1f, tween(560, easing = RiseEasing))
    }
    val camera = remember(page) { Animatable(frameFor(page, tasksOf(page).first())) }
    // the note says what to do and covers the phone for a moment; as it lifts, the whole phone glides to where the gesture goes
    var noteShown by remember { mutableStateOf(false) }
    LaunchedEffect(mounted, task) {
        if (!mounted) return@LaunchedEffect
        if (task != tasksOf(page).first()) {
            delay(
                when (task) {
                    null -> NoteAfterDoneMillis
                    TutorialTask.OpenLyrics -> NoteAfterCardMillis
                    else -> NoteAfterTaskMillis
                },
            )
        }
        noteShown = true
        delay(NoteMillis)
        noteShown = false
        camera.animateTo(frameFor(page, task), tween(720, easing = RiseEasing))
    }
    // the dots and every drag only draw, which android 15+ would run at 60hz without a vote
    HighRefreshWhile { true }
    // the hint dots move every frame; bounded here, they never make the rest of setup repaint
    BoxWithConstraints(modifier = modifier.damageBoundary().clipToBounds()) {
        val stageHeight = maxHeight
        val phoneWidth = maxWidth
        val innerWidth = (phoneWidth - PhoneBezel * 2).coerceAtLeast(1.dp)
        val fit = innerWidth / screenWidth
        val hintScale = 1f / fit
        val innerHeight = screenHeight * fit
        val phoneHeight = innerHeight + PhoneBezel * 2
        val bottomClearance = buttonsHeight + PhoneBottomRestGap
        val fitsWhole = phoneHeight <= stageHeight - PhoneTopRestGap - bottomClearance
        val topRest = if (fitsWhole) ((stageHeight - bottomClearance - phoneHeight) / 2f).coerceAtLeast(PhoneTopRestGap) else PhoneTopRestGap
        val bottomRest = if (fitsWhole) topRest else stageHeight - bottomClearance - phoneHeight
        val travel = (topRest - bottomRest).coerceAtLeast(0.dp)
        val topFadeHeight = (stageHeight * 0.24f).coerceIn(115.dp, 165.dp)
        val bottomFadeAbove = (stageHeight * 0.24f).coerceIn(120.dp, 175.dp)
        val bottomFadeTotal = buttonsHeight + bottomFadeAbove
        if (!mounted) return@BoxWithConstraints
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(Constraints.fixed(phoneWidth.roundToPx(), phoneHeight.roundToPx()))
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
                }
                .graphicsLayer {
                    val r = rise.value
                    alpha = r.coerceIn(0f, 1f)
                    translationY = topRest.toPx() - travel.toPx() * camera.value + (1f - r) * 28.dp.toPx()
                    // faded per draw rather than through a buffer the size of the phone
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .clip(PhoneOuterShape)
                .background(PhoneBezelColor)
                .padding(PhoneBezel)
                .clip(PhoneInnerShape)
                .background(Color.Black),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(screenWidth, screenHeight)
                    .graphicsLayer {
                        scaleX = fit
                        scaleY = fit
                    },
            ) {
                when (page) {
                    0 -> TutorialEditor(
                        songs = songs,
                        holding = task == TutorialTask.HoldCover,
                        onHeld = { onTaskDone(TutorialTask.HoldCover) },
                        hintScale = hintScale,
                    )
                    1 -> TutorialPlayer(
                        songs = songs,
                        hintScale = hintScale,
                        coverHint = GestureHint.SwipeSideways.takeIf { task == TutorialTask.SwipeCover },
                        cardHint = GestureHint.SwipeDown.takeIf { task == TutorialTask.SwitchCard },
                        controlsHint = GestureHint.SwipeUp.takeIf { task == TutorialTask.OpenLyrics },
                        lyricsCoverHint = GestureHint.Tap.takeIf { task == TutorialTask.CloseLyrics },
                        onCoverSwiped = { onTaskDone(TutorialTask.SwipeCover) }.takeIf { task == TutorialTask.SwipeCover },
                        // only while switching cards is being taught, and reset to lyrics behind the next note so the queue card stays visible first
                        onCardFlipped = { onTaskDone(TutorialTask.SwitchCard) }.takeIf { task == TutorialTask.SwitchCard },
                        lyricsInFront = task == TutorialTask.OpenLyrics && noteShown,
                        onLyricsOpened = { onTaskDone(TutorialTask.OpenLyrics) }.takeIf { task == TutorialTask.OpenLyrics },
                        onLyricsClosed = { onTaskDone(TutorialTask.CloseLyrics) }.takeIf { task == TutorialTask.CloseLyrics },
                    )
                    else -> TutorialPlayer(
                        songs = songs,
                        hintScale = hintScale,
                        chevronHint = GestureHint.Tap.takeIf { task == TutorialTask.TapChevron },
                        otherMenuHint = GestureHint.Tap.takeIf { task == TutorialTask.TapOtherMenu },
                        onChevronOpened = { onTaskDone(TutorialTask.TapChevron) }.takeIf { task == TutorialTask.TapChevron },
                        onOtherMenuOpened = { onTaskDone(TutorialTask.TapOtherMenu) }.takeIf { task == TutorialTask.TapOtherMenu },
                    )
                }
            }
            TutorialNote(
                page = page,
                task = task,
                shown = noteShown,
                contentShiftY = {
                    // keep the note's icon and words centred in the visible stretch of the moving phone
                    val phoneTop = topRest.toPx() - travel.toPx() * camera.value
                    val bezelPx = PhoneBezel.toPx()
                    val innerTop = phoneTop + bezelPx
                    val innerBottom = phoneTop + phoneHeight.toPx() - bezelPx
                    val innerCenter = (innerTop + innerBottom) / 2f
                    val buttonsTop = stageHeight.toPx() - buttonsHeight.toPx()
                    val topAmt = ((14.dp.toPx() - phoneTop) / 50.dp.toPx()).coerceIn(0f, 1f)
                    val bottomAmt = ((phoneTop + phoneHeight.toPx() - (buttonsTop - 14.dp.toPx())) / 64.dp.toPx()).coerceIn(0f, 1f)
                    val visibleTop = maxOf(innerTop, topFadeHeight.toPx() * 0.42f * topAmt)
                    val visibleBottom = minOf(innerBottom, buttonsTop - bottomFadeAbove.toPx() * 0.35f * bottomAmt)
                    (visibleTop + visibleBottom) / 2f - innerCenter
                },
            )
        }
        // long eased top fade over the phone and its bezels whenever the phone slides up under the header
        Spacer(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(topFadeHeight)
                .drawWithCache {
                    val fade = Brush.verticalGradient(
                        0.00f to Onb.Page,
                        0.18f to Onb.Page.copy(alpha = 0.94f),
                        0.40f to Onb.Page.copy(alpha = 0.72f),
                        0.64f to Onb.Page.copy(alpha = 0.36f),
                        0.84f to Onb.Page.copy(alpha = 0.10f),
                        1.00f to Color.Transparent,
                    )
                    onDrawBehind {
                        val phoneTop = topRest.toPx() - travel.toPx() * camera.value
                        val amount = ((14.dp.toPx() - phoneTop) / 50.dp.toPx()).coerceIn(0f, 1f)
                        if (amount > 0.001f) drawRect(fade, alpha = amount)
                    }
                },
        )
        // long eased bottom fade over the phone and its bezels whenever the phone runs down behind the buttons
        Spacer(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(bottomFadeTotal)
                .drawWithCache {
                    val solidStart = ((bottomFadeAbove + ButtonSize * 0.55f) / bottomFadeTotal).coerceIn(0.45f, 0.92f)
                    val fade = Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        solidStart * 0.22f to Onb.Page.copy(alpha = 0.10f),
                        solidStart * 0.45f to Onb.Page.copy(alpha = 0.34f),
                        solidStart * 0.68f to Onb.Page.copy(alpha = 0.68f),
                        solidStart * 0.88f to Onb.Page.copy(alpha = 0.92f),
                        solidStart to Onb.Page,
                        1.00f to Onb.Page,
                    )
                    onDrawBehind {
                        val phoneBottom = topRest.toPx() - travel.toPx() * camera.value + phoneHeight.toPx()
                        val buttonsTop = stageHeight.toPx() - buttonsHeight.toPx()
                        val amount = ((phoneBottom - (buttonsTop - 14.dp.toPx())) / 64.dp.toPx()).coerceIn(0f, 1f)
                        if (amount > 0.001f) drawRect(fade, alpha = amount)
                    }
                },
        )
    }
}

// what a note shows: a drawable, or the dot-and-arrow for a swipe turned to point its way
private data class NoteLook(@DrawableRes val icon: Int?, val arrowDegrees: Float, @StringRes val text: Int)

private fun noteLookOf(page: Int, task: TutorialTask?): NoteLook = when (task) {
    TutorialTask.HoldCover -> NoteLook(R.drawable.touch_hold, 0f, R.string.tutorial_hold_cover)
    TutorialTask.SwipeCover -> NoteLook(null, 0f, R.string.tutorial_swipe_cover)
    TutorialTask.SwitchCard -> NoteLook(null, 90f, R.string.tutorial_slide_card)
    TutorialTask.OpenLyrics -> NoteLook(null, -90f, R.string.tutorial_swipe_up_lyrics)
    TutorialTask.CloseLyrics -> NoteLook(R.drawable.touch_hold, 0f, R.string.tutorial_tap_cover_close)
    TutorialTask.TapChevron -> NoteLook(R.drawable.expand_less, 0f, R.string.tutorial_tap_chevron)
    TutorialTask.TapOtherMenu -> NoteLook(R.drawable.more_horiz, 0f, R.string.tutorial_tap_other_menu)
    null -> NoteLook(
        R.drawable.check,
        0f,
        when (page) {
            0 -> R.string.tutorial_hold_done
            1 -> R.string.tutorial_lyrics_done
            else -> R.string.tutorial_menu_done
        },
    )
}

// the note covers the whole phone, what to do in the middle of it; nothing under it can be touched while it's up
@Composable
private fun TutorialNote(page: Int, task: TutorialTask?, shown: Boolean, contentShiftY: Density.() -> Float) {
    val visible = animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(if (shown) 240 else 420),
        label = "tutorialNote",
    )
    // the fade itself is read while drawing; composition only hears when the note is fully gone
    val gone by remember { derivedStateOf { visible.value == 0f } }
    if (gone && !shown) return
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = visible.value }
            .background(Onb.Card)
            .then(if (shown) Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } } else Modifier),
    ) {
        AnimatedContent(
            targetState = noteLookOf(page, task),
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
            label = "tutorialNoteText",
            modifier = Modifier.graphicsLayer { translationY = contentShiftY() },
        ) { look ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 28.dp)) {
                if (look.icon != null) {
                    Icon(painterResource(look.icon), contentDescription = null, tint = NoteInk, modifier = Modifier.size(36.dp))
                } else {
                    SwipeGlyph(look.arrowDegrees)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(look.text),
                    color = NoteInk,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = OnbTitleTracking,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private val NoteInk = Color(0xFFADADAD)

// a finger's dot with an arrow off it, the way the concept draws a swipe; turned by [degrees] from pointing right
@Composable
private fun SwipeGlyph(degrees: Float) {
    Canvas(modifier = Modifier.size(56.dp).graphicsLayer { rotationZ = degrees }) {
        val r = 11.dp.toPx()
        val cy = size.height / 2f
        val stroke = 2.6.dp.toPx()
        drawCircle(NoteInk, radius = r, center = Offset(r + 2.dp.toPx(), cy))
        val tail = r * 2f + 4.dp.toPx()
        val tip = size.width - 3.dp.toPx()
        val head = 8.dp.toPx()
        drawLine(NoteInk, Offset(tail, cy), Offset(tip, cy), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(NoteInk, Offset(tip - head, cy - head), Offset(tip, cy), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(NoteInk, Offset(tip - head, cy + head), Offset(tip, cy), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
