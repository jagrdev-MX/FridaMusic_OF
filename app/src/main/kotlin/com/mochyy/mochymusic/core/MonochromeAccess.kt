package com.mochyy.mochymusic.core

import android.content.Context
import android.util.AtomicFile
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.profiles.Profiles
import org.json.JSONObject
import java.io.File

/** Distribution and network identity for the optional Monochrome integration. */
object MonochromeAccess {
    const val donationUrl = "https://apiv2.monochrome.st/donate/?message=From%20FridaMusic"
    const val repositoryUrl = "https://github.com/monochrome-music/mobile"
    // One place to disable the provider if its authorization is withdrawn.
    private const val integrationAuthorized = true
    val available: Boolean get() = integrationAuthorized
    val donationsEnabled: Boolean get() = available
    val userAgent: String = "FridaMusic/${BuildConfig.VERSION_NAME} (Android; ${BuildConfig.APPLICATION_ID})"

    // The shared support scheduler limits both prompts to four slots per week and this gap.
    const val supportMinGapMs = 12L * 60 * 60 * 1000
    private val lock = Any()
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

    fun notePlayback(context: Context) {
        if (available) synchronized(lock) {
            save(context, read(context).put("last_use", System.currentTimeMillis()))
        }
    }

    fun shouldRemind(context: Context): Boolean {
        if (!donationsEnabled) return false
        return synchronized(lock) {
            val state = read(context)
            val shown = state.optLong("last_shown")
            val used = state.optLong("last_use")
            used > shown && state.optString("last_prompt") != "monochrome" &&
                System.currentTimeMillis() - shown >= supportMinGapMs
        }
    }

    fun noteShown(context: Context) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            save(context, read(context).put("last_shown", now).put("last_prompt", "monochrome")
                .put("last_support_prompt_shown", now))
        }
    }

    fun noteFridaPromptShown(context: Context) {
        synchronized(lock) {
            save(context, read(context).put("last_prompt", "frida")
                .put("last_support_prompt_shown", System.currentTimeMillis()))
        }
    }

    fun recentlyShown(context: Context): Boolean = synchronized(lock) {
        System.currentTimeMillis() - read(context).optLong("last_support_prompt_shown") < supportMinGapMs
    }
}
