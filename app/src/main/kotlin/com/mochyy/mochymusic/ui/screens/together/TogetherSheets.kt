// listen 2gather native mochy sheets: hub, create, join, server picker, seat picker, and active room

package com.mochyy.mochymusic.ui.screens.together

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.eq.AudioFxService
import com.mochyy.mochymusic.eq.stage.StageSettings
import com.mochyy.mochymusic.floating.coverAccent
import com.mochyy.mochymusic.link.AskForLocalNetwork
import com.mochyy.mochymusic.together.RoomMember
import com.mochyy.mochymusic.together.RoomUi
import com.mochyy.mochymusic.together.Together
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.CodeBoxes
import com.mochyy.mochymusic.ui.component.Material3MenuGroup
import com.mochyy.mochymusic.ui.component.Material3MenuItemData
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SheetHeader
import com.mochyy.mochymusic.ui.component.SheetHeaderGap
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.screens.audiolab.LabBackButton
import com.mochyy.mochymusic.ui.screens.social.SocialAvatar
import com.mochyy.mochymusic.ui.screens.social.SocialPill
import com.mochyy.mochymusic.ui.screens.social.SocialText
import com.mochyy.mochymusic.ui.screens.social.SocialTile
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// entry point for all listen together actions: jumps straight into your live room or opens the hub sheet
fun PopupSheetState.showListenTogetherSheet(local: Boolean, navController: NavController? = null) {
    val popup = this
    var hubHandle: PopupSheetHandle? = null
    var showingRoom = false
    val openRoomOnce = {
        if (!showingRoom) {
            showingRoom = true
            hubHandle?.dismiss()
            popup.showRoomSheet(navController)
        }
    }
    hubHandle = showWithHandle(fullBleed = true, surface = TogetherColors.Sheet) {
        val context = LocalContext.current
        val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, TogetherEntryPoint::class.java) }
        val together = entry.together()
        val room by together.room.collectAsState()
        LaunchedEffect(room != null) {
            if (room != null) openRoomOnce()
        }
        ListenTogetherHubBody(
            local = local,
            inSheet = true,
            onBack = null,
            onJoin = {
                popup.showJoinRoomSheet(local) {
                    openRoomOnce()
                }
            },
            onCreate = {
                popup.showCreateRoomSheet(local) {
                    openRoomOnce()
                }
            },
        )
    }
}

fun PopupSheetState.showCreateRoomSheet(local: Boolean, onEntered: () -> Unit) {
    var handle: PopupSheetHandle? = null
    handle = showWithHandle(fullBleed = true, surface = TogetherColors.Sheet) {
        CreateRoomBody(
            local = local,
            inSheet = true,
            onBack = { handle?.dismiss() },
            onEntered = {
                handle?.dismiss()
                onEntered()
            },
        )
    }
}

fun PopupSheetState.showJoinRoomSheet(local: Boolean, onEntered: () -> Unit) {
    var handle: PopupSheetHandle? = null
    handle = showWithHandle(fullBleed = true, surface = TogetherColors.Sheet) {
        JoinRoomBody(
            local = local,
            inSheet = true,
            onBack = { handle?.dismiss() },
            onEntered = {
                handle?.dismiss()
                onEntered()
            },
        )
    }
}

// opens the live listen 2gather room (or seat picker first if room-based and unseated) as a full-bleed mochy sheet
fun PopupSheetState.showRoomSheet(navController: NavController? = null) {
    val popup = this
    var handle: PopupSheetHandle? = null
    handle = showWithHandle(fullBleed = true, surface = TogetherColors.Room, topFade = false) {
        RoomSheetBody(
            popup = popup,
            inSheet = true,
            navController = navController,
            onClose = { handle?.dismiss() },
        )
    }
}

