// account-level music service integration contract: playlists, saved albums, listening history, search,
// personalized recommendations/algorithm, top stats, link copy/matching, link resolving, and two-way writes

package com.mochyy.mochymusic.module

import kotlinx.serialization.Serializable

/** canonical module ids shared between Mochy core and separate service integration packs */
object ServiceIds {
    const val APPLE_MUSIC = "applemusic"
    const val SPOTIFY = "spotify"
}

/** pseudo-headers exchanged between Mochy's WebView sign-in sheet and service modules */
object ServiceHeaders {
    const val SPOTIFY_COOKIE = "mochy-spotify-cookie"
}

/** localized names Apple Music assigns to the built-in Favorite Songs smart playlist across storefronts */
object AppleMusicFavorites {
    val Names = setOf(
        "favorite songs", "favourite songs",
        "canciones favoritas", "titres favoris", "morceaux favoris",
        "lieblingstitel", "músicas favoritas", "brani preferiti",
        "お気に入り", "お気に入りの曲", "즐겨찾는 노래",
        "lagu favorit", "เพลงโปรด", "bài hát yêu thích",
        "喜爱的歌曲", "喜愛的歌曲", "любимые песни", "المفضلة",
        "favori şarkılar", "ulubione utwory", "favoriete nummers",
        "favoritlåtar", "favorittsanger", "suosikkikappaleet",
        "oblíbené skladby", "kedvenc dalok", "αγαπημένα τραγούδια",
        "שירים מועדפים", "पसंदीदा गाने",
    )

    fun isFavoriteSongs(name: String?, explicitFlag: Boolean? = null): Boolean {
        if (explicitFlag == true) return true
        val cleaned = name?.trim()?.lowercase() ?: return false
        return cleaned in Names
    }
}

/** specific integration capabilities a service module provides */
enum class IntegrationCapability {
    Playlists,
    Albums,
    LikedSongs,
    LibrarySongs,
    History,
    LinkCopy,
    LinkResolve,
    Canvas,
    Playback,
    Search,
    Recommendations,
    TopStats,
    MadeForYou,
    Radio,
    WriteLibrary,
    WritePlaylists,
}

/** lightweight profile metadata for a signed-in external music service */
@Serializable
data class IntegrationProfile(
    val displayName: String? = null,
    val handle: String? = null,
    val avatarUrl: String? = null,
    val region: String? = null,
    val planLabel: String? = null,
    val profileUrl: String? = null,
)

/** a track returned from a service's playlist, album, liked list, history, search, or resolved share link */
@Serializable
data class IntegrationTrack(
    val id: String? = null,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long? = null,
    val artworkUrl: String? = null,
    val shareUrl: String? = null,
    val isrc: String? = null,
    val addedAtMs: Long? = null,
    val playedAtMs: Long? = null,
    val sourceId: String? = null,
)

/** an artist returned from search, top stats, or recommendations */
@Serializable
data class IntegrationArtist(
    val id: String,
    val name: String,
    val genres: List<String> = emptyList(),
    val followers: Long? = null,
    val artworkUrl: String? = null,
    val shareUrl: String? = null,
)

/** a playlist (or virtual liked / library-songs collection) in a signed-in service account */
@Serializable
data class IntegrationPlaylist(
    val id: String,
    val name: String,
    val description: String? = null,
    val trackCount: Int? = null,
    val ownerName: String? = null,
    val ownerUrl: String? = null,
    val artworkUrl: String? = null,
    val shareUrl: String? = null,
    val isLiked: Boolean = false,
    val isLibrary: Boolean = false,
    val isEditable: Boolean = false,
)

/** a saved album in a signed-in service account */
@Serializable
data class IntegrationAlbum(
    val id: String,
    val name: String,
    val artist: String,
    val trackCount: Int? = null,
    val releaseYear: String? = null,
    val artworkUrl: String? = null,
    val shareUrl: String? = null,
    val addedAtMs: Long? = null,
)

/** one listening history entry from an external music service */
@Serializable
data class IntegrationHistoryEntry(
    val track: IntegrationTrack,
    val playedAtMs: Long? = null,
    val contextName: String? = null,
    val contextUrl: String? = null,
)

/** search results from an external service catalog */
@Serializable
data class IntegrationSearchResult(
    val tracks: List<IntegrationTrack> = emptyList(),
    val albums: List<IntegrationAlbum> = emptyList(),
    val artists: List<IntegrationArtist> = emptyList(),
    val playlists: List<IntegrationPlaylist> = emptyList(),
)

