// terminal-style lyrics page for retro/CRT look themes: pure outline, no blur, no grey, timestamps, prompt cursor, tap-to-seek

package com.mochyy.mochymusic.ui.player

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import com.mochyy.mochymusic.extensions.togglePlayPause
import com.mochyy.mochymusic.lyrics.LyricsEntry
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.ui.theme.LookFont
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.utils.stableStatusBarsPadding
import com.mochyy.mochymusic.utils.makeTimeString
import com.mochyy.mochymusic.viewmodels.LyricsScreenViewModel
import kotlinx.coroutines.delay

@Composable
internal fun TerminalLyricsScreen(
    onClose: () -> Unit,
    contentBottomInset: Dp,
    onSwitchSource: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val viewModel: LyricsScreenViewModel = hiltViewModel()

    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val lyricsEntity by playerConnection.currentLyrics.collectAsState(initial = null)
    val progress by playerConnection.progressState.collectAsState()
    val transport by playerConnection.uiState.transportState.collectAsState()
    val lyricsOffsetMs by playerConnection.lyricsOffsetMs.collectAsState()

    LaunchedEffect(mediaMetadata?.id) {
        mediaMetadata?.let(viewModel::ensureLyricsLoaded)
    }

    val cfg = LookTheme.lyricsConfig
    val bg = LookTheme.background ?: androidx.compose.material3.MaterialTheme.colorScheme.background
    val ink = LookTheme.ink ?: androidx.compose.material3.MaterialTheme.colorScheme.onBackground
    val muted = LookTheme.muted ?: ink.copy(alpha = 0.45f)
    val accent = LookTheme.accent ?: ink
    val line = LookTheme.line ?: ink
    val outlineWidth = LookTheme.outline.coerceAtLeast(1.dp)
    val mono = LookFont.family ?: FontFamily.Monospace

    val parsedLyrics = remember(lyricsEntity?.lyrics) {
        val raw = lyricsEntity?.lyrics
        if (raw.isNullOrBlank() || raw == LYRICS_NOT_FOUND) {
            emptyList<LyricsEntry>() to false
        } else {
            val timed = LyricsUtils.parseLyricsCached(raw)
            when {
                timed.isEmpty() -> LyricsUtils.parsePlainLyrics(raw) to true
                LyricsUtils.isUnsynced(timed) -> timed to true
                else -> timed to false
            }
        }
    }
    val lines = parsedLyrics.first
    val isPlain = parsedLyrics.second

    val activeIndex by remember(lines, isPlain) {
        derivedStateOf {
            if (isPlain || lines.isEmpty()) -1
            else {
                val pos = progress.position + lyricsOffsetMs.toLong()
                lines.indexOfLast { it.time <= pos }
            }
        }
    }

    var cursorOn by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(520L)
            cursorOn = !cursorOn
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && !listState.isScrollInProgress) {
            val target = (activeIndex - 3).coerceAtLeast(0)
            listState.scrollToItem(target)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .stableStatusBarsPadding()
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = contentBottomInset.coerceAtLeast(12.dp)),
    ) {
        // terminal header frame
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(outlineWidth, line)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = cfg.header,
                    color = accent,
                    fontFamily = mono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                if (onSwitchSource != null) {
                    TerminalActionChip("[SRC]", accent, line, outlineWidth, mono, onSwitchSource)
                }
                TerminalActionChip("[ESC]", accent, line, outlineWidth, mono, onClose)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "> ${mediaMetadata?.title.orEmpty().ifBlank { "UNKNOWN_TRACK" }}",
                color = ink,
                fontFamily = mono,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val artist = mediaMetadata?.artists?.joinToString(", ") { it.name }.orEmpty()
            if (artist.isNotBlank()) {
                Text(
                    text = "  $artist",
                    color = muted,
                    fontFamily = mono,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // terminal body frame
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .border(outlineWidth, line),
        ) {
            when {
                lyricsEntity == null -> {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "> FETCHING LYRICS STREAM${if (cursorOn) " █" else ""}",
                            color = ink,
                            fontFamily = mono,
                            fontSize = 15.sp,
                        )
                        Text(
                            text = "  WAITING FOR PROVIDER...",
                            color = muted,
                            fontFamily = mono,
                            fontSize = 13.sp,
                        )
                    }
                }
                lines.isEmpty() -> {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "> ERR 404: NO LYRICS FOUND${if (cursorOn) " █" else ""}",
                            color = accent,
                            fontFamily = mono,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                        if (onSwitchSource != null) {
                            TerminalActionChip("[SWITCH PROVIDER]", accent, line, outlineWidth, mono, onSwitchSource)
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(lines, key = { index, item -> "${index}_${item.time}" }) { index, entry ->
                            val isActive = !isPlain && index == activeIndex
                            val isPast = !isPlain && activeIndex >= 0 && index < activeIndex
                            val prefix = when {
                                !cfg.timestamps -> ""
                                isPlain -> String.format("%03d | ", index + 1)
                                else -> "[${makeTimeString(entry.time)}] "
                            }
                            val textColor = when {
                                isActive -> bg
                                isPast -> muted
                                else -> ink
                            }
                            val rowBg = if (isActive) accent else Color.Transparent
                            val body = entry.text.ifBlank { "..." }
                            val cursor = if (isActive && cfg.cursor && cursorOn) " █" else ""
                            val pad = " ".repeat(cfg.prompt.length)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(rowBg)
                                    .clickable(enabled = !isPlain) {
                                        playerConnection.player.seekTo(entry.time)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    text = if (isActive) "${cfg.prompt}$prefix" else "$pad$prefix",
                                    color = if (isActive) bg else muted,
                                    fontFamily = mono,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 13.sp,
                                )
                                Text(
                                    text = "$body$cursor",
                                    color = textColor,
                                    fontFamily = mono,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (cfg.transport) {
        Spacer(Modifier.height(8.dp))

        // terminal status + transport bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(outlineWidth, line)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            val pos = progress.position.coerceAtLeast(0L)
            val dur = progress.duration.coerceAtLeast(1L)
            val frac = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            val barCells = 12
            val filled = (frac * barCells).toInt().coerceIn(0, barCells)
            val asciiBar = buildString {
                append('[')
                repeat(filled) { append('=') }
                if (filled < barCells) {
                    append('>')
                    repeat((barCells - filled - 1).coerceAtLeast(0)) { append('-') }
                }
                append(']')
            }
            Text(
                text = "$asciiBar ${makeTimeString(pos)}/${makeTimeString(dur)}",
                color = ink,
                fontFamily = mono,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.weight(1f),
            )
            TerminalActionChip("[<<]", ink, line, outlineWidth, mono) { playerConnection.seekToPrevious() }
            TerminalActionChip(
                if (transport.isPlaying) "[||]" else "[|>]",
                accent,
                line,
                outlineWidth,
                mono,
            ) { playerConnection.player.togglePlayPause() }
            TerminalActionChip("[>>]", ink, line, outlineWidth, mono) { playerConnection.seekToNext() }
        }
        }
    }
}

@Composable
internal fun TerminalActionChip(
    label: String,
    color: Color,
    borderColor: Color,
    borderWidth: Dp,
    fontFamily: FontFamily,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .border(borderWidth, borderColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            color = color,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}