@Composable
internal fun ListenTogetherHubBody(
    local: Boolean,
    inSheet: Boolean,
    onBack: (() -> Unit)?,
    onJoin: () -> Unit,
    onCreate: () -> Unit,
) {
    TogetherSheetHaptics()
    val context = LocalContext.current
    val appPhoto by remember(context) { context.dataStore.data.map { it[ProfilePicUriKey] } }.collectAsState(initial = null)
    val avatar = appPhoto

    val topPadding = if (inSheet) sheetHandleRoom() + 8.dp else 14.dp
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 22.dp, end = 22.dp, top = topPadding, bottom = 28.dp),
    ) {
        if (onBack != null) {
            LabBackButton(onBack = togetherAction(onBack))
            Spacer(Modifier.height(18.dp))
        }
        SocialAvatar(avatar, 78.dp)
        Spacer(Modifier.height(16.dp))
        SocialText(stringResource(R.string.together_title), 32.sp, weight = FontWeight.Bold, tracking = -0.045f)
        Spacer(Modifier.height(10.dp))
        SocialPill(stringResource(R.string.socials_local), onClick = {}, icon = R.drawable.wifi_proxy, enabled = false)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            SocialTile(R.drawable.connect_people, stringResource(R.string.together_join), onJoin, Modifier.weight(1f), height = 74.dp, color = TogetherColors.Tile)
            SocialTile(R.drawable.connect_people, stringResource(R.string.together_make), onCreate, Modifier.weight(1f), height = 74.dp, color = TogetherColors.Tile)
        }
    }
}

@Composable
internal fun CreateRoomBody(
    local: Boolean,
    inSheet: Boolean,
    onBack: () -> Unit,
    onEntered: () -> Unit,
) {
    TogetherSheetHaptics()
    val haptic = LocalHapticFeedback.current
    AskForLocalNetwork()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, TogetherEntryPoint::class.java) }
    val together = entry.together()
    val maxSize = 6
    var size by rememberSaveable { mutableIntStateOf(2) }
    var roomBased by rememberSaveable { mutableStateOf(false) }
    var making by remember { mutableStateOf(false) }

    fun make() {
        making = true
        scope.launch {
            val created = together.createLocal(size, roomBased)
            making = false
            if (created) onEntered()
            else TopToaster.error(context.getString(R.string.together_discovery_error))
        }
    }

    val topPadding = if (inSheet) sheetHandleRoom() + 8.dp else 14.dp
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 22.dp, end = 22.dp, top = topPadding, bottom = 26.dp),
    ) {
        LabBackButton(onBack = togetherAction(onBack))
        Spacer(Modifier.height(18.dp))
        SocialText(stringResource(R.string.together_create_title), 32.sp, weight = FontWeight.Bold, tracking = -0.045f)
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StepButton("-", enabled = size > 2) { size-- }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(46.dp, 52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2E2E32)),
            ) {
                SocialText(size.toString(), 28.sp, weight = FontWeight.Bold)
            }
            StepButton("+", enabled = size < maxSize) { size++ }
            SocialText(pluralStringResource(R.plurals.together_people, size), 14.sp, color = Color(0xFFB4B4BA))
        }
        Spacer(Modifier.height(22.dp))
        SocialText(stringResource(R.string.together_options), 12.sp, color = Color(0xFFB4B4BA))
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(TogetherColors.SeatsPlain)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    roomBased = !roomBased
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Icon(painterResource(R.drawable.discover_tune), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            SocialText(stringResource(R.string.together_room_based), 15.sp, modifier = Modifier.weight(1f))
            AppSwitch(checked = roomBased, onCheckedChange = {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                roomBased = it
            })
        }
        AnimatedVisibility(roomBased, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            RoomSpatialStage(
                size = size,
                seats = List(size) { null },
                members = emptyList(),
                myId = null,
                color = TogetherColors.SeatsPlain,
                height = 200.dp,
                use3d = true,
                interactive = false,
                stageSettings = entry.audioLab().stage.collectAsState().value,
                modifier = Modifier.padding(top = 14.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        SocialPill(
            text = stringResource(R.string.together_make_room),
            onClick = ::make,
            enabled = !making,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
internal fun JoinRoomBody(
    local: Boolean,
    inSheet: Boolean,
    onBack: () -> Unit,
    onEntered: () -> Unit,
) {
    TogetherSheetHaptics()
    AskForLocalNetwork()
    val context = LocalContext.current
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, TogetherEntryPoint::class.java) }
    val together = entry.together()
    var code by rememberSaveable { mutableStateOf("") }
    val haptic = LocalHapticFeedback.current
    var joining by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    LaunchedEffect(code) {
        if (code.length != 6) return@LaunchedEffect
        joining = true
        val joined = try { together.joinLocal(code) } finally { joining = false }
        if (joined) {
            onEntered()
        } else {
            code = ""
            TopToaster.error(context.getString(R.string.together_discovery_error))
        }
    }

    val topPadding = if (inSheet) sheetHandleRoom() + 8.dp else 14.dp
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 22.dp, end = 22.dp, top = topPadding, bottom = 28.dp),
    ) {
        LabBackButton(onBack = togetherAction(onBack))
        Spacer(Modifier.height(18.dp))
        SocialText(stringResource(R.string.together_join_title), 32.sp, weight = FontWeight.Bold, tracking = -0.045f)
        Spacer(Modifier.height(4.dp))
        SocialText(stringResource(R.string.together_enter_code), 14.sp, color = Color(0xFFB4B4BA))
        Spacer(Modifier.height(14.dp))
        CodeBoxes(
            code = code,
            focus = focus,
            onCode = {
                if (code != it) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                code = it
            },
            splitAfter = 3,
            boxColor = Color(0xFF2E2E32),
            enabled = !joining,
        )
    }
}

