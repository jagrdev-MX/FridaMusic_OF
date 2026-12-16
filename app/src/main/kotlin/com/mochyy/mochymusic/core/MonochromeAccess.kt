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
    private const val supportWeekMs = 7L * 24 * 60 * 60 * 1000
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

    fun noteValidPlayback(context: Context) {
        if (available) synchronized(lock) {
            val state = read(context)
            val count = state.optInt("valid_plays") + 1
            state.put("valid_plays", count)
            if (count >= 10) state.put("pending", true)
            save(context, state)
        }
    }

    fun shouldRemind(context: Context): Boolean {
        if (!donationsEnabled) return false
        return synchronized(lock) {
            val state = read(context)
            val shown = state.optLong("last_shown")
            state.optBoolean("pending") && state.optLong("mono_week") < System.currentTimeMillis() - supportWeekMs &&
                countThisWeek(state, System.currentTimeMillis()) < 4 &&
                System.currentTimeMillis() - shown >= supportMinGapMs
        }
    }

    fun noteShown(context: Context) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val state = read(context)
            recordSharedSlot(state, now)
            save(context, state.put("last_shown", now).put("last_prompt", "monochrome")
                .put("last_support_prompt_shown", now).put("mono_week", now)
                .put("pending", false).put("valid_plays", 0))
        }
    }

    fun noteFridaPromptShown(context: Context) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val state = read(context)
            recordSharedSlot(state, now)
            state.put("frida_week_count", state.optInt("frida_week_count") + 1)
            save(context, state.put("last_prompt", "frida").put("last_support_prompt_shown", now))
        }
    }

    fun canShowAutomatic(context: Context): Boolean = synchronized(lock) {
        countThisWeek(read(context), System.currentTimeMillis()) < 4
    }

    fun canShowFrida(context: Context): Boolean = synchronized(lock) {
        val state = read(context)
        val now = System.currentTimeMillis()
        countThisWeek(state, now) < 4 &&
            !(countThisWeek(state, now) > 0 && state.optBoolean("pending") && state.optLong("mono_week") < now - supportWeekMs &&
                state.optInt("frida_week_count") >= 3)
    }

    fun diagnosticSnapshot(context: Context): String = synchronized(lock) {
        val state = read(context)
        "plays=${state.optInt("valid_plays")}, pending=${state.optBoolean("pending")}, " +
            "shared=${countThisWeek(state, System.currentTimeMillis())}/4, " +
            "next=${java.time.Instant.ofEpochMilli((state.optLong("last_support_prompt_shown") + supportMinGapMs).coerceAtLeast(System.currentTimeMillis()))}"
    }

    private fun countThisWeek(state: JSONObject, now: Long): Int =
        state.optLong("support_week_start").takeIf { it > 0 && now - it < supportWeekMs }
            ?.let { state.optInt("support_week_count") } ?: 0

    private fun recordSharedSlot(state: JSONObject, now: Long) {
        val count = countThisWeek(state, now)
        if (count == 0) {
            state.put("support_week_start", now)
            state.put("frida_week_count", 0)
        }
        state.put("support_week_count", count + 1)
    }

    fun recentlyShown(context: Context): Boolean = synchronized(lock) {
        System.currentTimeMillis() - read(context).optLong("last_support_prompt_shown") < supportMinGapMs
    }
}
