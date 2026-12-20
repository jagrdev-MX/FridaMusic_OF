// TransferArchive.kt

package com.mochyy.mochymusic.importer.transfer

import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.mochyy.mochymusic.constants.AccountChannelHandleKey
import com.mochyy.mochymusic.constants.AccountEmailKey
import com.mochyy.mochymusic.constants.AccountNameKey
import com.mochyy.mochymusic.constants.AuthUserKey
import com.mochyy.mochymusic.constants.DataSyncIdKey
import com.mochyy.mochymusic.constants.DeeplApiKey
import com.mochyy.mochymusic.constants.DiscordAccessTokenKey
import com.mochyy.mochymusic.constants.DiscordLoginStateKey
import com.mochyy.mochymusic.constants.DiscordLoginVerifierKey
import com.mochyy.mochymusic.constants.DiscordProfileKey
import com.mochyy.mochymusic.constants.DiscordRefreshTokenKey
import com.mochyy.mochymusic.constants.DiscordTokenExpiresAtKey
import com.mochyy.mochymusic.constants.EnableDiscordRPCKey
import com.mochyy.mochymusic.constants.EnableLastFMScrobblingKey
import com.mochyy.mochymusic.constants.EnableLibreFmScrobblingKey
import com.mochyy.mochymusic.constants.EnableListenBrainzScrobblingKey
import com.mochyy.mochymusic.constants.InnerTubeCookieKey
import com.mochyy.mochymusic.constants.LastFMSessionKey
import com.mochyy.mochymusic.constants.LastFMUsernameKey
import com.mochyy.mochymusic.constants.LibreFmSessionKey
import com.mochyy.mochymusic.constants.LibreFmUsernameKey
import com.mochyy.mochymusic.constants.ListenBrainzTokenKey
import com.mochyy.mochymusic.constants.ListenBrainzUsernameKey
import com.mochyy.mochymusic.constants.MonochromePlaybackApiTokenKey
import com.mochyy.mochymusic.constants.MonochromeTurnstileJwtExpiryKey
import com.mochyy.mochymusic.constants.MonochromeTurnstileJwtKey
import com.mochyy.mochymusic.constants.OpenRouterApiKey
import com.mochyy.mochymusic.constants.PageIdKey
import com.mochyy.mochymusic.constants.ProxyPasswordKey
import com.mochyy.mochymusic.constants.ProxyUsernameKey
import com.mochyy.mochymusic.constants.TurnstileBypassTokenKey
import com.mochyy.mochymusic.constants.VisitorDataKey
import com.mochyy.mochymusic.playback.StoredKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** the layout of a transfer zip, written by the export and read back by the import, so both sides agree on every name */
internal object TransferArchive {
    const val Format = "mochy-transfer"
    const val FormatVersion = 1

    // the manifest is always the first entry, so the import can check the zip before unpacking gigabytes
    const val ManifestEntry = "manifest.json"
    const val LibraryEntry = "database/library.db"
    const val MediaEntry = "database/media.db"
    const val SettingsEntry = "settings/settings.json"
    const val PrefsPrefix = "settings/prefs/"
    const val LocalSongsEntry = "local_songs.json"
    const val FilesPrefix = "files/"

    // media3's own database, it holds the list of downloads and the index of the download folder
    const val MediaDatabaseName = "exoplayer_internal.db"

    // every shared preferences file of the app's own worth keeping, by its name in the zip and on this phone; logins, tv pairings, module storage and caches stay behind
    val PrefsToCarry = mapOf(
        "audio_lab" to "audio_lab",
        "nanosonic_eq_profiles" to "nanosonic_eq_profiles",
        "listening_signals" to "listening_signals",
        "not_recommended" to com.mochyy.mochymusic.utils.NotRecommended.PREFS_NAME,
        "ai_artists" to com.mochyy.mochymusic.utils.AiMusicFilter.PREFS_NAME,
        "source_modules" to "source_modules",
        "display" to "mochy_settings",
        "mixer" to "mixer",
        "song_eq" to "song_eq",
        "song_tuning" to "song_tuning",
        "recent_searches" to "recent_searches",
        "playlist_added_here" to "playlist_added_here",
        "module_looks" to "module_looks",
        "app_icon" to "app_icon",
        "updates" to com.mochyy.mochymusic.core.updater.PREFS_NAME,
    )

