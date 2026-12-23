// just enough of the websocket wire format for a room on the same wi-fi: text, ping, pong and close frames, masked from a client

package com.mochyy.mochymusic.together.local

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

internal object WsFrames {
    const val Text = 1
    const val Close = 8
    const val Ping = 9
    const val Pong = 10
    // room messages are small; anything bigger is a broken or hostile peer
    private const val MaxPayload = 64 * 1024
    private val random = SecureRandom()

    class Frame(val opcode: Int, val payload: ByteArray)

    /** The next whole message, with fragments joined; throws at the end of the stream. */
    fun read(input: InputStream): Frame {
        var opcode = -1
        var data = ByteArray(0)
        while (true) {
            val b0 = input.readByte()
            val b1 = input.readByte()
            val fin = b0 and 0x80 != 0
            val code = b0 and 0x0F
            var length = (b1 and 0x7F).toLong()
            if (length == 126L) length = (input.readByte().toLong() shl 8) or input.readByte().toLong()
            else if (length == 127L) length = (0 until 8).fold(0L) { acc, _ -> (acc shl 8) or input.readByte().toLong() }
            if (length > MaxPayload) throw EOFException("frame too big")
            val mask = if (b1 and 0x80 != 0) ByteArray(4) { input.readByte().toByte() } else null
            val payload = ByteArray(length.toInt())
            var read = 0
            while (read < payload.size) {
                val n = input.read(payload, read, payload.size - read)
                if (n < 0) throw EOFException()
                read += n
            }
            if (mask != null) for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            // control frames can sit between fragments and are answered on their own
            if (code >= Close) return Frame(code, payload)
            if (code != 0) opcode = code
            data += payload
            if (data.size > MaxPayload) throw EOFException("message too big")
            if (fin) return Frame(opcode, data)
        }
    }

    fun write(output: OutputStream, opcode: Int, payload: ByteArray, masked: Boolean) {
        val header = java.io.ByteArrayOutputStream()
        header.write(0x80 or opcode)
        val maskBit = if (masked) 0x80 else 0
        when {
            payload.size < 126 -> header.write(maskBit or payload.size)
            payload.size < 65_536 -> {
                header.write(maskBit or 126)
                header.write(payload.size shr 8)
                header.write(payload.size and 0xFF)
            }
            else -> {
                header.write(maskBit or 127)
                for (shift in 56 downTo 0 step 8) header.write(((payload.size.toLong() shr shift) and 0xFF).toInt())
            }
        }
        var body = payload
        if (masked) {
            val key = ByteArray(4).also(random::nextBytes)
            header.write(key)
            body = ByteArray(payload.size) { i -> (payload[i].toInt() xor key[i % 4].toInt()).toByte() }
        }
        output.write(header.toByteArray() + body)
        output.flush()
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun acceptFor(key: String): String =
        Base64.encode(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))

    @OptIn(ExperimentalEncodingApi::class)
    fun newKey(): String = Base64.encode(ByteArray(16).also(random::nextBytes))

    /** The request or status line and headers, lower-cased; null when they run past 8 KB or the stream ends. */
    fun readHead(input: InputStream): Pair<String, Map<String, String>>? {
        val bytes = java.io.ByteArrayOutputStream()
        var last4 = 0
        while (true) {
            val b = input.read()
            if (b < 0 || bytes.size() > 8 * 1024) return null
            bytes.write(b)
            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) break
        }
        val lines = bytes.toString(Charsets.ISO_8859_1).split("\r\n").filter { it.isNotEmpty() }
        val headers = lines.drop(1).mapNotNull { line ->
            val colon = line.indexOf(':')
            if (colon <= 0) null else line.substring(0, colon).trim().lowercase() to line.substring(colon + 1).trim()
        }.toMap()
        return lines.firstOrNull().orEmpty() to headers
    }

    private fun InputStream.readByte(): Int {
        val b = read()
        if (b < 0) throw EOFException()
        return b
    }
}

// Socket writes are serialized off the main thread; room state updates arrive on that thread.
internal class WsWriter(private val output: OutputStream, private val masked: Boolean) {
    private val queue = Executors.newSingleThreadExecutor { work -> Thread(work, "l2g-write").apply { isDaemon = true } }

    fun send(opcode: Int, payload: ByteArray): Boolean =
        runCatching { queue.execute { runCatching { WsFrames.write(output, opcode, payload, masked) } } }.isSuccess

    fun finish(last: () -> Unit = {}) {
        runCatching { queue.execute(last) }
        queue.shutdown()
    }

    fun awaitSent(timeoutMs: Long) {
        queue.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)
    }
}
