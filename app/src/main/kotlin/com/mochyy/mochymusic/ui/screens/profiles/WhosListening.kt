// WhosListening.kt

package com.mochyy.mochymusic.ui.screens.profiles

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.mochyy.mochymusic.ui.screens.recap.EmphasizedAccelerate
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.utils.isWideLayout
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import kotlinx.coroutines.launch

// decided once per run of the app: who's listening comes first when there's more than one profile
object ProfileGate {
    @Volatile private var needed: Boolean? = null

    fun needed(context: Context): Boolean = needed ?: synchronized(this) {
        needed ?: run {
            val picked = Profiles.takePickedBeforeRestart(context)
            Profiles.mustPick(context) || (!picked && Profiles.profiles.value.size >= 2)
        }.also { needed = it }
    }

    fun done(context: Context) {
        needed = false
        Profiles.clearMustPick(context)
    }
}

private sealed interface WhoPage {
    data object Pick : WhoPage
    data class Unlock(val id: String) : WhoPage
    data class Forgot(val id: String) : WhoPage
    data object Create : WhoPage
}

/**
 * "Who's listening?" before the launch intro. Black covers the app and the intro's mark until
 * someone's picked, so a locked profile never shows through. Picking the open profile slides the
 * sheet away and the intro plays; anyone else restarts the app into them. On a tablet it fills the screen.
 */
@Composable
fun WhosListening(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = LocalPlayerConnection.current?.service
    val profiles by Profiles.profiles.collectAsState()
    val activeId by Profiles.activeId.collectAsState()
    var page by remember { mutableStateOf<WhoPage>(WhoPage.Pick) }
    var opening by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val presence = remember { Animatable(0f) }
    val wide = isWideLayout()
    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()

    LaunchedEffect(Unit) { presence.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 340f)) }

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
        if (page != WhoPage.Pick) page = WhoPage.Pick else (context as? Activity)?.finish()
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (leaving) presence.value else 1f }
                .background(Color.Black)
                // nothing under it takes a touch while someone's being picked
                .pointerInput(Unit) { detectTapGestures { } },
        )
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(top = if (wide) 0.dp else statusTop + 10.dp)
                .graphicsLayer { translationY = (1f - presence.value) * size.height }
                .clip(if (wide) RectangleShape else RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(Onb.Page),
        ) {
            val side = if (maxWidth < 360.dp) 22.dp else 30.dp
            val top = if (wide) statusTop + 40.dp else 46.dp
            if (!wide) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .size(width = 92.dp, height = 5.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    val forward = targetState != WhoPage.Pick
                    (slideInHorizontally(tween(360)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(300))) togetherWith
                        (slideOutHorizontally(tween(360)) { if (forward) -it / 5 else it / 5 } + fadeOut(tween(200)))
                },
                label = "whosListening",
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = side)
                    .padding(bottom = 22.dp),
            ) { current ->
                val profile = (current as? WhoPage.Unlock)?.id?.let(Profiles::byId) ?: (current as? WhoPage.Forgot)?.id?.let(Profiles::byId)
                when {
                    current == WhoPage.Pick -> PickPage(profiles, opening, wide, top, onPick = ::pick, onCreate = { page = WhoPage.Create })
                    current is WhoPage.Unlock && profile != null -> Column(Modifier.fillMaxSize().padding(top = top)) {
                        PasscodeEntry(profile, onUnlocked = { open(profile) }, onForgot = { page = WhoPage.Forgot(profile.id) })
                    }
                    current is WhoPage.Forgot && profile != null -> ForgotPasscodePage(profile, top, onAnswered = { open(profile) })
                    current == WhoPage.Create -> CreateProfilePage(top, busy = creating, onCreate = { made ->
                        creating = true
                        scope.launch { ProfileActions.createAndOpen(context, made.name, made.photo, made.passcode, player) }
                    })
                    else -> Unit
                }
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
    onPick: (MochyProfile) -> Unit,
    onCreate: () -> Unit,
) {
    val circle = if (wide) 124.dp else 92.dp
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = top),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ProfileTitle(stringResource(R.string.profiles_whos_listening), center = true, modifier = Modifier.widthIn(max = 260.dp))
            Spacer(Modifier.height(if (wide) 56.dp else 44.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                profiles.forEach { profile ->
                    PickCircle(profile, circle, busy = opening == profile.id, enabled = opening == null) { onPick(profile) }
                }
            }
        }
        OrPill(text = stringResource(R.string.profiles_create_new), onClick = onCreate, enabled = opening == null)
    }
}

// a profile's circle with their name under it, a little lock for one with a passcode
@Composable
private fun PickCircle(profile: MochyProfile, size: Dp, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(size + 8.dp)
            .graphicsLayer {
                val s = if (pressed) 0.94f else 1f
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(20.dp))
            .clickable(interactionSource = interaction, indication = RemoteFocus, enabled = enabled, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            ProfileCircle(profile, size)
            if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(size * 0.4f))
            if (profile.hasPasscode) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Onb.Page)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(ProfileLook.Pill),
                ) {
                    Icon(painterResource(R.drawable.lock), contentDescription = stringResource(R.string.profiles_locked_cd), tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            profile.name.ifBlank { stringResource(R.string.profiles_unnamed) },
            color = Onb.Subtitle,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
