package com.mochyy.mochymusic.ui.screens.audiolab

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.FullHapticsKey
import com.mochyy.mochymusic.module.jiosaavn.JioSaavnModule
import com.mochyy.mochymusic.module.monochrome.MonochromeModule
import com.mochyy.mochymusic.modules.SourceModules
import com.mochyy.mochymusic.ui.component.rememberInteractionHaptic
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The upstream board's numbered cards and gestures, backed by FridaMusic's existing source order. */
@Composable
fun ProviderOrder(
    order: List<String>,
    name: (String) -> String,
    logo: (String) -> Int?,
    usable: (String) -> Boolean,
    onReorder: (List<String>) -> Unit,
    status: (String) -> String? = { null },
    qualityLabel: (String) -> String? = { null },
    onTap: (String) -> Unit = {},
    onSettings: (String) -> Unit = {},
    onRemove: (String) -> Unit = {},
    onEmpty: () -> Unit = {},
) {
    val nativeHaptic = LocalHapticFeedback.current
    val interactionHaptic = rememberInteractionHaptic()
    val (customHaptics) = rememberPreference(FullHapticsKey, true)
    val feedback: (HapticFeedbackType) -> Unit = { cue ->
        if (customHaptics) interactionHaptic() else nativeHaptic.performHapticFeedback(cue)
    }
    val density = LocalDensity.current
    val badge = 26.dp
    val badgeRow = 36.dp
    val cardHeight = 84.dp + 18.dp * (density.fontScale - 1f).coerceAtLeast(0f)
    val gap = 14.dp
    val slotHeight = badgeRow + cardHeight + gap
    val slotPx = with(density) { slotHeight.toPx() }
    var items by remember { mutableStateOf(order) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var before by remember { mutableStateOf<List<String>?>(null) }
    var dragOffset by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val currentItems by rememberUpdatedState(items)
    val currentOnReorder by rememberUpdatedState(onReorder)
    LaunchedEffect(order) { if (dragging == null) items = order }

    fun endDrag() {
        val previous = before
        dragging = null
        before = null
        dragOffset = 0f
        val now = currentItems
        if (previous != null && previous != now) currentOnReorder(now)
    }

    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
        .background(Color(0xFF111113)).padding(16.dp)) {
        val height = slotHeight * items.size - gap
        Box(Modifier.fillMaxWidth().height(height.coerceAtLeast(104.dp)).drawBehind {
            val step = 18.dp.toPx()
            var x = step / 2f
            while (x < size.width) {
                var y = step / 2f
                while (y < size.height) {
                    drawCircle(Color.White.copy(alpha = 0.065f), 1.dp.toPx(), Offset(x, y))
                    y += step
                }
                x += step
            }
            if (items.size > 1) drawLine(Color.White.copy(alpha = 0.14f),
                Offset(badge.toPx() / 2, badge.toPx() / 2),
                Offset(badge.toPx() / 2, (items.size - 1) * slotPx + badgeRow.toPx() + 10.dp.toPx()),
                1.8.dp.toPx(), cap = StrokeCap.Round)
        }) {
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize().clickable(onClick = onEmpty), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.aq_add_provider), color = Color.White.copy(alpha = 0.54f))
                }
            }
            items.indices.forEach { index ->
                Box(Modifier.offset { IntOffset(0, (index * slotPx).roundToInt()) }
                    .size(badge).clip(CircleShape).background(Color(0xFF28282C)),
                    contentAlignment = Alignment.Center) {
                    Text("${index + 1}", fontFamily = InterFontFamily, fontWeight = FontWeight.Bold,
                        fontSize = 12.sp, color = Color.White)
                }
            }
            items.forEachIndexed { index, id -> key(id) {
                val held = dragging == id
                val targetY = index * slotPx + with(density) { badgeRow.toPx() }
                val y = remember { Animatable(targetY) }
                val lastY = remember { floatArrayOf(targetY) }
                LaunchedEffect(held, targetY) {
                    if (!held) {
                        y.snapTo(lastY[0])
                        y.animateTo(targetY, spring(dampingRatio = 0.82f, stiffness = 520f))
                    }
                }
                val lift by animateFloatAsState(if (held) 1f else 0f,
                    spring(dampingRatio = 0.72f, stiffness = 560f), label = "providerLift")
                ProviderCard(id, name(id), logo(id), usable(id), status(id), qualityLabel(id),
                    cardHeight, lift, dragging == null, feedback,
                    onTap = { onTap(id) }, onSettings = { onSettings(id) }, onRemove = { onRemove(id) },
                    modifier = Modifier.zIndex(if (held) 2f else 1f)
                        .offset {
                            if (held) lastY[0] = targetY + dragOffset
                            IntOffset(0, (if (held) lastY[0] else y.value).roundToInt())
                        }
                        .pointerInput(id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    if (currentItems.size > 1) {
                                        dragging = id
                                        before = currentItems
                                        dragOffset = 0f
                                        feedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDrag = { change, delta ->
                                    if (dragging == id) {
                                        change.consume()
                                        dragOffset += delta.y
                                        val from = currentItems.indexOf(id)
                                        val to = (from + (dragOffset / slotPx).roundToInt()).coerceIn(0, currentItems.lastIndex)
                                        if (to != from) {
                                            items = currentItems.toMutableList().apply { add(to, removeAt(from)) }
                                            dragOffset -= (to - from) * slotPx
                                            feedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                },
                                onDragEnd = ::endDrag,
                                onDragCancel = ::endDrag,
                            )
                        },
                )
            } }
        }
    }
}

