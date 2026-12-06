package com.mochyy.mochymusic.importer.account

import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.importer.ImportedTrack
import com.mochyy.mochymusic.importer.LinkImporter
import com.mochyy.mochymusic.importer.array
import com.mochyy.mochymusic.importer.dateMs
import com.mochyy.mochymusic.importer.long
import com.mochyy.mochymusic.importer.obj
import com.mochyy.mochymusic.importer.path
import com.mochyy.mochymusic.importer.string
import com.mochyy.mochymusic.module.spotify.SpotifyModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import timber.log.Timber
import java.net.URLEncoder
import java.util.UUID

private const val API = "https://api.spotify.com/v1"
private const val CLIENT_TOKEN_URL = "https://clienttoken.spotify.com/v1/clienttoken"
private const val SERVICE = "Spotify"
private const val LIKED_ID = "spotify:liked"
private const val LOG_TAG = "SpotifyImport"

// connects to spotify through the web player's pathfinder endpoint first and falls back to the web api if pathfinder queries never show up
object SpotifyConnector : AccountConnector {
    private const val WEB_API_AFTER_MS = 12_000L

    /** reuses an already signed-in Spotify module session so imports don't prompt WebView again */
    suspend fun fromExistingModule(): AccountLibrary? =
        ServiceIntegrationAccountLibrary.fromModule(ServiceIntegrationBackend.module(SpotifyModule.Id))

    override suspend fun connect(credentials: CapturedCredentials): AccountLibrary? {
        SpotifyWebPlayer.connect(credentials)?.let { return it }
        val newest = credentials.newestBearer("spotify.com") ?: return null
        val waited = credentials.bearerAgeMs(newest)
        if (waited < WEB_API_AFTER_MS) {
            throw AccountRetryLater(((WEB_API_AFTER_MS - waited) / 1000).coerceIn(2, 5))
        }

        for (token in credentials.untriedBearers("spotify.com")) {
            val response = AccountHttp.get("$API/me", mapOf("Authorization" to "Bearer $token", "Accept" to "application/json"), SERVICE)
            when (response.status) {
                200 -> {
                    val me = AccountHttp.parse(response.body)
                    // the anonymous web-player token has no user behind it
                    if (me?.string("id") == null) {
                        credentials.markAnonymous(token)
                        continue
                    }
                    Timber.tag(LOG_TAG).i("connected through the Web API")
                    return SpotifyLibrary(
                        token = token,
                        accountName = me.string("display_name") ?: me.string("id"),
                        accountPhotoUrl = largestImage(me["images"].array()),
                    )
                }
                429 -> {
                    Timber.tag(LOG_TAG).d("Web API is rate-limiting this token")
                    throw AccountRetryLater(response.retryAfterSeconds?.coerceIn(2, 30) ?: 5)
                }
                else -> {
                    Timber.tag(LOG_TAG).d("Web API refused a token (%d)", response.status)
                    credentials.markTried(token)
                }
            }
        }
        return null
    }
}

