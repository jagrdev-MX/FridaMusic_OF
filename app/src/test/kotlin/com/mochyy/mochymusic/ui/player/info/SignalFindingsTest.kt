package com.mochyy.mochymusic.ui.player.info

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import com.mochyy.mochymusic.constants.AudioPassMode
import com.mochyy.mochymusic.playback.StreamDetails
import com.mochyy.mochymusic.playback.audio.AudioOutputs
import com.mochyy.mochymusic.playback.audio.pass.AudioPass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** the signal path check only says 100 when nothing changed a bit, and names what did */
class SignalFindingsTest {

    private val usbDac = AudioOutputs.Device(id = 7, type = 11, name = "KA3", kind = AudioOutputs.Kind.USB, isActive = true, isChosen = false)
    private val speaker = AudioOutputs.Device(id = 2, type = 2, name = "", kind = AudioOutputs.Kind.PHONE, isActive = true, isChosen = false)
    private val earbuds = AudioOutputs.Device(id = 9, type = 8, name = "Buds", kind = AudioOutputs.Kind.BLUETOOTH, isActive = true, isChosen = false)

    private val hiResFlac = StreamDetails(
        sampleMime = MimeTypes.AUDIO_FLAC,
        sampleRate = 96_000,
        channels = 2,
        sourceBitDepth = 24,
        decodedEncoding = C.ENCODING_PCM_FLOAT,
        decodedSampleRate = 96_000,
        decodedChannels = 2,
    )

    private val opus = StreamDetails(
        sampleMime = MimeTypes.AUDIO_OPUS,
        sampleRate = 48_000,
        channels = 2,
        decodedEncoding = C.ENCODING_PCM_16BIT,
        decodedSampleRate = 48_000,
        decodedChannels = 2,
    )

    private fun input(
        details: StreamDetails = hiResFlac,
        device: AudioOutputs.Device? = usbDac,
        effects: EffectsSnapshot = EffectsSnapshot(),
        playerVolume: Float = 1f,
        mixer: AudioOutputs.Mixer? = null,
        castingTo: String? = null,
        passthrough: Pair<String, String>? = null,
    ) = StatsInput(
        mediaId = "song",
        details = details,
        facts = null,
        youtubeFormat = null,
        from = null,
        durationMs = 240_000,
        playerVolume = playerVolume,
        decoderHardware = false,
        device = device,
        mixer = mixer,
        systemMixerRate = 48_000,
        castingTo = castingTo,
        effects = effects,
        passthrough = passthrough,
    )

    private fun playing(mode: AudioPassMode, exact: Boolean = true, lossless: Boolean = true, bits: Int = 24) =
        AudioPass.Status.Playing(mode, "KA3", 96_000, bits, bits, lossless, exact)

    private fun SignalVerdict.has(finding: SignalFinding) = found.any { it.finding == finding }

    @Test
    fun `a lossless song through android's bit-perfect usb output scores 100`() {
        val verdict = findSignal(input(), PassFacts(playing(AudioPassMode.BIT_PERFECT)), AudioPass.Levels(-3.3f, 0))
        assertEquals(100, verdict.score)
        assertTrue(verdict.has(SignalFinding.PATH_BIT_PERFECT_USB))
        assertTrue(verdict.has(SignalFinding.SAMPLES_EXACT))
        assertTrue(verdict.has(SignalFinding.VOLUME_DAC))
        assertTrue(verdict.has(SignalFinding.CLIPPING_CLEAN))
        assertTrue(verdict.found.none { it.finding.tone == SignalTone.WARN || it.finding.tone == SignalTone.BAD })
    }

    @Test
    fun `mochy's own usb driver is perfect too, with the dac's own volume`() {
        val verdict = findSignal(input(), PassFacts(playing(AudioPassMode.DIRECT_USB), dacVolumeDb = -12.0), null)
        assertEquals(100, verdict.score)
        assertTrue(verdict.has(SignalFinding.VOLUME_DAC_LEVEL))
    }