    // creds and api keys never ride along in a backup zip
    val LoginKeys: Set<String> = setOf(
        InnerTubeCookieKey, VisitorDataKey, DataSyncIdKey, AuthUserKey, PageIdKey, AccountNameKey, AccountEmailKey, AccountChannelHandleKey,
        DiscordAccessTokenKey, DiscordRefreshTokenKey, DiscordTokenExpiresAtKey, DiscordLoginStateKey,
        DiscordLoginVerifierKey, DiscordProfileKey, EnableDiscordRPCKey,
        LastFMSessionKey, LastFMUsernameKey, EnableLastFMScrobblingKey,
        LibreFmSessionKey, LibreFmUsernameKey, EnableLibreFmScrobblingKey,
        ListenBrainzTokenKey, ListenBrainzUsernameKey, EnableListenBrainzScrobblingKey,
        MonochromePlaybackApiTokenKey, MonochromeTurnstileJwtKey, MonochromeTurnstileJwtExpiryKey, TurnstileBypassTokenKey,
        OpenRouterApiKey, DeeplApiKey, ProxyUsernameKey, ProxyPasswordKey,
    ).map { it.name }.toSet()

    // what stays behind in the files folder: the streaming cache, settings (sent as json), caches, crash notes, the saved queue, folder picks android won't hand over, and code modules, which only run signed with this app's own key; module files, module data and packs travel
    private val FilesLeftBehind = setOf(
        "exoplayer", "datastore", "cipher_cache", "local_music_folders.txt", "last_crash.txt",
        "persistent_queue.data", "persistent_automix.data", "persistent_player_state.data",
        "code_modules",
    )

    // top-level folders in the files folder that hold songs: downloads and songs shared into mochy; a backup leaves them out to stay small
    val SongFolders = setOf(StoredKind.Downloads.folder, "shared_audio")

    /** true for a top-level name in the files folder that goes into the zip */
    fun carriesFile(name: String): Boolean = name !in FilesLeftBehind &&
        !name.startsWith("changelog_cache_") &&
        !name.startsWith("profileinstaller") &&
        !name.endsWith(".tmp")

    /** settings as typed json, so ints stay ints and sets stay sets on the way back in */
    fun preferencesToJson(preferences: Preferences, skip: Set<String>): JSONObject {
        val out = JSONObject()
        for ((key, value) in preferences.asMap()) {
            if (key.name in skip) continue
            out.put(key.name, typedValue(value) ?: continue)
        }
        return out
    }

    /** shared preferences as typed json, the same shape as the settings */
    fun sharedPreferencesToJson(prefs: SharedPreferences): JSONObject {
        val out = JSONObject()
        for ((key, value) in prefs.all) {
            out.put(key, typedValue(value ?: continue) ?: continue)
        }
        return out
    }

    /** puts typed json back into settings, skipping logins in case an older zip still has them */
    fun jsonIntoPreferences(json: JSONObject, into: MutablePreferences) {
        for (name in json.keys()) {
            if (name in LoginKeys) continue
            val entry = json.optJSONObject(name) ?: continue
            val value = entry.opt("v") ?: continue
            when (entry.optString("t")) {
                "b" -> into[booleanPreferencesKey(name)] = value as? Boolean ?: continue
                "i" -> into[intPreferencesKey(name)] = (value as? Number)?.toInt() ?: continue
                "l" -> into[longPreferencesKey(name)] = (value as? Number)?.toLong() ?: continue
                "f" -> into[floatPreferencesKey(name)] = (value as? Number)?.toFloat() ?: continue
                "d" -> into[doublePreferencesKey(name)] = (value as? Number)?.toDouble() ?: continue
                "s" -> into[stringPreferencesKey(name)] = value as? String ?: continue
                "ss" -> into[stringSetPreferencesKey(name)] = (value as? JSONArray)?.strings() ?: continue
                "bytes" -> into[byteArrayPreferencesKey(name)] = Base64.decode(value as? String ?: continue, Base64.NO_WRAP)
            }
        }
    }

    /** puts typed json back into shared preferences */
    fun jsonIntoSharedPreferences(json: JSONObject, into: SharedPreferences.Editor) {
        for (name in json.keys()) {
            val entry = json.optJSONObject(name) ?: continue
            val value = entry.opt("v") ?: continue
            when (entry.optString("t")) {
                "b" -> into.putBoolean(name, value as? Boolean ?: continue)
                "i" -> into.putInt(name, (value as? Number)?.toInt() ?: continue)
                "l" -> into.putLong(name, (value as? Number)?.toLong() ?: continue)
                "f", "d" -> into.putFloat(name, (value as? Number)?.toFloat() ?: continue)
                "s" -> into.putString(name, value as? String ?: continue)
                "ss" -> into.putStringSet(name, (value as? JSONArray)?.strings() ?: continue)
            }
        }
    }

    /** runs every text value in typed json through change, used to point saved file paths at the new app */
    fun mapStrings(json: JSONObject, change: (String) -> String): JSONObject {
        for (name in json.keys()) {
            val entry = json.optJSONObject(name) ?: continue
            when (entry.optString("t")) {
                "s" -> entry.put("v", change(entry.optString("v")))
                "ss" -> entry.put("v", JSONArray(entry.optJSONArray("v")?.strings().orEmpty().map(change)))
            }
        }
        return json
    }

