package com.mochyy.mochymusic.together

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Network
import android.net.NetworkRequest
import android.os.SystemClock
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.eq.AudioLabStore
import com.mochyy.mochymusic.eq.stage.StageObject
import com.mochyy.mochymusic.eq.stage.StagePresets
import com.mochyy.mochymusic.eq.stage.StageSettings
import com.mochyy.mochymusic.eq.stage.StageWalls
import com.mochyy.mochymusic.link.LocalNetworkAccess
import com.mochyy.mochymusic.utils.LanHttpClient
import com.mochyy.mochymusic.together.local.LocalDiscovery
import com.mochyy.mochymusic.together.local.LocalRoom
import com.mochyy.mochymusic.together.local.LocalSocketClient
import com.mochyy.mochymusic.together.local.LocalSocketServer
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import java.security.SecureRandom
import java.net.Inet4Address
import java.net.InetAddress

@Singleton
class Together @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioLab: AudioLabStore,
) {
    internal val json = Json { ignoreUnknownKeys = true }
    internal val clock = RoomClock()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val playback = TogetherPlayback(this, scope)
    private val discovery by lazy { LocalDiscovery(context) }
    private val _room = MutableStateFlow<RoomUi?>(null)
    val room = _room.asStateFlow()
    val errors = MutableSharedFlow<String>(extraBufferCapacity = 8)
    private val _problems = MutableSharedFlow<RoomProblem>(extraBufferCapacity = 8)
    val problems: kotlinx.coroutines.flow.SharedFlow<RoomProblem> = _problems
    private var link: RoomLink? = null
    private var target: Pair<String, Int>? = null
    private var wifiNetwork: Network? = null
    private var hostKey: String? = null
    private var memberId: String? = null
    private var host: LocalHost? = null
    private var pingJob: Job? = null
    private var retryJob: Job? = null
    private var retries = 0
    private var generation = 0
    private var pendingPosJob: Job? = null
    private var lastPosSendAt = 0L
    private var savedStage: StageSettings? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private data class LocalHost(val room: LocalRoom, val server: LocalSocketServer, val unadvertise: () -> Unit, val ticks: Job)

    private fun onWifi(): Boolean {
        return wifiAddress() != null
    }

    private fun wifiAddress(): InetAddress? {
        if (!LocalNetworkAccess.granted(context)) return null
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        // A Wi-Fi with no Internet can coexist with cellular as the default network.
        val addresses = manager.allNetworks.asSequence()
            .filter { manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
            .flatMap { manager.getLinkProperties(it)?.linkAddresses.orEmpty().asSequence() }
            .map { it.address }.filter(LanHttpClient::isPrivateLanAddress).toList()
        return addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull()
    }

    suspend fun createLocal(size: Int, roomBased: Boolean = false): Boolean {
        leave()
        val address = wifiAddress()
        if (address == null || size !in 2..6) { errors.tryEmit("wifi_or_size"); return false }
        wifiNetwork = networkFor(address) ?: run { errors.tryEmit("network"); return false }
        val bytes = ByteArray(4).also(SecureRandom()::nextBytes)
        val code = (bytes.fold(0L) { n, b -> (n shl 8) or (b.toLong() and 255) } % 1_000_000).toString().padStart(6, '0')
        val key = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        val roomServer = LocalRoom(code, key, size, roomBased, now = SystemClock::elapsedRealtime, onEnd = { scope.launch { leave() } })
        val server = LocalSocketServer(roomServer, address)
        val port = withContext(Dispatchers.IO) { runCatching { server.start() }.getOrNull() }
        if (port == null) { errors.tryEmit("network"); return false }
        val advertise = runCatching { discovery.advertise(code, port, address) {
            scope.launch { errors.tryEmit("discovery"); leave() }
        } }.getOrElse {
            server.stop(); errors.tryEmit("discovery"); return false
        }
        val ticks = scope.launch { while (isActive) { delay(500); roomServer.tick() } }
        host = LocalHost(roomServer, server, advertise, ticks)
        hostKey = key
        target = address.hostAddress to port
        _room.value = RoomUi("local", true, false, code, size, roomBased, isHost = true)
        watchWifi()
        connect()
        return true
    }

    suspend fun joinLocal(code: String): Boolean {
        leave()
        if (!onWifi()) { errors.tryEmit("wifi_or_size"); return false }
        wifiNetwork = wifiAddress()?.let(::networkFor) ?: run { errors.tryEmit("network"); return false }
        if (!Regex("[0-9]{6}").matches(code)) { errors.tryEmit("invalid_code"); return false }
        val address = discovery.find(code) ?: run { errors.tryEmit("discovery"); return false }
        target = address
        _room.value = RoomUi("local", true, false, code, 2, false)
        watchWifi()
        connect()
        return true
    }

    private fun connect() {
        val current = _room.value ?: return
        if (host == null && !onWifi()) { errors.tryEmit("network"); leave(); return }
        val address = target ?: return
        val network = wifiNetwork ?: return
        val token = ++generation
        link = LocalSocketClient(address.first, address.second, current.code, network,
            onOpen = { scope.launch { if (token == generation) hello() } },
            onMessage = { message -> scope.launch { if (token == generation) safeReceive(message) } },
            onDrop = { _, reason -> scope.launch { if (token == generation) dropped(reason) } },
        ).also { it.open() }
    }

    private suspend fun hello() {
        val name = context.dataStore.data.first()[UsernameKey]?.trim()?.takeIf { it.isNotEmpty() } ?: "FridaMusic"
        send(buildJsonObject {
            put("t", "hello"); put("v", LocalRoom.ProtocolVersion); put("name", name.take(32))
            hostKey?.let { put("hostKey", it) }
            memberId?.let { put("memberId", it) }
        })
    }

    private fun safeReceive(msg: JsonObject) {
        runCatching { receive(msg) }.onFailure {
            timber.log.Timber.tag("Together").w(it, "Skipped an unreadable room message")
        }
    }

    private fun receive(msg: JsonObject) {
        val current = _room.value ?: return
        when (msg.str("t")) {
            "welcome" -> {
                val snapshot = runCatching { json.decodeFromJsonElement(RoomSnapshot.serializer(), msg.getValue("room")) }.getOrNull()
                if (snapshot == null) { errors.tryEmit("protocol"); leave(); return }
                val you = msg["you"] as? JsonObject
                memberId = you?.str("memberId")
                _room.value = current.copy(size = snapshot.size, roomBased = snapshot.roomBased,
                    members = snapshot.members, seats = snapshot.seats, suggestions = snapshot.suggestions, state = snapshot.state,
                    memberId = memberId, isHost = you?.str("host") == "true", connected = true,
                    use3d = if (current.connected) current.use3d else snapshot.roomBased)
                retries = 0
                clock.reset()
                msg.num("serverNow")?.let(clock::seed)
                pingJob?.cancel()
                pingJob = scope.launch { while (isActive) {
                    send(buildJsonObject { put("t", "ping"); put("t0", SystemClock.elapsedRealtime()) })
                    delay(15_000)
                } }
                playback.attach()
                playback.onState(snapshot.state)
                playback.onNext(snapshot.next)
                if (_room.value?.isHost == true) playback.takeSuggestions(snapshot.suggestions)
                updateStage()
            }
            "pong" -> clock.sample(msg.num("t0") ?: return, msg.num("ts") ?: return)
            "members" -> {
                val members = runCatching { json.decodeFromJsonElement(ListSerializer(RoomMember.serializer()), msg.getValue("members")) }.getOrNull() ?: return
                val isHost = members.any { it.id == memberId && it.host }
                _room.value = current.copy(members = members, seats = decodeSeats(msg["seats"]), isHost = isHost)
                playback.onRoleChanged(isHost)
                updateStage()
            }
            "pos" -> {
                val id = msg.str("memberId") ?: return
                val pos = runCatching { json.decodeFromJsonElement(RoomPos.serializer(), msg.getValue("pos")) }.getOrNull() ?: return
                _room.value = current.copy(members = current.members.map { if (it.id == id) it.copy(pos = pos) else it })
                updateStage()
            }
            "settings" -> {
                val members = runCatching { json.decodeFromJsonElement(ListSerializer(RoomMember.serializer()), msg.getValue("members")) }.getOrNull() ?: return
                val based = msg.str("roomBased") == "true"
                val isHost = members.any { it.id == memberId && it.host }
                _room.value = current.copy(size = msg["size"]?.jsonPrimitive?.intOrNull ?: current.size,
                    roomBased = based, seats = decodeSeats(msg["seats"]), members = members,
                    isHost = isHost, use3d = based)
                if (isHost != current.isHost) playback.onRoleChanged(isHost)
                updateStage()
            }
            "state" -> {
                val state = runCatching { json.decodeFromJsonElement(RoomPlayState.serializer(), msg.getValue("state")) }.getOrNull() ?: return
                if (state.rev < current.state.rev) return
                _room.value = current.copy(state = state)
                playback.onState(state)
            }
            "load" -> {
                val track = runCatching { json.decodeFromJsonElement(RoomTrack.serializer(), msg.getValue("track")) }.getOrNull() ?: return
                val rev = msg["rev"]?.jsonPrimitive?.intOrNull ?: return
                if (rev < current.state.rev) return
                val position = msg.num("positionMs") ?: 0L
                _room.value = current.copy(state = current.state.copy(rev = rev, track = track, positionMs = position, playing = false, waiting = true))
                playback.onLoad(rev, track, position)
            }
            "start" -> {
                val rev = msg["rev"]?.jsonPrimitive?.intOrNull ?: return
                if (rev < current.state.rev) return
                val at = msg.num("atServerMs") ?: return
                val position = msg.num("positionMs") ?: 0L
                _room.value = current.copy(state = current.state.copy(rev = rev, at = at, positionMs = position, waiting = false, playing = true))
                playback.onStart(rev, at, position)
            }
            "host" -> hostKey = msg.str("hostKey")
            "suggestions" -> {
                val items = runCatching { json.decodeFromJsonElement(ListSerializer(RoomSuggestion.serializer()), msg.getValue("items")) }.getOrNull() ?: return
                _room.value = current.copy(suggestions = items)
                if (current.isHost) playback.takeSuggestions(items)
            }
            "next" -> playback.onNext(msg["track"]?.takeIf { it !is JsonNull }?.let {
                runCatching { json.decodeFromJsonElement(RoomTrack.serializer(), it) }.getOrNull()
            })
            "error" -> {
                val code = msg.str("code") ?: "network"
                errors.tryEmit(code)
                if (code in setOf("room_full", "old_protocol", "no_such_room", "say_hello_first")) leave()
            }
            "bye" -> { errors.tryEmit(msg.str("reason") ?: "ended"); leave() }
        }
    }

    private fun dropped(reason: String) {
        val current = _room.value ?: return
        if (reason in setOf("kicked", "no_room", "room_full")) {
            errors.tryEmit(reason)
            leave()
            return
        }
        pingJob?.cancel()
        _room.value = current.copy(connected = false)
        retryJob?.cancel()
        retryJob = scope.launch {
            if (++retries > 6 || (host == null && !onWifi())) { errors.tryEmit("lost"); leave(); return@launch }
            delay(listOf(1_000L, 2_000L, 5_000L, 10_000L, 20_000L, 30_000L)[retries - 1])
            if (_room.value != null) connect()
        }
    }

    internal fun send(message: JsonObject) = link?.send(message) ?: false
    internal fun unavailable() { errors.tryEmit("unavailable"); _problems.tryEmit(RoomProblem.CantPlay) }

    fun pickSeat(index: Int?) {
        send(buildJsonObject {
            put("t", "seat")
            if (index == null) put("index", JsonNull) else put("index", index)
        })
    }

    fun movePosition(x: Float, z: Float, yaw: Float? = null, immediate: Boolean = false) {
        val current = _room.value ?: return
        if (!current.roomBased) return
        val pos = RoomPos(x.coerceIn(-1f, 1f), z.coerceIn(-1f, 1f), yaw?.coerceIn(-180f, 180f))
        _room.value = current.copy(members = current.members.map { if (it.id == current.memberId) it.copy(pos = pos) else it })
        updateStage()
        val sendPos = {
            lastPosSendAt = SystemClock.elapsedRealtime()
            send(buildJsonObject {
                put("t", "pos"); put("x", pos.x); put("z", pos.z)
                pos.yaw?.let { put("yaw", it) }
            })
        }
        pendingPosJob?.cancel()
        val wait = (125L - (SystemClock.elapsedRealtime() - lastPosSendAt)).coerceAtLeast(0)
        if (immediate || wait == 0L) sendPos()
        else pendingPosJob = scope.launch { delay(wait); sendPos() }
    }

    fun suggest(track: RoomTrack) = send(buildJsonObject {
        put("t", "suggest"); put("track", json.encodeToJsonElement(RoomTrack.serializer(), track))
    })
    fun kick(memberId: String) = send(buildJsonObject { put("t", "kick"); put("memberId", memberId) })
    fun transferHost(memberId: String) = send(buildJsonObject { put("t", "transfer"); put("memberId", memberId) })
    fun setUse3d(on: Boolean) { _room.value = _room.value?.copy(use3d = on); updateStage() }

    private fun withStage(edit: (StageSettings) -> StageSettings) {
        if (_room.value?.roomBased != true || _room.value?.use3d != true) return
        if (savedStage == null) savedStage = audioLab.stage.value
        audioLab.updateStage(edit)
    }
    fun moveStageObject(id: Int, x: Float, y: Float, z: Float) = withStage { stage ->
        stage.copy(enabled = true, presetId = null, objects = stage.objects.map {
            if (it.id == id) it.copy(x = x.coerceIn(-1f, 1f), y = y.coerceIn(0f, 1f), z = z.coerceIn(-1f, 1f)) else it
        })
    }
    fun updateStageObject(id: Int, transform: (StageObject) -> StageObject) = withStage { stage ->
        stage.copy(enabled = true, presetId = null, objects = stage.objects.map { if (it.id == id) transform(it) else it })
    }
    fun updateStageListenerY(y: Float) = withStage { stage ->
        stage.copy(enabled = true, listener = stage.listener.copy(y = y.coerceIn(0f, 1f)))
    }
    fun applyStagePreset(preset: StagePresets.Preset) = withStage { stage ->
        StagePresets.apply(stage, preset).copy(enabled = true, listener = stage.listener)
    }
    fun updateStageWalls(walls: StageWalls) = withStage { it.copy(enabled = true, presetId = null, walls = walls) }
    private fun updateStage() {
        val room = _room.value
        val me = room?.me
        if (room?.roomBased != true || room.use3d != true || me == null) {
            savedStage?.let { audioLab.updateStage { _ -> it } }
            savedStage = null
            return
        }
        val pos = me.resolvedPos(room.size, room.members.indexOf(me))
        withStage { stage -> stage.copy(enabled = true,
            listener = stage.listener.copy(x = pos.x, z = pos.z, yaw = pos.yaw ?: 0f)) }
    }
    private fun decodeSeats(value: JsonElement?): List<String?> =
        value?.let { runCatching { json.decodeFromJsonElement(ListSerializer(String.serializer().nullable), it) }.getOrNull() }.orEmpty()

    private fun watchWifi() {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                scope.launch {
                    if (_room.value != null && network == wifiNetwork) {
                        errors.tryEmit("lost")
                        leave()
                    }
                }
            }
        }
        runCatching {
            manager.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), callback)
            networkCallback = callback
        }
    }

    fun leave() {
        val old = _room.value
        if (old?.connected == true) send(buildJsonObject { put("t", if (old.isHost) "end" else "leave") })
        generation++
        _room.value = null
        networkCallback?.let { callback ->
            runCatching { context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback) }
        }
        networkCallback = null
        retryJob?.cancel(); pingJob?.cancel(); pendingPosJob?.cancel()
        playback.detach()
        savedStage?.let { original -> audioLab.updateStage { original } }
        savedStage = null
        link?.close(); link = null
        target = null; wifiNetwork = null; memberId = null; hostKey = null; retries = 0
        host?.let { local ->
            local.ticks.cancel()
            local.unadvertise()
            local.room.shutdown("ended")
            scope.launch(Dispatchers.IO) { local.server.stop() }
        }
        host = null
    }

    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.num(key: String) = this[key]?.jsonPrimitive?.longOrNull

    private fun networkFor(address: InetAddress): Network? {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        return manager.allNetworks.firstOrNull { network ->
            manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
                manager.getLinkProperties(network)?.linkAddresses?.any { it.address == address } == true
        }
    }
}
