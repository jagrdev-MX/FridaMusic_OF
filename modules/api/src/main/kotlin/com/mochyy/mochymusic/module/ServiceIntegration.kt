// account-level music service integration contract: playlists, saved albums, listening history, link copy and link resolving

package com.mochyy.mochymusic.module

import kotlinx.serialization.Serializable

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

/** a track returned from a service's playlist, album, liked list, history, or resolved share link */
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
 * persistent encrypted session, playlists, saved albums, listening history, link copy, and link resolution.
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

    /** releases transient in-memory caches when the UI hides or memory is tight */
    fun trimMemory() {}
}
