// listen 2gather spatial stage: full audiolab 3d fx room (vocal, center, left, right, ambience, sub + movable listeners) when 3d is on, or clean flat listener grid with zero panning when 3d is off

package com.mochyy.mochymusic.ui.screens.together

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.eq.stage.StageObject
import com.mochyy.mochymusic.eq.stage.StagePresets
import com.mochyy.mochymusic.eq.stage.StageSettings
import com.mochyy.mochymusic.eq.stage.StageSource
import com.mochyy.mochymusic.eq.stage.StageWalls
import com.mochyy.mochymusic.together.RoomMember
import com.mochyy.mochymusic.together.RoomPos
import com.mochyy.mochymusic.together.resolvedPos
import com.mochyy.mochymusic.ui.component.damageBoundary
import com.mochyy.mochymusic.ui.screens.audiolab.rememberLabTime
import com.mochyy.mochymusic.ui.screens.audiolab.rememberOnScreen
import com.mochyy.mochymusic.ui.screens.audiolab.rememberPicturesHeld
import com.mochyy.mochymusic.ui.screens.audiolab.stage.DefaultCameraPitch
import com.mochyy.mochymusic.ui.screens.audiolab.stage.DefaultCameraYaw
import com.mochyy.mochymusic.ui.screens.audiolab.stage.ListenerKey
import com.mochyy.mochymusic.ui.screens.audiolab.stage.StageMark
import com.mochyy.mochymusic.ui.screens.audiolab.stage.StageView
import com.mochyy.mochymusic.ui.screens.audiolab.stage.labelsOf
import com.mochyy.mochymusic.ui.screens.audiolab.stage.marksOf
import com.mochyy.mochymusic.ui.screens.audiolab.stage.sourceColor
import com.mochyy.mochymusic.ui.screens.audiolab.stage.sourceName
import com.mochyy.mochymusic.ui.screens.audiolab.trackOnScreen
import com.mochyy.mochymusic.ui.screens.social.SocialAvatar
import com.mochyy.mochymusic.ui.screens.social.SocialText
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val RoomEdges = arrayOf(
    intArrayOf(0, 1), intArrayOf(1, 3), intArrayOf(3, 2), intArrayOf(2, 0),
    intArrayOf(4, 5), intArrayOf(5, 7), intArrayOf(7, 6), intArrayOf(6, 4),
    intArrayOf(0, 4), intArrayOf(1, 5), intArrayOf(2, 6), intArrayOf(3, 7),
)

// keeps the last drawn 3d projection so pointer gestures map cleanly back into the room
private class RoomFrame {
    var view: StageView? = null
}

@Composable
internal fun RoomSpatialStage(
    size: Int,
    seats: List<String?>,
    members: List<RoomMember>,
    myId: String?,
    modifier: Modifier = Modifier,
    color: Color = TogetherColors.Seats,
    controlColor: Color = Color(0xFF1C2526),
    accentColor: Color = Color.White,
    height: Dp = 272.dp,
    use3d: Boolean = true,
    playing: Boolean = false,
    interactive: Boolean = true,
    pickingSeat: Boolean = false,
    stageSettings: StageSettings = StageSettings(),
    stageLevels: FloatArray = FloatArray(StageSource.entries.size),
    myAvatarFallback: String? = null,
    onPickSeat: ((Int) -> Unit)? = null,
    onMoveListener: ((x: Float, z: Float, yaw: Float?, immediate: Boolean) -> Unit)? = null,
    onMoveListenerY: ((y: Float) -> Unit)? = null,
    onMoveStageObject: ((id: Int, x: Float, y: Float, z: Float) -> Unit)? = null,
    onUpdateStageObject: ((id: Int, transform: (StageObject) -> StageObject) -> Unit)? = null,
    onApplyPreset: ((StagePresets.Preset) -> Unit)? = null,
    onUpdateWalls: ((StageWalls) -> Unit)? = null,
    onMemberLongPress: ((RoomMember) -> Unit)? = null,
) {
    if (!use3d) {
        FlatListenersCard(
            size = size,
            members = members,
            myId = myId,
            color = color,
            myAvatarFallback = myAvatarFallback,
            onMemberLongPress = onMemberLongPress,
            modifier = modifier,
        )
        return
    }

    Stage3dRoomBlock(
        size = size,
        seats = seats,
        members = members,
        myId = myId,
        color = color,
        controlColor = controlColor,
        accentColor = accentColor,
        height = height,
        playing = playing,
        interactive = interactive,
        pickingSeat = pickingSeat,
        stageSettings = stageSettings,
        stageLevels = stageLevels,
        myAvatarFallback = myAvatarFallback,
        onPickSeat = onPickSeat,
        onMoveListener = onMoveListener,
        onMoveListenerY = onMoveListenerY,
        onMoveStageObject = onMoveStageObject,
        onUpdateStageObject = onUpdateStageObject,
        onApplyPreset = onApplyPreset,
        onUpdateWalls = onUpdateWalls,
        onMemberLongPress = onMemberLongPress,
        modifier = modifier,
    )
}