/** a personalized home/recommendation shelf (e.g. Made For You, Daily Mixes, New Releases, Smart Radio) */
@Serializable
data class IntegrationShelf(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val kind: String = "mixed",
    val tracks: List<IntegrationTrack> = emptyList(),
    val albums: List<IntegrationAlbum> = emptyList(),
    val playlists: List<IntegrationPlaylist> = emptyList(),
)

/** personal listening stats (Spotify Wrapped-style top tracks & top artists per time range) */
@Serializable
data class IntegrationTopStats(
    val timeRange: String = "short_term",
    val topTracks: List<IntegrationTrack> = emptyList(),
    val topArtists: List<IntegrationArtist> = emptyList(),
)

/** parsed playlist, album, or single track resolved from a public or signed-in service link */
@Serializable
data class ResolvedLinkResult(
    val kind: String,
    val id: String? = null,
    val name: String,
    val ownerName: String? = null,
    val ownerAvatarUrl: String? = null,
    val ownerUrl: String? = null,
    val artworkUrl: String? = null,
    val shareUrl: String? = null,
    val tracks: List<IntegrationTrack>,
    val warnings: List<String> = emptyList(),
)

/**
 * A module that integrates a music service account with Mochy:
 * persistent encrypted session, playlists, saved albums, listening history, catalog search,
 * personalized recommendations/algorithm, top stats, link matching/copy, link resolution, and two-way writes.
 */
interface ServiceIntegrationModule : MochyModule {
    /** canonical service id matching module id (e.g. "applemusic", "spotify") */
    val serviceId: String get() = info.id

    val integrationCapabilities: Set<IntegrationCapability>

    /** cached or verified account profile for the integration screen header */
    fun profile(): IntegrationProfile? = null

    /** user's playlists (plus virtual liked/library collections when supported) */
    suspend fun playlists(limit: Int = 100): List<IntegrationPlaylist> = emptyList()

    /** full track list for a playlist returned by [playlists] */
    suspend fun playlistTracks(playlist: IntegrationPlaylist): List<IntegrationTrack> = emptyList()

    /** user's saved albums */
    suspend fun savedAlbums(limit: Int = 100): List<IntegrationAlbum> = emptyList()

    /** full track list for an album returned by [savedAlbums] */
    suspend fun albumTracks(album: IntegrationAlbum): List<IntegrationTrack> = emptyList()

    /** recent listening history */
    suspend fun listeningHistory(limit: Int = 50): List<IntegrationHistoryEntry> = emptyList()

    /** resolves a share link for this service (signed-in when available, or public catalog fallback) */
    suspend fun resolveLink(url: String): ResolvedLinkResult? = null

    /** builds a canonical copyable share URL for an item kind ("playlist", "album", "track") and id */
    fun shareUrlFor(kind: String, id: String): String? = null

    /** searches this service's catalog for tracks, albums, artists, and playlists */
    suspend fun search(query: String, limit: Int = 20): IntegrationSearchResult = IntegrationSearchResult()

    /** personalized shelves for Home / For You (Made For You, Daily Mixes, New Releases, Discover Weekly, etc.) */
    suspend fun personalizedShelves(): List<IntegrationShelf> = emptyList()

    /** smart radio / custom algorithm track recommendations seeded by service track/artist ids */
    suspend fun recommendations(
        seedTracks: List<String> = emptyList(),
        seedArtists: List<String> = emptyList(),
        limit: Int = 25,
    ): List<IntegrationTrack> = emptyList()

    /** personal top tracks & top artists for a time range ("short_term", "medium_term", "long_term") */
    suspend fun topStats(timeRange: String = "short_term", limit: Int = 25): IntegrationTopStats = IntegrationTopStats(timeRange)

    /** finds the exact canonical share URL (e.g. https://open.spotify.com/track/...) for a song playing in Mochy */
    suspend fun matchTrackLink(
        title: String,
        artists: List<String>,
        album: String? = null,
        durationMs: Long? = null,
        isrc: String? = null,
    ): String? = null

    /** two-way write: like/unlike (or love/unlove) a track by service track id */
    suspend fun setTrackLiked(trackId: String, liked: Boolean): Boolean = false

    /** two-way write: create a playlist in the signed-in account */
    suspend fun createServicePlaylist(name: String, description: String? = null): IntegrationPlaylist? = null

    /** two-way write: rename an editable playlist in the signed-in account */
    suspend fun renameServicePlaylist(playlistId: String, newName: String): Boolean = false

    /** two-way write: append service track ids to an editable playlist */
    suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>): Boolean = false

    /** two-way write: remove service track ids from an editable playlist */
    suspend fun removeTracksFromPlaylist(playlistId: String, trackIds: List<String>): Boolean = false

    /** releases transient in-memory caches when the UI hides or memory is tight */
    fun trimMemory() {}
}