    @Test
    fun `aaudio below full phone volume is never called perfect`() {
        val verdict = findSignal(input(), PassFacts(playing(AudioPassMode.EXCLUSIVE_USB), androidVolume = 0.6f), null)
        assertTrue(verdict.score < 100)
        val volume = verdict.found.first { it.finding.aspect == SignalAspect.VOLUME }
        assertEquals(SignalFinding.VOLUME_ANDROID_SCALES, volume.finding)
        assertEquals(listOf<Any>(60), volume.args)
    }

    @Test
    fun `aaudio at full phone volume stays perfect`() {
        val verdict = findSignal(input(), PassFacts(playing(AudioPassMode.EXCLUSIVE_DAC), androidVolume = 1f), null)
        assertEquals(100, verdict.score)
        assertTrue(verdict.has(SignalFinding.VOLUME_FULL))
    }

    @Test
    fun `samples the decoder rounded cost points even on an exclusive output`() {
        val verdict = findSignal(input(), PassFacts(playing(AudioPassMode.BIT_PERFECT, exact = false)), null)
        assertTrue(verdict.has(SignalFinding.SAMPLES_ROUNDED))
        assertTrue(verdict.score < 100)
    }

    @Test
    fun `a lossless song the decoder handed over at another rate is not exact`() {
        val resampled = hiResFlac.copy(decodedSampleRate = 48_000)
        val verdict = findSignal(input(details = resampled), PassFacts(playing(AudioPassMode.BIT_PERFECT)), null)
        assertTrue(verdict.has(SignalFinding.SAMPLES_RESHAPED))
        assertFalse(verdict.has(SignalFinding.SAMPLES_EXACT))
    }

    @Test
    fun `a 24-bit file cut to 16-bit by the decoder is caught on the normal path`() {
        val cut = hiResFlac.copy(decodedEncoding = C.ENCODING_PCM_16BIT)
        val verdict = findSignal(input(details = cut), PassFacts(), null)
        assertTrue(verdict.has(SignalFinding.DECODER_CUT))
    }

    @Test
    fun `the speaker's 48 khz mixer resamples a 44_1 khz song`() {
        val cd = hiResFlac.copy(sampleRate = 44_100, decodedSampleRate = 44_100, sourceBitDepth = 16, decodedEncoding = C.ENCODING_PCM_16BIT)
        val verdict = findSignal(input(details = cd, device = speaker), PassFacts(), null)
        val src = verdict.found.first { it.finding.aspect == SignalAspect.RESAMPLING }
        assertEquals(SignalFinding.SRC_ANDROID, src.finding)
        assertEquals(listOf<Any>(44_100, 48_000), src.args)
        assertTrue(verdict.has(SignalFinding.PATH_MIXER))
        assertTrue(verdict.score < 100)
    }

    @Test
    fun `a dac mixer locked to the song's rate spares it android's resampler`() {
        val mixer = AudioOutputs.Mixer(deviceName = "KA3", sampleRate = 96_000, encoding = 4, bitPerfect = false)
        val verdict = findSignal(input(mixer = mixer), PassFacts(), null)
        assertTrue(verdict.has(SignalFinding.SRC_BYPASSED))
        assertTrue(verdict.has(SignalFinding.PATH_MIXER_SONG_RATE))
    }

    @Test
    fun `a lossy song sent exclusively is untouched but still lossy`() {
        val verdict = findSignal(input(details = opus), PassFacts(playing(AudioPassMode.DIRECT_USB, lossless = false, bits = 16)), null)
        assertTrue(verdict.has(SignalFinding.SAMPLES_UNTOUCHED))
        assertTrue(verdict.has(SignalFinding.SOURCE_LOSSY))
        assertEquals(100 - SignalFinding.SOURCE_LOSSY.cost, verdict.score)
    }