// clean flat listener showcase used whenever 3d room is disabled, with zero left/right audio panning
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun FlatListenersCard(
    size: Int,
    members: List<RoomMember>,
    myId: String?,
    color: Color,
    myAvatarFallback: String?,
    onMemberLongPress: ((RoomMember) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(color)
            .padding(horizontal = 18.dp, vertical = 24.dp),
    ) {
        if (members.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
                repeat(size.coerceIn(1, 4)) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(TogetherColors.FreeSeat.copy(alpha = 0.28f)))
                }
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                maxItemsInEachRow = 4,
                modifier = Modifier.fillMaxWidth(),
            ) {
                members.forEach { member ->
                    val isMe = member.id == myId
                    val avatarSize = 52.dp
                    val holdMod = if (!isMe && onMemberLongPress != null) {
                        Modifier.combinedClickable(
                            onClick = {},
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onMemberLongPress(member)
                            },
                        )
                    } else Modifier
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(66.dp)
                            .graphicsLayer { alpha = if (member.away) 0.45f else 1f },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isMe) {
                                Box(
                                    Modifier
                                        .size(avatarSize + 10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.radialGradient(
                                                0f to Color.White.copy(alpha = 0.24f),
                                                1f to Color.Transparent,
                                            ),
                                        ),
                                )
                            }
                            SocialAvatar(
                                url = member.avatar ?: if (isMe) myAvatarFallback else null,
                                size = avatarSize,
                                modifier = holdMod,
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        SocialText(
                            text = member.name,
                            size = 11.sp,
                            color = if (isMe) Color.White else Color(0xFFCFCFD4),
                            weight = if (isMe) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

// interactive audiolab 3d stage with movable vocal/center/left/right/ambience/sub stems, listener avatars, and inline mixer pills
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Stage3dRoomBlock(
    size: Int,
    seats: List<String?>,
    members: List<RoomMember>,
    myId: String?,
    color: Color,
    controlColor: Color,
    accentColor: Color,
    height: Dp,
    playing: Boolean,
    interactive: Boolean,
    pickingSeat: Boolean,
    stageSettings: StageSettings,
    stageLevels: FloatArray,
    myAvatarFallback: String?,
    onPickSeat: ((Int) -> Unit)?,
    onMoveListener: ((x: Float, z: Float, yaw: Float?, immediate: Boolean) -> Unit)?,
    onMoveListenerY: ((y: Float) -> Unit)?,
    onMoveStageObject: ((id: Int, x: Float, y: Float, z: Float) -> Unit)?,
    onUpdateStageObject: ((id: Int, transform: (StageObject) -> StageObject) -> Unit)?,
    onApplyPreset: ((StagePresets.Preset) -> Unit)?,
    onUpdateWalls: ((StageWalls) -> Unit)?,
    onMemberLongPress: ((RoomMember) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var camYaw by rememberSaveable { mutableFloatStateOf(DefaultCameraYaw) }
    var camPitch by rememberSaveable { mutableFloatStateOf(DefaultCameraPitch) }
    var selectedKey by rememberSaveable { mutableIntStateOf(ListenerKey) }

    val onScreen = rememberOnScreen()
    val held = rememberPicturesHeld(onScreen)
    val time = rememberLabTime(held, moving = { playing })

    val shownLevels = remember { FloatArray(StageSource.entries.size) }
    val labels = rememberRoomStageLabels(stageSettings)
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val frame = remember { RoomFrame() }

    var draggingKey by remember { mutableStateOf<Int?>(null) }
    var dragPos by remember { mutableStateOf<RoomPos?>(null) }
    var dragBadge by remember { mutableStateOf<String?>(null) }

    val meMember = members.firstOrNull { it.id == myId }
    val resolvedMe = dragPos ?: meMember?.let { it.resolvedPos(size, members.indexOf(it)) }
    val listenerY = stageSettings.listener.y.coerceIn(0.08f, 0.92f)

    // clear local drag preview once room state settles after release
    LaunchedEffect(meMember?.pos, meMember?.seat, draggingKey) {
        if (draggingKey != ListenerKey) dragPos = null
    }
    // fall back to listener if the picked audio object disappeared after a preset switch
    LaunchedEffect(stageSettings.objects) {
        if (selectedKey != ListenerKey && stageSettings.objects.none { it.id == selectedKey }) {
            selectedKey = ListenerKey
        }
    }

    val curStage by rememberUpdatedState(stageSettings)
    val curSelected by rememberUpdatedState(selectedKey)
    val curMembers by rememberUpdatedState(members)
    val curSeats by rememberUpdatedState(seats)
    val curSize by rememberUpdatedState(size)
    val curMePos by rememberUpdatedState(resolvedMe)
    val curPicking by rememberUpdatedState(pickingSeat)
    val curOnPick by rememberUpdatedState(onPickSeat)
    val curOnMoveListener by rememberUpdatedState(onMoveListener)
    val curOnMoveListenerY by rememberUpdatedState(onMoveListenerY)
    val curOnMoveObj by rememberUpdatedState(onMoveStageObject)

    val youName = stringResource(R.string.stage_you)
    val sourceNames = StageSource.entries.associateWith { stringResource(sourceName(it)) }
    val numberedFmt = stringResource(R.string.stage_source_numbered)
    val labelMap = remember(stageSettings.objects, sourceNames, numberedFmt) {
        labelsOf(stageSettings.objects.map { it.id to it.source }, sourceNames, numberedFmt)
    }
    val curLabelMap by rememberUpdatedState(labelMap)

    Column(modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(22.dp))
                .background(color)
                .damageBoundary()
                .onSizeChanged { canvasSize = it },
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .trackOnScreen(onScreen)
                    .then(
                        if (interactive) {
                            Modifier.pointerInput(Unit) {
                                var lastTapAt = 0L
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val view = frame.view ?: return@awaitEachGesture
                                    val stage = curStage
                                    val objRadius = 30.dp.toPx()
                                    val meRadius = 36.dp.toPx()

                                    // hit test audio fx sources first so vocal/center/left/right/ambience/sub are effortless to grab
                                    var hitObj: StageObject? = null
                                    if (!curPicking && curOnMoveObj != null) {
                                        var bestDist = objRadius
                                        for (obj in stage.objects) {
                                            val pt = view.project(obj.x, obj.y, obj.z).point
                                            val dist = (pt - down.position).getDistance()
                                            if (dist < bestDist) {
                                                bestDist = dist
                                                hitObj = obj
                                            }
                                        }
                                    }

                                    // check if user grabbed their own listener avatar
                                    val meStart = curMePos
                                    val mePt = meStart?.let { view.project(it.x, stage.listener.y, it.z).point }
                                    val hitMe = hitObj == null && mePt != null && (mePt - down.position).getDistance() <= meRadius

                                    // check open seat tap while picking a spot
                                    var hitOpenSeat: Int? = null
                                    if (hitObj == null && !hitMe && curPicking && curOnPick != null) {
                                        for (i in 0 until curSize) {
                                            if (curSeats.getOrNull(i) != null) continue
                                            val sx = if (curSize <= 1) 0f else (i.toFloat() / (curSize - 1)) * 1.56f - 0.78f
                                            val pt = view.project(sx, stage.listener.y, -0.35f).point
                                            if ((pt - down.position).getDistance() <= meRadius) {
                                                hitOpenSeat = i
                                                break
                                            }
                                        }
                                    }

                                    val activeKey: Int? = when {
                                        hitObj != null -> hitObj.id
                                        hitMe -> ListenerKey
                                        else -> null
                                    }
                                    if (activeKey != null) {
                                        selectedKey = activeKey
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    val liftTarget = activeKey ?: curSelected

                                    var dragging = false
                                    var lifting = false
                                    var grabOffset: Pair<Float, Float>? = null
                                    var lastMePos = meStart
                                    var lastObjX = hitObj?.x ?: 0f
                                    var lastObjY = hitObj?.y ?: 0.4f
                                    var lastObjZ = hitObj?.z ?: 0f
                                    var lastCentroid = Offset.Zero
                                    var lastAngle: Float? = null
                                    var liftY = 0.4f

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break

                                        // two fingers lift height for audio sources, or lift & twist head yaw for listener
                                        if (pressed.size >= 2 && !curPicking) {
                                            val a = pressed[0].position
                                            val b = pressed[1].position
                                            val centroid = (a + b) / 2f
                                            val angle = Math.toDegrees(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())).toFloat()
                                            if (!lifting) {
                                                lifting = true
                                                draggingKey = liftTarget
                                                lastCentroid = centroid
                                                lastAngle = angle
                                                liftY = if (liftTarget == ListenerKey) {
                                                    curStage.listener.y
                                                } else {
                                                    curStage.objects.firstOrNull { it.id == liftTarget }?.y ?: 0.4f
                                                }
                                            }
                                            if (liftTarget == ListenerKey && lastMePos != null && curOnMoveListener != null) {
                                                val prev = lastAngle
                                                lastAngle = angle
                                                if (prev != null) {
                                                    var delta = angle - prev
                                                    if (delta > 180f) delta -= 360f
                                                    if (delta < -180f) delta += 360f
                                                    val newYaw = ((lastMePos.yaw ?: 0f) + delta).coerceIn(-180f, 180f)
                                                    val next = lastMePos.copy(yaw = newYaw)
                                                    lastMePos = next
                                                    dragPos = next
                                                    dragBadge = "$youName ┬╖ ${newYaw.roundToInt()}┬░"
                                                    curOnMoveListener?.invoke(next.x, next.z, next.yaw, false)
                                                }
                                                val dy = centroid.y - lastCentroid.y
                                                if (kotlin.math.abs(dy) > 1.5f) {
                                                    liftY = (liftY - dy / view.heightPixels(lastMePos.x, liftY, lastMePos.z)).coerceIn(0.05f, 0.95f)
                                                    curOnMoveListenerY?.invoke(liftY)
                                                }
                                            } else {
                                                val obj = curStage.objects.firstOrNull { it.id == liftTarget }
                                                if (obj != null && curOnMoveObj != null) {
                                                    liftY = (liftY - (centroid.y - lastCentroid.y) / view.heightPixels(obj.x, liftY, obj.z)).coerceIn(0f, 1f)
                                                    curOnMoveObj?.invoke(obj.id, obj.x, liftY, obj.z)
                                                    val name = curLabelMap[obj.id] ?: ""
                                                    dragBadge = "$name ┬╖ ${(liftY * 100f).roundToInt()}%"
                                                }
                                            }
                                            lastCentroid = centroid
                                            event.changes.forEach { it.consume() }
                                            continue
                                        }

                                        if (lifting) {
                                            event.changes.forEach { it.consume() }
                                            continue
                                        }

                                        val change = pressed.first()
                                        if (!dragging && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                            dragging = true
                                            if (activeKey != null) draggingKey = activeKey
                                        }
                                        if (!dragging) continue

                                        if (hitObj != null && curOnMoveObj != null) {
                                            val plane = view.onLevel(change.position, lastObjY)
                                            if (plane != null) {
                                                val off = grabOffset ?: (view.onLevel(down.position, lastObjY)?.let {
                                                    (lastObjX - it.first) to (lastObjZ - it.second)
                                                } ?: (0f to 0f)).also { grabOffset = it }
                                                val nx = (plane.first + off.first).coerceIn(-1f, 1f)
                                                val nz = (plane.second + off.second).coerceIn(-1f, 1f)
                                                lastObjX = nx
                                                lastObjZ = nz
                                                curOnMoveObj?.invoke(hitObj.id, nx, lastObjY, nz)
                                                dragBadge = curLabelMap[hitObj.id]
                                            }
                                            change.consume()
                                        } else if (hitMe && curOnMoveListener != null && lastMePos != null) {
                                            val ly = curStage.listener.y
                                            val plane = view.onLevel(change.position, ly)
                                            if (plane != null) {
                                                val off = grabOffset ?: (view.onLevel(down.position, ly)?.let {
                                                    (lastMePos.x - it.first) to (lastMePos.z - it.second)
                                                } ?: (0f to 0f)).also { grabOffset = it }
                                                val nx = (plane.first + off.first).coerceIn(-0.92f, 0.92f)
                                                val nz = (plane.second + off.second).coerceIn(-0.92f, 0.92f)
                                                val next = RoomPos(nx, nz, lastMePos.yaw ?: 0f)
                                                lastMePos = next
                                                dragPos = next
                                                dragBadge = youName
                                                curOnMoveListener?.invoke(nx, nz, next.yaw, false)
                                            }
                                            change.consume()
                                        } else {
                                            // dragging empty space orbits the 3d camera smoothly
                                            val d = change.positionChange()
                                            camYaw = (camYaw - d.x * 0.35f).let { if (it > 180f) it - 360f else if (it < -180f) it + 360f else it }
                                            camPitch = (camPitch + d.y * 0.30f).coerceIn(6f, 86f)
                                            change.consume()
                                        }
                                    }

                                    if (draggingKey == ListenerKey) {
                                        lastMePos?.let { p -> curOnMoveListener?.invoke(p.x, p.z, p.yaw, true) }
                                    }
                                    draggingKey = null
                                    dragBadge = null

                                    if (!dragging && !lifting) {
                                        if (hitOpenSeat != null) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            curOnPick?.invoke(hitOpenSeat)
                                        } else if (activeKey == null && down.uptimeMillis - lastTapAt < 320L) {
                                            camYaw = DefaultCameraYaw
                                            camPitch = DefaultCameraPitch
                                        }
                                        lastTapAt = down.uptimeMillis
                                    }
                                }
                            }
                        } else Modifier,
                    ),
            ) {
                time.value
                val view = StageView(this.size, stageSettings.box, camYaw, camPitch)
                frame.view = view
                val marks = marksOf(stageSettings, labels.value, stageLevels, shownLevels, playing)
                draw3dFxStage(
                    view = view,
                    marks = marks,
                    me = resolvedMe,
                    listenerY = listenerY,
                    members = members,
                    myId = myId,
                    size = size,
                    selectedKey = selectedKey,
                    accentColor = accentColor,
                )
            }

            // camera reset pill in top-right corner
            if (interactive) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.09f))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            camYaw = DefaultCameraYaw
                            camPitch = DefaultCameraPitch
                        },
                ) {
                    Icon(painterResource(R.drawable.refresh), contentDescription = stringResource(R.string.together_reset_view), tint = Color.White, modifier = Modifier.size(15.dp))
                }
            }

            // live badge while positioning an audio fx stem or yourself
            androidx.compose.animation.AnimatedVisibility(
                visible = dragBadge != null,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(240)),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp).zIndex(25f),
            ) {
                dragBadge?.let { badge ->
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f))
                            .padding(horizontal = 11.dp, vertical = 4.dp),
                    ) {
                        SocialText(badge, 11.sp, color = Color.White, weight = FontWeight.SemiBold)
                    }
                }
            }

            // open seat slots and listener avatars projected into the exact 3d room space
            if (canvasSize.width > 0 && canvasSize.height > 0) {
                val view = StageView(Size(canvasSize.width.toFloat(), canvasSize.height.toFloat()), stageSettings.box, camYaw, camPitch)
                frame.view = view

                if (!interactive || pickingSeat) {
                    for (i in 0 until size) {
                        val takenBy = seats.getOrNull(i)
                        if (takenBy != null) continue
                        val sx = if (size <= 1) 0f else (i.toFloat() / (size - 1)) * 1.56f - 0.78f
                        val p = view.project(sx, listenerY, -0.35f)
                        val dotSize = 44.dp
                        val halfPx = with(density) { (dotSize / 2).toPx() }
                        Box(
                            Modifier
                                .offset { IntOffset((p.point.x - halfPx).roundToInt(), (p.point.y - halfPx).roundToInt()) }
                                .zIndex(10f - p.depth)
                                .size(dotSize)
                                .graphicsLayer {
                                    val s = (0.92f * p.scale).coerceIn(0.62f, 1.32f)
                                    scaleX = s
                                    scaleY = s
                                }
                                .clip(CircleShape)
                                .background(TogetherColors.FreeSeat)
                                .then(
                                    if (onPickSeat != null && pickingSeat) {
                                        Modifier.clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onPickSeat(i)
                                        }
                                    } else Modifier,
                                ),
                        )
                    }
                }

                members.forEachIndexed { idx, member ->
                    val isMe = member.id == myId
                    val targetPos = if (isMe && dragPos != null) dragPos!! else member.resolvedPos(size, idx)
                    val isDraggingMe = isMe && draggingKey == ListenerKey
                    val ax by animateFloatAsState(
                        targetValue = targetPos.x,
                        animationSpec = if (isDraggingMe) spring(stiffness = Spring.StiffnessHigh) else spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
                        label = "mx_${member.id}",
                    )
                    val az by animateFloatAsState(
                        targetValue = targetPos.z,
                        animationSpec = if (isDraggingMe) spring(stiffness = Spring.StiffnessHigh) else spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
                        label = "mz_${member.id}",
                    )
                    val p = view.project(ax, listenerY, az)
                    val lift by animateFloatAsState(if (isDraggingMe) 1.12f else 1f, spring(dampingRatio = 0.65f, stiffness = 460f), label = "lift_${member.id}")
                    val colWidth = 64.dp
                    val avatarSize = 42.dp
                    val halfColPx = with(density) { (colWidth / 2).toPx() }
                    val halfAvPx = with(density) { (avatarSize / 2).toPx() }
                    val holdMod = if (!isMe && onMemberLongPress != null) {
                        Modifier.combinedClickable(
                            onClick = {},
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onMemberLongPress(member)
                            },
                        )
                    } else Modifier

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .offset { IntOffset((p.point.x - halfColPx).roundToInt(), (p.point.y - halfAvPx).roundToInt()) }
                            .zIndex(if (isMe) 16f else 10f - p.depth)
                            .width(colWidth)
                            .graphicsLayer {
                                val s = (p.scale * lift).coerceIn(0.62f, 1.38f)
                                scaleX = s
                                scaleY = s
                                alpha = if (member.away) 0.45f else 1f
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isMe) {
                                Box(
                                    Modifier
                                        .size(avatarSize + 10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.radialGradient(
                                                0f to Color.White.copy(alpha = if (isDraggingMe || selectedKey == ListenerKey) 0.42f else 0.24f),
                                                1f to Color.Transparent,
                                            ),
                                        ),
                                )
                            }
                            SocialAvatar(
                                url = member.avatar ?: if (isMe) myAvatarFallback else null,
                                size = avatarSize,
                                modifier = holdMod,
                            )
                        }
                        SocialText(
                            text = member.name,
                            size = 10.sp,
                            color = if (isMe) Color.White else Color(0xFFCFCFD4),
                            weight = if (isMe) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // inline audio fx mixer bar: pick vocal/center/left/right/ambience/sub or yourself, tweak level/mute/solo or room acoustics
        if (interactive && !pickingSeat) {
            Spacer(Modifier.height(10.dp))
            StageFxStrip(
                stage = stageSettings,
                labelMap = labelMap,
                selectedKey = selectedKey,
                controlColor = controlColor,
                accentColor = accentColor,
                onSelect = { selectedKey = it },
                onUpdateObject = onUpdateStageObject,
                onApplyPreset = onApplyPreset,
                onUpdateWalls = onUpdateWalls,
            )
        }
    }
}

