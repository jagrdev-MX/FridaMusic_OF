// functional ASCII queue tree for retro/CRT look themes: collapsible HISTORY / NOW_PLAYING / UP_NEXT branches, tap to play, reorder up/down, remove, shuffle & repeat

package com.mochyy.mochymusic.ui.player

import com.mochyy.mochymusic.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.ui.player.models.QueueItemData
import com.mochyy.mochymusic.ui.theme.LookFont
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.component.damageBoundary
import com.mochyy.mochymusic.ui.utils.OwnScope
import com.mochyy.mochymusic.ui.utils.stableStatusBarsPadding
import com.mochyy.mochymusic.utils.makeTimeString
import kotlinx.coroutines.delay

@Composable
internal fun TreeQueueScreen(
    onClose: () -> Unit,
    contentBottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val queue by playerConnection.queueSnapshot.collectAsState()
    val transport by playerConnection.uiState.transportState.collectAsState()

    val cfg = LookTheme.queueConfig
    val bg = LookTheme.background ?: androidx.compose.material3.MaterialTheme.colorScheme.background
    val ink = LookTheme.ink ?: androidx.compose.material3.MaterialTheme.colorScheme.onBackground
    val muted = LookTheme.muted ?: ink.copy(alpha = 0.45f)
    val accent = LookTheme.accent ?: ink
    val line = LookTheme.line ?: ink
    val outlineWidth = LookTheme.outline.coerceAtLeast(1.dp)
    val mono = LookFont.family ?: FontFamily.Monospace

    var historyOpen by remember { mutableStateOf(false) }
    var upNextOpen by remember { mutableStateOf(true) }
    // paused in background and kept as a state object so blinking only recomposes the active row
    val cursorOnState = remember { mutableStateOf(true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(520L)
                cursorOnState.value = !cursorOnState.value
            }
        }
    }

    val items = queue.items
    val currentIdx = queue.currentIndex.coerceIn(-1, items.lastIndex)
    val history = if (currentIdx > 0) items.subList(0, currentIdx) else emptyList()
    val current = items.getOrNull(currentIdx)
    val upNext = if (currentIdx + 1 in items.indices) items.subList(currentIdx + 1, items.size) else emptyList()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .stableStatusBarsPadding()
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = contentBottomInset.coerceAtLeast(12.dp)),
    ) {
        // header frame
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(outlineWidth, line)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "${cfg.header} [${items.size}]",
                    color = accent,
                    fontFamily = mono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                TerminalActionChip(
                    if (transport.shuffleModeEnabled) "[SHF:ON]" else "[SHF]",
                    if (transport.shuffleModeEnabled) accent else muted,
                    line,
                    outlineWidth,
                    mono,
                ) { playerConnection.toggleShuffle() }
                val repLabel = when (transport.repeatMode) {
                    Player.REPEAT_MODE_ONE -> "[REP:1]"
                    Player.REPEAT_MODE_ALL -> "[REP:A]"
                    else -> "[REP]"
                }
                TerminalActionChip(
                    repLabel,
                    if (transport.repeatMode != Player.REPEAT_MODE_OFF) accent else muted,
                    line,
                    outlineWidth,
                    mono,
                ) { playerConnection.toggleRepeat() }
                TerminalActionChip("[ESC]", accent, line, outlineWidth, mono, onClose)
            }
            if (!queue.title.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.frida_tree_root, queue.title),
                    color = muted,
                    fontFamily = mono,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // tree viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .border(outlineWidth, line),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // HISTORY branch
                if (history.isNotEmpty()) {
                    item(key = "branch_history") {
                        TreeBranchHeader(
                            connector = "├─ ",
                            label = "${stringResource(R.string.history)} [${history.size}]",
                            expanded = historyOpen,
                            color = muted,
                            fontFamily = mono,
                            onClick = { if (cfg.collapsible) historyOpen = !historyOpen },
                        )
                    }
                    if (historyOpen) {
                        itemsIndexed(history, key = { _, it -> "h_${it.uid}" }) { i, item ->
                            val isLast = i == history.lastIndex
                            TreeTrackRow(
                                prefix = if (isLast) "│  └─ " else "│  ├─ ",
                                item = item,
                                active = false,
                                cursorOn = false,
                                canMoveUp = false,
                                canMoveDown = false,
                                canRemove = cfg.remove,
                                ink = muted,
                                muted = muted,
                                accent = accent,
                                bg = bg,
                                line = line,
                                outlineWidth = outlineWidth,
                                fontFamily = mono,
                                onPlay = { playerConnection.playQueueItem(item.uid) },
                                onMoveUp = {},
                                onMoveDown = {},
                                onRemove = { playerConnection.removeQueueItems(listOf(item.uid)) },
                            )
                        }
                    }
                }

                // NOW PLAYING branch
                item(key = "branch_now") {
                    val hasUpNext = upNext.isNotEmpty()
                    TreeBranchHeader(
                        connector = if (hasUpNext) "├─ " else "└─ ",
                        label = stringResource(R.string.now_playing),
                        expanded = true,
                        color = accent,
                        fontFamily = mono,
                        onClick = {},
                    )
                }
                if (current != null) {
                    item(key = "now_${current.uid}") {
                        val pipe = if (upNext.isNotEmpty()) "│  └─ " else "   └─ "
                        OwnScope {
                            Box(Modifier.damageBoundary()) {
                                TreeTrackRow(
                                    prefix = pipe,
                                    item = current,
                                    active = true,
                                    cursorOn = cursorOnState.value,
                                    canMoveUp = false,
                                    canMoveDown = false,
                                    canRemove = false,
                                    ink = ink,
                                    muted = muted,
                                    accent = accent,
                                    bg = bg,
                                    line = line,
                                    outlineWidth = outlineWidth,
                                    fontFamily = mono,
                                    onPlay = {},
                                    onMoveUp = {},
                                    onMoveDown = {},
                                    onRemove = {},
                                )
                            }
                        }
                    }
                }

                // UP NEXT branch
                item(key = "branch_upnext") {
                    TreeBranchHeader(
                        connector = "└─ ",
                        label = "${stringResource(R.string.remote_up_next)} [${upNext.size}]",
                        expanded = upNextOpen,
                        color = ink,
                        fontFamily = mono,
                        onClick = { if (cfg.collapsible) upNextOpen = !upNextOpen },
                    )
                }
                if (upNextOpen) {
                    if (upNext.isEmpty()) {
                        item(key = "empty_upnext") {
                            Text(
                                text = stringResource(R.string.frida_tree_empty),
                                color = muted,
                                fontFamily = mono,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    } else {
                        itemsIndexed(upNext, key = { _, it -> "u_${it.uid}" }) { i, item ->
                            val isLast = i == upNext.lastIndex
                            val branch = if (isLast) "   └─ " else "   ├─ "
                            TreeTrackRow(
                                prefix = "$branch${String.format("%02d ", i + 1)}",
                                item = item,
                                active = false,
                                cursorOn = false,
                                canMoveUp = cfg.reorder && i > 0,
                                canMoveDown = cfg.reorder && i < upNext.lastIndex,
                                canRemove = cfg.remove,
                                ink = ink,
                                muted = muted,
                                accent = accent,
                                bg = bg,
                                line = line,
                                outlineWidth = outlineWidth,
                                fontFamily = mono,
                                onPlay = { playerConnection.playQueueItem(item.uid) },
                                onMoveUp = {
                                    // move before upNext[i - 1], i.e. after upNext[i - 2] or after current
                                    val afterUid = if (i >= 2) upNext[i - 2].uid else current?.uid
                                    if (afterUid != null) playerConnection.moveQueueItem(item.uid, afterUid)
                                },
                                onMoveDown = {
                                    val afterUid = upNext.getOrNull(i + 1)?.uid
                                    if (afterUid != null) playerConnection.moveQueueItem(item.uid, afterUid)
                                },
                                onRemove = { playerConnection.removeQueueItems(listOf(item.uid)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TreeBranchHeader(
    connector: String,
    label: String,
    expanded: Boolean,
    color: Color,
    fontFamily: FontFamily,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = "$connector[${if (expanded) "-" else "+"}] $label/",
            color = color,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun TreeTrackRow(
    prefix: String,
    item: QueueItemData,
    active: Boolean,
    cursorOn: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canRemove: Boolean,
    ink: Color,
    muted: Color,
    accent: Color,
    bg: Color,
    line: Color,
    outlineWidth: Dp,
    fontFamily: FontFamily,
    onPlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(if (active) accent else Color.Transparent)
            .clickable(enabled = !active, onClick = onPlay)
            .padding(horizontal = 4.dp, vertical = 5.dp),
    ) {
        Text(
            text = prefix,
            color = if (active) bg else muted,
            fontFamily = fontFamily,
            fontSize = 12.sp,
        )
        Column(modifier = Modifier.weight(1f)) {
            val tag = if (active) "[*] " else ""
            val cursor = if (active && cursorOn) " █" else ""
            Text(
                text = "$tag${item.title}$cursor",
                color = if (active) bg else ink,
                fontFamily = fontFamily,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.artist.isNotBlank()) {
                val dur = if (item.duration > 0L) " [${makeTimeString(item.duration)}]" else ""
                Text(
                    text = "${item.artist}$dur",
                    color = if (active) bg.copy(alpha = 0.8f) else muted,
                    fontFamily = fontFamily,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (canMoveUp) {
            TerminalActionChip("^", ink, line, outlineWidth, fontFamily, onMoveUp)
        }
        if (canMoveDown) {
            TerminalActionChip("v", ink, line, outlineWidth, fontFamily, onMoveDown)
        }
        if (canRemove) {
            TerminalActionChip("x", muted, line, outlineWidth, fontFamily, onRemove)
        }
    }
}
