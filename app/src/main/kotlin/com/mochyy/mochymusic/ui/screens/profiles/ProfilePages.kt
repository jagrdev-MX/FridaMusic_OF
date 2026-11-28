// ProfilePages.kt

package com.mochyy.mochymusic.ui.screens.profiles

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.profiles.LockCheck
import com.mochyy.mochymusic.profiles.MochyProfile
import com.mochyy.mochymusic.profiles.ProfileActions
import com.mochyy.mochymusic.profiles.ProfileLock
import com.mochyy.mochymusic.ui.component.CodeBoxes
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.screens.setup.PhotoCropperContainer
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbButton
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbError
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbTextField
import kotlinx.coroutines.launch

/** what a new profile is made of, from the create page */
internal data class NewProfile(val name: String, val photo: Uri?, val passcode: String?)

/**
 * "Create a new profile": a picture, a name and an optional passcode. [top] is the room the sheet's
 * handle takes. Once [busy], the app is getting ready to restart into the new profile.
 */
@Composable
internal fun CreateProfilePage(top: Dp, busy: Boolean, onCreate: (NewProfile) -> Unit, modifier: Modifier = Modifier) {
    var name by rememberSaveable { mutableStateOf("") }
    var passcode by rememberSaveable { mutableStateOf("") }
    // a picked picture goes through the cropper first; only the cropped copy is kept
    var uncropped by remember { mutableStateOf<Uri?>(null) }
    var cropped by remember { mutableStateOf<Uri?>(null) }
    val passcodeFocus = remember { FocusRequester() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked -> if (picked != null) uncropped = picked }
    fun pickPhoto() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    val ready = name.isNotBlank() && (passcode.isEmpty() || passcode.length == ProfileLock.PasscodeLength) && !busy

    PhotoCropperContainer(
        uri = uncropped,
        onDone = {
            cropped = it
            uncropped = null
        },
        onCancel = { uncropped = null },
        onSelectNewImage = ::pickPhoto,
    ) {
        Column(modifier = modifier.fillMaxSize().imePadding()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = top),
            ) {
                ProfileTitle(stringResource(R.string.profiles_create_title))
                Spacer(Modifier.height(24.dp))
                ProfileCircle(
                    profile = null,
                    photo = cropped,
                    size = 96.dp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = RemoteFocus, enabled = !busy, onClick = ::pickPhoto),
                )
                Spacer(Modifier.height(24.dp))
                FieldLabel(stringResource(R.string.profiles_username))
                OnbTextField(
                    value = name,
                    onValueChange = { name = it.take(32) },
                    placeholder = stringResource(R.string.profiles_username_hint),
                    onDone = { runCatching { passcodeFocus.requestFocus() } },
                )
                Spacer(Modifier.height(22.dp))
                FieldLabel(stringResource(R.string.profiles_passcode))
                CodeBoxes(code = passcode, focus = passcodeFocus, onCode = { passcode = it }, splitAfter = 3, boxColor = ProfileLook.CodeBox, enabled = !busy)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.profiles_passcode_optional), color = Onb.Faint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
                if (busy) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.padding(8.dp))
                } else {
                    OrPill(
                        text = stringResource(R.string.profiles_create_button),
                        enabled = ready,
                        onClick = { onCreate(NewProfile(name.trim(), cropped, passcode.takeIf { it.length == ProfileLock.PasscodeLength })) },
                    )
                }
            }
        }
    }
}

/**
 * "Forgot passcode?": the backup question, and the right answer takes the passcode off so they can
 * get in and set a new one. It shares the passcode's wrong-try wait.
 */
@Composable
internal fun ForgotPasscodePage(profile: MochyProfile, top: Dp, onAnswered: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var answer by rememberSaveable { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val removedText = stringResource(R.string.profiles_passcode_removed)
    val wrongText = stringResource(R.string.profiles_answer_wrong)
    val waitText = stringResource(R.string.profiles_answer_wait)

    Column(modifier = modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(top = top)) {
        ProfileCircle(profile, size = 56.dp)
        Spacer(Modifier.height(20.dp))
        ProfileTitle(stringResource(R.string.profiles_forgot))
        Spacer(Modifier.height(12.dp))
        Text(profile.question.orEmpty(), color = Onb.Subtitle, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        OnbTextField(value = answer, onValueChange = { answer = it.take(80) }, placeholder = stringResource(R.string.profiles_answer_hint))
        Spacer(Modifier.height(12.dp))
        Text(problem.orEmpty(), color = OnbError, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.heightIn(min = 18.dp))
        Spacer(Modifier.height(12.dp))
        OnbButton(
            text = stringResource(R.string.profiles_continue),
            enabled = answer.isNotBlank() && !checking,
            onClick = {
                checking = true
                scope.launch {
                    when (ProfileLock.checkAnswer(context, profile.id, answer)) {
                        LockCheck.Right -> {
                            ProfileActions.setPasscode(context, profile.id, null)
                            TopToaster.show(removedText, iconRes = R.drawable.lock)
                            onAnswered()
                        }
                        is LockCheck.Wrong -> problem = wrongText
                        is LockCheck.Waiting -> problem = waitText
                    }
                    checking = false
                }
            },
        )
    }
}

/** "Delete them?": a profile with a passcode needs it typed in to go, the rest just a tap on delete */
@Composable
internal fun DeletePage(profile: MochyProfile, isLast: Boolean, onCancel: () -> Unit, onConfirmed: () -> Unit) {
    var confirmed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        ProfileCircle(profile, size = 56.dp)
        Spacer(Modifier.height(20.dp))
        ProfileTitle(stringResource(R.string.profiles_delete_title, profile.name.ifBlank { stringResource(R.string.profiles_unnamed) }))
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(if (isLast) R.string.profiles_delete_last_body else R.string.profiles_delete_body),
            color = Onb.Subtitle,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(22.dp))
        if (confirmed) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
            return@Column
        }
        if (profile.hasPasscode) {
            Text(stringResource(R.string.profiles_delete_passcode), color = Onb.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
            PasscodeEntry(profile, header = false, onUnlocked = {
                confirmed = true
                onConfirmed()
            })
        } else {
            ProfilePill(
                stringResource(R.string.profiles_delete_confirm),
                textColor = OnbError,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    confirmed = true
                    onConfirmed()
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        ProfilePill(stringResource(R.string.profiles_cancel), onClick = onCancel, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = Onb.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
}
