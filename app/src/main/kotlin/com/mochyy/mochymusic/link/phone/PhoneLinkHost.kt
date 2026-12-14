// PhoneLinkHost.kt

package com.mochyy.mochymusic.link.phone

import android.content.Context
import androidx.core.content.edit
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.db.InternalDatabase
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.MusicDatabaseVersion
import com.mochyy.mochymusic.di.ApplicationScope
import com.mochyy.mochymusic.link.DeviceKind
import com.mochyy.mochymusic.link.LinkAdvert
import com.mochyy.mochymusic.link.LinkAuth
import com.mochyy.mochymusic.link.LinkCredentials
import com.mochyy.mochymusic.link.LinkControlRoutes
import com.mochyy.mochymusic.link.LinkHttpServer
import com.mochyy.mochymusic.link.LinkIdentity
import com.mochyy.mochymusic.link.LinkPeer
import com.mochyy.mochymusic.link.LinkPlayer
import com.mochyy.mochymusic.link.LinkRequest
import com.mochyy.mochymusic.link.LinkResponse
import com.mochyy.mochymusic.link.LinkSkews
import com.mochyy.mochymusic.link.LinkWire
import com.mochyy.mochymusic.playback.DownloadUtil
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

// the phone's half of the link: remembers paired devices and keeps a small server up so they can sync, stream and steer each other
@Singleton
class PhoneLinkHost @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val internalDatabase: InternalDatabase,
    // lazy so bringing up the link server doesn't eagerly boot ExoPlayer's DownloadManager and cache
    downloadUtil: dagger.Lazy<DownloadUtil>,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences(PairedDeviceStore.Prefs, Context.MODE_PRIVATE)
    private val lock = Any()
    private val _devices = MutableStateFlow(PairedDeviceStore.read(prefs))
    val devices: StateFlow<List<PairedDevice>> = _devices.asStateFlow()

    private val server = LinkHttpServer("PhoneLink", ::route)
    private var advert: LinkAdvert? = null
    private var advertPort = -1

    // devices that said hello lately; a tv with mochy open says it every 20 seconds, a phone as long as it's on screen
    private val _live = MutableStateFlow<Map<String, LiveDevice>>(emptyMap())
    val live: StateFlow<Map<String, LiveDevice>> = _live.asStateFlow()

    // a device that wasn't around a moment ago and just turned up, for "take control when it connects"
    private val _arrivals = MutableSharedFlow<LiveDevice>(extraBufferCapacity = 4)
    val arrivals: SharedFlow<LiveDevice> = _arrivals.asSharedFlow()

    // when computers were last caught up from the backup cloud
    @Volatile private var cloudCaughtUpAt = 0L

    // when each tv last streamed a song from this phone, for the notification's "streaming" line
    private val _lastStream = MutableStateFlow<Map<String, Long>>(emptyMap())
    val lastStream: StateFlow<Map<String, Long>> = _lastStream.asStateFlow()

    private val _foreground = MutableStateFlow(
        runCatching {
            androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        }.getOrDefault(false),
    )

    // mochy is on screen here: other phones are checked on and a steered device is asked what it plays
    val foreground: StateFlow<Boolean> = _foreground.asStateFlow()

    // android auto session keeps the link alive while the car screen is open even when the phone ui is closed
    @Volatile
    private var carActive = false

    val isActiveSurface: Boolean
        get() = _foreground.value || carActive

    private val _notifyShown = MutableStateFlow(prefs.getBoolean(NotifyKey, true))
    val notifyShown: StateFlow<Boolean> = _notifyShown.asStateFlow()

    // the "tell me when the tv syncs" switch
    var notifySync: Boolean
        get() = _notifyShown.value
        set(value) {
            prefs.edit { putBoolean(NotifyKey, value) }
            _notifyShown.value = value
        }

    private val _menuShown = MutableStateFlow(prefs.getBoolean(PlayerMenuKey, true))
    val menuShown: StateFlow<Boolean> = _menuShown.asStateFlow()

    // the "show my devices in the player menu" switch
    var showInPlayerMenu: Boolean
        get() = _menuShown.value
        set(value) {
            prefs.edit { putBoolean(PlayerMenuKey, value) }
            _menuShown.value = value
        }

    // the background switch lives here too so the boot receiver can read it without the settings store, opt in and off by default so closing mochy doesn't keep the process and connected device notification alive in ram
    var staysReachable: Boolean
        get() = prefs.getBoolean(StayKey, false)
        set(value) {
            prefs.edit { putBoolean(StayKey, value) }
            syncBackgroundService()
        }

    // only run the foreground service in the background when the user opted in AND a paired tv can actually use it
    fun shouldRunBackgroundService(): Boolean = staysReachable && _devices.value.any { it.needsBackgroundLink }

    private fun syncBackgroundService() {
        if (shouldRunBackgroundService()) {
            PhoneLinkService.start(context)
        } else {
            PhoneLinkService.stop(context)
            if (!isActiveSurface) stop()
        }
    }

    // goes up whenever the library changes, so a tv only pulls a fresh copy when there is one
    private val revision = AtomicLong(System.currentTimeMillis())
    private var libraryObserver: androidx.room.InvalidationTracker.Observer? = null
    @Volatile private var mark: Pair<Long, String>? = null

    // the library sum each tv was last told "in step" about, so the notice only shows when it got something new
    private val toldLibrary = ConcurrentHashMap<String, String>()

    private val library = PhoneLibraryRoutes(context, database, internalDatabase, downloadUtil)
    private val verifier = LinkAuth.Verifier()
    private val control = LinkControlRoutes(context)
    private val peers = PhonePeers(context, this, scope)
    private val streamLocks = StreamLocks(context, scope)

    // where the link server listens, -1 while it's down
    val port: Int get() = if (server.isRunning) server.port else -1

    fun liveDevices(now: Long = System.currentTimeMillis()): List<LiveDevice> = _live.value.values.filter { now - it.seenAt < LiveForMs }

    fun liveDevice(id: String, now: Long = System.currentTimeMillis()): LiveDevice? = _live.value[id]?.takeIf { now - it.seenAt < LiveForMs }

    // keeps the server, its advert and the library watch up while any device is paired, quiet otherwise
    @Synchronized
    fun refresh() {
        if (_devices.value.isEmpty()) {
            stop()
            return
        }
        watchLibrary()
        val port = server.start(LinkWire.PhonePort)
        // a phone paired while mochy is on screen is checked on straight away, not from the next launch
        if (_foreground.value) peers.start()
        // pairing opens the server before anything is saved, so the advert can't hang on the server being down
        if (advert != null && advertPort == port) return
        advert?.close()
        advertPort = port
        advert = LinkAdvert(
            context,
            LinkWire.PhoneServiceType,
            "FridaMusic ${LinkIdentity.name(context)}",
            port,
            mapOf(
                LinkWire.AttrId to LinkIdentity.id(context),
                LinkWire.AttrName to LinkIdentity.name(context),
                LinkWire.AttrKind to DeviceKind.of(context).wire,
            ),
        )
    }

    // the advert made before android 17 let us on the wi-fi never went out, so it's made again
    fun advertiseAgain() {
        scope.launch(Dispatchers.IO) {
            synchronized(this@PhoneLinkHost) {
                advert?.close()
                advert = null
                advertPort = -1
                refresh()
            }
        }
    }

    @Synchronized
    fun stop() {
        peers.stop()
        unwatchLibrary()
        advert?.close()
        advert = null
        advertPort = -1
        server.stop()
        streamLocks.release()
    }

    fun appShown() {
        _foreground.value = true
        scope.launch(Dispatchers.IO) {
            if (_devices.value.isNotEmpty()) refresh()
            // a moment for the computer to say hello first, since one on this wi-fi syncs straight over it
            delay(CloudCatchUpWaitMs)
            if (_foreground.value && System.currentTimeMillis() - cloudCaughtUpAt >= CloudShare.everyMinutes(context) * 60_000L) catchUpFromCloud()
        }
    }

    // computers that aren't on this wi-fi are caught up from what they last put in the backup cloud, on the backup's own timer
    suspend fun catchUpFromCloud() {
        val away = _devices.value.filter { it.kind == DeviceKind.Desktop && it.mirrorLibrary && liveDevice(it.id) == null }.map { it.id }
        if (away.isEmpty()) return
        cloudCaughtUpAt = System.currentTimeMillis()
        CloudShare.manager(context).takeComputerDrops(away) { id, changes ->
            library.applyChanges(changes, id)
            revision.incrementAndGet()
        }
    }

    fun appHidden() {
        _foreground.value = false
        peers.stop()
        if (!isActiveSurface && !shouldRunBackgroundService()) {
            scope.launch(Dispatchers.IO) {
                if (!isActiveSurface && !shouldRunBackgroundService()) {
                    stop()
                    PhoneLinkService.stop(context)
                }
            }
        }
    }

    fun carSessionShown() {
        carActive = true
        scope.launch(Dispatchers.IO) {
            if (_devices.value.isNotEmpty()) refresh()
        }
    }

    fun carSessionHidden() {
        carActive = false
        if (!isActiveSurface && !shouldRunBackgroundService()) {
            scope.launch(Dispatchers.IO) {
                if (!isActiveSurface && !shouldRunBackgroundService()) {
                    stop()
                    PhoneLinkService.stop(context)
                }
            }
        }
    }

    internal fun onBackgroundServiceStopped() {
        if (!isActiveSurface) {
            scope.launch(Dispatchers.IO) {
                if (!isActiveSurface && !shouldRunBackgroundService()) stop()
            }
        }
    }

    // asks a device in pairing mode to take this phone, with the code its screen shows; the key made here is shared by both from now on
    suspend fun pair(peer: LinkPeer, code: String): Result<PairedDevice> = withContext(Dispatchers.IO) {
        runCatching {
            if (_devices.value.none { it.id == peer.id } && _devices.value.size >= MaxDevices) throw PairException(PairException.Reason.Full)
            val port = server.start(LinkWire.PhonePort)
            // only this phone's public half goes over; the key both sides use is worked out from the two halves and the code, never sent
            val keyPair = LinkAuth.newKeyPair()
            val profile = context.dataStore.data.first()
            val body = JSONObject()
                .put("code", code.trim())
                .put("phoneId", LinkIdentity.id(context))
                .put("phoneName", LinkIdentity.name(context))
                .put("kind", DeviceKind.of(context).wire)
                .put("userName", profile[UsernameKey].orEmpty())
                .put("hasAvatar", !profile[ProfilePicUriKey].isNullOrBlank())
                .put("avatar", avatarStamp(profile))
                .put("port", port)
                .put("pub", LinkAuth.publicText(keyPair))
                .put("protocol", LinkWire.ProtocolVersion)
            LinkWire.postJson("${LinkWire.baseUrl(peer.host, peer.port)}/pair", null, body.toString()).use { response ->
                val text = response.body.string()
                when {
                    response.code == 200 -> Unit
                    response.code == 403 -> throw PairException(PairException.Reason.WrongCode)
                    response.code == 426 -> throw PairException(PairException.Reason.Outdated)
                    response.code == 409 && text == FullReply -> throw PairException(PairException.Reason.Full)
                    else -> throw PairException(PairException.Reason.Failed)
                }
                val reply = JSONObject(text)
                val now = System.currentTimeMillis()
                val kind = DeviceKind.fromWire(reply.optString("kind").ifBlank { null }, peer.kind)
                val id = reply.optString("tvId").ifBlank { peer.id }
                // a device on the old protocol sends no public half; it has to update before it can pair
                val otherPublic = reply.optString("pub").ifBlank { throw PairException(PairException.Reason.Outdated) }
                val key = LinkAuth.sharedKey(keyPair, otherPublic, code, listOf(LinkIdentity.id(context), id))
                    ?: throw PairException(PairException.Reason.Failed)
                val fresh = PairedDevice(id = id, name = "", key = "", kind = kind, pairedAt = now, lastSeenAt = now)
                // pairing again keeps the switches set for it before
                val paired = (_devices.value.firstOrNull { it.id == id } ?: fresh).copy(
                    name = reply.optString("tvName").ifBlank { peer.name },
                    key = key,
                    kind = kind,
                    pairedAt = now,
                    lastSeenAt = now,
                    host = if (kind.isTv) null else peer.host,
                    port = if (kind.isTv) 0 else reply.optInt("port", LinkWire.PhonePort),
                )
                change { list -> list.filterNot { it.id == id } + paired }
                paired
            }
        }.onSuccess { paired ->
            refresh()
            if (!paired.kind.isTv && paired.host != null) markLive(paired, paired.host, paired.port)
            syncBackgroundService()
        }.onFailure {
            if (_devices.value.isEmpty()) stop()
            Timber.tag("Link").w(it, "pairing with ${peer.name} failed")
        }
    }

    // another phone typed the code this one shows: the key is worked out from its public half and ours, and ours goes back in the reply
    internal fun acceptPairing(body: JSONObject, remoteHost: String, code: String): Result<Accepted> {
        val id = body.optString("phoneId").ifBlank { return Result.failure(PairException(PairException.Reason.Failed)) }
        // a phone on the old protocol sends the key itself instead of a public half; it has to update first
        val otherPublic = body.optString("pub").ifBlank { return Result.failure(PairException(PairException.Reason.Outdated)) }
        val previous = _devices.value.firstOrNull { it.id == id }
        if (previous == null && _devices.value.size >= MaxDevices) return Result.failure(PairException(PairException.Reason.Full))
        val keyPair = LinkAuth.newKeyPair()
        val key = LinkAuth.sharedKey(keyPair, otherPublic, code, listOf(id, LinkIdentity.id(context)))
            ?: return Result.failure(PairException(PairException.Reason.Failed))
        val now = System.currentTimeMillis()
        // only phones and tablets pair from this side, a tv always shows the code itself
        val kind = DeviceKind.fromWire(body.optString("kind").ifBlank { null }, DeviceKind.Phone)
        val port = body.optInt("port", LinkWire.PhonePort)
        val device = (previous ?: PairedDevice(id = id, name = "", key = "", kind = kind, pairedAt = now, lastSeenAt = now)).copy(
            name = body.optString("phoneName").ifBlank { "Phone" },
            key = key,
            kind = kind,
            pairedAt = now,
            lastSeenAt = now,
            host = remoteHost,
            port = port,
        )
        change { list -> list.filterNot { it.id == id } + device }
        refresh()
        markLive(device, remoteHost, port, now)
        syncBackgroundService()
        return Result.success(Accepted(device, LinkAuth.publicText(keyPair)))
    }

    // this phone's id and the key it shares with one device, for signing a call to it
    private fun credentials(device: LiveDevice) = LinkCredentials(LinkIdentity.id(context), device.key, LinkSkews.of(device.id))

    // sends one call to a device that's around: a get without a body, a post with one; null when it couldn't be reached or said no
    suspend fun tell(device: LiveDevice, path: String, body: JSONObject? = null): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${LinkWire.baseUrl(device.host, device.port)}$path"
            val response = if (body == null) LinkWire.get(url, credentials(device)) else LinkWire.postJson(url, credentials(device), body.toString())
            response.use { if (it.isSuccessful) JSONObject(it.body.string().ifBlank { "{}" }) else null }
        }.getOrNull()
    }

    // a phone hears about it straight away, a tv at its next hello
    fun unlink(id: String) {
        val live = liveDevice(id)
        forget(id)
        if (live != null && !live.kind.isTv) {
            scope.launch(Dispatchers.IO) {
                runCatching { LinkWire.postJson("${LinkWire.baseUrl(live.host, live.port)}/unlink", credentials(live), "{}").close() }
            }
        }
    }

    // drops a device on this side only, when it unlinked this phone or the person unlinked it here
    internal fun forget(id: String) {
        _live.update { it - id }
        ComputerFiles.forget(id)
        change { list -> list.filterNot { it.id == id } }
        refresh()
        syncBackgroundService()
    }

    fun update(id: String, transform: (PairedDevice) -> PairedDevice) {
        change { list -> list.map { if (it.id == id) transform(it) else it } }
        syncBackgroundService()
    }

    // the device is around at this address: told by its hello, or by answering ours
    internal fun markLive(device: PairedDevice, host: String, port: Int, now: Long = System.currentTimeMillis()) {
        val wasAround = liveDevice(device.id, now) != null
        val live = LiveDevice(device.id, device.name, device.kind, host, port, device.key, now)
        _live.update { it + (device.id to live) }
        if (!device.kind.isTv && (device.host != host || device.port != port)) update(device.id) { it.copy(host = host, port = port) }
        // a computer's shared songs are asked for when it turns up, and again once the list has gone stale
        if (device.kind == DeviceKind.Desktop && (!wasAround || ComputerFiles.stale(device.id, now))) {
            scope.launch(Dispatchers.IO) { ComputerFiles.fetch(device.id, LinkWire.baseUrl(host, port), credentials(live)) }
        }
        if (wasAround) return
        _arrivals.tryEmit(live)
        if (device.kind.isTv && notifySync) PhoneLinkNotices.connected(context, device.name)
    }

    // a phone that just paired with this one hears back at once instead of on the next heartbeat
    fun checkPeersNow() = peers.poke()

    private fun change(transform: (List<PairedDevice>) -> List<PairedDevice>) {
        synchronized(lock) {
            val before = _devices.value
            val after = transform(before)
            if (after == before) return
            _devices.value = after
            PairedDeviceStore.write(prefs, after)
        }
    }

    private fun route(request: LinkRequest): LinkResponse {
        // a device still on the old protocol sends its key in a header; told to update rather than turned away as unpaired, which made it forget this phone
        if (request.header(LinkWire.OldKeyHeader) != null) return LinkResponse.status(426, "update FridaMusic on that device")
        // the call must be signed by a paired device's key; the key itself is never in the call
        val verdict = verifier.check(request) { id -> _devices.value.firstOrNull { it.id == id }?.key }
        val device = verdict.id?.let { id -> _devices.value.firstOrNull { it.id == id } }
            ?: return LinkResponse.refused(LinkIdentity.id(context), verdict.reason ?: "unknown")
        seen(device)
        return when {
            request.path == "/hello" -> hello(request, device)
            request.path == "/avatar" -> avatar()
            request.path == "/library" -> {
                if (!device.mirrorLibrary) return LinkResponse.status(403, "library sharing is off")
                val sent = libraryMark()
                val snapshot = library.snapshot()
                // told once the whole library has gone over, not when the tv only asked for it
                LinkResponse.stream(snapshot.contentType) { out ->
                    snapshot.writer(out)
                    synced(device, sent)
                }
            }
            request.path == "/files" -> LinkResponse.json(if (device.streamLocal) library.files().toString() else "[]")
            request.path.startsWith("/cover/") -> {
                if (!device.streamLocal) return LinkResponse.status(403, "streaming is off")
                library.cover(request.path.removePrefix("/cover/"))
            }
            request.path.startsWith("/file/") -> {
                if (!device.streamLocal) return LinkResponse.status(403, "streaming is off")
                _lastStream.update { it + (device.id to System.currentTimeMillis()) }
                streamLocks.touch()
                library.file(request, request.path.removePrefix("/file/"))
            }
            request.path == "/changes" && request.method == "POST" -> {
                if (device.mirrorLibrary) {
                    library.applyChanges(JSONObject(request.bodyText()), device.id)
                    revision.incrementAndGet()
                }
                LinkResponse.json("{}")
            }
            // a computer keeps in step through this phone's backup cloud while they're apart; the login goes over sealed with their own key
            request.path == "/cloud" -> {
                if (device.kind != DeviceKind.Desktop || !device.mirrorLibrary) return LinkResponse.status(403, "library sharing is off")
                val payload = runBlocking { CloudShare.payload(context) }
                val answer = JSONObject().apply { if (payload != null) put("sealed", LinkAuth.seal(device.key, payload.toString())) }
                LinkResponse.json(answer.toString())
            }
            request.path == "/unlink" && request.method == "POST" -> {
                forget(device.id)
                LinkResponse.json("{}")
            }
            else -> controlled(request, device)
        }
    }

    // a tv says where its remote control listens, a phone where its own link server is
    private fun hello(request: LinkRequest, device: PairedDevice): LinkResponse {
        val port = (request.query["tvPort"] ?: request.query["port"])?.toIntOrNull()?.takeIf { it > 0 }
        if (port != null) markLive(device, request.remoteHost, port)
        val profile = runBlocking { context.dataStore.data.first() }
        val json = JSONObject()
            .put("id", LinkIdentity.id(context))
            .put("name", LinkIdentity.name(context))
            .put("kind", DeviceKind.of(context).wire)
            .put("user", profile[UsernameKey].orEmpty())
            .put("avatar", avatarStamp(profile))
            .put("protocol", LinkWire.ProtocolVersion)
            .put("dbVersion", MusicDatabaseVersion)
            .put("appVersion", BuildConfig.VERSION_NAME)
            .put("rev", revision.get())
            .put("mirror", device.mirrorLibrary)
            .put("stream", device.streamLocal)
            .put("port", this.port)
        if (device.kind.isTv && device.mirrorLibrary) json.put("lib", libraryMark())
        return LinkResponse.json(json.toString())
    }

    // another phone steering this one: only while both allow it, and only while mochy has a screen up here or android auto is open
    private fun controlled(request: LinkRequest, device: PairedDevice): LinkResponse {
        if (device.kind.isTv) return LinkResponse.status(404)
        if (!device.remoteControl) return LinkResponse.status(403, "remote control is off on this phone")
        val connection = LinkPlayer.current() ?: return LinkResponse.status(409, "FridaMusic isn't open on this phone")
        return control.handle(request, connection)
    }

    // likes, library songs and playlists summed up; worked out again only after the library changed
    private fun libraryMark(): String {
        val now = revision.get()
        mark?.takeIf { it.first == now }?.let { return it.second }
        val fresh = runCatching { library.mark() }.getOrElse { now.toString() }
        mark = now to fresh
        return fresh
    }

    // which picture the phone has right now, so a tv fetches it again only when it changed; empty with no picture
    private fun avatarStamp(profile: androidx.datastore.preferences.core.Preferences): String {
        val file = resolveAvatarFile(profile[ProfilePicUriKey].orEmpty()) ?: return ""
        return "${file.length()}:${file.lastModified()}"
    }

    private fun avatar(): LinkResponse {
        val path = runBlocking { context.dataStore.data.first()[ProfilePicUriKey] }.orEmpty()
        val file = resolveAvatarFile(path) ?: return LinkResponse.status(404)
        return LinkResponse.bytes(file.readBytes(), "image/jpeg")
    }

    // Only serve avatar files inside the app's own files or cache directories and within a sane size limit
    private fun resolveAvatarFile(rawPath: String): File? {
        if (rawPath.isBlank()) return null
        val file = File(rawPath.removePrefix("file://"))
        if (!file.isFile || file.length() <= 0L || file.length() > MaxAvatarBytes) return null
        val canonical = runCatching { file.canonicalPath }.getOrNull() ?: return null
        val filesRoot = runCatching { context.filesDir.canonicalPath + File.separator }.getOrNull()
        val cacheRoot = runCatching { context.cacheDir.canonicalPath + File.separator }.getOrNull()
        val insideOwnDir = (filesRoot != null && canonical.startsWith(filesRoot)) ||
            (cacheRoot != null && canonical.startsWith(cacheRoot))
        return if (insideOwnDir) file else null
    }

    // only the tables a tv shows count, a new lyric or format alone isn't worth a whole sync
    private fun watchLibrary() {
        if (libraryObserver != null) return
        val observer = object : androidx.room.InvalidationTracker.Observer(
            arrayOf("song", "artist", "album", "playlist", "playlist_song_map", "event"),
        ) {
            override fun onInvalidated(tables: Set<String>) {
                revision.incrementAndGet()
            }
        }
        libraryObserver = observer
        internalDatabase.invalidationTracker.addObserver(observer)
    }

    private fun unwatchLibrary() {
        val observer = libraryObserver ?: return
        libraryObserver = null
        runCatching { internalDatabase.invalidationTracker.removeObserver(observer) }
    }

    private fun synced(device: PairedDevice, library: String) {
        update(device.id) { it.copy(lastSyncAt = System.currentTimeMillis()) }
        // a refresh for plays or a retry sends the same library, and the notice used to come back after every one of them
        if (toldLibrary.put(device.id, library) == library) return
        if (notifySync) PhoneLinkNotices.synced(context, device.name)
    }

    // persisted at most every 15 minutes so routine tv hellos don't re-encrypt keystore and rewrite flash every minute
    private fun seen(device: PairedDevice) {
        val now = System.currentTimeMillis()
        if (now - device.lastSeenAt < 900_000L) return
        update(device.id) { it.copy(lastSeenAt = now) }
    }

    companion object {
        private const val StayKey = "stay_reachable"
        private const val PlayerMenuKey = "player_menu"
        private const val NotifyKey = "notify_sync"

        // how many devices one phone keeps; past this the list is a chore and the wi-fi gets chatty
        const val MaxDevices = 10

        // a little longer than a hello takes to come round, so a computer here isn't looked for in the cloud
        private const val CloudCatchUpWaitMs = 30_000L

        // what a phone in pairing mode answers when it already has all the devices it takes
        internal const val FullReply = "full"

        // a device that hasn't said hello for this long is closed or gone
        const val LiveForMs = 70_000L
        private const val MaxAvatarBytes = 10L * 1024 * 1024

        // read without hilt by the boot receiver and App.onCreate
        fun hasPairedDevices(context: Context): Boolean =
            PairedDeviceStore.hasAny(context.getSharedPreferences(PairedDeviceStore.Prefs, Context.MODE_PRIVATE))

        fun hasBackgroundCapableDevices(context: Context): Boolean =
            PairedDeviceStore.hasBackgroundCapable(context.getSharedPreferences(PairedDeviceStore.Prefs, Context.MODE_PRIVATE))

        fun staysReachable(context: Context): Boolean =
            context.getSharedPreferences(PairedDeviceStore.Prefs, Context.MODE_PRIVATE).getBoolean(StayKey, false)

        fun shouldStartInBackground(context: Context): Boolean =
            staysReachable(context) && hasBackgroundCapableDevices(context)
    }
}

// a pairing this phone accepted: the device, and this phone's public half for the reply
internal class Accepted(val device: PairedDevice, val publicKey: String)

// why a pairing didn't go through, so the phone can say the right thing
class PairException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { WrongCode, Full, Failed, Outdated }
}
