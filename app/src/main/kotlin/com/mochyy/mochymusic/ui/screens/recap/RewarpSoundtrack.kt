// where each yearly song starts: the part people replay most, past the opening everyone starts with, or part way in when there's no graph

package com.mochyy.mochymusic.ui.screens.recap

import android.content.Context
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.utils.DataSaver
import com.mochyy.mochymusic.utils.youtubeIdOrNull
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.ReplayMarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// everyone starts a video at 0:00, so its first stretch always looks hottest; the last stretch is the fade out
private const val SkipStartShare = 0.15f
private const val SkipEndShare = 0.10f

// a beat early, so the fade in lands on the part itself
private const val LeadInMs = 1_500L

// a song youtube has no graph for starts this far in, about where a first chorus sits
private const val NoGraphShare = 0.3f

// too short to be worth skipping into
private const val ShortSongMs = 60_000L

// the hottest few seconds between the graph's opening and its ending, null when there's too little graph to judge by
internal fun bestMomentMs(markers: List<ReplayMarker>): Long? {
    if (markers.size < 10) return null
    val from = (markers.size * SkipStartShare).toInt()
    val until = (markers.size * (1f - SkipEndShare)).toInt()
    // each slice with its neighbours, so one lonely spike doesn't beat a whole hot chorus
    val best = (from until until).maxByOrNull { i ->
        (i - 1..i + 1).sumOf { markers.getOrNull(it)?.heat?.toDouble() ?: 0.0 }
    } ?: return null
    return (markers[best].startMs - LeadInMs).coerceAtLeast(0L)
}

// the source pack's most replayed part of a song; nothing is asked with data saver on or for a song that isn't on youtube
internal suspend fun replayStartMs(context: Context, songId: String): Long? {
    if (DataSaver.isActive(context)) return null
    val videoId = youtubeIdOrNull(songId) ?: return null
    val markers = CatalogBackend.mostReplayed(videoId).getOrNull() ?: return null
    return withContext(Dispatchers.Default) { bestMomentMs(markers) }
}

// part way into the song by its saved length, ready straight away and kept when youtube has no graph
internal suspend fun partWayInMs(database: MusicDatabase, songId: String): Long? {
    val seconds = withContext(Dispatchers.IO) { runCatching { database.getSongById(songId)?.song?.duration }.getOrNull() } ?: return null
    val lengthMs = seconds * 1000L
    return if (lengthMs >= ShortSongMs) (lengthMs * NoGraphShare).toLong() else null
}
