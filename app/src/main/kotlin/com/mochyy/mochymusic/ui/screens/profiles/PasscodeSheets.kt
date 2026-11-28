// PasscodeSheets.kt

package com.mochyy.mochymusic.ui.screens.profiles

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.profiles.ProfileActions
import com.mochyy.mochymusic.profiles.ProfileLock
import com.mochyy.mochymusic.profiles.Profiles
import com.mochyy.mochymusic.ui.component.CodeBoxes
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbButton
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbError
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbTextField
import kotlinx.coroutines.launch

enum class PasscodeChange { Set, Change, Remove }

/** setting, changing or removing a profile's passcode; changing and removing ask for the current one first */
fun PopupSheetState.showPasscodeSheet(profileId: String, change: PasscodeChange) {
    var sheet: PopupSheetHandle? = null
    sheet = showWithHandle(surface = Onb.Page) {
        PasscodeContent(profileId, change, onDone = { sheet?.dismiss() })
    }
}

/** the backup question that can reset a forgotten passcode; it asks for the passcode first, or anyone could set their own */
fun PopupSheetState.showBackupQuestionSheet(profileId: String) {
    var sheet: PopupSheetHandle? = null
    sheet = showWithHandle(surface = Onb.Page) {
        BackupQuestionContent(profileId, onDone = { sheet?.dismiss() })
    }
}

private enum class PasscodeStep { Current, New, Repeat }

@Composable
private fun PasscodeContent(profileId: String, change: PasscodeChange, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = Profiles.byId(profileId) ?: return
    var step by remember { mutableStateOf(if (change == PasscodeChange.Set) PasscodeStep.New else PasscodeStep.Current) }
    var first by remember { mutableStateOf("") }
    var mismatch by remember { mutableStateOf(false) }
    val savedText = stringResource(R.string.profiles_passcode_saved)
    val removedText = stringResource(R.string.profiles_passcode_removed_plain)

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
            .padding(top = sheetHandleRoom() + 8.dp, bottom = 22.dp),
    ) {
        AnimatedContent(step, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(140)) }, label = "passcodeStep") { current ->
            when (current) {
                PasscodeStep.Current -> PasscodeEntry(
                    profile,
                    title = stringResource(R.string.profiles_passcode_current),
                    onUnlocked = {
                        if (change == PasscodeChange.Remove) {
                            scope.launch {
                                ProfileActions.setPasscode(context, profileId, null)
                                TopToaster.show(removedText, iconRes = R.drawable.lock)
                                onDone()
                            }
                        } else {
                            step = PasscodeStep.New
                        }
                    },
                )
                PasscodeStep.New -> NewCode(
                    title = stringResource(R.string.profiles_passcode_new),
                    note = if (mismatch) stringResource(R.string.profiles_passcode_mismatch) else null,
                    onCode = {
                        first = it
                        mismatch = false
                        step = PasscodeStep.Repeat
                    },
                )
                PasscodeStep.Repeat -> NewCode(
                    title = stringResource(R.string.profiles_passcode_repeat),
                    note = null,
                    onCode = { again ->
                        if (again != first) {
                            mismatch = true
                            step = PasscodeStep.New
                        } else {
                            scope.launch {
                                ProfileActions.setPasscode(context, profileId, again)
                                TopToaster.show(savedText, iconRes = R.drawable.lock)
                                onDone()
                            }
                        }
                    },
                )
            }
        }
    }
}

// six boxes for a new passcode, each one shown as it's typed so a slip is easy to spot
@Composable
private fun NewCode(title: String, note: String?, onCode: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var code by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    Column(Modifier.fillMaxWidth()) {
        ProfileTitle(title)
        Spacer(Modifier.height(18.dp))
        CodeBoxes(code = code, focus = focus, splitAfter = 3, boxColor = ProfileLook.CodeBox, onCode = { typed ->
            code = typed
            if (typed.length == ProfileLock.PasscodeLength) onCode(typed)
        })
        Spacer(Modifier.height(14.dp))
        Text(note.orEmpty(), color = OnbError, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.heightIn(min = 18.dp))
    }
}

@Composable
private fun BackupQuestionContent(profileId: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = Profiles.byId(profileId) ?: return
    var unlocked by remember { mutableStateOf(!profile.hasPasscode) }
    var question by rememberSaveable { mutableStateOf(profile.question.orEmpty()) }
    var answer by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val savedText = stringResource(R.string.profiles_backup_saved)

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
            .padding(top = sheetHandleRoom() + 8.dp, bottom = 22.dp),
    ) {
        if (!unlocked) {
            PasscodeEntry(profile, title = stringResource(R.string.profiles_passcode_current), onUnlocked = { unlocked = true })
            return@Column
        }
        ProfileTitle(stringResource(R.string.profiles_backup_title))
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.profiles_backup_body), color = Onb.Subtitle, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(20.dp))
        OnbTextField(value = question, onValueChange = { question = it.take(120) }, placeholder = stringResource(R.string.profiles_backup_question_hint))
        Spacer(Modifier.height(10.dp))
        OnbTextField(value = answer, onValueChange = { answer = it.take(80) }, placeholder = stringResource(R.string.profiles_answer_hint))
        Spacer(Modifier.height(20.dp))
        OnbButton(
            text = stringResource(R.string.profiles_save),
            enabled = question.isNotBlank() && answer.isNotBlank() && !saving,
            onClick = {
                saving = true
                scope.launch {
                    ProfileActions.setBackupQuestion(context, profileId, question, answer)
                    TopToaster.show(savedText, iconRes = R.drawable.key)
                    onDone()
                }
            },
        )
    }
}
