// the room logic for listen 2gather on the same wi-fi, a straight port of mochy-server's room.ts so phones can't tell the two apart; both pass the same protocol fixtures

package com.mochyy.mochymusic.together.local

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

interface LocalConn {
    fun send(message: JsonObject)
    fun close(code: Int, reason: String)
}

class LocalRoom(
    val code: String,
    private var hostKey: String,
    private var size: Int,
    private var roomBased: Boolean,
    private val maxSize: Int = 6,
    private val now: () -> Long,
    private val onEnd: () -> Unit,
) {
    private data class Pos(val x: Double, val z: Double, val yaw: Double?)
    private class Member(
        val id: String,
        var handle: String? = null,
        var name: String,
        var avatar: String? = null,
        var host: Boolean,
        var seat: Int? = null,
        var pos: Pos? = null,
        var awaySince: Long? = null,
    )
    private class Peer(var memberId: String? = null, var spectator: Boolean = false, val openedAt: Long, val burst: ArrayDeque<Long> = ArrayDeque())
    private class Suggestion(val id: String, val track: JsonObject, val by: String, val byName: String)

    private val members = mutableListOf<Member>()
    private val peers = LinkedHashMap<LocalConn, Peer>()
    private val suggestions = mutableListOf<Suggestion>()
    private var state = PlayState(at = now())
    private var barrier: Barrier? = null
    private var next: JsonElement = JsonNull
    private var emptySince: Long? = now()
    var ended = false
        private set

    private data class PlayState(val rev: Int = 0, val track: JsonElement = JsonNull, val positionMs: Long = 0, val at: Long, val playing: Boolean = false, val speed: Double = 1.0, val waiting: Boolean = false)
    private class Barrier(val rev: Int, val since: Long, val ready: MutableSet<String> = mutableSetOf())

    @Synchronized
    fun open(conn: LocalConn) {
        peers[conn] = Peer(openedAt = now())
    }

    @Synchronized
    fun closed(conn: LocalConn) {
        val peer = peers.remove(conn) ?: return
        val id = peer.memberId ?: return
        if (ended) return
        val member = members.firstOrNull { it.id == id } ?: return
        if (connOf(id) != null) return
        member.awaySince = now()
        markEmpty()
        broadcast(membersMessage())
        checkBarrier()
    }

    @Synchronized
    fun receive(conn: LocalConn, raw: String) {
        val peer = peers[conn] ?: return
        if (ended) return
        val t = now()
        while (peer.burst.isNotEmpty() && t - peer.burst.first() >= 5_000) peer.burst.removeFirst()
        peer.burst.addLast(t)
        if (peer.burst.size > BurstLimit || raw.length > MaxMessage) return kickConn(conn, 4008, "too_fast")
        val msg = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return error(conn, "bad_message")
        val type = msg.str("t") ?: return error(conn, "bad_message")
        if (type == "ping") return conn.send(obj("t" to "pong", "t0" to (msg.lng("t0") ?: 0), "ts" to t))
        if (peer.memberId == null && !peer.spectator) return if (type == "hello") hello(conn, peer, msg) else error(conn, "say_hello_first")
        if (peer.spectator) return error(conn, "spectator", type)
        val member = members.firstOrNull { it.id == peer.memberId } ?: return kickConn(conn, 4004, "gone")
        when (type) {
            "seat" -> return seat(conn, member, msg["seat"] ?: msg["index"])
            "pos" -> return movePos(conn, member, msg)
            "ready" -> return ready(member, msg["rev"]?.jsonPrimitive?.intOrNull)
            "suggest" -> return suggest(conn, member, msg["track"])
            "leave" -> return leave(member)
        }
        if (!member.host) return error(conn, "not_host", type)
        when (type) {
            "play" -> play(conn, msg)
            "state" -> playState(conn, msg)
            "next" -> nextUp(msg["track"])
            "settings" -> settings(conn, msg)
            "transfer" -> transferHost(conn, member, msg.str("memberId"))
            "kick" -> kick(msg.str("memberId"))
            "unsuggest" -> unsuggest(msg.str("id"))
            "end" -> end("ended")
            else -> error(conn, "unknown", type)
        }
    }

    /** The soonest moment something times out, so the host knows when to call [tick]. */
    @Synchronized
    fun nextDeadline(): Long? {
        if (ended) return null
        val times = mutableListOf<Long>()
        for (peer in peers.values) if (peer.memberId == null && !peer.spectator) times += peer.openedAt + HelloTimeoutMs
        for (m in members) m.awaySince?.let { times += it + if (m.host) hostTimeoutMs(m.id) else GuestGraceMs }
        barrier?.let { times += it.since + BarrierMs }
        emptySince?.let { times += it + EmptyRoomMs }
        return times.minOrNull()
    }

    @Synchronized
    fun tick() {
        if (ended) return
        val t = now()
        for ((conn, peer) in peers.entries.toList()) if (peer.memberId == null && !peer.spectator && t - peer.openedAt >= HelloTimeoutMs) kickConn(conn, 4001, "no_hello")
        var changed = false
        for (m in members.toList()) {
            val away = m.awaySince ?: continue
            if (m.host) {
                if (t - away < hostTimeoutMs(m.id)) continue
                failoverOrEnd(m, null)
                if (ended) return
                changed = false
                continue
            }
            if (t - away < GuestGraceMs) continue
            members.remove(m)
            changed = true
        }
        if (changed) {
            broadcast(membersMessage())
            checkBarrier()
        }
        barrier?.let { if (t - it.since >= BarrierMs) start() }
        emptySince?.let { if (t - it >= EmptyRoomMs) end("idle") }
    }

    @Synchronized
    fun shutdown(reason: String) = end(reason)

    private fun hello(conn: LocalConn, peer: Peer, msg: JsonObject) {
        if (msg["v"]?.jsonPrimitive?.intOrNull != ProtocolVersion) return refuse(conn, "old_protocol")
        if (msg["spectate"]?.jsonPrimitive?.booleanOrNull == true) {
            peer.spectator = true
            return conn.send(welcome(null))
        }
        val name = msg.str("name")?.trim()?.take(32)?.takeIf { it.isNotEmpty() } ?: "Guest"
        val handle = msg.str("handle")?.trim()?.lowercase()?.takeIf { HandlePattern.matches(it) }
        val avatar = msg.str("avatar")?.takeIf { it.startsWith("https://") && it.length <= 500 }
        val isHost = msg.str("hostKey") == hostKey
        var member = if (isHost) members.firstOrNull { it.host } else members.firstOrNull { it.id == msg.str("memberId") && !it.host }
        if (member != null) {
            val old = connOf(member.id)
            if (old != null && old != conn) {
                peers.remove(old)
                old.send(obj("t" to "bye", "reason" to "replaced"))
                old.close(1000, "replaced")
            }
            member.name = name
            member.handle = handle
            member.avatar = avatar
            member.awaySince = null
        } else {
            if (members.size >= size) return refuse(conn, "room_full")
            member = Member(id = randomId(), handle = handle, name = name, avatar = avatar, host = isHost)
            members += member
        }
        peer.memberId = member.id
        emptySince = null
        conn.send(welcome(member))
        broadcast(membersMessage(), except = conn)
    }

    private fun welcome(member: Member?) = buildJsonObject {
        put("t", "welcome")
        put("v", ProtocolVersion)
        put("you", if (member != null) obj("memberId" to member.id, "host" to member.host) else obj("memberId" to null, "host" to false, "spectator" to true))
        put("serverNow", now())
        put("room", buildJsonObject {
            put("code", code)
            put("size", size)
            put("roomBased", roomBased)
            put("official", false)
            put("members", memberViews())
            put("seats", seatsArray())
            put("state", stateObject())
            put("next", next)
            put("suggestions", suggestionsArray())
        })
    }

    private fun seat(conn: LocalConn, member: Member, raw: JsonElement?) {
        if (!roomBased) return error(conn, "not_room_based", "seat")
        if (raw == null || raw is JsonNull) {
            member.seat = null
        } else {
            val index = raw.jsonPrimitive.intOrNull
            if (index == null || index < 0 || index >= size) return error(conn, "bad_seat", "seat")
            if (members.any { it.id != member.id && it.seat == index }) return conn.send(obj("t" to "error", "code" to "seat_taken", "about" to "seat", "index" to index))
            member.seat = index
        }
        member.pos = null
        broadcast(membersMessage())
    }

    // moves a listener freely inside a room-based stage and relays only a tiny delta packet
    private fun movePos(conn: LocalConn, member: Member, msg: JsonObject) {
        if (!roomBased) return error(conn, "not_room_based", "pos")
        val rawX = (msg["x"] as? JsonPrimitive)?.doubleOrNull ?: return error(conn, "bad_pos", "pos")
        val rawZ = (msg["z"] as? JsonPrimitive)?.doubleOrNull ?: return error(conn, "bad_pos", "pos")
        if (!rawX.isFinite() || !rawZ.isFinite()) return error(conn, "bad_pos", "pos")
        val x = round(max(-1.0, min(1.0, rawX)) * 1000.0) / 1000.0
        val z = round(max(-1.0, min(1.0, rawZ)) * 1000.0) / 1000.0
        val rawYaw = (msg["yaw"] as? JsonPrimitive)?.doubleOrNull
        val yaw = if (rawYaw != null && rawYaw.isFinite()) round(max(-180.0, min(180.0, rawYaw)) * 10.0) / 10.0 else null
        val pos = Pos(x, z, yaw)
        member.pos = pos
        broadcast(obj("t" to "pos", "memberId" to member.id, "pos" to posObject(pos)), except = conn)
    }

    private fun play(conn: LocalConn, msg: JsonObject) {
        val track = cleanTrack(msg["track"]) ?: return error(conn, "bad_track", "play")
        val position = max(0L, msg.lng("positionMs") ?: 0)
        val rev = state.rev + 1
        state = PlayState(rev = rev, track = track, positionMs = position, at = now(), waiting = true)
        barrier = Barrier(rev, now())
        broadcast(obj("t" to "load", "rev" to rev, "track" to track, "positionMs" to position))
    }

    private fun ready(member: Member, rev: Int?) {
        val b = barrier ?: return
        if (rev != b.rev) return
        b.ready += member.id
        checkBarrier()
    }

    private fun checkBarrier() {
        val b = barrier ?: return
        val present = members.filter { it.awaySince == null }
        if (present.isNotEmpty() && present.all { it.id in b.ready }) start()
    }

    private fun start() {
        val b = barrier ?: return
        barrier = null
        val at = now() + StartLeadMs
        state = state.copy(at = at, playing = true, waiting = false)
        broadcast(obj("t" to "start", "rev" to b.rev, "atServerMs" to at, "positionMs" to state.positionMs))
    }

    private fun playState(conn: LocalConn, msg: JsonObject) {
        if (msg["rev"]?.jsonPrimitive?.intOrNull != state.rev) return error(conn, "old_rev", "state")
        if (state.waiting) return
        val speed = msg["speed"]?.jsonPrimitive?.doubleOrNull ?: state.speed
        state = state.copy(
            positionMs = max(0L, msg.lng("positionMs") ?: 0),
            playing = msg["playing"]?.jsonPrimitive?.booleanOrNull == true,
            speed = min(4.0, max(0.25, speed)),
            at = now(),
        )
        broadcast(obj("t" to "state", "state" to stateObject()))
    }

    private fun nextUp(raw: JsonElement?) {
        next = if (raw == null || raw is JsonNull) JsonNull else cleanTrack(raw) ?: JsonNull
        broadcast(obj("t" to "next", "track" to next))
    }

    private fun settings(conn: LocalConn, msg: JsonObject) {
        msg["size"]?.jsonPrimitive?.intOrNull?.let { wanted ->
            if (wanted < max(2, members.size) || wanted > maxSize) return error(conn, "bad_size", "settings")
            size = wanted
        }
        msg["roomBased"]?.jsonPrimitive?.booleanOrNull?.let { roomBased = it }
        for (m in members) {
            if (!roomBased || (m.seat != null && m.seat!! >= size)) m.seat = null
            if (!roomBased) m.pos = null
        }
        broadcast(buildJsonObject {
            put("t", "settings")
            put("size", size)
            put("roomBased", roomBased)
            put("members", memberViews())
            put("seats", seatsArray())
        })
    }

    private fun suggest(conn: LocalConn, member: Member, raw: JsonElement?) {
        val track = cleanTrack(raw) ?: return error(conn, "bad_track", "suggest")
        if (suggestions.size >= MaxSuggestions) return error(conn, "suggestions_full", "suggest")
        suggestions += Suggestion(randomId(), track, member.id, member.name)
        broadcast(obj("t" to "suggestions", "items" to suggestionsArray()))
    }

    private fun unsuggest(id: String?) {
        if (suggestions.removeAll { it.id == id }) broadcast(obj("t" to "suggestions", "items" to suggestionsArray()))
    }

    // hands the host seat to another listener currently in the room and rotates the host key
    private fun transferHost(conn: LocalConn, from: Member, memberId: String?) {
        val target = members.firstOrNull { it.id == memberId && !it.host && it.awaySince == null }
            ?: return error(conn, "no_such_member", "transfer")
        from.host = false
        target.host = true
        val nextKey = randomHex(16)
        hostKey = nextKey
        connOf(target.id)?.send(obj("t" to "host", "hostKey" to nextKey))
        broadcast(membersMessage())
    }

    private fun kick(memberId: String?) {
        val target = members.firstOrNull { it.id == memberId && !it.host } ?: return
        members.remove(target)
        connOf(target.id)?.let { kickConn(it, 4003, "kicked") }
        markEmpty()
        broadcast(membersMessage())
    }

    private fun leave(member: Member) {
        if (member.host) return failoverOrEnd(member, "left")
        members.remove(member)
        connOf(member.id)?.let { kickConn(it, 1000, "left") }
        markEmpty()
        broadcast(membersMessage())
        checkBarrier()
    }

    // hands host to the next online listener when the host closes the app or drops, stopping the room when none remain
    private fun failoverOrEnd(departed: Member, closeReason: String?) {
        members.remove(departed)
        if (closeReason != null) connOf(departed.id)?.let { kickConn(it, 1000, closeReason) }
        val next = nextHostCandidate() ?: return end("host_left")
        next.host = true
        val nextKey = randomHex(16)
        hostKey = nextKey
        connOf(next.id)?.send(obj("t" to "host", "hostKey" to nextKey))
        broadcast(membersMessage())
        checkBarrier()
    }

    private fun nextHostCandidate(excludingId: String? = null): Member? =
        members.firstOrNull { it.id != excludingId && !it.host && it.awaySince == null }

    private fun hostTimeoutMs(hostId: String): Long =
        if (nextHostCandidate(hostId) != null) HostFailoverMs else HostGraceMs

    private fun end(reason: String) {
        if (ended) return
        ended = true
        for (conn in peers.keys.toList()) kickConn(conn, 1000, reason)
        onEnd()
    }

    private fun markEmpty() {
        if (emptySince == null && members.all { it.awaySince != null }) emptySince = now()
    }

    private fun connOf(memberId: String): LocalConn? = peers.entries.firstOrNull { it.value.memberId == memberId }?.key

    private fun posObject(pos: Pos) = buildJsonObject {
        put("x", pos.x)
        put("z", pos.z)
        pos.yaw?.let { put("yaw", it) }
    }

    private fun memberViews() = buildJsonArray {
        for (m in members) add(buildJsonObject {
            put("id", m.id)
            m.handle?.let { put("handle", it) }
            put("name", m.name)
            if (m.avatar == null) put("avatar", JsonNull) else put("avatar", m.avatar!!)
            put("host", m.host)
            if (m.seat == null) put("seat", JsonNull) else put("seat", m.seat!!)
            put("away", m.awaySince != null)
            m.pos?.let { put("pos", posObject(it)) }
        })
    }

    private fun seatsArray(): JsonArray = buildJsonArray {
        if (roomBased) repeat(size) { i -> add(members.firstOrNull { it.seat == i }?.id?.let(::JsonPrimitive) ?: JsonNull) }
    }

    private fun stateObject() = obj(
        "rev" to state.rev, "track" to state.track, "positionMs" to state.positionMs, "at" to state.at,
        "playing" to state.playing, "speed" to state.speed, "waiting" to state.waiting,
    )

    private fun suggestionsArray() = buildJsonArray {
        for (s in suggestions) add(obj("id" to s.id, "track" to s.track, "by" to s.by, "byName" to s.byName))
    }

    private fun membersMessage() = obj("t" to "members", "members" to memberViews(), "seats" to seatsArray())

    private fun broadcast(message: JsonObject, except: LocalConn? = null) {
        for (conn in peers.keys.toList()) if (conn != except) conn.send(message)
    }

    private fun error(conn: LocalConn, code: String, about: String? = null) = conn.send(obj("t" to "error", "code" to code, "about" to about))

    private fun refuse(conn: LocalConn, code: String) {
        conn.send(obj("t" to "error", "code" to code, "about" to "hello"))
        kickConn(conn, 4003, code)
    }

    private fun kickConn(conn: LocalConn, code: Int, reason: String) {
        peers.remove(conn)
        conn.send(obj("t" to "bye", "reason" to reason))
        conn.close(code, reason)
    }

    companion object {
        const val ProtocolVersion = 1
        const val HelloTimeoutMs = 10_000L
        const val GuestGraceMs = 30_000L
        const val HostFailoverMs = 15_000L
        const val HostGraceMs = 60_000L
        const val EmptyRoomMs = 120_000L
        const val BarrierMs = 6_000L
        const val StartLeadMs = 700L
        private const val MaxSuggestions = 20
        private const val MaxMessage = 16_384
        private const val BurstLimit = 80
        private val YouTubeId = Regex("^[A-Za-z0-9_-]{11}$")
        private val HandlePattern = Regex("^[a-z0-9._]{2,24}$")

        private fun randomId(): String = randomHex(8)

        private fun randomHex(byteCount: Int): String {
            val bytes = ByteArray(byteCount).also(java.security.SecureRandom()::nextBytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        // the same cleaning the server does: a title is required, text is cut, odd fields dropped
        fun cleanTrack(raw: JsonElement?): JsonObject? {
            val r = raw as? JsonObject ?: return null
            val title = r.str("title")?.trim()?.take(300)?.takeIf { it.isNotEmpty() } ?: return null
            return buildJsonObject {
                r.str("yt")?.takeIf(YouTubeId::matches)?.let { put("yt", it) }
                put("title", title)
                put("artists", buildJsonArray { (r["artists"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.take(200)?.takeIf(String::isNotEmpty) }?.take(10)?.forEach { add(JsonPrimitive(it)) } })
                r.str("album")?.trim()?.take(300)?.takeIf(String::isNotEmpty)?.let { put("album", it) }
                r.lng("durationMs")?.takeIf { it in 1 until 86_400_000 }?.let { put("durationMs", it) }
                r.str("isrc")?.uppercase()?.takeIf { Regex("^[A-Z]{2}[A-Z0-9]{3}\\d{7}$").matches(it) }?.let { put("isrc", it) }
                r.str("thumb")?.takeIf { it.startsWith("https://") && it.length <= 1000 }?.let { put("thumb", it) }
            }
        }

        private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        private fun JsonObject.lng(key: String) = (this[key] as? JsonPrimitive)?.longOrNull ?: (this[key] as? JsonPrimitive)?.doubleOrNull?.toLong()

        internal fun obj(vararg pairs: Pair<String, Any?>): JsonObject = buildJsonObject {
            for ((key, value) in pairs) put(key, value.toJson())
        }

        private fun Any?.toJson(): JsonElement = when (this) {
            null -> JsonNull
            is JsonElement -> this
            is String -> JsonPrimitive(this)
            is Number -> JsonPrimitive(this)
            is Boolean -> JsonPrimitive(this)
            else -> JsonPrimitive(toString())
        }
    }
}
