package com.mochyy.mochymusic.playback

import android.content.Context
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.datastore.preferences.core.Preferences
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import com.mochyy.mochymusic.constants.*
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.modules.SourceModules
import com.mochyy.mochymusic.module.monochrome.MonochromeModule
import com.mochyy.mochymusic.utils.DataSaver
import com.mochyy.mochymusic.utils.OfflineMode
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

data class PreloadSettings(
    val enabled: Boolean = true,
    val modules: Boolean = true,
    val wholeWifi: Boolean = true,
    val wholeMobile: Boolean = false,
    val wifiSongs: Int = 1,
    val mobileSongs: Int = 1,
    val wifiSeconds: Int = 20,
    val mobileSeconds: Int = 10,
    val wifiOnly: Boolean = false,
    val cacheMb: Int = 1024,
) {
    companion object {
        fun from(p: Preferences) = PreloadSettings(
            enabled = p[PreloadNextSongEnabledKey] ?: true,
            modules = p[PreloadModulesKey] ?: true,
            wholeWifi = p[PreloadWholeWifiKey] ?: true,
            wholeMobile = p[PreloadWholeMobileKey] ?: false,
            wifiSongs = (p[PreloadAheadWifiKey] ?: 1).coerceIn(1, PreloadAheadMax),
            mobileSongs = (p[PreloadAheadMobileKey] ?: 1).coerceIn(1, PreloadAheadMax),
            wifiSeconds = (p[PreloadSecondsWifiKey] ?: 20).coerceIn(PreloadSecondsMin, PreloadSecondsMax),
            mobileSeconds = (p[PreloadSecondsMobileKey] ?: 10).coerceIn(PreloadSecondsMin, PreloadSecondsMax),
            wifiOnly = p[PreloadWifiOnlyKey] ?: false,
            cacheMb = p[MaxSongCacheSizeKey] ?: 1024,
        )
    }
}

/** No URLs, grants or headers are exposed through diagnostics. */
data class PreloadStatus(
    val state: State = State.Idle,
    val provider: String? = null,
    val quality: String? = null,
    val seconds: Int? = null,
    val bytes: Long = 0,
    val complete: Boolean = false,
    val cached: Boolean = false,
) {
    enum class State { Idle, Resolving, Downloading, Ready, Paused, Failed, Cancelled, Expired }
}

/**
 * Adapted from Mochy #664: one bounded worker, using the service's own routing and cache.
 * Queue snapshots are made on Main. Network and cache work stay on IO.
 */
