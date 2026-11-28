// ProfilesSheet.kt

package com.mochyy.mochymusic.ui.screens.profiles

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.layout.onPlaced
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
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.screens.profile.showEditProfileSheet
import com.mochyy.mochymusic.ui.screens.recap.Emphasized
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbError
import com.mochyy.mochymusic.viewmodels.TransferStep
import com.mochyy.mochymusic.viewmodels.TransferViewModel
import kotlinx.coroutines.launch
import java.time.LocalDate

private enum class AfterUnlock { Switch, Edit }

/**
 * The profile sheet: everyone on this phone, edit/delete/export pills under each, and "Create new
 * profile". Every secondary action (Edit, Create, Delete, Passcode unlock) pushes a new frame onto
 * the same [popup] stack so the profile sheet smoothly recedes behind it instead of being replaced
 * or killed, and comes right back forward when dismissed.
 */
@Composable
internal fun ProfilesSheetContent(
    controller: ProfileSheetController,
    popup: PopupSheetState,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = LocalPlayerConnection.current?.service
    val profiles by Profiles.profiles.collectAsState()
    val activeId by Profiles.activeId.collectAsState()
    var busy by remember { mutableStateOf<String?>(null) }

    fun switchTo(profile: MochyProfile) {
        busy = profile.id
        controller.handle?.setLocked(true)
        scope.launch { ProfileActions.switchTo(context, profile.id, player) }
    }

    fun openEdit(profile: MochyProfile) {
        val open = profile.id == activeId
        val photo = if (open) controller.look?.photo else profile.avatarPath?.let { "file://$it" }
        popup.showEditProfileSheet(
            currentName = profile.name,
            currentPhoto = photo,
            profileId = profile.id.takeIf { !open },
        )
    }

    fun after(profile: MochyProfile, then: AfterUnlock) = when (then) {
        AfterUnlock.Switch -> switchTo(profile)
        AfterUnlock.Edit -> openEdit(profile)
    }

    fun openUnlock(profile: MochyProfile, then: AfterUnlock) {
        var sheet: PopupSheetHandle? = null
        sheet = popup.showWithHandle(fullBleed = true, surface = Onb.Page) {
            UnlockSheetContent(
                profileId = profile.id,
                onUnlocked = { unlocked ->
                    sheet?.dismiss()
                    after(unlocked, then)
                },
                onCancel = { sheet?.dismiss() },
            )
        }
    }

    // the open profile was already unlocked to get here, anyone else asks for their passcode first
    fun guarded(profile: MochyProfile, then: AfterUnlock) {
        if (profile.id != activeId && profile.hasPasscode) openUnlock(profile, then) else after(profile, then)
    }

    fun openDelete(profile: MochyProfile) {
        var sheet: PopupSheetHandle? = null
        sheet = popup.showWithHandle(fullBleed = true, surface = Onb.Page) {
            val currentProfiles by Profiles.profiles.collectAsState()
            val live = currentProfiles.firstOrNull { it.id == profile.id } ?: return@showWithHandle
            var deleting by remember { mutableStateOf(false) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
                    .padding(top = sheetHandleRoom() + 8.dp, bottom = 22.dp)
                    .padding(horizontal = 22.dp),
            ) {
                DeletePage(
                    profile = live,
                    isLast = currentProfiles.size == 1,
                    onCancel = { if (!deleting) sheet?.dismiss() },
                    onConfirmed = {
                        deleting = true
                        sheet?.setLocked(true)
                        val next = currentProfiles.firstOrNull { it.id != live.id }?.id
                        scope.launch {
                            ProfileActions.delete(context, live.id, next, player)
                            sheet?.setLocked(false)
                            sheet?.dismiss()
                        }
                    },
                )
            }
        }
    }

    fun openCreate() {
        var sheet: PopupSheetHandle? = null
        sheet = popup.showWithHandle(fullBleed = true, surface = Onb.Page) {
            var creating by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxSize()) {
                CreateProfilePage(
                    top = sheetHandleRoom() + 10.dp,
                    horizontalPadding = 22.dp,
                    busy = creating,
                    applyImePadding = false,
                    onCropActive = { active -> sheet?.setLocked(active || creating) },
                    onCreate = { made ->
                        creating = true
                        sheet?.setLocked(true)
                        scope.launch {
                            ProfileActions.createAndOpen(context, made.name, made.photo, made.passcode, player)
                        }
                    },
                )
            }
        }
    }

    val ordered = remember(profiles, activeId) { profiles.sortedByDescending { it.id == activeId } }

    Column(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
            .padding(top = sheetHandleRoom() + 8.dp, bottom = 22.dp)
            .padding(horizontal = 22.dp),
    ) {
        Text(
            stringResource(R.string.profiles_sheet_title),
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 2.dp, bottom = 14.dp),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            ordered.forEach { profile ->
                val open = profile.id == activeId
                val livePhoto = if (open) controller.look?.photo else null
                Column {
                    ProfileRow(
                        profile = profile,
                        photo = livePhoto,
                        busy = busy == profile.id,
                        onClick = if (open || busy != null) null else ({ guarded(profile, AfterUnlock.Switch) }),
                        modifier = if (open) {
                            Modifier
                                .onPlaced { controller.rowCoords = it }
                                .graphicsLayer { alpha = if (controller.showRealRow) 1f else 0f }
                        } else Modifier,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconPill(R.drawable.edit, stringResource(R.string.profiles_edit_cd), enabled = busy == null) {
                            guarded(profile, AfterUnlock.Edit)
                        }
                        IconPill(R.drawable.delete, stringResource(R.string.profiles_delete_cd), tint = OnbError, enabled = busy == null) {
                            openDelete(profile)
                        }
                        if (open) ExportPill(profile, enabled = busy == null)
                    }
                }
            }
        }
        Spacer(Modifier.height(32.dp))
        OrPill(
            text = stringResource(R.string.profiles_create_new),
            onClick = ::openCreate,
            enabled = busy == null,
        )
    }
}

