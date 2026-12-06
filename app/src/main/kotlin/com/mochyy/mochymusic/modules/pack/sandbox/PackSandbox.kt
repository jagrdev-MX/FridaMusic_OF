// mochy's line to the pack sandbox: binds the isolated service once, waits for it off the main thread, and counts restarts so providers know to load again

package com.mochyy.mochymusic.modules.pack.sandbox

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.Process
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal object PackSandbox {

    /** loading code from memory only exists on android 8 and newer, so older phones can't run community code at all */
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= 26

    private const val ConnectTimeoutMs = 8_000L

    private val lock = ReentrantLock()
    private val connected = lock.newCondition()
    private var appContext: Context? = null
    private var bound = false
    private var service: ISandbox? = null
    private var generation = 0
    // which start of the sandbox each pack's code went into, so a restart loads it once more
    private val loadedIn = HashMap<String, Int>()
    private val activeCalls = java.util.concurrent.atomic.AtomicInteger(0)
    private val connectionThread by lazy {
        java.util.concurrent.ThreadPoolExecutor(
            1,
            1,
            30L,
            TimeUnit.SECONDS,
            java.util.concurrent.LinkedBlockingQueue(),
        ) { Thread(it, "PackSandbox").apply { isDaemon = true } }.apply { allowCoreThreadTimeOut(true) }
    }

    /** true inside the sandbox process itself, where none of mochy's normal start-up may run */
    fun isSandboxProcess(): Boolean =
        if (Build.VERSION.SDK_INT >= 28) Process.isIsolated() else Process.myUid() % 100_000 in 90_000..99_999

    /** starts the sandbox early, so the first community provider rarely has to wait for it */
    fun warm(context: Context) {
        lock.withLock { bindLocked(context) }
    }

    /** marks an active ipc call so background trim never tears the sandbox down mid-request */
    fun beginCall() {
        activeCalls.incrementAndGet()
    }

    fun endCall() {
        if (activeCalls.decrementAndGet() < 0) activeCalls.set(0)
    }

    /** unbinds the isolated sandbox process while idle so android can reclaim its ram in background */
    fun unbindIfIdle() {
        if (activeCalls.get() > 0) return
        lock.withLock {
            if (!bound || activeCalls.get() > 0) return
            val app = appContext ?: return
            service = null
            bound = false
            synchronized(loadedIn) { loadedIn.clear() }
            runCatching { app.unbindService(connection) }
        }
    }

    /** the running sandbox and which start of it this is; throws when it doesn't come up in time */
    fun connect(context: Context): Pair<ISandbox, Int> {
        lock.withLock {
            bindLocked(context)
            service?.let { return it to generation }
            // before android 10 the connection is handed over on the main thread, so waiting there would wait forever
            if (Build.VERSION.SDK_INT < 29 && Looper.myLooper() == Looper.getMainLooper()) throw IOException("The pack sandbox is still starting")
            var left = TimeUnit.MILLISECONDS.toNanos(ConnectTimeoutMs)
            while (true) {
                service?.let { return it to generation }
                if (left <= 0) throw IOException("The pack sandbox didn't start")
                left = connected.awaitNanos(left)
            }
        }
    }

    /** the sandbox only if it's still the same start, for calls like cancel that make no sense after a restart */
    fun current(started: Int): ISandbox? = lock.withLock { service?.takeIf { generation == started } }

    /** puts a pack's code into this start of the sandbox, once */
    fun ensureLoaded(service: ISandbox, started: Int, packKey: String, dex: () -> List<ByteArray>) {
        synchronized(loadedIn) {
            if (loadedIn[packKey] == started) return
            service.loadPack(packKey, dex().map(Blob::of).toTypedArray())
            loadedIn[packKey] = started
        }
    }

    private fun bindLocked(context: Context) {
        if (bound) return
        val app = context.applicationContext.also { appContext = it }
        val intent = Intent(app, PackSandboxService::class.java)
        bound = if (Build.VERSION.SDK_INT >= 29) {
            app.bindService(intent, Context.BIND_AUTO_CREATE, connectionThread, connection)
        } else {
            app.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder) {
            lock.withLock {
                service = ISandbox.Stub.asInterface(binder)
                generation++
                connected.signalAll()
            }
        }

        // while we stay bound android starts it again by itself and onServiceConnected says so
        override fun onServiceDisconnected(name: ComponentName?) {
            lock.withLock { service = null }
        }

        // this binding can't come back, so the next call binds from scratch
        override fun onBindingDied(name: ComponentName?) {
            lock.withLock {
                service = null
                bound = false
                runCatching { appContext?.unbindService(this) }
            }
        }
    }
}
