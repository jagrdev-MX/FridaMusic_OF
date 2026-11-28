// MoveToNewMochySheet.kt

package com.mochyy.mochymusic.ui.screens.update

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.NewMochyPromptSnoozedAtKey
import com.mochyy.mochymusic.core.updater.GithubRelease
import com.mochyy.mochymusic.core.updater.UpdateState
import com.mochyy.mochymusic.core.updater.getNewMochyRelease
import com.mochyy.mochymusic.core.updater.parseFullVersion
import com.mochyy.mochymusic.core.updater.updateChannel
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.component.rememberResourcePainter
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.player.menu.MenuSheetSurface
import com.mochyy.mochymusic.ui.screens.playlist.PickBox
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.MoveToNewMochyViewModel
import com.mochyy.mochymusic.viewmodels.TransferStep

private val Muted = Color(0xFFBDBDBD)
private val ButtonFace = Color(0xFFD9D9D9)
private val ButtonInk = Color(0xFF1C1C1C)
private val NoteRed = Color(0xFFFF8A80)

private const val RemindLaterMillis = 7L * 24L * 60L * 60L * 1000L

// home asks once per launch, closing means not now; a ticked "remind me in 1 week" skips the launches of the next week
private var askedThisLaunch = false

/** whether the new mochy is out on this phone's channel, asked the same way rememberUpdateState asks about this app */
@Composable
fun rememberNewMochyState(): State<UpdateState> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<UpdateState>(UpdateState.Checking) }
    LaunchedEffect(Unit) {
        state.value = getNewMochyRelease(updateChannel(context)).fold(
            onSuccess = { release -> if (release != null) UpdateState.Available(release) else UpdateState.UpToDate },
            onFailure = { UpdateState.Failed(it.message.orEmpty()) },
        )
    }
    return state
}

/** the migration sheet over home once the new mochy is out, true once it has asked this launch so this app's own update sheet waits its turn */
@Composable
fun HomeNewMochyPrompt(newMochy: UpdateState): Boolean {
    val release = (newMochy as? UpdateState.Available)?.release ?: return false
    var open by remember { mutableStateOf(!askedThisLaunch) }
    if (!open) return true
    val (snoozedAt, setSnoozedAt) = rememberPreference(NewMochyPromptSnoozedAtKey, defaultValue = 0L)
    if (System.currentTimeMillis() - snoozedAt < RemindLaterMillis) return false

    var remindLater by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { askedThisLaunch = true }
    MenuSheetSurface(
        onDismiss = {
            if (remindLater) setSnoozedAt(System.currentTimeMillis())
            open = false
        },
        wrapHeight = true,
        fullDetent = 0.94f,
    ) { _ ->
        MoveToNewMochyContent(release) {
            RemindLaterRow(checked = remindLater, onToggle = { remindLater = !remindLater })
        }
    }
    return true
}

/** the same page from the version sheet, for anyone who closed or snoozed it on home */
fun PopupSheetState.showNewMochySheet(release: GithubRelease) {
    show(fullBleed = true) { MoveToNewMochyContent(release) }
}

// the mascot, what the new version is, then the musicfy move steps that carry everything over
@Composable
private fun MoveToNewMochyContent(
    release: GithubRelease,
    vm: MoveToNewMochyViewModel = hiltViewModel(),
    footer: @Composable () -> Unit = {},
) {
    val version = remember(release) { parseFullVersion(release.version).major }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.exportTo(uri)
    }
    // the installer runs outside the app, so look for the new mochy again whenever we're back
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshInstalled() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(top = sheetHandleRoom())
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 28.dp)
            .animateContentSize(),
    ) {
        Image(
            painter = rememberResourcePainter(R.drawable.migration_mascot),
            contentDescription = null,
            modifier = Modifier.size(width = 100.dp, height = 96.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.move_title, version),
            color = Color.White,
            fontSize = 26.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1).sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(26.dp))
        WhatChangesCard(version)
        Spacer(Modifier.height(12.dp))
        MoveSteps(version, vm, onExport = { picker.launch(vm.exportFileName()) })
        footer()
    }
}

// the design's grey card: what byos is, that this app can stay, and what moving changes
@Composable
private fun WhatChangesCard(version: Int) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MenuRowSurface)
            .padding(horizontal = 22.dp, vertical = 26.dp),
    ) {
        CardText(stringResource(R.string.move_intro_byos))
        CardText(stringResource(R.string.move_intro_keep))
        CardText(stringResource(R.string.move_intro_alongside, version))
        CardText(stringResource(R.string.move_what_changes, version))
        CardText(stringResource(R.string.move_change_fresh))
        CardText(stringResource(R.string.move_change_sources))
    }
}

