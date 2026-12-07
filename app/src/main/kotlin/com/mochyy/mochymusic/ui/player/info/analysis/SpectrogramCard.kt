package com.mochyy.mochymusic.ui.player.info.analysis

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.playback.analysis.Spectrogram
import com.mochyy.mochymusic.ui.player.info.InfoCard
import com.mochyy.mochymusic.ui.player.info.InfoMuted
import kotlin.math.ln
import kotlin.math.pow

private val AxisWidth = 34.dp
private val BarGap = 8.dp
private val BarWidth = 7.dp
private val BarLabels = 28.dp
private val TimeAxisHeight = 18.dp
private val LabelStyle = TextStyle(color = Color.White.copy(alpha = 0.5f), fontSize = 9.sp)

@Composable
internal fun SpectrogramCard(spectrogram: Spectrogram, durationMs: Long, cutoffHz: Float?) {
    val stereo = spectrogram.grid(Spectrogram.Channel.Left, Spectrogram.Scale.Log) != null
    var channel by remember { mutableIntStateOf(0) }
    var scale by remember { mutableIntStateOf(0) }
    val pickedChannel = Spectrogram.Channel.entries[if (stereo) channel else 0]
    val pickedScale = Spectrogram.Scale.entries[scale]
    val grid = spectrogram.grid(pickedChannel, pickedScale)
    // the last picture stays up while the next one is drawn, so switching never flashes black
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(grid) {
        if (grid != null) image = spectrogramImage(grid, spectrogram.columns, spectrogram.rows)
    }
    var probe by remember { mutableStateOf<Offset?>(null) }
    var plot by remember { mutableStateOf(Rect.Zero) }

    InfoCard {
        CardTitle(stringResource(R.string.aa_spectrogram)) {
            ToggleChips(
                options = listOf(stringResource(R.string.aa_scale_log), stringResource(R.string.aa_scale_linear)),
                selected = scale,
                onSelect = { scale = it },
            )
        }
        if (stereo) {
            Spacer(Modifier.height(10.dp))
            ToggleChips(
                options = listOf(stringResource(R.string.aa_channel_all), stringResource(R.string.aa_channel_left), stringResource(R.string.aa_channel_right)),
                selected = channel,
                onSelect = { channel = it },
            )
        }
        Spacer(Modifier.height(14.dp))
        SpectrogramPlot(
            image = image,
            scale = pickedScale,
            spectrogram = spectrogram,
            durationMs = durationMs,
            cutoffHz = cutoffHz,
            probe = { probe },
            onProbe = { probe = it },
            onPlot = { plot = it },
            modifier = Modifier
                .fillMaxWidth()
                .height(236.dp),
        )
        Spacer(Modifier.height(8.dp))
        ProbeReadout(
            probe = { probe },
            plot = { plot },
            grid = grid,
            spectrogram = spectrogram,
            scale = pickedScale,
            durationMs = durationMs,
        )
    }
}

/** what's under the finger, or how to get there; read in a scope of its own so a drag only redraws this line */
@Composable
private fun ProbeReadout(
    probe: () -> Offset?,
    plot: () -> Rect,
    grid: ByteArray?,
    spectrogram: Spectrogram,
    scale: Spectrogram.Scale,
    durationMs: Long,
) {
    val context = LocalContext.current
    val point = probe()
    val area = plot()
    val text = if (point == null || grid == null || area.width <= 0f) {
        stringResource(R.string.aa_inspect_hint)
    } else {
        val x = ((point.x - area.left) / area.width).coerceIn(0f, 0.9999f)
        val y = ((area.bottom - point.y) / area.height).coerceIn(0f, 0.9999f)
        val column = (x * spectrogram.columns).toInt()
        val row = (y * spectrogram.rows).toInt()
        val db = Spectrogram.dbOf(grid[column * spectrogram.rows + row])
        context.getString(
            R.string.aa_probe,
            clock((x * durationMs).toLong(), tenths = true),
            hzText(context, frequencyAt(y, scale, spectrogram)),
            context.getString(R.string.aa_db, level(db.coerceAtLeast(ViewFloorDb), 0)),
        )
    }
    Text(text = text, color = if (point == null) InfoMuted else Color.White, fontSize = 12.sp, lineHeight = 16.sp)
}

