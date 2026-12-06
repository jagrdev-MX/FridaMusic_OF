// WhosListening.kt

package com.mochyy.mochymusic.ui.screens.profiles

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.profiles.MochyProfile
import com.mochyy.mochymusic.profiles.ProfileActions
import com.mochyy.mochymusic.profiles.Profiles
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.SheetHandleRow
import com.mochyy.mochymusic.ui.launch.LaunchGate
import com.mochyy.mochymusic.ui.launch.LocalLaunchIntro
import com.mochyy.mochymusic.ui.screens.recap.Emphasized
import com.mochyy.mochymusic.ui.screens.recap.EmphasizedAccelerate
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.isWideLayout
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

// decided once per run of the app: who's listening comes first when there's more than one profile
object ProfileGate {
    @Volatile private var needed: Boolean? = null

    fun needed(context: Context): Boolean = needed ?: synchronized(this) {
        needed ?: run {
            val picked = Profiles.takePickedBeforeRestart(context)
            // a passcode locks mochy on every start, even when it's the only profile
            Profiles.mustPick(context) || (!picked && (Profiles.profiles.value.size >= 2 || Profiles.active()?.hasPasscode == true))
        }.also { needed = it }
    }

    fun done(context: Context) {
        needed = false
        Profiles.clearMustPick(context)
    }
}

private sealed interface WhoPage {
    val depth: Int
    data object Pick : WhoPage { override val depth = 0 }
    data class Unlock(val id: String) : WhoPage { override val depth = 1 }
    data object Create : WhoPage { override val depth = 1 }
    data class Forgot(val id: String) : WhoPage { override val depth = 2 }
}

private const val RevealTotalMillis = 760
private const val RevealItemMillis = 480
private const val RevealStaggerMillis = 70

private fun revealAt(progress: Float, order: Int): Float {
    val millis = progress * RevealTotalMillis - order * RevealStaggerMillis
    return Emphasized.transform((millis / RevealItemMillis).coerceIn(0f, 1f))
}

