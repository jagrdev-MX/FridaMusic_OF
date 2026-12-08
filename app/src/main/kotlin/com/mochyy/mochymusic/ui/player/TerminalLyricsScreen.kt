// terminal-style lyrics page for retro/CRT look themes: pure outline, no blur, no grey, timestamps, prompt cursor, tap-to-seek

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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import com.mochyy.mochymusic.extensions.togglePlayPause
import com.mochyy.mochymusic.lyrics.LyricsEntry
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.ui.theme.LookFont
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.component.damageBoundary
import com.mochyy.mochymusic.ui.utils.OwnScope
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
    // held as state so 15 hz progress ticks don't recompose the whole terminal lyrics screen
    val progressState = playerConnection.progressState.collectAsState()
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

    val activeIndex by remember(lines, isPlain, lyricsOffsetMs) {
        derivedStateOf {
            if (isPlain || lines.isEmpty()) -1
            else {
                val pos = progressState.value.position + lyricsOffsetMs.toLong()
                LyricsUtils.findCurrentLineIndex(lines, pos)
            }
        }
    }

    // paused in background and kept as a state object so only the active row's cursor reads it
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
                text = "> ${mediaMetadata?.title.orEmpty().ifBlank { stringResource(R.string.frida_terminal_unknown) }}",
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
                        OwnScope {
                            Text(
                                text = "> ${stringResource(R.string.frida_terminal_fetching)}${if (cursorOnState.value) " █" else ""}",
                                color = ink,
                                fontFamily = mono,
                                fontSize = 15.sp,
                                modifier = Modifier.damageBoundary(),
                            )
                        }
                        Text(
                            text = stringResource(R.string.frida_terminal_waiting),
                            color = muted,
                            fontFamily = mono,
                            fontSize = 13.sp,
                        )
                    }
                }
                lines.isEmpty() -> {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OwnScope {
                            Text(
                                text = "> ${stringResource(R.string.frida_terminal_no_lyrics)}${if (cursorOnState.value) " █" else ""}",
                                color = accent,
                                fontFamily = mono,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                modifier = Modifier.damageBoundary(),
                            )
                        }
                        if (onSwitchSource != null) {
                            TerminalActionChip("[SWITCH PROVIDER]", accent, line, outlineWidth, mono, onSwitchSource)
                        }
                    }
                }
                else -> {
                    val pad = remember(cfg.prompt) { " ".repeat(cfg.prompt.length) }
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(lines, key = { index, item -> "${index}_${item.time}" }) { index, entry ->
                            val isActive = !isPlain && index == activeIndex
                            val isPast = !isPlain && activeIndex >= 0 && index < activeIndex
                            val prefix = remember(cfg.timestamps, isPlain, index, entry.time) {
                                when {
                                    !cfg.timestamps -> ""
                                    isPlain -> String.format("%03d | ", index + 1)
                                    else -> "[${makeTimeString(entry.time)}] "
                                }
                            }
                            val textColor = when {
                                isActive -> bg
                                isPast -> muted
                                else -> ink
                            }
                            val rowBg = if (isActive) accent else Color.Transparent
                            val body = entry.text.ifBlank { "..." }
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
                                Box(Modifier.weight(1f)) {
                                    OwnScope {
                                        val cursor = if (isActive && cfg.cursor && cursorOnState.value) " █" else ""
                                        Text(
                                            text = "$body$cursor",
                                            color = textColor,
                                            fontFamily = mono,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 15.sp,
                                            lineHeight = 20.sp,
                                            modifier = Modifier.fillMaxWidth().then(if (isActive && cfg.cursor) Modifier.damageBoundary() else Modifier),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (cfg.transport) {
            Spacer(Modifier.height(8.dp))
            TerminalTransportBar(
                progressState = progressState,
                isPlaying = transport.isPlaying,
                ink = ink,
                accent = accent,
                line = line,
                outlineWidth = outlineWidth,
                mono = mono,
                onPrevious = { playerConnection.seekToPrevious() },
                onTogglePlayPause = { playerConnection.player.togglePlayPause() },
                onNext = { playerConnection.seekToNext() },
            )
        }
    }
}

// isolated so the 1 hz second/bar string never recomposes the terminal lyrics list
@Composable
private fun TerminalTransportBar(
    progressState: androidx.compose.runtime.State<com.mochyy.mochymusic.ui.player.models.ProgressState>,
    isPlaying: Boolean,
    ink: Color,
    accent: Color,
    line: Color,
    outlineWidth: Dp,
    mono: FontFamily,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    val statusText by remember(progressState) {
        derivedStateOf {
            val posSec = (progressState.value.position.coerceAtLeast(0L) / 1000L) * 1000L
            val dur = progressState.value.duration.coerceAtLeast(1L)
            val frac = (posSec.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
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
            "$asciiBar ${makeTimeString(posSec)}/${makeTimeString(dur)}"
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(outlineWidth, line)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = statusText,
            color = ink,
            fontFamily = mono,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            modifier = Modifier.weight(1f),
        )
        TerminalActionChip("[<<]", ink, line, outlineWidth, mono, onPrevious)
        TerminalActionChip(
            if (isPlaying) "[||]" else "[|>]",
            accent,
            line,
            outlineWidth,
            mono,
            onTogglePlayPause,
        )
        TerminalActionChip("[>>]", ink, line, outlineWidth, mono, onNext)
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
