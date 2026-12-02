// MusicService.kt

@file:Suppress("DEPRECATION")

package com.mochyy.mochymusic.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.SQLException
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.net.ConnectivityManager
import android.os.Binder
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Player.EVENT_POSITION_DISCONTINUITY
import androidx.media3.common.Player.EVENT_TIMELINE_CHANGED
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.common.Player.STATE_IDLE
import androidx.media3.common.Timeline
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.decoder.ffmpeg.FfmpegFallbackRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.mochyy.mochymusic.utils.followAppProxy
import com.mochyy.mochymusic.utils.hasOriginIsland
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.car.CarLyrics
import com.mochyy.mochymusic.car.CarLyricsPlayer
import com.mochyy.mochymusic.car.CarLyricsSource
import com.mochyy.mochymusic.widget.WidgetLyricTracker
import com.mochyy.mochymusic.constants.AudioNormalizationKey
import com.mochyy.mochymusic.constants.AudioOffload
import com.mochyy.mochymusic.constants.AudioQualityKey
import com.mochyy.mochymusic.constants.AutoDownloadOnLikeKey
import com.mochyy.mochymusic.constants.AutoLoadMoreKey
import com.mochyy.mochymusic.constants.AutoSkipNextOnErrorKey
import com.mochyy.mochymusic.constants.DontSkipOnFailureKey
import com.mochyy.mochymusic.constants.StreamFailureTimeoutKey
import com.mochyy.mochymusic.constants.CrossfadeDurationKey
import com.mochyy.mochymusic.constants.TransportEffect
import com.mochyy.mochymusic.constants.TransportEffectKey
import com.mochyy.mochymusic.constants.TransportFadeDefaultSeconds
import com.mochyy.mochymusic.constants.TransportFadeEnabledKey
import com.mochyy.mochymusic.constants.TransportFadeMaxSeconds
import com.mochyy.mochymusic.constants.TransportFadeMinSeconds
import com.mochyy.mochymusic.constants.TransportFadeSecondsKey
import com.mochyy.mochymusic.constants.CrossfadeGaplessKey
import com.mochyy.mochymusic.constants.SkipBlendKey
import com.mochyy.mochymusic.constants.SkipBlendAheadKey
import com.mochyy.mochymusic.constants.SkipBlendAheadMax
import com.mochyy.mochymusic.constants.StudioForVideosKey
import com.mochyy.mochymusic.constants.CrossmixMode
import com.mochyy.mochymusic.constants.HiFiResamplerKey
import com.mochyy.mochymusic.constants.HiResOutputKey
import com.mochyy.mochymusic.constants.PreferUsbDacKey
import com.mochyy.mochymusic.constants.UsbPassthroughKey
import com.mochyy.mochymusic.constants.AudioPassMode
import com.mochyy.mochymusic.constants.AudioPassModeKey
import com.mochyy.mochymusic.constants.AudioPassFixedVolumeKey
import com.mochyy.mochymusic.constants.UsbDriverKey
import com.mochyy.mochymusic.constants.AudioPassRestoreKey
import com.mochyy.mochymusic.constants.CrossmixLength
import com.mochyy.mochymusic.constants.CrossmixLengthKey
import com.mochyy.mochymusic.constants.CrossmixStartLatencyKey
import com.mochyy.mochymusic.constants.CrossmixStuntsKey
import com.mochyy.mochymusic.constants.CrossmixStyleAuto
import com.mochyy.mochymusic.constants.CrossmixStyleKey
import com.mochyy.mochymusic.constants.CrossmixTempoMatch
import com.mochyy.mochymusic.constants.CrossmixTempoMatchKey
import com.mochyy.mochymusic.crossmix.CrossmixAnalysisRepository
import com.mochyy.mochymusic.crossmix.CrossmixRole
import com.mochyy.mochymusic.crossmix.CrossmixSettings
import com.mochyy.mochymusic.crossmix.CrossmixStyle
import com.mochyy.mochymusic.constants.DisableLoadMoreWhenRepeatAllKey
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.constants.HistoryDuration
import com.mochyy.mochymusic.constants.MediaSessionConstants.CommandToggleLike
import com.mochyy.mochymusic.constants.MediaSessionConstants.CommandToggleRepeatMode
import com.mochyy.mochymusic.constants.MediaSessionConstants.CommandToggleShuffle
import com.mochyy.mochymusic.constants.MediaSessionConstants.CommandToggleStartRadio
import com.mochyy.mochymusic.constants.OfflineModeKey
import com.mochyy.mochymusic.constants.PauseListenHistoryKey
import com.mochyy.mochymusic.constants.MixWithOtherAppsKey
import com.mochyy.mochymusic.constants.PauseOnMute
import com.mochyy.mochymusic.constants.PersistentQueueKey
import com.mochyy.mochymusic.constants.InfiniteQueueKey
import com.mochyy.mochymusic.constants.PersistentShuffleAcrossQueuesKey
import com.mochyy.mochymusic.constants.PlayerVolumeKey
import com.mochyy.mochymusic.constants.RememberShuffleAndRepeatKey
import com.mochyy.mochymusic.constants.RepeatModeKey
import com.mochyy.mochymusic.constants.ResumeOnBluetoothConnectKey
import com.mochyy.mochymusic.constants.ScrobbleDelayPercentKey
import com.mochyy.mochymusic.constants.ScrobbleDelaySecondsKey
import com.mochyy.mochymusic.constants.ScrobbleMinSongDurationKey
import com.mochyy.mochymusic.constants.ShowLyricsKey
import com.mochyy.mochymusic.constants.ShuffleModeKey
import com.mochyy.mochymusic.constants.ShufflePlaylistFirstKey
import com.mochyy.mochymusic.constants.SimilarContent
import com.mochyy.mochymusic.constants.SkipSilenceInstantKey
import com.mochyy.mochymusic.constants.SkipSilenceKey
import com.mochyy.mochymusic.constants.StopPlaybackOnTaskRemovedKey
import com.mochyy.mochymusic.constants.IpVersionKey
import com.music.innertube.models.IpVersion
import okhttp3.Dns
import java.net.InetAddress
import java.net.Inet4Address
import java.net.Inet6Address
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Event
import com.mochyy.mochymusic.db.entities.FormatEntity
import com.mochyy.mochymusic.db.entities.LyricsEntity
import com.mochyy.mochymusic.db.entities.RelatedSongMap
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.di.DownloadCache
import com.mochyy.mochymusic.di.PlayerCache
import com.mochyy.mochymusic.eq.AudioFxService
import com.mochyy.mochymusic.eq.AudioLabStore
import com.mochyy.mochymusic.eq.EqualizerService
import com.mochyy.mochymusic.eq.audio.CustomEqualizerAudioProcessor
import com.mochyy.mochymusic.eq.audio.LoudnessAudioProcessor
import com.mochyy.mochymusic.eq.audio.ReverbAudioProcessor
import com.mochyy.mochymusic.eq.audio.EightDAudioProcessor
import com.mochyy.mochymusic.eq.audio.SpatialAudioProcessor
import com.mochyy.mochymusic.extensions.SilentHandler
import com.mochyy.mochymusic.extensions.collect
import com.mochyy.mochymusic.extensions.collectLatest
import com.mochyy.mochymusic.extensions.currentMetadata
import com.mochyy.mochymusic.extensions.findNextMediaItemById
import com.mochyy.mochymusic.extensions.isAutoplay
import com.mochyy.mochymusic.extensions.isManualQueued
import com.mochyy.mochymusic.extensions.withAutoplay
import com.mochyy.mochymusic.extensions.withManualQueued
import com.mochyy.mochymusic.extensions.mediaItems
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.extensions.setOffloadEnabled
import com.mochyy.mochymusic.extensions.toEnum
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.extensions.toPersistQueue
import com.mochyy.mochymusic.extensions.toQueue
import com.mochyy.mochymusic.lyrics.LyricsHelper
import com.mochyy.mochymusic.models.PersistPlayerState
import com.mochyy.mochymusic.models.PersistQueue
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.audio.SilenceDetectorAudioProcessor
import com.mochyy.mochymusic.playback.audio.HapticAudioProcessor
import com.mochyy.mochymusic.playback.audio.CrossmixClockSink
import com.mochyy.mochymusic.playback.audio.CrossmixTransitionAudioProcessor
import com.mochyy.mochymusic.playback.audio.pass.LabSound
import com.mochyy.mochymusic.playback.audio.pass.AudioPass
import com.mochyy.mochymusic.playback.audio.pass.PassRouterSink
import com.mochyy.mochymusic.playback.audio.pass.PassSink
import com.mochyy.mochymusic.playback.audio.pass.PassBlocker
import com.mochyy.mochymusic.playback.audio.pass.clearPassBlockers
import com.mochyy.mochymusic.playback.audio.pass.PassBlockersBefore
import com.mochyy.mochymusic.playback.audio.pass.restorePassBlockers
import com.mochyy.mochymusic.playback.audio.pass.passBlockersOf
import com.mochyy.mochymusic.constants.MusicHapticsEnabledKey
import com.mochyy.mochymusic.constants.MusicHapticsSensitivityKey
import com.mochyy.mochymusic.constants.HapticSensitivity
import android.os.Vibrator
import android.os.VibratorManager
import android.os.VibrationEffect
import com.mochyy.mochymusic.playback.queues.EmptyQueue
import com.mochyy.mochymusic.playback.queues.ListQueue
import kotlinx.coroutines.cancel
import com.mochyy.mochymusic.playback.queues.Queue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.playback.queues.filterExplicit
import com.mochyy.mochymusic.playback.queues.filterVideoSongs
import com.mochyy.mochymusic.utils.NotRecommended
import com.mochyy.mochymusic.utils.CoilBitmapLoader
import com.mochyy.mochymusic.utils.NetworkConnectivityObserver
import com.mochyy.mochymusic.scrobble.ScrobbleTimer
import com.mochyy.mochymusic.scrobble.Scrobbler
import com.mochyy.mochymusic.utils.SyncUtils
import com.mochyy.mochymusic.utils.YTPlayerUtils
import com.mochyy.mochymusic.constants.ShowStreamSourceToastKey
import com.mochyy.mochymusic.constants.YtReportPlaysKey
import com.mochyy.mochymusic.constants.ForcePlaybackKey
import com.mochyy.mochymusic.constants.transitionModeOf
import com.mochyy.mochymusic.constants.CrossmixAlwaysMixKey
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.reportException
import com.mochyy.mochymusic.widget.MochyWidgetManager
import com.mochyy.mochymusic.widget.MusicWidgetReceiver
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import timber.log.Timber
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.LocalDateTime
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.seconds

private const val INSTANT_SILENCE_SKIP_STEP_MS = 15_000L

/** A saved volume below this is taken as one saved while muted or mid-fade, not the user's own. */
private const val MinRestoredVolume = 0.02f
private const val INSTANT_SILENCE_SKIP_SETTLE_MS = 350L

// how often at most a speed or pitch being dragged reaches the player; quick enough to feel live
private const val SpeedApplyGapMs = 60L

// the longest the playback loop may sleep while playing; the position the lyrics, seek bar and video sync read only moves when it wakes
private const val PositionWakeUs = 100_000L

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@androidx.annotation.OptIn(UnstableApi::class)
/** A stream that failed at [startedAt] (elapsedRealtime) and skips to the next track [timeoutMs] later. */
data class StreamFailure(val startedAt: Long, val timeoutMs: Long)