class Preloader(
    private val context: Context,
    private val sources: SourceModules,
    private val cache: Cache,
    private val connectivity: ConnectivityManager,
    private val host: Host,
) {
    data class Song(val id: String, val seconds: Int?, val previous: Boolean = false)
    interface Host {
        val scope: CoroutineScope
        fun currentId(): String?
        fun upcoming(count: Int): List<Song>
        suspend fun playerHasPriority(): Boolean
        suspend fun onPhone(id: String): Boolean
        suspend fun resolve(id: String, onResolving: suspend (String) -> Unit): SourceModules.Route
        suspend fun lyrics(id: String)
        fun forced(id: String): Boolean
        fun source(id: String, route: SourceModules.Route.Module?): Pair<String, DataSource>
    }

    private data class Found(
        val route: SourceModules.Route.Module,
        val order: List<String>,
        val picks: Map<String, String>,
        val expires: Long,
    )
    private val found = ConcurrentHashMap<String, Found>()
    private val workerLock = Mutex()
    private var job: Job? = null
    private var generation = 0L
    private var lastIds = emptyList<String>()
    @Volatile private var settings = PreloadSettings()
    private val _status = MutableStateFlow(PreloadStatus())
    val status = _status.asStateFlow()
    val isActive: Boolean get() = job?.isActive == true
    @Volatile private var closed = false
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        private var lastNetwork: Pair<android.net.Network, Boolean>? = null
        override fun onCapabilitiesChanged(network: android.net.Network, capabilities: android.net.NetworkCapabilities) {
            val next = network to capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            if (next == lastNetwork) return
            lastNetwork = next
            networkChanged()
        }
        override fun onLost(network: android.net.Network) {
            if (lastNetwork?.first != network) return
            lastNetwork = null
            networkChanged()
        }
        private fun networkChanged() {
            host.scope.launch(Dispatchers.Main) { if (!closed) refresh() }
        }
    }
    private val watchesNetwork = runCatching {
        connectivity.registerDefaultNetworkCallback(networkCallback)
    }.isSuccess

    fun configure(value: PreloadSettings) {
        if (value == settings) return
        settings = value
        found.clear()
        refresh()
    }

    /** Main thread only; cancellation releases the source in finally before another worker starts. */
    fun refresh(onlyIfChanged: Boolean = false) {
        if (closed) return
        val songs = host.upcoming(maxOf(settings.wifiSongs, settings.mobileSongs)).distinctBy { it.id }
        val ids = songs.map { it.id }
        if (onlyIfChanged && ids == lastIds) return
        lastIds = ids
        val token = ++generation
        job?.cancel()
        found.keys.retainAll(ids.toSet() + listOfNotNull(host.currentId()))
        _status.value = PreloadStatus(if (ids.isEmpty()) PreloadStatus.State.Idle else PreloadStatus.State.Cancelled)
        if (!settings.enabled || songs.isEmpty()) return
        job = host.scope.launch(Dispatchers.IO) {
            workerLock.withLock {
                delay(4_000) // upstream start grace period: current audio gets the connection first
                awaitAllowed(token)
                awaitPlayer()
                val mobile = connectivity.isActiveNetworkMetered
                val amount = if (mobile) settings.mobileSongs else settings.wifiSongs
                val seconds = if (mobile) settings.mobileSeconds else settings.wifiSeconds
                val batch = songs.filterNot { it.previous }.take(amount) + songs.filter { it.previous }
                for ((index, song) in batch.withIndex()) {
                    ensureActive()
                    awaitAllowed(token)
                    awaitPlayer()
                    if (mobile != connectivity.isActiveNetworkMetered) {
                        withContext(Dispatchers.Main) { refresh() }
                        return@withLock
                    }
                    if (host.forced(song.id) || host.onPhone(song.id)) continue
                    show(token, PreloadStatus(PreloadStatus.State.Resolving))
                    try {
                        val existing = valid(song.id)
                        val order = usableOrder()
                        val route = existing?.route ?: if (settings.modules) host.resolve(song.id) { provider ->
                            awaitPlayer()
                            awaitAllowed(token)
                            show(token, PreloadStatus(PreloadStatus.State.Resolving, provider = provider))
                        } else {
                            val first = order.firstOrNull { sources.isUsableForStream(it) }
                            if (first == SourceModules.YouTubeId) SourceModules.Route.YouTube else SourceModules.Route.Exhausted
                        }
                        ensureActive()
                        if (order != usableOrder()) continue
                        if (route == SourceModules.Route.Exhausted) {
                            show(token, PreloadStatus(if (settings.modules) PreloadStatus.State.Failed else PreloadStatus.State.Idle))
                            continue
                        }
                        val module = route as? SourceModules.Route.Module
                        if (module != null && existing == null) {
                            val now = System.currentTimeMillis()
                            val expiry = (module.module as? MonochromeModule)?.verifiedStreamExpiry(module.stream.url)
                                ?: (now + 45_000) // unadvertised lifetime: original Frida JioSaavn bound
                            found[song.id] = Found(module, order, sources.playbackPicks(module.module.info.id, module.module),
                                minOf(expiry - 15_000, now + 10 * 60_000))
                        }
                        val info = PreloadStatus(
                            provider = module?.module?.info?.name ?: sources.nameOf(SourceModules.YouTubeId),
                            quality = module?.stream?.qualityLabel,
                        )
                        if (settings.cacheMb == 0 || module?.stream?.drm != null ||
                            (module != null && module.stream.format != StreamFormat.Progressive)) {
                            show(token, info.copy(state = PreloadStatus.State.Ready))
                            continue
                        }
                        val whole = index == 0 && !song.previous && if (mobile) settings.wholeMobile else settings.wholeWifi
                        if (!download(song, module, seconds, whole, mobile, batch.size, info, token)) {
                            withContext(Dispatchers.Main) { refresh() }
                            return@withLock
                        }
                        awaitAllowed(token)
                        awaitPlayer()
                        try { host.lyrics(song.id) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { /* A lyrics failure must not discard a prepared stream. */ }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        found.remove(song.id)
                        show(token, PreloadStatus(PreloadStatus.State.Failed))
                    }
                }
            }
        }
    }

    private fun valid(id: String): Found? {
        val value = found[id] ?: return null
        if (System.currentTimeMillis() >= value.expires || value.order != usableOrder() ||
            sources.module(value.route.module.info.id) !== value.route.module ||
            !sources.isUsableForStream(value.route.module.info.id) ||
            sources.playbackPicks(value.route.module.info.id, value.route.module) != value.picks) {
            found.remove(id)
            return null
        }
        return value
    }

    private fun usableOrder() = sources.order.value.filter {
        sources.isUsableForStream(it) &&
            !(it == com.mochyy.mochymusic.backend.CatalogBackend.activeModuleId && sources.isUsableForStream(SourceModules.YouTubeId))
    }

    /** Called on IO before fast-start routing. Recheck permissions, ordering and quality selection. */
    fun takeStream(id: String): SourceModules.Route.Module? {
        if (OfflineMode.isOn || host.forced(id)) return null
        val entry = valid(id) ?: return null
        found.remove(id)
        return entry.route
    }

    fun close() {
        closed = true
        if (watchesNetwork) runCatching { connectivity.unregisterNetworkCallback(networkCallback) }
        ++generation
        job?.cancel()
        found.clear()
        _status.value = PreloadStatus(PreloadStatus.State.Cancelled)
    }

    private suspend fun show(token: Long, value: PreloadStatus) = withContext(Dispatchers.Main.immediate) {
        if (token == generation) _status.value = value
    }

    private fun allowed(): Boolean {
        if (!settings.enabled || OfflineMode.isOn || DataSaver.isActive(context) ||
            connectivity.activeNetwork == null || (settings.wifiOnly && connectivity.isActiveNetworkMetered)) return false
        if (context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) return false
        if (connectivity.isActiveNetworkMetered &&
            connectivity.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) return false
        // Read-only vendor flag used by upstream; absent/blocked settings leave Android's checks in charge.
        if (runCatching { android.provider.Settings.System.getInt(context.contentResolver, "POWER_SAVE_MODE_OPEN", 0) }.getOrDefault(0) == 1) return false
        val battery = context.getSystemService(BatteryManager::class.java)
        val level = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        return !(level in 1..15 && battery?.isCharging == false)
    }

    private suspend fun awaitAllowed(token: Long) {
        while (!allowed()) {
            show(token, PreloadStatus(PreloadStatus.State.Paused))
            delay(2_000)
        }
    }

    private suspend fun awaitPlayer() {
        while (host.playerHasPriority()) {
            currentCoroutineContext().ensureActive()
            delay(500)
        }
    }

    private suspend fun download(
        song: Song, route: SourceModules.Route.Module?, seconds: Int, whole: Boolean,
        mobile: Boolean, batchSize: Int, info: PreloadStatus, token: Long,
    ): Boolean {
        val (key, source) = host.source(song.id, route)
        var sourceClosed = false
        try {
            awaitPlayer()
            if (!allowed() || connectivity.isActiveNetworkMetered != mobile) return false
            val size = source.open(DataSpec.Builder()
                .setUri(route?.stream?.url?.toUri() ?: song.id.toUri()).setKey(key).build())
            // Never download an unknown-size file without a bound. All upcoming songs together
            // get at most a quarter of the configured cache; reserve the rest for playback.
            val batchBudget = if (settings.cacheMb > 0) settings.cacheMb.toLong() * 1024 * 1024 / 4 else 256L * 1024 * 1024
            val budget = batchBudget / batchSize.coerceAtLeast(1)
            val length = route?.stream?.matched?.durationMs?.takeIf { it > 0 }?.div(1000)?.toInt() ?: song.seconds
            val rate = if (size > 0 && length != null && length > 0) size / length
                else if (route?.stream?.codec?.uppercase() in setOf("FLAC", "ALAC", "WAV")) 140_000L else 24_000L
            val wanted = if (whole && size in 1..budget) size else (rate * seconds).coerceAtLeast(64 * 1024L).coerceAtMost(budget)
            val before = cache.getCachedBytes(key, 0, wanted).coerceAtLeast(0)
            val buffer = ByteArray(32 * 1024)
            var total = 0L
            var checked = 0L
            var eof = false
            while (total < wanted) {
                currentCoroutineContext().ensureActive()
                if (SystemClock.elapsedRealtime() - checked >= 500) {
                    if (!allowed() || connectivity.isActiveNetworkMetered != mobile) {
                        show(token, info.copy(state = PreloadStatus.State.Paused)); return false
                    }
                    if (route != null && System.currentTimeMillis() >= (found[song.id]?.expires ?: Long.MAX_VALUE)) {
                        found.remove(song.id)
                        show(token, info.copy(state = PreloadStatus.State.Expired)); return true
                    }
                    if (route != null && (!sources.isUsableForStream(route.module.info.id) ||
                        sources.module(route.module.info.id) !== route.module)) return false
                    if (route != null) {
                        found[song.id]?.let {
                            if (it.picks != sources.playbackPicks(route.module.info.id, route.module)) return false
                        }
                    }
                    awaitPlayer()
                    show(token, info.copy(state = PreloadStatus.State.Downloading, bytes = total,
                        seconds = if (size > 0 && length != null) (total * length / size).toInt() else null))
                    checked = SystemClock.elapsedRealtime()
                }
                val read = source.read(buffer, 0, minOf(buffer.size.toLong(), wanted - total).toInt())
                if (read == C.RESULT_END_OF_INPUT) { eof = true; break }
                total += read
            }
            source.close() // commit the last cache fragment before reporting saved bytes
            sourceClosed = true
            val cached = cache.getCachedLength(key, 0, total.coerceAtLeast(1)).coerceAtLeast(0)
            show(token, info.copy(state = PreloadStatus.State.Ready, bytes = cached,
                seconds = if (size > 0 && length != null) (cached * length / size).toInt() else null,
                complete = (eof || (size > 0 && total >= size)) && cached >= total,
                cached = before >= total && total > 0))
            return true
        } finally {
            if (!sourceClosed) source.close()
        }
    }
}

