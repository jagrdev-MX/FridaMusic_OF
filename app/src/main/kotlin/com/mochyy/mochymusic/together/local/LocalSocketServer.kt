// the host phone's own tiny websocket server for a room on the same wi-fi: one thread per guest, home-network addresses only

package com.mochyy.mochymusic.together.local

import com.mochyy.mochymusic.utils.LanHttpClient
import com.mochyy.mochymusic.utils.OwnPorts
import kotlinx.serialization.json.JsonObject
import timber.log.Timber
import java.io.BufferedInputStream
import java.net.ServerSocket
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class LocalSocketServer(private val room: LocalRoom, private val bindAddress: InetAddress) {
    private var server: ServerSocket? = null
    private val guests = AtomicInteger(0)
    private val sockets = java.util.concurrent.ConcurrentHashMap.newKeySet<Socket>()
    private val writers = java.util.concurrent.ConcurrentHashMap.newKeySet<WsWriter>()

    val port: Int get() = server?.localPort ?: -1

    fun start(): Int {
        // Listen only on the Wi-Fi interface, not on cellular or a VPN interface.
        val socket = ServerSocket(0, 8, bindAddress)
        server = socket
        OwnPorts.add(socket.localPort)
        thread(name = "l2g-accept", isDaemon = true) { accept(socket) }
        return socket.localPort
    }

    /** Call on an IO dispatcher so the last room message can drain before closing sockets. */
    fun stop() {
        server?.let { OwnPorts.remove(it.localPort) }
        runCatching { server?.close() }
        server = null
        writers.forEach { it.finish() }
        writers.forEach { it.awaitSent(GoodbyeMs) }
        sockets.forEach { runCatching { it.close() } }
        sockets.clear()
    }

    private fun accept(listening: ServerSocket) {
        while (!listening.isClosed) {
            val socket = try {
                listening.accept()
            } catch (_: Exception) {
                break
            }
            // only phones on the same network, and never more than a full room plus a moment's slack
            if (!LanHttpClient.isLocalOrLoopbackAddress(socket.inetAddress) || guests.get() >= MaxGuests) {
                runCatching { socket.close() }
                continue
            }
            thread(name = "l2g-guest", isDaemon = true) { serve(socket) }
        }
    }

    private fun serve(socket: Socket) {
        guests.incrementAndGet()
        sockets += socket
        var conn: Conn? = null
        try {
            socket.soTimeout = HandshakeTimeoutMs
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            val (line, headers) = WsFrames.readHead(input) ?: return
            val key = headers["sec-websocket-key"]
            if (!line.startsWith("GET /l2g/rooms/${room.code}/ws") || key == null || headers["upgrade"]?.lowercase() != "websocket") {
                output.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                return
            }
            output.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${WsFrames.acceptFor(key)}\r\n\r\n".toByteArray())
            output.flush()
            // the room's own pings keep a quiet guest's line alive, so a socket silent this long is gone
            socket.soTimeout = IdleTimeoutMs
            conn = Conn(socket, WsWriter(output, masked = false).also { writers += it })
            room.open(conn)
            while (true) {
                val frame = WsFrames.read(input)
                when (frame.opcode) {
                    WsFrames.Text -> room.receive(conn, frame.payload.toString(Charsets.UTF_8))
                    WsFrames.Ping -> conn.raw(WsFrames.Pong, frame.payload)
                    WsFrames.Close -> break
                }
            }
        } catch (e: Exception) {
            Timber.tag("Together").d("a local guest left: ${e.message}")
        } finally {
            conn?.let(room::closed)
            conn?.writer?.let { it.finish(); writers -= it }
            sockets -= socket
            runCatching { socket.close() }
            guests.decrementAndGet()
        }
    }

    private class Conn(private val socket: Socket, val writer: WsWriter) : LocalConn {
        override fun send(message: JsonObject) = raw(WsFrames.Text, message.toString().toByteArray())

        override fun close(code: Int, reason: String) {
            raw(WsFrames.Close, byteArrayOf((code shr 8).toByte(), (code and 0xFF).toByte()) + reason.toByteArray())
            writer.finish { runCatching { socket.close() } }
        }

        fun raw(opcode: Int, payload: ByteArray) {
            writer.send(opcode, payload)
        }
    }

    private companion object {
        const val MaxGuests = 8
        const val HandshakeTimeoutMs = 5_000
        const val IdleTimeoutMs = 60_000
        const val GoodbyeMs = 500L
    }
}