private class SpotifyLibrary(
    token: String,
    override val accountName: String?,
    override val accountPhotoUrl: String?,
) : AccountLibrary {
    private val headers = mapOf("Authorization" to "Bearer $token", "Accept" to "application/json")

    override suspend fun playlists(): List<RemotePlaylist> {
        val result = mutableListOf<RemotePlaylist>()
        val likedTotal = runCatching {
            AccountHttp.getJson("$API/me/tracks?limit=1", headers, SERVICE)?.long("total")?.toInt()
        }.getOrNull()
        result += RemotePlaylist(LIKED_ID, "Liked Songs", likedTotal, isLiked = true)

        var next: String? = "$API/me/playlists?limit=50"
        var pages = 0
        while (next != null && pages++ < MAX_PAGES) {
            val page = AccountHttp.getJson(next, headers, SERVICE) ?: break
            page["items"].array().forEach { element ->
                val playlist = element.obj() ?: return@forEach
                val id = playlist.string("id") ?: return@forEach
                // the track count moved between "tracks" and "items" across API versions
                val count = (playlist["tracks"].obj() ?: playlist["items"].obj())?.long("total")?.toInt()
                result += RemotePlaylist(
                    id = id,
                    name = playlist.string("name") ?: "Untitled playlist",
                    trackCount = count,
                    subtitle = playlist["owner"].obj()?.string("display_name")?.let { "by $it" },
                    coverUrl = largestImage(playlist["images"].array()),
                )
            }
            next = page.string("next")?.takeIf { it.startsWith(API) }
        }
        return result
    }

    override suspend fun tracks(playlist: RemotePlaylist): List<ImportedTrack> {
        val tracks = mutableListOf<ImportedTrack>()
        var next: String? = if (playlist.isLiked) "$API/me/tracks?limit=50" else "$API/playlists/${playlist.id}/tracks?limit=100"
        var triedItemsPath = playlist.isLiked
        var pages = 0
        while (next != null && pages++ < MAX_PAGES) {
            val page = try {
                AccountHttp.getJson(next, headers, SERVICE, notFoundAsNull = !triedItemsPath)
            } catch (e: AccountImportException) {
                // newer web api tiers refuse /tracks with 403 and expect /items instead
                if (!triedItemsPath && !e.signedOut) {
                    triedItemsPath = true
                    next = "$API/playlists/${playlist.id}/items?limit=100"
                    continue
                }
                throw e
            }
            if (page == null) {
                triedItemsPath = true
                next = "$API/playlists/${playlist.id}/items?limit=100"
                continue
            }
            triedItemsPath = true
            page["items"].array().forEach { element ->
                val entry = element.obj() ?: return@forEach
                val track = entry["track"].obj() ?: entry["item"].obj() ?: return@forEach
                // podcast episodes saved into playlists aren't music
                if (track.string("type") == "episode") return@forEach
                val title = track.string("name") ?: return@forEach
                tracks += ImportedTrack(
                    title = title,
                    artist = track["artists"].array().mapNotNull { it.obj()?.string("name") }.joinToString(", "),
                    album = track["album"].obj()?.string("name"),
                    durationMs = track.long("duration_ms"),
                    addedAtMs = dateMs(entry.string("added_at")),
                    sourceId = track.string("id")?.let { "spotify:track:$it" },
                    isrc = track["external_ids"].obj()?.string("isrc"),
                )
            }
            next = page.string("next")?.takeIf { it.startsWith(API) }
        }
        return tracks
    }

    private companion object {
        const val MAX_PAGES = 400
    }
}

// picks the largest image from a list of {url, width, height} entries
private fun largestImage(sources: List<JsonElement>): String? =
    sources.mapNotNull { it.obj() }
        .maxByOrNull { it.long("width") ?: 0 }
        ?.string("url")

// drives spotify's pathfinder graphql queries and normalises responses across account generations and schema variants
internal object SpotifyWebPlayer {
    private val LIBRARY_QUERY = Regex("""^libraryV(\d+)$""")
    private val PLAYLIST_URI_REGEX = Regex("""^spotify:(?:user:[^:]+:)?playlist:([A-Za-z0-9]+)$""")

    // how long to wait for the liked songs and playlist queries once the library query is verified
    private const val WAIT_FOR_QUERIES_MS = 8_000L
    // brief pause to let the web player's own client-token arrive before hitting pathfinder without one
    private const val WAIT_FOR_CLIENT_TOKEN_MS = 5_000L

    fun extractPlaylistId(uri: String?): String? =
        uri?.let { PLAYLIST_URI_REGEX.matchEntire(it)?.groupValues?.get(1) }

    fun libraryQuery(queries: List<WebPlayerQuery>): WebPlayerQuery? =
        queries.filter { LIBRARY_QUERY.matches(it.name) }
            .maxWithOrNull(
                compareBy<WebPlayerQuery> { !it.guessed }
                    .thenBy { LIBRARY_QUERY.find(it.name)?.groupValues?.get(1)?.toIntOrNull() ?: 0 },
            )

    fun likedQueries(queries: List<WebPlayerQuery>): List<WebPlayerQuery> =
        queries.filter { it.name == "fetchLibraryTracks" || "LibraryTracks" in it.name || "LikedSongs" in it.name }
            .sortedWith(compareBy<WebPlayerQuery> { it.guessed }.thenBy { if (it.name == "fetchLibraryTracks") 0 else 1 })

