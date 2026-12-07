// AudioPass.kt

package com.mochyy.mochymusic.playback.audio.pass

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.mochyy.mochymusic.constants.AudioPassMode
import com.mochyy.mochymusic.playback.audio.AudioDecoderPolicy
import com.mochyy.mochymusic.playback.audio.AudioOutputs
import com.mochyy.mochymusic.playback.audio.SincResampler
import com.mochyy.mochymusic.playback.audio.UsbDacReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.log10

/** the one exclusive output every player shares: which songs may go to it, opening it, and what the page shows about it (docs/notes/audio-output.md) */
class AudioPass(context: Context, private val outputs: AudioOutputs) {

    sealed interface Status {
        data object Off : Status
        data object Waiting : Status
        data class Playing(
            val mode: AudioPassMode,
            val device: String,
            val sampleRate: Int,
            val bits: Int,
            val sourceBits: Int,
            val lossless: Boolean,
            val exact: Boolean,
            val bufferFrames: Long = 0,
            val libusb: Boolean = false,
            /** the output that really carries the song: the mode itself, or the way native mode found */
            val via: AudioPassMode = mode,
            /** the song's own rate when mochy's filter converted it for a dac that can't take it */
            val resampledFrom: Int? = null,
        ) : Status
        data class Fell(val mode: AudioPassMode, val sampleRate: Int, val sourceBits: Int) : Status
    }

    data class DacVolume(val minDb: Double, val maxDb: Double, val currentDb: Double)

    /** the loudest sample and the clipped spots of the song going to the dac so far; null peak while nothing louder than silence went out */
    data class Levels(val peakDbfs: Float?, val clips: Int)

    /** why a song went the normal way while audio pass was on, so the stats sheet can say it instead of leaving people guessing */
    enum class Skip { Busy, Format, Lossy, Decoded16, FellBefore, NoDac, NoUsbAccess, DacCantPlay }

    private val audio = context.getSystemService(AudioManager::class.java)
    internal val usb = UsbDacAccess(context) { bump() }

    private val _status = MutableStateFlow<Status>(Status.Off)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _skip = MutableStateFlow<Skip?>(null)
    val skip: StateFlow<Skip?> = _skip.asStateFlow()

    private val _dacVolume = MutableStateFlow<DacVolume?>(null)
    val dacVolume: StateFlow<DacVolume?> = _dacVolume.asStateFlow()

    private val _levels = MutableStateFlow<Levels?>(null)
    val levels: StateFlow<Levels?> = _levels.asStateFlow()

    /** whether the dac is mochy's to open, null with none plugged in */
    val usbPermitted: StateFlow<Boolean?> get() = usb.permitted

    @Volatile private var enabled = false
    @Volatile var mode: AudioPassMode = AudioPassMode.Default
        private set
    @Volatile private var blocked = true
    @Volatile private var allowFixedVolume = false
    @Volatile private var driver = UsbDriver.MOCHY

    /** goes up whenever the answer to "may this song go exclusive" could change, so the router knows to ask again */
    @Volatile var generation = 0
        private set

    private var owner: Any? = null
    private var active: PassTransport? = null
    private var activeVia: AudioPassMode? = null
    private val failed = HashSet<String>()
    // a way native mode tried that wouldn't open, so the next song in that format doesn't wait on it again
    private val routeFailed = HashSet<String>()
    @Volatile private var directReleasedAt = 0L
    private val remembered = HashMap<String, Double>()
    private val volumeWork = Executors.newSingleThreadExecutor { Thread(it, "AudioPassVolume").apply { isDaemon = true } }
    private val pendingVolume = AtomicReference<Double?>(null)
    private val volumeListeners = mutableListOf<WeakReference<() -> Unit>>()

    init {
        usb.onDetached = { id -> synchronized(this) { (active as? UsbPass)?.takeIf { it.usbDeviceId == id }?.markUnplugged() } }
    }

    fun start() = usb.start()

    fun release() {
        usb.stop()
        volumeWork.shutdown()
    }

