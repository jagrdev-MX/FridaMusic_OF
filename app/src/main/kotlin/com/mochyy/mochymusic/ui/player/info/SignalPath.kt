// SignalPath.kt

package com.mochyy.mochymusic.ui.player.info

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.media3.common.C
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.playback.audio.AudioOutputs
import com.mochyy.mochymusic.playback.audio.pass.AudioPass
import java.util.Locale
import kotlin.math.log2
import kotlin.math.roundToInt

/** a word on how a stage treats the song, in its own colour */
data class SignalBadge(val text: String, val tone: SignalTone)

/** one link of the chain: its picture, its name, its badge and its facts */
data class SignalStage(@DrawableRes val icon: Int, val title: String, val badge: SignalBadge?, val lines: List<Pair<String, String>>)

/** one line of the integrity card, in words */
data class SignalCheck(val label: String, val value: String, val tone: SignalTone)

/** source, decoder, rate converter, dsp and output, each with what it does to this song */
internal fun buildSignalStages(c: Context, input: StatsInput, pass: PassFacts): List<SignalStage> {
    val read = SignalRead(input, pass)
    return listOf(sourceStage(c, read), decoderStage(c, read), resamplerStage(c, read), dspStage(c, read), outputStage(c, read))
}

/** the integrity card's lines, each finding put into words */
internal fun describeSignal(c: Context, verdict: SignalVerdict, input: StatsInput): List<SignalCheck> =
    verdict.found.map { SignalCheck(c.t(it.finding.aspect.label), wordsFor(c, it, input), it.finding.tone) }

private fun sourceStage(c: Context, r: SignalRead): SignalStage = SignalStage(
    icon = R.drawable.music_note,
    title = c.t(R.string.signal_stage_source),
    badge = r.codec?.let {
        if (r.lossless) SignalBadge(c.t(R.string.signal_badge_lossless), SignalTone.GOOD) else SignalBadge(c.t(R.string.signal_badge_lossy), SignalTone.NEUTRAL)
    },
    lines = listOfNotNull(
        r.codec?.let { c.t(R.string.pc_stat_codec) to it },
        r.sourceRate?.let { rate -> c.t(R.string.signal_line_resolution) to (r.sourceBits?.let { c.t(R.string.signal_value_bits_rate, it, kHz(rate)) } ?: kHz(rate)) },
        bitrateLine(c, r.input),
        r.details.channels?.let { c.t(R.string.pc_stat_channels) to channelName(c, it) },
        fileSizeOf(r.input)?.let { c.t(R.string.pc_stat_file_size) to megabytes(it) },
    ),
)

private fun decoderStage(c: Context, r: SignalRead): SignalStage {
    val d = r.details
    val playing = r.playing
    val badge = when {
        d.decodedEncoding == null -> null
        !r.lossless -> SignalBadge(c.t(R.string.signal_badge_decoded), SignalTone.NEUTRAL)
        r.cutTo16 -> SignalBadge(c.t(R.string.signal_badge_cut), SignalTone.WARN)
        r.reshaped -> SignalBadge(c.t(R.string.signal_badge_reshaped), SignalTone.WARN)
        playing != null && !playing.exact -> SignalBadge(c.t(R.string.signal_badge_rounded), SignalTone.WARN)
        else -> SignalBadge(c.t(R.string.signal_badge_exact), SignalTone.GOOD)
    }
    return SignalStage(
        icon = R.drawable.memory,
        title = c.t(R.string.signal_stage_decoder),
        badge = badge,
        lines = listOfNotNull(
            d.decoderName?.let { name ->
                c.t(R.string.signal_line_engine) to (r.input.decoderHardware?.let { hardware ->
                    c.t(R.string.signal_value_pair, name, c.t(if (hardware) R.string.pc_stat_hardware else R.string.pc_stat_software))
                } ?: name)
            },
            d.decodedEncoding?.let { c.t(R.string.signal_line_precision) to precisionOf(c, it, r.sourceBits) },
            d.decodedSampleRate?.let { c.t(R.string.pc_stat_output_rate) to kHz(it) },
            d.decoderInitMs?.takeIf { it > 0 }?.let { c.t(R.string.pc_stat_started_in) to "$it ms" },
        ),
    )
}

// float carries up to 24 bits of a song whole, which is how android's decoders hand over hi-res flac
private fun precisionOf(c: Context, encoding: Int, sourceBits: Int?): String =
    if (encoding == C.ENCODING_PCM_FLOAT && sourceBits != null && sourceBits <= 24) c.t(R.string.signal_value_float_holds, sourceBits)
    else pcmName(c, encoding)

