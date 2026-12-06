package com.mochyy.mochymusic.playback.audio.pass

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** checks pcm container packing for audio pass, including non-finite decoder samples */
class PassPcmTest {

    @Test
    fun `float non-finite samples turn into silence instead of crashing`() {
        val input = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        input.putFloat(Float.NaN)
        input.putFloat(Float.POSITIVE_INFINITY)
        input.putFloat(Float.NEGATIVE_INFINITY)
        input.putFloat(0.5f)
        input.flip()

        val output = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        val exact = PassPcm.convert(input, C.ENCODING_PCM_FLOAT, channels = 2, sourceBits = 24, outBits = 32, output = output, muted = false)
        output.flip()

        assertTrue(exact)
        assertEquals(0, output.int)
        assertEquals(0, output.int)
        assertEquals(0, output.int)
        assertEquals(0x40000000, output.int)
    }

    @Test
    fun `float packing flags non-integer depth steps as not bit-exact`() {
        val input = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        input.putFloat(0.1234567f)
        input.putFloat(-0.7654321f)
        input.flip()

        val output = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        val exact = PassPcm.convert(input, C.ENCODING_PCM_FLOAT, channels = 2, sourceBits = 16, outBits = 16, output = output, muted = false)
        assertFalse(exact)
    }

    @Test
    fun `16-bit pcm packs cleanly into 24-bit and mutes to zero when asked`() {
        val input = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        input.putShort(0x1234)
        input.putShort((-0x1234).toShort())
        input.flip()

        val output = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
        assertTrue(PassPcm.convert(input, C.ENCODING_PCM_16BIT, channels = 2, sourceBits = 16, outBits = 24, output = output, muted = false))
        output.flip()
        assertEquals(0x00, output.get().toInt() and 0xff)
        assertEquals(0x34, output.get().toInt() and 0xff)
        assertEquals(0x12, output.get().toInt() and 0xff)

        input.rewind()
        output.clear()
        assertTrue(PassPcm.convert(input, C.ENCODING_PCM_16BIT, channels = 2, sourceBits = 16, outBits = 24, output = output, muted = true))
        output.flip()
        repeat(6) { assertEquals(0, output.get().toInt()) }
    }

    @Test
    fun `meter finds the peak and counts each clipped stretch once per channel`() {
        // left sits at full scale four samples running, then three at the bottom; right only reaches half
        val frames = listOf(
            32767 to 16384, 32767 to 0, 32767 to 0, 32767 to -16384,
            0 to 0, -32768 to 0, -32768 to 0, -32768 to 0,
        )
        val input = ByteBuffer.allocate(frames.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        frames.forEach { (left, right) ->
            input.putShort(left.toShort())
            input.putShort(right.toShort())
        }
        input.flip()
        val output = ByteBuffer.allocate(frames.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        val meter = SampleMeter()

        assertTrue(PassPcm.convert(input, C.ENCODING_PCM_16BIT, channels = 2, sourceBits = 16, outBits = 16, output = output, muted = false, meter = meter))
        assertEquals(2, meter.clips)
        assertEquals(1L shl 31, meter.peak)
    }

    @Test
    fun `two full-scale samples in a row aren't a clip, and a muted song is still measured`() {
        val input = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        input.putShort(32767)
        input.putShort(32767)
        input.putShort(100)
        input.putShort((-16384).toShort())
        input.flip()
        val meter = SampleMeter()

        PassPcm.convert(input, C.ENCODING_PCM_16BIT, channels = 1, sourceBits = 16, outBits = 16, output = ByteBuffer.allocate(8), muted = true, meter = meter)
        assertEquals(0, meter.clips)
        assertEquals(0x7FFF0000L, meter.peak)
    }

    @Test
    fun `24-bit float at full scale counts against the song's own ceiling`() {
        // the top 24-bit step, 8388607/8388608, which a float holds exactly
        val top = (8_388_607.0 / 8_388_608.0).toFloat()
        val input = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        repeat(3) { input.putFloat(top) }
        input.flip()
        val meter = SampleMeter()

        assertTrue(PassPcm.convert(input, C.ENCODING_PCM_FLOAT, channels = 1, sourceBits = 24, outBits = 32, output = ByteBuffer.allocate(12), muted = false, meter = meter))
        assertEquals(1, meter.clips)
        assertEquals(SampleMeter.ceilingFor(24).toLong(), meter.peak)
    }

    @Test
    fun `a float past full scale was never a 24-bit step, so it isn't exact`() {
        val input = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        input.putFloat(1f)
        input.flip()

        assertFalse(PassPcm.convert(input, C.ENCODING_PCM_FLOAT, channels = 1, sourceBits = 24, outBits = 24, output = ByteBuffer.allocate(3), muted = false))
    }

    @Test
    fun `planes for the filter keep every 24-bit step and feed the meter`() {
        val input = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
        // 0x7fffff then -0x800000, the two ends of 24 bits, packed little-endian
        input.put(0xff.toByte()); input.put(0xff.toByte()); input.put(0x7f)
        input.put(0); input.put(0); input.put(0x80.toByte())
        input.flip()
        val planes = Array(1) { FloatArray(2) }
        val meter = SampleMeter()

        PassPcm.toPlanes(input, C.ENCODING_PCM_24BIT, channels = 1, sourceBits = 24, frames = 2, planes = planes, meter = meter)
        assertEquals(8_388_607 / 8_388_608.0, planes[0][0].toDouble(), 0.0)
        assertEquals(-1.0, planes[0][1].toDouble(), 0.0)
        assertEquals(1L shl 31, meter.peak)
    }

    @Test
    fun `filtered planes come back within one dither step, held at full scale and silent when muted`() {
        val planes = arrayOf(floatArrayOf(0.25f, 1.5f, -2f, Float.NaN))
        val output = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        PassPcm.fromPlanes(planes, frames = 4, channels = 1, outBits = 32, output = output, muted = false, dither = PassPcm.Tpdf())
        output.flip()
        val quarter = output.int shr 8
        assertTrue(kotlin.math.abs(quarter - 2_097_152) <= 1)
        assertEquals(SampleMeter.ceilingFor(24), output.int)
        assertEquals(Int.MIN_VALUE, output.int)
        assertEquals(0, output.int)

        output.clear()
        PassPcm.fromPlanes(planes, frames = 4, channels = 1, outBits = 32, output = output, muted = true, dither = PassPcm.Tpdf())
        output.flip()
        repeat(4) { assertEquals(0, output.int) }
    }

    @Test
    fun `ceilings sit at the top of 32 bits`() {
        assertEquals(0x7FFF0000, SampleMeter.ceilingFor(16))
        assertEquals(0x7FFFFF00, SampleMeter.ceilingFor(24))
        assertEquals(Int.MAX_VALUE, SampleMeter.ceilingFor(32))
    }
}
