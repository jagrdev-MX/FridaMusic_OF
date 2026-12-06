// ServiceLinkResolver.kt

package com.mochyy.mochymusic.backend

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.mochyy.mochymusic.constants.HomeSearchProviderKey
import com.mochyy.mochymusic.constants.PreferredShareLinkSourceKey
import com.mochyy.mochymusic.constants.SpotifyClientModeKey
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves and caches canonical song share links across Spotify, Apple Music, and YouTube Music.
 * When Spotify Client Mode or PreferredShareLinkSource = "spotify" is active, copying a song link
 * anywhere in Mochy produces a real https://open.spotify.com/track/<id> URL.
 */
object ServiceLinkResolver {

    const val SOURCE_AUTO = "auto"
    const val SOURCE_YOUTUBE = "youtube"
    const val SOURCE_SPOTIFY = "spotify"
    const val SOURCE_APPLE_MUSIC = "applemusic"

    private const val MAX_CACHE = 256
    private val cache = ConcurrentHashMap<String, String>()

    fun trimMemory() {
        cache.clear()
    }

    /** fast cached lookup without hitting the network (used for immediate UI display) */
    fun cachedLink(serviceId: String, song: MediaMetadata): String? =
        cache[cacheKey(serviceId, song)]

    /** resolves the user's preferred share link for [song], falling back to YouTube Music if unavailable */
    suspend fun resolvePreferredSongLink(context: Context, song: MediaMetadata): String? {
        val pref = runCatching { context.dataStore.get(PreferredShareLinkSourceKey, SOURCE_AUTO) }
            .getOrDefault(SOURCE_AUTO)
        val activeHomeProvider = activeProviderId(context)

        val targetService = when (pref) {
            SOURCE_SPOTIFY -> ServiceIds.SPOTIFY
            SOURCE_APPLE_MUSIC -> ServiceIds.APPLE_MUSIC
            SOURCE_YOUTUBE -> null
            else -> activeHomeProvider?.takeIf { ServiceIntegrationBackend.isSignedIn(it) }
        }

        if (targetService != null && ServiceIntegrationBackend.isInstalled(targetService)) {
            resolveLinkFor(targetService, song)?.let { return it }
        }
        return youtubeFallback(song)
    }

    suspend fun activeProviderId(context: Context): String? {
        val explicit = runCatching { context.dataStore.get(HomeSearchProviderKey, "") }.getOrDefault("")
        if (explicit.isNotBlank()) return explicit
        val legacySpotify = runCatching { context.dataStore.get(SpotifyClientModeKey, false) }.getOrDefault(false)
        return if (legacySpotify) ServiceIds.SPOTIFY else null
    }

    /** explicitly resolves a Spotify or Apple Music link for [song] via the installed service pack */
    suspend fun resolveLinkFor(serviceId: String, song: MediaMetadata): String? {
        val key = cacheKey(serviceId, song)
        cache[key]?.let { return it }
        val url = ServiceIntegrationBackend.matchTrackLink(
            serviceId = serviceId,
            title = song.title,
            artists = song.artists.map { it.name },
            album = song.album?.title,
            durationMs = song.duration.takeIf { it > 0 }?.times(1000L),
        )?.takeIf { it.startsWith("https://") }
        if (url != null) {
            if (cache.size >= MAX_CACHE) cache.clear()
            cache[key] = url
        }
        return url
    }

    fun youtubeFallback(song: MediaMetadata): String? =
        if (song.localUri != null || song.id.startsWith("LOCAL_")) null
        else "https://music.youtube.com/watch?v=${song.id}"

    fun providerDisplayName(url: String?): String? = when {
        url == null -> null
        url.contains("open.spotify.com", ignoreCase = true) -> "Spotify"
        url.contains("music.apple.com", ignoreCase = true) -> "Apple Music"
        url.contains("music.youtube.com", ignoreCase = true) -> "YouTube Music"
        else -> null
    }

    suspend fun preferredSourceLabel(context: Context): String? {
        val pref = runCatching { context.dataStore.get(PreferredShareLinkSourceKey, SOURCE_AUTO) }
            .getOrDefault(SOURCE_AUTO)
        val activeHomeProvider = activeProviderId(context)
        return when {
            pref == SOURCE_SPOTIFY && ServiceIntegrationBackend.isInstalled(ServiceIds.SPOTIFY) -> "Spotify"
            pref == SOURCE_APPLE_MUSIC && ServiceIntegrationBackend.isInstalled(ServiceIds.APPLE_MUSIC) -> "Apple Music"
            pref == SOURCE_AUTO && activeHomeProvider != null && ServiceIntegrationBackend.isSignedIn(activeHomeProvider) ->
                ServiceIntegrationBackend.module(activeHomeProvider)?.info?.name
            else -> null
        }
    }

    fun copyToClipboard(context: Context, label: String, url: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText(label, url))
        return true
    }

    private fun cacheKey(serviceId: String, song: MediaMetadata): String =
        "$serviceId|${song.id}|${song.title.lowercase()}|${song.artists.firstOrNull()?.name?.lowercase().orEmpty()}"
}
