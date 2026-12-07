// mochy's end of one community provider that lives in the sandbox: every call crosses the binder, and after a sandbox restart the pack goes back in first

package com.mochyy.mochymusic.modules.pack.sandbox

import android.content.Context
import com.mochyy.mochymusic.module.bridge.shared.BridgeReply
import com.mochyy.mochymusic.module.bridge.shared.HostBridge
import com.mochyy.mochymusic.module.bridge.shared.ModuleBridge
import java.util.concurrent.atomic.AtomicBoolean

internal class SandboxBridge(
    private val context: Context,
    private val packKey: String,
    private val dex: () -> List<ByteArray>,
) : ModuleBridge {

    private var handle = 0
    private var started = -1
    private var entry: String? = null
    private var host: HostServer? = null

    override fun open(entry: String): String {
        val (service, handle) = live()
        val about = call { service.open(handle, entry).text() }
        this.entry = entry
        return about
    }

    override fun attach(host: HostBridge) {
        val server = HostServer(host)
        val (service, handle) = live()
        call { service.attach(handle, server) }
        this.host = server
    }

    override fun ask(method: String, args: String): String {
        PackSandbox.beginCall()
        return try {
            val (service, handle) = live()
            call { service.ask(handle, method, Blob.of(args)).text() }
        } finally {
            PackSandbox.endCall()
        }
    }

    override fun start(id: Long, method: String, args: String, data: ByteArray?, reply: BridgeReply) {
        PackSandbox.beginCall()
        val once = ReplyServer(reply, onFinish = PackSandbox::endCall)
        runCatching {
            val (service, handle) = live()
            service.start(handle, id, method, Blob.of(args), data?.let(Blob::of), once)
        }.onFailure { once.failed(it.message ?: Stopped) }
    }

    override fun cancel(id: Long) {
        runCatching { PackSandbox.current(started)?.cancel(handle, id) }
    }

    override fun close() {
        runCatching { PackSandbox.current(started)?.close(handle) }
    }

    // the sandbox as it is now; after a restart the pack's code goes back in and this provider is opened and attached again
    @Synchronized
    private fun live(): Pair<ISandbox, Int> {
        val (service, now) = PackSandbox.connect(context)
        if (now != started) {
            call { PackSandbox.ensureLoaded(service, now, packKey, dex) }
            handle = call { service.newBridge(packKey) }
            entry?.let { e -> call { service.open(handle, e) } }
            host?.let { h -> call { service.attach(handle, h) } }
            started = now
        }
        return service to handle
    }

    // a dead or misbehaving sandbox fails the call the same way a provider failing in mochy's own process would
    private inline fun <T> call(block: () -> T): T = try {
        block()
    } catch (e: IllegalStateException) {
        throw e
    } catch (e: Exception) {
        throw IllegalStateException(e.message ?: Stopped)
    }

    // what the sandbox may ask of mochy; anything it sends back is treated as untrusted
    private class HostServer(private val host: HostBridge) : ISandboxHost.Stub() {
        override fun get(key: String): Blob? = guard { host.get(key)?.let(Blob::of) }

        override fun set(key: String, value: Blob?) = guard { host.set(key, value?.text()) }

        override fun http(head: Blob, body: Blob?): Blob = guard { Blob.of(HttpFrame.encode(host.http(head.text(), body?.read()))) }

        override fun log(message: String) {
            runCatching { host.log(message.take(4000)) }
        }

        // binder only carries a few exception types, anything else thrown here would crash mochy itself
        private inline fun <T> guard(block: () -> T): T = try {
            block()
        } catch (e: Throwable) {
            throw IllegalStateException(e.message ?: e.javaClass.simpleName)
        }
    }

    // a provider in the sandbox could answer twice or keep stepping after it's done; only its first ending counts
    private class ReplyServer(
        private val reply: BridgeReply,
        private val onFinish: () -> Unit = {},
    ) : ISandboxReply.Stub() {
        private val finished = AtomicBoolean(false)

        override fun step(json: Blob) {
            if (!finished.get()) runCatching { reply.step(json.text()) }
        }

        override fun done(json: Blob) {
            if (!finished.compareAndSet(false, true)) return
            try {
                // an answer we can't read still has to end the call, or whoever asked waits forever
                val text = runCatching { json.text() }.getOrElse {
                    runCatching { reply.failed(it.message ?: "The pack sent a broken answer") }
                    return
                }
                runCatching { reply.done(text) }
            } finally {
                onFinish()
            }
        }

        override fun failed(message: String) {
            if (!finished.compareAndSet(false, true)) return
            try {
                runCatching { reply.failed(message.take(4000)) }
            } finally {
                onFinish()
            }
        }
    }

    private companion object {
        const val Stopped = "The pack sandbox stopped"
    }
}
