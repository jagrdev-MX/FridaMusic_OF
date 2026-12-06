// ChunkedStreamDataSource.kt

package com.mochyy.mochymusic.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.EOFException

/** fetches a youtube stream as short ranges but hands it on as one stream, so the end of a range never reads as the end of the song */
@UnstableApi
class ChunkedStreamDataSource(
    private val upstream: DataSource,
    private val chunkBytes: Long,
) : DataSource {

    private var baseSpec: DataSpec? = null
    private var position = 0L
    private var bytesRemaining = 0L
    private var chunkRemaining = 0L
    private var chunkOpen = false

    // a link with no size to aim at (a module's, the linked phone's) is read the plain way
    private var passthrough = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        baseSpec = dataSpec
        val total = totalLength(dataSpec.uri)
        // past the end the server's own answer (416) is what the player's recovery knows how to handle
        if (total == null || dataSpec.position >= total) {
            passthrough = true
            chunkOpen = true
            return upstream.open(dataSpec)
        }
        passthrough = false
        position = dataSpec.position
        val end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) total else minOf(total, position + dataSpec.length)
        bytesRemaining = end - position
        openChunk()
        // the real length goes up to the cache, so it knows the song's size instead of guessing it from where a read stopped
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (passthrough) return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        repeat(MaxShortRanges) {
            if (chunkRemaining == 0L) {
                closeChunk()
                openChunk()
            }
            val read = upstream.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
            if (read != C.RESULT_END_OF_INPUT) {
                position += read
                chunkRemaining -= read
                bytesRemaining -= read
                return read
            }
            // the range stopped short, so the rest of it is asked for again from where it stopped
            chunkRemaining = 0L
        }
        // an error and never an end: the cache would keep a short end as the song's length and cut it there on every replay
        throw EOFException("Stream stopped at byte $position with $bytesRemaining bytes still to come")
    }

    private fun openChunk() {
        val length = minOf(chunkBytes, bytesRemaining)
        upstream.open(checkNotNull(baseSpec).buildUpon().setPosition(position).setLength(length).build())
        chunkRemaining = length
        chunkOpen = true
    }

    private fun closeChunk() {
        if (chunkOpen) {
            chunkOpen = false
            upstream.close()
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: baseSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        try {
            closeChunk()
        } finally {
            baseSpec = null
            passthrough = false
            bytesRemaining = 0L
            chunkRemaining = 0L
        }
    }

    class Factory(
        private val upstream: DataSource.Factory,
        private val chunkBytes: Long,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = ChunkedStreamDataSource(upstream.createDataSource(), chunkBytes)
    }

    private companion object {
        // enough to ride out a range cut short, not enough to hang on a server that has stopped sending
        const val MaxShortRanges = 3

        // every googlevideo link says its file's size in clen, nothing else here does
        fun totalLength(uri: Uri): Long? = runCatching {
            uri.takeIf { it.isHierarchical && it.host?.endsWith("googlevideo.com") == true }
                ?.getQueryParameter("clen")
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
        }.getOrNull()
    }
}
