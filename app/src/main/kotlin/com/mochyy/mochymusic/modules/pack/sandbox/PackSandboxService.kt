// the locked room community packs run in: an isolated process with no files, no keys and no network, holding only what mochy hands across the binder

package com.mochyy.mochymusic.modules.pack.sandbox

import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.mochyy.mochymusic.module.bridge.BridgeOnlyParent
import com.mochyy.mochymusic.module.bridge.BridgedModule
import com.mochyy.mochymusic.module.bridge.shared.BridgeReply
import com.mochyy.mochymusic.module.bridge.shared.BridgeResponse
import com.mochyy.mochymusic.module.bridge.shared.HostBridge
import com.mochyy.mochymusic.module.bridge.shared.ModuleBridge
import dalvik.system.InMemoryDexClassLoader
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class PackSandboxService : Service() {

    private val loaders = ConcurrentHashMap<String, ClassLoader>()
    private val bridges = ConcurrentHashMap<Int, ModuleBridge>()
    private val handles = AtomicInteger()

    private val binder = object : ISandbox.Stub() {
        override fun loadPack(packKey: String, dex: Array<Blob>) = guard {
            loaders.getOrPut(packKey) { loaderFor(dex.map { ByteBuffer.wrap(it.read()) }) }
            Unit
        }

        override fun newBridge(packKey: String): Int = guard {
            val loader = loaders[packKey] ?: throw IllegalStateException("That pack isn't loaded")
            val bridge = loader.loadClass(BridgedModule.ModuleSideClass).getDeclaredConstructor().newInstance() as ModuleBridge
            handles.incrementAndGet().also { bridges[it] = bridge }
        }

        override fun open(bridge: Int, entry: String): Blob = guard { Blob.of(bridgeOf(bridge).open(entry)) }

        override fun attach(bridge: Int, host: ISandboxHost) = guard { bridgeOf(bridge).attach(RemoteHost(host)) }

        override fun ask(bridge: Int, method: String, args: Blob): Blob = guard { Blob.of(bridgeOf(bridge).ask(method, args.text())) }

        override fun start(bridge: Int, id: Long, method: String, args: Blob, data: Blob?, reply: ISandboxReply) {
            val answer = RemoteReply(reply)
            runCatching { bridgeOf(bridge).start(id, method, args.text(), data?.read(), answer) }
                .onFailure { answer.failed(it.message ?: it.javaClass.simpleName) }
        }

        override fun cancel(bridge: Int, id: Long) {
            runCatching { bridges[bridge]?.cancel(id) }
        }

        override fun close(bridge: Int) {
            runCatching { bridges.remove(bridge)?.close() }
        }
    }

    override fun onBind(intent: Intent): IBinder = binder

    // the pack's code only ever lives in memory here; like in mochy's own process, just java, android and the bridge's shared package resolve
    private fun loaderFor(dex: List<ByteBuffer>): ClassLoader {
        val parent = BridgeOnlyParent(PackSandboxService::class.java.classLoader!!)
        return when {
            Build.VERSION.SDK_INT >= 27 -> InMemoryDexClassLoader(dex.toTypedArray(), parent)
            Build.VERSION.SDK_INT >= 26 && dex.size == 1 -> InMemoryDexClassLoader(dex.single(), parent)
            else -> throw IllegalStateException("This pack's code needs Android 8.1 or newer")
        }
    }

    private fun bridgeOf(handle: Int): ModuleBridge = bridges[handle] ?: throw IllegalStateException("That provider was closed")

    // binder only carries a few exception types back; anything else would take the whole sandbox down instead of failing one call
    private inline fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: Throwable) {
        throw IllegalStateException(e.message ?: e.javaClass.simpleName)
    }

    // the provider's whole view of mochy, all of it over the binder
    private class RemoteHost(private val host: ISandboxHost) : HostBridge {
        override fun get(key: String): String? = remote { host.get(key)?.text() }

        override fun set(key: String, value: String?) = remote { host.set(key, value?.let(Blob::of)) }

        override fun http(head: String, body: ByteArray?): BridgeResponse =
            HttpFrame.decode(remote { host.http(Blob.of(head), body?.let(Blob::of)).read() })

        override fun log(message: String) {
            runCatching { host.log(message.take(MaxLog)) }
        }

        // nothing here can write a file, so there's no folder to hand over
        override fun folder(): String = ""

        override fun platformContext(): Any? = null

        // providers expect a failed request to be an IOException, same as in mochy's own process
        private inline fun <T> remote(block: () -> T): T = try {
            block()
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException(e.message ?: "Mochy didn't answer")
        }
    }

    private class RemoteReply(private val reply: ISandboxReply) : BridgeReply {
        override fun step(json: String) {
            runCatching { reply.step(Blob.of(json)) }
        }

        override fun done(json: String) {
            runCatching { reply.done(Blob.of(json)) }
        }

        override fun failed(message: String) {
            runCatching { reply.failed(message.take(MaxLog)) }
        }
    }

    private companion object {
        const val MaxLog = 4000
    }
}