// palette derived smoothly from the currently playing track's cover art
private data class RoomPalette(
    val bg: Color,
    val stage: Color,
    val tile: Color,
    val card: Color,
    val pill: Color,
    val accent: Color,
)

private fun roomPaletteOf(raw: Color?): RoomPalette {
    if (raw == null) {
        return RoomPalette(
            bg = TogetherColors.Room,
            stage = TogetherColors.Seats,
            tile = Color(0xFF1C2526),
            card = Color.White.copy(alpha = 0.12f),
            pill = Color(0xFF283233),
            accent = Color(0xFF7EC5D1),
        )
    }
    val strength = if (raw.luminance() > 0.55f) 0.14f else 0.22f
    return RoomPalette(
        bg = lerp(Color(0xFF090B0C), raw, strength),
        stage = lerp(Color(0xFF171B1D), raw, strength + 0.08f),
        tile = lerp(Color(0xFF121618), raw, strength + 0.05f),
        card = lerp(Color(0xFF24282A), raw, strength + 0.10f).copy(alpha = 0.74f),
        pill = lerp(Color(0xFF24282A), raw, strength + 0.10f),
        accent = lerp(raw, Color.White, 0.30f),
    )
}

@Composable
internal fun RoomSheetBody(
    popup: PopupSheetState,
    inSheet: Boolean,
    navController: NavController? = null,
    onClose: () -> Unit,
) {
    TogetherSheetHaptics()
    val context = LocalContext.current
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, TogetherEntryPoint::class.java) }
    val together = entry.together()
    val audioLab = entry.audioLab()
    val audioFx = entry.audioFx()
    val room by together.room.collectAsState()
    val stageSettings by audioLab.stage.collectAsState()
    val appPhoto by remember(context) { context.dataStore.data.map { it[ProfilePicUriKey] } }.collectAsState(initial = null)
    val myAvatarFallback = appPhoto

    LaunchedEffect(together) {
        together.errors.collect { TopToaster.error(context.getString(errorText(it))) }
    }
    LaunchedEffect(room == null) {
        if (room == null) onClose()
    }
    val current = room ?: return
    val picking = current.roomBased && current.connected && current.me?.seat == null && current.me?.pos == null

    AnimatedContent(
        targetState = picking,
        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
        label = "roomSheetMode",
    ) { seatPicker ->
        if (seatPicker) {
            SeatPickerSheetContent(
                room = current,
                together = together,
                stageSettings = stageSettings,
                audioFx = audioFx,
                inSheet = inSheet,
                myAvatarFallback = myAvatarFallback,
                onClose = onClose,
            )
        } else {
            ActiveRoomSheetContent(
                room = current,
                together = together,
                stageSettings = stageSettings,
                audioFx = audioFx,
                popup = popup,
                navController = navController,
                inSheet = inSheet,
                myAvatarFallback = myAvatarFallback,
                onClose = onClose,
            )
        }
    }
}