    fun likedQuery(queries: List<WebPlayerQuery>): WebPlayerQuery? = likedQueries(queries).firstOrNull()

    fun playlistQueries(queries: List<WebPlayerQuery>): List<WebPlayerQuery> =
        queries.filter { it.name.startsWith("fetchPlaylist") && "Metadata" !in it.name }
            .sortedWith(
                compareBy<WebPlayerQuery> { it.guessed }
                    .thenBy {
                        when (it.name) {
                            "fetchPlaylistContents" -> 0
                            "fetchPlaylist" -> 1
                            "fetchPlaylistWithGatedEntityRelations" -> 2
                            else -> 3
                        }
                    },
            )

    fun playlistQuery(queries: List<WebPlayerQuery>): WebPlayerQuery? = playlistQueries(queries).firstOrNull()

    fun profileQuery(queries: List<WebPlayerQuery>): WebPlayerQuery? =
        queries.firstOrNull { it.name == "profileAttributes" }

    // fetches a spotify client-token directly when the webview hasn't reported one yet
    suspend fun ensureClientToken(credentials: CapturedCredentials): String? {
        credentials.sessionHeaders()["client-token"]?.takeIf { it.isNotBlank() }?.let { return it }
        val clientId = credentials.spotifyClientId() ?: return null
        val version = credentials.spotifyClientVersion() ?: fetchClientVersion() ?: return null
        val body = buildJsonObject {
            putJsonObject("client_data") {
                put("client_version", version)
                put("client_id", clientId)
                putJsonObject("js_sdk_data") {
                    put("device_brand", "unknown")
                    put("device_model", "unknown")
                    put("os", "windows")
                    put("os_version", "NT 10.0")
                    put("device_id", UUID.randomUUID().toString())
                    put("device_type", "computer")
                }
            }
        }.toString()
        val response = runCatching {
            AccountHttp.post(
                CLIENT_TOKEN_URL,
                mapOf("Accept" to "application/json", "User-Agent" to DESKTOP_USER_AGENT),
                body,
                SERVICE,
            )
        }.getOrNull() ?: return null
        if (response.status !in 200..299) return null
        val parsed = AccountHttp.parse(response.body) ?: return null
        val token = parsed.path("granted_token").obj()?.string("token")?.takeIf { it.isNotBlank() } ?: return null
        credentials.putSessionHeader("client-token", token)
        return token
    }