    private fun typedValue(value: Any): JSONObject? {
        val (type, encoded) = when (value) {
            is Boolean -> "b" to value
            is Int -> "i" to value
            is Long -> "l" to value
            is Float -> "f" to value.toDouble()
            is Double -> "d" to value
            is String -> "s" to value
            is Set<*> -> "ss" to JSONArray(value.filterIsInstance<String>())
            is ByteArray -> "bytes" to Base64.encodeToString(value, Base64.NO_WRAP)
            else -> return null
        }
        return JSONObject().put("t", type).put("v", encoded)
    }

    private fun JSONArray.strings(): Set<String> = (0 until length()).mapNotNull { optString(it, null) }.toSet()
}

/** turns a copied wal-mode database into one plain file, so it can be zipped or moved on its own without losing the newest changes */
internal fun foldIntoOneFile(db: SQLiteDatabase) {
    runCatching { db.disableWriteAheadLogging() }
    val mode = runCatching {
        db.rawQuery("PRAGMA journal_mode=DELETE", null).use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()
    if (mode.equals("delete", ignoreCase = true)) return
    // android kept it in wal mode, so push everything from the wal into the main file instead
    db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
        check(cursor.moveToFirst() && cursor.getInt(0) == 0) { "couldn't fold the wal into ${db.path}" }
    }
}

// copies a live database into one compacted, self-contained file; uses atomic VACUUM INTO when available and falls back to lock+copy on older SQLite
internal fun snapshotDatabase(
    source: File,
    target: File,
    begin: () -> Unit,
    end: () -> Unit,
    vacuumInto: ((String) -> Unit)? = null,
    checkpoint: (() -> Unit)? = null,
) {
    fun cleanSidecars() = listOf("-wal", "-shm", "-journal").forEach { File(target.path + it).delete() }
    target.delete()
    cleanSidecars()

    // SQLite 3.27+ (Android 11+): atomic, consistent, compacted single-file snapshot with zero write-lock stall
    if (vacuumInto != null) {
        val ok = runCatching {
            vacuumInto(target.path)
            target.exists() && target.length() > 0L
        }.getOrDefault(false)
        if (ok) {
            cleanSidecars()
            return
        }
        target.delete()
        cleanSidecars()
    }

    // Flush WAL into the main file before copying so older Android/SQLite versions have minimal WAL to replay
    runCatching { checkpoint?.invoke() }
    val targetWal = File(target.path + "-wal")
    begin()
    try {
        source.copyTo(target, overwrite = true)
        File(source.path + "-wal").takeIf { it.exists() && it.length() > 0L }?.copyTo(targetWal, overwrite = true)
    } finally {
        end()
    }
    SQLiteDatabase.openDatabase(target.path, null, SQLiteDatabase.OPEN_READWRITE).use { copy ->
        foldIntoOneFile(copy)
        copy.rawQuery("PRAGMA quick_check", null).use { cursor ->
            check(cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)) { "snapshot of ${source.name} failed its check" }
        }
    }
    cleanSidecars()
}

/** what the manifest says about a zip, enough to check it and to tell the user what's inside */
data class TransferManifest(
    val formatVersion: Int,
    val createdAt: Long,
    val appId: String,
    val appVersion: String,
    val dataDir: String,
    val databaseVersion: Int,
    val songs: Int,
    val playlists: Int,
    val plays: Int,
    val localSongs: Int,
    val bytes: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("format", TransferArchive.Format)
        .put("version", formatVersion)
        .put("createdAt", createdAt)
        .put("appId", appId)
        .put("appVersion", appVersion)
        .put("dataDir", dataDir)
        .put("databaseVersion", databaseVersion)
        .put("songs", songs)
        .put("playlists", playlists)
        .put("plays", plays)
        .put("localSongs", localSongs)
        .put("bytes", bytes)

    companion object {
        /** null when the json isn't a transfer manifest at all */
        fun fromJson(json: JSONObject): TransferManifest? {
            if (json.optString("format") != TransferArchive.Format) return null
            return TransferManifest(
                formatVersion = json.optInt("version"),
                createdAt = json.optLong("createdAt"),
                appId = json.optString("appId"),
                appVersion = json.optString("appVersion"),
                dataDir = json.optString("dataDir"),
                databaseVersion = json.optInt("databaseVersion"),
                songs = json.optInt("songs"),
                playlists = json.optInt("playlists"),
                plays = json.optInt("plays"),
                localSongs = json.optInt("localSongs"),
                bytes = json.optLong("bytes"),
            )
        }
    }
}
