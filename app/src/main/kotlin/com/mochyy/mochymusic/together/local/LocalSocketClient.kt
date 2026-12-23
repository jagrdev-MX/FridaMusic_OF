// a guest's line to a room on the same wi-fi; a plain socket, since mochy only lets okhttp speak unencrypted to itself

package com.mochyy.mochymusic.together.local

import com.mochyy.mochymusic.together.RoomLink
import android.net.Network
import com.mochyy.mochymusic.utils.LanHttpClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class LocalSocketClient(
    private val host: String,
    private val port: Int,
    private val code: String,
    private val network: Network,
    private val onOpen: () -> Unit,
    private val onMessage: (JsonObject) -> Unit,
    private val onDrop: (code: Int, reason: String) -> Unit,
) : RoomLink {
    @Volatile private var socket: Socket? = null
    @Volatile private var writer: WsWriter? = null
    private val dropped = AtomicBoolean(false)

    override fun open() {
        thread(name = "l2g-local", isDaemon = true) {
            try {
                if (dropped.get()) return@thread
                val address = InetAddress.getByName(host)
                if (!LanHttpClient.isLocalOrLoopbackAddress(address)) return@thread drop(-1, "not_local")
                val s = Socket()
                network.bindSocket(s)
                s.connect(InetSocketAddress(address, port), 5_000)
                s.soTimeout = 60_000
                if (dropped.get()) { s.close(); return@thread }
                socket = s
                val input = BufferedInputStream(s.getInputStream())
                val out = s.getOutputStream()
                val key = WsFrames.newKey()
                out.write("GET /l2g/rooms/$code/ws HTTP/1.1\r\nHost: $host:$port\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n\r\n".toByteArray())
                out.flush()
                val (status, headers) = WsFrames.readHead(input) ?: return@thread drop(-1, "no_answer")
                if (!status.contains(" 101 ") || headers["sec-websocket-accept"] != WsFrames.acceptFor(key)) return@thread drop(4004, "no_room")
                writer = WsWriter(out, masked = true)
                if (dropped.get()) { writer?.finish(); s.close(); return@thread }
                onOpen()
                while (true) {
                    val frame = WsFrames.read(input)
                    when (frame.opcode) {
                        WsFrames.Text -> runCatching { Json.parseToJsonElement(frame.payload.toString(Charsets.UTF_8)).jsonObject }.getOrNull()?.let(onMessage)
                        WsFrames.Ping -> writer?.send(WsFrames.Pong, frame.payload)
                        WsFrames.Close -> return@thread drop(1000, "closed")
                    }
                }
            } catch (e: Exception) {
                drop(-1, e.message ?: "failure")
            }
        }
    }

    override fun send(message: JsonObject): Boolean = writer?.send(WsFrames.Text, message.toString().toByteArray()) ?: false

    override fun close() {
        dropped.set(true)
        val line = socket
        val outgoing = writer
        socket = null
        writer = null
        if (outgoing == null) {
            runCatching { line?.close() }
            return
        }
        outgoing.send(WsFrames.Close, byteArrayOf(0x03, 0xE8.toByte()))
        outgoing.finish { runCatching { line?.close() } }
    }

    private fun drop(code: Int, reason: String) {
        runCatching { socket?.close() }
        writer?.finish()
        if (dropped.compareAndSet(false, true)) onDrop(code, reason)
    }
}