@AndroidEntryPoint
class MusicService :
    MediaLibraryService(),
    Player.Listener,
    PlaybackStatsListener.Callback {
    @Inject
    lateinit var database: MusicDatabase

    @Inject
    lateinit var lyricsHelper: LyricsHelper

    @Inject
    lateinit var syncUtils: SyncUtils

    @Inject
    lateinit var mediaLibrarySessionCallback: MediaLibrarySessionCallback

    @Inject
    lateinit var equalizerService: EqualizerService

    /** Audio Lab: owns the equalizer and Audio FX settings and pushes them to the processors live */
    @Inject
    lateinit var audioLab: AudioLabStore

    @Inject
    lateinit var audioFx: AudioFxService

    // speed and pitch kept for single songs, over audio lab's for everything else
    @Inject
    lateinit var songTuning: SongTuning

    @Inject
    lateinit var scrobbler: Scrobbler

    /** the Discord status; it does nothing until the user signs in on the Discord page */
    @Inject
    lateinit var discordPresence: com.mochyy.mochymusic.discord.DiscordPresence

    /** source modules (Apple Music): asked for a stream before YouTube */
    @Inject
    lateinit var sourceModules: com.mochyy.mochymusic.modules.SourceModules

    @Inject
    lateinit var widgetManager: MochyWidgetManager

    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var legacyFocusListener: AudioManager.OnAudioFocusChangeListener? = null
    private var lastAudioFocusState = AudioManager.AUDIOFOCUS_NONE
    private var wasPlayingBeforeAudioFocusLoss = false
    private var hasAudioFocus = false
    private var reentrantFocusGain = false
    private var mixWithOtherApps = false
    private var wasPlayingBeforeCall = false
    private val callWatcher by lazy { CallWatcher(this, ::onCallChanged) }
    private var wasPlayingBeforeVolumeMute = false
    private var isPausedByVolumeMute = false
    var preferredDeviceId: Int? = null
        private set

    /** the outputs, the one picked in the player, the usb dac's mixer, and whether 32-bit float may pass */
    val audioOutputs by lazy { com.mochyy.mochymusic.playback.audio.AudioOutputs(this) }

    /** the exclusive output every player shares: bit-perfect, aaudio exclusive and the direct usb driver */
    val audioPass by lazy { AudioPass(this, audioOutputs) }

    // what keeps songs off the exclusive output right now: audio pass lists them and the router reads them
    private val _passBlockers = MutableStateFlow<Set<PassBlocker>>(emptySet())
    val passBlockers: StateFlow<Set<PassBlocker>> = _passBlockers.asStateFlow()
    // each player's stats for nerds; weak like the spectra, so a released player takes its own along
    private val playerInspectors = java.util.WeakHashMap<Player, StreamInspector>()

    /** what [player]'s song really is on its way out, for stream info */
    fun inspectorOf(player: Player): StreamInspector? = playerInspectors[player]

    private var crossfadeEnabled = false
    private var crossfadeDuration = 5000f
    private var crossfadeGapless = true
    private var crossmixMode = CrossmixMode.OFF
    private var crossmixSettings = CrossmixSettings.Default
    private var crossfadeTriggerJob: Job? = null

    private val secondaryPlayerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            Timber.tag(TAG).e(error, "Secondary player error")
            secondaryPlayer?.stop()
            secondaryPlayer?.clearMediaItems()
            // dropped without this, its decoders and audio track stayed alive with nothing to free them
            secondaryPlayer?.let { failed ->
                failed.removeListener(this)
                playerCrossmixProcessors.remove(failed)
                playerSilenceProcessors.remove(failed)
                playerReplayGain.remove(failed)
                playerTrackLevels.remove(failed)
                unregisterEqualizer(failed)
                failed.release()
            }
            secondaryPlayer = null
        }
    }

    private var scope = CoroutineScope(Dispatchers.Main) + Job()

    private val binder = MusicBinder()

    inner class MusicBinder : Binder() {
        val service: MusicService
            get() = this@MusicService
    }

    private lateinit var connectivityManager: ConnectivityManager
    lateinit var connectivityObserver: NetworkConnectivityObserver
    val waitingForNetworkConnection = MutableStateFlow(false)

    /** A stream that failed and is counting down to a skip; null when nothing has failed. */
    val streamFailure = MutableStateFlow<StreamFailure?>(null)
    private var failureJob: Job? = null
    private val isNetworkConnected = MutableStateFlow(false)
    // tracks live playback so background timers rest completely while paused
    private val isPlayingFlow = MutableStateFlow(false)

    private lateinit var audioQuality: com.mochyy.mochymusic.constants.AudioQuality
    private lateinit var ipVersion: IpVersion

    private var currentQueue: Queue = EmptyQueue
    var queueTitle: String? = null

    // Bumped whenever the queue is replaced, so in-flight loads for an old queue don't append to the new one.
    private var queueGeneration = 0
    private var initialQueueLoading = false
    private var runwayJob: Job? = null

    // Radio source used to keep the queue going once the current queue runs out (infinite queue).
    private var infiniteSource: Queue? = null
    private val usedInfiniteSeeds = HashSet<String>()
    // Seeds whose radio couldn't be loaded (usually a network error), given another go on a retry.
    private val failedInfiniteSeeds = HashSet<String>()

    // When the runway gives up with the queue running dry, it tries again after a growing delay,
    // rather than leaving a single searched song with nothing after it until the next song change.
    private var runwayRetryJob: Job? = null
    private var runwayRetries = 0

    // The settings cache picks up a write a moment after it lands, so right after the toggle the
    // service goes by what was just set until the cache agrees.
    private var pendingInfiniteQueue: Boolean? = null
    // the queue is a radio someone asked for with Start radio, so it never runs dry with autoplay off
    private var radioByChoice = false

    // Lining up Autoplay ahead of time is a nicety, so after an attempt that found nothing (offline,
    // only local songs) it waits a while instead of retrying on every song change.
    private var autoplayPreviewRetryAt = 0L

    val currentMediaMetadata = MutableStateFlow<com.mochyy.mochymusic.models.MediaMetadata?>(null)
    private val currentSong =
        currentMediaMetadata
            .flatMapLatest { mediaMetadata ->
                database.song(mediaMetadata?.id)
            }.stateIn(scope, SharingStarted.Lazily, null)
    private val currentFormat =
        currentMediaMetadata.flatMapLatest { mediaMetadata ->
            database.format(mediaMetadata?.id)
        }

    lateinit var playerVolume: MutableStateFlow<Float>
    val isMuted = MutableStateFlow(false)

    fun toggleMute() {
        val newMutedState = !isMuted.value
        isMuted.value = newMutedState

        player.volume = if (newMutedState) 0f else playerVolume.value
    }

    fun setMuted(muted: Boolean) {
        isMuted.value = muted

        player.volume = if (muted) 0f else playerVolume.value
    }

    /** audio pass's "turn these off": every setting that keeps songs off the exclusive output goes back to neutral, remembering how it was */
    fun clearPassBlockers() {
        // audio lab and the volume are read before anything changes; the preferences inside the same edit that clears them
        val lab = audioLab
        val volume = playerVolume.value
        scope.launch {
            dataStore.edit { prefs ->
                prefs[AudioPassRestoreKey] = passJson.encodeToString(PassBlockersBefore.of(prefs, lab, volume))
                prefs.clearPassBlockers()
            }
        }
        audioLab.clearPassBlockers()
        playerVolume.value = 1f
    }

    /** "turn these back on": everything "turn these off" switched off goes back to how it was */
    fun restorePassBlockers() {
        scope.launch {
            var before: PassBlockersBefore? = null
            dataStore.edit { prefs ->
                before = prefs[AudioPassRestoreKey]?.let { runCatching { passJson.decodeFromString<PassBlockersBefore>(it) }.getOrNull() }
                before?.let(prefs::restorePassBlockers)
                prefs.remove(AudioPassRestoreKey)
            }
            before?.let {
                audioLab.restorePassBlockers(it)
                playerVolume.value = it.playerVolume
            }
        }
    }

    /** whether there's a "turn these back on" waiting */
    val canRestorePassBlockers: Flow<Boolean> by lazy { dataStore.data.map { it[AudioPassRestoreKey] != null }.distinctUntilChanged() }

    fun setPreferredAudioDevice(deviceId: Int?) {
        preferredDeviceId = deviceId
        audioOutputs.select(deviceId)
    }

    // every player follows the picked output: crossmix and crossfade make new ones, which used to fall back to the default
    private fun applyOutputRoute(device: AudioDeviceInfo?) {
        playerCrossmixProcessors.keys.forEach { (it as? ExoPlayer)?.setPreferredAudioDevice(device) }
        if (::player.isInitialized) player.setPreferredAudioDevice(device)
        secondaryPlayer?.setPreferredAudioDevice(device)
        fadingPlayer?.setPreferredAudioDevice(device)
    }

    lateinit var sleepTimer: SleepTimer

    @Inject
    @PlayerCache
    lateinit var playerCache: SimpleCache

    @Inject
    @DownloadCache
    lateinit var downloadCache: SimpleCache
    private val resolvedStreamSources = java.util.concurrent.ConcurrentHashMap<String, String>()
    // Force playback: for each song, the providers that already failed on it, passed over next time
    private val failedSources = java.util.concurrent.ConcurrentHashMap<String, MutableSet<String>>()
    // when each song's first failure above was, so they're forgotten after FailedSourceMemoryMs
    private val failedSourcesAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** the request headers each source module stream needs, by its cache key */
    private val moduleStreamHeaders = java.util.concurrent.ConcurrentHashMap<String, Map<String, String>>()
    // which provider each song was last handed to (a module id, or "youtube")
    private val resolvedSourceIds = java.util.concurrent.ConcurrentHashMap<String, String>()
    // the providers picked by hand in stream info, by song; they win over the order until they stop having it
    private val forcedRoutes = java.util.concurrent.ConcurrentHashMap<String, ForcedRoute>()
    private val _playingFrom = MutableStateFlow<Map<String, PlayingFrom>>(emptyMap())
    /** where each song played from, for stream info's provider row */
    val playingFrom = _playingFrom.asStateFlow()
    /** stream info's "force change": stops, asks the picked provider up to 20 times, then reloads from it */
    val providerSwitch by lazy { ProviderSwitch({ scope }, ProviderSwitchHost()) }
    /** what each song is playing as, by media id, for the player's format badge */
    val streamFacts = MutableStateFlow<Map<String, StreamFacts>>(emptyMap())
    /**
     * What this phone had no decoder for, by song ("No FLAC decoder available on this phone"),
     * and the provider whose stream it was: told with what plays instead once its format is
     * known, or as the reason when nothing does.
     */
    private data class DecoderNotice(val text: String, val from: String?)
    private val decoderNotices = java.util.concurrent.ConcurrentHashMap<String, DecoderNotice>()
    private var lastAnnouncedSourceMediaId: String? = null
    lateinit var player: ExoPlayer
        private set
    private var secondaryPlayer: ExoPlayer? = null
    private var fadingPlayer: ExoPlayer? = null
    private var isCrossfading = false
    private var crossfadeJob: Job? = null

    // "blend skips": skips and backs cross over on two players, the neighbours' first seconds fetched ahead
    @Volatile private var skipBlend = false
    // how many songs coming up get their start fetched, so a few skips in a row still blend
    @Volatile private var blendAhead = 1
    private var prefetchJob: Job? = null

    // "studio version for music videos": a music video plays its song's studio upload when there is one
    @Volatile private var studioForVideos = false
    // the outgoing song keeps its own normalisation on its own audio session until it's let go;
    // one shared enhancer used to be handed the next song's gain mid-fade
    private var fadingLoudnessEnhancer: LoudnessEnhancer? = null
    private var loudnessEnhancerSessionId = C.AUDIO_SESSION_ID_UNSET
    // set while Crossmix replays the song-change hooks for the song it just handed over to
    private var promotingCrossmix = false
    private var crossmixAnalysisInit = false
    private val crossmixAnalysisRepository by lazy {
        crossmixAnalysisInit = true
        CrossmixAnalysisRepository(applicationContext) { createDataSourceFactory() }
    }
    // the stream info sheet's audio analysis; nothing is made until someone opens it
    private var audioAnalysisInit = false
    val audioAnalysis by lazy {
        audioAnalysisInit = true
        com.mochyy.mochymusic.playback.analysis.AudioAnalysisRepository(
            context = applicationContext,
            crossmix = crossmixAnalysisRepository,
            dataSourceFactory = { createDataSourceFactory() },
            playingStream = { mediaId -> playingStreams[mediaId] },
            mediaSourceFactory = ::analysisMediaSourceFactory,
        )
    }
    private var crossmixDirectorInit = false
    private val crossmixDirector by lazy {
        crossmixDirectorInit = true
        CrossmixDirector(scope, CrossmixHost(), crossmixAnalysisRepository)
    }
    private var mixItPreviewInit = false
    private val mixItPreview by lazy {
        mixItPreviewInit = true
        MixItPreviewController(scope, MixItPreviewHost())
    }
    /** live preview playhead & playback state for the Mix It Transition Editor */
    val mixItPreviewState: kotlinx.coroutines.flow.StateFlow<MixItPreviewState>
        get() = mixItPreview.state

    // active playlist's Mix It configuration, kept hot in memory from Room so schedule() never blocks
    private var activePlaylistId: String? = null
    private val activePlaylistIdFlow = MutableStateFlow<String?>(null)
    val activePlaylistIdState: kotlinx.coroutines.flow.StateFlow<String?> get() = activePlaylistIdFlow
    private val activePlaylistMixItEnabledFlow = MutableStateFlow(false)
    private val mixItPreviewActiveFlow = MutableStateFlow(false)
    private var mixItObserverJob: kotlinx.coroutines.Job? = null
    @Volatile private var activePlaylistMixItEnabled = false
    @Volatile private var activePlaylistFallback = com.mochyy.mochymusic.mixit.MixItFallbackMode.APP_DEFAULT
    @Volatile private var activePlaylistTransitions: Map<Pair<String, String>, com.mochyy.mochymusic.db.entities.PlaylistTransition> = emptyMap()

    private fun observeActivePlaylistMixIt(playlistId: String?) {
        if (activePlaylistId == playlistId && (playlistId == null || mixItObserverJob?.isActive == true)) return
        activePlaylistId = playlistId
        activePlaylistIdFlow.value = playlistId
        mixItObserverJob?.cancel()
        mixItObserverJob = null
        activePlaylistMixItEnabled = false
        activePlaylistMixItEnabledFlow.value = false
        activePlaylistFallback = com.mochyy.mochymusic.mixit.MixItFallbackMode.APP_DEFAULT
        activePlaylistTransitions = emptyMap()
        if (playlistId == null) return
        mixItObserverJob = scope.launch {
            kotlinx.coroutines.flow.combine(
                database.playlist(playlistId),
                database.playlistTransitions(playlistId),
            ) { playlist, transitions ->
                Triple(
                    playlist?.playlist?.mixItEnabled == true,
                    com.mochyy.mochymusic.mixit.MixItFallbackMode.fromName(playlist?.playlist?.mixItFallback),
                    transitions.associateBy { it.fromSongId to it.toSongId },
                )
            }.collect { (enabled, fallback, map) ->
                activePlaylistMixItEnabled = enabled
                activePlaylistMixItEnabledFlow.value = enabled
                activePlaylistFallback = fallback
                activePlaylistTransitions = map
                // Custom DSP transitions require offload disabled so the audio processor receives PCM
                if (enabled) runCatching { player.setOffloadEnabled(false) }
                crossmixDirector.onSettingsChanged()
                scheduleCrossfade()
            }
        }
    }

    fun startMixItPreview(
        outItem: MediaItem,
        inItem: MediaItem,
        transition: com.mochyy.mochymusic.db.entities.PlaylistTransition,
        outDurationMs: Long,
        inDurationMs: Long,
        outAnalysis: com.mochyy.mochymusic.crossmix.TrackAnalysis?,
        inAnalysis: com.mochyy.mochymusic.crossmix.TrackAnalysis?,
    ) {
        mixItPreview.start(outItem, inItem, transition, outDurationMs, inDurationMs, outAnalysis, inAnalysis)
    }

    fun stopMixItPreview() {
        if (mixItPreviewInit) mixItPreview.stop()
    }

    suspend fun analyzeTrackForMixIt(
        item: MediaItem,
        onPartial: ((com.mochyy.mochymusic.crossmix.TrackAnalysis) -> Unit)? = null,
    ): com.mochyy.mochymusic.crossmix.TrackAnalysis? =
        crossmixAnalysisRepository.analyze(item, wholeTrack = true, forEditor = true, onPartial = onPartial)

    fun cachedTrackAnalysis(mediaId: String): com.mochyy.mochymusic.crossmix.TrackAnalysis? =
        crossmixAnalysisRepository.cachedFromDisk(mediaId)

    fun cachedTrackBpm(mediaId: String): Int? =
        crossmixAnalysisRepository.cachedReliableBpm(mediaId)

    suspend fun fetchLyricsForMixIt(item: MediaItem): String? = withContext(Dispatchers.IO) {
        val stored = runCatching { database.lyrics(item.mediaId).first()?.lyrics }.getOrNull()
        if (stored != null) return@withContext stored.takeUnless { it == LyricsEntity.LYRICS_NOT_FOUND }
        val metadata = item.metadata ?: return@withContext null
        val found = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
            runCatching { lyricsHelper.getLyrics(metadata) }.getOrNull()
        } ?: return@withContext null
        if (found.provider == com.mochyy.mochymusic.lyrics.LyricsHelper.NoConnectionProvider) return@withContext null
        runCatching {
            database.query { upsert(LyricsEntity(id = metadata.id, lyrics = found.lyrics, provider = found.provider)) }
        }
        found.lyrics.takeUnless { it == LyricsEntity.LYRICS_NOT_FOUND }
    }

    fun notifyMixItChanged(playlistId: String) {
        if (activePlaylistId == playlistId) {
            crossmixDirector.onSettingsChanged()
            scheduleCrossfade()
            return
        }
        // If the live queue came from this playlist without a playlistId tag (e.g. restored from
        // an older saved queue, started from Home, or before Mix It was toggled on), attach it now.
        if (activePlaylistId == null && player.mediaItemCount >= 2) {
            val currentTitle = queueTitle
            val currentId = player.currentMediaItem?.mediaId
            val nextIdx = player.nextMediaItemIndex
            val nextId = if (nextIdx != C.INDEX_UNSET) player.getMediaItemAt(nextIdx).mediaId else null
            scope.launch {
                val matches = withContext(Dispatchers.IO) {
                    val entity = database.playlistEntityBlocking(playlistId) ?: return@withContext false
                    val songIds = database.playlistSongs(playlistId).first().mapTo(HashSet()) { it.song.id }
                    val currentInPlaylist = currentId != null && currentId in songIds
                    val nextInPlaylist = nextId != null && nextId in songIds
                    (currentTitle != null && currentTitle == entity.name && currentInPlaylist) ||
                        (currentInPlaylist && nextInPlaylist)
                }
                if (matches && activePlaylistId == null) {
                    observeActivePlaylistMixIt(playlistId)
                    if (dataStore.get(PersistentQueueKey, true)) saveQueueToDisk(onlyChanges = true)
                }
            }
        }
    }
    // fades and layered effects for pause, play and skips; the app's buttons and the media session both go through it
    val transport by lazy { TransportTransitions({ scope }, TransportHost()) }
    /** Crossmix is playing two songs together right now, for the player's "Mixing…" note */
    val crossmixMixing = MutableStateFlow(false)
    // every line Crossmix decides, sent out as it happens so a test can pop each one up as a notification
    val crossmixStatus = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** plans this song's Crossmix hand-over, then jumps to just before it: for trying mixes out */
    fun testCrossmix() = crossmixDirector.testMix()

    /** the stream each song was handed to the player as, when it wasn't the plain YouTube one */
    private val playingStreams = java.util.concurrent.ConcurrentHashMap<String, com.mochyy.mochymusic.playback.custom.CustomStreamResult>()

    // streams opened only to be listened to (a music video matched against its song); a failure there isn't the user's playback failing
    private val listeningOnlyStreams: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    // matches a song's recording against its music video's, for the video background and for a music video's lyrics
    private var videoAudioSyncInit = false
    private val videoAudioSync by lazy {
        videoAudioSyncInit = true
        com.mochyy.mochymusic.lyrics.VideoAudioSync({ createDataSourceFactory() }, listeningOnlyStreams)
    }

    // where songId's recording sits inside videoId's, found by listening to both; null when they don't share it
    suspend fun matchSongToVideo(songId: String, videoId: String): com.mochyy.mochymusic.lyrics.SongVideoMap? {
        val current = withContext(Dispatchers.Main) { player.currentMediaItem }
        fun sourceOf(id: String): com.mochyy.mochymusic.lyrics.VideoAudioSync.Source {
            if (current != null && current.mediaId == id) {
                val (uri, key) = lyricsAudioSource(current)
                return com.mochyy.mochymusic.lyrics.VideoAudioSync.Source(uri, key, listeningOnly = false)
            }
            return com.mochyy.mochymusic.lyrics.VideoAudioSync.Source(id.toUri(), id, listeningOnly = true)
        }
        return videoAudioSync.match(sourceOf(songId), sourceOf(videoId))
    }

    /** Lyrics auto offset; the lyrics offset sheet starts it and shows how it's going. */
    private var lyricsAutoSyncInit = false
    val lyricsAutoSync by lazy {
        lyricsAutoSyncInit = true
        com.mochyy.mochymusic.lyrics.LyricsAutoSync(
            dataSourceFactory = { createDataSourceFactory() },
            saveOffset = { songId, offsetMs -> database.query { updateLyricsOffset(songId, offsetMs) } },
            onUnwatchedResult = ::announceLyricsSync,
        )
    }

    /** Lines the playing song's lyrics up with its singing: see [com.mochyy.mochymusic.lyrics.LyricsAutoSync]. */
    fun autoSyncLyrics(lines: List<com.mochyy.mochymusic.lyrics.LyricsEntry>, currentOffsetMs: Int) {
        val item = player.currentMediaItem ?: return
        val (uri, key) = lyricsAudioSource(item)
        val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
            ?: player.currentMetadata?.duration?.times(1_000L) ?: 0L
        lyricsAutoSync.start(item.mediaId, uri, key, durationMs, lines, currentOffsetMs)
    }

    /**
     * What auto offset listens to: the very stream the player is playing, so the timing it finds
     * is the timing heard. A source module's stream that's a playlist of segments or locked (HLS,
     * DASH, DRM) can't be read as one file; then it's the song's YouTube stream, which nearly
     * always has the same timing.
     */
    private fun lyricsAudioSource(item: androidx.media3.common.MediaItem): Pair<android.net.Uri, String> {
        val stream = playingStreams[item.mediaId]
        if (stream != null && !stream.isHls && !stream.isDash && stream.widevineLicense == null && stream.decryptionKey == null) {
            return stream.streamUrl.toUri() to (stream.cacheKey ?: item.mediaId)
        }
        return (item.localConfiguration?.uri ?: item.mediaId.toUri()) to item.mediaId
    }

    /** A sync that finished with its sheet closed says how it went in the banner. */
    private fun announceLyricsSync(state: com.mochyy.mochymusic.lyrics.LyricsAutoSync.State) {
        val text = when (state) {
            is com.mochyy.mochymusic.lyrics.LyricsAutoSync.State.Synced -> "Lyrics synced to the singing"
            is com.mochyy.mochymusic.lyrics.LyricsAutoSync.State.Failed -> state.message
            else -> return
        }
        Handler(Looper.getMainLooper()).post { showBanner(text) }
    }

    private data class CrossfadeConfig(
        val mode: CrossmixMode,
        val enabled: Boolean,
        val durationSeconds: Float,
        val disableForGaplessAlbums: Boolean,
    )

    private lateinit var mediaSession: MediaLibrarySession

    // the line being sung on android auto's own player while a car is connected
    private var carLyrics: CarLyrics? = null

    // the line being sung floating over other apps, when it's turned on
    private var floatingLyrics: com.mochyy.mochymusic.floating.FloatingLyrics? = null

    // the line being sung as a live update, what hyperos shows on its island; android 16+ only, vivo's island gets it through carLyrics
    private var islandLyrics: IslandLyrics? = null

    // what android auto's templated player reads, handed over by the car app
    val platformSessionToken: android.media.session.MediaSession.Token
        get() = mediaSession.platformToken

    private val playerInitialized = MutableStateFlow(false)
    val isPlayerReady: kotlinx.coroutines.flow.StateFlow<Boolean> = playerInitialized.asStateFlow()

    private val _playerFlow = MutableStateFlow<ExoPlayer?>(null)
    val playerFlow = _playerFlow.asStateFlow()

    private val playerSilenceProcessors = HashMap<Player, SilenceDetectorAudioProcessor>()
    private val playerReplayGain = HashMap<Player, com.mochyy.mochymusic.eq.audio.ReplayGainTags>()
    private val playerTrackLevels = HashMap<Player, com.mochyy.mochymusic.eq.audio.TrackLevel>()
    // each player's equaliser, so it's unregistered when that player goes (crossfades make many)
    private val playerEqProcessors = HashMap<Player, CustomEqualizerAudioProcessor>()
    private val playerCrossmixProcessors = HashMap<Player, CrossmixTransitionAudioProcessor>()
    // each player's ear for the visualizer; weak, so a player let go takes its own with it
    private val playerSpectra = java.util.WeakHashMap<Player, com.mochyy.mochymusic.playback.audio.AudioSpectrum>()

    /** what [player] is playing, as bands for the visualizer (the main thread's) */
    fun spectrumOf(player: Player): com.mochyy.mochymusic.playback.audio.AudioSpectrum? = playerSpectra[player]


    private val instantSilenceSkipEnabled = MutableStateFlow(false)

    private var isAudioEffectSessionOpened = false
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var eightDReverb: PresetReverb? = null
    private var eightDReverbSessionId = C.AUDIO_SESSION_ID_UNSET
    private lateinit var hapticAudioProcessor: HapticAudioProcessor

    /** When a play counts for Last.fm and Libre.fm; the scrobbler skips services that aren't signed in. */
    private val scrobbleTimer by lazy { ScrobbleTimer({ scope }, scrobbler) }

    // counts each youtube song people really listen to as a play on youtube, unless app behaviour turns it off
    private val playReporter by lazy { YouTubePlayReporter({ scope }, { player.currentPosition }) }

    val automixItems = MutableStateFlow<List<MediaItem>>(emptyList())

    private var originalQueueSize: Int = 0

    private var consecutivePlaybackErr = 0
    private var retryJob: Job? = null
    private var retryCount = 0
    private var silenceSkipJob: Job? = null

    private val songUrlCache = HashMap<String, Pair<String, Long>>()

    /**
     * Headers that must accompany the stream request for each track, keyed by media id.
     * googlevideo checks Origin/Referer against the client that issued the url, so a cached
     * url replayed without them is rejected.
     */
    private val songStreamHeaders = java.util.concurrent.ConcurrentHashMap<String, Map<String, String>>()

    // songs youtube refused that play their music video's sound instead, said once each time one starts
    private val musicVideoAudioSongs = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var lastMusicVideoNoticeId: String? = null

    private val bypassCacheForQualityChange = mutableSetOf<String>()

    private var currentMediaIdRetryCount = mutableMapOf<String, Int>()
    private val MAX_RETRY_PER_SONG = 3
    private val RETRY_DELAY_MS = 1000L
    private val STREAM_RETRY_INTERVAL_MS = 5000L

    private val recentlyFailedSongs = mutableSetOf<String>()
    private var failedSongsClearJob: Job? = null

    var castConnectionHandler: CastConnectionHandler? = null
        private set

    private var selfControllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var unregisterMemoryTrim: (() -> Unit)? = null
    private var activeCardPlayer: OriginCardPlayer? = null
    private var crossfadePairListener: Pair<ExoPlayer, Player.Listener>? = null
    private var crossmixPairListener: Pair<ExoPlayer, Player.Listener>? = null
    private val appInForegroundFlow = MutableStateFlow(
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED),
    )
    @Volatile
    private var needsFinePositionWake = true
    // lyrics in the notification rest while nobody can see them
    private val screenOnFlow = MutableStateFlow(true)
    private var screenReceiverRegistered = false
    private val queueSaveMutex = kotlinx.coroutines.sync.Mutex()

    private val appLifecycleObserver = androidx.lifecycle.LifecycleEventObserver { _, _ ->
        val visible = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        val cameBack = visible && !appInForegroundFlow.value
        appInForegroundFlow.value = visible
        updateFinePositionWake()
        // the discord preview in settings skipped updates while hidden, so catch it up on the way back
        if (cameBack) publishPresence()
    }

    private val screenStateReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOnFlow.value = false
                    stopWidgetUpdates()
                    updateFinePositionWake()
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOnFlow.value = true
                    updateFinePositionWake()
                    if (player.isPlaying && widgetManager.hasTickingWidgets && widgetUpdateJob == null) {
                        startWidgetUpdates()
                    }
                }
            }
        }
    }

    // keeps the 100 ms position wake on only while the app, a lyric widget or a mix is following the position
    private fun updateFinePositionWake() {
        val screenInteractive = powerManager?.isInteractive != false
        val crossmixActive = crossmixDirectorInit && crossmixDirector.isArmingOrRunning
        needsFinePositionWake = appInForegroundFlow.value ||
            isCrossfading ||
            crossmixMixing.value ||
            crossmixActive ||
            (screenInteractive && widgetManager.hasTickingWidgets)
    }

    // floating, car and island lyrics follow the song after the app hides, so the playback thread reads their flags live
    private fun wantsFinePosition(): Boolean =
        needsFinePositionWake || floatingLyrics?.isOpen == true || carLyrics?.isActive == true || islandLyrics?.isActive == true

    // the session's new wrapper, with the old one let go so it can't keep a finished player alive
    private fun wrapSessionPlayer(base: ExoPlayer): OriginCardPlayer {
        activeCardPlayer?.detach()
        val wrapped = OriginCardPlayer(sessionPlayer(base)) { id ->
            currentSong.value?.takeIf { it.id == id }?.song?.liked == true
        }
        activeCardPlayer = wrapped
        return wrapped
    }

    private fun trimServiceCaches() {
        val now = System.currentTimeMillis()
        val keepIds = HashSet<String>(4)
        runCatching {
            player.currentMediaItem?.mediaId?.let(keepIds::add)
            val next = player.nextMediaItemIndex
            if (next in 0 until player.mediaItemCount) {
                keepIds.add(player.getMediaItemAt(next).mediaId)
            }
        }
        synchronized(songUrlCache) {
            songUrlCache.entries.removeIf { (id, entry) -> id !in keepIds && entry.second <= now }
            if (songUrlCache.size > 64) {
                songUrlCache.keys.retainAll(keepIds)
            }
        }
        songStreamHeaders.keys.retainAll(keepIds)
        moduleStreamHeaders.keys.removeIf { key -> keepIds.none { key.endsWith("|$it") || key == it } }
        resolvedStreamSources.keys.retainAll(keepIds)
        resolvedSourceIds.keys.retainAll(keepIds)
        failedSources.keys.retainAll(keepIds)
        failedSourcesAt.keys.retainAll(keepIds)
        decoderNotices.keys.retainAll(keepIds)
        playingStreams.keys.retainAll(keepIds)
        recoveredSongs.retainAll(keepIds)
        musicVideoAudioSongs.retainAll(keepIds)
        forcedRoutes.keys.retainAll(keepIds)
        currentMediaIdRetryCount.keys.retainAll(keepIds)
        if (artistPhotos.size > 64) artistPhotos.clear()
        if (artistPhotoAsked.size > 128) artistPhotoAsked.clear()
        if (usedInfiniteSeeds.size > 64) usedInfiniteSeeds.clear()
        if (failedInfiniteSeeds.size > 64) failedInfiniteSeeds.clear()
        streamFacts.update { all -> all.filterKeys { it in keepIds } }
        _playingFrom.update { all -> all.filterKeys { it in keepIds } }
        playerCrossmixProcessors.values.forEach { it.releaseIdleBuffers() }
        if (crossmixAnalysisInit) crossmixAnalysisRepository.trimMemory()
        scope.launch { widgetManager.trimMemory(isPlaying = player.isPlaying) }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            super.onAudioDevicesAdded(addedDevices)
            val hasBluetooth = addedDevices?.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            } == true

            if (hasBluetooth) {
                if (dataStore.get(ResumeOnBluetoothConnectKey, false)) {
                    if (player.playbackState == Player.STATE_READY && !player.isPlaying) {
                        player.play()
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true

        playerInitialized.value = false

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = getSystemService(NotificationManager::class.java)
                nm?.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.music_player),
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
            val pending = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE
            )
            val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.music_player))
                .setContentText("")
                .setSmallIcon(R.drawable.mochy_notification)
                .setContentIntent(pending)
                .setOngoing(true)
                .build()
            startForeground(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to create foreground notification")
            reportException(e)
        }

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider(
                this,
                { NOTIFICATION_ID },
                CHANNEL_ID,
                R.string.music_player
            )
                .apply {
                    setSmallIcon(R.drawable.mochy_notification)
                },
        )
        audioOutputs.onRouteChanged = ::applyOutputRoute
        audioOutputs.preferUsb = dataStore.get(PreferUsbDacKey, false)
        audioOutputs.passthrough = dataStore.get(UsbPassthroughKey, false)
        audioOutputs.resampler = dataStore.get(HiFiResamplerKey, false)
        audioOutputs.start()
        audioPass.start()
        player = createExoPlayer()
        player.addListener(this@MusicService)
        scope.launch {
            audioLab.eightD.collect(::updateEightDReverb)
        }
        observeOutputSettings()
        dropLocalSongCopies()
        sleepTimer = SleepTimer(scope, player)
        player.addListener(sleepTimer)

        scope.launch {
            dataStore.data
                .map { prefs ->
                    Triple(
                        prefs[MusicHapticsEnabledKey] ?: false,
                        prefs[MusicHapticsSensitivityKey]?.toEnum(HapticSensitivity.MEDIUM) ?: HapticSensitivity.MEDIUM,
                        prefs[com.mochyy.mochymusic.constants.HapticFocusKey]?.toEnum(com.mochyy.mochymusic.constants.HapticFocus.VIBE)
                            ?: com.mochyy.mochymusic.constants.HapticFocus.VIBE,
                    )
                }
                .distinctUntilChanged()
                .collect { (enabled, sensitivity, focus) ->
                    hapticAudioProcessor.enabled = enabled
                    hapticAudioProcessor.sensitivity = sensitivity
                    hapticAudioProcessor.focus = focus
                }
        }

        playerInitialized.value = true
        Timber.tag(TAG).d("Player successfully initialized")

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        setupAudioFocusRequest()

        mediaLibrarySessionCallback.apply {
            service = this@MusicService
            toggleLike = ::toggleLike
            setLiked = ::setLiked
            toggleStartRadio = ::toggleStartRadio
            toggleLibrary = ::toggleLibrary
        }
        val cardPlayer = wrapSessionPlayer(player)
        scope.launch {
            currentSong.map { it?.id to (it?.song?.liked == true) }.distinctUntilChanged().collect { activeCardPlayer?.refresh() }
        }
        mediaSession =
            MediaLibrarySession
                .Builder(this, cardPlayer, mediaLibrarySessionCallback)
                .setSessionActivity(
                    PendingIntent.getActivity(
                        this,
                        0,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                // the same cover comes back done at once, so a new car lyric line doesn't blank the picture while it loads again
                ).setBitmapLoader(CacheBitmapLoader(CoilBitmapLoader(this, scope)))
                .build()
        screenOnFlow.value = powerManager?.isInteractive != false
        val originIsland = hasOriginIsland(this)
        carLyrics = CarLyrics(
            this, CarLyricsSource(database, lyricsHelper), currentMediaMetadata, { player }, cardPlayer.wrappedPlayer as CarLyricsPlayer, scope, screenOnFlow,
            islandOnTitle = originIsland,
        ).also { it.start() }
        floatingLyrics = com.mochyy.mochymusic.floating.FloatingLyrics(
            this, database, CarLyricsSource(database, lyricsHelper), currentMediaMetadata, playerFlow, scope,
        ).also { it.start() }
        if (Build.VERSION.SDK_INT >= 36 && !originIsland) {
            islandLyrics = IslandLyrics(this, CarLyricsSource(database, lyricsHelper), currentMediaMetadata, { player }, scope, screenOnFlow)
                .also { it.start() }
        }
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(appLifecycleObserver)
        if (!screenReceiverRegistered) {
            val screenFilter = android.content.IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            androidx.core.content.ContextCompat.registerReceiver(
                this,
                screenStateReceiver,
                screenFilter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            screenReceiverRegistered = true
        }
        updateFinePositionWake()
        player.repeatMode = dataStore.get(RepeatModeKey, REPEAT_MODE_OFF)

        if (dataStore.get(RememberShuffleAndRepeatKey, true)) {
            player.shuffleModeEnabled = dataStore.get(ShuffleModeKey, false)
        }

        val sessionToken = SessionToken(this, ComponentName(this, MusicService::class.java))
        val controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        selfControllerFuture = controllerFuture
        controllerFuture.addListener({ runCatching { controllerFuture.get() } }, MoreExecutors.directExecutor())

        // prune unbounded per-track caches when the ui hides while leaving playback and dac intact
        unregisterMemoryTrim = com.mochyy.mochymusic.utils.AppMemory.register { level ->
            if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                scope.launch { trimServiceCaches() }
            }
        }

        connectivityManager = getSystemService()!!
        connectivityObserver = NetworkConnectivityObserver(this)

        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)

        audioQuality = dataStore.get(AudioQualityKey).toEnum(com.mochyy.mochymusic.constants.AudioQuality.AUTO)
        ipVersion = dataStore.get(IpVersionKey).toEnum(IpVersion.AUTO)
        // a saved volume of (next to) nothing is almost always left over from the old saving bug
        // (the live volume saved while muted or mid-fade, and copied back into this setting): it
        // started the app silent, so it starts at the default instead
        playerVolume = MutableStateFlow(
            dataStore.get(PlayerVolumeKey, 1f).coerceIn(0f, 1f).let { if (it < MinRestoredVolume) 1f else it },
        )

        initializeCast()

        // Audio FX's speed and pitch, on whichever player is playing. The equalizer and effects need
        // nothing here: the store hands them to the processors live, with no seek or reload.
        scope.launch {
            // a song with its own speed and pitch plays at those, every other song at audio lab's
            combine(audioLab.playback, songTuning.all, currentMediaMetadata) { settings, tunings, metadata ->
                tunings[metadata?.id]?.let { PlaybackParameters(it.speed, it.pitch) }
                    ?: PlaybackParameters(settings.speed, settings.pitch)
            }
                .distinctUntilChanged()
                // a dragged slider sends dozens of steps a second; the player takes the latest one at most every SpeedApplyGapMs
                .conflate()
                .collect { params ->
                    if (player.playbackParameters != params) player.playbackParameters = params
                    delay(SpeedApplyGapMs)
                }
        }

        // a song given its own eq preset in its edit sheet plays through it, every other song through audio lab's curve
        scope.launch {
            combine(songTuning.eqPresets, audioLab.presets, currentMediaMetadata) { picks, _, metadata ->
                picks[metadata?.id]?.let(audioLab::presetById)
            }
                .distinctUntilChanged()
                .collect { audioLab.useSongPreset(it) }
        }

        // the hand edits from the song edit sheet, kept in memory for building queue items and the player
        com.mochyy.mochymusic.songedit.SongEdits.follow(database, scope)

        scope.launch {
            connectivityObserver.networkStatus.collect { isConnected ->
                isNetworkConnected.value = isConnected
                if (isConnected && waitingForNetworkConnection.value) {
                    triggerRetry()
                }

                // a status that didn't go through while offline goes now, not at the next song
                if (isConnected) discordPresence.nudge()
            }
        }

        var isFirstQualityEmit = true
        scope.launch {
            dataStore.data
                .map { it[AudioQualityKey]?.let { value ->
                    com.mochyy.mochymusic.constants.AudioQuality.entries.find { it.name == value }
                } ?: com.mochyy.mochymusic.constants.AudioQuality.AUTO }
                .distinctUntilChanged()
                .collect { newQuality ->
                    val oldQuality = audioQuality
                    audioQuality = newQuality

                    if (isFirstQualityEmit) {
                        isFirstQualityEmit = false
                        Timber.tag("MusicService").i("QUALITY INIT: $newQuality")
                        return@collect
                    }

                    Timber.tag("MusicService").i("QUALITY CHANGED: $oldQuality -> $newQuality")

                    val mediaId = player.currentMediaItem?.mediaId ?: return@collect
                    // a downloaded song plays its own file, and that download is the user's to keep:
                    // the new quality applies to what's streamed from here on
                    if (isFullyDownloaded(mediaId)) return@collect
                    val currentPosition = player.currentPosition
                    val wasPlaying = player.playWhenReady
                    val currentIndex = player.currentMediaItemIndex

                    Timber.tag("MusicService").i("RELOADING STREAM: $mediaId at position ${currentPosition}ms")

                    songUrlCache.remove(mediaId)
                    bypassCacheForQualityChange.add(mediaId)

                    // stop first: the loader holds the cached spans it's reading, and dropping them
                    // under it blocked the main thread
                    player.stop()
                    withContext(Dispatchers.IO) {
                        runCatching { playerCache.removeResource(mediaId) }
                            .onFailure { Timber.tag("MusicService").e(it, "Failed to clear cache for $mediaId") }
                    }
                    player.seekTo(currentIndex, currentPosition)
                    player.prepare()
                    player.playWhenReady = wasPlaying
                }
        }

        scope.launch {
            dataStore.data
                .map { it[IpVersionKey]?.toEnum(IpVersion.AUTO) ?: IpVersion.AUTO }
                .distinctUntilChanged()
                .collect { newIpVersion ->
                    val oldIpVersion = ipVersion
                    ipVersion = newIpVersion

                    if (isFirstQualityEmit) return@collect

                    Timber.tag("MusicService").i("IP VERSION CHANGED: $oldIpVersion -> $newIpVersion")

                    val mediaId = player.currentMediaItem?.mediaId ?: return@collect
                    val currentPosition = player.currentPosition
                    val currentIndex = player.currentMediaItemIndex
                    val wasPlaying = player.isPlaying

                    songUrlCache.remove(mediaId)

                    player.stop()
                    player.seekTo(currentIndex, currentPosition)
                    player.prepare()
                    if (wasPlaying) {
                        player.play()
                    }
                }
        }

        combine(playerVolume, isMuted) { volume, muted ->
            if (muted) 0f else volume
        }.collectLatest(scope) {
            // a running pause or skip fade sets the volume itself each frame, scaled by this; so does a
            // crossfade, and setting it here mid-blend jumped the new song straight to full
            if (!transport.isFading && !isCrossfading) player.volume = it
            if (crossmixDirector.isTransitioning) fadingPlayer?.volume = it
        }

        playerVolume.debounce(1000).collect(scope) { volume ->
            dataStore.edit { settings ->
                settings[PlayerVolumeKey] = volume
            }
        }

        val labSound = combine(
            combine(audioLab.eq, audioLab.reverb, audioLab.loudness, ::Triple),
            audioLab.spatial,
            audioLab.playback,
            audioLab.volume,
            audioLab.stage,
        ) { (eq, reverb, loudness), spatial, playback, volume, stage ->
            LabSound(eq, reverb, loudness, spatial, playback, volume, stage.enabled)
        }.combine(audioLab.mixer.state) { lab, mixer -> lab.copy(mixer = mixer.enabled) }
        combine(dataStore.data, labSound, playerVolume, activePlaylistMixItEnabledFlow) { prefs, lab, volume, mixIt ->
            val blockers = passBlockersOf(prefs, lab, volume)
            if (mixIt) blockers + com.mochyy.mochymusic.playback.audio.pass.PassBlocker.TRANSITIONS else blockers
        }
            .distinctUntilChanged()
            .collect(scope) { _passBlockers.value = it }

        combine(dataStore.data, passBlockers) { prefs, blockers ->
            PassSettings(
                enabled = prefs[UsbPassthroughKey] ?: false,
                mode = prefs[AudioPassModeKey].toEnum(AudioPassMode.Default),
                blocked = blockers.isNotEmpty(),
                fixedVolume = prefs[AudioPassFixedVolumeKey] ?: false,
                driver = prefs[UsbDriverKey].toEnum(com.mochyy.mochymusic.playback.audio.pass.UsbDriver.MOCHY),
            )
        }.distinctUntilChanged().collect(scope) { audioPass.update(it.enabled, it.mode, it.blocked, it.fixedVolume, it.driver) }

        currentSong.debounce(1000).collect(scope) { song ->
            updateNotification()
            updateWidgetUI(player.isPlaying)
        }

        combine(
            currentMediaMetadata.distinctUntilChangedBy { it?.id },
            dataStore.data.map { it[ShowLyricsKey] ?: false }.distinctUntilChanged(),
            appInForegroundFlow,
        ) { mediaMetadata, showLyrics, visible ->
            Triple(mediaMetadata, showLyrics, visible)
        }.collectLatest(scope) { (mediaMetadata, showLyrics, visible) ->
            // skip background lyrics fetches when the ui is hidden so track changes don't wake every lyrics provider
            if (visible && showLyrics && mediaMetadata != null && database.lyrics(mediaMetadata.id)
                    .first() == null
            ) {
                val lyricsWithProvider = lyricsHelper.getLyrics(mediaMetadata)
                // offline: nothing was found because nothing was asked; try again when online
                if (lyricsWithProvider.provider != com.mochyy.mochymusic.lyrics.LyricsHelper.NoConnectionProvider) {
                    database.query {
                        upsert(
                            LyricsEntity(
                                id = mediaMetadata.id,
                                lyrics = lyricsWithProvider.lyrics,
                                provider = lyricsWithProvider.provider,
                            ),
                        )
                    }
                }
            }
        }

        dataStore.data
            .map { prefs ->
                Triple(
                    prefs[TransportFadeEnabledKey] ?: true,
                    prefs[TransportFadeSecondsKey] ?: TransportFadeDefaultSeconds,
                    prefs[TransportEffectKey].toEnum(TransportEffect.OFF),
                )
            }
            .distinctUntilChanged()
            .collect(scope) { (enabled, seconds, effect) ->
                transport.enabled = enabled
                transport.lengthMs = seconds.coerceIn(TransportFadeMinSeconds, TransportFadeMaxSeconds) * 1_000f
                transport.effect = effect
            }

        dataStore.data
            .map { (it[SkipSilenceKey] ?: false) to (it[SkipSilenceInstantKey] ?: false) }
            .distinctUntilChanged()
            .collectLatest(scope) { (skipSilence, instantSkip) ->
                player.skipSilenceEnabled = skipSilence
                secondaryPlayer?.skipSilenceEnabled = skipSilence

                val enableInstant = skipSilence && instantSkip
                instantSilenceSkipEnabled.value = enableInstant

                playerSilenceProcessors.values.forEach { processor ->
                    processor.instantModeEnabled = enableInstant
                    if (!enableInstant) {
                        processor.resetTracking()
                    }
                }

                if (!enableInstant) {
                    silenceSkipJob?.cancel()
                }
            }

        dataStore.data
            .map { it[MixWithOtherAppsKey] ?: false }
            .distinctUntilChanged()
            .collect(scope) { mix ->
                mixWithOtherApps = mix
                if (mix) startMixingWithOtherApps() else stopMixingWithOtherApps()
            }

        combine(
            currentFormat,
            dataStore.data
                .map { it[AudioNormalizationKey] ?: true }
                .distinctUntilChanged(),
        ) { format, normalizeAudio ->
            format to normalizeAudio
        }.collectLatest(scope) { (format, normalizeAudio) ->
            audioFx.normalize = normalizeAudio
            setupLoudnessEnhancer()
        }

        // offload skips the app's own audio processing, so the equalizer and effects would go silent
        combine(
            dataStore.data.map { it[AudioOffload] ?: false },
            dataStore.data.map { transitionModeOf(it) != CrossmixMode.OFF },
            audioLab.shapesSound,
            activePlaylistMixItEnabledFlow,
        ) { offloadPref, transitions, shapesSound, mixIt ->
             offloadPref && !transitions && !shapesSound && !mixIt
        }.distinctUntilChanged()
        .collectLatest(scope) { useOffload ->
             player.setOffloadEnabled(useOffload)
             secondaryPlayer?.setOffloadEnabled(useOffload)
        }

        // Discord needs the artist's picture (from the library) and the codec (from the decoder),
        // which both turn up a moment after the song starts
        currentSong.collect(scope) { publishPresence() }
        streamFacts.map { facts -> player.currentMediaItem?.mediaId?.let { facts[it] } }
            .distinctUntilChanged()
            .collect(scope) { publishPresence() }

        dataStore.data
            .map { prefs ->
                Triple(
                    prefs[ScrobbleDelayPercentKey] ?: ScrobbleTimer.DEFAULT_PLAYED_FRACTION,
                    prefs[ScrobbleMinSongDurationKey] ?: ScrobbleTimer.DEFAULT_MIN_SONG_SECONDS,
                    prefs[ScrobbleDelaySecondsKey] ?: ScrobbleTimer.DEFAULT_MAX_WAIT_SECONDS,
                )
            }
            .distinctUntilChanged()
            .collect(scope) { (playedFraction, minSongSeconds, maxWaitSeconds) ->
                scrobbleTimer.playedFraction = playedFraction
                scrobbleTimer.minSongSeconds = minSongSeconds
                scrobbleTimer.maxWaitSeconds = maxWaitSeconds
            }

        dataStore.data
            .map { prefs ->
                // offline mode keeps every play on the phone too
                val enabled = (prefs[YtReportPlaysKey] ?: true) && prefs[OfflineModeKey] != true
                enabled to ((prefs[HistoryDuration] ?: 30f) * 1000).toLong()
            }
            .distinctUntilChanged()
            .collect(scope) { (enabled, countAfterMs) ->
                playReporter.isEnabled = enabled
                playReporter.countAfterMs = countAfterMs
            }

        dataStore.data.map { prefs ->
            val mode = transitionModeOf(prefs)
            val enabled = mode != CrossmixMode.OFF
            val duration = when (mode) {
                CrossmixMode.AUTO_CROSSFADE -> 5f
                CrossmixMode.MANUAL_CROSSFADE -> (prefs[CrossfadeDurationKey] ?: 5f).coerceIn(1f, 30f)
                CrossmixMode.CROSSMIX -> (prefs[CrossfadeDurationKey] ?: 12f).coerceIn(8f, 20f)
                CrossmixMode.OFF -> prefs[CrossfadeDurationKey] ?: 5f
            }
            CrossfadeConfig(mode, enabled, duration, prefs[CrossfadeGaplessKey] ?: true)
        }
            .distinctUntilChanged()
            .collect(scope) { config ->
                val changed = crossmixMode != config.mode ||
                    crossfadeEnabled != config.enabled ||
                    crossfadeDuration != config.durationSeconds * 1000f ||
                    crossfadeGapless != config.disableForGaplessAlbums
                crossmixMode = config.mode
                crossfadeEnabled = config.enabled
                crossfadeDuration = config.durationSeconds * 1000f
                crossfadeGapless = config.disableForGaplessAlbums
                if (changed) {
                    crossmixDirector.onSettingsChanged()
                    scheduleCrossfade()
                }
            }

        // how crossmix mixes; a change re-plans the mix coming up the new way
        dataStore.data.map { prefs ->
            CrossmixSettings(
                length = prefs[CrossmixLengthKey].toEnum(CrossmixLength.MEDIUM),
                tempoMatch = prefs[CrossmixTempoMatchKey].toEnum(CrossmixTempoMatch.FULL),
                style = prefs[CrossmixStyleKey]?.takeIf { it != CrossmixStyleAuto }?.let { name -> CrossmixStyle.entries.firstOrNull { it.name == name } },
                stunts = prefs[CrossmixStuntsKey] ?: true,
                alwaysMix = prefs[CrossmixAlwaysMixKey] ?: true,
            )
        }
            .distinctUntilChanged()
            .collect(scope) { settings ->
                val changed = crossmixSettings != settings
                crossmixSettings = settings
                if (changed) crossmixDirector.onSettingsChanged()
            }

        dataStore.data
            .map { Triple(it[SkipBlendKey] ?: false, it[StudioForVideosKey] ?: false, it[SkipBlendAheadKey] ?: 1) }
            .distinctUntilChanged()
            .collect(scope) { (blend, studio, ahead) ->
                skipBlend = blend
                studioForVideos = studio
                blendAhead = ahead.coerceIn(1, SkipBlendAheadMax)
                if (blend) prefetchNeighbours() else prefetchJob?.cancel()
            }

        if (dataStore.get(PersistentQueueKey, true)) {
            val queueFile = filesDir.resolve(PERSISTENT_QUEUE_FILE)
            if (queueFile.exists()) {
                runCatching {
                    queueFile.inputStream().use { fis ->
                        ObjectInputStream(fis).use { oos ->
                            oos.readObject() as PersistQueue
                        }
                    }
                }.onSuccess { queue ->
                    runCatching {

                        val restoredQueue = queue.toQueue().withRestoredManualSongs()

                        scope.launch {
                            playerInitialized.first { it }
                            if (isActive) {
                                playQueue(
                                    queue = restoredQueue,
                                    playWhenReady = false,
                                )
                            }
                        }
                    }.onFailure { error ->
                        Timber.tag(TAG).w(error, "Failed to restore persisted queue, clearing data")
                        clearPersistedQueueFiles()
                    }
                }.onFailure { error ->
                    Timber.tag(TAG).w(error, "Failed to read persisted queue, clearing data")
                    clearPersistedQueueFiles()
                }
            }

            val automixFile = filesDir.resolve(PERSISTENT_AUTOMIX_FILE)
            if (automixFile.exists()) {
                runCatching {
                    automixFile.inputStream().use { fis ->
                        ObjectInputStream(fis).use { oos ->
                            oos.readObject() as PersistQueue
                        }
                    }
                }.onSuccess { queue ->
                    runCatching {
                        automixItems.value = queue.items.map { it.toMediaItem() }
                    }.onFailure { error ->
                        Timber.tag(TAG).w(error, "Failed to restore automix queue, clearing data")
                        clearPersistedQueueFiles()
                    }
                }.onFailure { error ->
                    Timber.tag(TAG).w(error, "Failed to read automix queue, clearing data")
                    clearPersistedQueueFiles()
                }
            }

            val playerStateFile = filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE)
            if (playerStateFile.exists()) {
                runCatching {
                    playerStateFile.inputStream().use { fis ->
                        ObjectInputStream(fis).use { oos ->
                            oos.readObject() as PersistPlayerState
                        }
                    }
                }.onSuccess { playerState ->

                    scope.launch {
                        delay(1000)

                        // older saves held the player's live volume (0 if it was muted or fading
                        // when saved): only a real one is taken, and the slider's own saved value
                        // (PlayerVolumeKey, read at start) stands otherwise
                        if (playerState.volume >= MinRestoredVolume) playerVolume.value = playerState.volume

                        if (playerState.currentMediaItemIndex < player.mediaItemCount) {
                            player.seekTo(playerState.currentMediaItemIndex, playerState.currentPosition)
                        }
                    }
                }.onFailure { error ->
                    Timber.tag(TAG).w(error, "Failed to read player state, clearing data")
                    clearPersistedQueueFiles()
                }
            }
        }

        // save playback position only while playing, so a paused service causes zero background wakeups
        scope.launch {
            while (isActive) {
                isPlayingFlow.first { it }
                delay(30.seconds)
                if (dataStore.get(PersistentQueueKey, true) && player.isPlaying) {
                    saveQueueToDisk(onlyChanges = true)
                }
            }
        }
    }

    private fun createExoPlayer(publish: Boolean = true): ExoPlayer {
        val eqProcessor = CustomEqualizerAudioProcessor()
        equalizerService.addAudioProcessor(eqProcessor)
        // this player's song's ReplayGain, read from its file's tags when its tracks change
        val replayGain = com.mochyy.mochymusic.eq.audio.ReplayGainTags()
        // and its own "even out songs" level: one shared level let a mix's next song play at the old song's
        val trackLevel = com.mochyy.mochymusic.eq.audio.TrackLevel()
        // the mixer comes first of the effects, so it still sees a surround song's own channels before the room folds them
        val mixerProcessor = com.mochyy.mochymusic.eq.mixer.MixerAudioProcessor(audioLab.mixer)
        val stageProcessor = com.mochyy.mochymusic.eq.audio.StageAudioProcessor(audioFx)
        val spatialProcessor = SpatialAudioProcessor(audioFx)
        val reverbProcessor = ReverbAudioProcessor(audioFx)
        val loudnessProcessor = LoudnessAudioProcessor(audioFx, trackLevel)
        val eightDProcessor = EightDAudioProcessor(audioFx)

        val silenceProcessor = SilenceDetectorAudioProcessor { handleLongSilenceDetected() }
        val crossmixProcessor = CrossmixTransitionAudioProcessor()
        val spectrum = com.mochyy.mochymusic.playback.audio.AudioSpectrum()
        val inspector = StreamInspector()

        val hapticVibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        hapticAudioProcessor = HapticAudioProcessor { amplitude, isBassKick ->
            scope.launch(Dispatchers.Default) {
                delay(150)
                try {
                    if (hapticVibrator.hasVibrator()) {
                        val scale = (amplitude / 255f).coerceIn(0.01f, 1f)

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            if (isBassKick && hapticVibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) {

                                val effect = VibrationEffect.startComposition()
                                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale)
                                    .compose()
                                hapticVibrator.vibrate(effect)
                            } else if (hapticVibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {

                                val effect = VibrationEffect.startComposition()
                                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale)
                                    .compose()
                                hapticVibrator.vibrate(effect)
                            } else if (hapticVibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                                val effect = VibrationEffect.startComposition()
                                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale)
                                    .compose()
                                hapticVibrator.vibrate(effect)
                            } else if (hapticVibrator.hasAmplitudeControl()) {
                                hapticVibrator.vibrate(VibrationEffect.createOneShot(20, amplitude))
                            }
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hapticVibrator.hasAmplitudeControl()) {
                            hapticVibrator.vibrate(VibrationEffect.createOneShot(20, amplitude))
                        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O && isBassKick) {
                            // Android 7 has no VibrationEffect, so it gets a plain buzz on the kick only.
                            // Newer phones without amplitude control stay silent, as they always have.
                            @Suppress("DEPRECATION")
                            hapticVibrator.vibrate(20)
                        }
                    }
                } catch (e: Exception) {
                    Timber.e(e, "Error processing haptics")
                }
            }
        }

        val skipSilence = dataStore.get(SkipSilenceKey, false)
        val instantSkip = dataStore.get(SkipSilenceInstantKey, false)
        silenceProcessor.instantModeEnabled = skipSilence && instantSkip

        // 15-25 s instead of media3's 50 s, and time wins over the 6 mb cap so a 24/192 dac stream still keeps its full 15 s instead of stopping at ~8
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 25_000, 1_500, 3_000)
            .setTargetBufferBytes(6 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val chainProcessor = com.mochyy.mochymusic.playback.audio.AudioFxChainProcessor(
            eq = eqProcessor,
            mixer = mixerProcessor,
            stage = stageProcessor,
            spatial = spatialProcessor,
            reverb = reverbProcessor,
            loudness = loudnessProcessor,
            eightD = eightDProcessor,
            silence = silenceProcessor,
            haptic = hapticAudioProcessor,
            crossmix = crossmixProcessor,
        )

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(createMediaSourceFactory())
            .setRenderersFactory(createRenderersFactory(chainProcessor, crossmixProcessor, replayGain, trackLevel, spectrum, inspector, mixerProcessor))
            .setHandleAudioBecomingNoisy(true)
            // local wake lock keeps background audio smooth without locking the wifi radio out of power-save mode
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            .setSeekBackIncrementMs(5000)
            .setSeekForwardIncrementMs(5000)
            .setDeviceVolumeControlEnabled(true)
            // wake the playback loop when the audio buffer needs more, not every 10 ms: it was a third of a core in the background
            .experimentalSetDynamicSchedulingEnabled(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                replayGain.update(tracks)
                // a mix's next song gets its level before it's heard, not when it takes over
                if (player !== this@MusicService.player) updateTrackLevel(player)
                val mediaId = player.currentMediaItem?.mediaId
                val format = StreamFacts.selectedAudio(tracks)
                if (mediaId != null && format != null) recordDecodedFormat(mediaId, format)
                // audio that no decoder on this phone takes isn't an error to the player: the song
                // "plays" on in silence. Only the main player's song: a Crossmix's next one waits
                if (mediaId != null && player === this@MusicService.player &&
                    tracks.containsType(C.TRACK_TYPE_AUDIO) &&
                    !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO, true)
                ) {
                    onUndecodableAudio(mediaId, tracks)
                } else if (mediaId != null && format != null && tracks.isTypeSupported(C.TRACK_TYPE_AUDIO, true)) {
                    announceDecoderNotice(mediaId)
                }
                if (player === this@MusicService.player) updateEightDReverb(audioLab.eightD.value)
            }
        })
        playerReplayGain[player] = replayGain
        playerTrackLevels[player] = trackLevel
        playerSilenceProcessors[player] = silenceProcessor
        playerCrossmixProcessors[player] = crossmixProcessor
        playerSpectra[player] = spectrum
        playerEqProcessors[player] = eqProcessor
        playerInspectors[player] = inspector
        player.addAnalyticsListener(inspector)
        player.setPreferredAudioDevice(audioOutputs.preferredDevice())

        player.apply {
                val prefs = com.mochyy.mochymusic.utils.PreferencesCache.current(dataStore)
                val offload = prefs[AudioOffload] ?: false
                val transitions = transitionModeOf(prefs) != CrossmixMode.OFF || activePlaylistMixItEnabled
                setOffloadEnabled(if (transitions) false else offload)
                skipSilenceEnabled = prefs[SkipSilenceKey] ?: false
                addAnalyticsListener(PlaybackStatsListener(false, this@MusicService))

            }
        if (publish) _playerFlow.value = player
        return player
    }

    // the usb dac switches, and when 32-bit float may pass: media3's float path skips every audio processor
    private fun observeOutputSettings() {
        dataStore.data
            .map { Triple(it[PreferUsbDacKey] ?: false, it[UsbPassthroughKey] ?: false, it[HiFiResamplerKey] ?: false) }
            .distinctUntilChanged()
            .collect(scope) { (preferUsb, passthrough, resampler) ->
                audioOutputs.preferUsb = preferUsb
                audioOutputs.passthrough = passthrough
                audioOutputs.resampler = resampler
            }
        val wantsFloat = dataStore.data.map { prefs ->
            (prefs[HiResOutputKey] ?: false) &&
                !(prefs[SkipSilenceKey] ?: false) &&
                !(prefs[MusicHapticsEnabledKey] ?: false) &&
                prefs[TransportEffectKey].toEnum(TransportEffect.OFF) == TransportEffect.OFF &&
                transitionModeOf(prefs) != CrossmixMode.CROSSMIX
        }
        combine(
            wantsFloat,
            audioLab.shapesSound,
            audioLab.playback,
            activePlaylistMixItEnabledFlow,
            mixItPreviewActiveFlow,
        ) { wants, shapesSound, playback, mixIt, previewing ->
            wants && !shapesSound && playback.speed == 1f && playback.pitch == 1f && !mixIt && !previewing
        }.distinctUntilChanged().collect(scope) { audioOutputs.floatAllowed = it }

        // 3d sims plays differently on headphones and on a speaker, so it follows wherever the music goes
        audioOutputs.devices.collect(scope) {
            audioLab.setStageOutput(com.mochyy.mochymusic.eq.stage.StageOutput.of(this, audioOutputs.activeDevice()))
        }
        // the room and the mixer render at 48 khz at most: at 192 khz they'd cost four to sixteen times the work for nothing anyone hears
        combine(audioLab.stage.map { it.enabled }, audioLab.mixer.state.map { it.enabled }) { stage, mixer -> stage || mixer }.distinctUntilChanged().collect(scope) { on ->
            audioOutputs.effectRateCap = if (on) 48_000 else null
        }
    }

    private fun setupAudioFocusRequest() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener { focusChange ->
                    handleAudioFocusChange(focusChange)
                }
                .setAcceptsDelayedFocusGain(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            legacyFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
                handleAudioFocusChange(focusChange)
            }
        }
    }

    private fun handleAudioFocusChange(focusChange: Int) {
        // a callback still on its way after mixing let go of focus, it would pause us for the other app
        if (mixWithOtherApps) return
        when (focusChange) {

            AudioManager.AUDIOFOCUS_GAIN,
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT -> {
                hasAudioFocus = true

                if (wasPlayingBeforeAudioFocusLoss && !player.isPlaying && !reentrantFocusGain) {
                    reentrantFocusGain = true
                    scope.launch {
                        delay(300)
                        if (hasAudioFocus && wasPlayingBeforeAudioFocusLoss && !player.isPlaying) {

                            if (castConnectionHandler?.isCasting?.value != true) {
                                player.play()
                            }
                            wasPlayingBeforeAudioFocusLoss = false
                        }
                        reentrantFocusGain = false
                    }
                }

                player.volume = if (isMuted.value) 0f else playerVolume.value
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                wasPlayingBeforeAudioFocusLoss = player.isPlaying
                if (player.isPlaying) {
                    player.pause()
                }
                abandonAudioFocus()
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                wasPlayingBeforeAudioFocusLoss = player.isPlaying
                if (player.isPlaying) {
                    player.pause()
                }
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                hasAudioFocus = false
                wasPlayingBeforeAudioFocusLoss = player.isPlaying
                if (player.isPlaying) {
                    player.volume = if (isMuted.value) 0f else (playerVolume.value * 0.2f)
                }
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK -> {
                hasAudioFocus = true
                player.volume = if (isMuted.value) 0f else playerVolume.value
                lastAudioFocusState = focusChange
            }
        }
    }

    /** the volume the playing song should be at now: the user's, nothing while muted, a fifth while ducked */
    private fun targetVolume(): Float = when {
        isMuted.value -> 0f
        !hasAudioFocus && lastAudioFocusState == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> playerVolume.value * 0.2f
        else -> playerVolume.value
    }

    private fun requestAudioFocus(): Boolean {
        // mixing never asks, holding focus is exactly what lets android pause or fade us for another app
        if (mixWithOtherApps) return true
        if (hasAudioFocus) return true

        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = audioFocusRequest ?: return false
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                legacyFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        // granted straight back after a duck: no GAIN callback follows, and the player stayed
        // at a fifth of its volume for good
        if (hasAudioFocus && lastAudioFocusState == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            player.volume = if (isMuted.value) 0f else playerVolume.value
            lastAudioFocusState = AudioManager.AUDIOFOCUS_GAIN
        }
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        // let go even after a short loss, or the request stays queued and android hands focus back later
        if (!::audioManager.isInitialized) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            legacyFocusListener?.let { audioManager.abandonAudioFocus(it) }
        }
        hasAudioFocus = false
    }

    // holding focus while mixing would get us faded out on android 12+ the moment another app starts
    private fun startMixingWithOtherApps() {
        abandonAudioFocus()
        wasPlayingBeforeAudioFocusLoss = false
        if (lastAudioFocusState == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            player.volume = if (isMuted.value) 0f else playerVolume.value
        }
        lastAudioFocusState = AudioManager.AUDIOFOCUS_NONE
        callWatcher.start()
    }

    private fun stopMixingWithOtherApps() {
        callWatcher.stop()
        wasPlayingBeforeCall = false
        if (player.playWhenReady) requestAudioFocus()
    }

    // while mixing nothing else pauses us for a call, so do it here and pick the song back up after
    private fun onCallChanged(inCall: Boolean) {
        if (inCall) {
            wasPlayingBeforeCall = player.playWhenReady
            if (wasPlayingBeforeCall) player.pause()
            return
        }
        if (!wasPlayingBeforeCall) return
        wasPlayingBeforeCall = false
        if (castConnectionHandler?.isCasting?.value != true) player.play()
    }

    /** Marks the songs the user had queued by hand when the queue was saved, and reattaches the playlist id for Mix It, so a restart doesn't lose either. */
    private fun Queue.withRestoredManualSongs(): Queue {
        if (this !is ListQueue) return this
        val manual = runCatching {
            val file = filesDir.resolve(PERSISTENT_MANUAL_QUEUE_FILE)
            if (!file.exists()) return@runCatching emptySet<Int>()
            file.inputStream().use { fis ->
                ObjectInputStream(fis).use { ois -> (ois.readObject() as IntArray).toSet() }
            }
        }.getOrDefault(emptySet())
        val savedPlaylistId = playlistId ?: runCatching {
            val file = filesDir.resolve(PERSISTENT_PLAYLIST_ID_FILE)
            if (!file.exists()) return@runCatching null
            file.readText().trim().ifBlank { null }
        }.getOrNull()
        if (manual.isEmpty() && savedPlaylistId == playlistId) return this
        return ListQueue(
            title = title,
            items = if (manual.isEmpty()) items else items.mapIndexed { i, item -> if (i in manual) item.withManualQueued(true) else item },
            startIndex = startIndex,
            position = position,
            playlistId = savedPlaylistId,
        )
    }

    private fun clearPersistedQueueFiles() {
        runCatching { filesDir.resolve(PERSISTENT_QUEUE_FILE).delete() }
        runCatching { filesDir.resolve(PERSISTENT_AUTOMIX_FILE).delete() }
        runCatching { filesDir.resolve(PERSISTENT_MANUAL_QUEUE_FILE).delete() }
        runCatching { filesDir.resolve(PERSISTENT_PLAYLIST_ID_FILE).delete() }
        runCatching { filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE).delete() }
    }

    fun hasAudioFocusForPlayback(): Boolean {
        return hasAudioFocus
    }

    private fun waitOnNetworkError() {
        if (waitingForNetworkConnection.value) return

        if (retryCount >= MAX_RETRY_COUNT) {
            Timber.tag(TAG).w("Max retry count ($MAX_RETRY_COUNT) reached, stopping playback")
            stopOnError()
            retryCount = 0
            return
        }

        waitingForNetworkConnection.value = true
        com.mochyy.mochymusic.ui.component.TopToaster.error("Stream failed: no internet connection")

        retryJob?.cancel()
        retryJob = scope.launch {

            val delayMs = minOf(3000L * (1 shl retryCount), 30000L)
            Timber.tag(TAG).d("Waiting ${delayMs}ms before retry attempt ${retryCount + 1}/$MAX_RETRY_COUNT")
            delay(delayMs)

            if (isNetworkConnected.value && waitingForNetworkConnection.value) {
                retryCount++
                triggerRetry()
            }
        }
    }

    private fun triggerRetry() {
        waitingForNetworkConnection.value = false
        retryJob?.cancel()

        if (player.currentMediaItem != null) {

            if (retryCount > 3) {
                Timber.tag(TAG).d("Retry count > 3, attempting to refresh stream URL")
                val currentPosition = player.currentPosition
                player.seekTo(player.currentMediaItemIndex, currentPosition)
            }
            player.prepare()

        }
    }

    /** Moves past a stream that never came back, unless it has failed too many times in a row. */
    private fun skipAfterFailure() {
        consecutivePlaybackErr += 2
        val nextWindowIndex = player.nextMediaItemIndex

        if (consecutivePlaybackErr <= MAX_CONSECUTIVE_ERR && nextWindowIndex != C.INDEX_UNSET) {
            player.seekTo(nextWindowIndex, C.TIME_UNSET)
            player.prepare()

            if (castConnectionHandler?.isCasting?.value != true) {
                player.play()
            }
            return
        }

        player.pause()
        consecutivePlaybackErr = 0
    }

    /**
     * The song's audio is in a format no decoder on this phone takes (a FLAC on a phone without a
     * FLAC decoder, a rate or channel count beyond the phone's decoders). The player doesn't count
     * that as an error - the song plays on, in silence - so it's made one: a module's stream gives
     * way to the next provider (YouTube at the latest), and anything else fails like a song that
     * can't be played, saying why, and moves on.
     */
    private fun onUndecodableAudio(mediaId: String, tracks: androidx.media3.common.Tracks) {
        val audio = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO }?.takeIf { it.length > 0 }?.getTrackFormat(0)
        val what = listOfNotNull(
            audio?.sampleMimeType?.substringAfter('/'),
            audio?.sampleRate?.takeIf { it > 0 }?.let { "$it Hz" },
            audio?.channelCount?.takeIf { it > 0 }?.let { "$it ch" },
        ).joinToString(" ").ifBlank { "unknown format" }
        Timber.tag(TAG).w("No decoder on this phone for $mediaId's audio ($what)")
        // not from inside the player's listener: the fallback stops and re-prepares the player
        scope.launch {
            if (player.currentMediaItem?.mediaId != mediaId) return@launch
            noteMissingDecoder(mediaId, StreamFacts.codecOf(audio?.sampleMimeType, audio?.codecs), audio?.sampleRate)
            if (forceFallBack(mediaId, announce = !decoderNotices.containsKey(mediaId))) return@launch
            lastPlaybackError = PlaybackException(
                "This phone can't decode this song's audio ($what)",
                null,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            )
            failStream()
        }
    }

    /** a player error that's this phone's decoders turning the song's format down */
    private fun isDecoderError(e: PlaybackException) = e.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
        e.errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
        e.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
        e.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED

    /**
     * Remembers that [mediaId]'s stream from the provider it was handed to is [codec] this phone
     * can't decode, so the next stream's toast says why it's playing instead.
     */
    private fun noteMissingDecoder(mediaId: String, codec: String?, sampleRate: Int?, from: String? = resolvedSourceIds[mediaId]) {
        codec ?: return
        val rate = sampleRate?.takeIf { it > 0 }
        val text = when {
            !com.mochyy.mochymusic.modules.DeviceDecoders.canPlay(codec) -> "No $codec decoder available on this phone"
            rate != null && !com.mochyy.mochymusic.modules.DeviceDecoders.canPlay(codec, rate) ->
                "No $codec decoder for ${if (rate % 1000 == 0) "${rate / 1000}" else "%.1f".format(rate / 1000f)} kHz on this phone"
            else -> "This phone can't decode this $codec"
        }
        decoderNotices[mediaId] = DecoderNotice(text, from)
    }

    /**
     * "No FLAC decoder available on this phone · playing in OPUS on YouTube Music", once
     * [mediaId] plays from somewhere other than the stream this phone couldn't decode.
     */
    private fun announceDecoderNotice(mediaId: String) {
        val notice = decoderNotices.remove(mediaId) ?: return
        val source = resolvedSourceIds[mediaId] ?: return
        if (source == notice.from) return
        val codec = streamFacts.value[mediaId]?.codec?.let { " in $it" }.orEmpty()
        showBanner("${notice.text} · playing$codec on ${sourceModules.nameOf(source)}")
    }

    /** A failed stream the player has given up on: says so, and skips after the timeout unless that's turned off. */
    private fun failStream() {
        player.pause()
        announceStreamFailure()
        clearStreamFailure()
        if (dataStore.get(DontSkipOnFailureKey, false)) {
            // staying on it means trying it again every few seconds until it plays: loading it
            // again ends this job, and a failure starts the next wait
            failureJob = scope.launch {
                delay(STREAM_RETRY_INTERVAL_MS)
                Timber.tag(TAG).d("Retrying the failed stream")
                player.prepare()
                player.play()
            }
            return
        }
        if (player.nextMediaItemIndex == C.INDEX_UNSET) return

        val timeoutMs = dataStore.get(StreamFailureTimeoutKey, 6).coerceIn(5, 20) * 1000L
        streamFailure.value = StreamFailure(android.os.SystemClock.elapsedRealtime(), timeoutMs)
        failureJob = scope.launch {
            delay(timeoutMs)
            streamFailure.value = null
            Timber.tag(TAG).d("Stream failure timed out, skipping to next track")
            skipAfterFailure()
        }
    }

    private fun clearStreamFailure() {
        failureJob?.cancel()
        failureJob = null
        streamFailure.value = null
    }

    private fun stopOnError() = failStream()

    private var lastPlaybackError: PlaybackException? = null

    // set when a song on the phone failed for a reason worth saying plainly (the file's gone, its access was lost), for the next failure toast
    private var localFileProblem: LocalFileProblem? = null

    /** The top toast for a stream that couldn't be played, with a plain reason. */
    private fun announceStreamFailure() {
        localFileProblem?.let { problem ->
            localFileProblem = null
            com.mochyy.mochymusic.ui.component.TopToaster.error(getString(problem.message))
            return
        }
        val e = lastPlaybackError
        // no decoder for it here, and nowhere else had it: that's the whole reason
        val notice = player.currentMediaItem?.mediaId?.let { decoderNotices.remove(it) }
        if (notice != null && e != null && isDecoderError(e)) {
            com.mochyy.mochymusic.ui.component.TopToaster.error(notice.text)
            return
        }
        val reason = when {
            // a file on the phone failing has nothing to do with the connection
            (!isNetworkConnected.value && player.currentMediaItem?.let(::playsOffline) != true) ||
                (e != null && isNetworkRelatedError(e)) -> "no internet connection"
            e != null && getHttpResponseCode(e) != null -> "server error ${getHttpResponseCode(e)}"
            e != null -> plainReason(e)
            else -> "unknown error"
        }
        com.mochyy.mochymusic.ui.component.TopToaster.error("Stream failed: $reason")
    }

    /** A readable reason from the root cause, since IO_UNSPECIFIED alone says nothing. */
    private fun plainReason(e: PlaybackException): String {
        val causes = generateSequence<Throwable>(e) { it.cause }.toList()
        val noProvider = causes.firstOrNull { it is com.mochyy.mochymusic.playback.custom.NoProviderException }
        return when {
            noProvider != null -> noProvider.message.orEmpty()
            causes.any { it is java.net.SocketTimeoutException } -> "connection timed out"
            causes.any { it is java.net.SocketException || it is java.io.EOFException } -> "connection interrupted"
            causes.any { it is javax.net.ssl.SSLException } -> "secure connection failed"
            causes.any { it is java.io.FileNotFoundException } -> "stream not found"
            causes.any { it is androidx.media3.datasource.cache.Cache.CacheException } -> "cache error"
            e.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> "stream interrupted"
            isContainerParseError(e) -> "the audio file came back broken"
            else -> e.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')
        }
    }

    private fun updateNotification() {
        mediaSession.setCustomLayout(
            listOf(
                CommandButton
                    .Builder()
                    .setDisplayName(
                        getString(
                            if (currentSong.value?.song?.liked ==
                                true
                            ) {
                                R.string.action_remove_like
                            } else {
                                R.string.action_like
                            },
                        ),
                    )
                    .setIconResId(if (currentSong.value?.song?.liked == true) R.drawable.ic_heart else R.drawable.ic_heart_outline)
                    .setSessionCommand(CommandToggleLike)
                    .setEnabled(currentSong.value != null)
                    .build(),
                CommandButton
                    .Builder()
                    .setDisplayName(
                        getString(
                            when (player.repeatMode) {
                                REPEAT_MODE_OFF -> R.string.repeat_mode_off
                                REPEAT_MODE_ONE -> R.string.repeat_mode_one
                                REPEAT_MODE_ALL -> R.string.repeat_mode_all
                                else -> throw IllegalStateException()
                            },
                        ),
                    ).setIconResId(
                        when (player.repeatMode) {
                            // The player artwork is 95 x 77 dp; notifications need a 24 dp icon.
                            REPEAT_MODE_OFF -> R.drawable.notification_repeat
                            REPEAT_MODE_ONE -> R.drawable.repeat_one_on
                            REPEAT_MODE_ALL -> R.drawable.repeat_on
                            else -> throw IllegalStateException()
                        },
                    ).setSessionCommand(CommandToggleRepeatMode)
                    .build(),
                CommandButton
                    .Builder()
                    .setDisplayName(getString(if (player.shuffleModeEnabled) R.string.action_shuffle_off else R.string.action_shuffle_on))
                    .setIconResId(if (player.shuffleModeEnabled) R.drawable.shuffle_on else R.drawable.shuffle)
                    .setSessionCommand(CommandToggleShuffle)
                    .build(),
                CommandButton.Builder()
                    .setDisplayName(getString(R.string.start_radio))
                    .setIconResId(R.drawable.radio)
                    .setSessionCommand(CommandToggleStartRadio)
                    .setEnabled(currentSong.value != null)
                    .build(),
            ),
        )
    }

    // each song only needs its duration and related tracks recovered once per session, not on every chunk read
    private val recoveredSongs = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private suspend fun recoverSong(
        mediaId: String,
        playbackData: YTPlayerUtils.PlaybackData? = null
    ) {
        if (!recoveredSongs.add(mediaId)) return
        val song = database.song(mediaId).first()
        val mediaMetadata = withContext(Dispatchers.Main) {
            player.findNextMediaItemById(mediaId)?.metadata
        } ?: return
        val duration = song?.song?.duration?.takeIf { it != -1 }
            ?: mediaMetadata.duration.takeIf { it != -1 }
            ?: (playbackData?.videoDetails ?: YTPlayerUtils.playerResponseForMetadata(mediaId)
                .getOrNull()?.videoDetails)?.lengthSeconds?.toInt()
            ?: -1
        database.query {
            if (song == null) insert(mediaMetadata.copy(duration = duration))
            else {
                var updatedSong = song.song
                if (song.song.duration == -1) {
                    updatedSong = updatedSong.copy(duration = duration)
                }

                if (song.song.isVideo != mediaMetadata.isVideoSong) {
                    updatedSong = updatedSong.copy(isVideo = mediaMetadata.isVideoSong)
                }
                if (updatedSong != song.song) {
                    update(updatedSong)
                }
            }
        }
        if (!database.hasRelatedSongs(mediaId)) {
            val relatedEndpoint =
                YouTube.next(WatchEndpoint(videoId = mediaId)).getOrNull()?.relatedEndpoint
                    ?: return
            val relatedPage = YouTube.related(relatedEndpoint).getOrNull() ?: return
            database.query {
                relatedPage.songs
                    .map(SongItem::toMediaMetadata)
                    .onEach(::insert)
                    .map {
                        RelatedSongMap(
                            songId = mediaId,
                            relatedSongId = it.id
                        )
                    }
                    .forEach(::insert)
            }
        }
    }

    fun playQueue(
        queue: Queue,
        playWhenReady: Boolean = true,
    ) {
        if (!scope.isActive) scope = CoroutineScope(Dispatchers.Main) + Job()

        if (!playerInitialized.value) {
            Timber.tag(TAG).w("playQueue called before player initialization, queuing request")
            scope.launch {
                playerInitialized.first { it }
                playQueue(queue, playWhenReady)
            }
            return
        }

        // a song picked while another plays crosses over with blend skips on; otherwise the old one dips while the new one is read and fetched, then makes way
        if (playWhenReady) {
            var status: Queue.Status? = null
            transport.startQueue(
                song = queue.firstSongId,
                ready = { status = readyQueue(queue) },
                blend = { blendIntoQueue(queue) },
            ) { startQueue(queue, playWhenReady = true, read = status) }
        } else {
            startQueue(queue, playWhenReady = false)
        }
    }

    // gets a picked queue going while the old song still plays: a queue that only knows its first song once it's read is read now, and that song's start is fetched
    private suspend fun readyQueue(queue: Queue): Queue.Status? {
        val status = if (queue.firstSongId == null) {
            try {
                readQueue(queue)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).d(e, "Couldn't read the picked queue ahead, it's read again when it starts")
                null
            }
        } else {
            null
        }
        val first = queue.firstSongId ?: status?.items?.getOrNull(status.mediaItemIndex)?.mediaId
        if (first != null) warmPick(first)
        return status
    }

    // a queue's songs, with the ones the listener hides already taken out unless that would leave the queue empty
    private suspend fun readQueue(queue: Queue): Queue.Status =
        withContext(Dispatchers.IO) {
            val raw = queue.getInitialStatus()
                .filterExplicit(dataStore.get(HideExplicitKey, false))
            val filtered = raw.filterVideoSongs(dataStore.get(HideVideoSongsKey, false))
            if (filtered.items.isEmpty() && raw.items.isNotEmpty()) raw else filtered
        }

    // [blend] means the old song is still playing: a queue with a first song has it crossing over already, one without crosses once it's read; [read] is the queue already read while the old song played
    // [manual] is the user's own queue carried over to the new one; left out, it's read from the player as it is now
    private fun startQueue(
        queue: Queue,
        playWhenReady: Boolean,
        blend: Boolean = false,
        read: Queue.Status? = null,
        manual: List<MediaItem> = upcomingManualItems(),
    ) {
        currentQueue = queue
        radioByChoice = false
        val listQueue = queue as? ListQueue
        if (listQueue?.playlistId != null) {
            // Keep offload off while loading a playlist that may have Mix It enabled so PCM reaches the transition renderer
            runCatching { player.setOffloadEnabled(false) }
        }
        observeActivePlaylistMixIt(listQueue?.playlistId)
        queueTitle = null
        resetQueueRunway()
        val generation = queueGeneration
        initialQueueLoading = true
        // on by default, like spotify: a new playlist keeps shuffling until shuffle is turned off,
        // except when explicitly playing a Mix It playlist sequentially so authored track pairs stay adjacent
        val persistShuffleAcrossQueues = dataStore.get(PersistentShuffleAcrossQueuesKey, true)
        if (!persistShuffleAcrossQueues || listQueue?.disableShuffle == true) {
            player.shuffleModeEnabled = false
        }

        originalQueueSize = 0
        if (queue.preloadItem != null && !blend) {
            // the songs the user queued stay: they follow the song picked, and the rest of its queue lands behind them
            player.setMediaItems(listOf(queue.preloadItem!!.toMediaItem()) + manual)
            player.prepare()
            player.playWhenReady = playWhenReady
        }
        scope.launch(SilentHandler) {
            try {
                loadInitialQueue(queue, generation, playWhenReady, blend, read, manual)
            } finally {
                if (generation == queueGeneration) {
                    initialQueueLoading = false
                    // Even if the initial load failed or came back short, make sure there's something next.
                    ensureQueueRunway()
                }
            }
        }
    }

    private suspend fun loadInitialQueue(
        queue: Queue,
        generation: Int,
        playWhenReady: Boolean,
        blend: Boolean = false,
        read: Queue.Status? = null,
        manual: List<MediaItem> = emptyList(),
    ) {
        // read once only: a youtube queue moves on to its next page if it's asked twice
        val initialStatus = read ?: readQueue(queue)
        if (generation != queueGeneration) return

        val preloadId = queue.preloadItem?.id
        // Only drop the result if the user has moved on from the preloaded song. Don't bail just because
        // the player is idle: the first stream for a fresh install often errors once and retries, and
        // bailing here used to leave the queue with only that one song.
        if (preloadId != null && player.currentMediaItem?.mediaId != preloadId) return

        if (initialStatus.title != null) {
            queueTitle = initialStatus.title
        }
        if (initialStatus.items.isEmpty()) return

        originalQueueSize = initialStatus.items.size + manual.size
        if (preloadId != null) {
            val items = initialStatus.items
            val preloadIndex = items.indexOfFirst { it.mediaId == preloadId }
            if (preloadIndex >= 0) {
                player.addMediaItems(0, items.subList(0, preloadIndex))
                player.addMediaItems(items.subList(preloadIndex + 1, items.size))
            } else {
                // The result doesn't contain the playing song (e.g. it fell back to a radio mix), so
                // queue all of it after the current song instead of dropping a track.
                player.addMediaItems(items)
            }
        } else {
            val startIndex = initialStatus.mediaItemIndex.coerceAtLeast(0)
            // the songs the user queued play right after the one the queue starts on, ahead of the rest of it
            val items = if (manual.isEmpty()) {
                initialStatus.items
            } else {
                initialStatus.items.toMutableList().apply {
                    addAll((startIndex + 1).coerceAtMost(size), manual)
                }
            }
            // the old song played on while the queue was read; if nothing has stopped it since, the two cross over now
            if (blend && canBlendSkip()) {
                val shuffle = player.shuffleModeEnabled
                crossfadeInto(blendLengthMs(), skipCurve = true) { next ->
                    next.setMediaItems(items, startIndex, initialStatus.position)
                }
                player.shuffleModeEnabled = shuffle
            } else {
                player.setMediaItems(items, startIndex, initialStatus.position)
                player.prepare()
                player.playWhenReady = playWhenReady
            }
        }

        if (player.shuffleModeEnabled) {
            val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
            applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
        }
    }

    private fun resetQueueRunway() {
        queueGeneration++
        runwayJob?.cancel()
        runwayJob = null
        resetInfiniteSource()
    }

    /** Forgets the infinite queue's radio and seeds, so the next runway seeds afresh from the queue's tail. */
    private fun resetInfiniteSource() {
        runwayRetryJob?.cancel()
        runwayRetryJob = null
        runwayRetries = 0
        infiniteSource = null
        usedInfiniteSeeds.clear()
        failedInfiniteSeeds.clear()
        autoplayPreviewRetryAt = 0L
    }

    // autoplay after a playlist or an album ends is the switch's to say; a song's radio, tapped or started by hand, always carries on, and switching autoplay off for a playlist used to stop those too
    private fun keepsFindingMore(): Boolean =
        isInfiniteQueueEnabled() || (!com.mochyy.mochymusic.utils.OfflineMode.isOn && (radioByChoice || currentQueue.isSongRadio))

    private fun isInfiniteQueueEnabled(): Boolean {
        // its songs come from YouTube radios
        if (com.mochyy.mochymusic.utils.OfflineMode.isOn) return false
        val stored = dataStore.get(InfiniteQueueKey, true)
        val pending = pendingInfiniteQueue ?: return stored
        if (pending == stored) pendingInfiniteQueue = null
        return pending
    }

    /**
     * Tries the runway again later after it came back with nothing while the queue is running dry,
     * e.g. the first request on a fresh install failed. Each retry waits twice as long as the last.
     */
    private fun scheduleRunwayRetry(generation: Int) {
        if (runwayRetries >= MAX_RUNWAY_RETRIES || com.mochyy.mochymusic.utils.OfflineMode.isOn) return
        val canGrow = currentQueue.hasOwnNextPage() ||
            (keepsFindingMore() && player.repeatMode == REPEAT_MODE_OFF)
        if (!canGrow) return
        val delayMs = RUNWAY_RETRY_BASE_MS shl runwayRetries
        runwayRetries++
        runwayRetryJob?.cancel()
        runwayRetryJob = scope.launch(SilentHandler) {
            delay(delayMs)
            if (generation != queueGeneration) return@launch
            usedInfiniteSeeds -= failedInfiniteSeeds
            failedInfiniteSeeds.clear()
            ensureQueueRunway()
        }
    }

    /**
     * The songs the user queued by hand that are still to come, in the order they will play
     * (shuffle included). These are carried over when another song is started, so playing
     * something else never drops them.
     */
    private fun upcomingManualItems(): List<MediaItem> {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val shuffle = player.shuffleModeEnabled
        val found = ArrayList<MediaItem>()
        var index = player.currentMediaItemIndex
        var steps = 0
        while (steps++ < timeline.windowCount) {
            index = timeline.getNextWindowIndex(index, REPEAT_MODE_OFF, shuffle)
            if (index == C.INDEX_UNSET) break
            val item = player.getMediaItemAt(index)
            if (item.isManualQueued && !item.isAutoplay) found += item
        }
        return found
    }

    /**
     * The index of the last song in the run of user-queued songs right after the current one, or
     * the current song's own index if there are none. A song queued next goes in straight behind
     * it: after what the user queued before, ahead of the queue's own songs and of Autoplay.
     */
    private fun manualQueueAnchor(): Int {
        val timeline = player.currentTimeline
        var anchor = player.currentMediaItemIndex
        if (timeline.isEmpty) return anchor
        val shuffle = player.shuffleModeEnabled
        var index = anchor
        var steps = 0
        while (steps++ < timeline.windowCount) {
            index = timeline.getNextWindowIndex(index, REPEAT_MODE_OFF, shuffle)
            if (index == C.INDEX_UNSET) break
            val item = player.getMediaItemAt(index)
            if (!item.isManualQueued || item.isAutoplay) break
            anchor = index
        }
        return anchor
    }

    /**
     * Where the upcoming Autoplay songs start, or the end of the queue if there are none. Autoplay
     * songs are only ever appended, so they form the tail; anything the user queues goes in front.
     */
    private fun upcomingAutoplayStart(): Int {
        val count = player.mediaItemCount
        for (i in player.currentMediaItemIndex + 1 until count) {
            if (player.getMediaItemAt(i).isAutoplay) return i
        }
        return count
    }

    /**
     * Whether to line up Autoplay songs now, before the queue runs low, so the queue page can show
     * what plays after it. Only once the queue itself is finite: while it still has pages to load,
     * those come first and are what keeps it going.
     */
    private fun wantsAutoplayPreview(): Boolean {
        if (!isInfiniteQueueEnabled() || player.repeatMode != REPEAT_MODE_OFF) return false
        if (android.os.SystemClock.elapsedRealtime() < autoplayPreviewRetryAt) return false
        if (currentQueue.hasOwnNextPage()) return false
        return upcomingAutoplayStart() == player.mediaItemCount
    }

    // more of what you picked, not an album's radio, which is autoplay and waits for its switch
    private fun Queue.hasOwnNextPage(): Boolean =
        !continuesAsRadio && hasNextPage() && dataStore.get(AutoLoadMoreKey, true)

    /** Drops the Autoplay songs still to come, e.g. when infinite queue is switched off. */
    private fun removeUpcomingAutoplay() {
        runwayJob?.cancel()
        runwayRetryJob?.cancel()
        val current = player.currentMediaItemIndex
        var end = player.mediaItemCount - 1
        // Back to front in runs, one timeline change per run rather than per song.
        while (end > current) {
            if (!player.getMediaItemAt(end).isAutoplay) {
                end--
                continue
            }
            var start = end
            while (start - 1 > current && player.getMediaItemAt(start - 1).isAutoplay) start--
            player.removeMediaItems(start, end + 1)
            end = start - 1
        }
    }

    /** Drops everything still to come except the songs the user queued by hand. */
    private fun removeUpcomingExceptManual() {
        val current = player.currentMediaItemIndex
        var end = player.mediaItemCount - 1
        // Back to front in runs, one timeline change per run rather than per song.
        while (end > current) {
            if (player.getMediaItemAt(end).isManualQueued) {
                end--
                continue
            }
            var start = end
            while (start - 1 > current && !player.getMediaItemAt(start - 1).isManualQueued) start--
            player.removeMediaItems(start, end + 1)
            end = start - 1
        }
    }

    /** How many items the player will play after the current one (respecting shuffle), capped at [limit]. */
    private fun upcomingItemCount(limit: Int): Int {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return 0
        var index = player.currentMediaItemIndex
        var count = 0
        while (count < limit) {
            index = timeline.getNextWindowIndex(index, REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) break
            count++
        }
        return count
    }

    /**
     * Keeps a few songs queued ahead of the current one: first from the queue's own next pages, then, when
     * the queue has run dry and infinite queue is on, from a radio seeded by the songs at the end of the queue.
     * If playback already ended because nothing was left, it resumes on the newly added songs.
     */
    private fun ensureQueueRunway() {
        if (!playerInitialized.value) return
        if (initialQueueLoading || runwayJob?.isActive == true) return
        if (player.mediaItemCount == 0) return
        if (dataStore.get(DisableLoadMoreWhenRepeatAllKey, false) && player.repeatMode == REPEAT_MODE_ALL) return
        val lowOnSongs = upcomingItemCount(QUEUE_RUNWAY_SIZE + 1) <= QUEUE_RUNWAY_SIZE
        val previewOnly = !lowOnSongs && wantsAutoplayPreview()
        if (!lowOnSongs && !previewOnly) return

        val generation = queueGeneration
        runwayJob = scope.launch(SilentHandler) {
            repeat(MAX_RUNWAY_ATTEMPTS) {
                val (candidates, fromInfinite) = loadMoreQueueItems() ?: run {
                    if (previewOnly) {
                        autoplayPreviewRetryAt = android.os.SystemClock.elapsedRealtime() + AUTOPLAY_PREVIEW_RETRY_MS
                    } else if (generation == queueGeneration) {
                        scheduleRunwayRetry(generation)
                    }
                    return@launch
                }
                if (generation != queueGeneration || player.mediaItemCount == 0) return@launch

                val newItems = if (fromInfinite) {
                    // Radio mixes repeat songs that are already queued (including their own seed).
                    val queued = HashSet<String>()
                    for (i in 0 until player.mediaItemCount) queued += player.getMediaItemAt(i).mediaId
                    candidates.filter { queued.add(it.mediaId) }.map { it.withAutoplay(true) }
                } else {
                    candidates
                }
                if (newItems.isEmpty()) return@repeat

                val endedWithNothingNext = player.playbackState == Player.STATE_ENDED
                // Autoplay goes on the end; the queue's own pages go in front of it, so the songs
                // the user picked still play before the similar ones.
                val insertAt = if (fromInfinite) player.mediaItemCount else upcomingAutoplayStart()
                player.addMediaItems(insertAt, newItems)
                runwayRetries = 0
                if (player.shuffleModeEnabled) {
                    // A new page of the queue is shuffled in itself; Autoplay keeps the radio's order.
                    placeAddedInShuffleOrder(insertAt until insertAt + newItems.size, shuffleThem = !fromInfinite)
                }
                if (endedWithNothingNext && player.playWhenReady) {
                    val nextIndex = player.nextMediaItemIndex
                    if (nextIndex != C.INDEX_UNSET) {
                        player.seekTo(nextIndex, 0)
                        player.prepare()
                        player.play()
                    }
                }
                // That may have been the queue's last page, which is when Autoplay lines up.
                if (!fromInfinite) scope.launch(SilentHandler) { ensureQueueRunway() }
                return@launch
            }
            if (previewOnly) {
                autoplayPreviewRetryAt = android.os.SystemClock.elapsedRealtime() + AUTOPLAY_PREVIEW_RETRY_MS
            } else if (generation == queueGeneration) {
                scheduleRunwayRetry(generation)
            }
        }
    }

    /** Returns the next batch of songs and whether they came from the infinite queue, or null if there's nothing to add. */
    private suspend fun loadMoreQueueItems(): Pair<List<MediaItem>, Boolean>? {
        // a queue's next page and the infinite queue are both online
        if (com.mochyy.mochymusic.utils.OfflineMode.isOn) return null
        val hideExplicit = dataStore.get(HideExplicitKey, false)
        val hideVideos = dataStore.get(HideVideoSongsKey, false)

        val queue = currentQueue
        if (queue.hasOwnNextPage()) {
            val rawPage = runCatching { withContext(Dispatchers.IO) { queue.nextPage() } }
                .onFailure { Timber.tag(TAG).w(it, "Failed to load next queue page") }
                .getOrDefault(emptyList())
                .filterExplicit(hideExplicit)
            val page = rawPage.filterVideoSongs(hideVideos).ifEmpty { rawPage }
            if (page.isNotEmpty()) return page to false
        }

        if (!keepsFindingMore() || player.repeatMode != REPEAT_MODE_OFF) return null

        val rawInfinite = loadInfiniteQueueItems()
            .filterExplicit(hideExplicit)
        val infiniteItems = rawInfinite.filterVideoSongs(hideVideos).ifEmpty { rawInfinite }
        return infiniteItems.takeIf { it.isNotEmpty() }?.let { it to true }
    }

    private suspend fun loadInfiniteQueueItems(): List<MediaItem> {
        // Only songs that aren't queued yet count: a radio that repeats the queue (or just its own
        // seed, which is all a signed-out radio sometimes returns) has to fall through to the next source.
        val queued = HashSet<String>()
        for (i in 0 until player.mediaItemCount) queued += player.getMediaItemAt(i).mediaId
        // the songs you said not to recommend again never get lined up
        val hidden = NotRecommended.songs
        fun List<MediaItem>.fresh() = filter { it.mediaId !in queued && it.mediaId !in hidden }

        // an album's own radio goes first, it follows the whole album better than a radio of its last song
        (infiniteSource ?: currentQueue.takeIf { it.continuesAsRadio })?.takeIf { it.hasNextPage() }?.let { source ->
            runCatching { withContext(Dispatchers.IO) { source.nextPage() } }
                .onFailure { Timber.tag(TAG).w(it, "Failed to load next infinite queue page") }
                .getOrNull()
                ?.fresh()
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
        }

        // Seed a fresh radio from the most recent online song we haven't seeded from yet, so the
        // queue keeps drifting forward instead of looping on the same mix.
        val seedItem = (player.mediaItemCount - 1 downTo 0)
            .asSequence()
            .map { player.getMediaItemAt(it) }
            .firstOrNull { !it.mediaId.startsWith("LOCAL_") && it.mediaId !in usedInfiniteSeeds && it.mediaId !in hidden }
            ?: return emptyList()
        val seed = seedItem.mediaId
        usedInfiniteSeeds += seed

        val radio = YouTubeQueue(WatchEndpoint(videoId = seed, playlistId = "RDAMVM$seed"))
        val radioItems = runCatching { withContext(Dispatchers.IO) { radio.getInitialStatus().items } }
            .onFailure { Timber.tag(TAG).w(it, "Failed to start infinite queue radio for $seed") }
            .getOrDefault(emptyList())
            .fresh()
        infiniteSource = radio
        if (radioItems.isNotEmpty()) return radioItems

        val relatedItems = runCatching {
            withContext(Dispatchers.IO) {
                val relatedEndpoint = YouTube.next(WatchEndpoint(videoId = seed)).getOrNull()?.relatedEndpoint
                    ?: return@withContext emptyList()
                YouTube.related(relatedEndpoint).getOrNull()?.songs.orEmpty().map { it.toMediaItem() }
            }
        }.getOrDefault(emptyList()).fresh()
        if (relatedItems.isNotEmpty()) return relatedItems

        // Last resort, for when YouTube gives a signed-out session neither a radio nor related
        // songs: the seed's artist's own songs.
        val artistItems = runCatching {
            withContext(Dispatchers.IO) {
                val artistId = seedItem.metadata?.artists?.firstNotNullOfOrNull { it.id }
                    ?: return@withContext emptyList()
                YouTube.artist(artistId).getOrNull()?.sections.orEmpty()
                    .flatMap { it.items }
                    .filterIsInstance<SongItem>()
                    .map { it.toMediaItem() }
            }
        }.getOrDefault(emptyList()).fresh().distinctBy { it.mediaId }
        if (artistItems.isNotEmpty()) return artistItems

        // Nothing came back for this seed: keep it out of this round, but let a retry use it again
        // (for a song played from search it's the only seed there is).
        failedInfiniteSeeds += seed
        return emptyList()
    }

    fun setInfiniteQueueEnabled(enabled: Boolean) {
        pendingInfiniteQueue = enabled
        scope.launch {
            dataStore.edit { settings ->
                settings[InfiniteQueueKey] = enabled
            }
        }
        if (enabled) {
            // Start over from the queue's tail: switching it off dropped the songs the old radio
            // lined up, and its seeds were already spent, so it would otherwise find nothing new.
            resetInfiniteSource()
            ensureQueueRunway()
        } else {
            removeUpcomingAutoplay()
        }
    }

    // "start radio", like spotify's song radio or apple music's station: the song keeps playing where it is, and everything after it becomes an endless run of songs like it
    fun startRadioSeamlessly() {

        if (!playerInitialized.value) {
            Timber.tag(TAG).w("startRadioSeamlessly called before player initialization")
            return
        }

        val currentMediaMetadata = player.currentMetadata ?: return
        val currentMediaId = currentMediaMetadata.id

        resetQueueRunway()
        val generation = queueGeneration
        initialQueueLoading = true

        scope.launch(SilentHandler) {
            try {
                loadSeamlessRadio(currentMediaId, currentMediaMetadata.title, generation)
            } finally {
                if (generation == queueGeneration) {
                    initialQueueLoading = false
                    ensureQueueRunway()
                }
            }
        }
    }

    private suspend fun loadSeamlessRadio(
        currentMediaId: String,
        title: String,
        generation: Int,
    ) {
        if (currentMediaId.startsWith("LOCAL_")) {
            showBanner(getString(R.string.radio_failed))
            return
        }
        val currentArtistId = withContext(Dispatchers.Main) {
            player.currentMetadata?.artists?.firstNotNullOfOrNull { it.id }
        }
        // the song's own station, the same one youtube music's "start radio" plays, not whatever "up next" happened to be
        val radioQueue = YouTubeQueue(WatchEndpoint(videoId = currentMediaId, playlistId = "RDAMVM$currentMediaId"))
        val hideExplicit = dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = dataStore.get(HideVideoSongsKey, false)
        var moreFrom: Queue = radioQueue
        fun List<MediaItem>.cleanRadio(): List<MediaItem> {
            val noSelf = filter { it.mediaId != currentMediaId && it.mediaId !in NotRecommended }
            val noExplicit = noSelf.filterExplicit(hideExplicit)
            val noVideo = noExplicit.filterVideoSongs(hideVideoSongs)
            return noVideo.ifEmpty { noExplicit }.distinctBy { it.mediaId }
        }

        var radioItems = runCatching {
            withContext(Dispatchers.IO) { radioQueue.getInitialStatus().items }
        }.onFailure {
            Timber.tag(TAG).w(it, "The radio for $currentMediaId didn't load, trying its related songs")
        }.getOrDefault(emptyList()).cleanRadio()

        // RDAMVM can succeed with just the seed song itself (no exception thrown); fall through to
        // Related songs and then artist songs whenever no similar tracks came back.
        if (radioItems.isEmpty()) {
            moreFrom = EmptyQueue
            radioItems = relatedSongs(currentMediaId, hideExplicit, hideVideoSongs).cleanRadio()
        }
        if (radioItems.isEmpty() && currentArtistId != null) {
            moreFrom = EmptyQueue
            radioItems = runCatching {
                withContext(Dispatchers.IO) {
                    YouTube.artist(currentArtistId).getOrNull()?.sections.orEmpty()
                        .flatMap { it.items }
                        .filterIsInstance<SongItem>()
                        .map { it.toMediaItem() }
                }
            }.getOrDefault(emptyList()).cleanRadio()
        }

        if (generation != queueGeneration) return
        // the song moved on while the station loaded, so this isn't its radio any more
        if (player.currentMediaItem?.mediaId != currentMediaId) return
        if (radioItems.isEmpty()) {
            showBanner(getString(R.string.radio_failed))
            return
        }

        // what came with the queue after the song makes way for the station; what already played stays as
        // history, and the songs the user queued by hand stay where they are, ahead of the station
        removeUpcomingExceptManual()
        player.addMediaItems(player.mediaItemCount, radioItems)
        if (player.shuffleModeEnabled) {
            val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
            applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
        }
        currentQueue = moreFrom
        radioByChoice = true
        queueTitle = getString(R.string.radio_queue_title, title)
        showBanner(getString(R.string.radio_started, title))
        if (dataStore.get(PersistentQueueKey, true)) saveQueueToDisk()
    }

    // the songs youtube lists as related to [songId], for when its station won't load
    private suspend fun relatedSongs(songId: String, hideExplicit: Boolean, hideVideoSongs: Boolean): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val related = YouTube.next(WatchEndpoint(videoId = songId)).getOrNull()?.relatedEndpoint
                ?: return@withContext emptyList()
            val raw = YouTube.related(related).getOrNull()?.songs.orEmpty()
                .map { it.toMediaItem() }
                .filterExplicit(hideExplicit)
            raw.filterVideoSongs(hideVideoSongs).ifEmpty { raw }
        }

    fun getAutomixAlbum(albumId: String) {
        scope.launch(SilentHandler) {
            YouTube
                .album(albumId)
                .onSuccess {
                    getAutomix(it.album.playlistId)
                }
        }
    }

    fun getAutomix(playlistId: String) {
        if (dataStore.get(SimilarContent, true) &&
            !(dataStore.get(DisableLoadMoreWhenRepeatAllKey, false) && player.repeatMode == REPEAT_MODE_ALL)) {
            scope.launch(SilentHandler) {
                try {

                    YouTube.next(WatchEndpoint(playlistId = playlistId))
                        .onSuccess { firstResult ->
                            YouTube.next(WatchEndpoint(playlistId = firstResult.endpoint.playlistId))
                                .onSuccess { secondResult ->
                                    automixItems.value = secondResult.items.map { song ->
                                        song.toMediaItem()
                                    }
                                }
                                .onFailure {

                                    if (firstResult.items.isNotEmpty()) {
                                        automixItems.value = firstResult.items.map { song ->
                                            song.toMediaItem()
                                        }
                                    }
                                }
                        }
                        .onFailure {

                            val currentSong = player.currentMetadata
                            if (currentSong != null) {

                                YouTube.next(WatchEndpoint(
                                    videoId = currentSong.id
                                )).onSuccess { radioResult ->
                                    val filteredItems = radioResult.items
                                        .filter { it.id != currentSong.id }
                                        .map { it.toMediaItem() }
                                    if (filteredItems.isNotEmpty()) {
                                        automixItems.value = filteredItems
                                    }
                                }.onFailure {

                                    YouTube.next(WatchEndpoint(videoId = currentSong.id)).getOrNull()?.relatedEndpoint?.let { relatedEndpoint ->
                                        YouTube.related(relatedEndpoint).onSuccess { relatedPage ->
                                            val relatedItems = relatedPage.songs
                                                .filter { it.id != currentSong.id }
                                                .map { it.toMediaItem() }
                                            if (relatedItems.isNotEmpty()) {
                                                automixItems.value = relatedItems

                                            }
                                        }
                                    }
                                }
                            }
                        }
                } catch (_: Exception) {

                }
            }
        }
    }

    fun addToQueueAutomix(
        item: MediaItem,
        position: Int,
    ) {
        automixItems.value =
            automixItems.value.toMutableList().apply {
                removeAt(position)
            }
        addToQueue(listOf(item))
    }

    fun playNextAutomix(
        item: MediaItem,
        position: Int,
    ) {
        automixItems.value =
            automixItems.value.toMutableList().apply {
                removeAt(position)
            }
        playNext(listOf(item))
    }

    fun clearAutomix() {
        automixItems.value = emptyList()
    }

    /**
     * "Play next": straight after the song playing, ahead of everything else, including what was
     * queued by hand before. Like everything queued by hand it's a new entry each time: a song
     * that's already in the queue is never skipped, replaced or moved.
     */
    fun playNext(items: List<MediaItem>) {
        if (items.isEmpty()) return
        val queued = items.asManualQueue()
        // a stopped player starts fresh with these, like before
        if (player.mediaItemCount == 0 || player.playbackState == STATE_IDLE) {
            player.setMediaItems(queued)
            player.prepare()

            if (castConnectionHandler?.isCasting?.value != true) {
                player.play()
            }
            return
        }
        insertManualQueued(queued, afterIndex = player.currentMediaItemIndex)
    }

    /**
     * "Add to Queue": joins the end of the songs the user queued by hand, so the first one added
     * plays next and each later one lines up behind it (first in, first out). They all play ahead
     * of the queue's own songs and of Autoplay, and a song can be queued as many times as wanted:
     * every call is a new entry. Nothing here removes or replaces a song that's already queued.
     */
    fun addToQueue(items: List<MediaItem>) {
        if (items.isEmpty()) return
        val queued = items.asManualQueue()
        if (player.mediaItemCount == 0) {
            player.addMediaItems(queued)
            player.prepare()
            return
        }
        insertManualQueued(queued, afterIndex = manualQueueAnchor())
    }

    private fun List<MediaItem>.asManualQueue() = map { it.withAutoplay(false).withManualQueued(true) }

    private fun insertManualQueued(queued: List<MediaItem>, afterIndex: Int) {
        val insertAt = (afterIndex + 1).coerceIn(0, player.mediaItemCount)
        player.addMediaItems(insertAt, queued)
        if (player.shuffleModeEnabled) {
            placeManualInShuffleOrder(insertAt until insertAt + queued.size, afterIndex)
        }
        player.prepare()
    }

    /**
     * Shuffled, the play order is the shuffle order, not the item order: put songs just queued by
     * hand straight after [afterIndex] in it, leaving History and everything else as it was.
     */
    private fun placeManualInShuffleOrder(added: IntRange, afterIndex: Int) {
        val timeline = player.currentTimeline
        if (timeline.isEmpty || added.isEmpty()) return
        val order = ArrayList<Int>(timeline.windowCount)
        var index = timeline.getFirstWindowIndex(true)
        while (index != C.INDEX_UNSET && order.size < timeline.windowCount) {
            if (index !in added) order += index
            index = timeline.getNextWindowIndex(index, REPEAT_MODE_OFF, true)
        }
        // the songs added come after [afterIndex], so its index is the same as before they went in
        order.addAll(order.indexOf(afterIndex) + 1, added.toList())
        if (order.size != timeline.windowCount) return
        player.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), System.currentTimeMillis()))
    }

    /**
     * Fits songs just added while shuffled into the shuffle order without reshuffling the rest.
     * Reshuffling everything on each addition (as before) rearranged the whole upcoming queue
     * every time a page loaded or a song was queued, and threw History back into it. Now history
     * and what's lined up keep their order; the new songs go after the user's songs and before
     * Autoplay - or at the very end, if they are Autoplay.
     */
    private fun placeAddedInShuffleOrder(added: IntRange, shuffleThem: Boolean) {
        val timeline = player.currentTimeline
        if (timeline.isEmpty || added.isEmpty()) return
        val order = ArrayList<Int>(timeline.windowCount)
        var index = timeline.getFirstWindowIndex(true)
        while (index != C.INDEX_UNSET && order.size < timeline.windowCount) {
            if (index !in added) order += index
            index = timeline.getNextWindowIndex(index, REPEAT_MODE_OFF, true)
        }
        val block = added.toMutableList()
        if (shuffleThem) block.shuffle()
        val insertAt = if (player.getMediaItemAt(block.first()).isAutoplay) {
            order.size
        } else {
            val currentPos = order.indexOf(player.currentMediaItemIndex)
            (currentPos + 1 until order.size).firstOrNull { player.getMediaItemAt(order[it]).isAutoplay } ?: order.size
        }
        order.addAll(insertAt, block)
        if (order.size != timeline.windowCount) return
        player.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), System.currentTimeMillis()))
    }

    fun toggleLibrary() {
        scope.launch {
            val songToToggle = currentSong.first()
            songToToggle?.let {
                val isInLibrary = it.song.inLibrary != null
                val token = if (isInLibrary) it.song.libraryRemoveToken else it.song.libraryAddToken

                token?.let { feedbackToken ->
                    YouTube.feedback(listOf(feedbackToken))
                }

                database.query {
                    update(it.song.toggleLibrary())
                }
                currentMediaMetadata.value = player.currentMetadata
            }
        }
    }

    fun toggleLike() {
        scope.launch {
            val songToToggle = currentSong.first()
            songToToggle?.let {
                val song = it.song.toggleLike()
                database.query {
                    update(song)
                    syncUtils.likeSong(song)

                    if (dataStore.get(AutoDownloadOnLikeKey, false) && song.liked) {

                        val downloadRequest =
                            androidx.media3.exoplayer.offline.DownloadRequest
                                .Builder(song.id, song.id.toUri())
                                .setCustomCacheKey(song.id)
                                .setData(song.title.toByteArray())
                                .build()
                        androidx.media3.exoplayer.offline.DownloadService.sendAddDownload(
                            this@MusicService,
                            ExoDownloadService::class.java,
                            downloadRequest,
                            false
                        )
                    }
                }
                currentMediaMetadata.value = player.currentMetadata
            }
        }
    }

    // a heart that says which way it wants the song (vivo's music card) only flips it when it isn't that way yet
    fun setLiked(liked: Boolean) {
        scope.launch {
            if (currentSong.first()?.song?.let { it.liked != liked } == true) toggleLike()
        }
    }

    fun toggleStartRadio() {
        startRadioSeamlessly()
    }

    private fun setupLoudnessEnhancer() {
        // Release any previously attached native LoudnessEnhancer: attaching an AudioEffect to the
        // audio session causes Android 11 AudioFlinger on several OEMs (e.g. Realme/Unisoc) to ignore
        // Android's built-in Accessibility Audio Balance. YouTube normalization is applied purely in-app
        // (attenuation in CrossmixClockSink, small positive boost + soft limiter in LoudnessAudioProcessor).
        if (loudnessEnhancer != null) releaseLoudnessEnhancer()
        updateTrackLevel(player)
    }

    // even out this player's own song, the main one or a mix's next one, without touching the other
    private fun updateTrackLevel(target: ExoPlayer) {
        val level = playerTrackLevels[target] ?: return
        scope.launch {
            try {
                val currentMediaId = withContext(Dispatchers.Main) {
                    target.currentMediaItem?.mediaId
                }

                val normalizeAudio = withContext(Dispatchers.IO) {
                    dataStore.data.map { it[AudioNormalizationKey] ?: true }.first()
                }
                audioFx.normalize = normalizeAudio

                // YouTube's loudness numbers describe YouTube's stream: a song from a module plays
                // another master, and evens out by its own ReplayGain in the sink instead
                val fromModule = currentMediaId != null &&
                    resolvedSourceIds[currentMediaId].let { it != null && it != com.mochyy.mochymusic.modules.SourceModules.YouTubeId }
                // multichannel dolby tracks keep their own mastering gain
                val multichannel = withContext(Dispatchers.Main) { (target.audioFormat?.channelCount ?: 2) > 2 }
                if (normalizeAudio && currentMediaId != null && !fromModule && !multichannel) {
                    val format = withContext(Dispatchers.IO) {
                        database.format(currentMediaId).first()
                    }
                    val loudness = format?.loudnessDb ?: format?.perceptualLoudnessDb

                    withContext(Dispatchers.Main) {
                        // Ignore stale lookup if track changed while querying DB
                        if (target.currentMediaItem?.mediaId != currentMediaId) return@withContext
                        if (loudness != null) {
                            val clampedDb = (-loudness.toFloat()).coerceIn(MIN_GAIN_MB / 100f, MAX_GAIN_MB / 100f)
                            level.set(clampedDb)
                            Timber.tag(TAG).i("In-app track normalization applied: $clampedDb dB (from loudness: $loudness)")
                        } else {
                            level.set(0f)
                            Timber.tag(TAG).w("Normalization enabled but no loudness data available - no normalization applied")
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) { level.set(0f) }
                }
            } catch (e: Exception) {
                reportException(e)
                level.set(0f)
            }
        }
    }

    private fun releaseLoudnessEnhancer() {
        try {
            loudnessEnhancer?.release()
            Timber.tag(TAG).d("LoudnessEnhancer released")
        } catch (e: Exception) {
            reportException(e)
            Timber.tag(TAG).e(e, "Error releasing LoudnessEnhancer: ${e.message}")
        } finally {
            loudnessEnhancer = null
        }
    }

    private fun updateEightDReverb(settings: com.mochyy.mochymusic.eq.EightDSettings) {
        val level = settings.reverbLevel.coerceIn(0f, 1f)
        val sessionId = player.audioSessionId
        if (!settings.enabled || level <= 0f || player.playbackState == Player.STATE_IDLE ||
            player.playbackState == Player.STATE_ENDED || sessionId <= 0 || sessionId == C.AUDIO_SESSION_ID_UNSET
        ) {
            releaseEightDReverb()
            return
        }

        try {
            if (eightDReverb != null && eightDReverbSessionId != sessionId) releaseEightDReverb()
            val effect = eightDReverb ?: PresetReverb(0, sessionId).also {
                eightDReverb = it
                eightDReverbSessionId = sessionId
            }
            effect.preset = when {
                level < 0.4f -> PresetReverb.PRESET_SMALLROOM
                level < 0.75f -> PresetReverb.PRESET_MEDIUMROOM
                else -> PresetReverb.PRESET_LARGEHALL
            }.toShort()
            effect.enabled = true
        } catch (e: Exception) {
            reportException(e)
            Timber.tag(TAG).e(e, "Failed to configure 8D room reverb")
            releaseEightDReverb()
        }
    }

    private fun releaseEightDReverb() {
        try {
            eightDReverb?.release()
        } catch (e: Exception) {
            reportException(e)
            Timber.tag(TAG).e(e, "Failed to release 8D room reverb")
        } finally {
            eightDReverb = null
            eightDReverbSessionId = C.AUDIO_SESSION_ID_UNSET
        }
    }

    private fun openAudioEffectSession() {
        if (isAudioEffectSessionOpened) return
        isAudioEffectSessionOpened = true
        setupLoudnessEnhancer()
        updateEightDReverb(audioLab.eightD.value)
        sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            },
        )
    }

    private fun closeAudioEffectSession() {
        if (!isAudioEffectSessionOpened) return
        isAudioEffectSessionOpened = false
        releaseLoudnessEnhancer()
        sendBroadcast(
            Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            },
        )
    }

    // system equalizers (dolby, the phone's own sound settings) follow one audio session: after a crossfade or mix the song plays from another player, so the new one is announced and the one let go is closed
    private fun announceEffectSession(sessionId: Int, open: Boolean) {
        if (!isAudioEffectSessionOpened || sessionId <= 0) return
        val action = if (open) AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION else AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION
        sendBroadcast(
            Intent(action).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                if (open) putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            },
        )
    }

    private var previousMediaItemIndex = C.INDEX_UNSET

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        clearStreamFailure()
        if (!promotingCrossmix) crossmixDirector.onItemChanged()

        if (!promotingCrossmix && !isCrossfading) {
            // a mute or a low volume left by an aborted mix or fade must not carry into the next song until a seek
            playerCrossmixProcessors[player]?.clear()
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT || reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                transport.cancel()
                player.volume = targetVolume()
            }
        }
        // the songs either side of the new one get their first seconds fetched, for a blended skip
        prefetchNeighbours()

        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
            val repeatMode = dataStore.get(RepeatModeKey, REPEAT_MODE_OFF)
            if (repeatMode == REPEAT_MODE_ONE &&
                previousMediaItemIndex != C.INDEX_UNSET &&
                previousMediaItemIndex != player.currentMediaItemIndex) {

                player.seekTo(previousMediaItemIndex, 0)
            }
        }
        previousMediaItemIndex = player.currentMediaItemIndex

        mediaItem?.mediaId?.let { announceStreamSource(it) }
        mediaItem?.mediaId?.let { announceMusicVideoAudio(it) }

        setupLoudnessEnhancer()
        updateEightDReverb(audioLab.eightD.value)

        scrobbleTimer.onSongStop()
        playReporter.onSongStop()
        if (player.playWhenReady && player.playbackState == Player.STATE_READY) {
            scrobbleTimer.onSongStart(player.currentMetadata, player.duration)
            playReporter.onSongStart(player.currentMetadata, player.duration)
        }

        if (castConnectionHandler?.isCasting?.value == true &&
            castConnectionHandler?.isSyncingFromCast != true &&
            mediaItem != null) {
            val metadata = mediaItem.metadata
            if (metadata != null) {

                val navigated = castConnectionHandler?.navigateToMediaIfInQueue(metadata.id) ?: false
                if (!navigated) {

                    castConnectionHandler?.loadMedia(metadata)
                }
            }
        }

        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
            ensureQueueRunway()
        }

        if (dataStore.get(PersistentQueueKey, true)) {
            saveQueueToDisk()
        }
    }

    override fun onPlaybackStateChanged(
        @Player.State playbackState: Int,
    ) {
        updateEightDReverb(audioLab.eightD.value)

        // IDLE is where a failed stream sits; anything else means it's loading or playing again
        if (playbackState != Player.STATE_IDLE) clearStreamFailure()

        if (playbackState == Player.STATE_ENDED) {
            val repeatMode = dataStore.get(RepeatModeKey, REPEAT_MODE_OFF)
            if (repeatMode == REPEAT_MODE_ALL && player.mediaItemCount > 0) {
                player.seekTo(0, 0)
                player.prepare()
                player.play()
            } else {
                // Ran out of songs (e.g. a page load failed earlier): try to extend and keep playing.
                ensureQueueRunway()
            }
        }

        if (dataStore.get(PersistentQueueKey, true) && !isSilenceSkipping) {
            saveQueueToDisk()
        }

        if (playbackState == Player.STATE_READY) {
            consecutivePlaybackErr = 0
            retryCount = 0
            waitingForNetworkConnection.value = false
            retryJob?.cancel()

            player.currentMediaItem?.mediaId?.let { mediaId ->
                resetRetryCount(mediaId)
                Timber.tag(TAG).d("Playback successful for $mediaId, reset retry count")
            }
            scheduleCrossfade()
        }

        if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
            scrobbleTimer.onSongStop()
            playReporter.onSongStop()
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {

        if (playWhenReady && castConnectionHandler?.isCasting?.value == true) {
            player.pause()
            return
        }

        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
            if (playWhenReady) {
                isPausedByVolumeMute = false
            }

            if (!playWhenReady && !isPausedByVolumeMute) {
                wasPlayingBeforeVolumeMute = false
            }
        }

        if (playWhenReady) {
            setupLoudnessEnhancer()
        }
    }

    override fun onEvents(
        player: Player,
        events: Player.Events,
    ) {
        if (events.containsAny(
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED
            )
        ) {
            scheduleCrossfade()
            val isBufferingOrReady =
                player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY
            if (isBufferingOrReady && player.playWhenReady) {
                val focusGranted = requestAudioFocus()
                if (focusGranted) {
                    openAudioEffectSession()
                }
            } else {
                closeAudioEffectSession()
            }
        }
        if (events.containsAny(EVENT_TIMELINE_CHANGED, EVENT_POSITION_DISCONTINUITY)) {
            currentMediaMetadata.value = player.currentMetadata
        }
        if (events.contains(EVENT_TIMELINE_CHANGED)) {
            scheduleCrossfade()
        }

        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED)) {
            isPlayingFlow.value = player.isPlaying
            updateFinePositionWake()
            updateWidgetUI(player.isPlaying)
            if (player.isPlaying) {
                startWidgetUpdates()
            } else {
                stopWidgetUpdates()
            }
        }

        if (crossmixDirectorInit && events.containsAny(
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
            )
        ) {
            crossmixDirector.nudge()
            updateFinePositionWake()
        }

        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
            )
        ) {
            publishPresence()
        }

        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) {
            scrobbleTimer.onPlayingChanged(player.isPlaying, player.currentMetadata, player.duration)
            playReporter.onPlayingChanged(player.isPlaying, player.currentMetadata, player.duration)
            // a pause is often the last thing before the app is closed, and the timed saves only
            // run every 30 seconds while paused: save the exact place now so it comes back there
            if (!player.isPlaying && player.playbackState == Player.STATE_READY && dataStore.get(PersistentQueueKey, true)) {
                saveQueueToDisk()
            }
        }

    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        updateNotification()
        if (shuffleModeEnabled) {

            if (player.mediaItemCount == 0) return

            val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
            val currentIndex = player.currentMediaItemIndex
            val totalCount = player.mediaItemCount

            applyShuffleOrder(currentIndex, totalCount, shufflePlaylistFirst, keepHistory = true)
        }
        scheduleCrossfade()

        if (dataStore.get(RememberShuffleAndRepeatKey, true)) {
            scope.launch {
                dataStore.edit { settings ->
                    settings[ShuffleModeKey] = shuffleModeEnabled
                }
            }
        }

        if (dataStore.get(PersistentQueueKey, true)) {
            saveQueueToDisk()
        }
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        updateNotification()
        // a crossfade or mix planned before repeat one went on would still swap players at the end, and the song came round silent
        scheduleCrossfade()
        scope.launch {
            dataStore.edit { settings ->
                settings[RepeatModeKey] = repeatMode
            }
        }

        if (dataStore.get(PersistentQueueKey, true)) {
            saveQueueToDisk()
        }
    }

    private fun applyShuffleOrder(
        currentIndex: Int,
        totalCount: Int,
        shufflePlaylistFirst: Boolean,
        /**
         * Songs before the current one already played: keep them, in order, as history rather than
         * shuffling them back in. True when shuffle is switched on mid-queue; false when a queue
         * starts shuffled partway in, where those songs haven't played yet.
         */
        keepHistory: Boolean = false,
    ) {
        if (totalCount == 0) return

        if (shufflePlaylistFirst && originalQueueSize > 0 && originalQueueSize < totalCount) {

            val originalIndices = (0 until originalQueueSize).filter { it != currentIndex }.toMutableList()
            val addedIndices = (originalQueueSize until totalCount).filter { it != currentIndex }.toMutableList()

            originalIndices.shuffle()
            addedIndices.shuffle()

            val shuffledIndices = IntArray(totalCount)
            var pos = 0
            shuffledIndices[pos++] = currentIndex

            if (currentIndex < originalQueueSize) {
                originalIndices.forEach { shuffledIndices[pos++] = it }
                addedIndices.forEach { shuffledIndices[pos++] = it }
            } else {
                (0 until originalQueueSize).shuffled().forEach { shuffledIndices[pos++] = it }
                addedIndices.forEach { shuffledIndices[pos++] = it }
            }
            player.setShuffleOrder(DefaultShuffleOrder(shapeShuffleOrder(shuffledIndices, currentIndex, keepHistory), System.currentTimeMillis()))
        } else {
            val shuffledIndices = IntArray(totalCount) { it }
            shuffledIndices.shuffle()

            val currentItemIndexInShuffled = shuffledIndices.indexOf(currentIndex)
            if (currentItemIndexInShuffled != -1) {
                val temp = shuffledIndices[0]
                shuffledIndices[0] = shuffledIndices[currentItemIndexInShuffled]
                shuffledIndices[currentItemIndexInShuffled] = temp
            }
            player.setShuffleOrder(DefaultShuffleOrder(shapeShuffleOrder(shuffledIndices, currentIndex, keepHistory), System.currentTimeMillis()))
        }
    }

    /** Autoplay to the back; with [keepHistory], the songs before [currentIndex] to the front, in order. */
    private fun shapeShuffleOrder(order: IntArray, currentIndex: Int, keepHistory: Boolean): IntArray {
        val shaped = pinQueuedSongs(order, currentIndex)
        if (!keepHistory || currentIndex <= 0) return shaped
        val result = IntArray(shaped.size)
        var pos = 0
        for (i in 0 until currentIndex) result[pos++] = i
        for (i in shaped) if (i >= currentIndex) result[pos++] = i
        return result
    }

    /**
     * Shuffle mixes what came with the queue, not what the user lined up by hand and not Autoplay:
     * the songs queued by hand come first, in the order they were queued, and Autoplay stays after
     * everything else, in the order the radio gave them. The song playing keeps its place at the front.
     */
    private fun pinQueuedSongs(order: IntArray, currentIndex: Int): IntArray {
        if (order.isEmpty()) return order
        val first = order[0]
        val manual = ArrayList<Int>()
        val autoplay = ArrayList<Int>()
        for (i in 0 until player.mediaItemCount) {
            if (i == first) continue
            val item = player.getMediaItemAt(i)
            if (item.isAutoplay) autoplay += i else if (i > currentIndex && item.isManualQueued) manual += i
        }
        if (manual.isEmpty() && autoplay.isEmpty()) return order
        val pinned = HashSet<Int>(manual.size + autoplay.size).apply { addAll(manual); addAll(autoplay) }
        val result = IntArray(order.size)
        var pos = 0
        result[pos++] = first
        for (index in manual) result[pos++] = index
        for (index in order) if (index != first && index !in pinned) result[pos++] = index
        for (index in autoplay) result[pos++] = index
        return result
    }

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        super.onPlaybackParametersChanged(playbackParameters)
        // a faster song ends sooner: Discord's bar has to know
        publishPresence()
    }

    private fun getHttpResponseCode(error: PlaybackException): Int? {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                return cause.responseCode
            }
            cause = cause.cause
        }
        return null
    }

    private fun isExpiredUrlError(error: PlaybackException): Boolean {
        val responseCode = getHttpResponseCode(error)
        return responseCode == 403
    }

    private fun isRangeNotSatisfiableError(error: PlaybackException): Boolean {
        val responseCode = getHttpResponseCode(error)
        return responseCode == 416
    }

    private fun isPageReloadError(error: PlaybackException): Boolean {
        val errorMessage = error.message?.lowercase() ?: ""
        val causeMessage = error.cause?.message?.lowercase() ?: ""
        val innerCauseMessage = error.cause?.cause?.message?.lowercase() ?: ""

        val reloadKeywords = listOf(
            "page needs to be reloaded",
            "pagina deve essere ricaricata",
            "la pagina deve essere ricaricata",
            "page must be reloaded",
            "reload",
            "ricaricata"
        )

        return reloadKeywords.any { keyword ->
            errorMessage.contains(keyword) ||
            causeMessage.contains(keyword) ||
            innerCauseMessage.contains(keyword)
        }
    }

    private fun isNetworkRelatedError(error: PlaybackException): Boolean {

        if (isExpiredUrlError(error) || isRangeNotSatisfiableError(error) || isPageReloadError(error)) {
            return false
        }
        return error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
                error.cause is java.net.ConnectException ||
                error.cause is java.net.UnknownHostException ||
                (error.cause as? PlaybackException)?.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
    }

    private fun isAudioRendererError(error: PlaybackException): Boolean {
        return error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                (error.cause as? PlaybackException)?.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
                (error.cause as? PlaybackException)?.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
    }

    override fun onPlayerError(error: PlaybackException) {
        super.onPlayerError(error)

        if (!playerInitialized.value) {
            Timber.tag(TAG).e(error, "Player error occurred but player not initialized")
            return
        }

        // Offline mode refused a song that isn't on the device before anything went out. Nothing
        // to retry or recover - and the recovery below clears the song's cache, which is what
        // offline playback plays from - so straight on to the next song that is on the device.
        if (com.mochyy.mochymusic.utils.OfflineMode.isOn &&
            generateSequence<Throwable>(error) { it.cause }.any { it is com.music.innertube.OfflineModeException }
        ) {
            val next = nextOfflineIndex()
            if (next != C.INDEX_UNSET) {
                playOfflineSong(next)
            } else {
                player.pause()
                showBanner("Offline mode: nothing after this is on your device")
            }
            return
        }

        // read before the cache clear below, which can take a cached song off the phone
        val onPhone = player.currentMediaItem?.let(::playsOffline) == true
        // no internet and this song needs it: waiting stopped the queue for good, so go on to the next song that's on the phone
        if (!onPhone && !connectivityObserver.isCurrentlyConnected()) {
            val next = nextOfflineIndex()
            if (next != C.INDEX_UNSET) {
                Timber.tag(TAG).i("No internet for ${player.currentMediaItem?.mediaId}, moving on to the next song on the phone")
                playOfflineSong(next)
                showBanner(getString(R.string.no_internet_next_on_phone))
                return
            }
        }

        lastPlaybackError = error
        // every provider that's on was already asked: retrying would only ask them all again, so
        // straight on with the reason. Without a connection it waits for one like any other song.
        if (isNetworkConnected.value &&
            generateSequence<Throwable>(error) { it.cause }.any { it is com.mochyy.mochymusic.playback.custom.NoProviderException }
        ) {
            failStream()
            return
        }
        // a file on the phone that's gone, lost its access or isn't a kind the player reads: clearing the cache and retrying never changed that, so it says why and moves on
        LocalFileProblem.of(this, player.currentMediaItem, error)?.let { problem ->
            Timber.tag(TAG).w(error, "Couldn't play ${player.currentMediaItem?.mediaId} from the phone: $problem")
            localFileProblem = problem
            failStream()
            return
        }
        val mediaId = player.currentMediaItem?.mediaId
        Timber.tag(TAG).w(error, "Player error occurred for $mediaId: errorCode=${error.errorCode}, message=${error.message}, causes=${generateSequence<Throwable>(error) { it.cause }.joinToString(" <- ") { it.javaClass.simpleName + ":" + it.message }}")
        reportException(error)

        // a decoder turning the format down: the next provider's toast says so
        if (mediaId != null && isDecoderError(error)) {
            val format = (error as? androidx.media3.exoplayer.ExoPlaybackException)?.rendererFormat
            noteMissingDecoder(
                mediaId,
                StreamFacts.codecOf(format?.sampleMimeType, format?.codecs) ?: streamFacts.value[mediaId]?.codec,
                format?.sampleRate,
            )
        }
        // a module's copy that won't parse would fail the same way every time that module is asked
        if (mediaId != null && isContainerParseError(error)) dropModuleCache(mediaId)
        if (mediaId != null && forceFallBack(mediaId, announce = !decoderNotices.containsKey(mediaId))) return

        if (mediaId != null && hasExceededRetryLimit(mediaId)) {
            Timber.tag(TAG).w("Song $mediaId has exceeded retry limit, skipping")
            markSongAsFailed(mediaId)
            handleFinalFailure()
            return
        }

        if (mediaId != null) {
            performAggressiveCacheClear(mediaId)
        }

        when {
            isAudioRendererError(error) -> {
                Timber.tag(TAG).d("AudioTrack error detected (${error.errorCode}), performing safe recovery")
                handleAudioRendererError(mediaId)
                return
            }
            isRangeNotSatisfiableError(error) -> {
                Timber.tag(TAG).d("Range Not Satisfiable (416) detected, performing strict recovery")
                handleRangeNotSatisfiableError(mediaId)
                return
            }
            isPageReloadError(error) -> {
                Timber.tag(TAG).d("Page reload error detected, performing strict recovery")
                handlePageReloadError(mediaId)
                return
            }
            isExpiredUrlError(error) -> {
                Timber.tag(TAG).d("Expired URL (403) detected, refreshing stream URL")
                handleExpiredUrlError(mediaId)
                return
            }

            // a song on the phone gets the usual retry below, the internet coming back would never fix it
            isNetworkRelatedError(error) || (!isNetworkConnected.value && !onPhone) -> {
                Timber.tag(TAG).d("Network-related error detected, waiting for connection")
                waitOnNetworkError()
                return
            }
        }

        // A file that won't parse is almost always two streams glued together in the cache, which
        // the clear above has just dropped: a fresh try plays. It used to give up on the spot.
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
            isContainerParseError(error)) {
            Timber.tag(TAG).d("IO error detected (${error.errorCode}), attempting recovery")
            handleGenericIOError(mediaId)
            return
        }

        Timber.tag(TAG).d("Unrecoverable error, failing the stream")
        failStream()
    }

    private fun performAggressiveCacheClear(mediaId: String) {
        Timber.tag(TAG).d("Performing aggressive cache clear for $mediaId")

        songUrlCache.remove(mediaId)

        try {
            playerCache.removeResource(mediaId)
            // custom module streams live under module|<id>|<mediaId>, so a bad cached stream stayed corrupt without this
            dropModuleCache(mediaId)
            Timber.tag(TAG).d("Cleared player cache for $mediaId")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to clear player cache for $mediaId")
        }

        if (!mediaId.startsWith("LOCAL_")) {
            try {
                YTPlayerUtils.forceRefreshForVideo(mediaId)
                Timber.tag(TAG).d("Cleared decryption caches for $mediaId")
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Failed to clear decryption caches for $mediaId")
            }
        }
    }

    private fun isContainerParseError(error: PlaybackException) =
        error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED

    // imported files used to be copied into the song cache as they played; they're read straight from the phone now, so the old copies only take up room
    private fun dropLocalSongCopies() {
        scope.launch(Dispatchers.IO) {
            playerCache.keys.filter { it.startsWith("LOCAL_") }
                .forEach { key -> runCatching { playerCache.removeResource(key) } }
        }
    }

    /** Every source module's cached copy of [mediaId], which lives under its own key. */
    private fun dropModuleCache(mediaId: String) {
        playerCache.keys
            .filter { it.startsWith(ModuleCacheKeyPrefix) && it.endsWith("|$mediaId") }
            .forEach { key -> runCatching { playerCache.removeResource(key) } }
    }

    private fun hasExceededRetryLimit(mediaId: String): Boolean {
        val currentRetries = currentMediaIdRetryCount[mediaId] ?: 0
        return currentRetries >= MAX_RETRY_PER_SONG
    }

    private fun incrementRetryCount(mediaId: String) {
        val currentRetries = currentMediaIdRetryCount[mediaId] ?: 0
        currentMediaIdRetryCount[mediaId] = currentRetries + 1
        Timber.tag(TAG).d("Retry count for $mediaId: ${currentRetries + 1}/$MAX_RETRY_PER_SONG")
    }

    private fun resetRetryCount(mediaId: String) {
        currentMediaIdRetryCount.remove(mediaId)
        recentlyFailedSongs.remove(mediaId)
    }

    private fun markSongAsFailed(mediaId: String) {
        recentlyFailedSongs.add(mediaId)
        currentMediaIdRetryCount.remove(mediaId)

        failedSongsClearJob?.cancel()
        failedSongsClearJob = scope.launch {
            delay(5 * 60 * 1000L)
            recentlyFailedSongs.clear()
            Timber.tag(TAG).d("Cleared recently failed songs list")
        }
    }

    private fun handleAudioRendererError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)

        // whether it was playing, read before the pause below wipes it: the recovery used to go
        // by the audio-focus flag instead, so it re-prepared the song and left it paused
        val resume = player.playWhenReady || wasPlayingBeforeAudioFocusLoss
        retryJob?.cancel()
        retryJob = scope.launch {
            try {

                player.pause()
                // a stuck usb dac mixer setting would make the retry fail with the same audiotrack error
                audioOutputs.releaseMixer()
                Timber.tag(TAG).d("Paused playback due to AudioTrack error")

                delay(RETRY_DELAY_MS * 3)

                if (!playerInitialized.value) {
                    Timber.tag(TAG).w("Player no longer initialized, aborting AudioTrack recovery")
                    return@launch
                }

                val currentIndex = player.currentMediaItemIndex
                if (currentIndex != C.INDEX_UNSET) {

                    val currentPosition = player.currentPosition
                    player.seekTo(currentIndex, currentPosition)
                    player.prepare()

                    Timber.tag(TAG).d("Retrying playback for $mediaId after AudioTrack error")

                    if (resume) {
                        delay(500)
                        if ((hasAudioFocus || requestAudioFocus()) && playerInitialized.value) {
                            if (castConnectionHandler?.isCasting?.value != true) {
                                player.play()
                            }
                        }
                    }
                } else {
                    Timber.tag(TAG).w("Invalid media item index during AudioTrack recovery")
                    handleFinalFailure()
                }
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Error during AudioTrack error recovery")
                handleFinalFailure()
            }
        }
    }

    private fun handleRangeNotSatisfiableError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)
        // A song brought back after the app was closed asks its old, expired stream for the place
        // it stopped, which is what answers 416. A fresh stream at the same place plays, so the
        // first retry keeps it; going back to the start used to throw the restored progress away.
        // Only a song that keeps failing starts over.
        val fromStart = (currentMediaIdRetryCount[mediaId] ?: 0) > 1

        retryJob?.cancel()
        retryJob = scope.launch {

            performAggressiveCacheClear(mediaId)

            delay(RETRY_DELAY_MS)

            val currentIndex = player.currentMediaItemIndex
            player.seekTo(currentIndex, if (fromStart) 0 else player.currentPosition)
            player.prepare()

            Timber.tag(TAG).d("Retrying playback for $mediaId after 416 error (${if (fromStart) "from the start" else "where it was"})")
        }
    }

    private fun handlePageReloadError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)

        retryJob?.cancel()
        retryJob = scope.launch {
            Timber.tag(TAG).d("Handling page reload error for $mediaId")

            performAggressiveCacheClear(mediaId)

            delay(RETRY_DELAY_MS)

            val currentPosition = player.currentPosition
            val currentIndex = player.currentMediaItemIndex
            player.seekTo(currentIndex, currentPosition)
            player.prepare()

            Timber.tag(TAG).d("Retrying playback for $mediaId after page reload error")
        }
    }

    private fun handleExpiredUrlError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)

        songUrlCache.remove(mediaId)
        Timber.tag(TAG).d("Cleared cached URL for $mediaId")

        try {
            YTPlayerUtils.forceRefreshForVideo(mediaId)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to clear decryption caches")
        }

        retryJob?.cancel()
        retryJob = scope.launch {
            delay(RETRY_DELAY_MS)

            val currentPosition = player.currentPosition
            val currentIndex = player.currentMediaItemIndex
            player.seekTo(currentIndex, currentPosition)
            player.prepare()

            Timber.tag(TAG).d("Retrying playback for $mediaId after 403 error")
        }
    }

    private fun handleGenericIOError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)

        retryJob?.cancel()
        retryJob = scope.launch {
            performAggressiveCacheClear(mediaId)
            delay(RETRY_DELAY_MS)

            val currentPosition = player.currentPosition
            val currentIndex = player.currentMediaItemIndex
            player.seekTo(currentIndex, currentPosition)
            player.prepare()

            Timber.tag(TAG).d("Retrying playback for $mediaId after generic IO error")
        }
    }

    private fun handleFinalFailure() {
        player.currentMediaItem?.mediaId?.let { if (forceFallBack(it, includeYouTube = true)) return }
        Timber.tag(TAG).d("All recovery attempts exhausted, failing the stream")
        failStream()
    }

    override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
        super.onDeviceVolumeChanged(volume, muted)
        val pauseOnMute = dataStore.get(PauseOnMute, false)

        if ((volume == 0 || muted) && pauseOnMute) {
            if (player.isPlaying) {
                wasPlayingBeforeVolumeMute = true
                isPausedByVolumeMute = true
                player.pause()
            }
        } else if (volume > 0 && !muted && pauseOnMute) {
            if (wasPlayingBeforeVolumeMute && !player.isPlaying && castConnectionHandler?.isCasting?.value != true) {
                wasPlayingBeforeVolumeMute = false
                isPausedByVolumeMute = false
                player.play()
            }
        }
    }

    // one shared okhttp client for every track, prefetch and analyzer instead of spawning a new pool per song
    private val streamHttpClient: OkHttpClient by lazy {
        com.mochyy.mochymusic.utils.AppProxy.sharedClient.newBuilder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    val addresses = Dns.SYSTEM.lookup(hostname)
                    return when (this@MusicService.ipVersion) {
                        IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                        IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                        IpVersion.AUTO -> addresses
                    }
                }
            })
            .build()
    }

    private fun createCacheDataSource(): CacheDataSource.Factory =
        CacheDataSource
            .Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(
                CacheDataSource
                    .Factory()
                    .setCache(playerCache)
                    .setUpstreamDataSourceFactory(
                        DefaultDataSource.Factory(
                            this,
                            OkHttpDataSource.Factory(streamHttpClient),
                        ),
                    ),
            ).setCacheWriteDataSinkFactory(null)
            .setFlags(FLAG_IGNORE_CACHE_ON_ERROR)

    private var isSilenceSkipping = false

    private fun handleLongSilenceDetected() {
        if (!instantSilenceSkipEnabled.value) return
        if (silenceSkipJob?.isActive == true) return

        silenceSkipJob = scope.launch {

            delay(200)
            performInstantSilenceSkip()
        }
    }

    private suspend fun performInstantSilenceSkip() {
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        if (duration <= INSTANT_SILENCE_SKIP_STEP_MS) return

        isSilenceSkipping = true
        try {
            var hops = 0
            val silenceProcessor = playerSilenceProcessors[player] ?: return
            while (coroutineContext.isActive && instantSilenceSkipEnabled.value && silenceProcessor.isCurrentlySilent()) {
                val current = player.currentPosition
                val target = (current + INSTANT_SILENCE_SKIP_STEP_MS).coerceAtMost(duration - 500)

                if (target <= current) break

                silenceProcessor.resetTracking()
                player.seekTo(target)
                hops++

                if (hops >= 80 || target >= duration - 500) break

                delay(INSTANT_SILENCE_SKIP_SETTLE_MS)
            }
            if (hops > 0) {
                Timber.tag(TAG).d("Silence skip: jumped $hops times")
            }
        } finally {
            isSilenceSkipping = false
        }
    }

    // artists the library has no picture for come from youtube once, so the artist artwork is not the song cover again
    private val artistPhotos = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val artistPhotoAsked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private fun artistPhotoFor(artists: List<com.mochyy.mochymusic.db.entities.ArtistEntity>?): String? {
        val artist = artists?.firstOrNull { it.isYouTubeArtist } ?: return null
        artistPhotos[artist.id]?.let { return it }
        if (artistPhotoAsked.add(artist.id)) {
            scope.launch {
                val url = withContext(Dispatchers.IO) { YouTube.artist(artist.id).getOrNull()?.artist?.thumbnail } ?: return@launch
                artistPhotos[artist.id] = url
                publishPresence()
            }
        }
        return null
    }

    /** Tells the Discord status what's playing; it ignores this when Discord isn't signed in or is off. */
    private fun publishPresence() {
        val presenceActive = discordPresence.isActive
        // skip presence work in the background when discord is off, while keeping the foreground preview current
        if (!presenceActive && !appInForegroundFlow.value) return
        val metadata = player.currentMetadata
        val state = player.playbackState
        if (metadata == null || state == Player.STATE_IDLE || state == Player.STATE_ENDED) {
            discordPresence.update(null)
            return
        }
        // the library's record lags a moment behind a song change; use it only once it's this song
        val song = currentSong.value?.takeIf { it.id == metadata.id }
        val facts = streamFacts.value[metadata.id]
        discordPresence.update(
            com.mochyy.mochymusic.discord.NowPlaying(
                mediaId = metadata.id,
                title = metadata.title,
                artist = metadata.artists.joinToString { it.name },
                album = metadata.album?.title ?: song?.song?.albumName,
                artworkUrl = metadata.thumbnailUrl,
                artistArtworkUrl = song?.artists?.firstNotNullOfOrNull { it.thumbnailUrl }
                    ?: if (presenceActive) artistPhotoFor(song?.artists) else null,
                durationMs = player.duration.takeIf { it > 0 } ?: (metadata.duration * 1000L),
                positionMs = player.currentPosition,
                readAtMs = System.currentTimeMillis(),
                speed = player.playbackParameters.speed,
                // buffering with play pressed still counts as playing, so the status doesn't flicker
                isPlaying = player.playWhenReady,
                quality = facts?.describe(song?.format?.takeIf { !facts.fromModule }),
                isYouTube = song?.song?.isLocal != true && metadata.localUri == null,
            ),
        )
    }

    /**
     * How many bytes of this track the player still needs from [dataSpec.position].
     *
     * Metrolist's approach: prefer the length the player asked for, else derive it from the
     * stored content length. Guessing a chunk when neither is known makes a partially cached
     * track look complete, which is how replay used to break.
     */
    /**
     * Whether [cache] has every byte [dataSpec] asks for. The cache's own record of the file's size
     * comes first. The format row is rewritten each time the song streams, so a finished download
     * checked against another stream's size looked incomplete, and the song went online for the
     * rest: "connection failed" offline, or the wrong stream glued on.
     */
    private fun holdsWhole(cache: SimpleCache, mediaId: String, dataSpec: DataSpec): Boolean {
        val length = when {
            dataSpec.length >= 0 -> dataSpec.length
            else -> runCatching {
                androidx.media3.datasource.cache.ContentMetadata.getContentLength(cache.getContentMetadata(mediaId))
            }.getOrNull()?.takeIf { it > 0L }?.let { (it - dataSpec.position).coerceAtLeast(1L) }
                ?: requiredCachedLength(mediaId, dataSpec)
        }
        return cache.isCached(mediaId, dataSpec.position, length)
    }

    /**
     * YouTube can hand back a different file for the same song from one lookup to the next: Opus
     * on Wi-Fi, AAC on mobile data, or whatever another client offers. Both are cached under the
     * song's id, so the start of one got glued onto the rest of the other and the player gave up
     * with "parsing container malformed". A different itag or length means a different file, so
     * the old bytes go.
     */
    private fun dropStaleCachedBytes(mediaId: String, itag: Int, contentLength: Long?) {
        if (playerCache.getCachedSpans(mediaId).isEmpty()) return
        val freshLength = contentLength ?: 0L
        val cachedLength = runCatching {
            androidx.media3.datasource.cache.ContentMetadata.getContentLength(playerCache.getContentMetadata(mediaId))
        }.getOrDefault(C.LENGTH_UNSET.toLong())
        val previous = runCatching { runBlocking(Dispatchers.IO) { database.format(mediaId).first() } }.getOrNull()
        val sameFile = when {
            cachedLength > 0 && freshLength > 0 -> cachedLength == freshLength
            previous != null -> previous.itag == itag &&
                (previous.contentLength <= 0 || freshLength <= 0 || previous.contentLength == freshLength)
            // nothing to compare against: a bad splice is still caught by the parse-error retry
            else -> true
        }
        if (sameFile) return
        Timber.tag(TAG).i("Cached bytes for $mediaId are from another stream (itag ${previous?.itag} -> $itag), dropping them")
        runCatching { playerCache.removeResource(mediaId) }
            .onFailure { Timber.tag(TAG).w(it, "Couldn't drop stale cached bytes for $mediaId") }
    }

    private fun requiredCachedLength(mediaId: String, dataSpec: DataSpec): Long {
        if (dataSpec.length >= 0) return dataSpec.length
        val contentLength = runCatching {
            runBlocking(Dispatchers.IO) { database.format(mediaId).first()?.contentLength }
        }.getOrNull()?.takeIf { it > 0L }
        return contentLength?.let { (it - dataSpec.position).coerceAtLeast(1L) } ?: CHUNK_LENGTH
    }

    /**
     * Post a visible, named playback error. The media notification channel is IMPORTANCE_LOW and
     * silent by design, so failures posted there go unnoticed - errors get their own channel.
     */
    // what the error says to the listener: plain words for the failures we understand, the resolver's own line for the rest
    private fun friendlyReason(throwable: Throwable): String = when (throwable) {
        is com.mochyy.mochymusic.utils.YouTubeBotCheckException -> getString(R.string.error_bot_check)
        is com.mochyy.mochymusic.utils.YouTubePremiumOnlyException ->
            getString(if (YouTube.cookie == null) R.string.error_premium_only_login else R.string.error_premium_only)
        is com.mochyy.mochymusic.utils.YouTubeRateLimitedException -> getString(R.string.error_rate_limited)
        else -> throwable.message ?: getString(R.string.error_unknown)
    }

    private fun notifyPlaybackError(title: String, message: String) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    android.app.NotificationChannel(
                        ERROR_CHANNEL_ID,
                        getString(R.string.playback_error_channel_name),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ),
                )
            }
            val notification = NotificationCompat.Builder(this, ERROR_CHANNEL_ID)
                .setSmallIcon(R.drawable.mochy_notification)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .build()
            nm.notify(ERROR_NOTIFICATION_ID, notification)
        }.onFailure { Timber.tag(TAG).w(it, "Could not post playback error notification") }
    }

    // the song share's preview and video read the song through this, so they hit the same cache and get the same links playback does
    fun shareDataSourceFactory(): DataSource.Factory = createDataSourceFactory()

    private fun createDataSourceFactory(): DataSource.Factory {
        // songs already on the phone are read straight from their file; only what comes over the network goes through the caches
        val upstream = LocalBypassDataSource.Factory(DefaultDataSource.Factory(this), createCacheDataSource())
        return ResolvingDataSource.Factory(upstream) { dataSpec ->
            // a stream a source module or backend resolved to a real URL (an HLS playlist, given
            // as a data: URI when the module rewrote it, and its segments) carries no media id:
            // it's fetched as it is
            val mediaId = dataSpec.key ?: run {
                val scheme = dataSpec.uri.scheme
                if (scheme == "https" || scheme == "http" || scheme == "data") return@Factory dataSpec
                error("No media id")
            }

            // A DASH stream's init and media segments (a source module's Tidal stream) are keyed by
            // their own URL, not the song's: Media3 drops the MediaItem's custom cache key for
            // segment requests. That key is an address already resolved, so it's fetched as it is,
            // keeping its per-segment key for the cache. Taking it for a song id sent the segment
            // URL to YouTube as a video id, and the song failed as "unavailable".
            if (isResolvedUrlCacheKey(mediaId)) {
                if (com.mochyy.mochymusic.utils.OfflineMode.isOn) throw com.music.innertube.OfflineModeException()
                return@Factory dataSpec
            }

            // A source module's stream (Monochrome's FLAC file) goes out as the module gave it. It
            // used to carry the bare media id, so everything below took it for a YouTube song and
            // swapped in YouTube's stream - a cached YouTube url, or a fresh one - whenever the FLAC
            // wasn't already in the cache: the song played as Opus with a FLAC badge until the
            // decoder said otherwise.
            if (mediaId.startsWith(ModuleCacheKeyPrefix)) {
                // offline mode switched on mid-song: the rest of it isn't fetched either
                if (com.mochyy.mochymusic.utils.OfflineMode.isOn) throw com.music.innertube.OfflineModeException()
                return@Factory dataSpec.withRequestHeaders(
                    dataSpec.httpRequestHeaders + moduleStreamHeaders[mediaId].orEmpty()
                )
            }

            // a song streamed from the linked phone goes to the phone's address as it is
            if (mediaId.startsWith(com.mochyy.mochymusic.link.PhoneFiles.CacheKeyPrefix)) return@Factory dataSpec

            val shouldBypassCache = bypassCacheForQualityChange.contains(mediaId)

            val scheme = dataSpec.uri.scheme
            if (scheme == "content" || scheme == "file") {
                return@Factory dataSpec
            }

            if (!shouldBypassCache) {
                if (holdsWhole(downloadCache, mediaId, dataSpec) || holdsWhole(playerCache, mediaId, dataSpec)) {
                    scope.launch(Dispatchers.IO) { recoverSong(mediaId) }
                    return@Factory dataSpec
                }

                // Offline mode: what isn't on the device isn't fetched, not even from a url
                // already in hand. onPlayerError moves on to the next song that is.
                if (com.mochyy.mochymusic.utils.OfflineMode.isOn) throw com.music.innertube.OfflineModeException()

                songUrlCache[mediaId]?.takeIf { it.second > System.currentTimeMillis() }?.let { cached ->
                    scope.launch(Dispatchers.IO) { recoverSong(mediaId) }
                    // keep each open capped to a chunk so seeks and background decoders never pull the whole file at once
                    return@Factory dataSpec
                        .withUri(cached.first.toUri())
                        .subrange(dataSpec.uriPositionOffset, CHUNK_LENGTH)
                        .withRequestHeaders(dataSpec.httpRequestHeaders + songStreamHeaders[mediaId].orEmpty())
                }
            } else {
                Timber.tag("MusicService").i("BYPASSING CACHE for $mediaId due to quality change")
            }

            if (com.mochyy.mochymusic.utils.OfflineMode.isOn) throw com.music.innertube.OfflineModeException()

            Timber.tag("MusicService").i("FETCHING STREAM: $mediaId | quality=$audioQuality")
            val playbackData = runBlocking(Dispatchers.IO) {
                YTPlayerUtils.playerResponseForPlayback(
                    mediaId,
                    audioQuality = audioQuality,
                    connectivityManager = connectivityManager,
                    preferStudio = studioForVideos,
                )
            }.getOrElse { throwable ->
                when (throwable) {
                    is PlaybackException -> throw throwable

                    is java.net.ConnectException, is java.net.UnknownHostException -> {
                        throw PlaybackException(
                            getString(R.string.error_no_internet),
                            throwable,
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                        )
                    }

                    is java.net.SocketTimeoutException -> {
                        throw PlaybackException(
                            getString(R.string.error_timeout),
                            throwable,
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                        )
                    }

                    else -> {
                        // Surface the reason rather than a silent stall; the media notification
                        // channel is silent by design so errors get their own.
                        val reason = friendlyReason(throwable)
                        if (mediaId !in listeningOnlyStreams) {
                            notifyPlaybackError(getString(R.string.error_stream_unavailable_title), reason)
                        }
                        throw PlaybackException(
                            reason,
                            throwable,
                            PlaybackException.ERROR_CODE_REMOTE_ERROR
                        )
                    }
                }
            }

            val nonNullPlayback = requireNotNull(playbackData) {
                getString(R.string.error_unknown)
            }
            run {
                val format = nonNullPlayback.format
                val loudnessDb = nonNullPlayback.audioConfig?.loudnessDb
                val perceptualLoudnessDb = nonNullPlayback.audioConfig?.perceptualLoudnessDb

                Timber.tag(TAG).d("Storing format for $mediaId with loudnessDb: $loudnessDb, perceptualLoudnessDb: $perceptualLoudnessDb")
                if (loudnessDb == null && perceptualLoudnessDb == null) {
                    Timber.tag(TAG).w("No loudness data available from YouTube for video: $mediaId")
                }

                // before the row below forgets which file the cached bytes came from
                dropStaleCachedBytes(mediaId, format.itag, format.contentLength)
                database.query {
                    upsert(
                        FormatEntity(
                            id = mediaId,
                            itag = format.itag,
                            mimeType = format.mimeType.split(";")[0],
                            codecs = format.mimeType.substringAfter("codecs=", "").removeSurrounding("\""),
                            bitrate = format.bitrate,
                            sampleRate = format.audioSampleRate,
                            contentLength = format.contentLength ?: 0L,
                            loudnessDb = loudnessDb,
                            perceptualLoudnessDb = perceptualLoudnessDb,
                            playbackUrl = nonNullPlayback.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                        )
                    )
                }
                playReporter.offerTracking(mediaId, nonNullPlayback.playbackTracking)
                scope.launch(Dispatchers.IO) { recoverSong(mediaId, nonNullPlayback) }

                if (bypassCacheForQualityChange.remove(mediaId)) {
                    Timber.tag("MusicService").d("Cleared bypass cache flag for $mediaId after fresh fetch")
                }

                val streamUrl = nonNullPlayback.streamUrl

                songUrlCache[mediaId] =
                    streamUrl to System.currentTimeMillis() + (nonNullPlayback.streamExpiresInSeconds * 1000L)
                songStreamHeaders[mediaId] = nonNullPlayback.streamHeaders
                if (nonNullPlayback.fromStudio) {
                    Handler(Looper.getMainLooper()).post {
                        if (player.currentMediaItem?.mediaId == mediaId) showBanner(getString(R.string.playing_studio_version))
                    }
                }
                if (nonNullPlayback.fromMusicVideo) {
                    musicVideoAudioSongs += mediaId
                    // this runs ahead for the next song too, which hears about it when it starts
                    scope.launch { if (player.currentMediaItem?.mediaId == mediaId) announceMusicVideoAudio(mediaId) }
                } else {
                    musicVideoAudioSongs -= mediaId
                }

                return@Factory dataSpec
                    .withUri(streamUrl.toUri())
                    .subrange(dataSpec.uriPositionOffset, CHUNK_LENGTH)
                    .withRequestHeaders(dataSpec.httpRequestHeaders + nonNullPlayback.streamHeaders)
            }
        }
    }

    private fun announceMusicVideoAudio(mediaId: String) {
        // any other song in between means the next time this one starts it's said again
        if (mediaId !in musicVideoAudioSongs) {
            lastMusicVideoNoticeId = null
            return
        }
        if (lastMusicVideoNoticeId == mediaId) return
        lastMusicVideoNoticeId = mediaId
        showBanner(getString(R.string.playing_music_video_audio))
    }

    private fun announceStreamSource(mediaId: String) {

        if (!dataStore.get(ShowStreamSourceToastKey, false)) return
        if (lastAnnouncedSourceMediaId == mediaId) return
        // its decoder toast names the source too, once the stream's format is known
        if (decoderNotices.containsKey(mediaId)) return
        val source = resolvedStreamSources[mediaId] ?: return
        lastAnnouncedSourceMediaId = mediaId
        showBanner("Playing from $source")
    }

    /**
     * The app's top banner (the one "Added to playlist" uses), with the song's cover. Only while
     * Mochy is on screen: one raised in the background would greet the user later, for a song
     * that's long gone.
     */
    private fun showBanner(text: String) {
        val visible = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState
            .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        if (!visible) return
        com.mochyy.mochymusic.ui.component.TopToaster.show(
            text = text,
            thumbnail = player.currentMediaItem?.mediaMetadata?.artworkUri?.toString(),
        )
    }

    /**
     * A song that failed from one provider starts again from the next one in the order, where it
     * left off. A module's stream always gives way like this - a module this phone can't play (its
     * codec, its DRM, its server) used to leave the song retrying, then skipped, with YouTube never
     * asked. Force playback adds YouTube's own failures, which get YouTube's recoveries first (a
     * stale URL is refreshed, a cipher retried) and only come here once those are spent, via
     * [handleFinalFailure]. Without [announce] it says nothing: a decoder notice follows instead.
     */
    private fun forceFallBack(mediaId: String, includeYouTube: Boolean = false, announce: Boolean = true): Boolean {
        val failed = resolvedSourceIds[mediaId] ?: return false
        if (failed == com.mochyy.mochymusic.modules.SourceModules.YouTubeId &&
            (!includeYouTube || !dataStore.get(ForcePlaybackKey, false))
        ) {
            return false
        }
        recentFailures(mediaId)
        val skip = failedSources.getOrPut(mediaId) { java.util.concurrent.ConcurrentHashMap.newKeySet() }
        if (!skip.add(failed)) return false
        failedSourcesAt.putIfAbsent(mediaId, System.currentTimeMillis())
        val next = sourceModules.order.value.firstOrNull { it !in skip && sourceModules.isUsable(it) } ?: return false
        Timber.tag(TAG).i("Force playback: $mediaId failed from $failed, trying $next")
        android.util.Log.i("SourceModules", "Force playback: ${sourceModules.nameOf(failed)} failed on $mediaId, trying ${sourceModules.nameOf(next)}")
        resolvedStreamSources.remove(mediaId)
        songUrlCache.remove(mediaId)
        dropModuleCache(mediaId)
        val index = player.currentMediaItemIndex
        val position = player.currentPosition
        val wasPlaying = player.playWhenReady
        if (announce) showBanner("${sourceModules.nameOf(failed)} couldn't play this · trying ${sourceModules.nameOf(next)}")
        player.stop()
        player.seekTo(index, position)
        player.prepare()
        player.playWhenReady = wasPlaying
        return true
    }

    private fun createMediaSourceFactory(): androidx.media3.exoplayer.source.MediaSource.Factory {
        val defaultFactory = DefaultMediaSourceFactory(
            createDataSourceFactory(),
            androidx.media3.extractor.DefaultExtractorsFactory(),
        )

        return object : androidx.media3.exoplayer.source.MediaSource.Factory by defaultFactory {
            override fun createMediaSource(mediaItem: androidx.media3.common.MediaItem): androidx.media3.exoplayer.source.MediaSource {
                return com.mochyy.mochymusic.playback.custom.DynamicResolvingMediaSource(
                    originalMediaItem = mediaItem,
                    mediaSourceFactoryProvider = { drmManager ->
                        val factory = DefaultMediaSourceFactory(
                            createDataSourceFactory(),
                            androidx.media3.extractor.DefaultExtractorsFactory(),
                        )
                        if (drmManager != null) {
                            factory.setDrmSessionManagerProvider { drmManager }
                        }
                        factory
                    },
                    fetcherAction = { mediaId ->
                        val forced = forcedRoutes.containsKey(mediaId)
                        ((if (forced) null else deviceStream(mediaItem)) ?: routeStream(mediaId)).also { stream ->
                            if (stream != null) playingStreams[mediaId] = stream else playingStreams.remove(mediaId)
                        }
                    },
                    onSourceResolved = { mediaId, source ->
                        resolvedStreamSources[mediaId] = source
                        Handler(Looper.getMainLooper()).post {
                            if (player.currentMediaItem?.mediaId == mediaId) {
                                announceStreamSource(mediaId)
                            }
                        }
                    }
                )
            }
        }
    }

    // the analysis sheet's reader plays the very stream that's playing, through the sources playback uses, without asking any provider again
    private fun analysisMediaSourceFactory(
        stream: com.mochyy.mochymusic.playback.custom.CustomStreamResult?,
    ): androidx.media3.exoplayer.source.MediaSource.Factory {
        fun plain() = DefaultMediaSourceFactory(createDataSourceFactory(), androidx.media3.extractor.DefaultExtractorsFactory())
        if (stream == null) return plain()
        return object : androidx.media3.exoplayer.source.MediaSource.Factory by plain() {
            override fun createMediaSource(mediaItem: androidx.media3.common.MediaItem): androidx.media3.exoplayer.source.MediaSource =
                com.mochyy.mochymusic.playback.custom.DynamicResolvingMediaSource(
                    originalMediaItem = mediaItem,
                    mediaSourceFactoryProvider = { drmManager ->
                        plain().also { factory -> if (drmManager != null) factory.setDrmSessionManagerProvider { drmManager } }
                    },
                    fetcherAction = { stream },
                )
        }
    }

    private fun createRenderersFactory(
        chainProcessor: com.mochyy.mochymusic.playback.audio.AudioFxChainProcessor,
        crossmixProcessor: CrossmixTransitionAudioProcessor,
        replayGain: com.mochyy.mochymusic.eq.audio.ReplayGainTags,
        trackLevel: com.mochyy.mochymusic.eq.audio.TrackLevel,
        spectrum: com.mochyy.mochymusic.playback.audio.AudioSpectrum,
        inspector: StreamInspector,
        mixerProcessor: com.mochyy.mochymusic.eq.mixer.MixerAudioProcessor,
    ) =
        object : DefaultRenderersFactory(this) {
            // the renderer below tells both the router and precision sink which file each song comes from,
            // so float is only requested for >16-bit sources and lossless checks know the container format
            private var router: PassRouterSink? = null
            private var precision: com.mochyy.mochymusic.playback.audio.PrecisionSink? = null

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                val precisionSink = com.mochyy.mochymusic.playback.audio.PrecisionSink(
                    DefaultAudioSink
                        .Builder(this@MusicService)
                        // float is only ever let through by PrecisionSink, while nothing it would skip is on
                        .setEnableFloatOutput(true)
                        // speed and pitch go to the audio track: through sonic, every change drained and flushed every processor in front of it (equalizer, effects, crossmix), a cut in the sound each time and a crash when a slider was dragged
                        .setEnableAudioTrackPlaybackParams(true)
                        .setAudioProcessorChain(
                            DefaultAudioSink.DefaultAudioProcessorChain(
                                arrayOf(chainProcessor),
                                SilenceSkippingAudioProcessor(2_000_000, 20_000, 256),
                                SonicAudioProcessor(),
                            ),
                        ).build(),
                    audioOutputs,
                    inspector,
                ).also { precision = it }
                val passRouter = PassRouterSink(precisionSink, PassSink(audioPass), audioPass).also { router = it }
                return CrossmixClockSink(passRouter, crossmixProcessor, audioFx, replayGain, trackLevel, spectrum)
            }

            // media3's own audio renderer, built the same way, that hands the router each song's file format before its decoder starts
            override fun buildAudioRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                audioSink: AudioSink,
                eventHandler: Handler,
                eventListener: AudioRendererEventListener,
                out: ArrayList<Renderer>,
            ) {
                val songs = router
                val prec = precision
                // prefer standard AOSP/FFmpeg decoders over OEM vendor decoders (c2.sec.*, c2.mtk.*, c2.qti.*, etc.)
                // for FLAC/ALAC so 16-bit and 24-bit lossless files don't distort when 32-bit float output is enabled
                val audioCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                    val decoders = mediaCodecSelector.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                    val ffmpegHandles = runCatching { FfmpegLibrary.isAvailable() && FfmpegLibrary.supportsFormat(mimeType) }.getOrDefault(false)
                    com.mochyy.mochymusic.playback.audio.AudioDecoderPolicy.selectDecoders(mimeType, decoders, ffmpegHandles)
                }
                out.add(object : MediaCodecAudioRenderer(
                    context, codecAdapterFactory, audioCodecSelector, enableDecoderFallback, eventHandler, eventListener, audioSink,
                ) {
                    private var codecConfiguredFloat: Boolean? = null

                    override fun onDisabled() {
                        codecConfiguredFloat = null
                        super.onDisabled()
                    }

                    override fun onInputFormatChanged(formatHolder: FormatHolder): DecoderReuseEvaluation? {
                        songs?.sourceFormat = formatHolder.format
                        prec?.sourceFormat = formatHolder.format
                        return super.onInputFormatChanged(formatHolder)
                    }

                    override fun canReuseCodec(
                        codecInfo: androidx.media3.exoplayer.mediacodec.MediaCodecInfo,
                        oldFormat: Format,
                        newFormat: Format,
                    ): DecoderReuseEvaluation {
                        songs?.sourceFormat = newFormat
                        prec?.sourceFormat = newFormat
                        val evaluation = super.canReuseCodec(codecInfo, oldFormat, newFormat)
                        val wantFloat = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                            codecInfo.codecMimeType != androidx.media3.common.MimeTypes.AUDIO_RAW &&
                            newFormat.channelCount > 0 &&
                            newFormat.sampleRate > 0 &&
                            com.mochyy.mochymusic.playback.audio.AudioDecoderPolicy.shouldRequestFloatForMediaCodec(newFormat) &&
                            audioSink.getFormatSupport(
                                androidx.media3.common.util.Util.getPcmFormat(
                                    C.ENCODING_PCM_FLOAT,
                                    newFormat.channelCount,
                                    newFormat.sampleRate,
                                ),
                            ) == AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
                        if (codecConfiguredFloat != null && codecConfiguredFloat != wantFloat) {
                            return DecoderReuseEvaluation(
                                codecInfo.name,
                                oldFormat,
                                newFormat,
                                DecoderReuseEvaluation.REUSE_RESULT_NO,
                                evaluation.discardReasons or DecoderReuseEvaluation.DISCARD_REASON_AUDIO_ENCODING_CHANGED,
                            )
                        }
                        return evaluation
                    }

                    override fun getMediaFormat(
                        format: Format,
                        codecMimeType: String,
                        codecMaxInputSize: Int,
                        codecOperatingRate: Float,
                    ): android.media.MediaFormat {
                        // refresh sourceFormat right before MediaCodecAudioRenderer queries audioSink for float support
                        songs?.sourceFormat = format
                        prec?.sourceFormat = format
                        val mediaFormat = super.getMediaFormat(format, codecMimeType, codecMaxInputSize, codecOperatingRate)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && codecMimeType != androidx.media3.common.MimeTypes.AUDIO_RAW) {
                            val superRequestedFloat = mediaFormat.containsKey(android.media.MediaFormat.KEY_PCM_ENCODING) &&
                                mediaFormat.getInteger(android.media.MediaFormat.KEY_PCM_ENCODING) == android.media.AudioFormat.ENCODING_PCM_FLOAT
                            val allowFloat = superRequestedFloat &&
                                com.mochyy.mochymusic.playback.audio.AudioDecoderPolicy.shouldRequestFloatForMediaCodec(format)
                            if (!allowFloat) {
                                // explicitly request 16-bit integer PCM so decoders never output float on 16-bit or unknown-depth audio
                                mediaFormat.setInteger(
                                    android.media.MediaFormat.KEY_PCM_ENCODING,
                                    android.media.AudioFormat.ENCODING_PCM_16BIT,
                                )
                            }
                            codecConfiguredFloat = allowFloat
                        } else {
                            codecConfiguredFloat = false
                        }
                        return mediaFormat
                    }

                    // the loop sleeps half the audio buffer, about a second with speed on the track, so it's held to 100 ms only while something follows the position
                    override fun getDurationToProgressUs(positionUs: Long, elapsedRealtimeUs: Long, isOnBufferAvailableListenerRegistered: Boolean): Long {
                        val base = super.getDurationToProgressUs(positionUs, elapsedRealtimeUs, isOnBufferAvailableListenerRegistered)
                        return if (wantsFinePosition()) minOf(base, PositionWakeUs) else base
                    }

                    // a mixer module that decodes the stream itself (atmos objects) reads each encoded frame just before the decoder does
                    override fun onQueueInputBuffer(buffer: androidx.media3.decoder.DecoderInputBuffer) {
                        buffer.data?.let { data -> mixerProcessor.encodedFrame(data.duplicate(), buffer.timeUs) }
                        super.onQueueInputBuffer(buffer)
                    }
                })
                // after the phone's own, so it only takes what the phone can't decode: alac on most phones, flac on old ones, 192 kHz masters
                out.add(object : FfmpegFallbackRenderer(eventHandler, eventListener, audioSink) {
                    override fun onSourceFormat(format: Format) {
                        songs?.sourceFormat = format
                        prec?.sourceFormat = format
                    }

                    override fun getDurationToProgressUs(positionUs: Long, elapsedRealtimeUs: Long): Long {
                        val base = super.getDurationToProgressUs(positionUs, elapsedRealtimeUs)
                        return if (wantsFinePosition()) minOf(base, PositionWakeUs) else base
                    }
                })
            }
        }.apply {
            // a phone's first-choice decoder failing to start (a vendor FLAC decoder on a 24-bit
            // file, say) moves on to its next one instead of failing the song
            setEnableDecoderFallback(true)
        }

    override fun onPlaybackStatsReady(
        eventTime: AnalyticsListener.EventTime,
        playbackStats: PlaybackStats,
    ) {
        val mediaItem = eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem
        val historyDurationMs = dataStore[HistoryDuration]?.times(1000f) ?: 30000f

        if (playbackStats.totalPlayTimeMs >= historyDurationMs &&
            !dataStore.get(PauseListenHistoryKey, false)
        ) {
            database.query {
                incrementTotalPlayTime(mediaItem.mediaId, playbackStats.totalPlayTimeMs)
                try {
                    insert(
                        Event(
                            songId = mediaItem.mediaId,
                            timestamp = LocalDateTime.now(),
                            playTime = playbackStats.totalPlayTimeMs,
                        ),
                    )
                } catch (_: SQLException) {
                }
            }
        }
    }

    // what the last save wrote, so a timed save can tell nothing changed (it used to write all three files every 30 s, paused or not)
    private var savedQueueKey: Int? = null
    private var savedPosition = -1L

    // a cheap fingerprint of everything in the queue and automix files: the songs, where in them we are, and how they play
    private fun queueKey(): Int {
        var key = java.util.Objects.hash(queueTitle, activePlaylistId, player.currentMediaItemIndex, player.shuffleModeEnabled, player.repeatMode, player.playWhenReady, playerVolume.value)
        for (i in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(i)
            key = 31 * key + item.mediaId.hashCode()
            if (item.isManualQueued) key = 31 * key + 1
        }
        automixItems.value.forEach { key = 31 * key + it.mediaId.hashCode() }
        return key
    }

    // hands back the write, for a profile switch that has to wait for it before the app restarts
    private fun saveQueueToDisk(onlyChanges: Boolean = false): Job? {
        if (player.mediaItemCount == 0) {
            Timber.tag(TAG).d("Skipping queue save - no media items")
            return null
        }
        val key = queueKey()
        val position = player.currentPosition
        val queueChanged = key != savedQueueKey
        if (onlyChanges && !queueChanged && kotlin.math.abs(position - savedPosition) < PositionSaveStepMs) return null
        // a timed save with only the place moved writes the small player state, not the whole queue again
        val writeQueue = !onlyChanges || queueChanged
        savedQueueKey = key
        savedPosition = position

        try {
            // the whole queue is only gathered when it's going to be written
            val persistQueue = if (writeQueue) currentQueue.toPersistQueue(
                title = queueTitle,
                items = player.mediaItems.mapNotNull { it.metadata },
                mediaItemIndex = player.currentMediaItemIndex,
                position = player.currentPosition
            ) else null

            // which of those songs the user queued by hand: they keep their place ahead of the rest after a restart
            // (a separate file, so the saved queue's own format stays readable by older saves)
            val manualIndices = if (writeQueue) {
                player.mediaItems.filter { it.metadata != null }
                    .mapIndexedNotNull { i, item -> if (item.isManualQueued) i else null }
                    .toIntArray()
            } else null

            val persistAutomix = if (writeQueue) {
                PersistQueue(
                    title = "automix",
                    items = automixItems.value.mapNotNull { it.metadata },
                    mediaItemIndex = 0,
                    position = 0,
                )
            } else null

            val persistPlayerState = PersistPlayerState(
                playWhenReady = player.playWhenReady,
                repeatMode = player.repeatMode,
                shuffleModeEnabled = player.shuffleModeEnabled,
                // the user's volume, not the player's live one: that's 0 while muted, a fifth while
                // ducked and anywhere at all mid-crossfade, and coming back to it next launch left
                // the app silent until the slider was touched
                volume = playerVolume.value,
                currentPosition = player.currentPosition,
                currentMediaItemIndex = player.currentMediaItemIndex,
                playbackState = player.playbackState
            )

            val playlistIdToSave = if (writeQueue) activePlaylistId else null
            val writePlaylistId = writeQueue

            // write a side file and swap it in, so a crash mid-save can't leave half a queue behind
            fun writeAtomicObject(fileName: String, obj: Any) {
                val target = filesDir.resolve(fileName)
                val temp = filesDir.resolve("$fileName.tmp")
                temp.outputStream().use { fos ->
                    ObjectOutputStream(fos).use { oos -> oos.writeObject(obj) }
                }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
            }

            // one write at a time, so two saves never interleave in the same file
            return scope.launch(Dispatchers.IO) {
                queueSaveMutex.withLock {
                    if (persistQueue != null) runCatching {
                        writeAtomicObject(PERSISTENT_QUEUE_FILE, persistQueue)
                        Timber.tag(TAG).d("Queue saved successfully")
                    }.onFailure {
                        Timber.tag(TAG).e(it, "Failed to save queue")
                        reportException(it)
                    }

                    if (writePlaylistId) runCatching {
                        val file = filesDir.resolve(PERSISTENT_PLAYLIST_ID_FILE)
                        if (playlistIdToSave != null) file.writeText(playlistIdToSave) else file.delete()
                    }.onFailure {
                        Timber.tag(TAG).e(it, "Failed to save active playlist id")
                    }

                    if (manualIndices != null) runCatching {
                        writeAtomicObject(PERSISTENT_MANUAL_QUEUE_FILE, manualIndices)
                    }.onFailure {
                        Timber.tag(TAG).e(it, "Failed to save manual queue marks")
                    }

                    if (persistAutomix != null) runCatching {
                        writeAtomicObject(PERSISTENT_AUTOMIX_FILE, persistAutomix)
                        Timber.tag(TAG).d("Automix saved successfully")
                    }.onFailure {
                        Timber.tag(TAG).e(it, "Failed to save automix")
                        reportException(it)
                    }

                    runCatching {
                        writeAtomicObject(PERSISTENT_PLAYER_STATE_FILE, persistPlayerState)
                        Timber.tag(TAG).d("Player state saved successfully")
                    }.onFailure {
                        Timber.tag(TAG).e(it, "Failed to save player state")
                        reportException(it)
                    }
                }
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error during queue save operation")
            reportException(e)
            return null
        }
    }

    /** pauses and writes the queue to disk, waiting for it, so a profile switch's restart can't cut it off */
    suspend fun saveBeforeRestart() {
        val write = withContext(Dispatchers.Main) {
            player.pause()
            if (dataStore.get(PersistentQueueKey, true)) saveQueueToDisk() else null
        }
        write?.join()
    }

    override fun onDestroy() {
        isRunning = false
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.removeObserver(appLifecycleObserver)
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenStateReceiver) }
            screenReceiverRegistered = false
        }
        unregisterMemoryTrim?.invoke()
        unregisterMemoryTrim = null
        selfControllerFuture?.let { MediaController.releaseFuture(it) }
        selfControllerFuture = null

        audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        audioOutputs.release()
        audioPass.release()
        castConnectionHandler?.release()
        if (dataStore.get(PersistentQueueKey, true)) {
            saveQueueToDisk()
        }
        discordPresence.update(null)
        // sends the last stretch of the song that was playing while the player can still say where it stopped
        playReporter.onSongStop()
        connectivityObserver.unregister()
        callWatcher.stop()
        abandonAudioFocus()
        releaseLoudnessEnhancer()
        releaseEightDReverb()
        if (mixItPreviewInit) mixItPreview.stop()
        mixItObserverJob?.cancel()
        if (crossmixDirectorInit) crossmixDirector.release()
        fadingLoudnessEnhancer?.runCatching { release() }
        fadingLoudnessEnhancer = null
        carLyrics?.stop()
        carLyrics = null
        floatingLyrics?.stop()
        floatingLyrics = null
        islandLyrics?.stop()
        islandLyrics = null
        crossfadePairListener?.let { (p, l) -> runCatching { p.removeListener(l) } }
        crossfadePairListener = null
        crossmixPairListener?.let { (p, l) -> runCatching { p.removeListener(l) } }
        crossmixPairListener = null
        activeCardPlayer?.detach()
        activeCardPlayer = null
        mediaSession.release()
        mediaLibrarySessionCallback.release()
        secondaryPlayer?.let { sec ->
            sec.removeListener(secondaryPlayerListener)
            unregisterEqualizer(sec)
            runCatching { sec.release() }
        }
        secondaryPlayer = null
        fadingPlayer?.let { fading ->
            unregisterEqualizer(fading)
            runCatching { fading.release() }
        }
        fadingPlayer = null
        player.removeListener(this)
        player.removeListener(sleepTimer)
        unregisterEqualizer(player)
        playerEqProcessors.values.toList().forEach { equalizerService.removeAudioProcessor(it) }
        playerSilenceProcessors.clear()
        playerReplayGain.clear()
        playerTrackLevels.clear()
        playerCrossmixProcessors.clear()
        playerEqProcessors.clear()
        playerSpectra.clear()
        if (crossmixAnalysisInit) crossmixAnalysisRepository.release()
        if (audioAnalysisInit) audioAnalysis.release()
        if (videoAudioSyncInit) videoAudioSync.release()
        if (lyricsAutoSyncInit) lyricsAutoSync.release()
        scope.cancel()

        player.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = super.onBind(intent) ?: binder

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (dataStore.get(StopPlaybackOnTaskRemovedKey, false)) {
            player.stop()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    // every player the session is handed keeps the car's lyric wrapper, a crossfade's new player used to come without it and the lyrics left the car for good
    private fun sessionPlayer(base: ExoPlayer): CarLyricsPlayer =
        CarLyricsPlayer(TransportFadingPlayer(base, transport, audioPass)).also { carLyrics?.attach(it) }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            MusicWidgetReceiver.ACTION_PLAY_PAUSE -> {
                if (player.isPlaying) player.pause() else player.play()
                updateWidgetUI(player.isPlaying)
            }
            MusicWidgetReceiver.ACTION_LIKE -> {
                toggleLike()
            }
            MusicWidgetReceiver.ACTION_NEXT -> {
                player.seekToNext()
                updateWidgetUI(player.isPlaying)
            }
            MusicWidgetReceiver.ACTION_PREVIOUS -> {
                player.seekToPrevious()
                updateWidgetUI(player.isPlaying)
            }
            MusicWidgetReceiver.ACTION_UPDATE_WIDGET -> {
                updateWidgetUI(player.isPlaying)
            }
            MusicWidgetReceiver.ACTION_REPEAT -> {
                // off -> all -> one -> off, the same order as the repeat button in the player
                player.repeatMode = when (player.repeatMode) {
                    REPEAT_MODE_OFF -> REPEAT_MODE_ALL
                    REPEAT_MODE_ALL -> REPEAT_MODE_ONE
                    else -> REPEAT_MODE_OFF
                }
                updateWidgetUI(player.isPlaying)
            }
        }

        return super.onStartCommand(intent, flags, startId)
    }

    private val powerManager by lazy { getSystemService(android.os.PowerManager::class.java) }

    // which lyric line the now playing widgets show; the scope is asked for each time because the service replaces it
    private val widgetLyrics by lazy {
        WidgetLyricTracker(this, CarLyricsSource(database, lyricsHelper), { scope }) { updateWidgetUI(player.isPlaying) }
    }

    private fun updateWidgetUI(isPlaying: Boolean, progressOnly: Boolean = false) {
        // without a lyric widget placed nobody sees the lines, and following them would fetch lyrics for every song
        val lyricsShown = widgetManager.hasLyricWidgets
        // looked up on the main thread the tracker expects, before the launch so the position is the moment of the tick
        val lyricCue = if (lyricsShown) widgetLyrics.cue(currentMediaMetadata.value, player.currentPosition) else NoLyricCue
        scope.launch {
            try {
                val songData = currentSong.value
                val song = songData?.song
                val songTitle = song?.title ?: getString(R.string.no_song_playing)
                val artistName = songData?.artists?.joinToString(", ") { it.name } ?: getString(R.string.tap_to_open)
                val isLiked = songData?.song?.liked == true
                val (currentLyric, nextLyric) = lyricCue

                widgetManager.updateWidgets(
                    title = songTitle,
                    artist = artistName,
                    artworkUri = song?.thumbnailUrl,
                    isPlaying = isPlaying,
                    isLiked = isLiked,
                    duration = if (player.duration != C.TIME_UNSET) player.duration else 0,
                    currentPosition = player.currentPosition,
                    currentLyric = currentLyric,
                    nextLyric = nextLyric,
                    progressOnly = progressOnly,
                    repeatMode = player.repeatMode,
                )
                // a lyric widget was just placed, so draw once more now that its lines get looked up
                if (!lyricsShown && widgetManager.hasLyricWidgets) updateWidgetUI(isPlaying)
                if (isPlaying && widgetManager.hasTickingWidgets && widgetUpdateJob == null) startWidgetUpdates()
            } catch (e: Exception) {

            }
        }
    }

    private var widgetUpdateJob: Job? = null

    private fun startWidgetUpdates() {
        widgetUpdateJob?.cancel()
        // skip the once-a-second tick completely when no ticking widget is placed on the home screen
        if (!widgetManager.hasTickingWidgets) {
            widgetUpdateJob = null
            return
        }
        widgetUpdateJob = scope.launch {
            while (isActive) {
                if (!widgetManager.hasTickingWidgets) break
                // nobody sees a widget with the screen off, and redrawing it every second there was all cost
                var wait = WidgetProgressIntervalMs
                if (player.isPlaying && powerManager?.isInteractive != false) {
                    updateWidgetUI(true, progressOnly = true)
                    // wake early for the next lyric line so it changes on time, not up to a second late
                    if (widgetManager.hasLyricWidgets) wait = widgetLyrics.wakeInMs.coerceAtMost(WidgetProgressIntervalMs)
                }
                delay(wait)
            }
            widgetUpdateJob = null
        }
    }

    private fun stopWidgetUpdates() {
        widgetUpdateJob?.cancel()
        widgetUpdateJob = null
    }

    private fun shareSong() {
        val songData = currentSong.value
        val songId = songData?.song?.id ?: return

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=$songId")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(Intent.createChooser(shareIntent, null).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    suspend fun getStreamUrl(mediaId: String): String? {
        return withContext(Dispatchers.IO) {
            try {
                val playbackData = YTPlayerUtils.playerResponseForPlayback(
                    videoId = mediaId,
                    audioQuality = audioQuality,
                    connectivityManager = connectivityManager,
                ).getOrNull()
                playbackData?.streamUrl
            } catch (e: Exception) {
                timber.log.Timber.e(e, "Failed to get stream URL for Cast")
                null
            }
        }
    }

    /** a song's stream for a cast receiver: the link it fetches (or the proxy relays), its mime type, and any upstream headers it needs */
    data class CastStream(
        val url: String,
        val mimeType: String,
        val headers: Map<String, String> = emptyMap(),
        val contentLength: Long = -1L,
        val client: String = "",
    )

    // receivers (especially samsung and other dlna tvs) reject opus/webm, so cast asks for stereo aac in mp4 first
    suspend fun getCastStream(mediaId: String, preferMp4: Boolean = true): CastStream? = withContext(Dispatchers.IO) {
        try {
            YTPlayerUtils.playerResponseForPlayback(
                videoId = mediaId,
                audioQuality = audioQuality,
                connectivityManager = connectivityManager,
                preferMp4 = preferMp4,
            ).getOrNull()?.let { data ->
                CastStream(
                    url = data.streamUrl,
                    mimeType = data.format.mimeType.substringBefore(';').trim().ifBlank { "audio/mp4" },
                    headers = data.streamHeaders,
                    contentLength = data.format.contentLength ?: -1L,
                    client = data.streamClient,
                )
            }
        } catch (e: Exception) {
            timber.log.Timber.e(e, "Failed to get a stream for casting")
            null
        }
    }

    private fun initializeCast() {
        if (dataStore.get(com.mochyy.mochymusic.constants.EnableGoogleCastKey, true)) {
            try {
                castConnectionHandler = CastConnectionHandler(this, scope, this)
                castConnectionHandler?.initialize()
                timber.log.Timber.d("Google Cast initialized")
            } catch (e: Exception) {
                timber.log.Timber.e(e, "Failed to initialize Google Cast")
            }
        }
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            crossmixDirector.onUserSeek()
            scheduleCrossfade()
        }
        // this comes before the song change itself, the last moment the old song's real end spot is known
        val sameSong = reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION &&
            oldPosition.mediaItemIndex == newPosition.mediaItemIndex
        playReporter.onJump(oldPosition.positionMs, newPosition.positionMs, sameSong)
    }

    private fun scheduleCrossfade() {
        // crossmix plans its own hand-overs, but not mid-blend: standing down then wiped the new song's effect, so it's asked again once the blend is over
        if (!isCrossfading) crossmixDirector.schedule()
        crossfadeTriggerJob?.cancel()
        crossfadeTriggerJob = null
        // repeat one goes straight round on the same player; crossfaded into itself, the second time round played silent
        if (player.repeatMode == REPEAT_MODE_ONE || !player.hasNextMediaItem()) return
        val currentId = player.currentMediaItem?.mediaId
        val nextIdx = player.nextMediaItemIndex
        val nextId = if (nextIdx != C.INDEX_UNSET) player.getMediaItemAt(nextIdx).mediaId else null
        // If this pair has a custom Mix It transition, CrossmixDirector owns it exclusively
        if (activePlaylistMixItEnabled && currentId != null && nextId != null &&
            activePlaylistTransitions.containsKey(currentId to nextId)
        ) return
        val effectiveFallback = if (activePlaylistMixItEnabled) activePlaylistFallback else com.mochyy.mochymusic.mixit.MixItFallbackMode.APP_DEFAULT
        val effectiveMode = when (effectiveFallback) {
            com.mochyy.mochymusic.mixit.MixItFallbackMode.CROSSMIX -> CrossmixMode.CROSSMIX
            com.mochyy.mochymusic.mixit.MixItFallbackMode.AUTO_CROSSFADE -> CrossmixMode.AUTO_CROSSFADE
            com.mochyy.mochymusic.mixit.MixItFallbackMode.OFF -> CrossmixMode.OFF
            com.mochyy.mochymusic.mixit.MixItFallbackMode.APP_DEFAULT -> crossmixMode
        }
        if (effectiveMode == CrossmixMode.CROSSMIX || effectiveMode == CrossmixMode.OFF) return
        val effectiveDuration = if (effectiveMode == CrossmixMode.AUTO_CROSSFADE) 5_000f else crossfadeDuration
        if (effectiveFallback == com.mochyy.mochymusic.mixit.MixItFallbackMode.APP_DEFAULT && !crossfadeEnabled) return
        if (player.duration == C.TIME_UNSET || player.duration <= effectiveDuration) return
        if (crossfadeGapless && isNextItemGapless()) return

        val duration = player.duration
        val triggerTime = duration - effectiveDuration.toLong()
        val delayMs = triggerTime - player.currentPosition
        if (delayMs <= 0) return

        val targetMediaId = player.currentMediaItem?.mediaId

        crossfadeTriggerJob = scope.launch {
            delay(delayMs)
            if (isActive && player.isPlaying && player.currentMediaItem?.mediaId == targetMediaId && !sleepTimer.pauseWhenSongEnd) {
                startCrossfade(effectiveDuration.toLong())
            }
        }
    }

    private fun isNextItemGapless(): Boolean {
        val current = player.currentMediaItem?.mediaMetadata ?: return false
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return false
        val next = player.getMediaItemAt(nextIndex).mediaMetadata
        return current.albumTitle != null && current.albumTitle == next.albumTitle
    }

    /** the plain fixed-length crossfade (Auto and Manual): two equal-power volume ramps */
    private fun startCrossfade(durationMs: Long = crossfadeDuration.toLong()) {
        if (isCrossfading || crossmixDirector.isTransitioning) return
        val targetIndex = player.nextMediaItemIndex
        if (targetIndex == C.INDEX_UNSET) return
        crossfadeTo(targetIndex, durationMs)
    }

    // "blend skips" can cross over right now: it's on, a song is really playing, and nothing else is mixing or casting; crossmix still gets the song endings
    private fun canBlendSkip(): Boolean =
        skipBlend && !isCrossfading && !crossmixDirector.isTransitioning &&
            castConnectionHandler?.isCasting?.value != true && player.isPlaying

    // the blend lasts as long as the fade's Length slider says, not a fixed second and a half
    private fun blendLengthMs(): Long = transport.lengthMs.toLong().coerceAtLeast(SkipBlendMinMs)

    // "blend skips": the song asked for starts on a second player and the two cross over on the press, through the layered effect when one is picked
    private fun blendSkip(previous: Boolean): Boolean {
        if (!canBlendSkip()) return false
        val target = when {
            // back a few seconds in starts the song over, which stays a plain jump
            previous && (player.currentPosition > BlendRestartAfterMs || !player.hasPreviousMediaItem()) -> return false
            previous -> player.previousMediaItemIndex
            !player.hasNextMediaItem() -> return false
            else -> player.nextMediaItemIndex
        }
        if (target == C.INDEX_UNSET) return false
        crossfadeTriggerJob?.cancel()
        crossfadeTo(target, blendLengthMs(), skipCurve = true)
        return true
    }

    // a song tapped in the queue or swiped back to blends in the same way; it may not be fetched ahead, so the old song plays on until it starts
    private fun blendJump(index: Int): Boolean {
        if (!canBlendSkip() || index == C.INDEX_UNSET || index >= player.mediaItemCount || index == player.currentMediaItemIndex) return false
        crossfadeTriggerJob?.cancel()
        crossfadeTo(index, blendLengthMs(), skipCurve = true)
        return true
    }

    // a song picked from a list: one the queue starts with crosses over at once, the rest of its queue loading in behind it
    private fun blendIntoQueue(queue: Queue): Boolean {
        if (!canBlendSkip()) return false
        crossfadeTriggerJob?.cancel()
        // read before the players swap, so the user's queue comes across in the order it was in
        val manual = upcomingManualItems()
        val first = queue.preloadItem
        if (first != null) {
            crossfadeInto(blendLengthMs(), skipCurve = true) { it.setMediaItems(listOf(first.toMediaItem()) + manual) }
        }
        startQueue(queue, playWhenReady = true, blend = true, manual = manual)
        return true
    }

    // with "blend skips" on, the songs either side get their first seconds fetched ahead, so a skip either way starts at once
    private fun prefetchNeighbours() {
        prefetchJob?.cancel()
        if (!skipBlend || player.mediaItemCount == 0 || !canFetchAhead()) return
        // data saver keeps it to the next one, the extra songs are only worth it on a connection that doesn't count
        val ahead = if (com.mochyy.mochymusic.utils.DataSaver.isActive(this)) 1 else blendAhead
        val upcoming = upcomingIndices(ahead)
        // the next one first, then back, then the rest coming up
        val ids = (upcoming.take(1) + player.previousMediaItemIndex + upcoming.drop(1))
            .filter { it != C.INDEX_UNSET && it < player.mediaItemCount }
            .map { player.getMediaItemAt(it).mediaId }
            .distinct()
        if (ids.isEmpty()) return
        prefetchJob = scope.launch(Dispatchers.IO) {
            // the playing song's own start gets the network first
            delay(PrefetchDelayMs)
            for (id in ids) {
                if (!isActive) break
                if (onThePhone(id)) continue
                runCatching { warmStart(id) }.onFailure { Timber.tag(TAG).d(it, "Couldn't fetch the start of $id ahead") }
            }
        }
    }

    // only songs youtube plays get their start fetched ahead: a source module's stream is found and cached its own way
    private fun canFetchAhead(): Boolean =
        !com.mochyy.mochymusic.utils.OfflineMode.isOn &&
            sourceModules.order.value.firstOrNull { sourceModules.isUsable(it) } == com.mochyy.mochymusic.modules.SourceModules.YouTubeId

    // an imported file, a download or a song on the linked phone: it starts at once with nothing to fetch
    private fun onThePhone(mediaId: String): Boolean =
        mediaId.startsWith("LOCAL_") || isFullyDownloaded(mediaId) || com.mochyy.mochymusic.link.PhoneFiles.has(mediaId) ||
            com.mochyy.mochymusic.link.phone.ComputerFiles.has(mediaId)

    // a picked song's stream found and its first seconds cached; the fetch runs on its own, so a pick that stops waiting still leaves it to the player
    private suspend fun warmPick(mediaId: String) {
        if (!canFetchAhead()) return
        scope.async(Dispatchers.IO) {
            if (!onThePhone(mediaId)) {
                runCatching { warmStart(mediaId) }.onFailure { Timber.tag(TAG).d(it, "Couldn't fetch the start of picked $mediaId") }
            }
        }.await()
    }

    // the next [count] songs in play order, shuffle included; repeat one counts as off here, the way the skip buttons see it
    private fun upcomingIndices(count: Int): List<Int> {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val navigationRepeat = if (player.repeatMode == REPEAT_MODE_ONE) REPEAT_MODE_OFF else player.repeatMode
        val current = player.currentMediaItemIndex
        val found = ArrayList<Int>(count)
        var index = current
        while (found.size < count) {
            index = timeline.getNextWindowIndex(index, navigationRepeat, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET || index == current) break
            found += index
        }
        return found
    }

    // reads a song's first bytes through the player's own data source, which keeps them in the player's cache
    private fun warmStart(mediaId: String) {
        if (playerCache.isCached(mediaId, 0, PrefetchBytes)) return
        val source = createDataSourceFactory().createDataSource()
        try {
            source.open(
                androidx.media3.datasource.DataSpec.Builder()
                    .setUri(mediaId.toUri())
                    .setKey(mediaId)
                    .setLength(PrefetchBytes)
                    .build(),
            )
            val buffer = ByteArray(32 * 1024)
            var total = 0L
            while (total < PrefetchBytes) {
                val read = source.read(buffer, 0, buffer.size)
                if (read == C.RESULT_END_OF_INPUT) break
                total += read
            }
        } finally {
            source.close()
        }
    }

    // starts targetIndex on a second player and crosses the two over in durationMs; the end-of-song crossfade and blended skips both come through here
    private fun crossfadeTo(targetIndex: Int, durationMs: Long, skipCurve: Boolean = false) {
        val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
        crossfadeInto(durationMs, skipCurve) { next ->
            next.setMediaItems(items)
            copyPlayOrder(from = player, to = next)
            next.seekTo(targetIndex, 0L)
        }
    }

    // starts a second player on whatever [load] gives it and crosses the two over in durationMs
    private fun crossfadeInto(durationMs: Long, skipCurve: Boolean, load: (ExoPlayer) -> Unit) {
        // a skip calls off what crossmix had lined up for the old song, its tempo ramp included, before the new one copies the speed
        if (skipCurve) crossmixDirector.onItemChanged()
        val savedRepeatMode = dataStore.get(RepeatModeKey, REPEAT_MODE_OFF)
        val savedShuffleEnabled = dataStore.get(ShuffleModeKey, false)

        secondaryPlayer = createExoPlayer()
        val secPlayer = secondaryPlayer!!
        secPlayer.addListener(secondaryPlayerListener)

        load(secPlayer)
        secPlayer.playbackParameters = player.playbackParameters
        secPlayer.volume = 0f
        secPlayer.repeatMode = savedRepeatMode
        secPlayer.shuffleModeEnabled = savedShuffleEnabled
        // armed before it decodes a thing, so the new song's very first note already comes in through the effect
        val incomingFx = if (skipCurve) armBlend(secPlayer, CrossmixRole.Incoming, durationMs) else null
        secPlayer.prepare()
        secPlayer.playWhenReady = true

        performCrossfadeSwap(durationMs, skipCurve, incomingFx)
    }

    /**
     * Gives a player taking over the same shuffle order as the one handing over, so the queue the
     * user sees carries on as it was. Each crossfade used to reshuffle everything from the new
     * song, which brought songs that had already played back into the queue and changed what
     * "next song" showed after every song.
     */
    private fun copyPlayOrder(from: Player, to: ExoPlayer) {
        val timeline = from.currentTimeline
        if (timeline.isEmpty || timeline.windowCount != to.mediaItemCount) return
        val order = ArrayList<Int>(timeline.windowCount)
        var index = timeline.getFirstWindowIndex(true)
        while (index != C.INDEX_UNSET && order.size < timeline.windowCount) {
            order += index
            index = timeline.getNextWindowIndex(index, REPEAT_MODE_OFF, true)
        }
        if (order.size != timeline.windowCount) return
        to.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), System.currentTimeMillis()))
    }

    private fun performCrossfadeSwap(durationMs: Long, skipCurve: Boolean = false, incomingFx: CrossmixTransitionAudioProcessor? = null) {
        val nextPlayer = secondaryPlayer ?: return
        isCrossfading = true
        updateFinePositionWake()
        val currentPlayer = player

        fadingPlayer = currentPlayer
        player = nextPlayer
        _playerFlow.value = player
        secondaryPlayer = null
        announceEffectSession(nextPlayer.audioSessionId, open = true)

        fadingPlayer?.removeListener(this)
        fadingPlayer?.removeListener(sleepTimer)
        // The old player has the whole queue too. If the new song took a moment to load, the fade
        // waited while the old one finished its song and rolled on into the next one - the same
        // song the new player was starting - so it played twice over itself.
        fadingPlayer?.pauseAtEndOfMediaItems = true

        crossfadePairListener?.let { (p, l) -> runCatching { p.removeListener(l) } }
        val pairListener = object : Player.Listener {
            // only the listener's own pause and play move both songs together: the new song stalling while it loads used to pause the old one too, a cut or a hitch right as the fade began
            private fun follow() {
                val out = fadingPlayer
                if (!isCrossfading || out == null) {
                    nextPlayer.removeListener(this)
                    return
                }
                if (!nextPlayer.playWhenReady) {
                    out.pause()
                    return
                }
                // an old song that has played out stays put
                val finished = out.playbackState == Player.STATE_ENDED ||
                    (out.duration > 0 && out.currentPosition >= out.duration - 250)
                if (!finished && !out.playWhenReady) out.play()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) = follow()

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = follow()
        }
        nextPlayer.addListener(pairListener)
        crossfadePairListener = nextPlayer to pairListener

        nextPlayer.removeListener(secondaryPlayerListener)
        nextPlayer.addListener(this)
        nextPlayer.addListener(sleepTimer)

        sleepTimer.player = player
        // nextPlayer seeked to the new song before this listener attached, so tell the service and scrobbler now
        currentMediaMetadata.value = player.currentMetadata
        onMediaItemTransition(player.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)

        try {
            (mediaSession as MediaSession).player = wrapSessionPlayer(player)
        } catch (e: Exception) {
            timber.log.Timber.e(e, "Failed to swap player in MediaSession")
            // release builds drop timber, and a failed swap leaves the notification on the old song while the new one plays
            com.mochyy.mochymusic.utils.PlaybackLogManager.log(com.mochyy.mochymusic.utils.PlaybackLogLevel.ERROR, "Notification didn't move to the crossfaded song", e.toString())
        }

        crossfadeJob = scope.launch {
            // however it ends (finished, the new song never started, or called off) the old player goes and the flag comes down:
            // left up, Crossmix said "a plain crossfade is running" with nothing fading and never mixed again
            try {
                rampCrossfade(durationMs, skipCurve, incomingFx)
            } finally {
                runCatching {
                    fadingPlayer?.volume = 0f
                    player.volume = targetVolume()
                }
                runCatching { cleanupCrossfade() }
                // cleanup can stop partway on a player that's already gone; the flag still comes down
                isCrossfading = false
                // crossmix sat out the blend, so it plans the new song's ending now
                runCatching { scheduleCrossfade() }
            }
        }
    }

    // the two volume ramps of a crossfade, stepped every frame by the time the new song has really played; [incomingFx] is the new song's layered effect, armed before it started
    private suspend fun rampCrossfade(durationMs: Long, skipCurve: Boolean, incomingFx: CrossmixTransitionAudioProcessor?) {
        val startVolume = runCatching { fadingPlayer?.volume ?: 1f }.getOrDefault(1f)
        // the old song carries on as it was until the new one is really heard, so a slow start never leaves a gap;
        // a new song that never starts (a dead link, paused before its first sound) only gets so long
        val started = withTimeoutOrNull(CrossfadeStartWaitMs) {
            while (currentCoroutineContext().isActive && !player.isPlaying) delay(CrossfadeFrameMs)
            true
        }
        // still silent after the wait: the ramp below would sit at zero heard time forever, so the cleanup takes over now
        if (started == null) return
        // the new song in a format the renderer can't mix plays by untouched, so its volume brings it in instead
        val inFx = incomingFx?.takeIf { it.canRender && !it.idle }
        if (inFx == null) incomingFx?.clear()
        // the old song's effect starts the moment the new one is heard, so both sides move on one clock for the whole length
        val outFx = fadingPlayer?.takeIf { skipCurve }?.let { armBlend(it, CrossmixRole.Outgoing, durationMs) }
        // stepped every frame by the time actually played: twenty fixed steps were heard as the volume jumping.
        // Timed by the new song's own position, which is what's really coming out of the speaker: the wall
        // clock started as soon as isPlaying flipped, while the audio track was still filling, so the new
        // song came in further up the ramp than the timer said
        var heardMs = 0L
        var lastClock = android.os.SystemClock.elapsedRealtime()
        var lastPosition = player.currentPosition
        while (currentCoroutineContext().isActive && heardMs < durationMs) {
            delay(CrossfadeFrameMs)
            val now = android.os.SystemClock.elapsedRealtime()
            val position = player.currentPosition
            val wallMs = now - lastClock
            val movedMs = position - lastPosition
            val speed = player.playbackParameters.speed.takeIf { it > 0f } ?: 1f
            heardMs += when {
                // the ordinary case: as far as the song really got, at the speed it plays at
                movedMs in 0..(wallMs * 4 + 250) -> (movedMs / speed).toLong()
                // a seek or another song picked mid-fade: the clock carries it on; a pause holds both songs where they are
                player.isPlaying -> wallMs
                else -> 0L
            }
            lastClock = now
            lastPosition = position
            val progress = (heardMs.toFloat() / durationMs).coerceIn(0f, 1f)
            val angle = progress * Math.PI / 2.0
            // a skip's own effect does the fading on its side; without one a skip eases on equal-gain s-curves, the end-of-song crossfade on equal-power ramps
            val inGain = when {
                inFx != null -> 1.0
                skipCurve -> kotlin.math.sin(angle).let { it * it }
                else -> kotlin.math.sin(angle)
            }
            val outGain = when {
                // held so the effect is heard, then the volume takes its last echoes away
                outFx != null -> tailFade(progress).toDouble()
                skipCurve -> kotlin.math.cos(angle).let { it * it }
                else -> kotlin.math.cos(angle)
            }
            try {
                // the new song fades up to the volume it should be at now: started from the old
                // one's, a fade begun while muted or ducked ended at 0 or a fifth, and stayed
                player.volume = targetVolume() * inGain.toFloat()
                fadingPlayer?.volume = startVolume * outGain.toFloat()
            } catch (e: Exception) {
                break
            }
        }
        // the new song steps out of its effect once the blend is over
        inFx?.finish()
    }

    // one side of a blended skip's layered effect; null with no effect picked or a renderer that can't mix this song
    private fun armBlend(player: ExoPlayer, role: CrossmixRole, durationMs: Long): CrossmixTransitionAudioProcessor? {
        val processor = playerCrossmixProcessors[player] ?: return null
        // the old song's renderer is set up already; the new one's only once it starts, so all it can say yet is a format it turned down
        val ready = if (role == CrossmixRole.Outgoing) processor.canRender else !processor.unsupported
        if (!ready) return null
        val calibrationNanos = if (player.isPlaying) System.nanoTime() else 0L
        val script = transport.blendScript(player, role, durationMs.toFloat(), calibrationNanos) ?: return null
        processor.arm(script)
        return processor
    }

    private fun cleanupCrossfade() {
        crossfadePairListener?.let { (p, l) -> runCatching { p.removeListener(l) } }
        crossfadePairListener = null
        fadingPlayer?.let { runCatching { announceEffectSession(it.audioSessionId, open = false) } }
        fadingPlayer?.stop()
        fadingPlayer?.clearMediaItems()
        fadingPlayer?.release()
        fadingPlayer?.let(playerCrossmixProcessors::remove)
        fadingPlayer?.let(playerSilenceProcessors::remove)
        fadingPlayer?.let(playerReplayGain::remove)
        fadingPlayer?.let(playerTrackLevels::remove)
        fadingPlayer?.let(playerSpectra::remove)
        fadingPlayer?.let(playerInspectors::remove)
        fadingPlayer?.let(::unregisterEqualizer)
        fadingPlayer = null
        fadingLoudnessEnhancer?.runCatching { release() }
        fadingLoudnessEnhancer = null
        isCrossfading = false
        updateFinePositionWake()
        sleepTimer.notifySongTransition()
        prefetchNeighbours()
    }

    private fun unregisterEqualizer(player: Player) {
        playerEqProcessors.remove(player)?.let { equalizerService.removeAudioProcessor(it) }
    }

    /**
     * The decoder's format for [mediaId]. A module's own codec name stands (it knows its encode
     * better than the container says: HE-AAC reads as plain AAC there); otherwise the decoder's
     * format is the whole story, YouTube's record filling in what it leaves out.
     */
    private fun recordDecodedFormat(mediaId: String, format: androidx.media3.common.Format) {
        val codec = StreamFacts.codecOf(format.sampleMimeType, format.codecs)
        val sampleRate = format.sampleRate.takeIf { it > 0 }
        streamFacts.update { all ->
            val old = all[mediaId]
            val merged = if (old?.fromModule == true) {
                old.copy(codec = old.codec ?: codec, sampleRate = sampleRate ?: old.sampleRate)
            } else StreamFacts(codec = codec, sampleRate = sampleRate)
            // HE-AAC's container can give its core's rate; the decoder plays it at twice that
            val facts = if (merged.codec == "HE-AAC" && (merged.sampleRate ?: 0) in 1..24_000) {
                merged.copy(sampleRate = merged.sampleRate!! * 2)
            } else merged
            if (facts == old) all else all + (mediaId to facts)
        }
    }

    /** [mediaId] goes to YouTube: whatever a module said about it last time no longer holds */
    private fun forgetModuleFacts(mediaId: String) {
        streamFacts.update { all -> if (all[mediaId]?.fromModule == true) all - mediaId else all }
    }

    /**
     * Where [mediaId] plays from: the first provider in the order (Settings → Audio Quality) that
     * is switched on, hasn't already failed on this song, and has it. Null hands it to YouTube.
     * With every provider spent, it throws, so the song is skipped rather than retried forever.
     */
    /**
     * The providers that failed on [mediaId] lately. They're forgotten after [FailedSourceMemoryMs]:
     * remembered for good, one slow answer from Monochrome sent the song to YouTube every time
     * after, until the app was closed.
     */
    private fun recentFailures(mediaId: String): Set<String> {
        val at = failedSourcesAt[mediaId]
        if (at != null && System.currentTimeMillis() - at > FailedSourceMemoryMs) {
            failedSources.remove(mediaId)
            failedSourcesAt.remove(mediaId)
        }
        return failedSources[mediaId].orEmpty()
    }

    /**
     * The song's own file, or its download, when it has one - so it never goes looking for a copy
     * online. Every song used to be routed through the source modules, which find songs by title
     * and artist: with a module ahead of YouTube in the order, an imported file or a downloaded
     * song played that module's online stream instead, and otherwise it was announced as playing
     * from YouTube Music.
     */
    private suspend fun deviceStream(mediaItem: androidx.media3.common.MediaItem): com.mochyy.mochymusic.playback.custom.CustomStreamResult? {
        val mediaId = mediaItem.mediaId
        val uri = mediaItem.localConfiguration?.uri
        val file = when {
            uri?.scheme == "content" || uri?.scheme == "file" -> uri.toString()
            // an imported file queued from somewhere that only had its id - a search result, a
            // pinned tile, a radio - would otherwise be looked up on YouTube by that id
            mediaId.startsWith("LOCAL_") -> database.song(mediaId).first()?.song?.localUri
            else -> null
        }
        if (file != null) {
            forgetModuleFacts(mediaId)
            notePlayingFrom(mediaId, PlayingFrom(PlayingFrom.Device, "This device"))
            // announced as "Playing from this device"
            return com.mochyy.mochymusic.playback.custom.CustomStreamResult(streamUrl = file, source = "this device")
        }
        if (isFullyDownloaded(mediaId)) {
            forgetModuleFacts(mediaId)
            notePlayingFrom(mediaId, PlayingFrom(PlayingFrom.Downloads, "Your downloads"))
            // the same item: the data source finds the download under its media id
            return com.mochyy.mochymusic.playback.custom.CustomStreamResult(
                streamUrl = uri?.toString() ?: mediaId,
                source = "your downloads",
            )
        }
        // on a tv, the linked phone's downloads and song files stream from the phone over the wi-fi
        com.mochyy.mochymusic.link.PhoneFiles.streamUrl(mediaId)?.let { url ->
            forgetModuleFacts(mediaId)
            notePlayingFrom(mediaId, PlayingFrom(PlayingFrom.Device, "Your phone"))
            return com.mochyy.mochymusic.playback.custom.CustomStreamResult(
                streamUrl = url,
                source = "your phone",
                cacheKey = com.mochyy.mochymusic.link.PhoneFiles.cacheKeyOf(mediaId),
            )
        }
        // a song a paired computer shares streams from the computer over the wi-fi
        com.mochyy.mochymusic.link.phone.ComputerFiles.streamUrl(mediaId)?.let { url ->
            forgetModuleFacts(mediaId)
            notePlayingFrom(mediaId, PlayingFrom(PlayingFrom.Device, "Your computer"))
            return com.mochyy.mochymusic.playback.custom.CustomStreamResult(
                streamUrl = url,
                source = "your computer",
                cacheKey = com.mochyy.mochymusic.link.phone.ComputerFiles.cacheKeyOf(mediaId),
            )
        }
        return null
    }

    private suspend fun routeStream(mediaId: String): com.mochyy.mochymusic.playback.custom.CustomStreamResult? {
        // offline: no provider is asked; the song plays if it's cached, and is skipped if not.
        // An imported file is never looked for online, even one whose file has gone missing.
        if (com.mochyy.mochymusic.utils.OfflineMode.isOn || mediaId.startsWith("LOCAL_")) return null
        forcedRoutes[mediaId]?.let { forced ->
            if (forced.providerId == com.mochyy.mochymusic.modules.SourceModules.YouTubeId) return youTubeRoute(mediaId)
            forcedModuleStream(mediaId, forced)?.let { return it }
            // the picked provider doesn't have it any more: the usual order takes over
            forcedRoutes.remove(mediaId)
        }
        val skip = recentFailures(mediaId)
        // a fresh lookup: a notice from one that never got to play no longer holds
        if (skip.isEmpty()) decoderNotices.remove(mediaId)
        // songs that only YouTube has (and the common case of YouTube first) need no lookup
        val first = sourceModules.order.value.firstOrNull { it !in skip && sourceModules.isUsable(it) }
        if (first == com.mochyy.mochymusic.modules.SourceModules.YouTubeId) return youTubeRoute(mediaId)
        val track = trackQueryOf(mediaId)
        val route = sourceModules.route(track, skip) { id, passed ->
            if (!decoderNotices.containsKey(mediaId)) noteMissingDecoder(mediaId, passed.codec?.uppercase(), passed.sampleRateHz, from = id)
        }
        return when (route) {
            is com.mochyy.mochymusic.modules.SourceModules.Route.Module -> moduleStream(mediaId, route.module, route.stream)
            com.mochyy.mochymusic.modules.SourceModules.Route.YouTube -> youTubeRoute(mediaId)
            com.mochyy.mochymusic.modules.SourceModules.Route.Exhausted -> {
                val youTube = com.mochyy.mochymusic.modules.SourceModules.YouTubeId
                when {
                    // YouTube is in the order after providers that don't have it: it plays there
                    youTube !in skip && sourceModules.isUsable(youTube) -> youTubeRoute(mediaId)
                    // the user turned YouTube off to hear only their other providers
                    !sourceModules.isEnabled(youTube) ->
                        throw com.mochyy.mochymusic.playback.custom.NoProviderException("none of your providers have it, and YouTube Music is off")
                    else -> throw com.mochyy.mochymusic.playback.custom.NoProviderException("every provider failed on it")
                }
            }
        }
    }

    /** null hands the song to YouTube, which is all YouTube needs */
    private fun youTubeRoute(mediaId: String): com.mochyy.mochymusic.playback.custom.CustomStreamResult? {
        val youTube = com.mochyy.mochymusic.modules.SourceModules.YouTubeId
        resolvedSourceIds[mediaId] = youTube
        forgetModuleFacts(mediaId)
        notePlayingFrom(mediaId, PlayingFrom(youTube, "YouTube Music"))
        return null
    }

    private fun moduleStream(
        mediaId: String,
        module: com.mochyy.mochymusic.module.SourceModule,
        stream: com.mochyy.mochymusic.module.SourceStream,
    ): com.mochyy.mochymusic.playback.custom.CustomStreamResult {
        resolvedSourceIds[mediaId] = module.info.id
        // the youtube path saves the song, a module has to as well or its plays never reach history
        scope.launch(Dispatchers.IO) { recoverSong(mediaId) }
        val cacheKey = "$ModuleCacheKeyPrefix${module.info.id}|$mediaId"
        moduleStreamHeaders[cacheKey] = stream.headers
        streamFacts.update { it + (mediaId to StreamFacts(codec = stream.codec, fromModule = true)) }
        notePlayingFrom(mediaId, PlayingFrom(module.info.id, module.info.name, stream.qualityLabel, stream.matched.id))
        Timber.tag("StreamFetch").i("$mediaId plays from ${module.info.name}: ${stream.matched.title} · ${stream.qualityLabel}")
        return com.mochyy.mochymusic.playback.custom.CustomStreamResult(
            streamUrl = stream.url,
            isHls = stream.format == com.mochyy.mochymusic.module.StreamFormat.Hls,
            isDash = stream.format == com.mochyy.mochymusic.module.StreamFormat.Dash,
            source = "${module.info.name} · ${stream.qualityLabel}",
            widevineLicense = (stream.drm as? com.mochyy.mochymusic.module.StreamDrm.Widevine)?.license,
            cacheKey = cacheKey,
        )
    }

    private fun notePlayingFrom(mediaId: String, from: PlayingFrom) {
        _playingFrom.update { if (it[mediaId] == from) it else it + (mediaId to from) }
    }

    /** the song as a module looks for it: its saved row, or the queue's own copy for a song played straight from search that isn't saved yet */
    private suspend fun trackQueryOf(mediaId: String): com.mochyy.mochymusic.module.TrackQuery? {
        database.song(mediaId).first()?.let {
            return com.mochyy.mochymusic.module.TrackQuery(
                title = it.song.title,
                artists = it.artists.map { a -> a.name },
                album = it.song.albumName ?: it.album?.title,
                durationMs = it.song.duration.takeIf { d -> d > 0 }?.times(1000L),
                videoId = com.mochyy.mochymusic.utils.youtubeIdOrNull(mediaId),
            )
        }
        // only the youtube path saves a new song, so without this every module was passed over for it
        val queued = withContext(Dispatchers.Main) { player.findNextMediaItemById(mediaId)?.metadata } ?: return null
        return com.mochyy.mochymusic.module.TrackQuery(
            title = queued.title,
            artists = queued.artists.map { it.name },
            album = queued.album?.title,
            durationMs = queued.duration.takeIf { it > 0 }?.times(1000L),
            videoId = com.mochyy.mochymusic.utils.youtubeIdOrNull(mediaId),
        )
    }

    private suspend fun resolveWith(module: com.mochyy.mochymusic.module.SourceModule, mediaId: String): com.mochyy.mochymusic.module.SourceStream? {
        val track = trackQueryOf(mediaId) ?: return null
        val result = module.resolve(track, sourceModules.picks(module.info.id))
        return (result as? com.mochyy.mochymusic.module.ResolveResult.Found)?.stream
            ?.let { com.mochyy.mochymusic.modules.security.ModuleUrlGuard.sanitizeStream(it, sourceModules.reachOf(module.info.id)) }
            ?.takeIf { com.mochyy.mochymusic.modules.DeviceDecoders.canPlay(it) }
    }

    // the stream the switch already found is used once; a later replay asks the provider again
    private suspend fun forcedModuleStream(mediaId: String, forced: ForcedRoute): com.mochyy.mochymusic.playback.custom.CustomStreamResult? {
        val module = sourceModules.module(forced.providerId) ?: return null
        val stream = forced.freshStream?.also { forced.freshStream = null }
            ?: runCatching { resolveWith(module, mediaId) }.getOrNull()
            ?: return null
        return moduleStream(mediaId, module, stream)
    }

    private inner class ProviderSwitchHost : ProviderSwitch.Host {
        override fun currentMediaId(): String? = player.currentMediaItem?.mediaId?.takeIf { !it.startsWith("LOCAL_") }

        override fun holdPlayback(): Boolean {
            val wasPlaying = player.playWhenReady
            player.pause()
            return wasPlaying
        }

        override fun resumePlayback() = player.play()

        override suspend fun resolve(providerId: String, mediaId: String): ForcedRoute? = withContext(Dispatchers.IO) {
            if (providerId == com.mochyy.mochymusic.modules.SourceModules.YouTubeId) {
                YTPlayerUtils.playerResponseForPlayback(mediaId, null, audioQuality, connectivityManager).getOrNull()
                    ?: return@withContext null
                return@withContext ForcedRoute(providerId, null)
            }
            val module = sourceModules.module(providerId) ?: return@withContext null
            resolveWith(module, mediaId)?.let { ForcedRoute(providerId, it) }
        }

        override fun switchTo(mediaId: String, route: ForcedRoute, play: Boolean) {
            forcedRoutes[mediaId] = route
            failedSources.remove(mediaId)
            failedSourcesAt.remove(mediaId)
            val index = player.currentMediaItemIndex
            val position = player.currentPosition
            // stopping releases the song's source; preparing again fetches it, now from the picked provider
            player.stop()
            player.prepare()
            player.seekTo(index, position)
            player.playWhenReady = play
        }
    }

    /**
     * The next song in play order (shuffle and repeat-all included) that plays without a
     * connection, or [C.INDEX_UNSET] when none does.
     */
    private fun nextOfflineIndex(): Int {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return C.INDEX_UNSET
        // repeat-one would only ever give back the song that just failed
        val repeatMode = if (player.repeatMode == REPEAT_MODE_ONE) REPEAT_MODE_OFF else player.repeatMode
        var index = player.currentMediaItemIndex
        repeat(timeline.windowCount) {
            index = timeline.getNextWindowIndex(index, repeatMode, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET || index == player.currentMediaItemIndex) return C.INDEX_UNSET
            if (playsOffline(player.getMediaItemAt(index))) return index
        }
        return C.INDEX_UNSET
    }

    // starts the song at [index] from the top, and plays it unless a cast is doing the playing
    private fun playOfflineSong(index: Int) {
        player.seekTo(index, C.TIME_UNSET)
        player.prepare()
        if (castConnectionHandler?.isCasting?.value != true) player.play()
    }

    /** An imported file, a download, or a song the player has cached whole. */
    private fun playsOffline(item: androidx.media3.common.MediaItem): Boolean {
        val scheme = item.localConfiguration?.uri?.scheme
        return scheme == "content" || scheme == "file" || item.mediaId.startsWith("LOCAL_") ||
            isFullyDownloaded(item.mediaId) || isFullyCached(item.mediaId)
    }

    /** every byte of the song is in the player's own cache, from having played it */
    private fun isFullyCached(mediaId: String): Boolean = runCatching {
        val length = androidx.media3.datasource.cache.ContentMetadata.getContentLength(
            playerCache.getContentMetadata(mediaId)
        )
        length > 0 && playerCache.isCached(mediaId, 0, length)
    }.getOrDefault(false)

    /** every byte of the song is in the download cache */
    private fun isFullyDownloaded(mediaId: String): Boolean = runCatching {
        val length = androidx.media3.datasource.cache.ContentMetadata.getContentLength(
            downloadCache.getContentMetadata(mediaId)
        )
        length > 0 && downloadCache.isCached(mediaId, 0, length)
    }.getOrDefault(false)

    // what the pause, play and skip fades need from the service
    private inner class TransportHost : TransportTransitions.Host {
        override val player: ExoPlayer get() = this@MusicService.player

        override fun processorFor(player: ExoPlayer): CrossmixTransitionAudioProcessor? = playerCrossmixProcessors[player]

        override fun targetVolume(): Float = this@MusicService.targetVolume()

        // not while casting or mid-crossmix, which drive the volume themselves, nor into an untouched dac, where a pause played on at full volume through the fade (issue 191)
        override fun canFade(): Boolean =
            castConnectionHandler?.isCasting?.value != true && !crossmixDirector.isTransitioning && fadingPlayer == null &&
                audioPass.status.value !is AudioPass.Status.Playing

        override fun beatMsFor(mediaId: String?): Double? =
            mediaId?.let { crossmixAnalysisRepository.cached(it)?.bpm }?.takeIf { it in 40f..240f }?.let { 60_000.0 / it }

        override fun blendSkip(previous: Boolean): Boolean = this@MusicService.blendSkip(previous)

        override fun blendJump(index: Int): Boolean = this@MusicService.blendJump(index)

        override fun blendsSkips(): Boolean = canBlendSkip()

        override suspend fun getReady(mediaId: String) = warmPick(mediaId)
    }

    /** what the Crossmix director needs from the service: players, the session, the queue */
    private inner class CrossmixHost : CrossmixDirector.Host {
        override val currentPlayer: ExoPlayer get() = player

        override fun processorFor(player: Player): CrossmixTransitionAudioProcessor? = playerCrossmixProcessors[player]

        override fun createIncoming(index: Int, positionMs: Long, parameters: PlaybackParameters): ExoPlayer {
            val incoming = createExoPlayer(publish = false)
            // Custom Mix It and Crossmix transitions must always receive PCM through the audio processor
            incoming.setOffloadEnabled(false)
            val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
            incoming.setMediaItems(items, index, positionMs)
            copyPlayOrder(from = player, to = incoming)
            incoming.repeatMode = player.repeatMode
            incoming.shuffleModeEnabled = player.shuffleModeEnabled
            // the tempo is set before anything plays: changing it later drains and resets the
            // audio chain, which would cut into the transition
            incoming.playbackParameters = parameters
            incoming.volume = if (isMuted.value) 0f else playerVolume.value
            updateTrackLevel(incoming)
            incoming.playWhenReady = false
            // not prepared here: the director arms its renderer first, so not even the audio it
            // buffers while paused gets through untouched
            return incoming
        }

        override fun promote(incoming: ExoPlayer, outgoing: ExoPlayer) {
            fadingPlayer = outgoing
            player = incoming
            _playerFlow.value = incoming
            // set when it was made, seconds ago: a mute, an unmute or a slider move since then
            // never reached it, and the song carried on at the old volume (0, if it was muted)
            incoming.volume = targetVolume()
            announceEffectSession(incoming.audioSessionId, open = true)

            outgoing.removeListener(this@MusicService)
            outgoing.removeListener(sleepTimer)
            // the outgoing player must never roll on into the next song itself
            outgoing.pauseAtEndOfMediaItems = true

            incoming.addListener(this@MusicService)
            incoming.addListener(sleepTimer)
            sleepTimer.player = incoming
            crossmixPairListener?.let { (p, l) -> runCatching { p.removeListener(l) } }
            val pairedOutgoing = outgoing
            val pairListener = object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!crossmixDirector.isTransitioning || fadingPlayer !== pairedOutgoing) {
                        incoming.removeListener(this)
                        return
                    }
                    // pause and resume both sides together; an outgoing side that has played out stays put
                    if (isPlaying) {
                        val finished = pairedOutgoing.playbackState == Player.STATE_ENDED ||
                            (pairedOutgoing.duration > 0 && pairedOutgoing.currentPosition >= pairedOutgoing.duration - 250)
                        if (!finished) pairedOutgoing.play()
                    } else {
                        pairedOutgoing.pause()
                    }
                }
            }
            incoming.addListener(pairListener)
            crossmixPairListener = incoming to pairListener

            try {
                (mediaSession as MediaSession).player = wrapSessionPlayer(incoming)
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Failed to swap player in MediaSession")
                // release builds drop timber, and a failed swap leaves the notification on the old song while the new one plays
                com.mochyy.mochymusic.utils.PlaybackLogManager.log(com.mochyy.mochymusic.utils.PlaybackLogLevel.ERROR, "Notification didn't move to the mixed-in song", e.toString())
            }

            // the hooks a song change runs (loudness, scrobbling, queue top-up, saving the queue)
            // for the song now playing, which this player reached by a seek before it was ours
            currentMediaMetadata.value = incoming.currentMetadata
            promotingCrossmix = true
            try {
                onMediaItemTransition(incoming.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
            } finally {
                promotingCrossmix = false
            }
        }

        override fun release(outgoing: ExoPlayer) {
            crossmixPairListener?.let { (p, l) -> runCatching { p.removeListener(l) } }
            crossmixPairListener = null
            runCatching { announceEffectSession(outgoing.audioSessionId, open = false) }
            runCatching {
                outgoing.stop()
                outgoing.clearMediaItems()
                outgoing.release()
            }
            playerCrossmixProcessors.remove(outgoing)
            playerSilenceProcessors.remove(outgoing)
            playerReplayGain.remove(outgoing)
            playerTrackLevels.remove(outgoing)
            playerSpectra.remove(outgoing)
            playerInspectors.remove(outgoing)
            unregisterEqualizer(outgoing)
            if (fadingPlayer === outgoing) fadingPlayer = null
            fadingLoudnessEnhancer?.runCatching { release() }
            fadingLoudnessEnhancer = null
            updateFinePositionWake()
            sleepTimer.notifySongTransition()
        }

        override fun discard(incoming: ExoPlayer) {
            runCatching {
                incoming.stop()
                incoming.release()
            }
            playerCrossmixProcessors.remove(incoming)
            playerSilenceProcessors.remove(incoming)
            playerReplayGain.remove(incoming)
            playerTrackLevels.remove(incoming)
            playerSpectra.remove(incoming)
            playerInspectors.remove(incoming)
            unregisterEqualizer(incoming)
            updateFinePositionWake()
        }

        override fun customTransition(outMediaId: String, inMediaId: String): com.mochyy.mochymusic.db.entities.PlaylistTransition? {
            if (!activePlaylistMixItEnabled) return null
            return activePlaylistTransitions[outMediaId to inMediaId]
        }

        override fun crossmixBlocker(hasCustomTransition: Boolean): String? {
            when {
                isCrossfading -> return "A plain crossfade is running"
                player.repeatMode == REPEAT_MODE_ONE -> return "Repeat one plays the song straight round"
                castConnectionHandler?.isCasting?.value == true -> return "Casting: Crossmix waits until you're back"
                sleepTimer.pauseWhenSongEnd -> return "The sleep timer stops after this song"
            }
            if (hasCustomTransition) return null
            if (activePlaylistMixItEnabled && activePlaylistFallback != com.mochyy.mochymusic.mixit.MixItFallbackMode.APP_DEFAULT) {
                return when (activePlaylistFallback) {
                    com.mochyy.mochymusic.mixit.MixItFallbackMode.CROSSMIX -> null
                    com.mochyy.mochymusic.mixit.MixItFallbackMode.AUTO_CROSSFADE -> "Unconfigured pairs use Auto Crossfade"
                    com.mochyy.mochymusic.mixit.MixItFallbackMode.OFF -> "Unconfigured pairs have no transition"
                    com.mochyy.mochymusic.mixit.MixItFallbackMode.APP_DEFAULT -> null
                }
            }
            return when {
                !crossfadeEnabled -> "Crossfade is off"
                crossmixMode != CrossmixMode.CROSSMIX -> "Crossfade is set to ${crossmixMode.name.lowercase()}, not Crossmix"
                else -> null
            }
        }

        // with gapless albums on, songs from one album are checked for running into each other;
        // the director only plays them straight through when their audio really does
        override fun albumOf(index: Int): String? {
            if (!crossfadeGapless || index !in 0 until player.mediaItemCount) return null
            return player.getMediaItemAt(index).mediaMetadata.albumTitle?.toString()?.takeIf { it.isNotBlank() }
        }

        override fun onStatus(status: String) {
            crossmixStatus.tryEmit(status)
        }

        override fun nextIndex(): Int =
            if (player.repeatMode == REPEAT_MODE_ONE) player.currentMediaItemIndex else player.nextMediaItemIndex

        override fun nextIndexAfter(index: Int): Int {
            if (player.repeatMode == REPEAT_MODE_ONE) return index
            val timeline = player.currentTimeline
            if (timeline.isEmpty || index !in 0 until timeline.windowCount) return C.INDEX_UNSET
            return timeline.getNextWindowIndex(index, player.repeatMode, player.shuffleModeEnabled)
        }

        // the next song's lyrics usually aren't fetched yet: fetch them now (and keep them, as the
        // player would on opening it), since synced lines say exactly where its voice comes in
        override suspend fun lyrics(item: MediaItem): String? = withContext(Dispatchers.IO) {
            val stored = runCatching { database.lyrics(item.mediaId).first()?.lyrics }.getOrNull()
            if (stored != null) return@withContext stored.takeUnless { it == LyricsEntity.LYRICS_NOT_FOUND }
            val metadata = item.metadata ?: return@withContext null
            val found = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                runCatching { lyricsHelper.getLyrics(metadata) }.getOrNull()
            } ?: return@withContext null
            if (found.provider == com.mochyy.mochymusic.lyrics.LyricsHelper.NoConnectionProvider) return@withContext null
            runCatching {
                database.query { upsert(LyricsEntity(id = metadata.id, lyrics = found.lyrics, provider = found.provider)) }
            }
            found.lyrics.takeUnless { it == LyricsEntity.LYRICS_NOT_FOUND }
        }

        override fun baseParameters(): PlaybackParameters = player.playbackParameters

        override fun onMixingChanged(mixing: Boolean) {
            crossmixMixing.value = mixing
            updateFinePositionWake()
        }

        override fun settings(): CrossmixSettings = crossmixSettings

        override fun learnedStartLatencyMs(): Double? = dataStore[CrossmixStartLatencyKey]?.toDouble()

        override fun onStartLatencyLearned(ms: Double) {
            scope.launch { dataStore.edit { it[CrossmixStartLatencyKey] = ms.toFloat() } }
        }
    }

    /** Host for live dual-player previews inside the Mix It Transition Editor. */
    private inner class MixItPreviewHost : MixItPreviewController.Host {
        override fun createPreviewPlayer(): ExoPlayer = createExoPlayer(publish = false).apply {
            setOffloadEnabled(false)
            pauseAtEndOfMediaItems = true
        }

        override fun processorFor(player: Player): CrossmixTransitionAudioProcessor? = playerCrossmixProcessors[player]

        override fun releasePreviewPlayer(player: ExoPlayer) {
            runCatching {
                player.stop()
                player.clearMediaItems()
                player.release()
            }
            playerCrossmixProcessors.remove(player)
            playerSilenceProcessors.remove(player)
            playerReplayGain.remove(player)
            playerTrackLevels.remove(player)
            playerSpectra.remove(player)
            playerInspectors.remove(player)
            unregisterEqualizer(player)
        }

        override fun pauseMainPlayback() {
            if (player.isPlaying || player.playWhenReady) {
                player.pause()
            }
        }

        override fun targetVolume(): Float = this@MusicService.targetVolume()

        override fun learnedStartLatencyMs(): Double = dataStore[CrossmixStartLatencyKey]?.toDouble() ?: 70.0

        override fun onPreviewActiveChanged(active: Boolean) {
            mixItPreviewActiveFlow.value = active
        }
    }

    companion object {
        const val ROOT = "root"
        const val SONG = "song"
        const val ARTIST = "artist"
        const val ALBUM = "album"
        const val PLAYLIST = "playlist"
        const val YOUTUBE_PLAYLIST = "youtube_playlist"
        const val SEARCH = "search"
        const val SHUFFLE_ACTION = "__shuffle__"

        const val CHANNEL_ID = "music_channel_01"
        const val ERROR_CHANNEL_ID = "playback_errors_01"
        const val ERROR_NOTIFICATION_ID = 889
        const val NOTIFICATION_ID = 888
        const val ERROR_CODE_NO_STREAM = 1000001
        const val CHUNK_LENGTH = 512 * 1024L

        /**
         * Starts the cache key of a stream a source module resolved: "module|<module id>|<media id>".
         * Its own key keeps it apart from the song's YouTube stream, which is cached under the bare
         * media id - see the data source factory.
         */
        const val ModuleCacheKeyPrefix = "module|"

        // a blended skip crosses the two songs over in the fade's Length; never shorter than this, or it's a click
        const val SkipBlendMinMs = 300L
        // back after this far into a song starts it over, like the previous button always did
        const val BlendRestartAfterMs = 3_000L
        const val CrossfadeFrameMs = 16L
        // how long a crossfade waits for the new song to be heard before it lets go and the new song plays on its own
        const val CrossfadeStartWaitMs = 12_000L
        // about the first 20 to 30 seconds of a song, enough for a skip to start straight from the cache
        const val PrefetchBytes = 512L * 1024L
        const val PrefetchDelayMs = 4_000L

        /** how long a provider that failed on a song is passed over for it (Force playback) */
        const val FailedSourceMemoryMs = 10L * 60 * 1000
        const val PERSISTENT_QUEUE_FILE = "persistent_queue.data"
        const val PERSISTENT_AUTOMIX_FILE = "persistent_automix.data"
        const val PERSISTENT_MANUAL_QUEUE_FILE = "persistent_manual_queue.data"
        const val PERSISTENT_PLAYLIST_ID_FILE = "persistent_playlist_id.txt"
        const val PERSISTENT_PLAYER_STATE_FILE = "persistent_player_state.data"
        const val MAX_CONSECUTIVE_ERR = 5
        // Keep at least this many songs queued after the current one.
        private const val QUEUE_RUNWAY_SIZE = 5
        private const val MAX_RUNWAY_ATTEMPTS = 3
        private const val AUTOPLAY_PREVIEW_RETRY_MS = 60_000L
        private const val MAX_RUNWAY_RETRIES = 5
        private const val RUNWAY_RETRY_BASE_MS = 5_000L
        const val MAX_RETRY_COUNT = 10

        private const val MAX_GAIN_MB = 300
        private const val MIN_GAIN_MB = -1500

        private const val TAG = "MusicService"

        @Volatile
        var isRunning = false
            private set
    }
}

/** How often a placed home screen widget's progress is redrawn while playing. */
private const val WidgetProgressIntervalMs = 1_000L

// what the lyric lines carry while no lyric widget is placed
private val NoLyricCue = WidgetLyricTracker.Cue("", "")

// a timed save skips a place in the song that moved less than this; coming back a second or two early doesn't matter
private const val PositionSaveStepMs = 2_000L

// the passthrough switch, its mode and whether anything shapes the sound, compared as one so audio pass hears each change once
private data class PassSettings(
    val enabled: Boolean,
    val mode: AudioPassMode,
    val blocked: Boolean,
    val fixedVolume: Boolean,
    val driver: com.mochyy.mochymusic.playback.audio.pass.UsbDriver,
)

// reads a restore point from an older version even if fields were added since
private val passJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