@Composable
private fun StageFxStrip(
    stage: StageSettings,
    labelMap: Map<Int, String>,
    selectedKey: Int,
    controlColor: Color,
    accentColor: Color,
    onSelect: (Int) -> Unit,
    onUpdateObject: ((id: Int, transform: (StageObject) -> StageObject) -> Unit)?,
    onApplyPreset: ((StagePresets.Preset) -> Unit)?,
    onUpdateWalls: ((StageWalls) -> Unit)?,
) {
    val selectedObj = stage.objects.firstOrNull { it.id == selectedKey }
    val soloing = stage.objects.any { it.solo && !it.muted }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            FxChip(
                label = stringResource(R.string.stage_you),
                dot = Color.White,
                selected = selectedKey == ListenerKey,
                muted = false,
                baseColor = controlColor,
                activeColor = accentColor.copy(alpha = 0.26f),
                onClick = { onSelect(ListenerKey) },
            )
            for (obj in stage.objects) {
                val dot = sourceColor(obj.source)
                val quiet = obj.muted || (soloing && !obj.solo)
                FxChip(
                    label = labelMap[obj.id] ?: stringResource(sourceName(obj.source)),
                    dot = dot,
                    selected = selectedKey == obj.id,
                    muted = quiet,
                    baseColor = controlColor,
                    activeColor = dot.copy(alpha = 0.26f),
                    onClick = { onSelect(obj.id) },
                )
            }
        }

        AnimatedContent(
            targetState = selectedObj?.id ?: ListenerKey,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
            label = "stageFxControls",
        ) { activeId ->
            val obj = stage.objects.firstOrNull { it.id == activeId }
            if (obj != null && onUpdateObject != null) {
                val tint = sourceColor(obj.source)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(controlColor)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    CompactLevelBar(
                        levelDb = obj.levelDb,
                        tint = tint,
                        onChange = { db -> onUpdateObject(obj.id) { it.copy(levelDb = db) } },
                        modifier = Modifier.weight(1f),
                    )
                    MiniTogglePill(
                        label = stringResource(R.string.stage_mute),
                        active = obj.muted,
                        activeColor = Color(0xFFFF6B6B).copy(alpha = 0.30f),
                        onClick = { onUpdateObject(obj.id) { it.copy(muted = !it.muted) } },
                    )
                    MiniTogglePill(
                        label = stringResource(R.string.stage_solo),
                        active = obj.solo,
                        activeColor = tint.copy(alpha = 0.30f),
                        onClick = { onUpdateObject(obj.id) { it.copy(solo = !it.solo) } },
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    if (onApplyPreset != null) {
                        for (preset in StagePresets.All) {
                            val active = stage.presetId == preset.id
                            MiniTogglePill(
                                label = stringResource(preset.name),
                                active = active,
                                baseColor = controlColor,
                                activeColor = accentColor.copy(alpha = 0.28f),
                                onClick = { onApplyPreset(preset) },
                            )
                        }
                    }
                    if (onUpdateWalls != null) {
                        Box(Modifier.padding(horizontal = 2.dp).size(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.24f)))
                        for (wall in StageWalls.entries) {
                            val label = when (wall) {
                                StageWalls.Soft -> R.string.stage_walls_soft
                                StageWalls.Wood -> R.string.stage_walls_wood
                                StageWalls.Concrete -> R.string.stage_walls_concrete
                            }
                            MiniTogglePill(
                                label = stringResource(label),
                                active = stage.walls == wall,
                                baseColor = controlColor,
                                activeColor = accentColor.copy(alpha = 0.28f),
                                onClick = { onUpdateWalls(wall) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FxChip(
    label: String,
    dot: Color,
    selected: Boolean,
    muted: Boolean,
    baseColor: Color,
    activeColor: Color,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) activeColor else baseColor)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(horizontal = 11.dp, vertical = 7.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(dot.copy(alpha = if (muted) 0.32f else 1f)))
        SocialText(
            text = label,
            size = 12.sp,
            color = if (muted) Color.White.copy(alpha = 0.45f) else Color.White,
            weight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun MiniTogglePill(
    label: String,
    active: Boolean,
    activeColor: Color,
    baseColor: Color = Color.White.copy(alpha = 0.08f),
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) activeColor else baseColor)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        SocialText(label, 11.sp, color = Color.White, weight = if (active) FontWeight.SemiBold else FontWeight.Medium)
    }
}

// clean drag bar for audio stem level (-12 to +6 dB) with zero outline
@Composable
private fun CompactLevelBar(
    levelDb: Float,
    tint: Color,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    val fraction = ((levelDb + 12f) / 18f).coerceIn(0f, 1f)
    val dbLabel = if (levelDb > 0.25f) "+${levelDb.roundToInt()} dB" else "${levelDb.roundToInt()} dB"
    val curOnChange by rememberUpdatedState(onChange)

    fun updateAt(px: Float) {
        val f = (px / widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        curOnChange(((f * 18f) - 12f).coerceIn(-12f, 6f))
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        Box(
            Modifier
                .weight(1f)
                .height(26.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.09f))
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        updateAt(offset.x)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                        onHorizontalDrag = { change, _ ->
                            updateAt(change.position.x)
                            change.consume()
                        },
                    )
                },
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceAtLeast(0.06f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.55f)),
            )
            SocialText(
                text = dbLabel,
                size = 11.sp,
                color = Color.White,
                weight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = 10.dp),
            )
        }
    }
}

