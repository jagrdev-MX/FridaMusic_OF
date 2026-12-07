// ModuleLanRouter.kt

package com.mochyy.mochymusic.playback

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.mochyy.mochymusic.link.LanHttpDataSource

/** sends a module's plain http stream on the home network (allow http on) to the lan client and everything else to the usual http source, with the bandwidth meter listening to both */
@UnstableApi
class ModuleLanRouter(private val http: DataSource, private val lan: DataSource) : DataSource {

    private var opened: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        http.addTransferListener(transferListener)
        lan.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val source = if (LanHttpDataSource.isModuleLanHttp(dataSpec.uri)) lan else http
        opened = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        checkNotNull(opened) { "read before open" }.read(buffer, offset, length)

    override fun getUri(): Uri? = opened?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = opened?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            opened?.close()
        } finally {
            opened = null
        }
    }

    class Factory(private val http: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ModuleLanRouter(http.createDataSource(), LanHttpDataSource.Factory(http).createDataSource())
    }
}
