package com.mochyy.mochymusic.playback.analysis

import kotlin.math.abs

/** itu-r bs.1770-4 annex 2 true peak: 4x oversampling through the standard's 48-tap polyphase filter */
internal class TruePeakMeter {
    // the last 12 samples twice over, so the filter always reads one straight run without wrapping
    private val history = FloatArray(Taps * 2)
    private var head = 0

    var peak = 0f
        private set
    var peakAt = 0L
        private set
    var overs = 0L
        private set

    /** one channel's samples, every [stride]th from [offset], the first being song sample [startIndex] */
    fun add(samples: FloatArray, offset: Int, stride: Int, frames: Int, startIndex: Long) {
        var i = offset
        for (f in 0 until frames) {
            val x = samples[i]
            i += stride
            head = if (head == 0) Taps - 1 else head - 1
            history[head] = x
            history[head + Taps] = x
            for (phase in 0 until 4) {
                val coefficients = Phases[phase]
                var y = 0f
                for (t in 0 until Taps) y += coefficients[t] * history[head + t]
                val level = abs(y)
                if (level > 1f) overs++
                if (level > peak) {
                    peak = level
                    // the filter runs half its length behind the input
                    peakAt = (startIndex + f - Taps / 2).coerceAtLeast(0L)
                }
            }
        }
    }

    private companion object {
        const val Taps = 12

        // the standard's table, phase by phase, newest sample first
        val Phases = arrayOf(
            floatArrayOf(0.0017089843750f, 0.0109863281250f, -0.0196533203125f, 0.0332031250000f, -0.0594482421875f, 0.1373291015625f, 0.9721679687500f, -0.1022949218750f, 0.0476074218750f, -0.0266113281250f, 0.0148925781250f, -0.0083007812500f),
            floatArrayOf(-0.0291748046875f, 0.0292968750000f, -0.0517578125000f, 0.0891113281250f, -0.1665039062500f, 0.4650878906250f, 0.7797851562500f, -0.2003173828125f, 0.1015625000000f, -0.0582275390625f, 0.0330810546875f, -0.0189208984375f),
            floatArrayOf(-0.0189208984375f, 0.0330810546875f, -0.0582275390625f, 0.1015625000000f, -0.2003173828125f, 0.7797851562500f, 0.4650878906250f, -0.1665039062500f, 0.0891113281250f, -0.0517578125000f, 0.0292968750000f, -0.0291748046875f),
            floatArrayOf(-0.0083007812500f, 0.0148925781250f, -0.0266113281250f, 0.0476074218750f, -0.1022949218750f, 0.9721679687500f, 0.1373291015625f, -0.0594482421875f, 0.0332031250000f, -0.0196533203125f, 0.0109863281250f, 0.0017089843750f),
        )
    }
}
