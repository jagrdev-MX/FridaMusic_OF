package com.mochyy.mochymusic.ui.player.info.analysis

import android.media.AudioFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.playback.analysis.AudioReport
import com.mochyy.mochymusic.playback.analysis.Fidelity
import com.mochyy.mochymusic.playback.analysis.Mastering
import com.mochyy.mochymusic.ui.player.info.InfoCard
import com.mochyy.mochymusic.ui.player.info.InfoMuted
import kotlin.math.roundToInt

private class VerdictLook(val title: Int, val chip: String, val icon: Int)

@Composable
private fun lookOf(fidelity: Fidelity): VerdictLook {
    val percent = (fidelity.confidence * 100f).roundToInt()
    return when (fidelity.verdict) {
        Fidelity.Verdict.Lossless -> VerdictLook(R.string.aa_verdict_lossless, stringResource(R.string.aa_chip_genuine, percent), R.drawable.check)
        Fidelity.Verdict.LossyTranscode -> VerdictLook(R.string.aa_verdict_transcode, stringResource(R.string.aa_chip_flagged, percent), R.drawable.warning)
        Fidelity.Verdict.Upsampled -> VerdictLook(R.string.aa_verdict_upsampled, stringResource(R.string.aa_chip_flagged, percent), R.drawable.warning)
        Fidelity.Verdict.LossyStream -> VerdictLook(R.string.aa_verdict_stream, stringResource(R.string.aa_chip_expected), R.drawable.info)
        Fidelity.Verdict.Unclear -> VerdictLook(R.string.aa_verdict_unclear, stringResource(R.string.aa_chip_unclear), R.drawable.info)
    }
}

@Composable
private fun detailOf(report: AudioReport): String {
    val fidelity = report.fidelity
    val codec = codecName(report.file.codec)
    val reach = hzText(fidelity.reachHz)
    val cutoff = fidelity.cutoffHz?.let { hzText(it) }
    return when (fidelity.verdict) {
        Fidelity.Verdict.Lossless -> stringResource(R.string.aa_verdict_lossless_detail, reach)
        Fidelity.Verdict.LossyTranscode -> stringResource(R.string.aa_verdict_transcode_detail, cutoff ?: reach)
        Fidelity.Verdict.Upsampled -> stringResource(R.string.aa_verdict_upsampled_detail, cutoff ?: reach)
        Fidelity.Verdict.LossyStream ->
            if (cutoff != null) stringResource(R.string.aa_verdict_stream_detail, codec, cutoff)
            else stringResource(R.string.aa_verdict_stream_detail_full, codec, reach)
        Fidelity.Verdict.Unclear -> stringResource(R.string.aa_verdict_unclear_detail, reach)
    }
}

