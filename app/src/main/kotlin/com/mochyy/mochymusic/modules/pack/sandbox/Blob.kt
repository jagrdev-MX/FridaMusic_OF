// bytes crossing into or out of the pack sandbox: small ones ride inside the binder call, big ones go through a pipe so a large answer never hits binder's 1 mb limit

package com.mochyy.mochymusic.modules.pack.sandbox

import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Parcelable
import com.mochyy.mochymusic.module.bridge.shared.BridgeResponse
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.concurrent.thread

class Blob private constructor(private val bytes: ByteArray?, private val pipe: ParcelFileDescriptor?) : Parcelable {

    /** the bytes; a piped blob drains its pipe, so read it once */
    fun read(): ByteArray {
        bytes?.let { return it }
        val source = pipe ?: return ByteArray(0)
        ParcelFileDescriptor.AutoCloseInputStream(source).use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                // the other side may not be trusted, so it can't make us hold more than this
                if (out.size() + read > MaxBytes) throw IOException("More than 64 MB tried to cross the pack sandbox")
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }
    }

    fun text(): String = read().toString(Charsets.UTF_8)

    override fun describeContents(): Int = if (pipe != null) Parcelable.CONTENTS_FILE_DESCRIPTOR else 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        if (pipe == null) {
            dest.writeInt(Inline)
            dest.writeByteArray(bytes)
        } else {
            dest.writeInt(Piped)
            // the parcel keeps its own copy of the read end, so ours closes and the pipe lives as long as the reader
            dest.writeFileDescriptor(pipe.fileDescriptor)
            pipe.close()
        }
    }

    companion object {
        private const val Inline = 0
        private const val Piped = 1
        private const val InlineMax = 64 * 1024
        private const val MaxBytes = 64 * 1024 * 1024

        fun of(bytes: ByteArray): Blob = if (bytes.size <= InlineMax) Blob(bytes, null) else piped(bytes)

        fun of(text: String): Blob = of(text.toByteArray(Charsets.UTF_8))

        // bounded cached pool replaces unbounded raw thread spawns when large blobs cross the sandbox pipe
        private val pipePool by lazy {
            java.util.concurrent.ThreadPoolExecutor(
                0,
                4,
                30L,
                java.util.concurrent.TimeUnit.SECONDS,
                java.util.concurrent.LinkedBlockingQueue(),
            ) { r -> Thread(r, "SandboxPipe").apply { isDaemon = true } }
        }

        // a pipe only holds 64 kb until the reader catches up, so the writing happens on its own worker
        private fun piped(bytes: ByteArray): Blob {
            val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
            try {
                pipePool.execute {
                    runCatching { ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { it.write(bytes) } }
                }
            } catch (t: Throwable) {
                runCatching { readEnd.close() }
                runCatching { writeEnd.close() }
                throw t
            }
            return Blob(null, readEnd)
        }

        @JvmField
        val CREATOR = object : Parcelable.Creator<Blob> {
            override fun createFromParcel(source: Parcel): Blob = when (source.readInt()) {
                Piped -> Blob(null, source.readFileDescriptor())
                else -> Blob(source.createByteArray() ?: ByteArray(0), null)
            }

            override fun newArray(size: Int): Array<Blob?> = arrayOfNulls(size)
        }
    }
}

/** an http answer as one blob: the status code, the headers as json, then the body */
internal object HttpFrame {
    fun encode(response: BridgeResponse): ByteArray {
        val headers = response.headers.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(8 + headers.size + response.body.size)
            .putInt(response.code)
            .putInt(headers.size)
            .put(headers)
            .put(response.body)
            .array()
    }

    fun decode(bytes: ByteArray): BridgeResponse {
        val buf = ByteBuffer.wrap(bytes)
        if (buf.remaining() < 8) throw IOException("Broken http answer")
        val code = buf.int
        val headerLength = buf.int
        if (headerLength !in 0..buf.remaining()) throw IOException("Broken http answer")
        val headers = ByteArray(headerLength).also { buf.get(it) }
        val body = ByteArray(buf.remaining()).also { buf.get(it) }
        return BridgeResponse(code, headers.toString(Charsets.UTF_8), body)
    }
}
