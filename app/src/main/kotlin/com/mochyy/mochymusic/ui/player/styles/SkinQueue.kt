// a module player's live queue snapshot and custom upcoming-songs block, collected once and read only by the blocks that care (docs/wiki, blocks & player info)

package com.mochyy.mochymusic.ui.player.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.skin.QueueTap
import com.mochyy.mochymusic.modules.skin.SkinBlock
import com.mochyy.mochymusic.ui.player.models.QueueItemData
import com.mochyy.mochymusic.ui.player.models.QueueState
import com.mochyy.mochymusic.utils.makeTimeString

/** the queue snapshot held as snapshot state, so queue edits only redraw the blocks that read it */
@Stable
internal class SkinQueue(initial: QueueState = QueueState()) {
    var state by mutableStateOf(initial)
        internal set

    /** a song relative to the one playing now: 1 is next, -1 is previous */
    fun itemAt(offset: Int): QueueItemData? = state.items.getOrNull(state.currentIndex + offset)

    val hasNext: Boolean get() = state.currentIndex >= 0 && state.currentIndex + 1 < state.items.size

    val hasPrev: Boolean get() = state.currentIndex > 0 && state.currentIndex < state.items.size
}

/** null when nothing in the layout reads the queue, so plain players never listen to queue changes */
@Composable
internal fun rememberSkinQueue(needed: Boolean, preview: Boolean): SkinQueue? {
    if (!needed) return null
    if (preview) {
        val nowPlaying = stringResource(R.string.now_playing)
        val brandName = stringResource(R.string.frida_brand_name)
        return remember(nowPlaying, brandName) {
            SkinQueue(PreviewQueue.copy(items = PreviewQueue.items.mapIndexed { index, item ->
                if (index == 0) item.copy(title = nowPlaying, artist = brandName) else item
            }))
        }
    }
    val connection = LocalPlayerConnection.current
    val queue = remember(connection) { SkinQueue(connection?.queueSnapshot?.value ?: QueueState()) }
    LaunchedEffect(connection) {
        connection?.queueSnapshot?.collect { queue.state = it }
    }
    return queue
}

/** upcoming songs (or interactive ASCII tree) straight inside a module player or queuePage */
@Composable
internal fun SkinQueueList(block: SkinBlock.QueueList, context: SkinContext, modifier: Modifier) {
    val state = context.queue?.state ?: QueueState()
    val titleColor = context.color(block.text.color)
    val artistColor = context.color(block.artistColor)
    val connection = LocalPlayerConnection.current
    val interactive = LocalStyleInteractive.current
    val treeMode = block.tree || com.mochyy.mochymusic.ui.theme.LookTheme.treeQueue

    if (treeMode && (block.showCurrent || block.showHistory || block.reorder || block.remove)) {
        SkinQueueTree(
            state = state,
            block = block,
            titleColor = titleColor,
            artistColor = artistColor,
            accentColor = com.mochyy.mochymusic.ui.theme.LookTheme.accent ?: titleColor,
            lineColor = com.mochyy.mochymusic.ui.theme.LookTheme.line ?: artistColor,
            bgColor = com.mochyy.mochymusic.ui.theme.LookTheme.background ?: androidx.compose.ui.graphics.Color.Black,
            preview = context.preview,
            interactive = interactive,
            onPlay = { uid -> connection?.playQueueItem(uid) },
            onMove = { uid, afterUid -> connection?.moveQueueItem(uid, afterUid) },
            onRemove = { uid -> connection?.removeQueueItems(listOf(uid)) },
            modifier = modifier,
        )
        return
    }

    val start = (state.currentIndex + 1).coerceAtLeast(0)
    val upcoming = if (start < state.items.size) state.items.subList(start, (start + block.limit).coerceAtMost(state.items.size)) else emptyList()
    if (upcoming.isEmpty()) {
        val note = block.empty ?: stringResource(R.string.skin_bar_nothing_next)
        if (note.isNotEmpty()) {
            Text(
                text = if (block.text.upper) note.uppercase() else note,
                color = artistColor,
                fontSize = block.text.size,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = modifier.fillMaxWidth(),
            )
        }
        return
    }
    val scroll = if (block.height != null && !context.preview) rememberScrollState() else null
    Column(
        verticalArrangement = Arrangement.spacedBy(block.gap),
        modifier = modifier
            .fillMaxWidth()
            .then(block.height?.let { Modifier.height(it) } ?: Modifier)
            .then(if (scroll != null) Modifier.verticalScroll(scroll) else Modifier),
    ) {
        upcoming.forEachIndexed { i, item ->
            val onTap: (() -> Unit)? = when (block.tap) {
                QueueTap.Play -> {
                    { if (!context.preview && interactive()) connection?.playQueueItem(item.uid) }
                }
                QueueTap.Queue -> {
                    { if (!context.preview && interactive()) context.actions.onQueue?.invoke() }
                }
                QueueTap.None -> null
            }
            QueueRow(
                item = item,
                index = i + 1,
                isLast = i == upcoming.lastIndex,
                block = block,
                titleColor = titleColor,
                artistColor = artistColor,
                chipColor = context.tones.chip,
                onTap = onTap,
            )
        }
    }
}

