// LinkPlayer.kt

package com.mochyy.mochymusic.link

import com.mochyy.mochymusic.playback.PlayerConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// the open app's player, for a paired device that plays, skips or changes something here; null while no screen is up
object LinkPlayer {
    @Volatile var connection: PlayerConnection? = null

    // a quiet stand-in from android auto, for a phone in the car whose own mochy screen was never opened
    @Volatile var background: PlayerConnection? = null

    // toggled when a controlling device taps "see video", so this phone or tv shows the video too
    private val _remoteVideo = MutableStateFlow<Boolean?>(null)
    val remoteVideo: StateFlow<Boolean?> = _remoteVideo.asStateFlow()

    fun setRemoteVideo(on: Boolean) {
        _remoteVideo.value = on
    }

    // the screen's player when there is one, otherwise the car's
    fun current(): PlayerConnection? = connection ?: background

    // only the screen that set it may clear it, so a recreated activity doesn't wipe the new one's player
    fun release(connection: PlayerConnection?) {
        if (connection != null && this.connection === connection) this.connection = null
    }

    fun releaseBackground(connection: PlayerConnection?) {
        if (connection != null && background === connection) background = null
    }
}