@Composable
private fun SeatPickerSheetContent(
    room: RoomUi,
    together: Together,
    stageSettings: StageSettings,
    audioFx: AudioFxService,
    inSheet: Boolean,
    myAvatarFallback: String?,
    onClose: () -> Unit,
) {
    val topPadding = if (inSheet) sheetHandleRoom() + 8.dp else 14.dp
    Column(
        Modifier
            .fillMaxWidth()
            .background(TogetherColors.Sheet)
            .navigationBarsPadding()
            .padding(start = 22.dp, end = 22.dp, top = topPadding, bottom = 28.dp),
    ) {
        LabBackButton(onBack = togetherAction(onClose))
        Spacer(Modifier.height(18.dp))
        SocialText(stringResource(R.string.together_seat_title, room.code), 30.sp, weight = FontWeight.Bold, tracking = -0.045f)
        SocialText("${room.listening}/${room.size}", 58.sp, weight = FontWeight.Bold, tracking = -0.05f)
        Spacer(Modifier.height(20.dp))
        RoomSpatialStage(
            size = room.size,
            seats = room.seats,
            members = room.members,
            myId = room.memberId,
            color = TogetherColors.SeatsPlain,
            height = 240.dp,
            use3d = room.use3d,
            pickingSeat = true,
            stageSettings = stageSettings,
            stageLevels = audioFx.stageLevels,
            myAvatarFallback = myAvatarFallback,
            onPickSeat = together::pickSeat,
            onMoveListener = together::movePosition,
        )
    }
}