@Composable
private fun QueueRow(
    item: QueueItemData,
    index: Int,
    isLast: Boolean,
    block: SkinBlock.QueueList,
    titleColor: androidx.compose.ui.graphics.Color,
    artistColor: androidx.compose.ui.graphics.Color,
    chipColor: androidx.compose.ui.graphics.Color,
    onTap: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(block.corner)
    val treeMode = block.tree || com.mochyy.mochymusic.ui.theme.LookTheme.treeQueue
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (onTap != null) Modifier.clickable(onClick = onTap) else Modifier),
    ) {
        if (treeMode) {
            Text(
                text = if (isLast) "└─ " else "├─ ",
                color = artistColor,
                fontSize = block.text.size * 0.85f,
                maxLines = 1,
            )
        }
        if (block.numbers) {
            Text(
                text = index.toString(),
                color = artistColor,
                fontSize = block.text.size * 0.85f,
                maxLines = 1,
                modifier = Modifier.width(22.dp),
            )
        }
        if (block.covers) {
            if (item.artworkUri != null) {
                AsyncImage(
                    model = item.artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(block.coverSize).clip(shape),
                )
            } else {
                Box(Modifier.size(block.coverSize).clip(shape).background(chipColor))
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = if (block.text.upper) item.title.uppercase() else item.title,
                color = titleColor,
                fontSize = block.text.size,
                fontWeight = block.text.weight,
                maxLines = block.text.lines,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.artist.isNotBlank()) {
                Text(
                    text = if (block.text.upper) item.artist.uppercase() else item.artist,
                    color = artistColor,
                    fontSize = block.text.size * 0.85f,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (block.times && item.duration > 0L) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = makeTimeString(item.duration),
                color = artistColor,
                fontSize = block.text.size * 0.85f,
                maxLines = 1,
            )
        }
    }
}

