package com.mochyy.mochymusic.ui.player.info

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PreloadDebugKey
import com.mochyy.mochymusic.playback.PreloadStatus
import com.mochyy.mochymusic.utils.rememberPreference
import kotlin.math.roundToInt

/** Read-only diagnostics: no URL, token, grant or request header is included. */
@Composable
internal fun preloadDescription(status: PreloadStatus): String {
    val state = stringResource(when (status.state) {
        PreloadStatus.State.Idle -> R.string.frida_preload_idle
        PreloadStatus.State.Resolving -> R.string.frida_preload_resolving
        PreloadStatus.State.Downloading -> R.string.frida_preload_downloading
        PreloadStatus.State.Ready -> R.string.frida_preload_ready
        PreloadStatus.State.Paused -> R.string.frida_preload_paused
        PreloadStatus.State.Failed -> R.string.frida_preload_failed
        PreloadStatus.State.Cancelled -> R.string.frida_preload_cancelled
        PreloadStatus.State.Expired -> R.string.frida_preload_expired
    })
    val seconds = status.seconds?.let { stringResource(R.string.frida_preload_seconds_saved, it) }
    val amount = if (status.bytes > 0) Formatter.formatShortFileSize(LocalContext.current, status.bytes) else null
    val extent = if (status.bytes > 0) stringResource(if (status.complete) R.string.frida_preload_complete else R.string.frida_preload_partial) else null
    val reused = if (status.cached) stringResource(R.string.frida_preload_cache_reused) else null
    return listOfNotNull(state, status.provider, status.quality, seconds, amount, extent, reused).joinToString("\n")
}

/** Like upstream CacheFloatie, but event-driven and available only in LOCAL/FAST. */
@Composable
fun PreloadFloatieHost() {
    if (BuildConfig.FRIDA_DISTRIBUTION != "local") return
    val (enabled, setEnabled) = rememberPreference(PreloadDebugKey, false)
    if (!enabled) return
    val service = LocalPlayerConnection.current?.service ?: return
    val status by service.preloader.status.collectAsState()
    var x by rememberSaveable { mutableFloatStateOf(0f) }
    var y by rememberSaveable { mutableFloatStateOf(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val maxX = (constraints.maxWidth - size.width).coerceAtLeast(0).toFloat()
        val maxY = (constraints.maxHeight - size.height).coerceAtLeast(0).toFloat()
        Column(Modifier
            .offset { IntOffset(x.coerceIn(0f, maxX).roundToInt(), y.coerceIn(0f, maxY).roundToInt()) }
            .onSizeChanged { size = it }
            .pointerInput(maxX, maxY) {
                detectDragGestures { change, drag ->
                    change.consume()
                    x = (x + drag.x).coerceIn(0f, maxX)
                    y = (y + drag.y).coerceIn(0f, maxY)
                }
            }
            .widthIn(max = 260.dp)
            .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
            .padding(12.dp)) {
            Text(stringResource(R.string.frida_preload_title), color = Color.White)
            Text(preloadDescription(status), color = Color.White)
            TextButton(onClick = { setEnabled(false) }) { Text(stringResource(R.string.frida_preload_hide)) }
        }
    }
}
