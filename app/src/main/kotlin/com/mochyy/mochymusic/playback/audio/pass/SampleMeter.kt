// SampleMeter.kt

package com.mochyy.mochymusic.playback.audio.pass

/** the loudest sample and the clipped spots of what goes to the dac; samples arrive lined up at the top of 32 bits */
internal class SampleMeter {

    /** the largest magnitude so far, where 2^31 is full scale */
    var peak = 0L
        private set

    /** stretches of three or more full-scale samples in a row on one channel, the usual mark of a clipped master */
    var clips = 0
        private set

    private var runs = IntArray(2)

    fun reset() {
        peak = 0L
        clips = 0
        runs.fill(0)
    }

    fun take(sample: Int, channel: Int, ceiling: Int) {
        val magnitude = if (sample < 0) -sample.toLong() else sample.toLong()
        if (magnitude > peak) peak = magnitude
        if (channel >= runs.size) runs = runs.copyOf(channel + 1)
        if (sample >= ceiling || sample == Int.MIN_VALUE) {
            // counted once, on the sample that makes the stretch long enough
            if (++runs[channel] == ClipRun) clips++
        } else {
            runs[channel] = 0
        }
    }

    companion object {
        const val ClipRun = 3

        /** the largest positive sample a depth holds, lined up at the top of 32 bits */
        fun ceilingFor(bits: Int): Int = if (bits >= 32) Int.MAX_VALUE else ((1 shl (bits - 1)) - 1) shl (32 - bits)
    }
}