private fun resamplerStage(c: Context, r: SignalRead): SignalStage {
    val title = c.t(R.string.signal_stage_resampler)
    val playing = r.playing
    if (playing != null) {
        val untouched = r.lossless && playing.exact && !r.reshaped
        val from = playing.resampledFrom
        return SignalStage(
            icon = R.drawable.graphic_eq,
            title = title,
            badge = if (from != null) SignalBadge(c.t(R.string.signal_badge_mochy), SignalTone.NEUTRAL) else SignalBadge(c.t(R.string.signal_badge_bypassed), SignalTone.GOOD),
            lines = listOf(
                c.t(R.string.signal_line_resampling) to when {
                    from != null -> c.t(R.string.signal_value_mochy_rs, kHz(from), kHz(playing.sampleRate))
                    untouched -> c.t(R.string.signal_value_none_bitperfect)
                    else -> c.t(R.string.signal_value_none)
                },
                c.t(R.string.signal_line_path) to wordsFor(c, r.path(), r.input),
                c.t(R.string.signal_line_dac) to playing.device,
                c.t(R.string.signal_line_stream_rate) to kHz(playing.sampleRate),
            ),
        )
    }
    val rs = r.resampling
    val badge = when {
        r.casting -> SignalBadge(c.t(R.string.signal_badge_casting), SignalTone.NEUTRAL)
        rs == Resampling.Bypassed -> SignalBadge(c.t(R.string.signal_badge_bypassed), SignalTone.GOOD)
        rs is Resampling.Mochy -> SignalBadge(c.t(R.string.signal_badge_mochy), SignalTone.NEUTRAL)
        rs is Resampling.Android -> SignalBadge(c.t(R.string.signal_badge_android), SignalTone.WARN)
        rs == Resampling.Stretch -> SignalBadge(c.t(R.string.signal_badge_stretch), SignalTone.WARN)
        else -> SignalBadge(c.t(R.string.signal_badge_as_needed), SignalTone.NEUTRAL)
    }
    val resampling = when {
        r.casting -> c.t(R.string.pc_stat_rs_cast)
        rs is Resampling.Mochy -> c.t(R.string.signal_value_mochy_rs, kHz(rs.from), kHz(rs.to))
        rs is Resampling.Android -> c.t(R.string.signal_value_android_rs, kHz(rs.from), kHz(rs.to))
        rs == Resampling.Stretch -> c.t(R.string.pc_stat_rs_stretch)
        rs == Resampling.Bypassed -> c.t(R.string.pc_stat_rs_none)
        else -> c.t(R.string.pc_stat_rs_as_needed)
    }
    val streamRate = when (rs) {
        is Resampling.Mochy -> rs.to
        is Resampling.Android -> rs.to
        else -> mixerOutRate(r.input) ?: r.details.outputSampleRate
    }
    return SignalStage(
        icon = R.drawable.graphic_eq,
        title = title,
        badge = badge,
        lines = listOfNotNull(
            c.t(R.string.signal_line_resampling) to resampling,
            c.t(R.string.signal_line_path) to wordsFor(c, r.path(), r.input),
            r.effects.speed.takeIf { it != 1f }?.let { c.t(R.string.pc_stat_speed) to String.format(Locale.US, "%.2f×", it) },
            r.effects.pitch.takeIf { it != 1f }?.let { c.t(R.string.pc_stat_pitch) to c.t(R.string.pc_stat_semitones, String.format(Locale.US, "%+.1f", 12 * log2(it))) },
            streamRate?.takeIf { !r.casting }?.let { c.t(R.string.signal_line_stream_rate) to kHz(it) },
        ),
    )
}

