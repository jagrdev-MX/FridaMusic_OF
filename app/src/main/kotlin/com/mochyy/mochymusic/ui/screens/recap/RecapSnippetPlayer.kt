// RecapSnippetPlayer.kt
//
// The recaps play a bit of the songs behind their pages. They do that on their own small
// player, so the real queue is never touched: the recap pauses the main player when it opens and
// hands back to it when it closes.

package com.mochyy.mochymusic.ui.screens.recap

import android.content.Context
import android.net.ConnectivityManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.mochyy.mochymusic.constants.AudioQuality
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.utils.YTPlayerUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class RecapSnippetPlayer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val database: MusicDatabase,
    // the app's own song source (local files, source modules, the cache, then youtube); null while the player service isn't up
    private val songSource: DataSource.Factory?,
) {
    private var player: ExoPlayer? = null
    private var playingId: String? = null
    private var job: Job? = null
    private var released = false
    // a double tap holds the song where it is, and a song that starts while held waits too
    private var paused = false

    fun setPaused(pause: Boolean) {
        paused = pause
        val current = player ?: return
        current.playWhenReady = !pause
    }

    // starts songId at startMs, fading in; anything already playing fades out first
    fun play(songId: String, startMs: Long = 0L, fadeInMs: Long = 1400L) {
        if (released || songId == playingId) return
        playingId = songId
        val previous = player
        player = null
        job?.cancel()
        previous?.let { retire(it, 450L) }
        job = scope.launch {
            val (item, sources) = sourceFor(songId) ?: return@launch
            if (released || playingId != songId) return@launch
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(4_000, 10_000, 500, 1_000)
                .setTargetBufferBytes(2 * 1024 * 1024)
                .build()
            val exo = ExoPlayer.Builder(context)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(sources)
                .build()
                .apply {
                    // no focus request: the main player is already paused, and taking focus
                    // from it would stop it from resuming when the recap hands back
                    setAudioAttributes(
                        AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                        false,
                    )
                    volume = 0f
                    repeatMode = Player.REPEAT_MODE_OFF
                    setMediaItem(item, startMs)
                    prepare()
                    playWhenReady = !paused
                }
            player = exo
            // however long the stream takes, a pause in between included; giving up early left it silent at volume 0
            while (!exo.isPlaying) {
                if (exo.playerError != null) return@launch
                delay(40L)
            }
            fade(exo, to = 1f, durationMs = fadeInMs)
        }
    }

    /** Fades whatever is playing out and lets it go. */
    fun stop(fadeOutMs: Long = 900L) {
        playingId = null
        job?.cancel()
        val current = player ?: return
        player = null
        retire(current, fadeOutMs)
    }

    fun release() {
        released = true
        job?.cancel()
        player?.release()
        player = null
    }

    // the song the way the main player would play it, so local files and module songs work too; youtube straight when the service is down
    private suspend fun sourceFor(songId: String): Pair<MediaItem, MediaSource.Factory>? {
        songSource?.let { source ->
            val song = withContext(Dispatchers.IO) { runCatching { database.getSongById(songId) }.getOrNull() }
            val item = song?.toMediaItem() ?: MediaItem.Builder().setMediaId(songId).setUri(songId).setCustomCacheKey(songId).build()
            return item to DefaultMediaSourceFactory(source)
        }
        val data = withContext(Dispatchers.IO) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            YTPlayerUtils.playerResponseForPlayback(songId, audioQuality = AudioQuality.AUTO, connectivityManager = cm).getOrNull()
        } ?: return null
        val http = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(data.streamHeaders)
            .setAllowCrossProtocolRedirects(true)
        data.streamHeaders["User-Agent"]?.let { http.setUserAgent(it) }
        return MediaItem.fromUri(data.streamUrl) to DefaultMediaSourceFactory(http)
    }

    // its own coroutine, so a play() right after can't cancel the fade and leak the player
    private fun retire(p: ExoPlayer, fadeOutMs: Long) {
        scope.launch {
            try {
                fade(p, to = 0f, durationMs = fadeOutMs)
            } finally {
                p.release()
            }
        }
    }

    private suspend fun fade(p: ExoPlayer, to: Float, durationMs: Long) {
        val from = p.volume
        val steps = (durationMs / 16L).coerceAtLeast(1L)
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            // ears hear loudness logarithmically: a squared ramp sounds even
            val eased = if (to > from) t * t else 1f - (1f - t) * (1f - t)
            p.volume = from + (to - from) * eased
            delay(16L)
        }
        p.volume = to
    }
}
