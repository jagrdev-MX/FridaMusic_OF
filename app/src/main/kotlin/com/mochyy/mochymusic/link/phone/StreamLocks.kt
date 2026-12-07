// StreamLocks.kt

package com.mochyy.mochymusic.link.phone

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// keeps the wi-fi and the cpu awake while a paired device pulls a song from this phone, or a sleeping phone's wi-fi power saving slows the stream until it stalls
internal class StreamLocks(context: Context, private val scope: CoroutineScope) {
    // high perf is what media3 holds for network playback too; low latency only works with the screen on, which is exactly when it isn't needed
    @Suppress("DEPRECATION")
    private val wifi: WifiManager.WifiLock? = runCatching {
        (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, LockTag)
            .apply { setReferenceCounted(false) }
    }.getOrNull()

    private val cpu: PowerManager.WakeLock? = runCatching {
        (context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, LockTag)
            .apply { setReferenceCounted(false) }
    }.getOrNull()

    private var letGo: Job? = null

    // a piece of a song is going out; both locks stay a little past the last piece, since the other side asks for the next one every few seconds
    @SuppressLint("WakelockTimeout")
    @Synchronized
    fun touch() {
        runCatching { if (wifi?.isHeld == false) wifi.acquire() }
        // timed too, so a crash between pieces can never keep the phone awake for good
        runCatching { cpu?.acquire(HoldMs * 2) }
        letGo?.cancel()
        letGo = scope.launch {
            delay(HoldMs)
            release()
        }
    }

    @Synchronized
    fun release() {
        letGo?.cancel()
        letGo = null
        runCatching { if (wifi?.isHeld == true) wifi.release() }
        runCatching { if (cpu?.isHeld == true) cpu.release() }
    }

    private companion object {
        const val LockTag = "mochy:link-stream"
        const val HoldMs = 45_000L
    }
}