// interactive functional ASCII queue tree for module players and queuePages
@Composable
private fun SkinQueueTree(
    state: QueueState,
    block: SkinBlock.QueueList,
    titleColor: androidx.compose.ui.graphics.Color,
    artistColor: androidx.compose.ui.graphics.Color,
    accentColor: androidx.compose.ui.graphics.Color,
    lineColor: androidx.compose.ui.graphics.Color,
    bgColor: androidx.compose.ui.graphics.Color,
    preview: Boolean,
    interactive: () -> Boolean,
    onPlay: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    modifier: Modifier,
) {
    var historyOpen by remember { mutableStateOf(false) }
    var upNextOpen by remember { mutableStateOf(true) }
    val items = state.items
    val currentIdx = state.currentIndex.coerceIn(-1, items.lastIndex)
    val history = if (block.showHistory && currentIdx > 0) items.subList(0, currentIdx) else emptyList()
    val current = if (block.showCurrent) items.getOrNull(currentIdx) else null
    val rawUpNext = if (currentIdx + 1 in items.indices) items.subList(currentIdx + 1, items.size) else emptyList()
    val upNext = rawUpNext.take(block.limit)
    val textSize = block.text.size

    if (!preview && block.height != null) {
        // bounded queue trees recycle rows lazily so big queues never compose every item up front
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(block.gap),
            modifier = modifier.fillMaxWidth().height(block.height),
        ) {
            if (history.isNotEmpty()) {
                item(key = "branch_history", contentType = "branch") {
                    Text(
                        text = "├─ [${if (historyOpen) "-" else "+"}] ${stringResource(R.string.history)} [${history.size}]/",
                        color = artistColor,
                        fontSize = textSize * 0.9f,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = block.collapsible) { historyOpen = !historyOpen }
                            .padding(vertical = 2.dp),
                    )
                }
                if (historyOpen) {
                    itemsIndexed(history, key = { _, item -> "h_${item.uid}" }, contentType = { _, _ -> "row" }) { i, item ->
                        val prefix = if (i == history.lastIndex) "│  └─ " else "│  ├─ "
                        SkinTreeTrackRow(
                            prefix = prefix,
                            item = item,
                            active = false,
                            block = block,
                            titleColor = artistColor,
                            artistColor = artistColor,
                            accentColor = accentColor,
                            lineColor = lineColor,
                            bgColor = bgColor,
                            canMoveUp = false,
                            canMoveDown = false,
                            canRemove = block.remove,
                            onPlay = { if (interactive()) onPlay(item.uid) },
                            onMoveUp = {},
                            onMoveDown = {},
                            onRemove = { if (interactive()) onRemove(item.uid) },
                        )
                    }
                }
            }
            if (current != null) {
                item(key = "branch_now", contentType = "branch") {
                    Text(
                        text = "${if (upNext.isNotEmpty()) "├─" else "└─"} [*] ${stringResource(R.string.now_playing)}/",
                        color = accentColor,
                        fontSize = textSize * 0.9f,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    )
                }
                item(key = "now_${current.uid}", contentType = "row") {
                    SkinTreeTrackRow(
                        prefix = if (upNext.isNotEmpty()) "│  └─ " else "   └─ ",
                        item = current,
                        active = true,
                        block = block,
                        titleColor = titleColor,
                        artistColor = artistColor,
                        accentColor = accentColor,
                        lineColor = lineColor,
                        bgColor = bgColor,
                        canMoveUp = false,
                        canMoveDown = false,
                        canRemove = false,
                        onPlay = {},
                        onMoveUp = {},
                        onMoveDown = {},
                        onRemove = {},
                    )
                }
            }
            item(key = "branch_upnext", contentType = "branch") {
                Text(
                    text = "└─ [${if (upNextOpen) "-" else "+"}] ${stringResource(R.string.remote_up_next)} [${upNext.size}]/",
                    color = titleColor,
                    fontSize = textSize * 0.9f,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = block.collapsible) { upNextOpen = !upNextOpen }
                        .padding(vertical = 2.dp),
                )
            }
            if (upNextOpen) {
                if (upNext.isEmpty()) {
                    item(key = "empty_upnext", contentType = "empty") {
                        val note = block.empty ?: "(EMPTY)"
                        Text("   └─ $note", color = artistColor, fontSize = textSize * 0.88f)
                    }
                } else {
                    itemsIndexed(upNext, key = { _, item -> "u_${item.uid}" }, contentType = { _, _ -> "row" }) { i, item ->
                        val branch = if (i == upNext.lastIndex) "   └─ " else "   ├─ "
                        val num = if (block.numbers) "${String.format("%02d", i + 1)} " else ""
                        SkinTreeTrackRow(
                            prefix = "$branch$num",
                            item = item,
                            active = false,
                            block = block,
                            titleColor = titleColor,
                            artistColor = artistColor,
                            accentColor = accentColor,
                            lineColor = lineColor,
                            bgColor = bgColor,
                            canMoveUp = block.reorder && i > 0,
                            canMoveDown = block.reorder && i < upNext.lastIndex,
                            canRemove = block.remove,
                            onPlay = { if (interactive()) onPlay(item.uid) },
                            onMoveUp = {
                                if (interactive()) {
                                    val afterUid = if (i >= 2) upNext[i - 2].uid else state.items.getOrNull(currentIdx)?.uid
                                    if (afterUid != null) onMove(item.uid, afterUid)
                                }
                            },
                            onMoveDown = {
                                if (interactive()) {
                                    val afterUid = upNext.getOrNull(i + 1)?.uid
                                    if (afterUid != null) onMove(item.uid, afterUid)
                                }
                            },
                            onRemove = { if (interactive()) onRemove(item.uid) },
                        )
                    }
                }
            }
        }
        return
    }

    val scroll = if (!preview) rememberScrollState() else null

    Column(
        verticalArrangement = Arrangement.spacedBy(block.gap),
        modifier = modifier
            .fillMaxWidth()
            .then(block.height?.let { Modifier.height(it) } ?: Modifier)
            .then(if (scroll != null) Modifier.verticalScroll(scroll) else Modifier),
    ) {
        if (history.isNotEmpty()) {
            Text(
                text = "├─ [${if (historyOpen) "-" else "+"}] ${stringResource(R.string.history)} [${history.size}]/",
                color = artistColor,
                fontSize = textSize * 0.9f,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = block.collapsible) { historyOpen = !historyOpen }
                    .padding(vertical = 2.dp),
            )
            if (historyOpen) {
                history.forEachIndexed { i, item ->
                    val prefix = if (i == history.lastIndex) "│  └─ " else "│  ├─ "
                    SkinTreeTrackRow(
                        prefix = prefix,
                        item = item,
                        active = false,
                        block = block,
                        titleColor = artistColor,
                        artistColor = artistColor,
                        accentColor = accentColor,
                        lineColor = lineColor,
                        bgColor = bgColor,
                        canMoveUp = false,
                        canMoveDown = false,
                        canRemove = block.remove && !preview,
                        onPlay = { if (!preview && interactive()) onPlay(item.uid) },
                        onMoveUp = {},
                        onMoveDown = {},
                        onRemove = { if (!preview && interactive()) onRemove(item.uid) },
                    )
                }
            }
        }
        if (current != null) {
            Text(
                text = "${if (upNext.isNotEmpty()) "├─" else "└─"} [*] ${stringResource(R.string.now_playing)}/",
                color = accentColor,
                fontSize = textSize * 0.9f,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            )
            SkinTreeTrackRow(
                prefix = if (upNext.isNotEmpty()) "│  └─ " else "   └─ ",
                item = current,
                active = true,
                block = block,
                titleColor = titleColor,
                artistColor = artistColor,
                accentColor = accentColor,
                lineColor = lineColor,
                bgColor = bgColor,
                canMoveUp = false,
                canMoveDown = false,
                canRemove = false,
                onPlay = {},
                onMoveUp = {},
                onMoveDown = {},
                onRemove = {},
            )
        }
        Text(
            text = "└─ [${if (upNextOpen) "-" else "+"}] ${stringResource(R.string.remote_up_next)} [${upNext.size}]/",
            color = titleColor,
            fontSize = textSize * 0.9f,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = block.collapsible) { upNextOpen = !upNextOpen }
                .padding(vertical = 2.dp),
        )
        if (upNextOpen) {
            if (upNext.isEmpty()) {
                val note = block.empty ?: "(EMPTY)"
                Text("   └─ $note", color = artistColor, fontSize = textSize * 0.88f)
            } else {
                upNext.forEachIndexed { i, item ->
                    val branch = if (i == upNext.lastIndex) "   └─ " else "   ├─ "
                    val num = if (block.numbers) "${String.format("%02d", i + 1)} " else ""
                    SkinTreeTrackRow(
                        prefix = "$branch$num",
                        item = item,
                        active = false,
                        block = block,
                        titleColor = titleColor,
                        artistColor = artistColor,
                        accentColor = accentColor,
                        lineColor = lineColor,
                        bgColor = bgColor,
                        canMoveUp = block.reorder && !preview && i > 0,
                        canMoveDown = block.reorder && !preview && i < upNext.lastIndex,
                        canRemove = block.remove && !preview,
                        onPlay = { if (!preview && interactive()) onPlay(item.uid) },
                        onMoveUp = {
                            if (!preview && interactive()) {
                                val afterUid = if (i >= 2) upNext[i - 2].uid else state.items.getOrNull(currentIdx)?.uid
                                if (afterUid != null) onMove(item.uid, afterUid)
                            }
                        },
                        onMoveDown = {
                            if (!preview && interactive()) {
                                val afterUid = upNext.getOrNull(i + 1)?.uid
                                if (afterUid != null) onMove(item.uid, afterUid)
                            }
                        },
                        onRemove = { if (!preview && interactive()) onRemove(item.uid) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SkinTreeTrackRow(
    prefix: String,
    item: QueueItemData,
    active: Boolean,
    block: SkinBlock.QueueList,
    titleColor: androidx.compose.ui.graphics.Color,
    artistColor: androidx.compose.ui.graphics.Color,
    accentColor: androidx.compose.ui.graphics.Color,
    lineColor: androidx.compose.ui.graphics.Color,
    bgColor: androidx.compose.ui.graphics.Color,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canRemove: Boolean,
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
            .background(if (active) accentColor else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(enabled = !active && block.tap != QueueTap.None, onClick = onPlay)
            .padding(horizontal = 4.dp, vertical = 3.dp),
    ) {
        Text(
            text = prefix,
            color = if (active) bgColor else artistColor,
            fontSize = block.text.size * 0.82f,
            maxLines = 1,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = if (block.text.upper) item.title.uppercase() else item.title,
                color = if (active) bgColor else titleColor,
                fontSize = block.text.size,
                fontWeight = if (active) androidx.compose.ui.text.font.FontWeight.Bold else block.text.weight,
                maxLines = block.text.lines,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.artist.isNotBlank()) {
                val dur = if (block.times && item.duration > 0L) " [${makeTimeString(item.duration)}]" else ""
                Text(
                    text = (if (block.text.upper) item.artist.uppercase() else item.artist) + dur,
                    color = if (active) bgColor.copy(alpha = 0.8f) else artistColor,
                    fontSize = block.text.size * 0.82f,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (canMoveUp) SkinTreeChip("^", titleColor, lineColor, onMoveUp)
        if (canMoveDown) SkinTreeChip("v", titleColor, lineColor, onMoveDown)
        if (canRemove) SkinTreeChip("x", artistColor, lineColor, onRemove)
    }
}

@Composable
private fun SkinTreeChip(
    label: String,
    color: androidx.compose.ui.graphics.Color,
    lineColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .border(1.dp, lineColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        Text(label, color = color, fontSize = 11.sp, maxLines = 1)
    }
}

// a small made-up queue for the style picker's still preview, so up-next cards aren't blank there
private val PreviewQueue = QueueState(
    items = listOf(
        QueueItemData(uid = 0, mediaId = "preview-0", title = "", artist = "", artworkUri = null, duration = 214_000L),
        QueueItemData(uid = 1, mediaId = "preview-1", title = "Midnight Walk", artist = "Luna Tape", artworkUri = null, duration = 198_000L),
        QueueItemData(uid = 2, mediaId = "preview-2", title = "Rain on Glass", artist = "Soft Static", artworkUri = null, duration = 242_000L),
        QueueItemData(uid = 3, mediaId = "preview-3", title = "Late Train", artist = "Koto", artworkUri = null, duration = 185_000L),
    ),
    currentIndex = 0,
    title = "Night Drive",
)