// who's listening before the launch intro, waits for the system splash to step aside then slides up cleanly with a staggered content entrance, black or the held launch intro covers the app until someone is picked so a locked profile never shows through, picking the open profile slides the sheet back down and lets the intro play and anyone else restarts the app into them
@Composable
fun WhosListening(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = LocalPlayerConnection.current?.service
    val launchIntro = LocalLaunchIntro.current
    val profiles by Profiles.profiles.collectAsState()
    val activeId by Profiles.activeId.collectAsState()
    // the only profile, locked, goes straight to its passcode instead of a row of one circle
    var page by remember {
        val only = Profiles.profiles.value.singleOrNull()?.takeIf { it.hasPasscode }
        mutableStateOf<WhoPage>(only?.let { WhoPage.Unlock(it.id) } ?: WhoPage.Pick)
    }
    var opening by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val presence = remember { Animatable(0f) }
    val contentReveal = remember { Animatable(0f) }
    val wide = isWideLayout()
    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    // when the launch intro's solid black and mark is already covering the app behind us we can dim smoothly over the mark as the sheet slides up, otherwise stay opaque black so nothing behind ever peeks through
    val introCoversApp = launchIntro != null && !launchIntro.done

    LaunchedEffect(Unit) {
        LaunchGate.awaitSplashGone(1_500L)
        // warm up layout & draw off-screen before the first frame of the slide animation
        withFrameNanos { }
        withFrameNanos { }
        coroutineScope {
            launch { presence.animateTo(1f, tween(560, easing = Emphasized)) }
            launch { contentReveal.animateTo(1f, tween(RevealTotalMillis, delayMillis = 120, easing = LinearEasing)) }
        }
    }

    fun open(profile: MochyProfile) {
        if (opening != null) return
        opening = profile.id
        scope.launch {
            if (profile.id == activeId) {
                leaving = true
                presence.animateTo(0f, tween(420, easing = EmphasizedAccelerate))
                ProfileGate.done(context)
                onDone()
            } else {
                ProfileActions.switchTo(context, profile.id, player)
            }
        }
    }

    fun pick(profile: MochyProfile) {
        if (profile.hasPasscode) page = WhoPage.Unlock(profile.id) else open(profile)
    }

    // someone has to be picked, so back from the circles leaves the app instead of skipping them
    BackHandler(enabled = opening == null && !creating) {
        when (val current = page) {
            is WhoPage.Forgot -> page = WhoPage.Unlock(current.id)
            WhoPage.Pick -> (context as? Activity)?.finish()
            else -> page = WhoPage.Pick
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = when {
                        leaving -> presence.value
                        introCoversApp -> 0.84f * presence.value
                        else -> 1f
                    }
                }
                .background(Color.Black)
                // nothing under it takes a touch while someone's being picked
                .pointerInput(Unit) { detectTapGestures { } },
        )

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(top = if (wide) 0.dp else statusTop + 10.dp)
                .graphicsLayer {
                    translationY = (1f - presence.value) * size.height + dragOffsetY
                }
                .clip(if (wide) RectangleShape else RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(Onb.Page),
        ) {
            val side = if (maxWidth < 360.dp) 22.dp else 30.dp
            val top = if (wide) statusTop + 52.dp else 56.dp

            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    val forward = targetState.depth >= initialState.depth
                    val enter = slideInHorizontally(tween(400, easing = Emphasized)) { if (forward) it / 3 else -it / 3 } +
                        fadeIn(tween(300)) +
                        scaleIn(tween(400, easing = Emphasized), initialScale = 0.97f)
                    val exit = slideOutHorizontally(tween(360, easing = Emphasized)) { if (forward) -it / 4 else it / 4 } +
                        fadeOut(tween(200))
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                label = "whosListening",
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = if (wide) Onb.MaxContentWidth else Dp.Unspecified)
                    .fillMaxSize(),
            ) { current ->
                val profile = (current as? WhoPage.Unlock)?.id?.let(Profiles::byId)
                    ?: (current as? WhoPage.Forgot)?.id?.let(Profiles::byId)
                when {
                    current == WhoPage.Pick -> PickPage(
                        profiles = profiles,
                        opening = opening,
                        wide = wide,
                        top = top,
                        horizontalPadding = side,
                        reveal = { contentReveal.value },
                        onPick = ::pick,
                        onCreate = { page = WhoPage.Create },
                    )
                    current is WhoPage.Unlock && profile != null -> Column(
                        Modifier
                            .fillMaxSize()
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
                            .padding(horizontal = side)
                            .padding(top = top, bottom = 22.dp),
                    ) {
                        PasscodeEntry(
                            profile = profile,
                            onUnlocked = { open(profile) },
                            onForgot = { page = WhoPage.Forgot(profile.id) },
                        )
                    }
                    current is WhoPage.Forgot && profile != null -> ForgotPasscodePage(
                        profile = profile,
                        top = top,
                        horizontalPadding = side,
                        applyImePadding = true,
                        onAnswered = { open(profile) },
                        modifier = Modifier.fillMaxSize(),
                    )
                    current == WhoPage.Create -> CreateProfilePage(
                        top = top,
                        horizontalPadding = side,
                        busy = creating,
                        applyImePadding = true,
                        onCropActive = { cropping = it },
                        onCreate = { made ->
                            creating = true
                            scope.launch { ProfileActions.createAndOpen(context, made.name, made.photo, made.passcode, player) }
                        },
                    )
                    else -> Unit
                }
            }

            if (!wide && !cropping) {
                // rubber-band grabber matching onboarding: responsive to touch without dismissing the mandatory picker
                SheetHandleRow(
                    bend = { 0f },
                    fade = { Onb.Page },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .height(40.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { change, amount ->
                                    change.consume()
                                    val resistance = 1f - (dragOffsetY / 1200f).coerceIn(0f, 0.85f)
                                    val next = dragOffsetY + amount * resistance
                                    dragOffsetY = next.coerceIn(0f, 160f)
                                },
                                onDragEnd = {
                                    scope.launch {
                                        animate(dragOffsetY, 0f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 340f)) { v, _ ->
                                            dragOffsetY = v
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch {
                                        animate(dragOffsetY, 0f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 340f)) { v, _ ->
                                            dragOffsetY = v
                                        }
                                    }
                                },
                            )
                        },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickPage(
    profiles: List<MochyProfile>,
    opening: String?,
    wide: Boolean,
    top: Dp,
    horizontalPadding: Dp,
    reveal: () -> Float,
    onPick: (MochyProfile) -> Unit,
    onCreate: () -> Unit,
) {
    val circle = when {
        wide && profiles.size <= 4 -> 132.dp
        wide -> 112.dp
        profiles.size <= 2 -> 126.dp
        profiles.size <= 4 -> 112.dp
        else -> 94.dp
    }
    val maxPerRow = if (!wide && profiles.size in 3..4) 2 else Int.MAX_VALUE
    val gap = if (profiles.size <= 4) 22.dp else 18.dp
    val bottomOrder = (1 + profiles.size).coerceAtMost(5)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
            .padding(horizontal = horizontalPadding)
            .padding(bottom = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(top))

        // centered two-line "Who's\nListening?" matching the design guideline
        ProfileTitle(
            text = stringResource(R.string.profiles_whos_listening),
            center = true,
            modifier = Modifier
                .widthIn(max = 200.dp)
                .graphicsLayer {
                    val r = revealAt(reveal(), order = 0)
                    alpha = r
                    translationY = (1f - r) * 26.dp.toPx()
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        )

        // vertically centered hero circles between the title and bottom pill, scrollable when there are many
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val viewportHeight = maxHeight
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = viewportHeight)
                        .padding(vertical = 24.dp),
                ) {
                    FlowRow(
                        maxItemsInEachRow = maxPerRow,
                        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        profiles.forEachIndexed { index, profile ->
                            PickCircle(
                                profile = profile,
                                size = circle,
                                busy = opening == profile.id,
                                enabled = opening == null,
                                reveal = reveal,
                                order = (1 + index).coerceAtMost(5),
                                onClick = { onPick(profile) },
                            )
                        }
                    }
                }
            }
        }

        OrPill(
            text = stringResource(R.string.profiles_create_new),
            onClick = onCreate,
            enabled = opening == null,
            modifier = Modifier.graphicsLayer {
                val r = revealAt(reveal(), order = bottomOrder)
                alpha = r
                translationY = (1f - r) * 22.dp.toPx()
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        )
    }
}

// a profile's circle with their name under it, a little lock for one with a passcode
@Composable
private fun PickCircle(
    profile: MochyProfile,
    size: Dp,
    busy: Boolean,
    enabled: Boolean,
    reveal: () -> Float,
    order: Int,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "pickCirclePress",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(size + 8.dp)
            .graphicsLayer {
                val r = revealAt(reveal(), order)
                val enterScale = 0.86f + 0.14f * r
                val s = pressScale * enterScale
                alpha = r
                translationY = (1f - r) * 34.dp.toPx()
                scaleX = s
                scaleY = s
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .clip(RoundedCornerShape(24.dp))
            .clickable(interactionSource = interaction, indication = RemoteFocus, enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            ProfileCircle(profile, size)
            if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(size * 0.36f))
            if (profile.hasPasscode) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Onb.Page)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(ProfileLook.Pill),
                ) {
                    Icon(
                        painterResource(R.drawable.lock),
                        contentDescription = stringResource(R.string.profiles_locked_cd),
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            profile.name.ifBlank { stringResource(R.string.profiles_unnamed) },
            color = Onb.Subtitle,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
