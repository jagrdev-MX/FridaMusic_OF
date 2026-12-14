// DiscordPresence.kt

package com.mochyy.mochymusic.discord

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** How the Discord status is doing, for the line under the switch. */
enum class PresenceConnection { Off, Idle, Connecting, Live, Retrying, Rejected }

/** The last pictures chosen for the outgoing activity; external registration is not a render receipt. */
data class PresenceImageResolution(
    val largeSource: PresenceImage,
    val smallSource: PresenceImage,
    val largeRequested: PresencePicture?,
    val smallRequested: PresencePicture?,
    val large: PresencePicture?,
    val small: PresencePicture?,
)

// keeps the discord status in step with the player, the music service reports what's playing and this sends it wehn something people can see has changed no faster than the user's refresh interval and takes it down when the music stops
@OptIn(FlowPreview::class)
@Singleton
class DiscordPresence @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: DiscordAuth,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    /** what the player last reported, for the Discord page's preview */
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    val settings: StateFlow<PresenceSettings> = context.dataStore.data
        .map(PresenceSettings::from)
        .stateIn(scope, SharingStarted.Eagerly, PresenceSettings())

    private val _connection = MutableStateFlow(PresenceConnection.Off)
    val connection: StateFlow<PresenceConnection> = _connection.asStateFlow()
    private val _imageResolution = MutableStateFlow<PresenceImageResolution?>(null)
    val imageResolution: StateFlow<PresenceImageResolution?> = _imageResolution.asStateFlow()

    // the sign-in as the status loop last saw it, so the service can skip presence work while discord is off
    @Volatile private var signedInNow = false

    val isActive: Boolean
        get() = auth.isConfigured && signedInNow && settings.value.enabled

    /** goes up when something outside the flows wants the status looked at again */
    private val nudges = MutableStateFlow(0)
    @Volatile private var imageReadyGeneration = 0

    /** the newest edit from the Discord page; saved one at a time, so an older one never wins */
    private val pendingSave = MutableStateFlow<PresenceSettings?>(null)

    private val gatewayLock = Mutex()
    private var gateway: DiscordGateway? = null
    @Volatile private var connectFailures = 0
    @Volatile private var nextConnectAt = 0L
    @Volatile private var rejectedToken: String? = null
    @Volatile private var authFailures = 0

    @Volatile private var lastSent: Sent? = null
    private var lastPictureRetryAt = 0L
    private val recentSends = ArrayDeque<Long>()

    /** Discord's asset address for each picture address, so each one is registered only once */
    private val assetPaths = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > 256
    }

    /** picture addresses Discord wouldn't take, so they aren't offered again and again */
    private val refusedUrls = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var nextAssetAttemptAt = 0L

    private val spinning = SpinningArtwork(scope, onReady = ::imageReady, loadLocal = { source, size -> loadLocalPicture(context, source, size) })
    private val canvasGif = CanvasGif(context, onReady = ::imageReady)

    // covers of local songs and pictures the user picked, put on the web first
    private val uploads = UploadedPictures(context, scope, onReady = ::imageReady)

    private data class Sent(
        val activity: PresenceActivity,
        val largeAsset: String?,
        val smallAsset: String?,
        val largeSource: PresenceImage,
        val smallSource: PresenceImage,
        val readyGeneration: Int,
    )

    init {
        scope.launch {
            auth.ensureCurrentApplication()
            auth.forgetOldLogin()
        }
        scope.launch { follow() }
        scope.launch {
            pendingSave.filterNotNull().collect { edited -> context.dataStore.edit { edited.writeTo(it) } }
        }
    }

    fun save(edited: PresenceSettings) {
        pendingSave.value = edited
    }

    fun update(track: NowPlaying?) {
        _nowPlaying.value = track
    }

    /** Look again now, after the network came back or a spinning picture got made. */
    fun nudge() {
        if (nextConnectAt == Long.MAX_VALUE) nextConnectAt = 0L
        nudges.update { it + 1 }
    }

    @Synchronized
    private fun imageReady() {
        imageReadyGeneration++
        nudge()
    }

    private suspend fun follow() {
        combine(auth.signedIn.onEach { signedInNow = it }, settings.debounce(SettingsSettleMs), _nowPlaying, nudges) { signedIn, settings, track, _ ->
            Triple(signedIn, settings, track)
        }.collectLatest { (signedIn, settings, track) ->
            when {
                !auth.isConfigured || !signedIn || !settings.enabled -> {
                    hide()
                    rejectedToken = null
                    authFailures = 0
                    _connection.value = PresenceConnection.Off
                }
                // paused with "clear status when paused" on: down at once, and playing again brings it back
                track == null || OfflineMode.isOn || (!track.isPlaying && settings.clearOnPause) -> {
                    hide()
                    _connection.value = PresenceConnection.Idle
                }
                else -> show(track, settings)
            }
        }
    }

    // keeps the track on the profile until something changes, a paused song stays up for a while frozen and then comes down so the profile doesn't claim it forever
    private suspend fun show(track: NowPlaying, settings: PresenceSettings) {
        if (!track.isPlaying) {
            val now = System.currentTimeMillis()
            val remaining = KeepPausedMs - (now - track.readAtMs)
            if (remaining <= 0L) {
                hide()
                _connection.value = PresenceConnection.Idle
                return
            }
            send(PresenceActivity.build(track, settings, now), settings)
            // sleep once until the paused timeout instead of waking every refresh interval
            delay(remaining)
            hide()
            _connection.value = PresenceConnection.Idle
            return
        }
        while (true) {
            val now = System.currentTimeMillis()
            send(PresenceActivity.build(track, settings, now), settings)
            delay(settings.refreshSeconds * 1000L)
        }
    }

    private suspend fun send(activity: PresenceActivity, settings: PresenceSettings) {
        if (!worthSending(activity, settings, lastSent)) return

        waitForTurn(settings.refreshSeconds)
        val live = connect() ?: return
        val token = auth.accessToken() ?: return
        val resolvingGeneration = imageReadyGeneration
        val (large, small) = assetsFor(activity, token)
        currentCoroutineContext().ensureActive()
        // Keep the previous activity visible until its replacement has a usable
        // main image. A source change is one presence update, never a clear-and-set.
        val previous = lastSent
        if (large == null && previous != null &&
            (previous.largeSource != settings.largeImage || previous.smallSource != settings.smallImage)
        ) {
            return
        }
        val payload = activity.toJson(DiscordAuth.ClientId, large?.asset, small?.asset)
        if (live.sendPresence(payload)) {
            lastSent = Sent(activity, large?.asset, small?.asset, settings.largeImage, settings.smallImage, resolvingGeneration)
            _imageResolution.value = PresenceImageResolution(
                settings.largeImage, settings.smallImage,
                activity.largeImage, activity.smallImage,
                previewPicture(activity.largeImage, large?.url), previewPicture(activity.smallImage, small?.url),
            )
            recentSends.addLast(System.currentTimeMillis())
            _connection.value = PresenceConnection.Live
        }
    }

    // the same status again isn't worth a message unless a picture is ready now that wasn't last time, a spinning one finished or one discord couldn't take which is retried once a minute
    private fun worthSending(activity: PresenceActivity, settings: PresenceSettings, previous: Sent?): Boolean {
        if (previous == null || !activity.looksLike(previous.activity)) return true
        if (previous.largeSource != settings.largeImage || previous.smallSource != settings.smallImage) return true
        if (previous.readyGeneration != imageReadyGeneration) return true
        if (picturesChanged(activity, previous)) return true
        val missing = listOf(activity.largeImage, activity.smallImage).any { picture ->
            candidatesFor(picture).any { synchronized(assetPaths) { it !in assetPaths } }
        }
        val now = System.currentTimeMillis()
        if (missing && now - lastPictureRetryAt > PictureRetryMs) {
            lastPictureRetryAt = now
            // A transient host or Discord rejection gets another chance, at most once a minute.
            refusedUrls.clear()
            return true
        }
        return false
    }

    // a spinning gif or an uploaded picture that was still being made last time may be ready now
    private fun picturesChanged(activity: PresenceActivity, previous: Sent): Boolean {
        fun readyNow(picture: PresencePicture?, sentAsset: String?): Boolean {
            if (picture !is PresencePicture.Spinning && picture !is PresencePicture.Local && picture !is PresencePicture.Canvas) return false
            val choices = candidatesFor(picture).filterNot { it in refusedUrls }
            val current = synchronized(assetPaths) {
                choices.firstNotNullOfOrNull { assetPaths[it] }
            }
            if (current != sentAsset) return true
            return false
        }
        return readyNow(activity.largeImage, previous.largeAsset) ||
            readyNow(activity.smallImage, previous.smallAsset)
    }

    // spaces messages by the user's refresh interval and keeps under discord's own limit of five status updates in twenty seconds, which closes the connection when crossed
    private suspend fun waitForTurn(refreshSeconds: Int) {
        val now = System.currentTimeMillis()
        val sinceLast = recentSends.lastOrNull()?.let { now - it } ?: Long.MAX_VALUE
        val intervalWait = refreshSeconds * 1000L - sinceLast
        while (recentSends.isNotEmpty() && now - recentSends.first() > BurstWindowMs) recentSends.removeFirst()
        val burstWait = if (recentSends.size >= BurstLimit) recentSends.first() + BurstWindowMs - now else 0L
        val wait = maxOf(intervalWait, burstWait)
        if (wait > 0) delay(wait)
    }

    /** A ready connection, making one if needed. Null while Discord can't be reached. */
    private suspend fun connect(): DiscordGateway? = gatewayLock.withLock {
        gateway?.takeIf { it.isReady }?.let { return@withLock it }
        val token = auth.accessToken() ?: return@withLock null
        if (token == rejectedToken) {
            _connection.value = PresenceConnection.Rejected
            return@withLock null
        }
        if (System.currentTimeMillis() < nextConnectAt) return@withLock null
        _connection.value = if (connectFailures == 0) PresenceConnection.Connecting else PresenceConnection.Retrying

        var opened: DiscordGateway? = null
        val fresh = DiscordGateway(token) { code -> opened?.let { onGatewayClosed(it, code, token) } }
        opened = fresh
        val ready = try {
            fresh.connect()
        } catch (e: CancellationException) {
            fresh.close()
            throw e
        }
        if (ready) {
            gateway = fresh
            connectFailures = 0
            authFailures = 0
            nextConnectAt = 0
            fresh
        } else {
            if (fresh.closeCode == DiscordGateway.CloseAuthFailed) {
                authFailures++
                val renewed = if (authFailures == 1) auth.renew(token) else null
                if (renewed == null || renewed == token) {
                    rejectedToken = token
                    _connection.value = PresenceConnection.Rejected
                    return@withLock null
                }
                nextConnectAt = 0L
                scope.launch { nudge() }
                return@withLock null
            }
            if (DiscordGateway.isTerminalClose(fresh.closeCode)) {
                rejectedToken = token
                _connection.value = PresenceConnection.Rejected
                return@withLock null
            }
            connectFailures++
            // stop hammering offline radios once backoff hits the cap; musicservice calls nudge on reconnect
            if (!isNetworkAvailable()) {
                nextConnectAt = Long.MAX_VALUE
                _connection.value = PresenceConnection.Retrying
                return@withLock null
            }
            val wait = backoffMs()
            nextConnectAt = System.currentTimeMillis() + wait
            _connection.value = PresenceConnection.Retrying
            scope.launch {
                delay(wait)
                nudge()
            }
            null
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Discord or the network closed the connection: open another next time, sooner if it was a token. */
    private fun onGatewayClosed(closed: DiscordGateway, code: Int, token: String) {
        scope.launch {
            val wasCurrent = gatewayLock.withLock {
                (gateway === closed).also { if (it) gateway = null }
            }
            // a connection we closed ourselves isn't news
            if (!wasCurrent) return@launch
            lastSent = null
            Timber.tag(LogTag).d("gateway closed with $code, connecting again")
            if (code == DiscordGateway.CloseAuthFailed) {
                authFailures++
                val renewed = if (authFailures == 1) auth.renew(token) else null
                if (renewed == null || renewed == token) {
                    rejectedToken = token
                    _connection.value = PresenceConnection.Rejected
                    return@launch
                }
            } else if (DiscordGateway.isTerminalClose(code)) {
                rejectedToken = token
                _connection.value = PresenceConnection.Rejected
                return@launch
            }
            connectFailures++
            nextConnectAt = System.currentTimeMillis() + backoffMs()
            _connection.value = PresenceConnection.Retrying
            delay(backoffMs())
            nudge()
        }
    }

    private suspend fun hide() {
        lastSent = null
        _imageResolution.value = null
        val current = gatewayLock.withLock { gateway.also { gateway = null } } ?: return
        // clear first: closing alone can leave the old song up for a minute
        current.sendPresence(null)
        current.close()
    }

    private fun backoffMs(): Long = Backoff[(connectFailures - 1).coerceIn(0, Backoff.lastIndex)]

    /** Hands each picture's address to Discord once and returns Discord's name for it. */
    private data class AssetChoice(val url: String, val asset: String)

    private suspend fun assetsFor(activity: PresenceActivity, token: String): Pair<AssetChoice?, AssetChoice?> {
        val large = candidatesFor(activity.largeImage)
        val small = candidatesFor(activity.smallImage)
        suspend fun choose(options: List<String>): AssetChoice? {
            for (url in options.distinct()) {
                if (url in refusedUrls) continue
                synchronized(assetPaths) { assetPaths[url] }?.let { return AssetChoice(url, it) }
                if (System.currentTimeMillis() < nextAssetAttemptAt) continue
                // Register one URL at a time. A fallback must never be mistaken
                // for the requested cover if the API returns a partial response.
                register(listOf(url), token)
                synchronized(assetPaths) { assetPaths[url] }?.let { return AssetChoice(url, it) }
            }
            return null
        }
        // Give the selected large artwork first access to registration. The
        // changing playback badge must not make it wait behind a fallback logo.
        return choose(large) to choose(small)
    }

    private fun previewPicture(picture: PresencePicture?, url: String?): PresencePicture? = when {
        url == null -> null
        url == PresenceImages.LogoUrl -> PresencePicture.Logo
        picture is PresencePicture.Web -> PresencePicture.Web(url)
        picture is PresencePicture.Status -> if (url == PresenceImages.statusUrl(picture)) picture else PresencePicture.Web(url)
        picture is PresencePicture.Spinning && url != picture.sourceUrl && url.substringBefore('?').endsWith(".gif", ignoreCase = true) -> picture
        picture is PresencePicture.Spinning -> when {
            url == webCoverFallback() -> PresencePicture.Web(url)
            PresenceImages.isWebImage(picture.sourceUrl) -> PresencePicture.Web(picture.sourceUrl)
            else -> PresencePicture.Local(picture.sourceUrl)
        }
        picture is PresencePicture.Canvas && url.substringBefore('?').endsWith(".gif", ignoreCase = true) -> picture
        picture is PresencePicture.Canvas -> if (url == webCoverFallback()) PresencePicture.Web(url)
            else picture.fallback?.let { if (PresenceImages.isWebImage(it)) PresencePicture.Web(it) else PresencePicture.Local(it) }
        picture is PresencePicture.Local && url == webCoverFallback() -> PresencePicture.Web(url)
        else -> picture
    }

    // the addresses that can stand for the picture, best first, a rotating picture falls back to the still artwork while its gif is made or if discord won't take the gif's host
    private fun candidatesFor(picture: PresencePicture?): List<String> = when (picture) {
        null -> emptyList()
        is PresencePicture.Web -> listOfNotNull(picture.url, webCoverFallback(), PresenceImages.LogoUrl).distinct()
        is PresencePicture.Status -> listOfNotNull(PresenceImages.statusUrl(picture), webCoverFallback(), PresenceImages.LogoUrl)
        PresencePicture.Logo -> listOf(PresenceImages.LogoUrl)
        is PresencePicture.Spinning -> if (settings.value.uploadLocalImages) {
            listOfNotNull(spinning.urlFor(picture.sourceUrl, picture.style), stillUrl(picture.sourceUrl), webCoverFallback(), PresenceImages.LogoUrl).distinct()
        } else listOfNotNull(if (PresenceImages.isWebImage(picture.sourceUrl)) picture.sourceUrl else null, webCoverFallback(), PresenceImages.LogoUrl).distinct()
        is PresencePicture.Local -> if (settings.value.uploadLocalImages) {
            listOfNotNull(uploads.urlFor(picture.sourceUrl), webCoverFallback(), PresenceImages.LogoUrl)
        } else listOfNotNull(webCoverFallback(), PresenceImages.LogoUrl)
        is PresencePicture.Canvas -> listOfNotNull(
            if (settings.value.uploadLocalImages) canvasGif.urlFor(picture.title, picture.artist, picture.durationSec, picture.source, picture.fps, picture.size) else null,
            picture.fallback?.let { if (settings.value.uploadLocalImages || PresenceImages.isWebImage(it)) stillUrl(it) else null },
            webCoverFallback(),
            PresenceImages.LogoUrl,
        ).distinct()
    }

    private fun webCoverFallback(): String? = _nowPlaying.value?.let { track ->
        listOfNotNull(track.artworkUrl, track.artistArtworkUrl)
            .firstOrNull { PresenceImages.isWebImage(it) }
    }

    // the still picture behind a spinning one: as it is from the web, uploaded first from the phone
    private fun stillUrl(source: String): String? =
        if (PresenceImages.isWebImage(source)) source else uploads.urlFor(source)

    private suspend fun register(urls: List<String>, token: String, renewed: Boolean = false) {
        val body = buildJsonObject { put("urls", buildJsonArray { urls.forEach { add(JsonPrimitive(it)) } }) }
        val reply = try {
            DiscordHttp.postJson("/applications/${DiscordAuth.ClientId}/external-assets", token, body.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(LogTag).d(e, "couldn't register pictures")
            return
        }
        if (reply.code == 401 && !renewed) {
            auth.renew(token)?.let { register(urls, it, renewed = true) }
            return
        }
        if (!reply.ok) {
            if (reply.code == 429) {
                val waitMs = ((reply.retryAfterSeconds ?: 30.0) * 1_000).toLong().coerceIn(1_000, 60_000)
                nextAssetAttemptAt = System.currentTimeMillis() + waitMs
            }
            Timber.tag(LogTag).d("pictures turned down: HTTP ${reply.code} ${reply.body.take(200)}")
            return
        }
        val registered = runCatching { json.parseToJsonElement(reply.body).jsonArray }.getOrNull() ?: return
        synchronized(assetPaths) {
            urls.forEachIndexed { index, url ->
                val path = registered.getOrNull(index)?.jsonObject?.get("external_asset_path")?.jsonPrimitive?.contentOrNull
                if (path != null) assetPaths[url] = "mp:$path" else refusedUrls.add(url)
            }
        }
    }

    companion object {
        private const val LogTag = "DiscordPresence"

        /** typing in a text box shouldn't send a status per letter */
        private const val SettingsSettleMs = 600L

        private const val KeepPausedMs = 10 * 60_000L
        private const val PictureRetryMs = 60_000L
        private const val BurstLimit = 5
        private const val BurstWindowMs = 20_000L
        private val Backoff = longArrayOf(2_000, 5_000, 15_000, 30_000, 60_000)
    }
}
