package com.mochyy.mochymusic.viewmodels

import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.utils.reportException
import kotlinx.coroutines.flow.first

/** Match the actual playlist supplied by the catalog; never fabricate a personal mix ID. */
internal fun PlaylistItem.isNewReleaseMix(): Boolean {
    val name = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").trim().lowercase(java.util.Locale.ROOT)
    return id.isNotBlank() && name in setOf(
        "mix para descubrir", "mix de descubrimientos", "mix de descubrimiento", "discover mix", "discovery mix",
    )
}

/** Keep the provider's order for discovery, moving only albums with known artist IDs forward. */
internal suspend fun prioritizeReleaseAlbums(albums: List<AlbumItem>, database: MusicDatabase): List<AlbumItem> {
    val artists = runCatching { database.allArtistsByPlayTime().first() }.getOrNull().orEmpty()
    val listened = artists.mapIndexed { index, artist -> artist.id to index }.toMap()
    val favorites = artists.filter { it.artist.bookmarkedAt != null }.map { it.id }.toSet()
    val ranked = albums.filter { it.id.isNotBlank() && it.id != "null" }.distinctBy { it.id }
        .sortedWith(compareBy<AlbumItem> { album ->
            val artistIds = album.artists.orEmpty().mapNotNull { it.id }
            when {
                artistIds.any { it in favorites } -> 0
                artistIds.any { it in listened } -> 1
                else -> 2
            }
        }.thenBy { album -> album.artists.orEmpty().mapNotNull { artist ->
            artist.id?.let { listened[it] }
        }.minOrNull() ?: Int.MAX_VALUE })
    val (familiar, discovery) = ranked.partition { album ->
        album.artists.orEmpty().any { artist -> artist.id?.let { it in listened } == true }
    }
    return buildList {
        var nextDiscovery = 0
        familiar.chunked(3).forEach { group ->
            addAll(group)
            discovery.getOrNull(nextDiscovery++)?.let(::add)
        }
        addAll(discovery.drop(nextDiscovery))
    }
}

internal suspend fun releaseAlbumsFromCatalog(
    browseId: String,
    params: String?,
    cache: HomeFeedCache,
    browseAlreadyTried: Boolean = false,
): List<AlbumItem> {
    // Generic browse routes still follow their own endpoint; the dedicated release route is independent.
    if (!browseAlreadyTried && browseId.isNotBlank()) {
        CatalogBackend.browse(browseId, params).onFailure(::reportException).getOrNull()
            ?.items.orEmpty().flatMap { it.items }.filterIsInstance<AlbumItem>()
            .distinctBy { it.id }.takeIf { it.isNotEmpty() }?.let { return it }
    }
    CatalogBackend.newReleaseAlbums().onFailure(::reportException).getOrNull().orEmpty()
        .takeIf { it.isNotEmpty() }?.let { return it.distinctBy { album -> album.id } }
    cache.loadExplorePage()?.newReleaseAlbums.orEmpty()
        .takeIf { it.isNotEmpty() }?.let { return it.distinctBy { album -> album.id } }
    return emptyList()
}