@Composable
private fun ActiveRoomSheetContent(
    room: RoomUi,
    together: Together,
    stageSettings: StageSettings,
    audioFx: AudioFxService,
    popup: PopupSheetState,
    navController: NavController?,
    inSheet: Boolean,
    myAvatarFallback: String?,
    onClose: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val track = room.state.track
    val topPadding = if (inSheet) sheetHandleRoom() + 8.dp else 14.dp

    var rawAccent by remember(track?.thumb) { mutableStateOf<Color?>(null) }
    LaunchedEffect(track?.thumb) {
        rawAccent = coverAccent(context, track?.thumb)
    }
    val targetPalette = remember(rawAccent) { roomPaletteOf(rawAccent) }
    val bg by animateColorAsState(targetPalette.bg, tween(450), label = "roomBg")
    val stageBg by animateColorAsState(targetPalette.stage, tween(450), label = "roomStageBg")
    val tileBg by animateColorAsState(targetPalette.tile, tween(450), label = "roomTileBg")
    val cardBg by animateColorAsState(targetPalette.card, tween(450), label = "roomCardBg")
    val pillBg by animateColorAsState(targetPalette.pill, tween(450), label = "roomPillBg")
    val accent by animateColorAsState(targetPalette.accent, tween(450), label = "roomAccent")

    val onCopyCode: () -> Unit = {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("room", room.code))
        TopToaster.show(context.getString(R.string.together_code_copied), iconRes = R.drawable.content_copy)
    }

    // Holding another listener opens the original member action sheet.
    val onMemberAction: (RoomMember) -> Unit = { member ->
        // The server remains on the first host's phone; transferring host would end the local room.
        val canTransfer = room.isHost && !member.host && !member.away && !room.local
        val canKick = room.isHost && !member.host
        if (canTransfer || canKick) {
            popup.show(surface = TogetherColors.Sheet) {
                val items = buildList {
                    if (canTransfer) {
                        add(
                            Material3MenuItemData(
                                title = { Text(stringResource(R.string.together_transfer_host)) },
                                icon = { Icon(painterResource(R.drawable.connect_people), contentDescription = null) },
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    popup.dismiss()
                                    together.transferHost(member.id)
                                    TopToaster.show(
                                        context.getString(R.string.together_host_transferred, member.name),
                                        iconRes = R.drawable.connect_people,
                                    )
                                },
                            ),
                        )
                    }
                    if (canKick) {
                        add(
                            Material3MenuItemData(
                                title = { Text(stringResource(R.string.together_kick)) },
                                icon = { Icon(painterResource(R.drawable.remove), contentDescription = null) },
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    popup.dismiss()
                                    together.kick(member.id)
                                },
                            ),
                        )
                    }
                }
                Column {
                    SheetHeader(
                        thumbnailUrl = member.avatar,
                        title = member.name,
                        subtitle = member.handle?.let { "@$it" } ?: if (member.host) stringResource(R.string.together_host_role) else null,
                    )
                    Spacer(Modifier.height(SheetHeaderGap))
                    Material3MenuGroup(items = items)
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth().background(bg)) {
        val wide = maxWidth >= 600.dp

        // blurred artwork bleeding up under the rounded sheet top and fading into the cover-tinted surface
        if (track?.thumb != null) {
            AsyncImage(
                model = track.thumb,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (wide) 260.dp else 300.dp)
                    .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(20.dp) else Modifier)
                    .drawWithContent {
                        drawContent()
                        drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.22f), 1f to bg))
                    },
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = topPadding, bottom = 26.dp),
        ) {
            LabBackButton(onBack = togetherAction(onClose))
            Spacer(Modifier.height(14.dp))

            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        RoomHostHeader(room, myAvatarFallback, onHoldHost = onMemberAction)
                        Spacer(Modifier.height(16.dp))
                        RoomNowPlayingCard(room, cardBg)
                        RoomListenerCount(room)
                        Spacer(Modifier.height(10.dp))
                        RoomCodeBlock(room.code, onCopyCode)
                        Spacer(Modifier.height(18.dp))
                        SocialPill(
                            text = stringResource(if (room.isHost) R.string.together_end else R.string.together_leave),
                            onClick = together::leave,
                            color = pillBg,
                        )
                    }
                    Column(Modifier.weight(1.15f)) {
                        RoomStageBlock(
                            room = room,
                            together = together,
                            stageSettings = stageSettings,
                            audioFx = audioFx,
                            stageBg = stageBg,
                            tileBg = tileBg,
                            accent = accent,
                            stageHeight = 290.dp,
                            myAvatarFallback = myAvatarFallback,
                            onMemberAction = onMemberAction,
                        )
                    }
                }
            } else {
                RoomHostHeader(room, myAvatarFallback, onHoldHost = onMemberAction)
                Spacer(Modifier.height(18.dp))
                RoomNowPlayingCard(room, cardBg)
                RoomListenerCount(room)
                RoomStageBlock(
                    room = room,
                    together = together,
                    stageSettings = stageSettings,
                    audioFx = audioFx,
                    stageBg = stageBg,
                    tileBg = tileBg,
                    accent = accent,
                    stageHeight = 276.dp,
                    myAvatarFallback = myAvatarFallback,
                    onMemberAction = onMemberAction,
                )
                Spacer(Modifier.height(20.dp))
                RoomCodeBlock(room.code, onCopyCode)
                Spacer(Modifier.height(24.dp))
                SocialPill(
                    text = stringResource(if (room.isHost) R.string.together_end else R.string.together_leave),
                    onClick = together::leave,
                    color = pillBg,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RoomHostHeader(room: RoomUi, myAvatarFallback: String?, onHoldHost: (RoomMember) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val host = room.host
    val hostAvatar = host?.avatar ?: myAvatarFallback.takeIf { host != null && host.id == room.memberId }
    val holdMod = if (host != null && host.id != room.memberId) {
        Modifier.combinedClickable(
            onClick = {},
            onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onHoldHost(host)
            },
        )
    } else Modifier
    SocialAvatar(hostAvatar, 62.dp, modifier = holdMod)
    Spacer(Modifier.height(10.dp))
    SocialText(stringResource(R.string.together_room_title, host?.name ?: "?"), 20.sp, weight = FontWeight.Bold)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SocialAvatar(hostAvatar, 16.dp)
        SocialText(stringResource(R.string.together_host_tag, host?.name ?: ""), 12.sp, color = Color(0xFFCFCFD4), weight = FontWeight.Medium)
        if (!room.connected) {
            SocialText("┬╖ " + stringResource(R.string.together_reconnecting), 12.sp, color = Color(0xFFFFB74D), weight = FontWeight.Medium)
        }
    }
}

