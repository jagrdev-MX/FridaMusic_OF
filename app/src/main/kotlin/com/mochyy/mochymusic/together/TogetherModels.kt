// a listen 2gather room as its server describes it, and what the room screens show

package com.mochyy.mochymusic.together

import kotlinx.serialization.Serializable

@Serializable
data class RoomTrack(
    val yt: String? = null,
    val title: String,
    val artists: List<String> = emptyList(),
    val album: String? = null,
    val durationMs: Long? = null,
    val isrc: String? = null,
    val thumb: String? = null,
)

// listener spot inside a room-based stage: x left-to-right (-1..1), z back-to-front (-1..1), yaw degrees
@Serializable
data class RoomPos(
    val x: Float,
    val z: Float,
    val yaw: Float? = null,
)

@Serializable
data class RoomMember(
    val id: String,
    val handle: String? = null,
    val name: String,
    val avatar: String? = null,
    val host: Boolean = false,
    val seat: Int? = null,
    val pos: RoomPos? = null,
    // dropped off for a moment; their seat waits for them
    val away: Boolean = false,
)

// turns a member's dragged spot or seat slot into coordinates on the stage
fun RoomMember.resolvedPos(size: Int, fallbackIndex: Int = 0): RoomPos {
    pos?.let { return it }
    val slot = seat ?: fallbackIndex.coerceIn(0, (size - 1).coerceAtLeast(0))
    val x = if (size <= 1) 0f else (slot.toFloat() / (size - 1)) * 1.56f - 0.78f
    return RoomPos(x = x, z = -0.35f, yaw = 0f)
}

/** What's playing: true at server time [at] it was [positionMs] in, moving on at [speed] while [playing]. */
@Serializable
data class RoomPlayState(
    val rev: Int = 0,
    val track: RoomTrack? = null,
    val positionMs: Long = 0,
    val at: Long = 0,
    val playing: Boolean = false,
    val speed: Float = 1f,
    /** a new song is loading on every phone */
    val waiting: Boolean = false,
)

@Serializable
data class RoomSuggestion(
    val id: String,
    val track: RoomTrack,
    val by: String = "",
    val byName: String = "",
)

@Serializable
internal data class RoomSnapshot(
    val code: String,
    val size: Int,
    val roomBased: Boolean,
    val official: Boolean = false,
    val members: List<RoomMember> = emptyList(),
    val seats: List<String?> = emptyList(),
    val state: RoomPlayState = RoomPlayState(),
    val next: RoomTrack? = null,
    val suggestions: List<RoomSuggestion> = emptyList(),
)

/** Everything the room screens draw. */
data class RoomUi(
    val server: String,
    val local: Boolean,
    val official: Boolean,
    val code: String,
    val size: Int,
    val roomBased: Boolean,
    val members: List<RoomMember> = emptyList(),
    val seats: List<String?> = emptyList(),
    val state: RoomPlayState = RoomPlayState(),
    val suggestions: List<RoomSuggestion> = emptyList(),
    val memberId: String? = null,
    val isHost: Boolean = false,
    val connected: Boolean = false,
    // defaults to audiolab 3d sims whenever room-based is enabled; off means plain stereo with zero panning
    val use3d: Boolean = roomBased,
) {
    val me: RoomMember? get() = members.firstOrNull { it.id == memberId }
    val host: RoomMember? get() = members.firstOrNull { it.host }
    val listening: Int get() = members.count { !it.away }
}

sealed interface RoomProblem {
    data class Refused(val code: String) : RoomProblem
    data object Offline : RoomProblem
    data class Ended(val reason: String) : RoomProblem
    /** this phone has no source for the song the room is on */
    data object CantPlay : RoomProblem
}
