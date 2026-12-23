package com.mochyy.mochymusic.ui.screens.together

import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.together.RoomProblem

object TogetherRoutes {
    const val Hub = "together"
    const val Create = "together_create"
    const val Join = "together_join"
    const val Room = "together_room"
}

@Composable
internal fun togetherAction(action: () -> Unit): () -> Unit {
    val haptic = LocalHapticFeedback.current
    return {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        action()
    }
}

@Composable
internal fun TogetherSheetHaptics() {
    val haptic = LocalHapticFeedback.current
    DisposableEffect(haptic) {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        onDispose { haptic.performHapticFeedback(HapticFeedbackType.Confirm) }
    }
}

internal object TogetherColors {
    val Sheet = Color(0xFF1E1E1E)
    val Tile = Color(0xFF444446)
    val Seats = Color(0xFF283233)
    val SeatsPlain = Color(0xFF262628)
    val Room = Color(0xFF0B1214)
    val FreeSeat = Color(0xFFD9D9D9)
    val Taken = Color(0xFF59646A)
    val Reachable = Color(0xFF4CD964)
    val Unreachable = Color(0xFFFF5A52)
    val Warning = Color(0xFFFFB340)
}

internal fun problemText(problem: RoomProblem): Int = when (problem) {
    RoomProblem.Offline -> R.string.together_offline
    RoomProblem.CantPlay -> R.string.together_cant_play
    is RoomProblem.Ended -> when (problem.reason) {
        "host_left" -> R.string.together_host_left
        "kicked" -> R.string.together_kicked
        "lost" -> R.string.together_lost
        else -> R.string.together_ended
    }
    is RoomProblem.Refused -> when (problem.code) {
        "no_such_room", "no_room" -> R.string.together_no_room
        "room_full" -> R.string.together_room_full
        "seat_taken" -> R.string.together_seat_taken
        else -> R.string.together_offline
    }
}

internal fun errorText(code: String): Int = problemText(
    when (code) {
        "unavailable" -> RoomProblem.CantPlay
        "ended", "lost", "host_left", "kicked" -> RoomProblem.Ended(code)
        "network", "discovery", "wifi_or_size" -> RoomProblem.Offline
        else -> RoomProblem.Refused(code)
    },
)