@Composable
private fun RoomNowPlayingCard(room: RoomUi, cardBg: Color) {
    val track = room.state.track
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .padding(14.dp),
    ) {
        Box(Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF3F4A4C))) {
            if (track?.thumb != null) AsyncImage(track.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f)) {
            SocialText(track?.title ?: stringResource(R.string.together_nothing), 16.sp)
            val sub = track?.artists?.joinToString(", ")?.takeIf { it.isNotBlank() }
            if (sub != null) SocialText(sub, 13.sp, color = Color(0xFFCFCFD4), weight = FontWeight.Medium)
        }
    }
}

@Composable
private fun RoomListenerCount(room: RoomUi) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 12.dp)) {
        SocialText(room.listening.toString(), 52.sp, weight = FontWeight.Bold, tracking = -0.05f)
        Column {
            SocialText(pluralStringResource(R.plurals.together_listeners, room.listening), 14.sp, color = Color(0xFFCFCFD4))
            SocialText(stringResource(R.string.together_listening_to), 14.sp, color = Color(0xFFCFCFD4))
        }
    }
}

@Composable
private fun RoomStageBlock(
    room: RoomUi,
    together: Together,
    stageSettings: StageSettings,
    audioFx: AudioFxService,
    stageBg: Color,
    tileBg: Color,
    accent: Color,
    stageHeight: androidx.compose.ui.unit.Dp,
    myAvatarFallback: String?,
    onMemberAction: (RoomMember) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val active3d = room.roomBased && room.use3d
    RoomSpatialStage(
        size = if (room.roomBased) room.size else room.members.size.coerceAtLeast(1),
        seats = if (room.roomBased) room.seats else room.members.map { it.id },
        members = room.members,
        myId = room.memberId,
        color = stageBg,
        controlColor = tileBg,
        accentColor = accent,
        height = stageHeight,
        use3d = active3d,
        playing = room.state.playing,
        interactive = active3d,
        stageSettings = stageSettings,
        stageLevels = audioFx.stageLevels,
        myAvatarFallback = myAvatarFallback,
        onPickSeat = if (room.roomBased) together::pickSeat else null,
        onMoveListener = if (active3d) together::movePosition else null,
        onMoveListenerY = if (active3d) together::updateStageListenerY else null,
        onMoveStageObject = if (active3d) together::moveStageObject else null,
        onUpdateStageObject = if (active3d) together::updateStageObject else null,
        onApplyPreset = if (active3d) together::applyStagePreset else null,
        onUpdateWalls = if (active3d) together::updateStageWalls else null,
        onMemberLongPress = onMemberAction,
    )
    if (room.roomBased) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(tileBg)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    together.setUse3d(!room.use3d)
                }
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Icon(painterResource(R.drawable.discover_tune), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            SocialText(stringResource(R.string.together_use_3d), 14.sp, modifier = Modifier.weight(1f))
            AppSwitch(checked = room.use3d, onCheckedChange = {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                together.setUse3d(it)
            })
        }
    }
}

@Composable
private fun RoomCodeBlock(code: String, onCopy: () -> Unit) {
    val hapticClick = togetherAction(onCopy)
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = hapticClick)
            .padding(vertical = 4.dp),
    ) {
        SocialText(stringResource(R.string.together_room_code), 13.sp, color = Color(0xFFCFCFD4))
        SocialText("${code.take(3)} - ${code.drop(3)}", 50.sp, weight = FontWeight.ExtraBold, tracking = -0.04f)
    }
}

@Composable
private fun StepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val hapticClick = togetherAction(onClick)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color(0xFF3A3A3C).copy(alpha = if (enabled) 1f else 0.4f))
            .clickable(enabled = enabled, onClick = hapticClick),
    ) {
        if (label == "-") {
            Box(Modifier.size(12.dp, 2.dp).background(Color.White.copy(alpha = if (enabled) 1f else 0.4f)))
        } else {
            SocialText(label, 16.sp, color = Color.White.copy(alpha = if (enabled) 1f else 0.4f))
        }
    }
}