private fun dspStage(c: Context, r: SignalRead): SignalStage {
    val title = c.t(R.string.signal_stage_dsp)
    val off = c.t(R.string.signal_value_off)
    val flatBadge = SignalBadge(c.t(R.string.signal_badge_flat), SignalTone.GOOD)
    // a song only goes out exclusively while every blocker is off, and that road runs no effect at all
    if (r.playing != null) {
        return SignalStage(
            icon = R.drawable.tune,
            title = title,
            badge = flatBadge,
            lines = listOf(
                c.t(R.string.signal_line_equalizer) to off,
                c.t(R.string.pc_stat_effects) to c.t(R.string.signal_value_effects_none),
                c.t(R.string.pc_stat_normalization) to off,
                c.t(R.string.pc_stat_volume) to c.t(R.string.signal_value_untouched),
            ),
        )
    }
    val e = r.effects
    val volume = r.input.playerVolume
    val others = effectsChain(c, e.copy(equalizerBands = null))
    val flat = !r.effectsOn && !e.normalize && volume >= FullVolume && !r.details.dithered
    return SignalStage(
        icon = R.drawable.tune,
        title = title,
        badge = if (flat) flatBadge else SignalBadge(c.t(R.string.signal_badge_active), SignalTone.WARN),
        lines = listOfNotNull(
            c.t(R.string.signal_line_equalizer) to (e.equalizerBands?.let { c.t(R.string.pc_stat_eq_bands, it) } ?: off),
            c.t(R.string.pc_stat_effects) to (others.joinToString(", ").ifEmpty { c.t(R.string.signal_value_effects_none) }),
            c.t(R.string.pc_stat_normalization) to (if (e.normalize) c.t(R.string.pc_stat_on) else off),
            c.t(R.string.pc_stat_volume) to "${(volume * 100).roundToInt()}%",
            c.t(R.string.pc_stat_dither).takeIf { r.details.dithered }?.let { it to c.t(R.string.pc_stat_dither_tpdf) },
        ),
    )
}

private fun outputStage(c: Context, r: SignalRead): SignalStage {
    val title = c.t(R.string.signal_stage_output)
    val playing = r.playing
    if (playing != null) {
        val badge = when {
            r.androidScales -> SignalBadge(c.t(R.string.signal_badge_exclusive), SignalTone.WARN)
            r.lossless && playing.exact && !r.reshaped && playing.resampledFrom == null -> SignalBadge(c.t(R.string.signal_badge_bitperfect), SignalTone.GOOD)
            else -> SignalBadge(c.t(R.string.signal_badge_exclusive), SignalTone.GOOD)
        }
        val rate = kHz(playing.sampleRate)
        // a 24-bit song in a dac's 32-bit slots keeps every bit, the rest is padding
        val stream = if (playing.bits > playing.sourceBits) c.t(R.string.signal_value_stream_padded, rate, playing.sourceBits, playing.bits)
        else c.t(R.string.signal_value_stream, rate, playing.bits)
        return SignalStage(
            icon = R.drawable.speaker_apple,
            title = title,
            badge = badge,
            lines = listOfNotNull(
                c.t(R.string.pc_stat_device) to playing.device,
                c.t(R.string.signal_line_stream) to stream,
                playing.bufferFrames.takeIf { it > 0 }?.let { frames ->
                    c.t(R.string.pc_stat_buffer) to c.t(R.string.signal_value_buffer, frames, frames * 1000 / playing.sampleRate)
                },
                c.t(R.string.pc_stat_volume) to wordsFor(c, r.volume(), r.input),
            ),
        )
    }
    val input = r.input
    val badge = when {
        r.casting -> SignalBadge(c.t(R.string.signal_badge_casting), SignalTone.NEUTRAL)
        r.bluetooth -> SignalBadge(c.t(R.string.signal_badge_bluetooth), SignalTone.WARN)
        else -> SignalBadge(c.t(R.string.signal_badge_shared), SignalTone.NEUTRAL)
    }
    return SignalStage(
        icon = R.drawable.speaker_apple,
        title = title,
        badge = badge,
        lines = listOfNotNull(
            input.castingTo?.let { c.t(R.string.pc_stat_casting_to) to it },
            input.device?.takeIf { !r.casting }?.let { c.t(R.string.pc_stat_device) to c.t(R.string.signal_value_pair, deviceName(c, it), routeName(c, it.kind)) },
            mixerLine(c, input),
            input.passthrough,
            audioTrackLine(c, r.details),
            bufferMsOf(r.details)?.let { c.t(R.string.pc_stat_buffer) to "~$it ms" },
            r.details.underruns.takeIf { it > 0 }?.let { c.t(R.string.pc_stat_underruns) to "$it" },
        ),
    )
}

