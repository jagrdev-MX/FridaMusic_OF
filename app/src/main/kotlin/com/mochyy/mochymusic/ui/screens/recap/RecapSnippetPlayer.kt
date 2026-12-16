// the recaps play a bit of the songs behind their pages on their own small player so the real queue is never touched, the recap pauses the main player when it opens and hands back to it when it closes

package com.mochyy.mochymusic.ui.screens.recap

import android.content.Context
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.extensions.toMediaItem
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
    private var generation = 0L
    private var retries = 0
    private val retiring = mutableSetOf<ExoPlayer>()
    // a double tap holds the song where it is, and a song that starts while held waits too
    private var paused = false

    fun setPaused(pause: Boolean) {
        paused = pause
        val current = player ?: return
        current.playWhenReady = !pause
    }

    // starts songId at startMs, fading in; anything already playing fades out first
    fun play(songId: String, startMs: Long = 0L, fadeInMs: Long = 1400L, retry: Boolean = false) {
        if (released || songId == playingId) return
        if (!retry) retries = 0
        val request = ++generation
        playingId = songId
        val previous = player
        player = null
        job?.cancel()
        previous?.let { retire(it, 450L) }
        job = scope.launch {
            val source = try {
                sourceFor(songId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("RecapSnippet", "Source lookup failed: ${e.javaClass.simpleName}")
                null
            }
            if (source == null) {
                Log.w("RecapSnippet", "No authorized audio source available yet")
                failed(songId, request, startMs, fadeInMs)
                return@launch
            }
            val (item, sources) = source
            if (released || playingId != songId) return@launch
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(4_000, 10_000, 500, 1_000)
                .setTargetBufferBytes(2 * 1024 * 1024)
                .build()
            val exo = try { ExoPlayer.Builder(context)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(sources)
                .build()
                .apply {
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
            } catch (e: Exception) {
                Log.w("RecapSnippet", "Audio setup failed: ${e.javaClass.simpleName}")
                failed(songId, request, startMs, fadeInMs)
                return@launch
            }
            player = exo
            try {
                // Count only active preparation time; pausing the story may last indefinitely.
                var activeWaitMs = 0L
                while (!exo.isPlaying) {
                    exo.playerError?.let { throw it }
                    if (!paused && activeWaitMs >= 20_000L) throw java.io.IOException("Recap audio preparation timed out")
                    delay(40L)
                    if (!paused) activeWaitMs += 40L
                }
                fade(exo, to = 1f, durationMs = fadeInMs)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("RecapSnippet", "Audio failed: ${e.javaClass.simpleName}")
                if (player === exo) {
                    player = null
                    exo.release()
                }
                failed(songId, request, startMs, fadeInMs)
            }
        }
    }

    private fun failed(songId: String, request: Long, startMs: Long, fadeInMs: Long) {
        if (generation != request || playingId != songId) return
        playingId = null
        if (retries++ == 0) scope.launch {
            delay(1_200L)
            if (!released && generation == request && playingId == null) play(songId, startMs, fadeInMs, retry = true)
        }
    }

    fun stop(fadeOutMs: Long = 900L) {
        generation++
        playingId = null
        job?.cancel()
        val current = player ?: return
        player = null
        retire(current, fadeOutMs)
    }

    fun release() {
        released = true
        generation++
        job?.cancel()
        player?.release()
        player = null
        retiring.forEach { it.release() }
        retiring.clear()
    }

    // The service owns provider selection and quality. Without it only local files are safe to open.
    private suspend fun sourceFor(songId: String): Pair<MediaItem, MediaSource.Factory>? {
        val song = withContext(Dispatchers.IO) { runCatching { database.getSongById(songId) }.getOrNull() }
        songSource?.let { source ->
            val item = song?.toMediaItem() ?: com.mochyy.mochymusic.utils.youtubeIdOrNull(songId)?.let {
                MediaItem.Builder().setMediaId(songId).setUri(songId).setCustomCacheKey(songId).build()
            } ?: return null
            return item to DefaultMediaSourceFactory(source)
        }
        return song?.takeIf { it.song.isLocal }?.toMediaItem()?.let {
            it to DefaultMediaSourceFactory(DefaultDataSource.Factory(context))
        }
    }

    // its own coroutine, so a play() right after can't cancel the fade and leak the player
    private fun retire(p: ExoPlayer, fadeOutMs: Long) {
        retiring += p
        scope.launch {
            try {
                fade(p, to = 0f, durationMs = fadeOutMs)
            } finally {
                retiring -= p
                p.release()
            }
        }
    }

    private suspend fun fade(p: ExoPlayer, to: Float, durationMs: Long) {
        val from = p.volume
        val steps = (durationMs / 16L).coerceAtLeast(1L)
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            val eased = if (to > from) t * t else 1f - (1f - t) * (1f - t)
            p.volume = from + (to - from) * eased
            delay(16L)
        }
        p.volume = to
    }
}