/** the headline: what the file says it is, what the samples say it is, and how sure that is */
@Composable
internal fun VerdictCard(report: AudioReport) {
    val look = lookOf(report.fidelity)
    val file = report.file
    // a plain grey card like the rest; the words carry the verdict
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painter = painterResource(look.icon), contentDescription = null, tint = InfoMuted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.aa_check_title).uppercase(),
                color = InfoMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.08.em,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(text = look.chip.uppercase(), color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.04.em)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(text = stringResource(R.string.aa_expected, expectedOf(report)), color = InfoMuted, fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(look.title),
            color = Color.White,
            fontSize = 22.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.02).em,
        )
        Spacer(Modifier.height(4.dp))
        Text(text = detailOf(report), color = Color.White.copy(alpha = 0.82f), fontSize = 14.sp, lineHeight = 19.sp)
        Hairline()
        StatRow {
            BitDepthStat(report, Modifier.weight(1f))
            Stat(
                stringResource(R.string.aa_bandwidth),
                hzText(report.fidelity.reachHz),
                Modifier.weight(1f),
                sub = report.fidelity.cutoffHz?.let { stringResource(R.string.aa_bandwidth_cut, hzText(it)) } ?: stringResource(R.string.aa_bandwidth_sub),
            )
        }
        StatRow {
            Stat(
                stringResource(R.string.aa_stereo),
                report.stereo?.let { signed(it.correlation, 2) } ?: stringResource(R.string.aa_mono),
                Modifier.weight(1f),
                sub = report.stereo?.let { stringResource(R.string.aa_stereo_sub) },
            )
            Stat(
                stringResource(R.string.aa_loudness),
                stringResource(R.string.aa_lufs, level(report.loudness.integratedLufs)),
                Modifier.weight(1f),
                sub = stringResource(R.string.aa_dr, report.levels.dr),
            )
        }
        if (file.lossless && file.decodedEncoding == AudioFormat.ENCODING_PCM_16BIT && (file.sourceBits ?: 16) > 16) {
            Spacer(Modifier.height(4.dp))
            Text(text = stringResource(R.string.aa_bits_decoder16), color = InfoMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun BitDepthStat(report: AudioReport, modifier: Modifier) {
    val file = report.file
    val bits = report.levels.effectiveBits
    val container = file.sourceBits
    when {
        !file.lossless -> Stat(stringResource(R.string.aa_bit_depth), stringResource(R.string.aa_bits_lossy), modifier, sub = stringResource(R.string.aa_bits_lossy_sub))
        bits == null -> Stat(stringResource(R.string.aa_bit_depth), container?.let { stringResource(R.string.aa_bits, it) } ?: stringResource(R.string.aa_bits_float), modifier)
        container != null && bits < container -> Stat(
            stringResource(R.string.aa_bit_depth),
            stringResource(R.string.aa_bits, bits),
            modifier,
            sub = stringResource(R.string.aa_bits_padded, bits, container),
            valueColor = AnalysisColors.Warn,
        )
        else -> Stat(stringResource(R.string.aa_bit_depth), stringResource(R.string.aa_bits, bits), modifier, sub = stringResource(R.string.aa_bits_used))
    }
}

@Composable
private fun expectedOf(report: AudioReport): String {
    val file = report.file
    val rate = hzText(file.sampleRate.toFloat())
    val codec = codecName(file.codec)
    val bits = file.sourceBits
    return if (file.lossless && bits != null) stringResource(R.string.aa_expected_lossless, codec, rate, bits) else stringResource(R.string.aa_expected_lossy, codec, rate)
}

// the badge's capitals read loud in a sentence, so the common ones get their usual spelling
@Composable
internal fun codecName(codec: String?): String = when (codec) {
    null -> stringResource(R.string.aa_codec_unknown)
    "OPUS" -> "Opus"
    "VORBIS" -> "Vorbis"
    else -> codec
}

@Composable
internal fun MasteringCard(mastering: Mastering) {
    val (grade, color) = when {
        mastering.score >= 85 -> R.string.aa_grade_excellent to AnalysisColors.Good
        mastering.score >= 70 -> R.string.aa_grade_good to AnalysisColors.Good
        mastering.score >= 50 -> R.string.aa_grade_average to AnalysisColors.Warn
        mastering.score >= 30 -> R.string.aa_grade_loud to AnalysisColors.Accent
        else -> R.string.aa_grade_crushed to AnalysisColors.Bad
    }
    InfoCard {
        CardTitle(stringResource(R.string.aa_mastering))
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScoreRing(mastering.score, color)
            Spacer(Modifier.width(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(grade), color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em)
                Spacer(Modifier.height(8.dp))
                ScorePart(stringResource(R.string.aa_score_dynamics), mastering.dynamics, 50)
                ScorePart(stringResource(R.string.aa_score_peaks), mastering.peaks, 25)
                ScorePart(stringResource(R.string.aa_score_clipping), mastering.clipping, 25)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(text = stringResource(R.string.aa_mastering_note), color = InfoMuted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun ScoreRing(score: Int, color: Color) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(86.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 7.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(Color.White.copy(alpha = 0.08f), 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke))
            drawArc(color, -90f, 360f * score / 100f, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = score.toString(), color = Color.White, fontSize = 26.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            Text(text = stringResource(R.string.aa_out_of_100), color = InfoMuted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun ScorePart(label: String, value: Int, outOf: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Text(text = label, color = InfoMuted, fontSize = 12.sp, modifier = Modifier.width(72.dp))
        Box(
            Modifier
                .weight(1f)
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(value / outOf.toFloat())
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.75f)),
            )
        }
        Text(
            text = stringResource(R.string.aa_score_part, value, outOf),
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .width(48.dp)
                .padding(start = 8.dp),
        )
    }
}
