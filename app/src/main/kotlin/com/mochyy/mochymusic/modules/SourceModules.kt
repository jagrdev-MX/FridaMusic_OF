// where songs play and download from: the provider order and the download order over youtube and the modules that add audio, and the walk down each

package com.mochyy.mochymusic.modules

import android.content.Context
import androidx.core.content.edit
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.SourceModule
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.module.monochrome.MonochromeModule
import com.mochyy.mochymusic.modules.security.ModuleUrlGuard
import com.mochyy.mochymusic.utils.DataSaver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SourceModules @Inject constructor(
    @ApplicationContext private val context: Context,
    private val registry: ModuleRegistry,
) {
    private val prefs = context.getSharedPreferences("source_modules", Context.MODE_PRIVATE)

    // where modules look songs up, apart from whoever asked, so a call that won't stop never keeps a song waiting
    private val resolveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private data class ResolveKey(val module: SourceModule, val track: TrackQuery, val picks: Map<String, String>)
    private class PendingResolve(val answer: kotlinx.coroutines.Deferred<ResolveResult>, var readers: Int = 0)
    private val pendingResolves = mutableMapOf<ResolveKey, PendingResolve>()

    // Playback can join a still-running preload without issuing another search or grant request.
    // No completed grants are retained here; expiry-aware reuse belongs to Preloader.
    private suspend fun resolveShared(module: SourceModule, track: TrackQuery, picks: Map<String, String>): ResolveResult {
        val key = ResolveKey(module, track, picks.toMap())
        val pending = synchronized(pendingResolves) {
            pendingResolves.getOrPut(key) {
                PendingResolve(resolveScope.async { module.resolve(track, key.picks) })
            }.also { it.readers++ }
        }
        return try { pending.answer.await() } finally {
            synchronized(pendingResolves) {
                if (--pending.readers == 0) {
                    pendingResolves.remove(key)
                    pending.answer.cancel()
                }
            }
        }
    }

    // provider order, the order songs are looked for in across the modules and youtube music, each song plays from the first switched on provider that has it, youtube is on unless the user turns it off and then a song none of the modules have is skipped rather than quietly played from youtube

    private val _order = MutableStateFlow(readOrder())

    val order: StateFlow<List<String>> = _order.asStateFlow()
    private val _removedStream = MutableStateFlow(prefs.getStringSet("removed_stream", emptySet())?.toSet().orEmpty())
    val removedStream: StateFlow<Set<String>> = _removedStream.asStateFlow()
    private val _removedDownload = MutableStateFlow(prefs.getStringSet("removed_download", emptySet())?.toSet().orEmpty())
    val removedDownload: StateFlow<Set<String>> = _removedDownload.asStateFlow()

    fun setStreamIncluded(id: String, included: Boolean) {
        val next = if (included) _removedStream.value - id else _removedStream.value + id
        if (!included && _order.value.count { it !in next && isUsable(it) } == 0) return
        prefs.edit { putStringSet("removed_stream", next) }
        _removedStream.value = next
    }

    fun setDownloadIncluded(id: String, included: Boolean) {
        val next = if (included) _removedDownload.value - id else _removedDownload.value + id
        if (!included && _downloadOrder.value.count { it !in next && isUsableForDownload(it) } == 0) return
        prefs.edit { putStringSet("removed_download", next) }
        _removedDownload.value = next
    }

    fun isUsableForStream(id: String): Boolean = id !in _removedStream.value && isUsable(id)

    private fun readOrder(): List<String> {
        var saved = prefs.getString("provider_order", null)?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        // monochrome is preferred when it has the song since its lossless, first by default and moved to the top once for orders saved before it was
        if (!prefs.getBoolean("order_monochrome_first", false)) {
            saved = listOf(MonochromeModule.Id) + saved.filter { it != MonochromeModule.Id }
            prefs.edit {
                putString("provider_order", (saved + KnownOrder).distinct().joinToString(","))
                putBoolean("order_monochrome_first", true)
            }
        }
        return (saved + KnownOrder).distinct()
    }

    fun setOrder(ids: List<String>) {
        val full = (ids + _order.value).distinct()
        prefs.edit { putString("provider_order", full.joinToString(",")) }
        _order.value = full
        // keep the modules screen in step so opening or sorting there never snaps the streaming order back
        val moduleIds = full.filter { it != YouTubeId }
        if (moduleIds.isNotEmpty()) registry.setOrder(moduleIds)
    }

    /** a new order for the providers a page shows; the ones it hides (modules switched off) keep their places */
    fun setVisibleOrder(visible: List<String>) = setOrder(reorderVisible(_order.value, visible))

    // downloads walk their own order, started as a copy of the playback one, since a kept file may want another source than what plays
    private val _downloadOrder = MutableStateFlow(readDownloadOrder())

    val downloadOrder: StateFlow<List<String>> = _downloadOrder.asStateFlow()

    private fun readDownloadOrder(): List<String> {
        val saved = prefs.getString("download_order", null)?.split(',')?.filter { it.isNotBlank() }
        if (saved != null) return (saved + KnownOrder).distinct()
        val copy = _order.value
        prefs.edit { putString("download_order", copy.joinToString(",")) }
        return copy
    }

    fun setDownloadOrder(ids: List<String>) {
        val full = (ids + _downloadOrder.value).distinct()
        prefs.edit { putString("download_order", full.joinToString(",")) }
        _downloadOrder.value = full
    }

    fun setVisibleDownloadOrder(visible: List<String>) = setDownloadOrder(reorderVisible(_downloadOrder.value, visible))

    private fun reorderVisible(current: List<String>, visible: List<String>): List<String> {
        val shown = visible.toSet()
        val reordered = ArrayDeque(visible)
        return current.map { if (it in shown && reordered.isNotEmpty()) reordered.removeFirst() else it } + reordered
    }

    /** whether [id] can play anything now: catalog backend when a pack is active, a module when on and signed in */
    fun isUsable(id: String): Boolean = isEnabled(id) &&
        ((id == YouTubeId && CatalogBackend.isAvailable.value) || module(id)?.accountState() is AccountState.SignedIn)

    /** whether [id] can give a download: active catalog pack when available, or a module when on and signed in */
    fun isUsableForDownload(id: String): Boolean = id !in _removedDownload.value &&
        ((id == YouTubeId && CatalogBackend.isAvailable.value) || isUsable(id))

    fun nameOf(id: String): String = if (id == YouTubeId) {
        CatalogBackend.activeProviderName.value ?: "Catalog source"
    } else {
        module(id)?.info?.name ?: id
    }

    /** where a song plays from */
    sealed interface Route {
        data class Module(val module: SourceModule, val stream: SourceStream) : Route
        /** hand it to YouTube, by its video id */
        data object YouTube : Route
        /** every provider in [skip] or without it */
        data object Exhausted : Route
    }

    // walks the provider order for a track passing over the providers that already failed on this song, youtube in the order means play it from youtube now, and on undecodable hears of each stream passed over because this phone has no decoder for it
    suspend fun route(
        track: TrackQuery?,
        skip: Set<String>,
        acceptStream: (id: String, stream: SourceStream) -> Boolean = { _, _ -> true },
        onUndecodable: (id: String, stream: SourceStream) -> Unit = { _, _ -> },
    ): Route = walk(_order.value.filter { it !in _removedStream.value }, track, skip, ::isUsableForStream, ::playbackPicks) { id, stream ->
        // a stream this phone has no decoder for would play in silence: the next provider has it
        DeviceDecoders.canPlay(stream).also { playable ->
            if (!playable) {
                android.util.Log.i(Tag, "$id: ${track?.title}: this phone can't decode ${stream.codec} at ${stream.sampleRateHz} Hz, passing over")
                onUndecodable(id, stream)
            }
        } && acceptStream(id, stream)
    }

    /** Resolve ahead in the exact playback order, one provider at a time. */
    suspend fun preloadRoute(track: TrackQuery?, skip: Set<String>, onResolving: suspend (String) -> Unit = {}): Route = withContext(Dispatchers.IO) {
        // Background work is sequential: do not fan out requests behind the playing song.
        for (id in _order.value) {
            currentCoroutineContext().ensureActive()
            if (id in skip || !isUsableForStream(id)) continue
            if (id == CatalogBackend.activeModuleId && isUsableForStream(YouTubeId)) continue
            if (id == YouTubeId) return@withContext Route.YouTube
            val module = module(id) ?: continue
            if (track == null) continue
            onResolving(module.info.name)
            val picks = playbackPicks(id, module)
            val result = try { withTimeoutOrNull(ProviderWait.ms) { resolveShared(module, track, picks) } }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            currentCoroutineContext().ensureActive()
            if (!isUsableForStream(id)) continue
            if (this@SourceModules.module(id) !== module || picks != playbackPicks(id, module)) return@withContext Route.Exhausted
            val stream = (result as? ResolveResult.Found)?.stream
                ?.let { ModuleUrlGuard.sanitizeStream(it, registry.reachOf(id)) }
                ?.takeIf { DeviceDecoders.canPlay(it) } ?: continue
            return@withContext Route.Module(module, stream)
        }
        Route.Exhausted
    }

    /** the download order's walk: the first provider that gives one whole file this phone can play, else youtube */
    suspend fun downloadRoute(track: TrackQuery?, skip: Set<String>): Route =
        walk(_downloadOrder.value.filter { it !in _removedDownload.value }, track, skip, ::isUsableForDownload, { id, _ -> downloadPicks(id) }) { id, stream ->
            // a download is saved as one file, so a stream in pieces or one only a cdm can open can't be kept
            (stream.format == StreamFormat.Progressive && stream.drm == null && DeviceDecoders.canPlay(stream)).also { savable ->
                if (!savable) android.util.Log.i(Tag, "$id: ${track?.title}: can't download a ${stream.format} ${stream.codec} stream, passing over")
            }
        }

    private suspend fun walk(
        order: List<String>,
        track: TrackQuery?,
        skip: Set<String>,
        usable: (String) -> Boolean,
        picksFor: (id: String, module: SourceModule) -> Map<String, String>,
        accept: (id: String, stream: SourceStream) -> Boolean,
    ): Route = withContext(Dispatchers.IO) {
        // the providers worth asking, in order, up to the catalog slot which routes through CatalogBackend
        val activeCatalogId = CatalogBackend.activeModuleId
        val asked = mutableListOf<String>()
        for (id in order) {
            if (id in skip || !usable(id)) continue
            if (id == activeCatalogId && YouTubeId in order && usable(YouTubeId)) continue
            asked += id
            if (id == YouTubeId) break
        }
        // every module ahead of youtube is asked at once, so a slow one up front no longer holds up the rest; answers are still taken in order
        val answers = if (track == null) emptyMap() else asked.mapNotNull { id ->
            val module = module(id) ?: return@mapNotNull null
            id to resolveScope.async {
                runCatching { resolveShared(module, track, picksFor(id, module)) }
                    .onFailure { if (it !is CancellationException) android.util.Log.w(Tag, "$id: resolution failed") }
                    .getOrNull()
            }
        }.toMap()
        try {
            for (id in asked) {
                if (id == YouTubeId) return@withContext Route.YouTube
                val module = module(id) ?: continue
                val answer = answers[id] ?: continue
                // The providers start together, but each pending answer gets its own configured
                // wait. A slow Monochrome check must not leave JioSaavn only a one-millisecond turn.
                val result = withTimeoutOrNull(ProviderWait.ms) { answer.await() }
                if (result == null && answer.isActive) android.util.Log.i(Tag, "$id took longer than ${ProviderWait.ms / 1000} s for ${track?.title}, moving on")
                when (result) {
                    is ResolveResult.Found -> {
                        val safe = ModuleUrlGuard.sanitizeStream(result.stream, registry.reachOf(id)) ?: continue
                        if (!accept(id, safe)) continue
                        android.util.Log.i(Tag, "$id: ${track?.title} -> ${safe.matched.title} (${safe.qualityLabel})")
                        return@withContext Route.Module(module, safe)
                    }
                    is ResolveResult.NotFound -> android.util.Log.i(Tag, "$id: track not found")
                    is ResolveResult.Unavailable -> android.util.Log.i(Tag, "$id: provider unavailable")
                    null -> Unit
                }
            }
            Route.Exhausted
        } finally {
            // the ones further down the order aren't needed once one has the song
            answers.values.forEach { it.cancel() }
        }
    }

    /** every module, whatever it adds; playback only looks at the ones that add audio */
    val entries: StateFlow<List<ModuleEntry>> = registry.entries

    internal fun reachOf(id: String): com.mochyy.mochymusic.modules.security.ModuleUrlGuard.Reach = registry.reachOf(id)

    /** a module songs can play from; null for youtube and for modules that only add lyrics or a look */
    fun module(id: String): SourceModule? =
        (registry.module(id) as? SourceModule)?.takeIf { ModuleFeature.AudioSource in it.adds }

    fun isEnabled(id: String): Boolean = registry.isEnabled(id)

    private val _youTubeEnabled = MutableStateFlow(isEnabled(YouTubeId))

    /** youtube music isn't a module, so it has no entry: the settings watch its switch here */
    val youTubeEnabled: StateFlow<Boolean> = _youTubeEnabled.asStateFlow()

    fun setEnabled(id: String, enabled: Boolean) {
        registry.setEnabled(id, enabled)
        if (id == YouTubeId) _youTubeEnabled.value = enabled
        refresh()
    }

    fun picks(id: String): Map<String, String> = registry.picks(id)
    private val _downloadPicksChanged = MutableStateFlow(0)
    val downloadPicksChanged: StateFlow<Int> = _downloadPicksChanged.asStateFlow()
    fun downloadQualityPick(id: String): String? = prefs.getString("download_quality_$id", null)
    fun setDownloadQualityPick(id: String, optionId: String) {
        prefs.edit { putString("download_quality_$id", optionId) }
        _downloadPicksChanged.value++
    }
    private fun downloadPicks(id: String): Map<String, String> =
        downloadQualityPick(id)?.let { picks(id) + (QualityChoice to it) } ?: picks(id)

    // the picks a song plays with, with data saver on a module's stream quality steps down to its high option or one below its best when it has none, and a lighter pick stays as it is
    fun playbackPicks(id: String, module: SourceModule): Map<String, String> {
        val picks = picks(id)
        if (!DataSaver.isActive(context)) return picks
        val quality = module.choices.firstOrNull { it.id == QualityChoice }?.options ?: return picks
        val cap = quality.indexOfFirst { it.id == SaverOption }.takeIf { it >= 0 } ?: 1
        val picked = quality.indexOfFirst { it.id == picks[QualityChoice] }.takeIf { it >= 0 } ?: 0
        if (picked >= cap || cap >= quality.size) return picks
        return picks + (QualityChoice to quality[cap].id)
    }

    fun setPick(id: String, choiceId: String, optionId: String) = registry.setPick(id, choiceId, optionId)

    fun refresh() {
        registry.refresh()
        val installed = registry.all().filter { ModuleFeature.AudioSource in it.adds }.map { it.info.id }
        slotIn(installed, _order.value, ::setOrder)
        slotIn(installed, _downloadOrder.value, ::setDownloadOrder)
    }

    // a module installed since goes into an order just ahead of youtube
    private fun slotIn(installed: List<String>, current: List<String>, save: (List<String>) -> Unit) {
        val missing = installed.filter { it !in current }
        if (missing.isEmpty()) return
        val at = current.indexOf(YouTubeId).let { if (it < 0) current.size else it }
        save(current.take(at) + missing + current.drop(at))
    }

    companion object {
        private const val Tag = "SourceModules"
        // how long a module may take to find a song before the next provider in the order plays it
        // the choice every module names its stream quality with, and the option data saver steps down to
        const val QualityChoice = "quality"
        private const val SaverOption = "high"
        /** youtube music in the provider order: not a module, and needs no account */
        const val YouTubeId = "youtube"
        // modules added later (jiosaavn, link modules) aren't listed: refresh slots them in just ahead of youtube, where they get asked
        private val KnownOrder = listOf(MonochromeModule.Id, ServiceIds.APPLE_MUSIC, ServiceIds.SPOTIFY, YouTubeId)
    }
}
