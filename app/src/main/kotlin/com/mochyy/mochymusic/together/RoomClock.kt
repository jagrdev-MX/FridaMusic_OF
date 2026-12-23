// the room server's clock on this phone: the gap between the two, worked out from pings with the quickest replies trusted most

package com.mochyy.mochymusic.together

import android.os.SystemClock

class RoomClock {
    @Volatile private var offset: Long? = null
    private var bestRoundTrip = Long.MAX_VALUE

    fun reset() {
        offset = null
        bestRoundTrip = Long.MAX_VALUE
    }

    val ready: Boolean get() = offset != null

    // rough initial offset from welcome so playback sync works before the first ping returns
    fun seed(serverNow: Long) {
        if (offset == null) offset = serverNow - SystemClock.elapsedRealtime()
    }

    /** A pong: [sentAt] is when this phone sent the ping (its own clock), [serverAt] when the server answered. */
    fun sample(sentAt: Long, serverAt: Long) {
        val now = SystemClock.elapsedRealtime()
        val roundTrip = now - sentAt
        // a reply that took over two seconds says more about the network than the clock
        if (roundTrip < 0 || roundTrip > 2_000) return
        val guess = serverAt + roundTrip / 2 - now
        val current = offset
        offset = when {
            current == null || roundTrip < bestRoundTrip -> guess
            // a slower reply only nudges it, so one bad ping can't shift the whole room
            roundTrip <= bestRoundTrip + 40 -> (current * 3 + guess) / 4
            else -> current
        }
        if (roundTrip < bestRoundTrip) bestRoundTrip = roundTrip
    }

    /** Server time right now, or null before the first ping came back. */
    fun serverNow(): Long? = offset?.let { SystemClock.elapsedRealtime() + it }

    /** This phone's elapsed-realtime moment that matches [serverMs]. */
    fun localAt(serverMs: Long): Long? = offset?.let { serverMs - it }
}
