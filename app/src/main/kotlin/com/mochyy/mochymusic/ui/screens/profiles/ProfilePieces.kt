// ProfilePieces.kt

package com.mochyy.mochymusic.ui.screens.profiles

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.profiles.LockCheck
import com.mochyy.mochymusic.profiles.MochyProfile
import com.mochyy.mochymusic.profiles.ProfileLock
import com.mochyy.mochymusic.ui.component.CodeBoxes
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbError
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbTitleTracking
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin

// the design's colours: light empty circles, grey passcode boxes, the dark pill under "or"
internal object ProfileLook {
    val Circle = Color(0xFFD9D9D9)
    val CircleInk = Color(0xFF1C1C1C)
    val CodeBox = Color(0xFF4A4A4A)
    val Pill = Color(0xFF2C2C2C)
}

/** a profile's picture in a circle, or the first letter of their name when they have none */
@Composable
internal fun ProfileCircle(
    profile: MochyProfile?,
    size: Dp,
    modifier: Modifier = Modifier,
    photo: Any? = null,
    showAddHint: Boolean = false,
) {
    val picture = photo ?: profile?.avatarPath?.let { "file://$it" }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(ProfileLook.Circle),
    ) {
        if (picture != null) {
            AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            val letter = profile?.name?.trim()?.take(1)?.uppercase().orEmpty()
            if (letter.isNotEmpty()) {
                Text(letter, color = ProfileLook.CircleInk, fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Bold)
            } else if (showAddHint) {
                Icon(
                    painter = painterResource(R.drawable.add),
                    contentDescription = stringResource(R.string.profile_picture_add_cd),
                    tint = ProfileLook.CircleInk.copy(alpha = 0.45f),
                    modifier = Modifier.size(size * 0.32f),
                )
            }
        }
    }
}

/** the big white title the profile pages start with */
@Composable
internal fun ProfileTitle(text: String, modifier: Modifier = Modifier, center: Boolean = false) {
    Text(
        text,
        color = Color.White,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = OnbTitleTracking,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
        modifier = modifier,
    )
}

/** "or", then the dark pill under it, the way the design ends every profile page */
@Composable
internal fun OrPill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.profiles_or), color = Onb.Faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        ProfilePill(text = text, onClick = onClick, enabled = enabled)
    }
}

@Composable
internal fun ProfilePill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, textColor: Color = Color.White) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "profilePillPress",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 42.dp)
            .widthIn(min = 160.dp)
            .graphicsLayer {
                alpha = if (enabled) 1f else 0.35f
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(ProfileLook.Pill)
            .clickable(interactionSource = interaction, indication = RemoteFocus, enabled = enabled, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 11.dp),
    ) {
        Text(text, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * "Enter passcode" for [profile]: six boxes that check themselves once full. A wrong code shakes
 * and clears; too many wrong ones make it wait. [onForgot] adds the backup question link.
 */
@Composable
internal fun PasscodeEntry(
    profile: MochyProfile,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.profiles_enter_passcode),
    onForgot: (() -> Unit)? = null,
    // false leaves out the picture and the title, for a page that already says whose passcode it is
    header: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val shake = remember { Animatable(0f) }
    var code by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var triesLeft by remember { mutableStateOf<Int?>(null) }
    var waitUntil by remember { mutableLongStateOf(profile.lockedUntil) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val waiting = waitUntil > now

    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    // the wait counts down on screen, and the boxes open again when it's over
    LaunchedEffect(waitUntil) {
        while (waitUntil > System.currentTimeMillis()) {
            now = System.currentTimeMillis()
            delay(500)
        }
        now = System.currentTimeMillis()
    }

    fun check(typed: String) {
        checking = true
        scope.launch {
            when (val result = ProfileLock.checkPasscode(context, profile.id, typed)) {
                LockCheck.Right -> {
                    keyboard?.hide()
                    onUnlocked()
                }
                is LockCheck.Wrong -> {
                    triesLeft = result.triesLeft
                    code = ""
                    shake.snapTo(0f)
                    shake.animateTo(1f, tween(420))
                }
                is LockCheck.Waiting -> {
                    code = ""
                    waitUntil = result.untilMillis
                    now = System.currentTimeMillis()
                }
            }
            checking = false
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (header) {
            ProfileCircle(profile, size = 62.dp)
            Spacer(Modifier.height(20.dp))
            ProfileTitle(title)
            Spacer(Modifier.height(18.dp))
        }
        CodeBoxes(
            code = code,
            focus = focus,
            masked = true,
            splitAfter = 3,
            boxColor = ProfileLook.CodeBox,
            enabled = !checking && !waiting,
            modifier = Modifier.graphicsLayer {
                // a quick side to side that dies down, like a head shaking no
                val t = shake.value
                translationX = if (t in 0.001f..0.999f) sin(t * 6f * Math.PI.toFloat()) * (1f - t) * 14.dp.toPx() else 0f
            },
            onCode = { typed ->
                code = typed
                if (typed.length == ProfileLock.PasscodeLength) check(typed)
            },
        )
        Spacer(Modifier.height(14.dp))
        val note = when {
            waiting -> stringResource(R.string.profiles_wait, waitText((waitUntil - now).coerceAtLeast(0L)))
            triesLeft != null -> pluralStringResource(R.plurals.profiles_wrong_passcode, triesLeft ?: 0, triesLeft ?: 0)
            else -> null
        }
        Text(note.orEmpty(), color = OnbError, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.heightIn(min = 18.dp))
        if (onForgot != null && profile.hasBackupQuestion) {
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.profiles_forgot),
                color = Onb.Subtitle,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = RemoteFocus, onClick = onForgot)
                    .padding(vertical = 6.dp),
            )
        }
    }
}

// "1:05", or "40 s" under a minute
@Composable
private fun waitText(millis: Long): String {
    val seconds = ((millis + 999) / 1000).toInt()
    return if (seconds < 60) pluralStringResource(R.plurals.profiles_seconds, seconds, seconds)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}
