package com.mochyy.mochymusic.ui.player

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf

/** Each visible player owns its request, so disposing an old style cannot clear a new one's request. */
class PlayerAwakeState {
    private data class Request(
        val music: Boolean = false,
        val video: Boolean = false,
        val lyrics: Boolean = false,
        val videoLyrics: Boolean = false,
        val bedside: Boolean = false,
    )

    private val requests = mutableStateMapOf<Any, Request>()

    val musicExpanded: Boolean get() = requests.values.any { it.music }
    val videoExpanded: Boolean get() = requests.values.any { it.video }
    val lyricsVisible: Boolean get() = requests.values.any { it.lyrics }
    val videoLyricsVisible: Boolean get() = requests.values.any { it.videoLyrics }
    val bedsideAwake: Boolean get() = requests.values.any { it.bedside }

    fun setPlayer(owner: Any, music: Boolean, video: Boolean, lyrics: Boolean) {
        set(owner, Request(music = music, video = video, lyrics = lyrics))
    }

    fun setVideoLyrics(owner: Any, visible: Boolean) {
        set(owner, Request(videoLyrics = visible))
    }

    fun setBedside(owner: Any, awake: Boolean) {
        set(owner, Request(bedside = awake))
    }

    fun release(owner: Any) { requests.remove(owner) }

    private fun set(owner: Any, request: Request) {
        if (request == Request()) release(owner)
        else if (requests[owner] != request) requests[owner] = request
    }
}

internal val LocalPlayerAwakeState = staticCompositionLocalOf<PlayerAwakeState?> { null }
