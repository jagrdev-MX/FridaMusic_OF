// IslandLyrics.kt

package com.mochyy.mochymusic.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.RequiresApi
import androidx.media3.common.Player
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.car.CarLyricLines
import com.mochyy.mochymusic.car.CarLyricsSource
import com.mochyy.mochymusic.constants.IslandLyricsKey
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.requestPromotedOngoing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// the line being sung as an android 16 live update: hyperos lifts it onto its island as the icon plus that line, other phones show a status bar chip
@RequiresApi(36)
class IslandLyrics(
    private val context: Context,
    private val source: CarLyricsSource,
    private val playing: StateFlow<MediaMetadata?>,
    private val player: () -> Player,
    private val scope: CoroutineScope,
    private val screenOn: StateFlow<Boolean>,
) {
    // which song and line the island says right now, so a tick that lands on the same line doesn't post it again
    private class Shown(val mediaId: String, val line: String?)

    private val manager = context.getSystemService(NotificationManager::class.java)
    private var job: Job? = null
    private var shown: Shown? = null
    private var channelMade = false
    // set when this phone's skin broke building the live update, so it stops trying instead of failing every line
    private var broken = false

    private val openApp by lazy {
        PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    }

    @Volatile
    var isActive: Boolean = false
        private set

    // call on the main thread, the player is read there
    fun start() {
        if (job != null) return
        job = scope.launch {
            val wanted = context.dataStore.data.map { it[IslandLyricsKey] ?: false }.distinctUntilChanged()
            // nobody sees the island with the screen off, so the lines rest until it's on again
            combine(wanted, screenOn) { on, screen -> on && screen }
                .distinctUntilChanged()
                .collectLatest { on ->
                    isActive = on
                    if (on) follow() else hide()
                }
        }
    }

    fun stop() {
        isActive = false
        job?.cancel()
        job = null
        hide()
    }

    private suspend fun follow() {
        try {
            playing.distinctUntilChangedBy { it?.id }.collectLatest { song ->
                if (song == null) hide() else sing(song)
            }
        } finally {
            hide()
        }
    }

    private suspend fun sing(song: MediaMetadata) {
        // the island swaps to the new song's title at once instead of leaving the old line up while these lyrics load
        if (shown != null) post(song, null)
        val lyrics = source.load(song)?.takeIf { it.synced }
        // with live updates turned off for mochy the post would land as a plain notification in the shade, changing every line
        if (lyrics == null || broken || !manager.canPostPromotedNotifications()) {
            hide()
            return
        }
        while (true) {
            val current = player()
            // playWhenReady stays on while the next song buffers, so the island doesn't drop out and back in at every song change
            val playingNow = current.playWhenReady && current.playbackState != Player.STATE_IDLE && current.playbackState != Player.STATE_ENDED
            val waitMs = when {
                // the next song is a moment from reaching this loop, so the island keeps what it says until then
                current.currentMediaItem?.mediaId != song.id -> PlayingTickMs
                !playingNow -> {
                    hide()
                    PausedTickMs
                }
                else -> {
                    val pos = current.currentPosition
                    post(song, sungLine(lyrics, pos))
                    lyrics.nextChangeInMs(pos, current.playbackParameters.speed, minMs = PlayingTickMs, maxMs = 1_500L)
                }
            }
            delay(waitMs)
        }
    }

    // before the first line and in long instrumental stretches there's no line, and the island shows the song's title instead
    private fun sungLine(lyrics: CarLyricLines, positionMs: Long): String? {
        val index = lyrics.lineAt(positionMs)
        val line = lyrics.lines.getOrNull(index)?.text?.replace('\n', ' ')?.trim()
        return line?.takeIf { it.isNotEmpty() && !lyrics.isBreak(index, positionMs) }
    }

    // the island shows the short text, the shade shows the line over the song and its artists
    private fun post(song: MediaMetadata, line: String?) {
        if (broken) return
        val last = shown
        if (last != null && last.mediaId == song.id && last.line == line) return
        shown = Shown(song.id, line)
        makeChannel()
        val artists = song.artists.joinToString { it.name }
        val title = line ?: song.title
        val text = when {
            line == null -> artists
            artists.isBlank() -> song.title
            else -> context.getString(R.string.island_lyrics_song, song.title, artists)
        }
        // a skin missing part of the live update api would otherwise take the whole music service down with it
        val notification = runCatching { build(title, text) }.getOrElse {
            broken = true
            hide()
            return
        }
        // without the notification permission android throws on some phones instead of dropping it quietly
        runCatching { manager.notify(NotificationId, notification) }
    }

    private fun build(title: String, text: String): Notification =
        Notification.Builder(context, ChannelId)
            .setSmallIcon(R.drawable.mochy_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setShortCriticalText(title)
            .requestPromotedOngoing(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openApp)
            .build()

    private fun hide() {
        if (shown == null) return
        shown = null
        manager.cancel(NotificationId)
    }

    // low importance keeps it from buzzing on every line, and hyperos still lifts a low channel's live update onto the island
    private fun makeChannel() {
        if (channelMade) return
        channelMade = true
        val channel = NotificationChannel(ChannelId, context.getString(R.string.island_lyrics_channel), NotificationManager.IMPORTANCE_LOW)
            .apply { setShowBadge(false) }
        manager.createNotificationChannel(channel)
    }

    private companion object {
        const val ChannelId = "island_lyrics"
        const val NotificationId = 890
        const val PlayingTickMs = 90L
        const val PausedTickMs = 500L
    }
}
