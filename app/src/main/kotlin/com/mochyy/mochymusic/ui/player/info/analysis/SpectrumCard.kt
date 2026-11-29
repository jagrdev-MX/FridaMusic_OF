package com.mochyy.mochymusic.ui.player.info.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.playback.analysis.Spectrum
import com.mochyy.mochymusic.playback.analysis.Tone
import com.mochyy.mochymusic.ui.player.info.InfoCard
import com.mochyy.mochymusic.ui.player.info.InfoMuted

private const val TopDb = 0f
private const val BottomDb = -150f
// the theoretical floors of 16 and 24-bit audio: 6.02 db a bit plus 1.76
private const val Floor16 = -98.1f
private const val Floor24 = -146.3f
private val AxisWidth = 40.dp
private val FreqAxisHeight = 16.dp
private val LabelStyle = TextStyle(color = Color.White.copy(alpha = 0.5f), fontSize = 9.sp)

@Composable
internal fun SpectrumCard(spectrum: Spectrum, cutoffHz: Float?) {
    var probe by remember { mutableStateOf<Offset?>(null) }
    var plot by remember { mutableStateOf(Rect.Zero) }
    InfoCard {
        CardTitle(stringResource(R.string.aa_spectrum))
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Legend(AnalysisColors.Accent, stringResource(R.string.aa_spectrum_peak))
            Legend(Color.White.copy(alpha = 0.7f), stringResource(R.string.aa_spectrum_average))
        }
        Spacer(Modifier.height(12.dp))
        SpectrumPlot(
            spectrum = spectrum,
            cutoffHz = cutoffHz,
            probe = { probe },
            onProbe = { probe = it },
            onPlot = { plot = it },
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp),
        )
        Spacer(Modifier.height(8.dp))
        SpectrumReadout(spectrum, probe = { probe }, plot = { plot })
    }
}

@Composable
private fun SpectrumReadout(spectrum: Spectrum, probe: () -> Offset?, plot: () -> Rect) {
    val context = LocalContext.current
    val point = probe()
    val area = plot()
    val text = if (point == null || area.width <= 0f) {
        stringResource(R.string.aa_inspect_spectrum_hint)
    } else {
        val x = ((point.x - area.left) / area.width).coerceIn(0f, 1f)
        val index = (x * (spectrum.averageDb.size - 1)).toInt()
        context.getString(
            R.string.aa_probe_spectrum,
            hzText(context, x * spectrum.nyquistHz),
            context.getString(R.string.aa_db, level(spectrum.averageDb[index].coerceAtLeast(BottomDb), 0)),
            context.getString(R.string.aa_db, level(spectrum.peakDb[index].coerceAtLeast(BottomDb), 0)),
        )
    }
    Text(text = text, color = if (point == null) InfoMuted else Color.White, fontSize = 12.sp, lineHeight = 16.sp)
}

