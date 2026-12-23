package com.mochyy.mochymusic.together

import kotlinx.serialization.json.JsonObject

/** Room protocol boundary; a future transport can implement this without changing playback or UI. */
interface RoomLink {
    fun open()
    fun send(message: JsonObject): Boolean
    fun close()
}