    private suspend fun fetchClientVersion(): String? {
        val response = runCatching {
            AccountHttp.get("https://open.spotify.com/", mapOf("User-Agent" to DESKTOP_USER_AGENT), SERVICE)
        }.getOrNull() ?: return null
        val cfg = Regex("""<script id="appServerConfig" type="text/plain">([^<]+)</script>""")
            .find(response.body)?.groupValues?.get(1) ?: return null
        val decoded = runCatching {
            String(android.util.Base64.decode(cfg, android.util.Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull() ?: return null
        return AccountHttp.parse(decoded)?.string("clientVersion")?.takeIf { it.isNotBlank() }
    }

    suspend fun connect(credentials: CapturedCredentials): AccountLibrary? {
        val queries = credentials.queries()
        val library = libraryQuery(queries) ?: return null
        val tokens = credentials.bearers("spotify.com")
        if (tokens.isEmpty()) return null

        // give client-token a moment to arrive (or mint one) before firing pathfinder without it
        var hasClientToken = ensureClientToken(credentials) != null
        if (!hasClientToken) {
            val newest = tokens.first()
            if (credentials.bearerAgeMs(newest) < WAIT_FOR_CLIENT_TOKEN_MS) {
                Timber.tag(LOG_TAG).d("waiting briefly for Spotify client-token")
                throw AccountRetryLater(1)
            }
        }

        // try verified user tokens first, newest first, keying retries by client-token and query state so early attempts never poison a good token
        for (token in tokens) {
            hasClientToken = credentials.sessionHeaders()["client-token"]?.isNotBlank() == true
            val attemptKey = "web-player|$token|${if (hasClientToken) "ct" else "noct"}|${library.hash}|${if (library.guessed) "g" else "r"}"
            if (credentials.isTried(attemptKey)) continue
            val client = WebPlayerClient(token, credentials)
            val firstPage = try {
                client.run(library, libraryVariables(library, offset = 0))
            } catch (e: AccountImportException) {
                Timber.tag(LOG_TAG).w("library query %s failed (clientToken=%s): %s", library.name, hasClientToken, e.message)
                credentials.markTried(attemptKey)
                if (e.signedOut) continue
                return null
            }
            // the logged-out web player has no "me" object
            if (firstPage.path("data", "me").obj() == null) {
                Timber.tag(LOG_TAG).d("token has no account behind it, marking anonymous")
                credentials.markAnonymous(token)
                continue
            }

            val playlists = LinkedHashMap<String, RemotePlaylist>()
            collectPlaylists(firstPage, null, playlists, LikedCount())
            val liked = likedQuery(queries)
            val playlist = playlistQuery(queries)
            val stillComing = liked == null || (playlists.isNotEmpty() && playlist == null)
            if (stillComing && System.currentTimeMillis() - library.seenAtMs < WAIT_FOR_QUERIES_MS) {
                Timber.tag(LOG_TAG).d("signed in; waiting for the %s query", if (liked == null) "Liked Songs" else "playlist")
                throw AccountRetryLater(2)
            }

            val profile = readProfile(client, token, queries)
            Timber.tag(LOG_TAG).i(
                "connected through the web player: %s, liked by %s, playlists by %s",
                library.name, liked?.name ?: "the Web API", playlist?.name ?: "the Web API",
            )
            return SpotifyWebPlayerLibrary(
                credentials = credentials,
                client = client,
                webApi = SpotifyLibrary(token, profile?.first, profile?.second),
                accountName = profile?.first,
                accountPhotoUrl = profile?.second,
            )
        }
        Timber.tag(LOG_TAG).d("no signed-in Spotify token ready yet")
        return null
    }

    // best-effort lookup for the signed-in account name and photo so the choosing screen shows which account is active
    private suspend fun readProfile(
        client: WebPlayerClient,
        token: String,
        queries: List<WebPlayerQuery>,
    ): Pair<String?, String?>? {
        profileQuery(queries)?.let { query ->
            val page = runCatching { client.run(query, JsonObject(emptyMap())) }.getOrNull()
            val profile = page?.path("data", "me", "profile")?.obj()
            val name = profile?.string("name") ?: profile?.string("username")
            val avatar = largestImage(profile?.path("avatar", "sources").array())
            if (name != null || avatar != null) return name to avatar
        }
        val response = runCatching {
            AccountHttp.get("$API/me", mapOf("Authorization" to "Bearer $token", "Accept" to "application/json"), SERVICE)
        }.getOrNull()
        if (response?.status == 200) {
            val me = AccountHttp.parse(response.body)
            val name = me?.string("display_name") ?: me?.string("id")
            val avatar = largestImage(me?.get("images").array())
            if (name != null || avatar != null) return name to avatar
        }
        return null
    }

    // default variables for bundle-extracted queries whose live network call hasn't been seen yet
    private fun defaultVariables(name: String): JsonObject = when {
        LIBRARY_QUERY.matches(name) -> buildJsonObject {
            put("filters", JsonArray(emptyList()))
            put("order", JsonNull)
            put("textFilter", "")
            put(
                "features",
                JsonArray(listOf("LIKED_SONGS", "YOUR_EPISODES_V2", "PRERELEASES", "PRERELEASES_V2", "CLIPS", "EVENTS").map(::JsonPrimitive)),
            )
            put("limit", 50)
            put("offset", 0)
            put("flatten", true)
            put("expandedFolders", JsonArray(emptyList()))
            put("folderUri", JsonNull)
            put("includeFoldersWhenFlattening", true)
        }
        name == "fetchPlaylist" || name == "fetchPlaylistWithGatedEntityRelations" -> buildJsonObject {
            put("offset", 0)
            put("limit", 100)
            put("enableWatchFeedEntrypoint", false)
        }
        name == "fetchPlaylistContents" -> buildJsonObject {
            put("offset", 0)
            put("limit", 100)
        }
        else -> buildJsonObject {
            put("offset", 0)
            put("limit", 50)
        }
    }

    private fun variablesOf(query: WebPlayerQuery): JsonObject =
        if (query.guessed) defaultVariables(query.name) else query.variables

    fun libraryVariables(query: WebPlayerQuery, offset: Int): JsonObject = variablesOf(query).withChanges(
        "offset" to JsonPrimitive(offset),
        "limit" to JsonPrimitive(pageSize(query)),
        // fetch every playlist instead of whatever sidebar filter or folder is currently open
        "filters" to JsonArray(emptyList()),
        "textFilter" to JsonPrimitive(""),
        "flatten" to JsonPrimitive(true),
        "expandedFolders" to JsonArray(emptyList()),
        "folderUri" to JsonNull,
        onlyIfPresent = setOf("filters", "textFilter", "flatten", "expandedFolders", "folderUri"),
    )

    // uri is the playlist's spotify uri, or null for liked songs
    fun trackVariables(query: WebPlayerQuery, uri: String?, offset: Int): JsonObject {
        val paging = variablesOf(query).withChanges(
            "offset" to JsonPrimitive(offset),
            "limit" to JsonPrimitive(pageSize(query)),
            onlyIfPresent = emptySet(),
        )
        return if (uri == null) paging else paging.withChanges("uri" to JsonPrimitive(uri), onlyIfPresent = emptySet())
    }

    fun pageSize(query: WebPlayerQuery): Int = variablesOf(query).long("limit")?.toInt()?.coerceIn(10, 100) ?: 50

    class LikedCount(var value: Int? = null)

    // collects every playlist at any depth, supporting both modern spotify:playlist: and legacy spotify:user:...:playlist: uris
    fun collectPlaylists(element: JsonElement, parentUri: String?, out: MutableMap<String, RemotePlaylist>, liked: LikedCount) {
        when (element) {
            is JsonArray -> element.forEach { collectPlaylists(it, null, out, liked) }
            is JsonObject -> {
                val uri = element.string("uri") ?: parentUri
                val name = element.string("name")
                val typename = element.string("__typename")
                if (uri == "spotify:collection:tracks" ||
                    (uri != null && uri.endsWith(":collection")) ||
                    typename == "PseudoPlaylist"
                ) {
                    element.long("count")?.let { liked.value = it.toInt() }
                }
                val playlistId = extractPlaylistId(uri)
                if (playlistId != null && name != null) {
                    val owner = element.path("ownerV2", "data").obj()?.string("name")
                        ?: element.path("owner").obj()?.string("display_name")
                        ?: element.path("owner").obj()?.string("name")
                    val cover = largestImage(element.path("images", "items").array().firstOrNull()?.path("sources").array())
                        ?: largestImage(element["images"].array())
                    out.getOrPut(playlistId) {
                        RemotePlaylist(
                            id = playlistId,
                            name = name,
                            trackCount = (element.path("content").obj() ?: element.path("tracks").obj())?.long("totalCount")?.toInt(),
                            subtitle = owner?.let { "by $it" },
                            coverUrl = cover,
                        )
                    }
                    return
                }
                element.forEach { (key, value) ->
                    val childUri = if (key == "data") element.string("_uri") else null
                    collectPlaylists(value, childUri, out, liked)
                }
            }
            else -> Unit
        }
    }

    // collects tracks and local tracks at any depth while skipping podcast episodes
    fun collectTracks(element: JsonElement, parentUri: String?, out: MutableList<ImportedTrack>) {
        when (element) {
            is JsonArray -> element.forEach { collectTracks(it, null, out) }
            is JsonObject -> {
                val uri = element.string("uri") ?: parentUri
                val typename = element.string("__typename")
                if (typename == "Episode" || uri?.startsWith("spotify:episode:") == true) return
                val name = element.string("name")
                val isLocalTrack = typename == "LocalTrack" || uri?.startsWith("spotify:local:") == true
                val isTrack = typename == "Track" || uri?.startsWith("spotify:track:") == true || isLocalTrack
                if (isTrack && name != null) {
                    val artist = if (isLocalTrack) {
                        element.string("artistName").orEmpty()
                    } else {
                        element.path("artists", "items").array()
                            .mapNotNull {
                                it.path("profile")?.obj()?.string("name")
                                    ?: it.path("data", "profile")?.obj()?.string("name")
                                    ?: it.obj()?.string("name")
                            }
                            .joinToString(", ")
                            .ifEmpty { element.string("artistName").orEmpty() }
                    }
                    val album = element.path("albumOfTrack").obj()?.string("name")
                        ?: element.path("album").obj()?.string("name")
                        ?: element.string("albumName")
                    val durationMs = (element.path("trackDuration") ?: element.path("duration") ?: element.path("localTrackDuration"))
                        ?.obj()?.long("totalMilliseconds")
                        ?: element.long("duration_ms")
                    out += ImportedTrack(
                        title = name,
                        artist = artist,
                        album = album,
                        durationMs = durationMs,
                        sourceId = uri?.takeIf { it.startsWith("spotify:track:") },
                    )
                    return
                }
                element.forEach { (key, value) ->
                    val childUri = if (key == "data") element.string("_uri") else null
                    collectTracks(value, childUri, out)
                }
            }
            else -> Unit
        }
    }

    // parses each item entry along with its addedAt timestamp whether nested as {isoString} or plain string
    fun tracksOf(items: JsonArray): List<ImportedTrack> = items.flatMap { item ->
        val found = mutableListOf<ImportedTrack>()
        collectTracks(item, null, found)
        val addedIso = item.path("addedAt").obj()?.string("isoString") ?: item.obj()?.string("addedAt")
        val addedAt = dateMs(addedIso)
        found.map { it.copy(addedAtMs = addedAt) }
    }

    class PageList(val size: Int, val total: Int?, val items: JsonArray)

    fun pageList(page: JsonObject, vararg path: String): PageList? {
        val list = page.path(*path).obj() ?: return null
        val items = list["items"] as? JsonArray ?: return null
        return PageList(items.size, list.long("totalCount")?.toInt(), items)
    }

    fun libraryPageList(page: JsonObject, queryName: String): PageList? {
        pageList(page, "data", "me", queryName)?.let { return it }
        pageList(page, "data", "me", "libraryV3")?.let { return it }
        pageList(page, "data", "me", "libraryV2")?.let { return it }
        pageList(page, "data", "me", "library")?.let { return it }
        val me = page.path("data", "me").obj() ?: return null
        for ((_, child) in me) {
            val obj = child.obj() ?: continue
            val items = obj["items"] as? JsonArray ?: continue
            return PageList(items.size, obj.long("totalCount")?.toInt(), items)
        }
        return null
    }

    fun trackPageList(page: JsonObject, isLiked: Boolean): PageList? {
        val candidates = if (isLiked) {
            listOf(
                arrayOf("data", "me", "library", "tracks"),
                arrayOf("data", "me", "libraryV3", "tracks"),
                arrayOf("data", "me", "tracks"),
            )
        } else {
            listOf(
                arrayOf("data", "playlistV2", "content"),
                arrayOf("data", "playlist", "content"),
                arrayOf("data", "playlistV2", "tracks"),
                arrayOf("data", "playlist", "tracks"),
            )
        }
        return candidates.firstNotNullOfOrNull { path -> pageList(page, *path) }
    }

    fun isLastPage(list: PageList?, previous: PageList?, offset: Int, found: Int): Boolean = when {
        list == null -> found == 0
        list.size == 0 || list.items == previous?.items -> true
        else -> list.total != null && offset + list.size >= list.total
    }

    private fun JsonObject.withChanges(vararg changes: Pair<String, JsonElement>, onlyIfPresent: Set<String>): JsonObject {
        val result = LinkedHashMap<String, JsonElement>(this)
        changes.forEach { (key, value) -> if (key !in onlyIfPresent || key in this) result[key] = value }
        return JsonObject(result)
    }
}

// sends pathfinder queries with live session headers so newly arrived tokens and client-tokens take effect immediately
private class WebPlayerClient(
    private val initialToken: String,
    private val credentials: CapturedCredentials,
) {
    private fun currentHeaders(): Map<String, String> {
        val token = credentials.newestBearer("spotify.com") ?: initialToken
        return credentials.sessionHeaders() + mapOf(
            "authorization" to "Bearer $token",
            "accept" to "application/json",
            "origin" to "https://open.spotify.com",
            "referer" to "https://open.spotify.com/",
            "user-agent" to DESKTOP_USER_AGENT,
        )
    }

    suspend fun run(query: WebPlayerQuery, variables: JsonObject): JsonObject {
        val extensions = buildJsonObject {
            putJsonObject("persistedQuery") {
                put("version", 1)
                put("sha256Hash", query.hash)
            }
        }
        var refreshedClientToken = false
        repeat(MAX_ATTEMPTS) { attempt ->
            val headers = currentHeaders()
            val response = if (query.post) {
                val body = buildJsonObject {
                    put("variables", variables)
                    put("operationName", query.name)
                    put("extensions", extensions)
                }
                AccountHttp.post(query.url, headers, body.toString(), SERVICE)
            } else {
                val url = query.url + "?operationName=" + encode(query.name) +
                    "&variables=" + encode(variables.toString()) + "&extensions=" + encode(extensions.toString())
                AccountHttp.get(url, headers, SERVICE)
            }
            when {
                response.status in 200..299 -> {
                    // a GraphQL error comes back as 200 with "errors" and no data
                    AccountHttp.parse(response.body)?.takeIf { it["data"].obj() != null }?.let { return it }
                    Timber.tag(LOG_TAG).w("%s answered without data: %s", query.name, response.body.take(300))
                    throw AccountImportException("Spotify sent something we couldn't read.")
                }
                response.status == 429 || response.status == 502 || response.status == 503 -> {
                    val waitSeconds = (response.retryAfterSeconds ?: (2L shl attempt)).coerceIn(1, 30)
                    Timber.tag(LOG_TAG).d("%s answered %d, waiting %ds", query.name, response.status, waitSeconds)
                    delay(waitSeconds * 1000)
                }
                response.status == 401 -> {
                    // a missing client-token can also come back as 401, so try minting one once before treating the session as signed out
                    if (!refreshedClientToken && headers["client-token"].isNullOrBlank()) {
                        refreshedClientToken = true
                        if (SpotifyWebPlayer.ensureClientToken(credentials) != null) return@repeat
                    }
                    throw AccountImportException("Spotify signed you out. Sign in again.", signedOut = true)
                }
                else -> {
                    Timber.tag(LOG_TAG).w("%s answered %d: %s", query.name, response.status, response.body.take(300))
                    throw AccountImportException("Spotify answered with an error (${response.status}).")
                }
            }
        }
        throw AccountImportException("Spotify is busy right now. Try again in a minute.")
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val MAX_ATTEMPTS = 5
    }
}

private class SpotifyWebPlayerLibrary(
    private val credentials: CapturedCredentials,
    private val client: WebPlayerClient,
    private val webApi: SpotifyLibrary,
    override val accountName: String?,
    override val accountPhotoUrl: String?,
) : AccountLibrary {

    override suspend fun playlists(): List<RemotePlaylist> {
        val query = SpotifyWebPlayer.libraryQuery(credentials.queries()) ?: return webApi.playlists()
        return try {
            readPlaylistsWithPathfinder(query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AccountImportException) {
            if (e.signedOut) throw e
            Timber.tag(LOG_TAG).w(e, "pathfinder library read failed, falling back to Web API")
            webApi.playlists()
        }
    }

    private suspend fun readPlaylistsWithPathfinder(query: WebPlayerQuery): List<RemotePlaylist> {
        val playlists = LinkedHashMap<String, RemotePlaylist>()
        val liked = SpotifyWebPlayer.LikedCount()
        var previous: SpotifyWebPlayer.PageList? = null
        var offset = 0
        var pages = 0
        while (pages++ < MAX_PAGES) {
            val page = client.run(query, SpotifyWebPlayer.libraryVariables(query, offset))
            val before = playlists.size
            SpotifyWebPlayer.collectPlaylists(page, null, playlists, liked)
            val list = SpotifyWebPlayer.libraryPageList(page, query.name)
            if (SpotifyWebPlayer.isLastPage(list, previous, offset, found = playlists.size - before)) break
            previous = list
            offset += list?.size ?: SpotifyWebPlayer.pageSize(query)
        }
        Timber.tag(LOG_TAG).d("library: %d playlists, %s liked songs", playlists.size, liked.value)
        return listOf(RemotePlaylist(LIKED_ID, "Liked Songs", liked.value, isLiked = true)) + playlists.values
    }

    override suspend fun tracks(playlist: RemotePlaylist): List<ImportedTrack> {
        val queries = credentials.queries()
        val candidates = if (playlist.isLiked) SpotifyWebPlayer.likedQueries(queries) else SpotifyWebPlayer.playlistQueries(queries)
        var lastError: Exception? = null
        for (query in candidates) {
            try {
                val tracks = readTracksWithPathfinder(query, playlist)
                // if a playlist reports songs but one query shape returned nothing, try the next candidate before giving up
                if (tracks.isEmpty() && (playlist.trackCount ?: 0) > 0 && query != candidates.last()) {
                    Timber.tag(LOG_TAG).w("\"%s\" returned 0 of %d tracks via %s, trying next query", playlist.name, playlist.trackCount, query.name)
                    continue
                }
                return tracks
            } catch (e: CancellationException) {
                throw e
            } catch (e: AccountImportException) {
                if (e.signedOut) throw e
                Timber.tag(LOG_TAG).w(e, "\"%s\" failed via %s", playlist.name, query.name)
                lastError = e
            }
        }
        // fall back to the web api when pathfinder queries are missing or failed
        try {
            return webApi.tracks(playlist)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AccountImportException) {
            if (e.signedOut) throw e
            Timber.tag(LOG_TAG).w(e, "\"%s\" failed via Web API too", playlist.name)
            lastError = e
        }
        // final fallback for public playlists via spotify's embed page so public playlists still import even under heavy api limits
        if (!playlist.isLiked) {
            val embedTracks = runCatching {
                LinkImporter.fetch("https://open.spotify.com/playlist/${playlist.id}").playlists.values.firstOrNull().orEmpty()
            }.getOrNull()
            if (!embedTracks.isNullOrEmpty()) {
                Timber.tag(LOG_TAG).i("\"%s\": fell back to embed page (%d tracks)", playlist.name, embedTracks.size)
                return embedTracks
            }
        }
        throw lastError ?: AccountImportException("Couldn't read \"${playlist.name}\" from Spotify.")
    }

    private suspend fun readTracksWithPathfinder(query: WebPlayerQuery, playlist: RemotePlaylist): List<ImportedTrack> {
        val uri = if (playlist.isLiked) null else "spotify:playlist:${playlist.id}"
        val tracks = mutableListOf<ImportedTrack>()
        var previous: SpotifyWebPlayer.PageList? = null
        var previousFound: List<ImportedTrack>? = null
        var offset = 0
        var pages = 0
        while (pages++ < MAX_PAGES) {
            val page = client.run(query, SpotifyWebPlayer.trackVariables(query, uri, offset))
            val list = SpotifyWebPlayer.trackPageList(page, playlist.isLiked)
            val found = if (list != null) {
                SpotifyWebPlayer.tracksOf(list.items)
            } else {
                mutableListOf<ImportedTrack>().also { SpotifyWebPlayer.collectTracks(page["data"] ?: page, null, it) }
            }
            // without a known shape, a repeated page means the offset was ignored
            if (list == null && found.isNotEmpty() && found == previousFound) break
            if (list == null || list.items != previous?.items) tracks += found
            // podcast episodes are items too, so a page can add no tracks and not be the last
            if (SpotifyWebPlayer.isLastPage(list, previous, offset, found.size)) break
            previous = list
            previousFound = found
            offset += list?.size ?: SpotifyWebPlayer.pageSize(query)
        }
        Timber.tag(LOG_TAG).d("\"%s\": %d tracks by %s", playlist.name, tracks.size, query.name)
        return tracks
    }

    private companion object {
        const val MAX_PAGES = 400
    }
}