    /** the switch, the mode and whether anything shapes the sound, from the service whenever one changes */
    @Synchronized
    fun update(enabled: Boolean, mode: AudioPassMode, blocked: Boolean, allowFixedVolume: Boolean, driver: UsbDriver = UsbDriver.MOCHY) {
        if (enabled == this.enabled && mode == this.mode && blocked == this.blocked && allowFixedVolume == this.allowFixedVolume && driver == this.driver) return
        // another driver gets a fresh try at every song the last one couldn't play
        if (mode != this.mode || allowFixedVolume != this.allowFixedVolume || driver != this.driver) {
            failed.clear()
            routeFailed.clear()
        }
        this.driver = driver
        _skip.value = null
        this.enabled = enabled
        this.mode = mode
        this.blocked = blocked
        this.allowFixedVolume = allowFixedVolume
        // the direct driver needs android's ok before the first song; asking now means the dialog shows while the page is open
        if (engaged && (mode == AudioPassMode.DIRECT_USB || (mode == AudioPassMode.NATIVE && nativeWantsDirect()))) usb.requestPermission()
        if (owner == null) _status.value = if (engaged) Status.Waiting else Status.Off
        bump()
    }

    /** asks for usb access again, from the page's button */
    fun requestUsbPermission() = usb.requestPermission()

    private fun bump() {
        generation++
    }

    val engaged: Boolean get() = enabled && mode.exclusive && Build.VERSION.SDK_INT >= mode.minSdk && !blocked

    /** the direct driver owns the dac either way, so lossy songs go to it untouched too, and native mode sends every song it can; the other modes leave them to android */
    private val takesLossy: Boolean get() = mode == AudioPassMode.DIRECT_USB || mode == AudioPassMode.NATIVE

    /** native mode decodes flac with mochy's own libflac, whether or not a song ends up going exclusive */
    val nativeDecoding: Boolean get() = enabled && mode == AudioPassMode.NATIVE

    /** lets the decoder hand a hi-res song over as float, which carries 24 bits whole, while it could go exclusive */
    fun wantsFloat(source: Format?): Boolean =
        engaged && (takesLossy || isLossless(source)) && AudioDecoderPolicy.shouldRequestFloat(source)

    @Synchronized
    internal fun canTake(format: Format, source: Format?, requester: Any): Boolean {
        if (!engaged) return false
        val skip = skipFor(format, source, requester)
        if (skip != _skip.value && skip != null) Timber.tag("AudioPass").i("$mode left a ${format.sampleRate} Hz song to android: $skip")
        _skip.value = skip
        return skip == null
    }

