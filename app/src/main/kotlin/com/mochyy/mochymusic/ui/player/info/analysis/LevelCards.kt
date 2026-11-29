package com.mochyy.mochymusic.ui.player.info.analysis

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.playback.analysis.Levels
import com.mochyy.mochymusic.playback.analysis.Loudness
import com.mochyy.mochymusic.playback.analysis.Stereo
import com.mochyy.mochymusic.ui.player.info.InfoCard
import com.mochyy.mochymusic.ui.player.info.InfoMuted
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

// replaygain 2.0's reference level, what the suggested gain brings the song to
private const val ReferenceLufs = -18f

/** the big number with its unit beside it, the way meters show their headline reading */
@Composable
private fun Headline(value: String, unit: String, caption: String, color: Color = Color.White) {
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(text = value, color = color, fontSize = 34.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.03).em)
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                Text(text = unit, color = color.copy(alpha = 0.7f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 5.dp))
            }
        }
        Text(text = caption, color = InfoMuted, fontSize = 12.sp)
    }
}

@Composable
internal fun LoudnessCard(loudness: Loudness, levels: Levels) {
    val gain = ReferenceLufs - loudness.integratedLufs
    InfoCard {
        CardTitle(stringResource(R.string.aa_loudness))
        Spacer(Modifier.height(12.dp))
        Headline(level(loudness.integratedLufs), stringResource(R.string.aa_lufs_unit), stringResource(R.string.aa_integrated))
        if (loudness.curve.size >= 2) {
            Spacer(Modifier.height(14.dp))
            LoudnessCurve(loudness)
        }
        Spacer(Modifier.height(10.dp))
        StatRow {
            Stat(stringResource(R.string.aa_range), stringResource(R.string.aa_lu, decimal(loudness.rangeLu)), Modifier.weight(1f))
            Stat(
                stringResource(R.string.aa_max_momentary),
                stringResource(R.string.aa_lufs, level(loudness.maxMomentaryLufs)),
                Modifier.weight(1f),
                sub = stringResource(R.string.aa_at, clock(loudness.maxMomentaryAtMs, tenths = true)),
            )
            Stat(
                stringResource(R.string.aa_max_short),
                stringResource(R.string.aa_lufs, level(loudness.maxShortTermLufs)),
                Modifier.weight(1f),
                sub = stringResource(R.string.aa_at, clock(loudness.maxShortTermAtMs, tenths = true)),
            )
        }
        StatRow {
            Stat(
                stringResource(R.string.aa_true_peak),
                stringResource(R.string.aa_dbtp, if (levels.truePeakDb.isInfinite()) level(levels.truePeakDb) else signed(levels.truePeakDb, 2)),
                Modifier.weight(1f),
                sub = stringResource(R.string.aa_at, clock(levels.truePeakAtMs, tenths = true)),
                valueColor = if (levels.truePeakDb > 0f) AnalysisColors.Bad else Color.White,
            )
            Stat(stringResource(R.string.aa_plr), stringResource(R.string.aa_db, level(levels.truePeakDb - loudness.integratedLufs)), Modifier.weight(1f))
            Stat(
                stringResource(R.string.aa_suggested_gain),
                stringResource(R.string.aa_db, if (gain.isInfinite()) level(gain) else signed(gain, 2)),
                Modifier.weight(1f),
                sub = stringResource(R.string.aa_suggested_gain_sub),
            )
        }
        if (levels.truePeakDb > 0f) {
            Spacer(Modifier.height(6.dp))
            Text(text = stringResource(R.string.aa_hot_master), color = AnalysisColors.Bad, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

// short-term loudness across the song, with the integrated level dashed through it
@Composable
private fun LoudnessCurve(loudness: Loudness) {
    val curve = loudness.curve
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(70.dp)
            .drawWithCache {
                val finite = curve.filter { it.isFinite() }
                val top = ceil(max(finite.maxOrNull() ?: 0f, loudness.integratedLufs.takeIf { it.isFinite() } ?: -20f) + 2f)
                val bottom = top - 36f
                fun y(lufs: Float): Float = size.height * ((top - (if (lufs.isFinite()) lufs else bottom).coerceIn(bottom, top)) / (top - bottom))
                val line = Path()
                curve.forEachIndexed { i, value ->
                    val x = size.width * i / (curve.size - 1f)
                    if (i == 0) line.moveTo(x, y(value)) else line.lineTo(x, y(value))
                }
                val area = Path().apply {
                    addPath(line)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                val brush = Brush.verticalGradient(listOf(AnalysisColors.Accent.copy(alpha = 0.35f), Color.Transparent))
                val integrated = y(loudness.integratedLufs)
                val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                onDrawBehind {
                    drawPath(area, brush)
                    drawPath(line, AnalysisColors.Accent, style = Stroke(width = 1.5.dp.toPx()))
                    drawLine(Color.White.copy(alpha = 0.55f), Offset(0f, integrated), Offset(size.width, integrated), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                }
            },
    )
}

@Composable
internal fun DynamicsCard(levels: Levels) {
    val numbers = NumberFormat.getIntegerInstance()
    val (grade, color) = when {
        levels.dr >= 14 -> R.string.aa_dr_great to AnalysisColors.Good
        levels.dr >= 10 -> R.string.aa_dr_good to AnalysisColors.Good
        levels.dr >= 8 -> R.string.aa_dr_fair to AnalysisColors.Warn
        levels.dr >= 6 -> R.string.aa_dr_compressed to AnalysisColors.Accent
        else -> R.string.aa_dr_crushed to AnalysisColors.Bad
    }
    val clipped = levels.channels.sumOf { it.clippedRuns }
    val overs = levels.channels.sumOf { it.overs }
    InfoCard {
        CardTitle(stringResource(R.string.aa_dynamics))
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
            Headline(stringResource(R.string.aa_dr, levels.dr), "", stringResource(grade), color)
            Spacer(Modifier.weight(1f))
            if (levels.channels.size == 2) {
                Text(
                    text = stringResource(R.string.aa_per_channel, decimal(levels.channels[0].dr), decimal(levels.channels[1].dr)),
                    color = InfoMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        StatRow {
            Stat(
                stringResource(R.string.aa_peak),
                stringResource(R.string.aa_dbfs, level(levels.peakDb, 2)),
                Modifier.weight(1f),
                sub = stringResource(R.string.aa_at, clock(levels.peakAtMs, tenths = true)),
            )
            Stat(stringResource(R.string.aa_rms), stringResource(R.string.aa_dbfs, level(levels.rmsDb)), Modifier.weight(1f))
            Stat(stringResource(R.string.aa_crest), stringResource(R.string.aa_db, level(levels.peakDb - levels.rmsDb)), Modifier.weight(1f))
        }
        StatRow {
            Stat(
                stringResource(R.string.aa_clipping),
                if (clipped == 0) stringResource(R.string.aa_clipping_none) else pluralStringResource(R.plurals.aa_clipped_runs, clipped, numbers.format(clipped)),
                Modifier.weight(1f),
                valueColor = if (clipped > 0) AnalysisColors.Bad else Color.White,
                sub = if (overs > 0) pluralStringResource(R.plurals.aa_decoder_overs, overs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), numbers.format(overs)) else null,
            )
            Stat(
                stringResource(R.string.aa_overs),
                numbers.format(levels.interSampleOvers),
                Modifier.weight(1f),
                valueColor = if (levels.interSampleOvers > 0) AnalysisColors.Warn else Color.White,
            )
            Stat(
                stringResource(R.string.aa_dc),
                stringResource(R.string.aa_percent, String.format(java.util.Locale.US, "%+.4f", levels.channels.maxByOrNull { abs(it.dcPercent) }?.dcPercent ?: 0f)),
                Modifier.weight(1f),
            )
        }
        if (levels.channels.size == 2) {
            Hairline()
            levels.channels.forEachIndexed { index, channel ->
                Text(
                    text = stringResource(
                        if (index == 0) R.string.aa_channel_line_left else R.string.aa_channel_line_right,
                        level(channel.peakDb, 2),
                        level(channel.rmsDb),
                        level(channel.peakDb - channel.rmsDb),
                        decimal(channel.dr),
                    ),
                    color = InfoMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
    }
}

@Composable
internal fun StereoCard(stereo: Stereo) {
    val (description, color) = when {
        stereo.effectivelyMono || stereo.correlation > 0.95f -> R.string.aa_corr_mono to Color.White
        stereo.correlation >= 0.3f -> R.string.aa_corr_safe to AnalysisColors.Good
        stereo.correlation >= 0f -> R.string.aa_corr_wide to AnalysisColors.Warn
        else -> R.string.aa_corr_phase to AnalysisColors.Bad
    }
    InfoCard {
        CardTitle(stringResource(R.string.aa_stereo_image))
        Spacer(Modifier.height(12.dp))
        Headline(signed(stereo.correlation, 2), "", stringResource(description), color)
        Spacer(Modifier.height(14.dp))
        CorrelationMeter(stereo.correlation)
        Spacer(Modifier.height(10.dp))
        StatRow {
            Stat(
                stringResource(R.string.aa_balance),
                when {
                    abs(stereo.balanceDb) < 0.05f -> stringResource(R.string.aa_balance_centre)
                    stereo.balanceDb > 0f -> stringResource(R.string.aa_balance_left, decimal(stereo.balanceDb, 2))
                    else -> stringResource(R.string.aa_balance_right, decimal(-stereo.balanceDb, 2))
                },
                Modifier.weight(1f),
            )
            Stat(stringResource(R.string.aa_side_mid), stringResource(R.string.aa_db, level(stereo.sideToMidDb)), Modifier.weight(1f))
            Stat(
                stringResource(R.string.aa_out_of_phase),
                stringResource(R.string.aa_seconds, stereo.outOfPhaseSeconds.toString()),
                Modifier.weight(1f),
                valueColor = if (stereo.outOfPhaseSeconds > 0) AnalysisColors.Warn else Color.White,
            )
        }
    }
}

// -1 to +1, red where the sides fight, green where they agree, with a marker where the song sits
@Composable
private fun CorrelationMeter(correlation: Float) {
    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(14.dp),
        ) {
            val barHeight = 6.dp.toPx()
            val top = (size.height - barHeight) / 2f
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(AnalysisColors.Bad, AnalysisColors.Warn, AnalysisColors.Good, Color.White)),
                topLeft = Offset(0f, top),
                size = Size(size.width, barHeight),
                cornerRadius = CornerRadius(barHeight / 2f),
                alpha = 0.75f,
            )
            drawLine(Color.Black.copy(alpha = 0.5f), Offset(size.width / 2f, top), Offset(size.width / 2f, top + barHeight), strokeWidth = 1.dp.toPx())
            val x = size.width * (correlation.coerceIn(-1f, 1f) + 1f) / 2f
            drawCircle(Color.White, radius = size.height / 2f, center = Offset(x.coerceIn(size.height / 2f, size.width - size.height / 2f), size.height / 2f))
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("-1", color = InfoMuted, fontSize = 10.sp)
            Text("0", color = InfoMuted, fontSize = 10.sp)
            Text("+1", color = InfoMuted, fontSize = 10.sp)
        }
    }
}