    @Test
    fun `effects, mochy's volume and dither all show up on the normal path`() {
        val dithered = hiResFlac.copy(dithered = true)
        val verdict = findSignal(
            input(details = dithered, effects = EffectsSnapshot(equalizerBands = 10), playerVolume = 0.8f),
            PassFacts(),
            null,
        )
        assertTrue(verdict.has(SignalFinding.EFFECTS_ON))
        assertTrue(verdict.has(SignalFinding.VOLUME_MOCHY))
        assertTrue(verdict.has(SignalFinding.DITHERED))
    }

    @Test
    fun `clipped spots in the recording are reported without blaming the path`() {
        val verdict = findSignal(input(), PassFacts(playing(AudioPassMode.BIT_PERFECT)), AudioPass.Levels(0f, 12))
        val clipping = verdict.found.first { it.finding.aspect == SignalAspect.CLIPPING }
        assertEquals(SignalFinding.CLIPPING_IN_RECORDING, clipping.finding)
        assertEquals(listOf<Any>(12), clipping.args)
        assertEquals(100, verdict.score)
    }

    @Test
    fun `bluetooth always re-encodes`() {
        val verdict = findSignal(input(device = earbuds), PassFacts(), null)
        val path = verdict.found.first { it.finding.aspect == SignalAspect.PATH }
        assertEquals(SignalFinding.PATH_BLUETOOTH, path.finding)
        assertEquals(SignalTone.BAD, path.finding.tone)
    }

    @Test
    fun `casting only reports the path and the source`() {
        val verdict = findSignal(input(castingTo = "Living room"), PassFacts(), null)
        assertEquals(listOf(SignalAspect.PATH, SignalAspect.SOURCE), verdict.found.map { it.finding.aspect })
    }

    @Test
    fun `native mode names the way it really took, and stays perfect when the dac takes the rate`() {
        val viaDriver = playing(AudioPassMode.NATIVE).copy(via = AudioPassMode.DIRECT_USB)
        val verdict = findSignal(input(), PassFacts(viaDriver, dacVolumeDb = -20.0), null)
        assertTrue(verdict.has(SignalFinding.PATH_DIRECT_USB))
        assertTrue(verdict.has(SignalFinding.VOLUME_DAC_LEVEL))
        assertEquals(100, verdict.score)
    }

    @Test
    fun `a song mochy's filter converted is never called exact or perfect`() {
        val converted = playing(AudioPassMode.NATIVE).copy(via = AudioPassMode.BIT_PERFECT, sampleRate = 176_400, resampledFrom = 352_800)
        val verdict = findSignal(input(details = hiResFlac.copy(sampleRate = 352_800, decodedSampleRate = 352_800)), PassFacts(converted), null)
        assertTrue(verdict.has(SignalFinding.SAMPLES_CONVERTED))
        assertFalse(verdict.has(SignalFinding.SAMPLES_EXACT))
        val src = verdict.found.first { it.finding.aspect == SignalAspect.RESAMPLING }
        assertEquals(SignalFinding.SRC_MOCHY, src.finding)
        assertEquals(listOf<Any>(352_800, 176_400), src.args)
        assertTrue(verdict.score < 100)
    }

    @Test
    fun `native mode through an aaudio stream still minds the phone's volume`() {
        val viaAAudio = playing(AudioPassMode.NATIVE).copy(via = AudioPassMode.EXCLUSIVE_USB)
        val verdict = findSignal(input(), PassFacts(viaAAudio, androidVolume = 0.5f), null)
        assertTrue(verdict.has(SignalFinding.VOLUME_ANDROID_SCALES))
    }

    @Test
    fun `the passthrough reason rides along on the normal path at no cost`() {
        val verdict = findSignal(input(passthrough = "Passthrough" to "Waiting until these are off: Equalizer"), PassFacts(), null)
        val note = verdict.found.first { it.finding == SignalFinding.PASSTHROUGH_NOTE }
        assertEquals(listOf<Any>("Waiting until these are off: Equalizer"), note.args)
        assertEquals(0, note.finding.cost)
    }
}