@Composable
private fun SpectrumPlot(
    spectrum: Spectrum,
    cutoffHz: Float?,
    probe: () -> Offset?,
    onProbe: (Offset) -> Unit,
    onPlot: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val floor16 = stringResource(R.string.aa_floor_16)
    val floor24 = stringResource(R.string.aa_floor_24)
    val step = if (spectrum.nyquistHz > 30_000f) 10_000f else 5_000f
    Box(
        modifier = modifier
            .pointerInput(Unit) { detectTapGestures { onProbe(it) } }
            .pointerInput(Unit) { detectDragGesturesAfterLongPress(onDragStart = onProbe) { change, _ -> onProbe(change.position) } }
            .drawWithCache {
                val area = Rect(AxisWidth.toPx(), 4f, size.width, size.height - FreqAxisHeight.toPx())
                fun x(index: Int, count: Int): Float = area.left + area.width * index / (count - 1f)
                fun y(db: Float): Float = area.top + area.height * ((TopDb - db.coerceIn(BottomDb, TopDb)) / (TopDb - BottomDb))
                // the paths only change with the card's size, never per frame
                val average = Path()
                val peak = Path()
                val count = spectrum.averageDb.size
                for (i in 0 until count) {
                    if (i == 0) {
                        average.moveTo(x(i, count), y(spectrum.averageDb[i]))
                        peak.moveTo(x(i, count), y(spectrum.peakDb[i]))
                    } else {
                        average.lineTo(x(i, count), y(spectrum.averageDb[i]))
                        peak.lineTo(x(i, count), y(spectrum.peakDb[i]))
                    }
                }
                val fill = Path().apply {
                    addPath(peak)
                    lineTo(area.right, area.bottom)
                    lineTo(area.left, area.bottom)
                    close()
                }
                val fillBrush = Brush.verticalGradient(
                    listOf(AnalysisColors.Accent.copy(alpha = 0.32f), AnalysisColors.Accent.copy(alpha = 0.02f)),
                    startY = area.top,
                    endY = area.bottom,
                )
                val dbLabels = (0..6).map { it to measurer.measure((-25 * it).toString(), LabelStyle) }
                val freqLabels = generateSequence(step) { it + step }.takeWhile { it < spectrum.nyquistHz * 0.97f }
                    .map { it to measurer.measure("${(it / 1_000f).toInt()}k", LabelStyle) }.toList()
                val floorLabels = listOf(Floor16 to measurer.measure(floor16, LabelStyle), Floor24 to measurer.measure(floor24, LabelStyle))
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                onPlot(area)
                onDrawBehind {
                    drawRect(AnalysisColors.Plot, topLeft = area.topLeft, size = area.size)
                    dbLabels.forEach { (i, label) ->
                        val yy = y(-25f * i)
                        drawLine(Color.White.copy(alpha = 0.07f), Offset(area.left, yy), Offset(area.right, yy), strokeWidth = 1f)
                        drawText(label, topLeft = Offset(area.left - label.size.width - 5.dp.toPx(), (yy - label.size.height / 2f).coerceAtLeast(0f)))
                    }
                    freqLabels.forEach { (hz, label) ->
                        val xx = area.left + area.width * hz / spectrum.nyquistHz
                        drawLine(Color.White.copy(alpha = 0.07f), Offset(xx, area.top), Offset(xx, area.bottom), strokeWidth = 1f)
                        drawText(label, topLeft = Offset(xx - label.size.width / 2f, area.bottom + 3.dp.toPx()))
                    }
                    floorLabels.forEach { (db, label) ->
                        val yy = y(db)
                        drawLine(Color.White.copy(alpha = 0.3f), Offset(area.left, yy), Offset(area.right, yy), strokeWidth = 1f, pathEffect = dash)
                        drawText(label, topLeft = Offset(area.right - label.size.width - 4.dp.toPx(), yy - label.size.height - 1.dp.toPx()))
                    }
                    drawPath(fill, fillBrush)
                    drawPath(peak, AnalysisColors.Accent, style = Stroke(width = 1.5.dp.toPx()))
                    drawPath(average, Color.White.copy(alpha = 0.7f), style = Stroke(width = 1.dp.toPx()))
                    cutoffHz?.let { hz ->
                        val xx = area.left + area.width * hz / spectrum.nyquistHz
                        drawLine(AnalysisColors.Bad, Offset(xx, area.top), Offset(xx, area.bottom), strokeWidth = 1.2.dp.toPx(), pathEffect = dash)
                    }
                    probe()?.let { point ->
                        val xx = point.x.coerceIn(area.left, area.right)
                        drawLine(Color.White.copy(alpha = 0.8f), Offset(xx, area.top), Offset(xx, area.bottom), strokeWidth = 1.dp.toPx())
                    }
                }
            },
    )
}

/** each region's share of the song's energy as a bar, loudest region full width */
@Composable
internal fun ToneCard(tone: Tone) {
    val rows = listOf(
        Triple(R.string.aa_tone_sub, R.string.aa_tone_sub_range, tone.subDb),
        Triple(R.string.aa_tone_bass, R.string.aa_tone_bass_range, tone.bassDb),
        Triple(R.string.aa_tone_mid, R.string.aa_tone_mid_range, tone.midDb),
        Triple(R.string.aa_tone_treble, R.string.aa_tone_treble_range, tone.trebleDb),
        Triple(R.string.aa_tone_air, R.string.aa_tone_air_range, tone.airDb),
    )
    InfoCard {
        CardTitle(stringResource(R.string.aa_tone))
        Spacer(Modifier.height(10.dp))
        rows.forEach { (name, range, db) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 5.dp)) {
                Column(modifier = Modifier.width(92.dp)) {
                    Text(text = stringResource(name), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(text = stringResource(range), color = InfoMuted, fontSize = 10.5.sp)
                }
                // -48 db and under is an empty bar, 0 db (all the energy) a full one
                val fraction = ((db + 48f) / 48f).coerceIn(0.02f, 1f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.06f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(Brush.horizontalGradient(listOf(Color(Inferno.argb(0.45f)), Color(Inferno.argb(0.85f))))),
                    )
                }
                Text(
                    text = stringResource(R.string.aa_db, level(db)),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .width(64.dp)
                        .padding(start = 10.dp),
                )
            }
        }
    }
}