@Composable
private fun rememberRoomStageLabels(stage: StageSettings): androidx.compose.runtime.State<Map<Int, TextLayoutResult>> {
    val names = StageSource.entries.associateWith { stringResource(sourceName(it)) }
    val numbered = stringResource(R.string.stage_source_numbered)
    val measurer = rememberTextMeasurer()
    val keys by remember(stage.objects) { derivedStateOf { stage.objects.map { it.id to it.source } } }
    val style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp)
    return remember(keys, names, numbered) {
        derivedStateOf { labelsOf(keys, names, numbered).mapValues { (_, text) -> measurer.measure(text, style) } }
    }
}

private fun DrawScope.draw3dFxStage(
    view: StageView,
    marks: List<StageMark>,
    me: RoomPos?,
    listenerY: Float,
    members: List<RoomMember>,
    myId: String?,
    size: Int,
    selectedKey: Int,
    accentColor: Color,
) {
    // subtle tinted floor grid
    val grid = accentColor.copy(alpha = 0.085f)
    for (i in 0..4) {
        val t = -1f + i * 0.5f
        drawLine(grid, view.project(t, 0f, -1f).point, view.project(t, 0f, 1f).point, 1.dp.toPx())
        drawLine(grid, view.project(-1f, 0f, t).point, view.project(1f, 0f, t).point, 1.dp.toPx())
    }

    // wireframe room cube with depth-dimmed back edges
    val corners = Array(8) { i ->
        view.project(if (i and 1 == 0) -1f else 1f, if (i and 4 == 0) 0f else 1f, if (i and 2 == 0) -1f else 1f)
    }
    val farthest = corners.maxOf { it.depth }
    for ((a, b) in RoomEdges) {
        val back = corners[a].depth == farthest || corners[b].depth == farthest
        val alpha = if (back) 0.16f else 0.34f
        drawLine(Color.White.copy(alpha = alpha), corners[a].point, corners[b].point, 1.dp.toPx(), cap = StrokeCap.Round)
    }

    // dashed floor alignment guides for whichever sound source or listener is selected
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
    val pickedMark = marks.firstOrNull { it.key == selectedKey }
    if (pickedMark != null) {
        val guide = sourceColor(pickedMark.source).copy(alpha = 0.28f)
        drawLine(guide, view.project(-1f, 0f, pickedMark.z).point, view.project(1f, 0f, pickedMark.z).point, 1.dp.toPx(), pathEffect = dash)
        drawLine(guide, view.project(pickedMark.x, 0f, -1f).point, view.project(pickedMark.x, 0f, 1f).point, 1.dp.toPx(), pathEffect = dash)
    } else if (me != null) {
        val guide = Color.White.copy(alpha = 0.22f)
        drawLine(guide, view.project(-1f, 0f, me.z).point, view.project(1f, 0f, me.z).point, 1.dp.toPx(), pathEffect = dash)
        drawLine(guide, view.project(me.x, 0f, -1f).point, view.project(me.x, 0f, 1f).point, 1.dp.toPx(), pathEffect = dash)
    }

    // soft floor facing wedge for your listener
    if (me != null) {
        val base = Math.toRadians((me.yaw ?: 0f).toDouble())
        val reach = 0.60f
        val start = view.projectWorld(view.worldX(me.x), view.worldY(0f), view.worldZ(me.z)).point
        val path = Path().apply {
            moveTo(start.x, start.y)
            for (step in -4..4) {
                val angle = base + Math.toRadians(step * 6.5)
                val wx = view.worldX(me.x) + sin(angle).toFloat() * reach
                val wz = view.worldZ(me.z) + cos(angle).toFloat() * reach
                val pt = view.projectWorld(wx, view.worldY(0f), wz).point
                lineTo(pt.x, pt.y)
            }
            close()
        }
        drawPath(
            path,
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                center = start,
                radius = view.pixels(view.project(me.x, 0f, me.z), reach) + 1f,
            ),
        )
    }

    // floor shadows & stems for every listener in the room
    members.forEachIndexed { idx, member ->
        val pos = if (member.id == myId && me != null) me else member.resolvedPos(size, idx)
        val alpha = if (member.away) 0.32f else if (member.id == myId) 0.72f else 0.45f
        drawFloorStem(view, pos.x, listenerY, pos.z, Color.White, alpha)
    }

    // audio fx sources sorted far-to-near so nearer glowing stems sit cleanly in front
    val ordered = marks.sortedByDescending { view.project(it.x, it.y, it.z).depth }
    for (mark in ordered) {
        drawStageMark(view, mark, selected = mark.key == selectedKey)
    }
}

