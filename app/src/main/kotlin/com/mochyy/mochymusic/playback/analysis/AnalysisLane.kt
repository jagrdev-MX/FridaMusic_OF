package com.mochyy.mochymusic.playback.analysis

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/** a helper thread that runs [work] over copies of the blocks it's handed, never more than a few blocks behind */
internal class AnalysisLane(name: String, private val work: (samples: FloatArray, frames: Int) -> Unit) {
    private class Block(var samples: FloatArray, var frames: Int)

    private val free = ArrayBlockingQueue<Block>(Depth)
    // room for every block in play and the end marker, so handing one over never waits
    private val ready = ArrayBlockingQueue<Block>(Depth + 1)
    private val end = Block(FloatArray(0), 0)
    @Volatile private var failure: Throwable? = null

    init {
        repeat(Depth) { free.add(Block(FloatArray(0), 0)) }
    }

    private val thread = Thread({ loop() }, name).apply {
        isDaemon = true
        start()
    }

    /** copies the first [values] samples (interleaved, [frames] frames) for the lane; waits only when it's [Depth] blocks behind */
    fun submit(samples: FloatArray, values: Int, frames: Int) {
        var block = free.poll(WaitMs, TimeUnit.MILLISECONDS)
        while (block == null) {
            failure?.let { throw it }
            block = free.poll(WaitMs, TimeUnit.MILLISECONDS)
        }
        if (block.samples.size < values) block.samples = FloatArray(values)
        System.arraycopy(samples, 0, block.samples, 0, values)
        block.frames = frames
        ready.put(block)
    }

    /** waits for everything handed over to be worked through */
    fun finish() {
        ready.put(end)
        thread.join()
        failure?.let { throw it }
    }

    /** the read was dropped halfway: the thread stops without finishing */
    fun close() {
        thread.interrupt()
    }

    private fun loop() {
        // nice 4 like the reading thread: out of the background group, under the ui
        runCatching { android.os.Process.setThreadPriority(4) }
        try {
            while (true) {
                val block = ready.take()
                if (block === end) return
                work(block.samples, block.frames)
                free.put(block)
            }
        } catch (_: InterruptedException) {
        } catch (error: Throwable) {
            failure = error
        }
    }

    private companion object {
        const val Depth = 4
        const val WaitMs = 50L
    }
}