@Composable
private fun ProviderCard(
    id: String, name: String, logo: Int?, usable: Boolean, status: String?, quality: String?,
    height: androidx.compose.ui.unit.Dp, lift: Float, swipeEnabled: Boolean,
    feedback: (HapticFeedbackType) -> Unit,
    onTap: () -> Unit, onSettings: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val threshold = with(density) { 88.dp.toPx() }
    val maxSwipe = with(density) { 140.dp.toPx() }
    val swipe = remember(id) { Animatable(0f) }
    var armed by remember(id) { mutableStateOf(false) }
    LaunchedEffect(swipeEnabled) {
        if (!swipeEnabled && swipe.value != 0f) { swipe.snapTo(0f); armed = false }
    }
    val tags = when (id) {
        MonochromeModule.Id -> listOf("FLAC", "LOSSLESS")
        JioSaavnModule.Id -> listOf("AAC", "${quality?.filter(Char::isDigit)?.takeIf { it.isNotBlank() } ?: "320"} KBPS")
        SourceModules.YouTubeId -> when (quality?.uppercase()) {
            "MEDIUM" -> listOf("AAC", "128 KBPS")
            "LOW" -> listOf("OPUS", "64 KBPS")
            else -> listOf("OPUS", "160 KBPS")
        }
        else -> quality?.takeIf { it.isNotBlank() }?.uppercase()?.split(' ')?.take(2) ?: listOf("AUDIO")
    }
    Box(modifier.fillMaxWidth().height(height).graphicsLayer {
        scaleX = 1f + lift * 0.025f; scaleY = 1f + lift * 0.025f
        shadowElevation = 22f * lift; shape = RoundedCornerShape(22.dp); clip = true
    }.draggable(enabled = swipeEnabled, orientation = Orientation.Horizontal,
        state = rememberDraggableState { delta ->
            val next = (swipe.value + delta).coerceIn(-maxSwipe, 0f)
            scope.launch { swipe.snapTo(next) }
            val thresholdReached = abs(next) >= threshold
            if (thresholdReached != armed) {
                armed = thresholdReached
                if (armed) feedback(HapticFeedbackType.TextHandleMove)
            }
        }, onDragStopped = {
            if (abs(swipe.value) >= threshold) {
                feedback(HapticFeedbackType.LongPress)
                onRemove()
            } else scope.launch { swipe.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 500f)) }
            armed = false
        })) {
        if (swipe.value < -1f) {
            Row(Modifier.fillMaxSize().background(Color(0xFF3E181B)).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.delete), stringResource(R.string.aq_remove_from_order),
                    tint = Color(0xFFFF6961), modifier = Modifier.size(20.dp))
            }
        }
        Row(Modifier.fillMaxSize().offset { IntOffset(swipe.value.roundToInt(), 0) }
            .clip(RoundedCornerShape(22.dp)).background(if (lift > 0.2f) Color(0xFF27272B) else Color(0xFF1D1D20))
            .clickable(onClick = onTap).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.graphicsLayer { alpha = if (usable) 1f else 0.48f }) {
                ProviderLogo(logo, 50, name)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).graphicsLayer { alpha = if (usable) 1f else 0.58f }) {
                Text(name, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp,
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (if (usable) tags else listOf(status ?: "OFF")).take(2).forEach { tag ->
                        Box(Modifier.border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)) {
                            Text(tag, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold,
                                fontSize = 9.sp, color = Color.White.copy(alpha = 0.64f), maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(40.dp).clip(CircleShape).clickable {
                feedback(HapticFeedbackType.TextHandleMove); onSettings()
            }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.settings), stringResource(R.string.aq_module_settings, name),
                    tint = Color.White.copy(alpha = 0.68f), modifier = Modifier.size(22.dp))
            }
        }
    }
}
