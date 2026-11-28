// ProfilesSheet.kt

package com.mochyy.mochymusic.ui.screens.profiles

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.profiles.MochyProfile
import com.mochyy.mochymusic.profiles.ProfileActions
import com.mochyy.mochymusic.profiles.Profiles
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.screens.profile.showEditProfileSheet
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbError
import com.mochyy.mochymusic.viewmodels.TransferStep
import com.mochyy.mochymusic.viewmodels.TransferViewModel
import kotlinx.coroutines.launch
import java.time.LocalDate

private sealed interface SheetPage {
    data object List : SheetPage
    data class Unlock(val id: String, val then: AfterUnlock) : SheetPage
    data class Forgot(val id: String, val then: AfterUnlock) : SheetPage
    data class Delete(val id: String) : SheetPage
    data object Create : SheetPage
}

private enum class AfterUnlock { Switch, Edit }

/** the profile sheet: everyone on this phone, edit, delete and export under each, and making someone new */
@Composable
internal fun ProfilesSheetContent(controller: ProfileSheetController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = LocalPlayerConnection.current?.service
    val popup = LocalZoomOutOverlayState.current
    val profiles by Profiles.profiles.collectAsState()
    val activeId by Profiles.activeId.collectAsState()
    var page by remember { mutableStateOf<SheetPage>(SheetPage.List) }
    var busy by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    // the pages that fill a screen get most of the sheet's height, never more than a small phone has
    val tall = (LocalConfiguration.current.screenHeightDp * 0.78f).dp

    fun switchTo(profile: MochyProfile) {
        busy = profile.id
        scope.launch { ProfileActions.switchTo(context, profile.id, player) }
    }
    fun edit(profile: MochyProfile) {
        val open = profile.id == activeId
        val photo = if (open) controller.look?.photo else profile.avatarPath?.let { "file://$it" }
        popup.showEditProfileSheet(currentName = profile.name, currentPhoto = photo, profileId = profile.id.takeIf { !open })
        page = SheetPage.List
    }
    fun after(profile: MochyProfile, then: AfterUnlock) = when (then) {
        AfterUnlock.Switch -> switchTo(profile)
        AfterUnlock.Edit -> edit(profile)
    }
    // the open profile was already unlocked to get here, anyone else asks for their passcode first
    fun guarded(profile: MochyProfile, then: AfterUnlock) {
        if (profile.id != activeId && profile.hasPasscode) page = SheetPage.Unlock(profile.id, then) else after(profile, then)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            // the sheet grows over the keyboard, so the passcode boxes stay in sight
            .imePadding()
            .padding(top = sheetHandleRoom())
            .padding(horizontal = 22.dp)
            .padding(top = 6.dp, bottom = 22.dp)
            .animateContentSize(),
    ) {
        AnimatedContent(
            targetState = page,
            transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) },
            label = "profileSheet",
        ) { current ->
            val profile = when (current) {
                is SheetPage.Unlock -> Profiles.byId(current.id)
                is SheetPage.Forgot -> Profiles.byId(current.id)
                is SheetPage.Delete -> Profiles.byId(current.id)
                else -> null
            }
            when {
                current == SheetPage.List -> ListPage(
                    controller = controller,
                    profiles = profiles.sortedByDescending { it.id == activeId },
                    activeId = activeId,
                    busy = busy,
                    onOpen = { guarded(it, AfterUnlock.Switch) },
                    onEdit = { guarded(it, AfterUnlock.Edit) },
                    onDelete = { page = SheetPage.Delete(it.id) },
                    onCreate = { page = SheetPage.Create },
                )
                current is SheetPage.Unlock && profile != null -> Column(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
                    PasscodeEntry(profile, onUnlocked = { after(profile, current.then) }, onForgot = { page = SheetPage.Forgot(profile.id, current.then) })
                    Spacer(Modifier.height(16.dp))
                    ProfilePill(stringResource(R.string.profiles_cancel), onClick = { page = SheetPage.List })
                }
                current is SheetPage.Forgot && profile != null -> Box(Modifier.height(tall * 0.8f)) {
                    ForgotPasscodePage(profile, top = 8.dp, onAnswered = { Profiles.byId(profile.id)?.let { after(it, current.then) } })
                }
                current is SheetPage.Delete && profile != null -> DeletePage(
                    profile = profile,
                    isLast = profiles.size == 1,
                    onCancel = { page = SheetPage.List },
                    onConfirmed = {
                        busy = profile.id
                        val next = profiles.firstOrNull { it.id != profile.id }?.id
                        scope.launch {
                            ProfileActions.delete(context, profile.id, next, player)
                            busy = null
                            page = SheetPage.List
                        }
                    },
                )
                current == SheetPage.Create -> Box(Modifier.height(tall)) {
                    CreateProfilePage(top = 8.dp, busy = creating, onCreate = { made ->
                        creating = true
                        scope.launch { ProfileActions.createAndOpen(context, made.name, made.photo, made.passcode, player) }
                    })
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun ListPage(
    controller: ProfileSheetController,
    profiles: List<MochyProfile>,
    activeId: String,
    busy: String?,
    onOpen: (MochyProfile) -> Unit,
    onEdit: (MochyProfile) -> Unit,
    onDelete: (MochyProfile) -> Unit,
    onCreate: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.profiles_sheet_title), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 2.dp, bottom = 14.dp))
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            profiles.forEach { profile ->
                val open = profile.id == activeId
                Column {
                    ProfileRow(
                        profile = profile,
                        busy = busy == profile.id,
                        onClick = if (open || busy != null) null else ({ onOpen(profile) }),
                        modifier = if (open) {
                            Modifier
                                // the card from the Mochy page lands here, so the real row waits for it
                                .onGloballyPositioned { controller.target = Rect(it.positionInRoot(), it.size.toSize()) }
                                .graphicsLayer { alpha = if (controller.landed) 1f else 0f }
                        } else Modifier,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconPill(R.drawable.edit, stringResource(R.string.profiles_edit_cd), enabled = busy == null) { onEdit(profile) }
                        IconPill(R.drawable.delete, stringResource(R.string.profiles_delete_cd), tint = OnbError, enabled = busy == null) { onDelete(profile) }
                        if (open) ExportPill(profile, enabled = busy == null)
                    }
                }
            }
        }
        Spacer(Modifier.height(36.dp))
        OrPill(text = stringResource(R.string.profiles_create_new), onClick = onCreate, enabled = busy == null)
    }
}

