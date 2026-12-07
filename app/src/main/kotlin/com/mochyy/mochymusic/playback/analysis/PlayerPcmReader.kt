package com.mochyy.mochymusic.playback.analysis

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegFallbackRenderer
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.DefaultMediaCodecAdapterFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import com.mochyy.mochymusic.playback.StreamInspector
import com.mochyy.mochymusic.playback.StreamFacts
import com.mochyy.mochymusic.playback.audio.StreamPcmDecoder
import kotlinx.coroutines.CompletableDeferred

/** reads a whole song through a muted, throwaway player built like playback's, for what MediaExtractor can't open: HLS, DASH, DRM and any odd container */
@UnstableApi
internal class PlayerPcmReader(private val context: Context, private val sources: MediaSource.Factory) {

    suspend fun decode(
        item: MediaItem,
        durationUs: Long,
        onFormat: (StreamPcmDecoder.PcmFormat) -> Unit,
        onPcm: (samples: FloatArray, frames: Int, presentationUs: Long) -> Unit,
    ): StreamPcmDecoder.Outcome {
        // the player answers on one thread and decodes on another, both under the ui and nowhere near playback's audio priority
        val appThread = HandlerThread("audio-analysis-reader").apply { start() }
        val playbackThread = HandlerThread("audio-analysis-decode", ReadPriority).apply { start() }
        val handler = Handler(appThread.looper)
        val done = CompletableDeferred<StreamPcmDecoder.Outcome>()
        var lastPresentationUs = 0L
        val sink = CaptureAudioSink(
            onFormat = { source, pcm -> onFormat(formatOf(source, pcm, durationUs)) },
            onPcm = { samples, frames, presentationUs ->
                lastPresentationUs = presentationUs
                onPcm(samples, frames, presentationUs)
            },
        )
        var player: ExoPlayer? = null
        handler.post {
            runCatching {
                val built = ExoPlayer.Builder(context, renderersFor(sink))
                    .setMediaSourceFactory(sources)
                    .setLooper(appThread.looper)
                    .setPlaybackLooper(playbackThread.looper)
                    // wakes the loop the moment the decoder has more, instead of every 10 ms
                    .experimentalSetDynamicSchedulingEnabled(true)
                    .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 60_000, 0, 0).build())
                    .setUsePlatformDiagnostics(false)
                    .build()
                player = built
                built.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            done.complete(StreamPcmDecoder.Outcome(reachedEnd = true, durationUs = durationUs, lastPresentationUs = lastPresentationUs))
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        done.completeExceptionally(error)
                    }
                })
                built.setMediaItem(item)
                built.prepare()
                built.play()
            }.onFailure { done.completeExceptionally(it) }
        }
        try {
            return done.await()
        } finally {
            // release waits for the decode thread to let go, then both threads can stop
            handler.post {
                runCatching { player?.release() }
                playbackThread.quitSafely()
                appThread.quitSafely()
            }
        }
    }

    // the phone's own decoders first, asked to work asynchronously so the loop can be woken; ffmpeg for what they can't open, as playback does
    private fun renderersFor(sink: CaptureAudioSink) = RenderersFactory { eventHandler, _, audioListener, _, _ ->
        val codecs = DefaultMediaCodecAdapterFactory(context).apply { forceEnableAsynchronous() }
        arrayOf<Renderer>(
            object : MediaCodecAudioRenderer(context, codecs, MediaCodecSelector.DEFAULT, true, eventHandler, audioListener, sink) {
                override fun onInputFormatChanged(formatHolder: FormatHolder): DecoderReuseEvaluation? {
                    sink.source = formatHolder.format
                    return super.onInputFormatChanged(formatHolder)
                }
            },
            object : FfmpegFallbackRenderer(eventHandler, audioListener, sink) {
                override fun onSourceFormat(format: Format) {
                    sink.source = format
                }
            },
        )
    }

    private fun formatOf(source: Format?, pcm: Format, durationUs: Long): StreamPcmDecoder.PcmFormat {
        val mime = source?.sampleMimeType ?: pcm.sampleMimeType.orEmpty()
        val codec = StreamFacts.codecOf(mime, source?.codecs)
        // a lossless file's bit depth rides on its format as a pcm encoding
        val bits = source?.pcmEncoding?.takeIf { codec in setOf("FLAC", "ALAC", "PCM") && it != Format.NO_VALUE }?.let(StreamInspector::bitDepthOf)
        val bitrate = listOf(source?.averageBitrate, source?.bitrate, source?.peakBitrate).firstOrNull { it != null && it > 0 }
        return StreamPcmDecoder.PcmFormat(
            mime = mime,
            sampleRate = pcm.sampleRate,
            channels = pcm.channelCount,
            encoding = pcm.pcmEncoding.takeIf { it != Format.NO_VALUE } ?: C.ENCODING_PCM_16BIT,
            durationUs = durationUs,
            sizeBytes = -1L,
            sourceBits = bits,
            codecs = source?.codecs,
            bitrate = bitrate,
        )
    }

    private companion object {
        // nice 4, the same as the rest of the analysis
        const val ReadPriority = Process.THREAD_PRIORITY_DEFAULT + 4
    }
}
