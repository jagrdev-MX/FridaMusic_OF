package com.mochyy.mochymusic.core

import android.content.Context
import android.util.AtomicFile
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.profiles.Profiles
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.flow.MutableSharedFlow

/** Distribution and network identity for the optional Monochrome integration. */
object MonochromeAccess {
    const val donationUrl = "https://apiv2.monochrome.st/donate/?message=From%20FridaMusic"
    const val repositoryUrl = "https://github.com/monochrome-music/mobile"
    // One place to disable the provider if its authorization is withdrawn.
    private const val integrationAuthorized = true
    val available: Boolean get() = integrationAuthorized
    val donationsEnabled: Boolean get() = available
    val userAgent: String = "FridaMusic/${BuildConfig.VERSION_NAME} (Android; ${BuildConfig.APPLICATION_ID})"

    private val lock = Any()
    val supportEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private fun recordPlay(state: JSONObject) {
        val count = (state.optInt("valid_plays") + 1).coerceAtMost(10)
        state.put("valid_plays", count).put("pending", count >= 10)
            .put("waiting_for_next_play", false)
    }
    private fun file(context: Context): AtomicFile {
        val root = Profiles.root(context).apply { mkdirs() }
        return AtomicFile(File(root, "monochrome_support.json"))
    }
    private fun read(context: Context): JSONObject = runCatching {
        JSONObject(file(context).openRead().bufferedReader().use { it.readText() })
    }.getOrDefault(JSONObject())

    private fun save(context: Context, data: JSONObject) {
        val target = file(context)
        val stream = target.startWrite()
        try {
            stream.write(data.toString().toByteArray(Charsets.UTF_8))
            target.finishWrite(stream)
        } catch (e: Exception) {
            target.failWrite(stream)
        }
    }

    fun noteValidPlayback(context: Context) {
        if (available) synchronized(lock) {
            val state = read(context)
            recordPlay(state)
            save(context, state)
            supportEvents.tryEmit(Unit)
        }
    }

    fun shouldRemind(context: Context): Boolean {
        if (!donationsEnabled) return false
        return synchronized(lock) {
            val state = read(context)
            state.optInt("valid_plays") >= 10 && !state.optBoolean("waiting_for_next_play")
        }
    }

    /** If Frida took the same song's slot, wait for another song before showing this notice. */
    fun deferUntilNextPlay(context: Context) {
        synchronized(lock) {
            val state = read(context)
            if (state.optInt("valid_plays") >= 10) save(context, state.put("waiting_for_next_play", true))
        }
    }

    fun noteShown(context: Context) {
        synchronized(lock) {
            val state = read(context)
            save(context, state.put("last_shown", System.currentTimeMillis())
                .put("pending", false).put("valid_plays", 0).put("waiting_for_next_play", false))
        }
    }
}