/** the row the id card turns into: picture, name and card number, with the card's side strip on the right */
@Composable
internal fun ProfileRowFace(profile: MochyProfile, modifier: Modifier = Modifier, photo: Any? = null, busy: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(ProfileRowSurface),
    ) {
        Spacer(Modifier.width(16.dp))
        Box(contentAlignment = Alignment.Center) {
            ProfileCircle(profile, size = 50.dp, photo = photo)
            if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(
                profile.name.ifBlank { stringResource(R.string.profiles_unnamed) },
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(profile.cardNumber.ifBlank { profile.id }.uppercase(), color = Onb.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, maxLines = 1)
        }
        if (profile.hasPasscode) {
            Icon(painterResource(R.drawable.lock), contentDescription = stringResource(R.string.profiles_locked_cd), tint = Onb.Muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(12.dp))
        }
        Box(Modifier.width(22.dp).fillMaxHeight().background(Color(0xFF4F4F4F)))
    }
}

@Composable
private fun ProfileRow(profile: MochyProfile, busy: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    ProfileRowFace(
        profile = profile,
        busy = busy,
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .then(
                if (onClick != null) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = RemoteFocus, onClick = onClick)
                else Modifier
            ),
    )
}

// the small pills under a row, the design's "ed" and "dl"
@Composable
private fun IconPill(@DrawableRes icon: Int, label: String, tint: Color = Color.White, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width = 42.dp, height = 30.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f }
            .clip(CircleShape)
            .background(ProfileLook.Pill)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = RemoteFocus, enabled = enabled, onClick = onClick),
    ) {
        Icon(painterResource(icon), contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
    }
}

// saves the open profile into one zip, the same export as Settings > Storage
@Composable
private fun ExportPill(profile: MochyProfile, enabled: Boolean) {
    val transfer: TransferViewModel = hiltViewModel()
    val step by transfer.export.collectAsState()
    val doneText = stringResource(R.string.profiles_exported)
    // only an export started from this pill says how it went, an older one from settings stays quiet
    var started by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            started = true
            transfer.exportTo(uri)
        }
    }
    LaunchedEffect(step, started) {
        if (!started) return@LaunchedEffect
        when (val now = step) {
            TransferStep.Done -> TopToaster.show(doneText, iconRes = R.drawable.backup)
            is TransferStep.Failed -> TopToaster.error(now.message)
            else -> return@LaunchedEffect
        }
        started = false
    }
    val working = step is TransferStep.Working
    if (working) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(width = 42.dp, height = 30.dp).clip(CircleShape).background(ProfileLook.Pill)) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
        }
    } else {
        IconPill(R.drawable.ios_share, stringResource(R.string.profiles_export_cd), enabled = enabled) {
            val name = profile.name.ifBlank { "profile" }.replace(Regex("[^A-Za-z0-9_-]+"), "-").trim('-').lowercase().ifBlank { "profile" }
            picker.launch("mochy-$name-${LocalDate.now()}.zip")
        }
    }
}