// back up, get the new app, import there; the download waits for a backup so nothing gets left behind
@Composable
private fun MoveSteps(version: Int, vm: MoveToNewMochyViewModel, onExport: () -> Unit) {
    val export by vm.export.collectAsState()
    val app by vm.app.collectAsState()
    val installed by vm.newMochyInstalled.collectAsState()
    var exportFirstHint by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StepCard(
            number = 1,
            text = stringResource(R.string.move_step_export),
            note = exportNote(export),
            noteIsError = export is TransferStep.Failed,
        ) {
            StepButton(icon = R.drawable.backup, step = export, onClick = onExport)
        }
        val needsExportFirst = exportFirstHint && export !is TransferStep.Done
        StepCard(
            number = 2,
            text = stringResource(R.string.move_step_app, version),
            note = if (needsExportFirst) stringResource(R.string.move_export_first) else appNote(app, installed),
            noteIsError = app is TransferStep.Failed || needsExportFirst,
        ) {
            StepButton(
                icon = R.drawable.download,
                step = if (installed) TransferStep.Done else app,
                dimmed = export !is TransferStep.Done && !installed,
            ) {
                when {
                    installed -> vm.openNewMochy()
                    export !is TransferStep.Done -> exportFirstHint = true
                    else -> vm.getNewMochy()
                }
            }
        }
        StepCard(
            number = 3,
            text = stringResource(R.string.move_step_import, version),
            note = if (installed) stringResource(R.string.move_app_ready) else null,
        ) {
            if (installed) StepButton(icon = R.drawable.arrow_forward, step = TransferStep.Idle) { vm.openNewMochy() }
        }
    }
}

@Composable
private fun StepCard(
    number: Int,
    text: String,
    note: String?,
    noteIsError: Boolean = false,
    button: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MenuRowSurface)
            .padding(start = 22.dp, end = 18.dp, top = 22.dp, bottom = 22.dp),
    ) {
        Row(modifier = Modifier.weight(1f)) {
            Text("$number.", color = Muted, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(18.dp))
            Column {
                Text(text, color = Muted, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
                if (note != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(note, color = if (noteIsError) NoteRed else Color.White, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        button()
    }
}

// the light square from the musicfy page, it spins while working and ticks when done
@Composable
private fun StepButton(@DrawableRes icon: Int, step: TransferStep, dimmed: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(52.dp)
            .pressBounce(interaction, pressedScale = 0.94f)
            .graphicsLayer {
                alpha = if (dimmed) 0.45f else 1f
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .clip(RoundedCornerShape(16.dp))
            .background(ButtonFace)
            .clickable(interactionSource = interaction, indication = null, enabled = step !is TransferStep.Working, onClick = onClick),
    ) {
        when (step) {
            is TransferStep.Working -> StepSpinner(step.progress)
            TransferStep.Done -> Icon(painterResource(R.drawable.check), contentDescription = null, tint = ButtonInk, modifier = Modifier.size(26.dp))
            else -> Icon(painterResource(icon), contentDescription = null, tint = ButtonInk, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun StepSpinner(progress: Float?) {
    if (progress == null) {
        CircularProgressIndicator(color = ButtonInk, strokeWidth = 3.dp, modifier = Modifier.size(24.dp))
    } else {
        CircularProgressIndicator(progress = { progress }, color = ButtonInk, trackColor = ButtonInk.copy(alpha = 0.15f), strokeWidth = 3.dp, modifier = Modifier.size(24.dp))
    }
}

// the tick under the steps, closing the sheet with it ticked keeps it away for a week
@Composable
private fun RemindLaterRow(checked: Boolean, onToggle: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(top = 18.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = RemoteFocus,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        PickBox(checked)
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.move_remind_week), color = Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun CardText(text: String) {
    Text(text, color = Muted, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
}

@Composable
private fun exportNote(step: TransferStep): String? = when (step) {
    is TransferStep.Working -> step.progress?.let { stringResource(R.string.move_export_working_percent, (it * 100).toInt()) }
        ?: stringResource(R.string.move_export_working)
    TransferStep.Done -> stringResource(R.string.move_export_done)
    is TransferStep.Failed -> step.message
    TransferStep.Idle -> null
}

@Composable
private fun appNote(step: TransferStep, installed: Boolean): String? = when {
    installed -> stringResource(R.string.move_app_installed)
    step is TransferStep.Working -> step.progress?.let { stringResource(R.string.move_app_downloading_percent, (it * 100).toInt()) }
        ?: stringResource(R.string.move_app_looking)
    step is TransferStep.Failed -> step.message
    else -> null
}