@Composable
private fun UnlockSheetContent(
    profileId: String,
    onUnlocked: (MochyProfile) -> Unit,
    onCancel: () -> Unit,
) {
    val profiles by Profiles.profiles.collectAsState()
    val profile = profiles.firstOrNull { it.id == profileId } ?: return
    var forgot by remember { mutableStateOf(false) }

    BackHandler(enabled = forgot) { forgot = false }

    AnimatedContent(
        targetState = forgot,
        transitionSpec = {
            val forward = targetState
            (slideInHorizontally(tween(360, easing = Emphasized)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(260))) togetherWith
                (slideOutHorizontally(tween(360, easing = Emphasized)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(180)))
        },
        label = "unlockSheetPage",
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime)),
    ) { isForgot ->
        if (!isForgot) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = sheetHandleRoom() + 12.dp, bottom = 22.dp)
                    .padding(horizontal = 22.dp),
            ) {
                PasscodeEntry(
                    profile = profile,
                    onUnlocked = { onUnlocked(profile) },
                    onForgot = { forgot = true },
                )
                Spacer(Modifier.height(16.dp))
                ProfilePill(stringResource(R.string.profiles_cancel), onClick = onCancel)
            }
        } else {
            ForgotPasscodePage(
                profile = profile,
                top = sheetHandleRoom() + 12.dp,
                horizontalPadding = 22.dp,
                applyImePadding = false,
                onAnswered = { Profiles.byId(profile.id)?.let(onUnlocked) },
            )
        }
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
            Text(
                profile.cardNumber.ifBlank { profile.id }.uppercase(),
                color = Onb.Muted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                maxLines = 1,
            )
        }
        if (profile.hasPasscode) {
            Icon(
                painterResource(R.drawable.lock),
                contentDescription = stringResource(R.string.profiles_locked_cd),
                tint = Onb.Muted,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Box(Modifier.width(22.dp).fillMaxHeight().background(Color(0xFF4F4F4F)))
    }
}

@Composable
private fun ProfileRow(
    profile: MochyProfile,
    photo: Any? = null,
    busy: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.98f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "profileRowPress",
    )
    ProfileRowFace(
        profile = profile,
        photo = photo,
        busy = busy,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(22.dp))
            .then(
                if (onClick != null) Modifier.clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onClick)
                else Modifier
            ),
    )
}

// the small pills under a row, the design's "ed" and "dl"
@Composable
private fun IconPill(@DrawableRes icon: Int, label: String, tint: Color = Color.White, enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 520f),
        label = "iconPillPress",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width = 42.dp, height = 30.dp)
            .graphicsLayer {
                alpha = if (enabled) 1f else 0.35f
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(ProfileLook.Pill)
            .clickable(interactionSource = interaction, indication = RemoteFocus, enabled = enabled, onClick = onClick),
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
