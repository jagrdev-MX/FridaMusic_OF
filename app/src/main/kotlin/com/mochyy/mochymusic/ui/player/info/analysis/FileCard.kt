package com.mochyy.mochymusic.ui.player.info.analysis

import android.media.AudioFormat
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.playback.analysis.AudioReport
import com.mochyy.mochymusic.ui.player.info.InfoCard
import java.text.NumberFormat

/** what the file is, as the decoder found it rather than as the provider described it */
@Composable
internal fun FileCard(report: AudioReport) {
    val file = report.file
    val silence = report.silence
    val numbers = NumberFormat.getIntegerInstance()
    val unknown = stringResource(R.string.aa_unknown)
    // a flac file says nothing of its bitrate: its size over its length does; an hls or dash stream has no one size, so its own word counts
    val bitrate = file.sizeBytes.takeIf { it > 0 && file.durationMs > 0 }?.let { it * 8 / file.durationMs }
        ?: file.statedBitrate?.let { it / 1_000L }
    InfoCard {
        CardTitle(stringResource(R.string.aa_file))
        Spacer(Modifier.height(6.dp))
        StatRow {
            Stat(
                stringResource(R.string.aa_codec),
                stringResource(if (file.lossless) R.string.aa_codec_lossless else R.string.aa_codec_lossy, codecName(file.codec)),
                Modifier.weight(1f),
            )
            Stat(stringResource(R.string.aa_sample_rate), hzText(file.sampleRate.toFloat()), Modifier.weight(1f))
            Stat(stringResource(R.string.aa_nyquist), hzText(file.sampleRate / 2f), Modifier.weight(1f))
        }
        StatRow {
            Stat(
                stringResource(R.string.aa_file_bits),
                file.sourceBits?.let { stringResource(R.string.aa_bits, it) } ?: if (file.lossless) unknown else stringResource(R.string.aa_bits_lossy),
                Modifier.weight(1f),
            )
            Stat(stringResource(R.string.aa_decoded_as), stringResource(decodedName(file.decodedEncoding)), Modifier.weight(1f))
            Stat(stringResource(R.string.aa_bitrate), bitrate?.let { stringResource(R.string.aa_kbps, numbers.format(it)) } ?: unknown, Modifier.weight(1f))
        }
        StatRow {
            Stat(
                stringResource(R.string.aa_channels),
                when (file.channels) {
                    1 -> stringResource(R.string.aa_mono)
                    2 -> stringResource(R.string.aa_channels_stereo)
                    else -> stringResource(R.string.aa_channels_n, file.channels)
                },
                Modifier.weight(1f),
            )
            Stat(stringResource(R.string.aa_duration), clock(file.durationMs, tenths = true), Modifier.weight(1f))
            Stat(
                stringResource(R.string.aa_size),
                if (file.sizeBytes > 0) stringResource(R.string.aa_mb, decimal(file.sizeBytes / 1_048_576f, 2)) else unknown,
                Modifier.weight(1f),
            )
        }
        StatRow {
            Stat(stringResource(R.string.aa_samples), numbers.format(file.frames), Modifier.weight(1f))
            Stat(stringResource(R.string.aa_leading), stringResource(R.string.aa_seconds, decimal(silence.leadingMs / 1_000f, 2)), Modifier.weight(1f))
            Stat(stringResource(R.string.aa_trailing), stringResource(R.string.aa_seconds, decimal(silence.trailingMs / 1_000f, 2)), Modifier.weight(1f))
        }
        StatRow {
            Stat(
                stringResource(R.string.aa_gaps),
                if (silence.gaps == 0) stringResource(R.string.aa_gaps_none)
                else pluralStringResource(R.plurals.aa_gaps_count, silence.gaps, silence.gaps, decimal(silence.gapsMs / 1_000f)),
                Modifier.weight(1f),
            )
            val music = report.music
            Stat(
                stringResource(R.string.aa_tempo),
                music?.bpm?.let { stringResource(R.string.aa_bpm, decimal(it)) } ?: unknown,
                Modifier.weight(1f),
            )
            Stat(stringResource(R.string.aa_key), music?.key ?: unknown, Modifier.weight(1f))
        }
    }
}

// 21 and 22 are android 12's packed 24-bit and 32-bit integer, which older phones never hand over
private fun decodedName(encoding: Int): Int = when (encoding) {
    AudioFormat.ENCODING_PCM_FLOAT -> R.string.aa_decoded_float
    AudioFormat.ENCODING_PCM_8BIT -> R.string.aa_decoded_8
    21 -> R.string.aa_decoded_24
    22 -> R.string.aa_decoded_32
    else -> R.string.aa_decoded_16
}