// one finding in words; the effects list and the passthrough line come already worded
private fun wordsFor(c: Context, found: SignalFound, input: StatsInput): String {
    val a = found.args
    return when (found.finding) {
        SignalFinding.PATH_BIT_PERFECT_USB -> c.t(R.string.signal_path_bitperfect_usb)
        SignalFinding.PATH_DIRECT_USB -> c.t(R.string.signal_path_direct_usb)
        SignalFinding.PATH_DIRECT_LIBUSB -> c.t(R.string.signal_path_direct_libusb)
        SignalFinding.PATH_AAUDIO_USB -> c.t(R.string.signal_path_aaudio_usb)
        SignalFinding.PATH_AAUDIO_DAC -> c.t(R.string.signal_path_aaudio_dac)
        SignalFinding.PATH_MIXER_BIT_PERFECT -> c.t(R.string.signal_path_mixer_bitperfect)
        SignalFinding.PATH_MIXER_SONG_RATE -> c.t(R.string.signal_path_mixer_song_rate)
        SignalFinding.PATH_MIXER -> c.t(R.string.signal_path_mixer)
        SignalFinding.PATH_BLUETOOTH -> c.t(R.string.signal_path_bluetooth)
        SignalFinding.PATH_CASTING -> c.t(R.string.signal_value_casting, a[0])
        SignalFinding.PASSTHROUGH_NOTE -> a[0].toString()
        SignalFinding.SOURCE_LOSSLESS -> if (a.isEmpty()) c.t(R.string.signal_value_lossless) else c.t(R.string.signal_value_lossless_bits, a[0])
        SignalFinding.SOURCE_LOSSY -> c.t(R.string.signal_value_lossy, a[0])
        SignalFinding.SAMPLES_EXACT -> c.t(R.string.signal_value_exact)
        SignalFinding.SAMPLES_UNTOUCHED -> c.t(R.string.signal_value_untouched_after_decode)
        SignalFinding.SAMPLES_ROUNDED -> c.t(R.string.signal_value_rounded)
        SignalFinding.SAMPLES_RESHAPED, SignalFinding.DECODER_RESHAPED -> c.t(R.string.signal_value_reshaped)
        SignalFinding.SAMPLES_CONVERTED -> c.t(R.string.signal_value_converted)
        SignalFinding.DECODER_EXACT -> c.t(R.string.signal_value_decoder_exact)
        SignalFinding.DECODER_CUT -> c.t(R.string.signal_value_cut)
        SignalFinding.SRC_BYPASSED -> c.t(R.string.signal_value_bypassed)
        SignalFinding.SRC_MOCHY -> c.t(R.string.signal_value_mochy_rs, kHz(a[0] as Int), kHz(a[1] as Int))
        SignalFinding.SRC_ANDROID -> c.t(R.string.signal_value_android_rs, kHz(a[0] as Int), kHz(a[1] as Int))
        SignalFinding.SRC_STRETCH -> c.t(R.string.signal_value_stretch)
        SignalFinding.SRC_UNKNOWN -> c.t(R.string.signal_value_as_needed)
        SignalFinding.EFFECTS_NONE -> c.t(R.string.signal_value_effects_none)
        SignalFinding.EFFECTS_ON -> effectsChain(c, input.effects).joinToString(", ")
        SignalFinding.VOLUME_DAC -> c.t(R.string.signal_value_volume_dac)
        SignalFinding.VOLUME_DAC_LEVEL -> c.t(R.string.signal_value_volume_dac_db, String.format(Locale.US, "%.1f", a[0] as Double))
        SignalFinding.VOLUME_FIXED -> c.t(R.string.signal_value_volume_fixed)
        SignalFinding.VOLUME_FULL -> c.t(R.string.signal_value_volume_full)
        SignalFinding.VOLUME_ANDROID_SCALES -> c.t(R.string.signal_value_volume_scaled, a[0])
        SignalFinding.VOLUME_MOCHY -> c.t(R.string.signal_value_volume_mochy, a[0])
        SignalFinding.VOLUME_NORMALIZED -> c.t(R.string.signal_value_volume_normalized)
        SignalFinding.VOLUME_MIXER -> c.t(R.string.signal_value_volume_mixer)
        SignalFinding.DITHERED -> c.t(R.string.pc_stat_dither_tpdf)
        SignalFinding.CLIPPING_CLEAN -> c.t(R.string.signal_value_clean)
        SignalFinding.CLIPPING_IN_RECORDING -> (a[0] as Int).let { c.resources.getQuantityString(R.plurals.signal_value_clips, it, it) }
        SignalFinding.PEAK -> c.t(R.string.signal_value_peak, dbfs(a[0] as Float))
    }
}

// one decimal, and a peak a hair under full scale reads 0.0 rather than -0.0
private fun dbfs(db: Float): String = if (db > -0.05f) "0.0" else String.format(Locale.US, "%.1f", db)

/** whether the chain is worth showing for this output: a usb dac, or anything audio pass took exclusively */
internal fun showsSignalPath(input: StatsInput, pass: PassFacts): Boolean =
    input.device?.kind == AudioOutputs.Kind.USB || pass.status is AudioPass.Status.Playing
