// EditHomeSheet.kt

package com.mochyy.mochymusic.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.HomeHiddenSectionsKey
import com.mochyy.mochymusic.constants.HomeSectionOrderKey
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.player.menu.MenuSurface
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.math.abs

private val RemoveRed = Color(0xFFD9383A)
private val AddGreen = Color(0xFF2E9E5B)

/** Opens the Home-exclusive sheet for reordering, removing (swipe or tap), and restoring Home categories. */
fun PopupSheetState.showEditHomeSheet() {
    var handle: PopupSheetHandle? = null
    handle = showWithHandle(
        fullBleed = true,
        surface = MenuSurface,
    ) {
        EditHomeSheetContent(handle = handle)
    }
}

@Composable
internal fun EditHomeSheetContent(
    handle: PopupSheetHandle? = null,
) {
    val haptic = LocalHapticFeedback.current
    val (orderRaw, setOrderRaw) = rememberPreference(HomeSectionOrderKey, "")
    val (hiddenRaw, setHiddenRaw) = rememberPreference(HomeHiddenSectionsKey, "")

    // Local synchronous backing lists so dragging mutates instantly without waiting on async DataStore round-trips (which caused jumps & flicker)
    val localVisible = remember {
        mutableStateListOf<HomeCategorySlot>().apply {
            val all = HomeCategorySlot.parseOrder(orderRaw)
            val hidden = HomeCategorySlot.parseHidden(hiddenRaw)
            addAll(all.filter { it !in hidden })
        }
    }
    val localHidden = remember {
        mutableStateListOf<HomeCategorySlot>().apply {
            val all = HomeCategorySlot.parseOrder(orderRaw)
            val hidden = HomeCategorySlot.parseHidden(hiddenRaw)
            addAll(all.filter { it in hidden })
        }
    }

    var hasPendingDrag by remember { mutableStateOf(false) }
    var expectedOrderRaw by remember { mutableStateOf<String?>(null) }
    var expectedHiddenRaw by remember { mutableStateOf<String?>(null) }
    var customizedLocally by remember { mutableStateOf(orderRaw.isNotBlank() || hiddenRaw.isNotBlank()) }

    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromKey = from.key as? String ?: return@rememberReorderableLazyListState
        val toKey = to.key as? String ?: return@rememberReorderableLazyListState
        val fromIdx = localVisible.indexOfFirst { it.key == fromKey }
        val toIdx = localVisible.indexOfFirst { it.key == toKey }
        if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return@rememberReorderableLazyListState
        localVisible.add(toIdx, localVisible.removeAt(fromIdx))
        hasPendingDrag = true
        customizedLocally = true
        haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    // Lock sheet drag-to-dismiss while reordering so vertical drags never fight the sheet
    LaunchedEffect(reorderState.isAnyItemDragging) {
        handle?.setLocked(reorderState.isAnyItemDragging)
        if (!reorderState.isAnyItemDragging && hasPendingDrag) {
            hasPendingDrag = false
            val encoded = HomeCategorySlot.encode(localVisible.toList() + localHidden.toList())
            expectedOrderRaw = encoded
            setOrderRaw(encoded)
        }
    }

    // Sync from DataStore only when idle and when the incoming value isn't a stale pre-commit snapshot
    LaunchedEffect(orderRaw, hiddenRaw, reorderState.isAnyItemDragging) {
        if (reorderState.isAnyItemDragging || hasPendingDrag) return@LaunchedEffect
        val orderStale = expectedOrderRaw != null && orderRaw != expectedOrderRaw
        val hiddenStale = expectedHiddenRaw != null && hiddenRaw != expectedHiddenRaw
        if (orderStale || hiddenStale) return@LaunchedEffect
        expectedOrderRaw = null
        expectedHiddenRaw = null
        val all = HomeCategorySlot.parseOrder(orderRaw)
        val hidden = HomeCategorySlot.parseHidden(hiddenRaw)
        val nextVisible = all.filter { it !in hidden }
        val nextHidden = all.filter { it in hidden }
        if (localVisible.toList() != nextVisible) {
            localVisible.clear()
            localVisible.addAll(nextVisible)
        }
        if (localHidden.toList() != nextHidden) {
            localHidden.clear()
            localHidden.addAll(nextHidden)
        }
        customizedLocally = orderRaw.isNotBlank() || hiddenRaw.isNotBlank()
    }

    fun removeSlot(slot: HomeCategorySlot) {
        if (localVisible.remove(slot)) {
            if (slot !in localHidden) localHidden.add(slot)
            val encodedHidden = HomeCategorySlot.encode(localHidden.toSet())
            expectedHiddenRaw = encodedHidden
            customizedLocally = true
            setHiddenRaw(encodedHidden)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun restoreSlot(slot: HomeCategorySlot) {
        if (localHidden.remove(slot)) {
            if (slot !in localVisible) localVisible.add(slot)
            val encodedHidden = HomeCategorySlot.encode(localHidden.toSet())
            expectedHiddenRaw = encodedHidden
            setHiddenRaw(encodedHidden)
            if (orderRaw.isNotBlank() || customizedLocally) {
                val encodedOrder = HomeCategorySlot.encode(localVisible.toList() + localHidden.toList())
                expectedOrderRaw = encodedOrder
                setOrderRaw(encodedOrder)
            }
            customizedLocally = encodedHidden.isNotBlank() || (expectedOrderRaw ?: orderRaw).isNotBlank()
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun resetAll() {
        localVisible.clear()
        localVisible.addAll(HomeCategorySlot.entries)
        localHidden.clear()
        expectedOrderRaw = ""
        expectedHiddenRaw = ""
        customizedLocally = false
        setOrderRaw("")
        setHiddenRaw("")
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    val isCustomized = customizedLocally || orderRaw.isNotBlank() || hiddenRaw.isNotBlank()
    val anyDragging = reorderState.isAnyItemDragging

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
            .padding(top = sheetHandleRoom() + 6.dp, bottom = 14.dp)
            .padding(horizontal = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.profiles_edit_home),
                    color = Color.White,
                    fontFamily = InterFontFamily,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.03).em,
                )
                Text(
                    text = stringResource(R.string.edit_home_subtitle),
                    color = Color.White.copy(alpha = 0.55f),
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            AnimatedVisibility(
                visible = isCustomized,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable(onClick = ::resetAll)
                        .padding(horizontal = 13.dp, vertical = 8.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.restore),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(R.string.edit_home_reset),
                        color = Color.White,
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp),
        ) {
            items(localVisible, key = { it.key }, contentType = { "active_category" }) { slot ->
                ReorderableItem(reorderState, key = slot.key) { isDragging ->
                    ActiveCategoryRow(
                        slot = slot,
                        isDragging = isDragging,
                        anyDragging = anyDragging,
                        onRemove = { removeSlot(slot) },
                        onPickUp = { haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) },
                        onDrop = { haptic.performHapticFeedback(HapticFeedbackType.GestureEnd) },
                    )
                }
            }

            if (localHidden.isNotEmpty()) {
                item(key = "hidden_header", contentType = "header") {
                    Text(
                        text = stringResource(R.string.edit_home_hidden),
                        color = Color.White.copy(alpha = 0.52f),
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp, start = 4.dp),
                    )
                }
                items(localHidden, key = { "hidden_${it.key}" }, contentType = { "hidden_category" }) { slot ->
                    HiddenCategoryRow(
                        slot = slot,
                        onAdd = { restoreSlot(slot) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.ActiveCategoryRow(
    slot: HomeCategorySlot,
    isDragging: Boolean,
    anyDragging: Boolean,
    onRemove: () -> Unit,
    onPickUp: () -> Unit,
    onDrop: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val offsetX = remember(slot.key) { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    var crossedThreshold by remember { mutableStateOf(false) }

    // Cancel any open horizontal swipe offset immediately if reordering starts
    LaunchedEffect(anyDragging) {
        if (anyDragging && offsetX.value != 0f) {
            crossedThreshold = false
            offsetX.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 500f))
        }
    }

    val lift by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "categoryLift",
    )
    val rowBg by animateColorAsState(
        targetValue = if (isDragging) lerp(MenuRowSurface, Color.White, 0.11f) else MenuRowSurface,
        animationSpec = tween(160),
        label = "categoryBg",
    )
    val removeThresholdPx = if (widthPx > 0f) widthPx * 0.34f else with(density) { 112.dp.toPx() }
    val rowShape = RoundedCornerShape(18.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 10f else 0f)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .graphicsLayer {
                scaleX = 1f + 0.022f * lift
                scaleY = 1f + 0.022f * lift
                shadowElevation = if (lift > 0.01f) 14.dp.toPx() * lift else 0f
                shape = rowShape
                clip = true
            },
    ) {
        // Red swipe-to-remove background revealed when dragging left
        val revealProgress = (abs(offsetX.value) / removeThresholdPx).coerceIn(0f, 1f)
        if (offsetX.value < -1f) {
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .matchParentSize()
                    .background(RemoveRed.copy(alpha = 0.25f + 0.75f * revealProgress))
                    .padding(end = 20.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.delete),
                    contentDescription = stringResource(R.string.edit_home_remove_cd),
                    tint = Color.White,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            val s = 0.75f + 0.35f * revealProgress
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        }

        val draggableState = rememberDraggableState { delta ->
            if (anyDragging) return@rememberDraggableState
            val next = (offsetX.value + delta).coerceIn(-(widthPx.coerceAtLeast(300f)), 0f)
            scope.launch { offsetX.snapTo(next) }
            val nowCrossed = abs(next) >= removeThresholdPx
            if (nowCrossed != crossedThreshold) {
                crossedThreshold = nowCrossed
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX.value }
                .clip(rowShape)
                .background(rowBg)
                .draggable(
                    state = draggableState,
                    orientation = Orientation.Horizontal,
                    enabled = !anyDragging,
                    onDragStopped = { velocity ->
                        val shouldRemove = abs(offsetX.value) >= removeThresholdPx || velocity < -1400f
                        crossedThreshold = false
                        if (shouldRemove) {
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = -(widthPx.coerceAtLeast(360f)),
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                                )
                                onRemove()
                            }
                        } else {
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
                                )
                            }
                        }
                    },
                )
                .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        ) {
            // Left icon + title carry long-press reorder so they never double-register with the right drag handle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .longPressDraggableHandle(onDragStarted = { onPickUp() }, onDragStopped = { onDrop() }),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f)),
                ) {
                    Icon(
                        painter = painterResource(slot.iconRes),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(slot.titleRes),
                    color = Color.White,
                    fontFamily = InterFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(enabled = !anyDragging, onClick = onRemove),
            ) {
                Icon(
                    painter = painterResource(R.drawable.remove),
                    contentDescription = stringResource(R.string.edit_home_remove_cd),
                    tint = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .draggableHandle(onDragStarted = { onPickUp() }, onDragStopped = { onDrop() }),
            ) {
                Icon(
                    painter = painterResource(R.drawable.queue_drag_handle),
                    contentDescription = stringResource(R.string.edit_home_reorder_cd),
                    tint = Color.White.copy(alpha = if (isDragging) 0.95f else 0.5f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun HiddenCategoryRow(
    slot: HomeCategorySlot,
    onAdd: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val offsetX = remember(slot.key) { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    var crossedThreshold by remember { mutableStateOf(false) }

    val addThresholdPx = if (widthPx > 0f) widthPx * 0.32f else with(density) { 104.dp.toPx() }
    val rowShape = RoundedCornerShape(18.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { widthPx = it.width.toFloat() }
            .clip(rowShape),
    ) {
        val revealProgress = (offsetX.value / addThresholdPx).coerceIn(0f, 1f)
        if (offsetX.value > 1f) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .matchParentSize()
                    .background(AddGreen.copy(alpha = 0.25f + 0.75f * revealProgress))
                    .padding(start = 20.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.add),
                    contentDescription = stringResource(R.string.edit_home_add_cd),
                    tint = Color.White,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            val s = 0.75f + 0.35f * revealProgress
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        }

        val draggableState = rememberDraggableState { delta ->
            val next = (offsetX.value + delta).coerceIn(0f, widthPx.coerceAtLeast(300f))
            scope.launch { offsetX.snapTo(next) }
            val nowCrossed = next >= addThresholdPx
            if (nowCrossed != crossedThreshold) {
                crossedThreshold = nowCrossed
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX.value }
                .clip(rowShape)
                .background(MenuRowSurface.copy(alpha = 0.65f))
                .draggable(
                    state = draggableState,
                    orientation = Orientation.Horizontal,
                    onDragStopped = { velocity ->
                        val shouldAdd = offsetX.value >= addThresholdPx || velocity > 1400f
                        crossedThreshold = false
                        if (shouldAdd) {
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = widthPx.coerceAtLeast(360f),
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                                )
                                onAdd()
                            }
                        } else {
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
                                )
                            }
                        }
                    },
                )
                .clickable(onClick = onAdd)
                .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.06f)),
            ) {
                Icon(
                    painter = painterResource(slot.iconRes),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(slot.titleRes),
                color = Color.White.copy(alpha = 0.65f),
                fontFamily = InterFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                Icon(
                    painter = painterResource(R.drawable.add),
                    contentDescription = stringResource(R.string.edit_home_add_cd),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