private fun DrawScope.drawFloorStem(view: StageView, x: Float, y: Float, z: Float, color: Color, alpha: Float) {
    val top = view.project(x, y, z)
    val floor = view.project(x, 0f, z)
    val rx = 7.dp.toPx() * floor.scale
    val ry = rx * (0.22f + 0.68f * view.floorSquash)
    drawOval(color.copy(alpha = 0.22f * alpha), Offset(floor.point.x - rx, floor.point.y - ry), Size(rx * 2, ry * 2))
    drawLine(
        color.copy(alpha = 0.34f * alpha),
        floor.point,
        top.point,
        1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
    )
}

private fun DrawScope.drawStageMark(view: StageView, mark: StageMark, selected: Boolean) {
    val color = sourceColor(mark.source)
    val alpha = if (mark.quiet) 0.34f else 1f
    val p = view.project(mark.x, mark.y, mark.z)
    drawFloorStem(view, mark.x, mark.y, mark.z, color, alpha)

    if (mark.spread > 0f) {
        val left = view.project((mark.x - mark.spread).coerceIn(-1f, 1f), mark.y, mark.z).point
        val right = view.project((mark.x + mark.spread).coerceIn(-1f, 1f), mark.y, mark.z).point
        drawLine(color.copy(alpha = 0.32f * alpha), left, right, 1.5.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color.copy(alpha = 0.55f * alpha), 2.5.dp.toPx() * p.scale, left)
        drawCircle(color.copy(alpha = 0.55f * alpha), 2.5.dp.toPx() * p.scale, right)
    }

    val base = 6.dp.toPx() * p.scale
    val r = base * (1f + 0.58f * mark.level) * (if (selected) 1.16f else 1f)
    val glow = r * (2.5f + 1.4f * mark.level + if (selected) 0.8f else 0f)
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = (if (selected) 0.56f else 0.40f) * alpha), Color.Transparent), center = p.point, radius = glow),
        radius = glow,
        center = p.point,
    )
    if (mark.source == StageSource.Sub) {
        drawRoundRect(color.copy(alpha = alpha), Offset(p.point.x - r, p.point.y - r), Size(r * 2, r * 2), CornerRadius(r * 0.4f))
    } else {
        drawCircle(color.copy(alpha = alpha), r, p.point)
    }
    drawCircle(Color.White.copy(alpha = 0.55f * alpha), r * 0.32f, p.point + Offset(-r * 0.3f, -r * 0.3f))
    if (mark.label != null) {
        drawText(
            mark.label,
            color = Color.White.copy(alpha = (if (selected) 0.96f else 0.80f) * alpha),
            topLeft = Offset(p.point.x - mark.label.size.width / 2f, p.point.y + r + 4.dp.toPx()),
        )
    }
}
