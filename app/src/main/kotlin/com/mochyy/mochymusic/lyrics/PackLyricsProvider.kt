// adapts one named lyrics sub-provider from an installed MultiLyricsModule (.mochypck) into a LyricsProvider

package com.mochyy.mochymusic.lyrics

import android.content.Context
import com.mochyy.mochymusic.module.MultiLyricsModule
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.module.catalog.LyricsProviderDescriptor
import com.mochyy.mochymusic.utils.youtubeIdOrNull

class PackLyricsProvider(
    private val module: MultiLyricsModule,
    val descriptor: LyricsProviderDescriptor,
) : LyricsProvider {
    override val name: String = descriptor.id
    val displayName: String = descriptor.displayName

    override fun isEnabled(context: Context): Boolean = true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = runCatching {
        val artists = artist.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val track = TrackQuery(
            title = title,
            artists = artists,
            album = album,
            durationMs = duration.takeIf { it > 0 }?.times(1000L),
            videoId = youtubeIdOrNull(id),
        )
        module.lyricsFrom(descriptor.id, track)
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("No lyrics from ${descriptor.displayName}")
    }
}
