package com.mochyy.mochymusic.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** Only the visible, expanded player can request a scoped screen-awake mode. */
class PlayerAwakeState {
    var musicExpanded by mutableStateOf(false)
    var videoExpanded by mutableStateOf(false)
    var lyricsVisible by mutableStateOf(false)
    var videoLyricsVisible by mutableStateOf(false)
}

internal val LocalPlayerAwakeState = staticCompositionLocalOf<PlayerAwakeState?> { null }