@Composable
private fun SpectrogramPlot(
    image: ImageBitmap?,
    scale: Spectrogram.Scale,
    spectrogram: Spectrogram,
    durationMs: Long,
    cutoffHz: Float?,
    probe: () -> Offset?,
    onProbe: (Offset) -> Unit,
    onPlot: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val frequencyTicks = remember(scale, spectrogram.nyquistHz) { frequencyTicks(scale, spectrogram) }
    val context = LocalContext.current
    val frequencyLabels = remember(frequencyTicks) { frequencyTicks.map { measurer.measure(shortHz(it), LabelStyle) } }
    val timeLabels = remember(durationMs) { (0..4).map { measurer.measure(clock(durationMs * it / 4), LabelStyle) } }
    val dbLabels = remember { (0..4).map { measurer.measure((-30 * it).toString(), LabelStyle) } }
    val cutoffLabel = remember(cutoffHz) { cutoffHz?.let { measurer.measure(hzText(context, it), LabelStyle.copy(color = Color.White)) } }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) { detectTapGestures { onProbe(it) } }
            .pointerInput(Unit) { detectDragGesturesAfterLongPress(onDragStart = onProbe) { change, _ -> onProbe(change.position) } },
    ) {
        val area = Rect(
            left = AxisWidth.toPx(),
            top = 6f,
            right = size.width - (BarGap + BarWidth + BarLabels).toPx(),
            bottom = size.height - TimeAxisHeight.toPx(),
        )
        onPlot(area)
        drawRect(AnalysisColors.Plot, topLeft = area.topLeft, size = area.size)
        image?.let {
            drawImage(
                image = it,
                dstOffset = IntOffset(area.left.toInt(), area.top.toInt()),
                dstSize = IntSize(area.width.toInt(), area.height.toInt()),
                filterQuality = FilterQuality.Low,
            )
        }
        frequencyTicks.forEachIndexed { index, hz ->
            val y = area.bottom - fractionOf(hz, scale, spectrogram) * area.height
            drawLine(Color.White.copy(alpha = 0.10f), Offset(area.left, y), Offset(area.right, y), strokeWidth = 1f)
            val label = frequencyLabels[index]
            drawText(label, topLeft = Offset(area.left - label.size.width - 5.dp.toPx(), y - label.size.height / 2f))
        }
        timeLabels.forEachIndexed { index, label ->
            val x = area.left + area.width * index / 4f
            val left = (x - label.size.width / 2f).coerceIn(area.left, area.right - label.size.width)
            drawText(label, topLeft = Offset(left, area.bottom + 4.dp.toPx()))
        }
        drawColourBar(area, dbLabels)
        cutoffHz?.let { drawCutoff(area, fractionOf(it, scale, spectrogram), cutoffLabel) }
        probe()?.let { drawCrosshair(area, it) }
    }
}

private fun DrawScope.drawColourBar(area: Rect, labels: List<TextLayoutResult>) {
    val left = area.right + BarGap.toPx()
    val stops = (0..10).map { Color(Inferno.argb(1f - it / 10f)) }
    drawRect(
        brush = Brush.verticalGradient(stops, startY = area.top, endY = area.bottom),
        topLeft = Offset(left, area.top),
        size = Size(BarWidth.toPx(), area.height),
    )
    labels.forEachIndexed { index, label ->
        val y = area.top + area.height * index / 4f
        drawText(label, topLeft = Offset(left + BarWidth.toPx() + 4.dp.toPx(), (y - label.size.height / 2f).coerceIn(0f, size.height - label.size.height)))
    }
}

// the codec's wall, dashed across the picture with its frequency on it
private fun DrawScope.drawCutoff(area: Rect, fraction: Float, label: TextLayoutResult?) {
    val y = area.bottom - fraction * area.height
    if (y < area.top || y > area.bottom) return
    drawLine(
        color = Color.White.copy(alpha = 0.85f),
        start = Offset(area.left, y),
        end = Offset(area.right, y),
        strokeWidth = 1.2.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
    )
    label?.let { drawText(it, topLeft = Offset(area.right - it.size.width - 4.dp.toPx(), (y - it.size.height - 2.dp.toPx()).coerceAtLeast(area.top))) }
}

private fun DrawScope.drawCrosshair(area: Rect, point: Offset) {
    val x = point.x.coerceIn(area.left, area.right)
    val y = point.y.coerceIn(area.top, area.bottom)
    val line = Color.White.copy(alpha = 0.7f)
    drawLine(line, Offset(x, area.top), Offset(x, area.bottom), strokeWidth = 1.dp.toPx())
    drawLine(line, Offset(area.left, y), Offset(area.right, y), strokeWidth = 1.dp.toPx())
    drawCircle(Color.White, radius = 3.5.dp.toPx(), center = Offset(x, y))
}

/** where [hz] sits up the picture, 0 at the bottom row and 1 at nyquist */
private fun fractionOf(hz: Float, scale: Spectrogram.Scale, spectrogram: Spectrogram): Float = when (scale) {
    Spectrogram.Scale.Linear -> hz / spectrogram.nyquistHz
    Spectrogram.Scale.Log -> (ln(hz / spectrogram.logLowHz) / ln(spectrogram.nyquistHz / spectrogram.logLowHz)).coerceIn(0f, 1f)
}

private fun frequencyAt(fraction: Float, scale: Spectrogram.Scale, spectrogram: Spectrogram): Float = when (scale) {
    Spectrogram.Scale.Linear -> fraction * spectrogram.nyquistHz
    Spectrogram.Scale.Log -> spectrogram.logLowHz * (spectrogram.nyquistHz / spectrogram.logLowHz).pow(fraction)
}

private fun frequencyTicks(scale: Spectrogram.Scale, spectrogram: Spectrogram): List<Float> = when (scale) {
    Spectrogram.Scale.Log -> listOf(50f, 100f, 200f, 500f, 1_000f, 2_000f, 5_000f, 10_000f, 20_000f, 40_000f, 80_000f)
        .filter { it < spectrogram.nyquistHz * 0.97f }
    Spectrogram.Scale.Linear -> {
        val step = if (spectrogram.nyquistHz > 30_000f) 10_000f else 5_000f
        generateSequence(step) { it + step }.takeWhile { it < spectrogram.nyquistHz * 0.97f }.toList()
    }
}

// the axis is tight, so its labels say 5k and 200 rather than 5 khz
private fun shortHz(hz: Float): String = if (hz >= 1_000f) "${(hz / 1_000f).toInt()}k" else hz.toInt().toString()
