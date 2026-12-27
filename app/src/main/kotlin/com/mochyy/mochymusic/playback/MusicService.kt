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
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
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
import com.mochyy.mochymusic.constants.FastStartUpgradeKey
import com.mochyy.mochymusic.constants.ProviderWaitKey
import com.mochyy.mochymusic.constants.ProviderWaitDefaultSeconds
import com.mochyy.mochymusic.constants.ProviderWaitMinSeconds
import com.mochyy.mochymusic.constants.ProviderWaitMaxSeconds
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
import com.mochyy.mochymusic.constants.BlockAudioCaptureKey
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
import com.mochyy.mochymusic.module.catalog.IpVersion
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
import com.mochyy.mochymusic.utils.AiMusicFilter
import com.mochyy.mochymusic.utils.NotRecommended
import com.mochyy.mochymusic.utils.withoutAi
import com.mochyy.mochymusic.utils.CoilBitmapLoader
import com.mochyy.mochymusic.utils.NetworkConnectivityObserver
import com.mochyy.mochymusic.scrobble.ScrobbleTimer
import com.mochyy.mochymusic.scrobble.Scrobbler
import com.mochyy.mochymusic.utils.SyncUtils
import com.mochyy.mochymusic.module.catalog.BackendAudioStream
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
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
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
import kotlin.math.pow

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

    @Inject
    lateinit var serviceSyncEngine: com.mochyy.mochymusic.importer.ServiceSyncEngine

    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var legacyFocusListener: AudioManager.OnAudioFocusChangeListener? = null
    private var lastAudioFocusState = AudioManager.AUDIOFOCUS_NONE
    private var wasPlayingBeforeAudioFocusLoss = false
    // on while we pause for focus ourselves, so that pause isn't taken as you pausing
    private var pausingForFocus = false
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
    private var crossfadePrepareJob: Job? = null

    private var secondaryPlayerListener: Pair<ExoPlayer, Player.Listener>? = null
    private fun watchSecondary(incoming: ExoPlayer) {
        unwatchSecondary()
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (secondaryPlayer !== incoming) return
                Timber.tag(TAG).e(error, "Secondary player error")
                secondaryPlayer = null
                unwatchSecondary()
                CrossmixHost().discard(incoming)
            }
        }
        secondaryPlayerListener = incoming to listener
        incoming.addListener(listener)
    }

    private fun unwatchSecondary() {
        secondaryPlayerListener?.let { (p, l) -> p.removeListener(l) }
        secondaryPlayerListener = null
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

    // retry the runway with a growing delay so a dry queue doesn't stay stuck on one song
    private var runwayRetryJob: Job? = null
    private var runwayRetries = 0

    // the settings cache lags a moment behind a write, so the service trusts what was just set until it catches up
    private var pendingInfiniteQueue: Boolean? = null
    // the queue is a radio someone asked for with Start radio, so it never runs dry with autoplay off
    private var radioByChoice = false

    // after autoplay finds nothing, wait a while before trying again instead of retrying on every song change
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
    private val qualityUpgrader by lazy { QualityUpgradeDirector({ scope }, QualityUpgradeHost()) }
    val qualityUpgrade: kotlinx.coroutines.flow.StateFlow<QualityUpgradeNotice?> get() = qualityUpgrader.notice
    private var qualityCheckJob: Job? = null
    private class UpgradedStream(val providerId: String, val stream: com.mochyy.mochymusic.module.SourceStream, val at: Long = System.currentTimeMillis())
    private val upgradedStreams = java.util.concurrent.ConcurrentHashMap<String, UpgradedStream>()
    @Volatile private var fastStartUpgrade = true
    private val upgradeMissedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val upgradeRejectedProviders = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
    private var qualityRetryJob: Job? = null
    private var qualityRetryCount = 0
    private var upgradedSource: Pair<String, String>? = null
    private var pendingUpgradeNotice: QualityUpgradeDirector.Found? = null
    private var nextQualityUpgradeReservation = 0L
    private var activeQualityUpgradeReservation: Long? = null
    private val qualityUpgradeReserved: Boolean get() = activeQualityUpgradeReservation != null
    private val playerStats = java.util.WeakHashMap<Player, PlaybackStatsListener>()
    private val carriedPlayTimeMs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** what each song is playing as, by media id, for the player's format badge */
    val streamFacts = MutableStateFlow<Map<String, StreamFacts>>(emptyMap())
    // songs this phone had no decoder for, and which provider's stream they were, for the toast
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
    val preloader by lazy { Preloader(this, sourceModules, playerCache, connectivityManager, PreloadHost()) }
    // when the song now loading took over, so the playback log can say how long it took to be ready
    private var songLoadingSince = 0L

    // "studio version for music videos": a music video plays its song's studio upload when there is one
    @Volatile private var studioForVideos = false
    // the outgoing song keeps its own normalisation until it's let go, a shared one got the next song's gain mid-fade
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
        val stored = runCatching { database.lyrics(item.mediaId).first() }.getOrNull()?.takeIf { it.stillStands() }
        if (stored != null) return@withContext stored.lyrics.takeUnless { it == LyricsEntity.LYRICS_NOT_FOUND }
        val metadata = item.metadata ?: return@withContext null
        val found = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
            runCatching { lyricsHelper.getLyrics(metadata) }.getOrNull()
        } ?: return@withContext null
        if (found.provider == com.mochyy.mochymusic.lyrics.LyricsHelper.NoConnectionProvider) return@withContext null
        runCatching {
            database.query { upsert(LyricsEntity.fromLookup(metadata.id, found.lyrics, found.provider)) }
        }
        found.lyrics.takeUnless { it == LyricsEntity.LYRICS_NOT_FOUND }
    }

    fun notifyMixItChanged(playlistId: String) {
        if (activePlaylistId == playlistId) {
            crossmixDirector.onSettingsChanged()
            scheduleCrossfade()
            return
        }
        // attach the playlist id to a live queue that came from it withot a tag, like a restored one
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
    private var supportCountedMediaId: String? = null
    private var supportCountedIndex = C.INDEX_UNSET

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

    // auto offset listens to the stream that's really playing, or the youtube one when that stream can't be read as one file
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

    // headers each stream request needs, because googlevideo rejects a cached url sent withot them
    private val songStreamHeaders = java.util.concurrent.ConcurrentHashMap<String, Map<String, String>>()

    // music video id to its studio upload id for this session, empty string when no studio upload exists
    private val studioIds = java.util.concurrent.ConcurrentHashMap<String, String>()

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
        if (!visible) {
            com.mochyy.mochymusic.utils.PlaybackLogManager.log(
                com.mochyy.mochymusic.utils.PlaybackLogLevel.INFO,
                "Playback service entered background",
                player.currentMediaItem?.mediaId,
            )
            scheduleQualityUpgradeCheck()
        }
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
            qualityUpgradeReserved ||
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
        if (audioAnalysisInit) audioAnalysis.trimMemory()
        scope.launch { widgetManager.trimMemory(isPlaying = player.isPlaying) }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            super.onAudioDevicesAdded(addedDevices)
            // music comes over a2dp; sco is the call line, which some earbuds open on their own as they come out
            val hasBluetooth = addedDevices?.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP } == true

            if (hasBluetooth) {
                if (dataStore.get(ResumeOnBluetoothConnectKey, false)) {
                    if (player.playbackState == Player.STATE_READY && !player.isPlaying) {
                        player.play()
                    }
                }
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            super.onAudioDevicesRemoved(removedDevices)
            if (removedDevices?.any { it.isSink } == true) forgetPendingResumes()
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
        serviceSyncEngine.syncConnectedInBackground()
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
        fastStartUpgrade = dataStore.get(FastStartUpgradeKey, true)
        ipVersion = dataStore.get(IpVersionKey).toEnum(IpVersion.AUTO)
        // a saved volume near zero is left over from an old bug and started the app silent, so it resets to the default
        playerVolume = MutableStateFlow(
            dataStore.get(PlayerVolumeKey, 1f).coerceIn(0f, 1f).let { if (it < MinRestoredVolume) 1f else it },
        )

        initializeCast()

        // audio fx speed and pitch go on the playing player, the equalizer and effects update live without a reload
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
                val reconnected = isConnected && !isNetworkConnected.value
                isNetworkConnected.value = isConnected
                if (isConnected && waitingForNetworkConnection.value) {
                    triggerRetry()
                }
                if (reconnected) player.currentMediaItem?.mediaId?.let { id ->
                    if (qualityRetryJob?.isActive == true || upgradeMissedRecently(id)) {
                        qualityRetryJob?.cancel()
                        qualityRetryCount = 0
                        upgradeRejectedProviders.remove(id)
                        upgradeMissedAt.remove(id)
                        scheduleQualityUpgradeCheck()
                    }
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
                    qualityUpgrader.cancel()

                    val mediaId = player.currentMediaItem?.mediaId ?: return@collect
                    upgradeMissedAt[mediaId] = System.currentTimeMillis()
                    // a downloaded song plays its own file, so the new quality only applies to what streams from now on
                    if (isFullyDownloaded(mediaId)) return@collect
                    val currentPosition = player.currentPosition
                    val wasPlaying = player.playWhenReady
                    val currentIndex = player.currentMediaItemIndex

                    Timber.tag("MusicService").i("RELOADING STREAM: $mediaId at position ${currentPosition}ms")

                    songUrlCache.remove(mediaId)
                    bypassCacheForQualityChange.add(mediaId)

                    // stop first, dropping the spans under a running loader blocked the main thread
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
            // fades set the volume themselves each frame scaled by this, setting it mid-blend made the new song jump to full
            if (!transport.isFading && !isCrossfading) player.volume = it
            // guard with crossmixDirectorInit so startup doesn't eagerly boot crossmix when unused
            if (crossmixDirectorInit && crossmixDirector.isTransitioning) fadingPlayer?.volume = it
        }

        // block audio recording in security & privacy: app-wide for every player made from now on, and the playing one is moved over straight away
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            dataStore.data.map { it[BlockAudioCaptureKey] ?: false }.distinctUntilChanged().collect(scope) { block ->
                audioManager.setAllowedCapturePolicy(if (block) android.media.AudioAttributes.ALLOW_CAPTURE_BY_SYSTEM else android.media.AudioAttributes.ALLOW_CAPTURE_BY_ALL)
                val attributes = musicAttributes(block)
                if (player.audioAttributes != attributes) player.setAudioAttributes(attributes, false)
            }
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
                    .first()?.stillStands() != true
            ) {
                val lyricsWithProvider = lyricsHelper.getLyrics(mediaMetadata)
                // offline: nothing was found because nothing was asked; try again when online
                if (lyricsWithProvider.provider != com.mochyy.mochymusic.lyrics.LyricsHelper.NoConnectionProvider) {
                    database.query {
                        upsert(LyricsEntity.fromLookup(mediaMetadata.id, lyricsWithProvider.lyrics, lyricsWithProvider.provider))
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

        // the artist picture and codec turn up a moment after the song starts, so discord waits for them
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
                val studioChanged = studioForVideos != studio
                skipBlend = blend
                studioForVideos = studio
                blendAhead = ahead.coerceIn(1, SkipBlendAheadMax)
                if (studioChanged) {
                    songUrlCache.clear()
                    songStreamHeaders.clear()
                }
                prefetchNeighbours()
            }

        dataStore.data
            .map { (it[ProviderWaitKey] ?: ProviderWaitDefaultSeconds).coerceIn(ProviderWaitMinSeconds, ProviderWaitMaxSeconds) }
            .distinctUntilChanged()
            .collect(scope) { seconds -> com.mochyy.mochymusic.modules.ProviderWait.ms = seconds * 1000L }
        dataStore.data
            .map { it[FastStartUpgradeKey] ?: true }
            .distinctUntilChanged()
            .collect(scope) { enabled ->
                fastStartUpgrade = enabled
                if (!enabled) qualityUpgrader.cancel()
                else player.currentMediaItem?.mediaId?.let(::maybeStartQualityUpgrade)
            }
        dataStore.data.map { PreloadSettings.from(it) }.distinctUntilChanged()
            .collect(scope) { preloader.configure(it) }

        sourceModules.order.drop(1).collect(scope) {
            preloader.refresh()
            qualityUpgrader.cancel()
            qualityRetryJob?.cancel()
            qualityRetryCount = 0
            upgradeRejectedProviders.clear()
            upgradeMissedAt.clear()
            scheduleQualityUpgradeCheck()
        }
        sourceModules.removedStream.drop(1).collect(scope) {
            preloader.refresh()
            qualityUpgrader.cancel()
            qualityRetryJob?.cancel()
            qualityRetryCount = 0
            upgradeRejectedProviders.clear()
            upgradeMissedAt.clear()
            scheduleQualityUpgradeCheck()
        }
        // Gapless and mixed transitions can resolve their source after the player callbacks.
        // Observe the service's source directly so the lookup never depends on player UI state.
        _playingFrom.collect(scope) { sources ->
            player.currentMediaItem?.mediaId?.takeIf { sources[it]?.providerId == com.mochyy.mochymusic.modules.SourceModules.YouTubeId }
                ?.let(::maybeStartQualityUpgrade)
        }
        // A gapless or mixed song can keep the player in READY/isPlaying without another
        // callback. Follow the audible source from the service, even with no Activity or
        // screen, and let the director/cooled-down retry own the actual network request.
        scope.launch {
            while (isActive) {
                val mediaId = player.currentMediaItem?.mediaId
                if (mediaId != null && player.isPlaying &&
                    (resolvedSourceIds[mediaId] == com.mochyy.mochymusic.modules.SourceModules.YouTubeId ||
                        (resolvedSourceIds[mediaId] == null &&
                            _playingFrom.value[mediaId]?.providerId == com.mochyy.mochymusic.modules.SourceModules.YouTubeId)) &&
                    !withContext(Dispatchers.IO) { onThePhone(mediaId) } &&
                    player.currentMediaItem?.mediaId == mediaId
                ) {
                    if (_playingFrom.value[mediaId]?.providerId != com.mochyy.mochymusic.modules.SourceModules.YouTubeId) {
                        notePlayingFrom(mediaId, PlayingFrom(com.mochyy.mochymusic.modules.SourceModules.YouTubeId, "YouTube Music"))
                    }
                    maybeStartQualityUpgrade(mediaId)
                }
                delay(3_000L)
            }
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

                        // older saves held the live volume (0 when muted), so only a real one is taken and the slider's saved value stands otherwise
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

    private fun createExoPlayer(
        publish: Boolean = true,
        mediaSourceFactory: androidx.media3.exoplayer.source.MediaSource.Factory = createMediaSourceFactory(),
        targetBufferBytes: Int = 6 * 1024 * 1024,
    ): ExoPlayer {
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
                            // android 7 has no vibration effect so it gets a plain buzz on the kick, newer phones withot amplitude control stay silent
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

        // At least 15 s even above the byte target, then up to 60 s while it fits.
        // A staged manual crossfade may use a larger target than the ordinary 6 MB.
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 60_000, 1_500, 3_000)
            .setTargetBufferBytes(targetBufferBytes)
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
            .setMediaSourceFactory(mediaSourceFactory)
            .setRenderersFactory(createRenderersFactory(chainProcessor, crossmixProcessor, replayGain, trackLevel, spectrum, inspector, mixerProcessor))
            .setHandleAudioBecomingNoisy(true)
            // Keep the network available while the service resolves a better stream in background.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(musicAttributes(), false)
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
                if (mediaId != null && format != null && player === this@MusicService.player) recordDecodedFormat(mediaId, format)
                // audio no decoder takes plays on in silence, so only the main player's song is checked and a crossmix's next one waits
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
                val stats = PlaybackStatsListener(false, this@MusicService)
                playerStats[player] = stats
                addAnalyticsListener(stats)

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

    // screen recorders and other apps get silence when recording is blocked; the system's own live captions still hear it
    private fun musicAttributes(blockCapture: Boolean = dataStore[BlockAudioCaptureKey] == true): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setAllowedCapturePolicy(if (blockCapture) C.ALLOW_CAPTURE_BY_SYSTEM else C.ALLOW_CAPTURE_BY_ALL)
            .build()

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
                if (player.isPlaying) pauseForFocus()
                abandonAudioFocus()
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                wasPlayingBeforeAudioFocusLoss = player.isPlaying
                if (player.isPlaying) pauseForFocus()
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

    private fun pauseForFocus() {
        pausingForFocus = true
        try {
            player.pause()
        } finally {
            pausingForFocus = false
        }
    }

    // headphones or a speaker went away, so nothing waiting to come back (after a call, a short focus loss, a mute) may start the song on the phone's own speaker
    private fun forgetPendingResumes() {
        wasPlayingBeforeAudioFocusLoss = false
        wasPlayingBeforeCall = false
        wasPlayingBeforeVolumeMute = false
        isPausedByVolumeMute = false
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
        // focus granted straight back after a duck sends no gain callback, the player stayed at a fifth of its volume for good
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

    private var queueDismissedByUser = false
    private var queueDiscardJob: Job? = null

    /** Dismissing the mini player is an explicit request to forget this queue. */
    fun dismissPlayerQueue() {
        clearAutomix()
        queueDismissedByUser = true
        crossfadeTriggerJob?.cancel()
        crossfadeTriggerJob = null
        crossfadePrepareJob?.cancel()
        crossfadePrepareJob = null
        crossfadeJob?.cancel()
        crossfadeJob = null
        // The outgoing player can still be audible after a swap. A dismissed queue must
        // release both sides before any pending transition can restore it.
        if (isCrossfading) cleanupCrossfade()
        secondaryPlayer?.let { pending ->
            secondaryPlayer = null
            unwatchSecondary()
            CrossmixHost().discard(pending)
        }
        player.stop()
        player.clearMediaItems()
        queueDiscardJob = scope.launch(Dispatchers.IO) {
            queueSaveMutex.withLock {
                clearPersistedQueueFiles()
            }
        }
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

    // the song's format has no decoder on this phone, so a module's stream gives way to the next provider and anything else fails with the reason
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

    // remembers the codec this phone couldn't decode from a provider, so the next stream's toast can say why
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

    // builds the toast saying what couldn't be decoded and what plays instead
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
            // staying on it retries every few seconds until it plays, loading it again ends this job and a failure starts the next wait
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
            !isNetworkConnected.value && player.currentMediaItem?.let(::playsOffline) != true -> "no internet connection"
            e != null && isNetworkRelatedError(e) -> "network connection interrupted"
            e != null && getHttpResponseCode(e) == 429 -> "provider is busy; try again later"
            e != null && getHttpResponseCode(e) in listOf(401, 403) -> "provider authorization failed"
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
        playbackData: BackendAudioStream? = null
    ) {
        if (!recoveredSongs.add(mediaId)) return
        val song = database.song(mediaId).first()
        val mediaMetadata = withContext(Dispatchers.Main) {
            player.findNextMediaItemById(mediaId)?.metadata
        } ?: return
        val duration = song?.song?.duration?.takeIf { it != -1 }
            ?: mediaMetadata.duration.takeIf { it != -1 }
            ?: playbackData?.durationSec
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
                CatalogBackend.next(WatchEndpoint(videoId = mediaId)).getOrNull()?.relatedEndpoint
                    ?: return
            val relatedPage = CatalogBackend.related(relatedEndpoint).getOrNull() ?: return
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
        queueDismissedByUser = false
        qualityUpgrader.cancel()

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

    // blend means the old song still plays, read is the queue already read, and manual is the user's queue carried over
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
        // shuffle stays on for a new playlist like spotify, except a mix it playlist played in order so track pairs stay together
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
        // only drop the result if the user moved on from the preloaded song, a fresh install's first stream often errors once and retries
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
                // the result doesn't have the playing song, like a radio mix, so all of it queues after the current song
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

    // try the runway again later when it came back empty on a dry queue, waiting twice as long each time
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

    // songs the user queued by hand that are still to come in play order, carried over so playing something else never drops them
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

    // index of the last hand queued song right after the current one, so a new play next goes straight behind it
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

    // where the upcoming autoplay songs start, they're only appended so they sit at the tail and user songs go in front
    private fun upcomingAutoplayStart(): Int {
        val count = player.mediaItemCount
        for (i in player.currentMediaItemIndex + 1 until count) {
            if (player.getMediaItemAt(i).isAutoplay) return i
        }
        return count
    }

    // lien up autoplay early so the queue page can show what's next, but only once the queue itself is finite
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

    // keeps a few songs queued ahead, from the queue's own pages first then from a radio, and resumes if playback already ended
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
                // autoplay goes on the end and the queue's own pages go in front so the user's picks play first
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
        // only songs not queued yet count, a radio that repeats the queue has to fall through to the next source
        val queued = HashSet<String>()
        for (i in 0 until player.mediaItemCount) queued += player.getMediaItemAt(i).mediaId
        // the songs you said not to recommend again never get lined up, and neither does ai-made music while that filter is on
        val hidden = NotRecommended.songs
        val hideAi = AiMusicFilter.isOn
        fun MediaItem.unwanted() = mediaId in hidden || (hideAi && AiMusicFilter.looksAi(this))
        fun List<MediaItem>.fresh() = filter { it.mediaId !in queued && !it.unwanted() }

        // an album's own radio goes first, it follows the whole album better than a radio of its last song
        (infiniteSource ?: currentQueue.takeIf { it.continuesAsRadio })?.takeIf { it.hasNextPage() }?.let { source ->
            runCatching { withContext(Dispatchers.IO) { source.nextPage() } }
                .onFailure { Timber.tag(TAG).w(it, "Failed to load next infinite queue page") }
                .getOrNull()
                ?.fresh()
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
        }

        // seed a fresh radio from the latest online song not seeded yet, so the queue keeps moving forward
        val seedItem = (player.mediaItemCount - 1 downTo 0)
            .asSequence()
            .map { player.getMediaItemAt(it) }
            .firstOrNull { !it.mediaId.startsWith("LOCAL_") && it.mediaId !in usedInfiniteSeeds && !it.unwanted() }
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
                val relatedEndpoint = CatalogBackend.next(WatchEndpoint(videoId = seed)).getOrNull()?.relatedEndpoint
                    ?: return@withContext emptyList()
                CatalogBackend.related(relatedEndpoint).getOrNull()?.songs.orEmpty().map { it.toMediaItem() }
            }
        }.getOrDefault(emptyList()).fresh()
        if (relatedItems.isNotEmpty()) return relatedItems

        // last resort when a signed out session gets no radio or related songs, use the seed artist's own songs
        val artistItems = runCatching {
            withContext(Dispatchers.IO) {
                val artistId = seedItem.metadata?.artists?.firstNotNullOfOrNull { it.id }
                    ?: return@withContext emptyList()
                CatalogBackend.artist(artistId).getOrNull()?.sections.orEmpty()
                    .flatMap { it.items }
                    .filterIsInstance<SongItem>()
                    .map { it.toMediaItem() }
            }
        }.getOrDefault(emptyList()).fresh().distinctBy { it.mediaId }
        if (artistItems.isNotEmpty()) return artistItems

        // nothing came back for this seed, so skip it this round but let a retry use it again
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
            // start over from the queue's tail, switching it off dropped the radio's songs and spent its seeds so nothing new would be found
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
            val noSelf = filter { it.mediaId != currentMediaId && it.mediaId !in NotRecommended }.withoutAi()
            val noExplicit = noSelf.filterExplicit(hideExplicit)
            val noVideo = noExplicit.filterVideoSongs(hideVideoSongs)
            return noVideo.ifEmpty { noExplicit }.distinctBy { it.mediaId }
        }

        var radioItems = runCatching {
            withContext(Dispatchers.IO) { radioQueue.getInitialStatus().items }
        }.onFailure {
            Timber.tag(TAG).w(it, "The radio for $currentMediaId didn't load, trying its related songs")
        }.getOrDefault(emptyList()).cleanRadio()

        // the radio can succeed with just the seed song, so fall through to related songs and then artist songs
        if (radioItems.isEmpty()) {
            moreFrom = EmptyQueue
            radioItems = relatedSongs(currentMediaId, hideExplicit, hideVideoSongs).cleanRadio()
        }
        if (radioItems.isEmpty() && currentArtistId != null) {
            moreFrom = EmptyQueue
            radioItems = runCatching {
                withContext(Dispatchers.IO) {
                    CatalogBackend.artist(currentArtistId).getOrNull()?.sections.orEmpty()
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

        // what came with the queue makes way for the station while history and hand queued songs stay where they are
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
            val related = CatalogBackend.next(WatchEndpoint(videoId = songId)).getOrNull()?.relatedEndpoint
                ?: return@withContext emptyList()
            val raw = CatalogBackend.related(related).getOrNull()?.songs.orEmpty()
                .map { it.toMediaItem() }
                .filterExplicit(hideExplicit)
            raw.filterVideoSongs(hideVideoSongs).ifEmpty { raw }
        }

    fun getAutomixAlbum(albumId: String) {
        scope.launch(SilentHandler) {
            CatalogBackend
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

                    CatalogBackend.next(WatchEndpoint(playlistId = playlistId))
                        .onSuccess { firstResult ->
                            CatalogBackend.next(WatchEndpoint(playlistId = firstResult.endpoint.playlistId))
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

                                CatalogBackend.next(WatchEndpoint(
                                    videoId = currentSong.id
                                )).onSuccess { radioResult ->
                                    val filteredItems = radioResult.items
                                        .filter { it.id != currentSong.id }
                                        .map { it.toMediaItem() }
                                    if (filteredItems.isNotEmpty()) {
                                        automixItems.value = filteredItems
                                    }
                                }.onFailure {

                                    CatalogBackend.next(WatchEndpoint(videoId = currentSong.id)).getOrNull()?.relatedEndpoint?.let { relatedEndpoint ->
                                        CatalogBackend.related(relatedEndpoint).onSuccess { relatedPage ->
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

    // play next goes right after the playing sogn, ahead of everything, and never skips or moves a song already in the queue
    fun playNext(items: List<MediaItem>) {
        if (items.isEmpty()) return
        queueDismissedByUser = false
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

    // add to queue joins the end of the hand queued songs, first in first out, and every call is a new entry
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

    // when shuffled, put the just queued songs right after the given index in the shuffle order and leave the rest alone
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

    // slot new songs into the shuffle order withot reshuffling the rest, after the user's songs and before autoplay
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
                    CatalogBackend.feedback(listOf(feedbackToken))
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
        // release any old loudness enhancer, attaching one made some android 11 phones ignore the accessibility audio balance
        if (loudnessEnhancer != null) releaseLoudnessEnhancer()
        updateTrackLevel(player)
    }

    // even out this player's own song, the main one or a mix's next one, without touching the other
    private fun updateTrackLevel(target: ExoPlayer) {
        val level = playerTrackLevels[target] ?: return
        level.match = 1f
        scope.launch {
            try {
                val currentMediaId = withContext(Dispatchers.Main) {
                    target.currentMediaItem?.mediaId
                }

                val normalizeAudio = withContext(Dispatchers.IO) {
                    dataStore.data.map { it[AudioNormalizationKey] ?: true }.first()
                }
                audioFx.normalize = normalizeAudio

                // youtube's loudness numbers are for youtube's stream, a module song is another master and uses its own replaygain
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
        if (mediaItem != null && reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT && !player.playWhenReady) {
            supportCountedIndex = C.INDEX_UNSET
        }
        if (mediaItem != null && player.playWhenReady &&
            (mediaItem.mediaId != supportCountedMediaId || player.currentMediaItemIndex != supportCountedIndex ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
        ) {
            supportCountedMediaId = mediaItem.mediaId
            supportCountedIndex = player.currentMediaItemIndex
            scope.launch(Dispatchers.IO) {
                com.mochyy.mochymusic.ui.screens.donate.recordSupportSong(this@MusicService)
            }
        }
        qualityUpgrader.cancel()
        qualityRetryJob?.cancel()
        qualityRetryCount = 0
        upgradeRejectedProviders.clear()
        upgradedSource = null
        // A controller or Cast can start a new queue without going through playQueue().
        // An obsolete callback after dismiss cannot revive the queue once it is empty.
        if (queueDismissedByUser && mediaItem != null && player.mediaItemCount > 0 &&
            player.currentMediaItem?.mediaId == mediaItem.mediaId) queueDismissedByUser = false
        clearStreamFailure()
        // a gapless change is already playing, only a song that has to load gets timed
        songLoadingSince = if (player.playbackState == Player.STATE_READY) 0L else android.os.SystemClock.elapsedRealtime()
        if (!promotingCrossmix) crossmixDirector.onItemChanged()

        if (!promotingCrossmix && !isCrossfading) {
            // a mute or a low volume left by an aborted mix or fade must not carry into the next song until a seek
            playerCrossmixProcessors[player]?.clear()
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT || reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                transport.cancel()
                player.volume = targetVolume()
            }
        }
        // the next song gets its first seconds fetched so skipping to it starts at once, blend skips fetch the ones around it too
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
        mediaItem?.mediaId?.let {
            // A miss belongs to this visit, not every future play of the song.
            upgradeMissedAt.remove(it)
            maybeStartQualityUpgrade(it)
        }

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
            if (songLoadingSince > 0L) {
                val tookMs = android.os.SystemClock.elapsedRealtime() - songLoadingSince
                songLoadingSince = 0L
                com.mochyy.mochymusic.utils.PlaybackLogManager.log(com.mochyy.mochymusic.utils.PlaybackLogLevel.INFO, "Ready to play in $tookMs ms", player.currentMediaItem?.mediaId)
            }
            scheduleCrossfade()
            player.currentMediaItem?.mediaId?.let { maybeStartQualityUpgrade(it) }
        }

        if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
            scrobbleTimer.onSongStop()
            playReporter.onSongStop()
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            player.currentMediaItem?.let { item ->
                if (item.mediaId != supportCountedMediaId || player.currentMediaItemIndex != supportCountedIndex) {
                    supportCountedMediaId = item.mediaId
                    supportCountedIndex = player.currentMediaItemIndex
                    scope.launch(Dispatchers.IO) {
                        com.mochyy.mochymusic.ui.screens.donate.recordSupportSong(this@MusicService)
                    }
                }
                maybeStartQualityUpgrade(item.mediaId)
            }
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {

        if (playWhenReady && castConnectionHandler?.isCasting?.value == true) {
            player.pause()
            return
        }

        // any pause that isn't ours for focus (you, the headphones coming out, the sleep timer) means focus coming back mustn't start the song again; the chime of earbuds coming out ducked us and its end played the song out loud
        if (!playWhenReady && !pausingForFocus) wasPlayingBeforeAudioFocusLoss = false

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
            // a pause is often the last thing before the app closes, so save the exact place now instead of waiting for the timed save
            if (!player.isPlaying && player.playbackState == Player.STATE_READY && dataStore.get(PersistentQueueKey, true)) {
                saveQueueToDisk()
            }
        }

        if (player === this.player && events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
            )
        ) scheduleQualityUpgradeCheck()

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
        preloader.refresh(onlyIfChanged = true)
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

    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) preloader.refresh(onlyIfChanged = true)
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        preloader.refresh()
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
        // keep songs before the current one as history when shuffle is switched on mid-queue, not when a queue starts shuffled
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

    // shuffle mixes only what came with the queue, hand queued songs go first, autoplay stays last, the playing song stays in front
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

        // offline mode refused a song before anything went out, so there's nothing to retry, go on to the next song on the device
        if (com.mochyy.mochymusic.utils.OfflineMode.isOn &&
            generateSequence<Throwable>(error) { it.cause }.any { it is com.mochyy.mochymusic.backend.OfflineModeException }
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
        // every provider was already asked so retrying would ask them all again, go on with the reason unless offline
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

        // a file that won't parse is usually two streams glued in the cache, which the clear above just dropped, so a fresh try plays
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
                CatalogBackend.forceRefreshStream(mediaId)
                Timber.tag(TAG).d("Cleared stream caches for $mediaId")
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Failed to clear stream caches for $mediaId")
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

        // read whether it was playing before the pause below wipes it, the audio focus flag left the song paused after recovery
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
        // a restored song asks its old expired stream for its place and gets 416, so the first retry keeps the place and only a song that keeps failing starts over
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
            CatalogBackend.forceRefreshStream(mediaId)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to clear stream caches")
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
                            // youtube streams go out as short ranges below the cache, so the cache and the player only ever see one whole stream; a module's plain http stream on the home network takes the lan client instead
                            ModuleLanRouter.Factory(
                                ChunkedStreamDataSource.Factory(OkHttpDataSource.Factory(streamHttpClient), CHUNK_LENGTH),
                            ),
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
                val url = withContext(Dispatchers.IO) { CatalogBackend.artist(artist.id).getOrNull()?.artist?.thumbnail } ?: return@launch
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

    // true when the cache has every byte asked for, so a finished download plays offline instead of going online
    private fun holdsWhole(cache: SimpleCache, mediaId: String, dataSpec: DataSpec): Boolean {
        val length = when {
            dataSpec.length >= 0 -> dataSpec.length
            else -> cachedSongLength(cache, mediaId)?.let { (it - dataSpec.position).coerceAtLeast(1L) }
                ?: requiredCachedLength(mediaId, dataSpec)
        }
        return cache.isCached(mediaId, dataSpec.position, length)
    }

    // the song's size as the cache has it; a stream that stopped early used to be kept as the song's end and cut it there on every replay, so a short one is dropped
    private fun cachedSongLength(cache: SimpleCache, mediaId: String): Long? {
        val cached = runCatching {
            androidx.media3.datasource.cache.ContentMetadata.getContentLength(cache.getContentMetadata(mediaId))
        }.getOrNull()?.takeIf { it > 0L } ?: return null
        if (cache !== playerCache) return cached
        val real = runCatching {
            runBlocking(Dispatchers.IO) { database.format(mediaId).first()?.contentLength }
        }.getOrNull()?.takeIf { it > 0L }
        if (real == null || cached >= real) return cached
        Timber.tag(TAG).i("Cached copy of $mediaId stops at $cached of $real bytes, dropping it")
        runCatching { playerCache.removeResource(mediaId) }
        return null
    }

    // youtube can give a diffrent file for the same song, so old cached bytes from another stream are dropped before they get glued on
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

    // how many bytes the plyer still needs, a guessed chunk would make a half cached song look finished
    private fun requiredCachedLength(mediaId: String, dataSpec: DataSpec): Long {
        if (dataSpec.length >= 0) return dataSpec.length
        val contentLength = runCatching {
            runBlocking(Dispatchers.IO) { database.format(mediaId).first()?.contentLength }
        }.getOrNull()?.takeIf { it > 0L }
        return contentLength?.let { (it - dataSpec.position).coerceAtLeast(1L) } ?: CHUNK_LENGTH
    }

    // what the error says to the listener: plain words for known backend errors, the pack's own line for the rest
    private fun friendlyReason(throwable: Throwable): String {
        val msg = throwable.message.orEmpty()
        return when {
            msg.contains("bot", ignoreCase = true) && msg.contains("sign in", ignoreCase = true) -> getString(R.string.error_bot_check)
            msg.contains("premium", ignoreCase = true) ->
                getString(if (CatalogBackend.cookie == null) R.string.error_premium_only_login else R.string.error_premium_only)
            msg.contains("429") || msg.contains("rate limit", ignoreCase = true) -> getString(R.string.error_rate_limited)
            else -> throwable.message ?: getString(R.string.error_unknown)
        }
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

    /** Recap fragments use the same provider order as playback, without touching the main queue. */
    fun recapDataSourceFactory(forExport: Boolean = false): DataSource.Factory =
        ResolvingDataSource.Factory(createDataSourceFactory()) { dataSpec ->
            val mediaId = dataSpec.key ?: return@Factory dataSpec
            val scheme = dataSpec.uri.scheme
            if (scheme == "content" || scheme == "file" || isResolvedUrlCacheKey(mediaId) ||
                mediaId.startsWith(ModuleCacheKeyPrefix)) return@Factory dataSpec
            if (holdsWhole(downloadCache, mediaId, dataSpec) || holdsWhole(playerCache, mediaId, dataSpec))
                return@Factory dataSpec
            if (com.mochyy.mochymusic.utils.OfflineMode.isOn)
                throw com.mochyy.mochymusic.backend.OfflineModeException()
            val route = runBlocking(Dispatchers.IO) {
                val track = trackQueryOf(mediaId)
                val skipped = mutableSetOf<String>()
                var answer = if (forExport) sourceModules.downloadRoute(track, skipped)
                else sourceModules.route(track, skipped)
                while (answer is com.mochyy.mochymusic.modules.SourceModules.Route.Module &&
                    (answer.stream.format != com.mochyy.mochymusic.module.StreamFormat.Progressive || answer.stream.drm != null)
                ) {
                    if (!skipped.add(answer.module.info.id)) break
                    answer = if (forExport) sourceModules.downloadRoute(track, skipped)
                    else sourceModules.route(track, skipped)
                }
                answer
            }
            when (route) {
                is com.mochyy.mochymusic.modules.SourceModules.Route.Module -> {
                    val stream = route.stream
                    if (stream.format != com.mochyy.mochymusic.module.StreamFormat.Progressive || stream.drm != null)
                        throw java.io.IOException("Recap audio requires an authorized progressive stream")
                    // Key by this resolved URL, never by the song ID: a signed URL must be
                    // obtained again for every independent fragment playback.
                    dataSpec.buildUpon()
                        .setUri(stream.url.toUri())
                        .setKey(stream.url)
                        .setHttpRequestHeaders(dataSpec.httpRequestHeaders + stream.headers)
                        .build()
                }
                com.mochyy.mochymusic.modules.SourceModules.Route.YouTube -> {
                    if (com.mochyy.mochymusic.utils.youtubeIdOrNull(mediaId) == null)
                        throw java.io.IOException("Recap item is not a YouTube video ID")
                    dataSpec
                }
                com.mochyy.mochymusic.modules.SourceModules.Route.Exhausted ->
                    throw java.io.IOException("No enabled provider can play this Recap audio")
            }
        }

    private fun createDataSourceFactory(preloading: Boolean = false): DataSource.Factory {
        // songs already on the phone are read straight from their file; only what comes over the network goes through the caches
        val upstream = LocalBypassDataSource.Factory(DefaultDataSource.Factory(this), createCacheDataSource())
        return ResolvingDataSource.Factory(upstream) { dataSpec ->
            // a stream a module or backend resolved to a real url has no media id, so its fetched as it is
            val mediaId = dataSpec.key ?: run {
                val scheme = dataSpec.uri.scheme
                if (scheme == "https" || scheme == "http" || scheme == "data") return@Factory dataSpec
                error("No media id")
            }

            // dash segments are keyed by their own url, not the song's, so they're fetched as they are or the segment url went to youtube as a video id
            if (isResolvedUrlCacheKey(mediaId)) {
                if (com.mochyy.mochymusic.utils.OfflineMode.isOn) throw com.mochyy.mochymusic.backend.OfflineModeException()
                return@Factory dataSpec
            }

            // a module's stream goes out as the module gave it, a bare media id used to get swapped for youtube's stream
            if (mediaId.startsWith(ModuleCacheKeyPrefix)) {
                // offline mode switched on mid-song: the rest of it isn't fetched either
                if (com.mochyy.mochymusic.utils.OfflineMode.isOn) throw com.mochyy.mochymusic.backend.OfflineModeException()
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
                if (holdsWhole(downloadCache, mediaId, dataSpec)) {
                    scope.launch(Dispatchers.IO) { recoverSong(mediaId) }
                    return@Factory dataSpec
                }
                if (holdsWhole(playerCache, mediaId, dataSpec)) {
                    // Cached YouTube audio skips routeStream. Restore its source on a fresh
                    // service or after a previous FLAC visit so the upgrade can be searched.
                    noteCachedYouTubeSource(mediaId)
                    scope.launch(Dispatchers.IO) { recoverSong(mediaId) }
                    return@Factory dataSpec
                }

                // offline mode doesn't fetch what isn't on the device, onplayererror moves on to the next song that is
                if (com.mochyy.mochymusic.utils.OfflineMode.isOn) throw com.mochyy.mochymusic.backend.OfflineModeException()

                songUrlCache[mediaId]?.takeIf { it.second > System.currentTimeMillis() }?.let { cached ->
                    noteCachedYouTubeSource(mediaId)
                    scope.launch(Dispatchers.IO) { recoverSong(mediaId) }
                    return@Factory dataSpec
                        .withUri(cached.first.toUri())
                        .withRequestHeaders(dataSpec.httpRequestHeaders + songStreamHeaders[mediaId].orEmpty())
                }
            } else {
                Timber.tag("MusicService").i("BYPASSING CACHE for $mediaId due to quality change")
            }

            if (com.mochyy.mochymusic.utils.OfflineMode.isOn) throw java.io.IOException("Offline mode is enabled")

            Timber.tag("MusicService").i("FETCHING STREAM: $mediaId | quality=$audioQuality")
            val playbackData = runBlocking(Dispatchers.IO) {
                resolveAudioStreamWithStudio(mediaId)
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
                        val reason = friendlyReason(throwable)
                        if (!preloading && mediaId !in listeningOnlyStreams) {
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
                val loudnessDb = nonNullPlayback.loudnessDb
                val perceptualLoudnessDb = nonNullPlayback.perceptualLoudnessDb

                dropStaleCachedBytes(mediaId, nonNullPlayback.itag, nonNullPlayback.contentLength)
                database.query {
                    upsert(
                        FormatEntity(
                            id = mediaId,
                            itag = nonNullPlayback.itag,
                            mimeType = nonNullPlayback.mimeType.split(";")[0],
                            codecs = nonNullPlayback.mimeType.substringAfter("codecs=", "").removeSurrounding("\""),
                            bitrate = nonNullPlayback.bitrate,
                            sampleRate = nonNullPlayback.sampleRate,
                            contentLength = nonNullPlayback.contentLength ?: 0L,
                            loudnessDb = loudnessDb,
                            perceptualLoudnessDb = perceptualLoudnessDb,
                            playbackUrl = nonNullPlayback.tracking?.playbackUrl
                        )
                    )
                }
                playReporter.offerTracking(mediaId, nonNullPlayback.tracking)
                scope.launch(Dispatchers.IO) { recoverSong(mediaId, nonNullPlayback) }

                if (bypassCacheForQualityChange.remove(mediaId)) {
                    Timber.tag("MusicService").d("Cleared bypass cache flag for $mediaId after fresh fetch")
                }

                val streamUrl = nonNullPlayback.streamUrl

                songUrlCache[mediaId] =
                    streamUrl to System.currentTimeMillis() + (nonNullPlayback.expiresInSeconds * 1000L)
                songStreamHeaders[mediaId] = nonNullPlayback.headers
                if (nonNullPlayback.fromStudio) {
                    Handler(Looper.getMainLooper()).post {
                        if (player.currentMediaItem?.mediaId == mediaId) showBanner(getString(R.string.playing_studio_version))
                    }
                }
                if (nonNullPlayback.fromMusicVideo) {
                    musicVideoAudioSongs += mediaId
                    scope.launch { if (player.currentMediaItem?.mediaId == mediaId) announceMusicVideoAudio(mediaId) }
                } else {
                    musicVideoAudioSongs -= mediaId
                }

                return@Factory dataSpec
                    .withUri(streamUrl.toUri())
                    .withRequestHeaders(dataSpec.httpRequestHeaders + nonNullPlayback.headers)
            }
        }
    }

    // swaps a music video for its studio upload when the setting is on, even when the stream pack ignores preferStudio
    private suspend fun resolveAudioStreamWithStudio(mediaId: String): Result<com.mochyy.mochymusic.module.catalog.BackendAudioStream> {
        val metered = connectivityManager.isActiveNetworkMetered
        val selectedQuality = if (fastStartAllowed() && !forcedRoutes.containsKey(mediaId) &&
            canFastStart(recentFailures(mediaId))) com.mochyy.mochymusic.constants.AudioQuality.LOW else audioQuality
        if (studioForVideos) {
            val meta = currentMediaMetadata.value?.takeIf { it.id == mediaId }
            val dbSong = if (meta?.isVideoSong == true) null else database.song(mediaId).first()
            val isVideo = meta?.isVideoSong == true || dbSong?.song?.isVideo == true
            if (isVideo) {
                val title = meta?.title ?: dbSong?.song?.title
                val artist = (meta?.artists?.firstOrNull()?.name ?: dbSong?.artists?.firstOrNull()?.name)?.removeSuffix(" - Topic")
                val studioId = if (!title.isNullOrBlank() && !artist.isNullOrBlank()) {
                    studioIds[mediaId]?.takeIf { it.isNotEmpty() } ?: run {
                        com.mochyy.mochymusic.utils.SongVersions.songVersionId(title, artist)
                            ?.takeIf { it != mediaId }
                            .also { studioIds[mediaId] = it.orEmpty() }
                    }
                } else {
                    null
                }
                if (studioId != null) {
                    val studio = CatalogBackend.resolveAudioStream(
                        videoId = studioId,
                        quality = selectedQuality.name,
                        networkMetered = metered,
                    ).getOrNull()
                    if (studio != null) {
                        Timber.tag("MusicService").i("$mediaId is a music video, playing studio upload $studioId")
                        return Result.success(studio.copy(fromStudio = true, fromMusicVideo = false, tracking = null))
                    }
                }
            }
        }
        val first = CatalogBackend.resolveAudioStream(
            videoId = mediaId,
            quality = selectedQuality.name,
            networkMetered = metered,
            preferStudio = studioForVideos,
        )
        val data = first.getOrNull() ?: return first
        if (!studioForVideos || data.fromStudio || !data.fromMusicVideo) return first
        val title = data.title?.takeIf { it.isNotBlank() } ?: return first
        val artist = data.author?.removeSuffix(" - Topic")?.takeIf { it.isNotBlank() } ?: return first
        val studioId = studioIds[mediaId]?.takeIf { it.isNotEmpty() } ?: run {
            com.mochyy.mochymusic.utils.SongVersions.songVersionId(title, artist)
                ?.takeIf { it != mediaId }
                .also { studioIds[mediaId] = it.orEmpty() }
        } ?: return first
        val studio = CatalogBackend.resolveAudioStream(
            videoId = studioId,
            quality = selectedQuality.name,
            networkMetered = metered,
        ).getOrNull() ?: return first
        Timber.tag("MusicService").i("$mediaId is a music video, playing studio upload $studioId")
        return Result.success(studio.copy(fromStudio = true, fromMusicVideo = false, tracking = null))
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

    // the app's top banner with the song's cover, only shown while mochy is on screen so it doesn't greet the user late
    private fun showBanner(text: String) {
        val visible = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState
            .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        if (!visible) return
        com.mochyy.mochymusic.ui.component.TopToaster.show(
            text = text,
            thumbnail = player.currentMediaItem?.mediaMetadata?.artworkUri?.toString(),
        )
    }

    // a song that failed from one provider starts again from the next one where it left off, youtube's own failures only come here after their recoveries are spent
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
        val next = sourceModules.order.value.firstOrNull { it !in skip && sourceModules.isUsableForStream(it) } ?: return false
        Timber.tag(TAG).i("Force playback: $mediaId failed from $failed, trying $next")
        android.util.Log.i("SourceModules", "Force playback: ${sourceModules.nameOf(failed)} failed on $mediaId, trying ${sourceModules.nameOf(next)}")
        resolvedStreamSources.remove(mediaId)
        songUrlCache.remove(mediaId)
        dropModuleCache(mediaId)
        resetStreamStatistics(mediaId)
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

    private class PreResolvedStream(
        val mediaId: String,
        val stream: com.mochyy.mochymusic.playback.custom.CustomStreamResult,
    ) {
        private val taken = java.util.concurrent.atomic.AtomicBoolean(false)
        fun take(id: String): com.mochyy.mochymusic.playback.custom.CustomStreamResult? =
            if (id == mediaId && taken.compareAndSet(false, true)) stream else null
    }

    private fun createMediaSourceFactory(preResolved: PreResolvedStream? = null): androidx.media3.exoplayer.source.MediaSource.Factory {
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
                    fetcherAction = fetch@{ mediaId ->
                        preResolved?.take(mediaId)?.let { return@fetch it }
                        val forced = forcedRoutes.containsKey(mediaId)
                        ((if (forced) null else deviceStream(mediaItem)) ?: routeStream(mediaId)).also { stream ->
                            if (stream != null) playingStreams[mediaId] = stream else playingStreams.remove(mediaId)
                        }
                    },
                    onSourceResolved = resolved@{ mediaId, source ->
                        if (preResolved?.mediaId == mediaId && preResolved.stream.source == source) return@resolved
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
            // the renderer tells the router and precision sink which file each song is, so float is only asked for above 16 bit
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
                val passRouter = PassRouterSink(precisionSink, PassSink(audioPass), audioPass, inspector).also { router = it }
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
                // prefer standard decoders over oem vendor ones for flac and alac so 16 and 24 bit files don't distort with float output
                val audioCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                    val decoders = mediaCodecSelector.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                    val ffmpegHandles = runCatching { FfmpegLibrary.isAvailable() && FfmpegLibrary.supportsFormat(mimeType) }.getOrDefault(false)
                    com.mochyy.mochymusic.playback.audio.AudioDecoderPolicy.selectDecoders(mimeType, decoders, ffmpegHandles)
                }
                // audio pass's native mode decodes flac with mochy's own libflac, so it goes first; any other time it steps aside
                out.add(object : com.mochyy.mochymusic.playback.audio.flac.NativeFlacRenderer(eventHandler, eventListener, audioSink, { audioPass.nativeDecoding }) {
                    override fun onSourceFormat(format: Format) {
                        songs?.sourceFormat = format
                        prec?.sourceFormat = format
                    }

                    override fun getDurationToProgressUs(positionUs: Long, elapsedRealtimeUs: Long): Long {
                        val base = super.getDurationToProgressUs(positionUs, elapsedRealtimeUs)
                        return if (wantsFinePosition()) minOf(base, PositionWakeUs) else base
                    }
                })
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
            // a first choice decoder failing to start, like a vendor flac decoder on 24 bit, moves on to the next one instead of failing the song
            setEnableDecoderFallback(true)
        }

    override fun onPlaybackStatsReady(
        eventTime: AnalyticsListener.EventTime,
        playbackStats: PlaybackStats,
    ) {
        val mediaItem = eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem
        val heardMs = playbackStats.totalPlayTimeMs + (carriedPlayTimeMs.remove(mediaItem.mediaId) ?: 0L)
        val historyDurationMs = dataStore[HistoryDuration]?.times(1000f) ?: 30000f

        if (heardMs >= historyDurationMs &&
            !dataStore.get(PauseListenHistoryKey, false)
        ) {
            database.query {
                incrementTotalPlayTime(mediaItem.mediaId, heardMs)
                try {
                    insert(
                        Event(
                            songId = mediaItem.mediaId,
                            timestamp = LocalDateTime.now(),
                            playTime = heardMs,
                        ),
                    )
                } catch (_: SQLException) {
                }
            }
            val meta = mediaItem.metadata
            if (meta != null) {
                serviceSyncEngine.recordLocalPlay(meta, heardMs)
            } else {
                scope.launch(Dispatchers.IO) {
                    database.song(mediaItem.mediaId).firstOrNull()?.toMediaMetadata()?.let { dbMeta ->
                        serviceSyncEngine.recordLocalPlay(dbMeta, heardMs)
                    }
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
    private fun saveQueueToDisk(onlyChanges: Boolean = false, allowDuringClose: Boolean = false): Job? {
        if (queueDismissedByUser) return null
        if (closingFromTaskRemoval && !allowDuringClose) return null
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

            // which songs the user queued by hand, kept in a separate file so older saves can still read the queue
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
                // the user's volume, not the live one that is 0 when muted, so the app doesn't start silent next launch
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
                queueDiscardJob?.join()
                queueSaveMutex.withLock {
                    if (queueDismissedByUser) return@withLock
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
        preloader.close()
        qualityUpgrader.cancel()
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
        if (queueDismissedByUser) {
            kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                queueSaveMutex.withLock { clearPersistedQueueFiles() }
            }
        }
        if (dataStore.get(PersistentQueueKey, true) && !queueSavedForTaskRemoval && !queueDismissedByUser) {
            saveQueueToDisk(allowDuringClose = true)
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
        if (!sessionReleasedForTaskRemoval) mediaSession.release()
        mediaLibrarySessionCallback.release()
        secondaryPlayer?.let { sec ->
            unwatchSecondary()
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
        playReporter.release()
        scope.cancel()

        player.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = super.onBind(intent) ?: binder

    private var closingFromTaskRemoval = false
    private var queueSavedForTaskRemoval = false
    private var sessionReleasedForTaskRemoval = false

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (dataStore.get(StopPlaybackOnTaskRemovedKey, false)) {
            closingFromTaskRemoval = true
            scope.launch {
                try {
                    player.pause()
                    queueDiscardJob?.join()
                    if (dataStore.get(PersistentQueueKey, true)) {
                        queueSavedForTaskRemoval = saveQueueToDisk(allowDuringClose = true)?.let { it.join(); true } ?: false
                    }
                } finally {
                    player.stop()
                    // This service owns a controller bound to itself. Release it before stopSelf,
                    // otherwise its own binding keeps the service (and process) alive.
                    selfControllerFuture?.let { runCatching { MediaController.releaseFuture(it) } }
                    selfControllerFuture = null
                    runCatching { mediaSession.release() }
                        .onSuccess { sessionReleasedForTaskRemoval = true }
                    runCatching {
                        if (android.os.Build.VERSION.SDK_INT >= 24) {
                            stopForeground(STOP_FOREGROUND_REMOVE)
                        } else {
                            @Suppress("DEPRECATION")
                            stopForeground(true)
                        }
                    }
                    stopSelf()
                }
            }
        } else {
            super.onTaskRemoved(rootIntent)
        }
    }

    // every player the session is handed keeps the car's lyric wrapper, a crossfade's new player used to come without it and the lyrics left the car for good
    private fun sessionPlayer(base: ExoPlayer): CarLyricsPlayer =
        CarLyricsPlayer(TransportFadingPlayer(base, transport, audioPass)).also { carLyrics?.attach(it) }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (closingFromTaskRemoval) return START_NOT_STICKY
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
        // skip the once-a-second tick when no ticking widget is placed or the screen is off (ACTION_SCREEN_ON restarts it)
        if (!widgetManager.hasTickingWidgets || powerManager?.isInteractive == false) {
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
        val songData = currentSong.value ?: return
        val songId = songData.song.id
        scope.launch(Dispatchers.IO) {
            val resolved = com.mochyy.mochymusic.backend.ServiceLinkResolver.resolvePreferredSongLink(
                this@MusicService,
                songData.toMediaMetadata(),
            ) ?: "https://music.youtube.com/watch?v=$songId"
            withContext(Dispatchers.Main) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, resolved)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(Intent.createChooser(shareIntent, null).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        }
    }

    suspend fun getStreamUrl(mediaId: String): String? {
        return withContext(Dispatchers.IO) {
            try {
                CatalogBackend.resolveAudioStream(
                    videoId = mediaId,
                    quality = audioQuality.name,
                    networkMetered = connectivityManager.isActiveNetworkMetered,
                ).getOrNull()?.streamUrl
            } catch (e: Exception) {
                timber.log.Timber.e(e, "Failed to get stream URL for Cast")
                null
            }
        }
    }

    data class CastStream(
        val url: String,
        val mimeType: String,
        val headers: Map<String, String> = emptyMap(),
        val contentLength: Long = -1L,
        val client: String = "",
    )

    suspend fun getCastStream(mediaId: String, preferMp4: Boolean = true): CastStream? = withContext(Dispatchers.IO) {
        try {
            CatalogBackend.resolveAudioStream(
                videoId = mediaId,
                quality = audioQuality.name,
                networkMetered = connectivityManager.isActiveNetworkMetered,
                preferMp4 = preferMp4,
            ).getOrNull()?.let { data ->
                CastStream(
                    url = data.streamUrl,
                    mimeType = data.mimeType.substringBefore(';').trim().ifBlank { "audio/mp4" },
                    headers = data.headers,
                    contentLength = data.contentLength ?: -1L,
                    client = data.clientName,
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
            qualityUpgrader.cancel()
            crossmixDirector.onUserSeek()
            scheduleCrossfade()
        }
        // this comes before the song change itself, the last moment the old song's real end spot is known
        val sameSong = reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION &&
            oldPosition.mediaItemIndex == newPosition.mediaItemIndex
        playReporter.onJump(oldPosition.positionMs, newPosition.positionMs, sameSong)
        if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) noteEarlyEnd(oldPosition)
    }

    // a streamed song that moved on by itself well before its length is written to the playback log, so a cut short stream can be told from a real end
    private fun noteEarlyEnd(oldPosition: Player.PositionInfo) {
        val item = oldPosition.mediaItem ?: return
        val lengthMs = (item.metadata?.duration ?: 0) * 1000L
        if (lengthMs <= 0L || lengthMs - oldPosition.positionMs <= EARLY_END_SLACK_MS || playsOffline(item)) return
        com.mochyy.mochymusic.utils.PlaybackLogManager.log(
            com.mochyy.mochymusic.utils.PlaybackLogLevel.WARNING,
            "Ended early at ${com.mochyy.mochymusic.utils.makeTimeString(oldPosition.positionMs)} of ${com.mochyy.mochymusic.utils.makeTimeString(lengthMs)}",
            item.mediaId,
        )
    }

    private fun scheduleCrossfade() {
        if (qualityUpgradeReserved) return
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
        val outgoingPlayer = player
        crossfadeTriggerJob = scope.launch {
            // Local files can also buffer or wait for an AudioTrack. Stage every source,
            // using the existing preparation window, before either audible ramp starts.
            val leadMs = minOf(delayMs, maxOf(CrossfadePrepareLeadMs, effectiveDuration.toLong() + 3_000L).coerceAtMost(30_000L))
            delay(delayMs - leadMs)
            var staged: ExoPlayer? = null
            val originalPauseAtEnd = outgoingPlayer.pauseAtEndOfMediaItems
            val endListener = object : Player.Listener {
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!originalPauseAtEnd && !playWhenReady &&
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                        player === outgoingPlayer && !queueDismissedByUser && !sleepTimer.pauseWhenSongEnd
                    ) {
                        // Preparation missed its deadline: allow the original queue to continue.
                        outgoingPlayer.pauseAtEndOfMediaItems = false
                        outgoingPlayer.play()
                    }
                }
            }
            outgoingPlayer.addListener(endListener)
            try {
                if (leadMs > 0 && player === outgoingPlayer && player.isPlaying && player.currentMediaItem?.mediaId == targetMediaId &&
                    player.nextMediaItemIndex == nextIdx && secondaryPlayer == null && !sleepTimer.pauseWhenSongEnd &&
                    player.duration - player.currentPosition > effectiveDuration.toLong() + 1_000L
                ) {
                    // Set this before the outgoing renderer can read the next period.
                    // Setting it at promotion can force Media3 to flush/seek mid-overlap.
                    outgoingPlayer.pauseAtEndOfMediaItems = true
                    // A manual fade may last twenty seconds. Give only its staged player
                    // enough room to buffer that overlap before it becomes audible.
                    val fadeSeconds = (effectiveDuration / 1000f).toInt().coerceAtLeast(1)
                    val incoming = createExoPlayer(
                        publish = false,
                        targetBufferBytes = (6 + fadeSeconds).coerceAtMost(32) * 1024 * 1024,
                    )
                    staged = incoming
                    secondaryPlayer = incoming
                    watchSecondary(incoming)
                    val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
                    incoming.setMediaItems(items)
                    copyPlayOrder(from = player, to = incoming)
                    incoming.seekTo(nextIdx, 0L)
                    incoming.playbackParameters = player.playbackParameters
                    incoming.volume = 0f
                    incoming.repeatMode = player.repeatMode
                    incoming.shuffleModeEnabled = player.shuffleModeEnabled
                    incoming.prepare()
                }
                if (leadMs > 0) delay(leadMs)
                if (isActive && player === outgoingPlayer && player.isPlaying && player.currentMediaItem?.mediaId == targetMediaId &&
                    player.nextMediaItemIndex == nextIdx && !sleepTimer.pauseWhenSongEnd
                ) {
                    val ready = staged
                    if (ready != null && secondaryPlayer === ready) {
                        // READY/isPlaying alone can mean less than a second is buffered. The
                        // incoming track then underruns halfway through the two-player fade.
                        val requiredBufferMs = minOf(
                            effectiveDuration.toLong() + CrossfadeReadyMarginMs,
                            ready.duration.takeIf { it > 0L } ?: Long.MAX_VALUE,
                        )
                        val buffered = withTimeoutOrNull(500L) {
                            while (secondaryPlayer === ready &&
                                (ready.playbackState != Player.STATE_READY || ready.totalBufferedDuration < requiredBufferMs)
                            ) delay(40L)
                            secondaryPlayer === ready
                        } == true
                        val remainingMs = player.duration - player.currentPosition
                        if (buffered && remainingMs > CrossfadeReadyMarginMs) {
                            ready.playWhenReady = true
                        }
                        // Keep the outgoing song active if the incoming source cannot sustain
                        // the overlap; its own queue can then continue without a short cut.
                        if (buffered && remainingMs > CrossfadeReadyMarginMs &&
                            awaitCrossfadePlayback(ready, remainingMs - CrossfadeReadyMarginMs) &&
                            player === outgoingPlayer && player.isPlaying && player.currentMediaItem?.mediaId == targetMediaId &&
                            player.nextMediaItemIndex == nextIdx && secondaryPlayer === ready
                        ) {
                            val fadeMs = minOf(effectiveDuration.toLong(), player.duration - player.currentPosition)
                            if (fadeMs >= minOf(effectiveDuration.toLong(), 2_000L)) performCrossfadeSwap(fadeMs)
                        }
                    }
                }
            } finally {
                runCatching { outgoingPlayer.removeListener(endListener) }
                if (player === outgoingPlayer) {
                    outgoingPlayer.pauseAtEndOfMediaItems = originalPauseAtEnd
                }
                val unused = staged
                if (unused != null && secondaryPlayer === unused && player !== unused) {
                    secondaryPlayer = null
                    unwatchSecondary()
                    CrossmixHost().discard(unused)
                }
            }
        }
    }

    private suspend fun awaitCrossfadePlayback(incoming: ExoPlayer, timeoutMs: Long): Boolean {
        if (secondaryPlayer !== incoming) return false
        if (incoming.isPlaying) return true
        val started = kotlinx.coroutines.CompletableDeferred<Boolean>()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) started.complete(true)
            }

            override fun onPlayerError(error: PlaybackException) {
                started.complete(false)
            }
        }
        incoming.addListener(listener)
        return try {
            if (secondaryPlayer !== incoming) false
            else if (incoming.isPlaying) true
            else withTimeoutOrNull(timeoutMs) { started.await() } == true
        } finally {
            incoming.removeListener(listener)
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
        qualityUpgrader.cancel()
        crossfadeTriggerJob?.cancel()
        crossfadeTo(target, blendLengthMs(), skipCurve = true)
        return true
    }

    // a song tapped in the queue or swiped back to blends in the same way; it may not be fetched ahead, so the old song plays on until it starts
    private fun blendJump(index: Int): Boolean {
        if (!canBlendSkip() || index == C.INDEX_UNSET || index >= player.mediaItemCount || index == player.currentMediaItemIndex) return false
        qualityUpgrader.cancel()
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

    // One preload coordinator for every provider, sharing the player's cache and queue order.
    private fun prefetchNeighbours() {
        preloader.refresh()
    }

    private inner class PreloadHost : Preloader.Host {
        override val scope: CoroutineScope get() = this@MusicService.scope
        override fun currentId(): String? = player.currentMediaItem?.mediaId
        override fun upcoming(count: Int): List<Preloader.Song> {
            val ahead = upcomingIndices(count).map { index ->
                val item = player.getMediaItemAt(index)
                Preloader.Song(item.mediaId, item.metadata?.duration?.takeIf { it > 0 })
            }
            // Preserve the existing blended-back warmup, within the same bounded worker.
            val previous = player.previousMediaItemIndex
            if (!skipBlend || previous !in 0 until player.mediaItemCount || previous == player.currentMediaItemIndex) return ahead
            val item = player.getMediaItemAt(previous)
            return ahead + Preloader.Song(item.mediaId, item.metadata?.duration?.takeIf { it > 0 }, previous = true)
        }
        override suspend fun playerHasPriority(): Boolean = withContext(Dispatchers.Main) {
            !player.isPlaying || player.isLoading || player.playbackState != Player.STATE_READY ||
                isCrossfading || crossmixDirector.isArmingOrRunning || qualityUpgradeReserved || secondaryPlayer?.isLoading == true
        }
        override suspend fun onPhone(id: String): Boolean =
            onThePhone(id) || database.song(id).first()?.song?.isLocal == true
        override suspend fun resolve(id: String, onResolving: suspend (String) -> Unit) =
            sourceModules.preloadRoute(trackQueryOf(id), recentFailures(id), onResolving)
        override suspend fun lyrics(id: String) {
            if (dataStore.get(com.mochyy.mochymusic.constants.PreloadLyricsEnabledKey, false)) preloadUpcomingLyrics(id)
        }
        override fun forced(id: String) = forcedRoutes.containsKey(id)
        override fun source(id: String, route: com.mochyy.mochymusic.modules.SourceModules.Route.Module?): Pair<String, DataSource> {
            val key = if (route == null) id else moduleCacheKey(id, route.module.info.id, route.stream).also {
                moduleStreamHeaders[it] = route.stream.headers
            }
            return key to createDataSourceFactory(preloading = true).createDataSource()
        }
    }

    private suspend fun preloadUpcomingLyrics(mediaId: String) {
        if (com.mochyy.mochymusic.utils.OfflineMode.isOn) return
        if (database.lyrics(mediaId).first()?.stillStands() == true) return
        val metadata = withContext(Dispatchers.Main) { player.findNextMediaItemById(mediaId)?.metadata } ?: return
        val found = kotlinx.coroutines.withTimeoutOrNull(10_000L) { lyricsHelper.getLyrics(metadata) } ?: return
        if (found.provider != com.mochyy.mochymusic.lyrics.LyricsHelper.NoConnectionProvider) {
            database.query { upsert(LyricsEntity.fromLookup(mediaId, found.lyrics, found.provider)) }
        }
    }

    // only songs youtube plays get their start fetched ahead: a source module's stream is found and cached its own way
    private fun canFetchAhead(): Boolean =
        !com.mochyy.mochymusic.utils.OfflineMode.isOn &&
            (sourceModules.order.value.firstOrNull { sourceModules.isUsableForStream(it) } == com.mochyy.mochymusic.modules.SourceModules.YouTubeId ||
                (fastStartAllowed() && canFastStart(emptySet())))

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

    // A local room can warm its announced next track using the same cache as ordinary playback.
    fun warmRoomNext(mediaId: String) {
        scope.launch(Dispatchers.IO) { runCatching { warmStart(mediaId) } }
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

        crossfadePrepareJob?.cancel()
        secondaryPlayer?.let { old ->
            secondaryPlayer = null
            unwatchSecondary()
            CrossmixHost().discard(old)
        }
        val outgoing = player
        val outgoingId = outgoing.currentMediaItem?.mediaId
        secondaryPlayer = createExoPlayer(publish = false)
        val secPlayer = secondaryPlayer!!
        watchSecondary(secPlayer)

        load(secPlayer)
        secPlayer.playbackParameters = outgoing.playbackParameters
        secPlayer.volume = 0f
        secPlayer.repeatMode = savedRepeatMode
        secPlayer.shuffleModeEnabled = savedShuffleEnabled
        // armed before it decodes a thing, so the new song's very first note already comes in through the effect
        val incomingFx = if (skipCurve) armBlend(secPlayer, CrossmixRole.Incoming, durationMs) else null
        secPlayer.prepare()
        secPlayer.playWhenReady = true
        crossfadePrepareJob = scope.launch {
            try {
                // prepare() is asynchronous. Keep the old song playing until the incoming
                // player has actually begun, or abandon this transition without a silent swap.
                if (awaitCrossfadePlayback(secPlayer, CrossfadeStartWaitMs) &&
                    player === outgoing && outgoing.currentMediaItem?.mediaId == outgoingId &&
                    secondaryPlayer === secPlayer && !queueDismissedByUser
                ) {
                    performCrossfadeSwap(durationMs, skipCurve, incomingFx)
                }
            } finally {
                if (secondaryPlayer === secPlayer) {
                    secondaryPlayer = null
                    unwatchSecondary()
                    CrossmixHost().discard(secPlayer)
                }
                if (crossfadePrepareJob === currentCoroutineContext()[Job]) crossfadePrepareJob = null
            }
        }
    }

    // gives the player taking over the same shuffle order so a crossfade doesn't reshuffle and bring played songs back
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
        nextPlayer.currentMediaItem?.mediaId?.let { id ->
            StreamFacts.selectedAudio(nextPlayer.currentTracks)?.let { recordDecodedFormat(id, it) }
        }
        secondaryPlayer = null
        announceEffectSession(nextPlayer.audioSessionId, open = true)

        fadingPlayer?.removeListener(this)
        fadingPlayer?.removeListener(sleepTimer)
        // Scheduled Auto/Manual fades already armed this before preparing the incoming
        // track. Reapplying it here can flush a renderer that has read the next period.
        if (skipCurve) fadingPlayer?.pauseAtEndOfMediaItems = true

        crossfadePairListener?.let { (p, l) -> runCatching { p.removeListener(l) } }
        val pairListener = object : Player.Listener {
            // only the listener's own pause and play move both songs together: the new song stalling while it loads used to pause the old one too, a cut or a hitch right as the fade began
            private fun follow() {
                val out = currentPlayer
                if (!isCrossfading || player !== nextPlayer || fadingPlayer !== out) {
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

        unwatchSecondary()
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
            // however it ends the old player goes and the flag comes down, or crossmix thinks a plain crossfade is still running
            try {
                rampCrossfade(currentPlayer, nextPlayer, durationMs, skipCurve, incomingFx)
            } finally {
                if (player === nextPlayer && fadingPlayer === currentPlayer) {
                    runCatching {
                        currentPlayer.volume = 0f
                        nextPlayer.volume = targetVolume()
                    }
                    runCatching { cleanupCrossfade() }
                    isCrossfading = false
                    if (!queueDismissedByUser) runCatching { scheduleCrossfade() }
                }
                if (crossfadeJob === currentCoroutineContext()[Job]) crossfadeJob = null
            }
        }
    }

    // the two volume ramps of a crossfade, stepped every frame by the time the new song has really played; [incomingFx] is the new song's layered effect, armed before it started
    private suspend fun rampCrossfade(outgoing: ExoPlayer, incoming: ExoPlayer, durationMs: Long, skipCurve: Boolean, incomingFx: CrossmixTransitionAudioProcessor?) {
        val startVolume = runCatching { outgoing.volume }.getOrDefault(1f)
        val frameMs = if (!skipCurve && resolvedSourceIds[incoming.currentMediaItem?.mediaId] ==
            com.mochyy.mochymusic.module.jiosaavn.JioSaavnModule.Id) JioCrossfadeFrameMs else CrossfadeFrameMs
        // the old song carries on until the new one is really heard, and a new song that never starts only gets so long
        val started = withTimeoutOrNull(CrossfadeStartWaitMs) {
            while (currentCoroutineContext().isActive && !incoming.isPlaying) delay(frameMs)
            true
        }
        // still silent after the wait: the ramp below would sit at zero heard time forever, so the cleanup takes over now
        if (started == null) return
        // the new song in a format the renderer can't mix plays by untouched, so its volume brings it in instead
        val inFx = incomingFx?.takeIf { it.canRender && !it.idle }
        if (inFx == null) incomingFx?.clear()
        // the old song's effect starts the moment the new one is heard, so both sides move on one clock for the whole length
        val outFx = outgoing.takeIf { skipCurve }?.let { armBlend(it, CrossmixRole.Outgoing, durationMs) }
        // stepped every frame by the new song's own position, fixed steps sounded like the volume jumping and the wall clock started before audio did
        var heardMs = 0L
        var lastClock = android.os.SystemClock.elapsedRealtime()
        var lastPosition = incoming.currentPosition
        var bufferingCover = 0f
        var stalledSince = 0L
        while (currentCoroutineContext().isActive && (heardMs < durationMs || bufferingCover > 0f)) {
            delay(frameMs)
            val now = android.os.SystemClock.elapsedRealtime()
            if (player !== incoming || fadingPlayer !== outgoing) break
            val position = incoming.currentPosition
            val wallMs = now - lastClock
            val movedMs = position - lastPosition
            val speed = incoming.playbackParameters.speed.takeIf { it > 0f } ?: 1f
            val incomingStalled = incoming.playWhenReady && !incoming.isPlaying && outgoing.isPlaying
            if (incoming.playWhenReady && !incoming.isPlaying) {
                if (stalledSince == 0L) stalledSince = now
                if (now - stalledSince >= CrossfadeStartWaitMs) break
            } else stalledSince = 0L
            // A short provider/decoder stall must not leave both songs inaudible halfway
            // through a plain fade. Ease the outgoing song back in until the new one plays.
            val coverStep = (wallMs.toFloat() / 180f).coerceIn(0f, 1f)
            bufferingCover = if (incomingStalled) (bufferingCover + coverStep).coerceAtMost(1f)
                else (bufferingCover - coverStep).coerceAtLeast(0f)
            heardMs += when {
                !incoming.isPlaying -> 0L
                // the ordinary case: as far as the song really got, at the speed it plays at
                movedMs in 0..(wallMs * 4 + 250) -> (movedMs / speed).toLong()
                // a seek or another song picked mid-fade: the clock carries it on
                else -> wallMs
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
                // the new song fades up to the volume it should have now, starting from the old one's ended at 0 or a fifth when muted or ducked
                incoming.volume = targetVolume() * inGain.toFloat() * (1f - bufferingCover)
                outgoing.volume = startVolume * maxOf(outGain.toFloat(), bufferingCover)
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
        val old = fadingPlayer
        fadingPlayer = null
        old?.let { fading ->
            runCatching { announceEffectSession(fading.audioSessionId, open = false) }
            runCatching { fading.stop() }
            runCatching { fading.clearMediaItems() }
            runCatching { fading.release() }
            playerCrossmixProcessors.remove(fading)
            playerSilenceProcessors.remove(fading)
            playerReplayGain.remove(fading)
            playerTrackLevels.remove(fading)
            playerSpectra.remove(fading)
            playerInspectors.remove(fading)
            runCatching { unregisterEqualizer(fading) }
        }
        fadingLoudnessEnhancer?.runCatching { release() }
        fadingLoudnessEnhancer = null
        isCrossfading = false
        updateFinePositionWake()
        if (!queueDismissedByUser) {
            sleepTimer.notifySongTransition()
            prefetchNeighbours()
        }
    }

    private fun unregisterEqualizer(player: Player) {
        playerEqProcessors.remove(player)?.let { equalizerService.removeAudioProcessor(it) }
    }

    // the decoder's format for the song, a module's own codec name wins and youtube's record fills in what's missing
    private fun recordDecodedFormat(mediaId: String, format: androidx.media3.common.Format) {
        val codec = StreamFacts.codecOf(format.sampleMimeType, format.codecs)
        val sampleRate = format.sampleRate.takeIf { it > 0 }
        streamFacts.update { all ->
            val old = all[mediaId]
            val merged = if (old?.fromModule == true) {
                old.copy(codec = codec ?: old.codec, sampleRate = sampleRate ?: old.sampleRate)
            } else StreamFacts(codec = codec, sampleRate = sampleRate)
            // HE-AAC's container can give its core's rate; the decoder plays it at twice that
            val facts = if (merged.codec == "HE-AAC" && (merged.sampleRate ?: 0) in 1..24_000) {
                merged.copy(sampleRate = merged.sampleRate!! * 2)
            } else merged
            if (facts == old) all else all + (mediaId to facts)
        }
    }

    /** The decoder has not confirmed this new stream yet. */
    private fun forgetModuleFacts(mediaId: String) {
        streamFacts.update { all -> all + (mediaId to StreamFacts()) }
    }

    private fun resetStreamStatistics(mediaId: String) {
        playerInspectors[player]?.resetForStream(mediaId)
        streamFacts.update { it + (mediaId to StreamFacts()) }
        _playingFrom.update { it - mediaId }
    }

    // providers that failed on this song lately, forgotten after a while or one slow answer sent the song to youtube forever
    private fun recentFailures(mediaId: String): Set<String> {
        val at = failedSourcesAt[mediaId]
        if (at != null && System.currentTimeMillis() - at > FailedSourceMemoryMs) {
            failedSources.remove(mediaId)
            failedSourcesAt.remove(mediaId)
        }
        return failedSources[mediaId].orEmpty()
    }

    // a song's own file or download plays from there and never looks online, or a module ahead of youtube streamed it instead
    private suspend fun deviceStream(mediaItem: androidx.media3.common.MediaItem): com.mochyy.mochymusic.playback.custom.CustomStreamResult? {
        val mediaId = mediaItem.mediaId
        val uri = mediaItem.localConfiguration?.uri
        val file = when {
            uri?.scheme == "content" || uri?.scheme == "file" -> uri.toString()
            // an imported file queued by id only would otherwise be looked up on youtube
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

    // the first provider in the order that is on, hasn't failed on this song and has it, null hands it to the backend and none left throws
    private suspend fun routeStream(mediaId: String): com.mochyy.mochymusic.playback.custom.CustomStreamResult? {
        // offline no provider is asked, the song plays if cached and is skipped if not, imported files are never looked for online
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
        preloader.takeStream(mediaId)
            ?.takeIf { it.module.info.id !in skip }
            ?.let { return moduleStream(mediaId, it.module, it.stream) }
        if (fastStartAllowed() && canFastStart(skip) && !forcedRoutes.containsKey(mediaId)) {
            reusableUpgrade(mediaId, skip)?.let { return it }
            return youTubeRoute(mediaId)
        }
        // songs that only YouTube has (and the common case of YouTube first) need no lookup
        val first = sourceModules.order.value.firstOrNull { it !in skip && sourceModules.isUsableForStream(it) }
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
                    youTube !in skip && sourceModules.isUsableForStream(youTube) -> youTubeRoute(mediaId)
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
        // The source may resolve after onMediaItemTransition on a gapless change. The director
        // waits for audible playback before swapping, so start its lookup as soon as this
        // source belongs to the current item, independently of the player's UI or play state.
        if (fastStartAllowed()) scope.launch(Dispatchers.Main.immediate) { maybeStartQualityUpgrade(mediaId) }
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
        val cacheKey = moduleCacheKey(mediaId, module.info.id, stream)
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

    private fun moduleCacheKey(mediaId: String, providerId: String, stream: com.mochyy.mochymusic.module.SourceStream): String {
        val variant = listOf(stream.matched.id, stream.codec, stream.sampleRateHz, stream.qualityLabel).hashCode()
        return "$ModuleCacheKeyPrefix$providerId|$variant|$mediaId"
    }

    private fun notePlayingFrom(mediaId: String, from: PlayingFrom) {
        _playingFrom.update { if (it[mediaId] == from) it else it + (mediaId to from) }
    }

    private fun fastStartAllowed(): Boolean =
        fastStartUpgrade && !com.mochyy.mochymusic.utils.OfflineMode.isOn &&
            !com.mochyy.mochymusic.utils.DataSaver.isActive(this) &&
            castConnectionHandler?.isCasting?.value != true &&
            audioPass.status.value !is AudioPass.Status.Playing

    private fun upgradeMissedRecently(mediaId: String): Boolean =
        upgradeMissedAt[mediaId]?.let { System.currentTimeMillis() - it < QualityAutoUpgrade.MissedMemoryMs } == true

    private fun canFastStart(skip: Set<String>): Boolean {
        val youTube = com.mochyy.mochymusic.modules.SourceModules.YouTubeId
        if (youTube in skip || !sourceModules.isUsableForStream(youTube)) return false
        return sourceModules.order.value.takeWhile { it != youTube }.any { id ->
            val module = sourceModules.module(id)
            id !in skip && module != null && sourceModules.isUsableForStream(id) &&
                QualityAutoUpgrade.isLosslessConfigured(module, sourceModules.playbackPicks(id, module))
        }
    }

    private fun reusableUpgrade(mediaId: String, skip: Set<String>): com.mochyy.mochymusic.playback.custom.CustomStreamResult? {
        val found = upgradedStreams[mediaId] ?: return null
        // Conductor's URL is a short-lived play grant. Reuse the catalog match in the module,
        // but request a fresh audio URL on every revisit instead of replaying an expired link.
        if (found.providerId == com.mochyy.mochymusic.module.monochrome.MonochromeModule.Id) {
            upgradedStreams.remove(mediaId)
            return null
        }
        val module = sourceModules.module(found.providerId)
        if (System.currentTimeMillis() - found.at >= QualityAutoUpgrade.UpgradedMemoryMs || module == null ||
            found.providerId in skip || !sourceModules.isUsableForStream(found.providerId)
        ) {
            upgradedStreams.remove(mediaId)
            return null
        }
        return moduleStream(mediaId, module, found.stream)
    }

    private fun noteCachedYouTubeSource(mediaId: String) {
        if (_playingFrom.value[mediaId]?.providerId != com.mochyy.mochymusic.modules.SourceModules.YouTubeId) {
            youTubeRoute(mediaId)
        }
    }

    private fun maybeStartQualityUpgrade(mediaId: String) {
        // Start finding while the song buffers. The director itself waits until the source
        // is audible and a second player can be prepared before touching playback.
        if (!fastStartAllowed() || player.currentMediaItem?.mediaId != mediaId ||
            !player.playWhenReady ||
            (resolvedSourceIds[mediaId] ?: _playingFrom.value[mediaId]?.providerId) !=
                com.mochyy.mochymusic.modules.SourceModules.YouTubeId ||
            forcedRoutes.containsKey(mediaId) ||
            upgradeMissedRecently(mediaId)
        ) return
        qualityUpgrader.start(mediaId)
    }

    // Media3 may keep isPlaying true across a gapless transition and resolve the new
    // source after its item callback. This belongs to the service, including in background.
    private fun scheduleQualityUpgradeCheck() {
        qualityCheckJob?.cancel()
        val mediaId = player.currentMediaItem?.mediaId ?: return
        qualityCheckJob = scope.launch {
            delay(250L)
            maybeStartQualityUpgrade(mediaId)
        }
    }

    private suspend fun findBetterCopy(mediaId: String): QualityUpgradeDirector.Found? {
        val skip = recentFailures(mediaId) + upgradeRejectedProviders[mediaId].orEmpty()
        val youTube = com.mochyy.mochymusic.modules.SourceModules.YouTubeId
        if (sourceModules.order.value.takeWhile { it != youTube }.none { id ->
                id !in skip && sourceModules.isUsableForStream(id) && sourceModules.module(id) != null
            }) {
            com.mochyy.mochymusic.utils.PlaybackLogManager.log(
                com.mochyy.mochymusic.utils.PlaybackLogLevel.INFO, "No enabled provider ahead of YouTube", mediaId,
            )
            return null
        }
        val track = trackQueryOf(mediaId) ?: run {
            com.mochyy.mochymusic.utils.PlaybackLogManager.log(
                com.mochyy.mochymusic.utils.PlaybackLogLevel.INFO, "No song metadata for provider search", mediaId,
            )
            return null
        }
        val from = streamFacts.value[mediaId]?.codec ?: "OPUS"
        val audibleBitrate = withContext(Dispatchers.Main) {
            player.audioFormat?.bitrate?.takeIf { player.currentMediaItem?.mediaId == mediaId && it > 0 }
        }
        val route = sourceModules.route(track, skip, acceptStream = { id, stream ->
            val codec = QualityAutoUpgrade.codecOf(stream)
            val sameRecording = stream.matched.confidence >= 0.68f &&
                QualityAutoUpgrade.durationMatches(track.durationMs ?: 0L, stream.matched.durationMs ?: 0L)
            // Conductor can return a playable lossy fallback. Keep looking for JioSaavn or
            // the next installed module instead of presenting that copy as lossless.
            val jioBetterAac = id == com.mochyy.mochymusic.module.jiosaavn.JioSaavnModule.Id &&
                codec == "AAC" && from.equals("AAC", ignoreCase = true) &&
                (stream.qualityLabel.filter(Char::isDigit).toIntOrNull() ?: 0) * 1000 > (audibleBitrate ?: Int.MAX_VALUE)
            sameRecording && (codec != from.uppercase() || jioBetterAac) &&
                (id != com.mochyy.mochymusic.module.monochrome.MonochromeModule.Id ||
                    codec in setOf("FLAC", "ALAC", "PCM"))
        }) as? com.mochyy.mochymusic.modules.SourceModules.Route.Module ?: run {
            com.mochyy.mochymusic.utils.PlaybackLogManager.log(
                com.mochyy.mochymusic.utils.PlaybackLogLevel.INFO, "Providers did not return a compatible copy", mediaId,
            )
            return null
        }
        val to = QualityAutoUpgrade.codecOf(route.stream)
        if (to.equals(from, ignoreCase = true) && route.module.info.id != com.mochyy.mochymusic.module.jiosaavn.JioSaavnModule.Id) return null
        val sameCodec = to.equals(from, ignoreCase = true)
        return QualityUpgradeDirector.Found(mediaId, route.module.info.id, route.module.info.name, route.stream,
            if (sameCodec && audibleBitrate != null) "${QualityAutoUpgrade.spoken(from)} ${audibleBitrate / 1000} kbps"
            else QualityAutoUpgrade.spoken(from),
            if (sameCodec) route.stream.qualityLabel else QualityAutoUpgrade.spoken(to))
    }

    private fun upgradeStreamResult(found: QualityUpgradeDirector.Found): com.mochyy.mochymusic.playback.custom.CustomStreamResult {
        val key = moduleCacheKey(found.mediaId, found.providerId, found.stream)
        moduleStreamHeaders[key] = found.stream.headers
        return com.mochyy.mochymusic.playback.custom.CustomStreamResult(
            streamUrl = found.stream.url,
            isHls = found.stream.format == com.mochyy.mochymusic.module.StreamFormat.Hls,
            isDash = found.stream.format == com.mochyy.mochymusic.module.StreamFormat.Dash,
            source = "${found.providerName} · ${found.stream.qualityLabel}",
            widevineLicense = (found.stream.drm as? com.mochyy.mochymusic.module.StreamDrm.Widevine)?.license,
            cacheKey = key,
        )
    }

    private fun createUpgradeStandby(found: QualityUpgradeDirector.Found, positionMs: Long): ExoPlayer {
        val standby = createExoPlayer(publish = false,
            mediaSourceFactory = createMediaSourceFactory(PreResolvedStream(found.mediaId, upgradeStreamResult(found))))
        val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
        standby.setMediaItems(items, player.currentMediaItemIndex, positionMs)
        copyPlayOrder(player, standby)
        standby.repeatMode = player.repeatMode
        standby.shuffleModeEnabled = player.shuffleModeEnabled
        standby.playbackParameters = player.playbackParameters
        standby.volume = 0f
        standby.playWhenReady = false
        standby.prepare()
        return standby
    }

    private fun promoteUpgrade(standby: ExoPlayer, outgoing: ExoPlayer, found: QualityUpgradeDirector.Found) {
        isCrossfading = true
        fadingPlayer = outgoing
        player = standby
        _playerFlow.value = standby
        outgoing.removeListener(this)
        outgoing.removeListener(sleepTimer)
        outgoing.pauseAtEndOfMediaItems = true
        standby.addListener(this)
        standby.addListener(sleepTimer)
        sleepTimer.player = standby
        announceEffectSession(standby.audioSessionId, open = true)
        runCatching { (mediaSession as MediaSession).player = wrapSessionPlayer(standby) }
            .onFailure { Timber.tag(TAG).e(it, "Could not transfer media session to upgraded player") }
        val id = found.mediaId
        playerStats.remove(outgoing)?.let { stats ->
            val before = stats.playbackStats?.totalPlayTimeMs ?: 0L
            val muted = playerStats[standby]?.playbackStats?.totalPlayTimeMs ?: 0L
            carriedPlayTimeMs.merge(id, (before - muted).coerceAtLeast(0L), Long::plus)
            outgoing.removeAnalyticsListener(stats)
        }
        val result = upgradeStreamResult(found)
        playingStreams[id] = result
        resolvedSourceIds[id] = found.providerId
        resolvedStreamSources[id] = result.source ?: found.providerName
        upgradedStreams[id] = UpgradedStream(found.providerId, found.stream)
        notePlayingFrom(id, PlayingFrom(found.providerId, found.providerName, found.stream.qualityLabel, found.stream.matched.id))
        streamFacts.update { it + (id to StreamFacts(codec = QualityAutoUpgrade.codecOf(found.stream), fromModule = true)) }
        StreamFacts.selectedAudio(standby.currentTracks)?.let { recordDecodedFormat(id, it) }
        upgradedSource = id to found.providerId
        pendingUpgradeNotice = found
        updateEightDReverb(audioLab.eightD.value)
    }

    private fun releaseUpgradePlayer(side: ExoPlayer, announced: Boolean) {
        if (announced) runCatching { announceEffectSession(side.audioSessionId, open = false) }
        playerStats.remove(side)?.let { side.removeAnalyticsListener(it) }
        runCatching { side.stop(); side.clearMediaItems(); side.release() }
        playerCrossmixProcessors.remove(side)
        playerSilenceProcessors.remove(side)
        playerReplayGain.remove(side)
        playerTrackLevels.remove(side)
        playerSpectra.remove(side)
        playerInspectors.remove(side)
        unregisterEqualizer(side)
    }

    private fun finishUpgrade(outgoing: ExoPlayer, reservation: Long) {
        if (!transport.isFading) player.volume = targetVolume()
        releaseUpgradePlayer(outgoing, announced = true)
        if (fadingPlayer === outgoing) fadingPlayer = null
        isCrossfading = false
        if (activeQualityUpgradeReservation == reservation) activeQualityUpgradeReservation = null
        updateFinePositionWake()
        if (crossmixDirectorInit) crossmixDirector.onItemChanged()
        if (!qualityUpgradeReserved) scheduleCrossfade()
        val upgradedId = player.currentMediaItem?.mediaId
        if (player.currentMediaItem?.mediaId == upgradedId && !preloader.isActive) prefetchNeighbours()
        val found = pendingUpgradeNotice
        pendingUpgradeNotice = null
        if (found != null && player.currentMediaItem?.mediaId == found.mediaId &&
            upgradedSource == (found.mediaId to found.providerId)) {
            val id = found.mediaId
            val actual = player.audioFormat?.let { StreamFacts.codecOf(it.sampleMimeType) } ?: found.toCodec
            com.mochyy.mochymusic.ui.component.TopToaster.show(
                text = getString(R.string.aq_upgraded, actual, found.providerName),
                actionLabel = getString(R.string.undo),
                durationMs = 9_000L,
                onAction = {
                    if (player.currentMediaItem?.mediaId == id && upgradedSource == (id to found.providerId)) {
                        upgradedSource = null
                        upgradeMissedAt[id] = System.currentTimeMillis()
                        ProviderSwitchHost().switchTo(id,
                            ForcedRoute(com.mochyy.mochymusic.modules.SourceModules.YouTubeId, null),
                            player.playWhenReady)
                    }
                },
            )
        }
    }

    private inner class QualityUpgradeHost : QualityUpgradeDirector.Host {
        override val currentPlayer: ExoPlayer get() = player
        override fun canPrepare(): Boolean = !isCrossfading && fadingPlayer == null && secondaryPlayer == null &&
            !transport.isFading && !(crossmixDirectorInit && crossmixDirector.isTransitioning) &&
            castConnectionHandler?.isCasting?.value != true && audioPass.status.value !is AudioPass.Status.Playing
        override fun suspendPlannedTransition(): Long {
            val reservation = ++nextQualityUpgradeReservation
            activeQualityUpgradeReservation = reservation
            // The alignment player needs the short renderer clock even with the screen off.
            updateFinePositionWake()
            crossfadeTriggerJob?.cancel()
            crossfadeTriggerJob = null
            if (crossmixDirectorInit && !crossmixDirector.isTransitioning) crossmixDirector.onItemChanged()
            return reservation
        }
        override fun resumePlannedTransition(reservation: Long) {
            if (activeQualityUpgradeReservation != reservation) return
            activeQualityUpgradeReservation = null
            updateFinePositionWake()
            if (isRunning && !queueDismissedByUser) scheduleCrossfade()
        }
        override fun canSwap(): Boolean = canPrepare() &&
            !(crossmixDirectorInit && crossmixDirector.isArmingOrRunning)
        override fun tailReservedMs(): Long =
            if (crossfadeEnabled || activePlaylistMixItEnabled) crossfadeDuration.toLong() + 2_000L else 0L
        override fun volumeFor(share: Float): Float = targetVolume() *
            if (audioFx.volumeCurve.enabled) share.coerceIn(0f, 1f).pow(1f / audioFx.volumeCurve.exponent.coerceIn(1f, 5f))
            else share.coerceIn(0f, 1f)
        override fun waitMs(): Long = com.mochyy.mochymusic.modules.ProviderWait.ms
        override suspend fun find(mediaId: String): QualityUpgradeDirector.Found? = findBetterCopy(mediaId)
        override fun onMissed(mediaId: String, rejectedProviderId: String?) {
            if (player.currentMediaItem?.mediaId != mediaId) return
            upgradeMissedAt[mediaId] = System.currentTimeMillis()
            if (rejectedProviderId != null) {
                upgradeRejectedProviders[mediaId] = upgradeRejectedProviders[mediaId].orEmpty() + rejectedProviderId
            }
            if (!preloader.isActive && !isCrossfading) prefetchNeighbours()
            // Try the next provider promptly; otherwise back off while this same song
            // keeps playing. No UI or fixed number of failures ends the service loop.
            val anotherProvider = rejectedProviderId != null &&
                sourceModules.order.value.takeWhile { it != com.mochyy.mochymusic.modules.SourceModules.YouTubeId }
                    .any { id -> id !in upgradeRejectedProviders[mediaId].orEmpty() &&
                        sourceModules.isUsableForStream(id) && sourceModules.module(id) != null }
            if (!anotherProvider) qualityRetryCount = (qualityRetryCount + 1).coerceAtMost(4)
            val retryDelay = if (anotherProvider) 750L else
                (com.mochyy.mochymusic.modules.ProviderWait.ms * (1L shl qualityRetryCount.coerceAtMost(2)))
                    .coerceIn(5_000L, 30_000L)
            qualityRetryJob?.cancel()
            qualityRetryJob = scope.launch {
                delay(retryDelay)
                if (player.currentMediaItem?.mediaId != mediaId) return@launch
                // Connectivity callbacks are only a hint: a missed callback must not
                // park the provider search indefinitely while cached audio keeps playing.
                if (!player.playWhenReady && player.currentMediaItem?.mediaId == mediaId) isPlayingFlow.first { it }
                if (player.currentMediaItem?.mediaId == mediaId && player.playWhenReady && !queueDismissedByUser) {
                    if (!anotherProvider) upgradeRejectedProviders.remove(mediaId)
                    upgradeMissedAt.remove(mediaId)
                    maybeStartQualityUpgrade(mediaId)
                }
            }
        }
        override fun createStandby(found: QualityUpgradeDirector.Found, positionMs: Long) = createUpgradeStandby(found, positionMs)
        override fun promote(standby: ExoPlayer, outgoing: ExoPlayer, found: QualityUpgradeDirector.Found) =
            promoteUpgrade(standby, outgoing, found)
        override fun finish(outgoing: ExoPlayer, reservation: Long) = finishUpgrade(outgoing, reservation)
        override fun discard(standby: ExoPlayer) = releaseUpgradePlayer(standby, announced = false)
        override fun spectrumOf(player: ExoPlayer) = playerSpectra[player]
        override fun heardGainDb(player: ExoPlayer): Float {
            if (!audioFx.normalize) return 0f
            val tags = playerReplayGain[player]
            val level = playerTrackLevels[player]
            val replayGain = tags?.linear(audioFx.replayGain, true) ?: 1f
            val normalization = if (tags?.present == true) 1f else level?.linear ?: 1f
            return 20f * kotlin.math.log10(replayGain * normalization) + (level?.boostDb ?: 0f)
        }
        override fun setMatch(player: ExoPlayer, linear: Float) { playerTrackLevels[player]?.match = linear }
        override fun note(mediaId: String, message: String) {
            com.mochyy.mochymusic.utils.PlaybackLogManager.log(com.mochyy.mochymusic.utils.PlaybackLogLevel.INFO, message, mediaId)
        }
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
        val queued = withContext(Dispatchers.Main) {
            player.currentMediaItem?.takeIf { it.mediaId == mediaId }?.metadata
                ?: player.findNextMediaItemById(mediaId)?.metadata
        } ?: return null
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
                CatalogBackend.resolveAudioStream(
                    videoId = mediaId,
                    quality = audioQuality.name,
                    networkMetered = connectivityManager.isActiveNetworkMetered,
                ).getOrNull() ?: return@withContext null
                return@withContext ForcedRoute(providerId, null)
            }
            val module = sourceModules.module(providerId) ?: return@withContext null
            resolveWith(module, mediaId)?.let { ForcedRoute(providerId, it) }
        }

        override fun switchTo(mediaId: String, route: ForcedRoute, play: Boolean) {
            forcedRoutes[mediaId] = route
            failedSources.remove(mediaId)
            failedSourcesAt.remove(mediaId)
            resetStreamStatistics(mediaId)
            val index = player.currentMediaItemIndex
            val position = player.currentPosition
            // stopping releases the song's source; preparing again fetches it, now from the picked provider
            player.stop()
            player.prepare()
            player.seekTo(index, position)
            player.playWhenReady = play
        }
    }

    // the next song in play order that plays without a connection, or index unset when none does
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
            // the tempo is set before anything plays, changing it later resets the audio chain and cuts into the transition
            incoming.playbackParameters = parameters
            incoming.volume = if (isMuted.value) 0f else playerVolume.value
            updateTrackLevel(incoming)
            incoming.playWhenReady = false
            // not prepared here, the director arms its renderer first so audio buffered while paused doesn't get through untouched
            return incoming
        }

        override fun promote(incoming: ExoPlayer, outgoing: ExoPlayer) {
            fadingPlayer = outgoing
            player = incoming
            _playerFlow.value = incoming
            incoming.currentMediaItem?.mediaId?.let { id ->
                StreamFacts.selectedAudio(incoming.currentTracks)?.let { recordDecodedFormat(id, it) }
            }
            // set when it was made, seconds ago, so mute or slider changes since then never reached it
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
                private fun followPlaybackIntent() {
                    if (!crossmixDirector.isTransitioning || fadingPlayer !== pairedOutgoing) {
                        incoming.removeListener(this)
                        return
                    }
                    // Buffering is not a user pause. Keep the outgoing song audible while the
                    // incoming provider/decoder briefly stalls during an active overlap.
                    if (!incoming.playWhenReady) {
                        pairedOutgoing.pause()
                        return
                    }
                    val finished = pairedOutgoing.playbackState == Player.STATE_ENDED ||
                        (pairedOutgoing.duration > 0 && pairedOutgoing.currentPosition >= pairedOutgoing.duration - 250)
                    if (!finished && !pairedOutgoing.playWhenReady) pairedOutgoing.play()
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) = followPlaybackIntent()

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = followPlaybackIntent()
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

            // the hooks a song change runs for the song now playing, which this player reached by a seek before it was ours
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

        // with gapless albums on the director only plays songs from one album straight through when their audio really runs together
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

        // the next song's lyrics usually aren't fetched yet, so fetch and keep them now since synced lines say where its voice comes in
        override suspend fun lyrics(item: MediaItem): String? = withContext(Dispatchers.IO) {
            val stored = runCatching { database.lyrics(item.mediaId).first() }.getOrNull()?.takeIf { it.stillStands() }
            if (stored != null) return@withContext stored.lyrics.takeUnless { it == LyricsEntity.LYRICS_NOT_FOUND }
            val metadata = item.metadata ?: return@withContext null
            val found = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                runCatching { lyricsHelper.getLyrics(metadata) }.getOrNull()
            } ?: return@withContext null
            if (found.provider == com.mochyy.mochymusic.lyrics.LyricsHelper.NoConnectionProvider) return@withContext null
            runCatching {
                database.query { upsert(LyricsEntity.fromLookup(metadata.id, found.lyrics, found.provider)) }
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
        // each request for a youtube stream is capped to this, googlevideo slows down long open ended reads and a megabyte a request is what the desktop app uses
        const val CHUNK_LENGTH = 1024 * 1024L

        // a music video's audio or a studio swap can run a few seconds off the listed length, so only a bigger gap counts as an early end
        const val EARLY_END_SLACK_MS = 10_000L

        // start of the cache key for a module's stream, its own key keeps it apart from youtube's stream cached under the bare id
        const val ModuleCacheKeyPrefix = "module|"

        // a blended skip crosses the two songs over in the fade's Length; never shorter than this, or it's a click
        const val SkipBlendMinMs = 300L
        // back after this far into a song starts it over, like the previous button always did
        const val BlendRestartAfterMs = 3_000L
        const val CrossfadeFrameMs = 16L
        const val JioCrossfadeFrameMs = 32L
        // how long a crossfade waits for the new song to be heard before it lets go and the new song plays on its own
        const val CrossfadeStartWaitMs = 12_000L
        const val CrossfadePrepareLeadMs = 12_000L
        const val CrossfadeReadyMarginMs = 750L
        // about the first 20 to 30 seconds of a song, enough for a skip to start straight from the cache
        const val PrefetchBytes = 512L * 1024L
        const val PrefetchDelayMs = 800L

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
