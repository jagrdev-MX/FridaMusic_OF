// AppleMusicAccount.kt

package com.mochyy.mochymusic.importer.account

import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.importer.ImportedTrack
import com.mochyy.mochymusic.importer.array
import com.mochyy.mochymusic.importer.dateMs
import com.mochyy.mochymusic.importer.long
import com.mochyy.mochymusic.importer.obj
import com.mochyy.mochymusic.importer.path
import com.mochyy.mochymusic.importer.string
import com.mochyy.mochymusic.module.AppleMusicFavorites
import com.mochyy.mochymusic.module.ServiceIds
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

private const val HOST = "https://amp-api.music.apple.com"
private const val SERVICE = "Apple Music"
private const val LIBRARY_SONGS_ID = "apple:library-songs"

// needs two tokens from the web player, the developer token sent as the bearer and the music user token that only exists once the user signs in
object AppleMusicConnector : AccountConnector {
    /** reuses an already signed-in Apple Music module session so imports don't prompt WebView again */
    suspend fun fromExistingModule(): AccountLibrary? =
        ServiceIntegrationAccountLibrary.fromModule(ServiceIntegrationBackend.module(ServiceIds.APPLE_MUSIC))

    override suspend fun connect(credentials: CapturedCredentials): AccountLibrary? {
        val userToken = credentials.appleUserToken ?: return null
        val developerTokens = credentials.untriedBearers("apple.com").ifEmpty {
            listOfNotNull(credentials.newestBearer("apple.com"))
        }
        for (developerToken in developerTokens) {
            val pairKey = "$developerToken|$userToken"
            if (credentials.isTried(pairKey)) continue
            val headers = appleHeaders(developerToken, userToken)
            val response = AccountHttp.get("$HOST/v1/me/storefront", headers, SERVICE)
            when (response.status) {
                200 -> {
                    val front = AccountHttp.parse(response.body)?.get("data")?.array()?.firstOrNull()?.obj()
                    val storefrontName = front?.get("attributes")?.obj()?.string("name")
                        ?: front?.string("id")?.uppercase()
                    return AppleMusicLibrary(
                        headers = headers,
                        accountName = storefrontName?.let { "Apple Music ($it)" },
                    )
                }
                429 -> throw AccountRetryLater(response.retryAfterSeconds?.coerceIn(2, 30) ?: 5)
                else -> credentials.markTried(pairKey)
            }
        }
        return null
    }

    fun appleHeaders(developerToken: String, userToken: String) = mapOf(
        "Authorization" to "Bearer $developerToken",
        "Media-User-Token" to userToken,
        "Origin" to "https://music.apple.com",
        "Referer" to "https://music.apple.com/",
        "Accept" to "application/json",
    )
}

/** Apple artwork URLs are templates: {w}x{h}, and sometimes {c} (crop) and {f} (format). */
private fun artworkUrl(template: String): String =
    template.replace("{w}", "600").replace("{h}", "600").replace("{c}", "bb").replace("{f}", "jpg")

private class AppleMusicLibrary(
    private val headers: Map<String, String>,
    override val accountName: String? = null,
) : AccountLibrary {

    override suspend fun playlists(): List<RemotePlaylist> {
        val result = mutableListOf<RemotePlaylist>()
        forEachPage("$HOST/v1/me/library/playlists?limit=100") { item ->
            val id = item.string("id") ?: return@forEachPage
            val attributes = item["attributes"].obj()
            val name = attributes?.string("name") ?: "Untitled playlist"
            val isFavorites = attributes != null && AppleMusicFavorites.isFavoriteSongs(
                name = attributes.string("name"),
                explicitFlag = (attributes["isFavoriteSongs"] as? JsonPrimitive)?.booleanOrNull,
            )
            result += RemotePlaylist(
                id = id,
                name = name,
                trackCount = null,
                subtitle = if (isFavorites) "Imports as Liked songs" else null,
                isLiked = isFavorites,
                coverUrl = attributes?.get("artwork").obj()?.string("url")?.let(::artworkUrl),
            )
        }
        // loved songs first, like the other services list Liked songs first, then the whole library
        result.sortBy { if (it.isLiked) 0 else 1 }
        val libraryAt = result.indexOfLast { it.isLiked } + 1
        result.add(
            libraryAt,
            RemotePlaylist(
                id = LIBRARY_SONGS_ID,
                name = "Library songs",
                trackCount = null,
                subtitle = "Every song in your library, into Library → Songs",
                isLibrary = true,
            ),
        )
        return result
    }

    override suspend fun tracks(playlist: RemotePlaylist): List<ImportedTrack> {
        val url = if (playlist.id == LIBRARY_SONGS_ID) "$HOST/v1/me/library/songs?limit=100&include=catalog"
        else "$HOST/v1/me/library/playlists/${playlist.id}/tracks?limit=100&include=catalog"
        val tracks = mutableListOf<ImportedTrack>()
        forEachPage(url) { item ->
            val attributes = item["attributes"].obj() ?: return@forEachPage
            val title = attributes.string("name") ?: return@forEachPage
            val catalogObj = item["relationships"].obj()
                ?.get("catalog").obj()
                ?.get("data")?.array()?.firstOrNull()?.obj()
            val catalogAttrs = catalogObj?.get("attributes")?.obj()
            val catalogId = attributes["playParams"].obj()?.string("catalogId") ?: catalogObj?.string("id")
            val isrc = attributes.string("isrc") ?: catalogAttrs?.string("isrc")
            tracks += ImportedTrack(
                title = title,
                artist = attributes.string("artistName").orEmpty(),
                album = attributes.string("albumName"),
                durationMs = attributes.long("durationInMillis"),
                addedAtMs = dateMs(attributes.string("dateAdded")),
                sourceId = catalogId?.let { "apple:song:$it" } ?: item.string("id")?.let { "apple:library-song:$it" },
                isrc = isrc,
            )
        }
        return tracks
    }

    /** Apple pages with a relative "next"; an empty playlist answers 404 instead of an empty list. */
    private suspend fun forEachPage(firstUrl: String, onItem: (JsonObject) -> Unit) {
        var next: String? = firstUrl
        var pages = 0
        while (next != null && pages++ < MAX_PAGES) {
            val page = AccountHttp.getJson(next, headers, SERVICE, notFoundAsNull = true) ?: return
            page["data"].array().forEach { it.obj()?.let(onItem) }
            next = (page.path("next") as? kotlinx.serialization.json.JsonPrimitive)?.content
                ?.takeIf { it.startsWith("/v1/") }
                ?.let { path -> HOST + path + if ("limit=" in path) "" else (if ('?' in path) "&" else "?") + "limit=100" }
        }
    }

    private companion object {
        const val MAX_PAGES = 400
    }
}