    // why this song can't go to the exclusive output right now, null when it can
    private fun skipFor(format: Format, source: Format?, requester: Any): Skip? {
        if (owner != null && owner !== requester) return Skip.Busy
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW || format.channelCount !in 1..2 || format.sampleRate <= 0) return Skip.Format
        if (format.pcmEncoding !in PassPcm.Encodings) return Skip.Format
        if (!takesLossy && !isLossless(source)) return Skip.Lossy
        val bits = PassPcm.sourceBits(format.pcmEncoding, source)
        // the decoder started before passthrough was on and already cut the song to 16 bits; sent on, the page would call that bit-perfect (issue 235)
        if (format.pcmEncoding == C.ENCODING_PCM_16BIT && bits > 16) return Skip.Decoded16
        if (key(format.sampleRate, format.channelCount, bits) in failed) return Skip.FellBefore
        val rate = format.sampleRate
        val channels = format.channelCount
        return when (mode) {
            AudioPassMode.SONG_RATE -> Skip.Format
            AudioPassMode.BIT_PERFECT -> {
                val output = usbOutput() ?: return Skip.NoDac
                Skip.DacCantPlay.takeIf {
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || MixerPass.pick(audio, output, rate, channels, bits) == null
                }
            }
            AudioPassMode.EXCLUSIVE_USB -> when {
                usbOutput() == null -> Skip.NoDac
                ExclusivePass.containerFor(bits) == null -> Skip.DacCantPlay
                else -> null
            }
            AudioPassMode.EXCLUSIVE_DAC -> when {
                wiredOutput() == null -> Skip.NoDac
                ExclusivePass.containerFor(bits) == null -> Skip.DacCantPlay
                else -> null
            }
            AudioPassMode.DIRECT_USB -> {
                val device = usb.device() ?: return Skip.NoDac
                if (!usb.hasPermission(device)) return Skip.NoUsbAccess
                val dac = usb.dac(device) ?: return Skip.NoUsbAccess
                Skip.DacCantPlay.takeIf { UsbAudioDescriptors.plans(dac, rate, channels, bits).isEmpty() }
            }
            AudioPassMode.NATIVE -> when {
                nativeRoutes(rate, channels, bits).isNotEmpty() -> null
                usbOutput() == null && usb.device() == null -> Skip.NoDac
                usb.device()?.let { !usb.hasPermission(it) } == true -> Skip.NoUsbAccess
                else -> Skip.DacCantPlay
            }
        }
    }

    /** the rate the dac runs at for this song: its own, or in native mode the one mochy converts it to */
    @Synchronized
    internal fun outputRate(format: Format, source: Format?): Int {
        if (mode != AudioPassMode.NATIVE) return format.sampleRate
        val bits = PassPcm.sourceBits(format.pcmEncoding, source)
        return nativeRoutes(format.sampleRate, format.channelCount, bits).firstOrNull()?.rate ?: format.sampleRate
    }

    // every way native mode could play this song, best first: the song's own rate on any output before a rate mochy converts it to
    private fun nativeRoutes(rate: Int, channels: Int, bits: Int): List<NativeRoute> {
        val exact = ArrayList<NativeRoute>()
        val converted = ArrayList<NativeRoute>()
        // rates a dac doesn't list are tried from the standard ones below the song's, the likeliest to work
        fun offer(via: AudioPassMode, rates: Collection<Int>?, takes: (Int) -> Boolean) {
            if (rates?.contains(rate) ?: takes(rate)) exact += NativeRoute(via, rate)
            val pool = rates ?: RateChoice.Standard.filter { it < rate && takes(it) }
            RateChoice.nearest(rate, pool) { canConvert(rate, it, channels) }?.let { converted += NativeRoute(via, it) }
        }
        val output = usbOutput()
        // android 14's bit-perfect output needs no usb access, and the dac keeps its own volume
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && output != null) {
            offer(AudioPassMode.BIT_PERFECT, MixerPass.rates(audio, output, channels, bits)) { false }
        }
        // mochy's own driver, on any android once usb access is allowed; a uac2 dac only shows its rates when its clock is set
        usb.device()?.takeIf { usb.hasPermission(it) }?.let { usb.dac(it) }?.let { dac ->
            offer(AudioPassMode.DIRECT_USB, null) { UsbAudioDescriptors.plans(dac, it, channels, bits).isNotEmpty() }
        }
        if (output != null && Build.VERSION.SDK_INT >= AudioPassMode.EXCLUSIVE_USB.minSdk && ExclusivePass.containerFor(bits) != null) {
            offer(AudioPassMode.EXCLUSIVE_USB, output.sampleRates.toList().takeIf { it.isNotEmpty() }) { true }
        }
        return (exact + converted).filter { routeKey(it, rate, channels, bits) !in routeFailed }
    }

    // the filter only exists for rate pairs it can design within its size limit
    private fun canConvert(from: Int, to: Int, channels: Int): Boolean = SincResampler.create(from, to, channels) != null

    // android 14's bit-perfect output needs no usb access, so native mode only asks for it where that way is missing
    private fun nativeWantsDirect(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val output = usbOutput() ?: return true
        return MixerPass.rates(audio, output, 2, 16).isEmpty()
    }

    private fun routeKey(route: NativeRoute, rate: Int, channels: Int, bits: Int): String {
        val device = if (route.via == AudioPassMode.DIRECT_USB) usb.device()?.deviceId else usbOutput()?.id
        return "${route.via}/$device/${route.rate}/$rate/$channels/$bits"
    }

    /** opens the output for this song, or says why not; the caller owns it until it hands it back */
    @Synchronized
    internal fun open(format: Format, source: Format?, requester: Any): PassTransport {
        if (owner != null && owner !== requester) throw PassFailure("another player holds the output")
        val rate = format.sampleRate
        val channels = format.channelCount
        val bits = PassPcm.sourceBits(format.pcmEncoding, source)
        val transport = if (mode == AudioPassMode.NATIVE) {
            openNative(rate, channels, bits)
        } else {
            openVia(mode, rate, channels, bits).also { activeVia = mode }
        }
        owner = requester
        active = transport
        publishVolume()
        return transport
    }

    // each way in turn; one that won't open isn't tried again for this format until something changes
    private fun openNative(rate: Int, channels: Int, bits: Int): PassTransport {
        val routes = nativeRoutes(rate, channels, bits)
        var last: PassFailure? = null
        for (route in routes) {
            try {
                return openVia(route.via, route.rate, channels, bits).also { activeVia = route.via }
            } catch (failure: PassFailure) {
                routeFailed += routeKey(route, rate, channels, bits)
                Timber.tag("AudioPass").i("native mode couldn't open ${route.via} at ${route.rate} Hz: ${failure.message}")
                last = failure
            }
        }
        throw last ?: PassFailure("no way to the dac for $rate Hz ${bits}-bit")
    }

    private fun openVia(via: AudioPassMode, rate: Int, channels: Int, bits: Int): PassTransport = when (via) {
        AudioPassMode.SONG_RATE, AudioPassMode.NATIVE -> throw PassFailure("$via isn't one output")
        AudioPassMode.BIT_PERFECT -> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) throw PassFailure("needs android 14")
            val device = usbOutput() ?: throw PassFailure("no usb dac")
            outputs.releaseMixer()
            MixerPass.open(audio, device, rate, channels, bits)
        }
        AudioPassMode.EXCLUSIVE_USB -> ExclusivePass.open(usbOutput() ?: throw PassFailure("no usb dac"), rate, channels, bits)
        AudioPassMode.EXCLUSIVE_DAC -> ExclusivePass.open(wiredOutput() ?: throw PassFailure("no headphones"), rate, channels, bits)
        AudioPassMode.DIRECT_USB -> {
            val manager = usb.manager ?: throw PassFailure("no usb")
            val device = usb.device() ?: throw PassFailure("no usb dac")
            val dac = usb.dac(device) ?: throw PassFailure("no usb access")
            UsbPass.open(manager, device, dac, rate, channels, bits, allowFixedVolume, remembered[dacKey(device.vendorId, device.productId)], driver)
        }
    }

    @Synchronized
    internal fun release(requester: Any) {
        if (owner !== requester) return
        if (active is UsbPass) directReleasedAt = SystemClock.elapsedRealtime()
        owner = null
        active = null
        activeVia = null
        _dacVolume.value = null
        _levels.value = null
        notifyVolume()
        _status.value = if (engaged) Status.Waiting else Status.Off
    }

    /** this song couldn't open, so the same format isn't tried again on this dac until something changes */
    @Synchronized
    internal fun failed(format: Format, source: Format?, why: String) {
        val bits = PassPcm.sourceBits(format.pcmEncoding, source)
        failed += key(format.sampleRate, format.channelCount, bits)
        Timber.tag("AudioPass").i("$mode fell back for ${format.sampleRate} Hz ${bits}-bit: $why")
        _status.value = Status.Fell(mode, format.sampleRate, bits)
    }

    internal fun playing(transport: PassTransport, sourceBits: Int, source: Format?, exact: Boolean, songRate: Int = transport.sampleRate) {
        val via = activeVia ?: mode
        _status.value = Status.Playing(
            mode, transport.deviceName, transport.sampleRate, transport.bits, sourceBits, isLossless(source), exact,
            bufferFrames = transport.capacityFrames,
            libusb = via == AudioPassMode.DIRECT_USB && driver == UsbDriver.LIBUSB,
            via = via,
            resampledFrom = songRate.takeIf { it != transport.sampleRate },
        )
    }

    /** what the meter read off the samples going out, from the playback thread a few times a second */
    internal fun measured(peak: Long, clips: Int) {
        val db = if (peak > 0) (20 * log10(peak / FullScale)).toFloat() else null
        _levels.value = Levels(db, clips)
    }

    /** right after the direct driver lets go, android hasn't taken the dac back yet; a normal song started then would play from the speaker */
    fun holdsNormal(): Boolean {
        val at = directReleasedAt
        if (at == 0L) return false
        if (SystemClock.elapsedRealtime() - at > HandBackMs || usbOutput() != null) {
            directReleasedAt = 0L
            return false
        }
        return true
    }

    /** sets the dac's own volume while the direct driver plays; a dragged slider sends many, only the latest goes out */
    fun setDacVolume(db: Double) {
        if (pendingVolume.getAndSet(db) != null) return
        volumeWork.execute {
            val target = pendingVolume.getAndSet(null) ?: return@execute
            val pass = synchronized(this) { active as? UsbPass } ?: return@execute
            runCatching { pass.setVolume(target) }
                .onSuccess { publishVolume() }
                .onFailure { Timber.tag("AudioPass").w(it, "dac volume change failed") }
        }
    }

    /** one press of a volume key: 16 presses from silent to full, as on the phone */
    fun stepDacVolume(up: Boolean) {
        val volume = _dacVolume.value ?: return
        setDacVolume(dbAt(volume, (levelOf(volume) + if (up) 1f / VolumeSteps else -1f / VolumeSteps).coerceIn(0f, 1f)))
    }

    /** the player's volume bar and the system panel both see the dac's volume as 0..1 */
    fun setDacLevel(level: Float) {
        val volume = _dacVolume.value ?: return
        setDacVolume(dbAt(volume, level.coerceIn(0f, 1f)))
    }

    /** called whenever the dac's volume appears, changes or goes away; held weakly so a swapped player isn't kept alive */
    @Synchronized
    fun addVolumeListener(listener: () -> Unit) {
        volumeListeners.removeAll { it.get() == null }
        volumeListeners += WeakReference(listener)
    }

    @Synchronized
    private fun publishVolume() {
        val pass = active as? UsbPass
        _dacVolume.value = pass?.volume?.let { DacVolume(it.minDb, it.maxDb, it.currentDb) }
        pass?.let { p -> usb.device()?.let { remembered[dacKey(it.vendorId, it.productId)] = p.volume?.currentDb ?: return@let } }
        notifyVolume()
    }

    private fun notifyVolume() {
        val listeners = synchronized(this) { volumeListeners.mapNotNull { it.get() } }
        listeners.forEach { it() }
    }

    private fun usbOutput(): AudioDeviceInfo? = audio?.let(UsbDacReader::usbOutput)

    private fun wiredOutput(): AudioDeviceInfo? =
        runCatching { audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.toList() }.getOrNull().orEmpty()
            .firstOrNull { it.isSink && AudioOutputs.kindOf(it.type) == AudioOutputs.Kind.WIRED }

    private fun key(rate: Int, channels: Int, bits: Int): String {
        val device = when (mode) {
            AudioPassMode.DIRECT_USB -> usb.device()?.deviceId
            AudioPassMode.EXCLUSIVE_DAC -> wiredOutput()?.id
            AudioPassMode.NATIVE -> usbOutput()?.id ?: usb.device()?.deviceId
            else -> usbOutput()?.id
        }
        return "$mode/$device/$rate/$channels/$bits"
    }

    companion object {
        private const val HandBackMs = 3_000L
        const val VolumeSteps = 16

        // the meter's samples sit at the top of 32 bits
        private const val FullScale = 2147483648.0

        // below this the dac's range is all silence anyway, so the bar's travel starts here
        private const val FloorDb = -80.0

        private val LosslessTypes = setOf(MimeTypes.AUDIO_FLAC, MimeTypes.AUDIO_ALAC, MimeTypes.AUDIO_RAW, MimeTypes.AUDIO_WAV)

        fun isLossless(source: Format?): Boolean = source?.sampleMimeType in LosslessTypes

        private fun dacKey(vendor: Int, product: Int) = "$vendor:$product"

        fun levelOf(volume: DacVolume): Float {
            val floor = maxOf(volume.minDb, FloorDb)
            if (volume.currentDb <= floor || volume.maxDb <= floor) return 0f
            return ((volume.currentDb - floor) / (volume.maxDb - floor)).toFloat().coerceIn(0f, 1f)
        }

        fun dbAt(volume: DacVolume, level: Float): Double {
            if (level <= 0f) return volume.minDb
            val floor = maxOf(volume.minDb, FloorDb)
            return floor + level * (volume.maxDb - floor)
        }
    }
}

/** one way native mode can play a song: the output, and the rate the dac runs at (not the song's own means mochy's filter converts it) */
internal data class NativeRoute(val via: AudioPassMode, val rate: Int)

/** aaudio's exclusive streams: without hardware volume, android multiplies their samples by the phone's music volume (docs/notes/audio-output.md) */
val AudioPassMode.usesAAudio: Boolean
    get() = this == AudioPassMode.EXCLUSIVE_USB || this == AudioPassMode.EXCLUSIVE_DAC
