// HomeFeedCache.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.core.content.edit
import com.mochyy.mochymusic.utils.HomeVideo
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.ExplorePage
import com.mochyy.mochymusic.module.catalog.HomePage
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import kotlinx.serialization.json.Json
import java.io.File

/** Recognize a real Recaps shelf from catalog playlists and metadata, across UI languages. */
fun HomePage.Section.isRecapsShelf(): Boolean {
    val playlists = items.filterIsInstance<PlaylistItem>()
    if (playlists.isEmpty() || playlists.size != items.size) return false
    val recapCount = playlists.count { it.title.contains("recap", ignoreCase = true) }
    return recapCount >= 2 || (recapCount > 0 &&
        (title.contains("recap", ignoreCase = true) ||
            endpoint?.browseId?.contains("recap", ignoreCase = true) == true))
}

fun HomePage.Section.isNewReleasesShelf(): Boolean {
    val name = title.lowercase()
    val id = endpoint?.browseId.orEmpty().lowercase()
    return "lanzam" in name || "new release" in name || "latest releases" in name || "new_releases" in id
}

fun HomePage.Section.isFeaturedPlaylistsShelf(): Boolean {
    if (items.size < 2 || items.any { it !is PlaylistItem }) return false
    val name = title.lowercase()
    val id = endpoint?.browseId.orEmpty().lowercase()
    return listOf("destacad", "recomend", "featured", "recommended").any { it in name || it in id }
}

// stores each feed payload in its own cache file instead of SharedPreferences so megabytes of json aren't pinned in heap forever
class HomeFeedCache(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.cacheDir, "home_feed").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    fun loadHomePage(): HomePage? = load(KEY_HOME_PAGE)
    fun saveHomePage(value: HomePage) = save(KEY_HOME_PAGE, value)
    fun loadCommunityPlaylists(): List<CommunityPlaylistItem>? = load(KEY_COMMUNITY_PLAYLISTS)
    fun saveCommunityPlaylists(value: List<CommunityPlaylistItem>) = save(KEY_COMMUNITY_PLAYLISTS, value)

    fun loadAllTimeHits(): List<CatalogItem>? = load(KEY_ALL_TIME_HITS)
    fun saveAllTimeHits(value: List<CatalogItem>) = save(KEY_ALL_TIME_HITS, value)

    fun loadExplorePage(): ExplorePage? = load(KEY_EXPLORE_PAGE)
    fun saveExplorePage(value: ExplorePage) = save(KEY_EXPLORE_PAGE, value)

    fun loadLiveShows(): List<HomeVideo>? = load(KEY_LIVE_SHOWS)
    fun saveLiveShows(value: List<HomeVideo>) = save(KEY_LIVE_SHOWS, value)

    fun loadMusicVideos(): List<HomeVideo>? = load(KEY_MUSIC_VIDEOS)
    fun saveMusicVideos(value: List<HomeVideo>) = save(KEY_MUSIC_VIDEOS, value)

    fun loadCategories(): List<HomeCategory>? = load(KEY_CATEGORIES)
    fun saveCategories(value: List<HomeCategory>) = save(KEY_CATEGORIES, value)

    private inline fun <reified T> load(key: String): T? {
        val file = File(dir, "$key.json")
        val raw = runCatching { if (file.isFile) file.readText() else null }.getOrNull()
            ?: migrateLegacy(key, file)
            ?: return null
        return try {
            json.decodeFromString<T>(raw)
        } catch (_: Exception) {
            null
        }
    }

    private inline fun <reified T> save(key: String, value: T) {
        try {
            val encoded = json.encodeToString(value)
            val tmp = File(dir, "$key.json.tmp")
            val target = File(dir, "$key.json")
            tmp.writeText(encoded)
            if (!tmp.renameTo(target)) {
                target.writeText(encoded)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    // one-time migration from the old SharedPreferences store so upgrading users keep warm feeds while emptying the heap-pinned xml
    private fun migrateLegacy(key: String, target: File): String? {
        val legacyFile = File(appContext.filesDir.parentFile, "shared_prefs/home_feed_cache.xml")
        if (!legacyFile.exists()) return null
        val prefs = appContext.getSharedPreferences("home_feed_cache", Context.MODE_PRIVATE)
        val raw = prefs.getString(key, null) ?: return null
        runCatching {
            target.writeText(raw)
            prefs.edit { remove(key) }
            if (prefs.all.isEmpty() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                appContext.deleteSharedPreferences("home_feed_cache")
            }
        }
        return raw
    }

    private companion object {
        const val KEY_HOME_PAGE = "home_page"
        const val KEY_COMMUNITY_PLAYLISTS = "community_playlists"
        const val KEY_ALL_TIME_HITS = "all_time_hits"
        const val KEY_EXPLORE_PAGE = "explore_page"
        const val KEY_LIVE_SHOWS = "live_shows"
        const val KEY_MUSIC_VIDEOS = "music_videos"
        const val KEY_CATEGORIES = "categories"
    }
}
