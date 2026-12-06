// LinkImporter.kt

package com.mochyy.mochymusic.importer

import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.backend.completed
import com.mochyy.mochymusic.module.applemusic.AppleMusicModule
import com.mochyy.mochymusic.module.catalog.CatalogArtistRef as Artist
import com.mochyy.mochymusic.module.spotify.SpotifyModule
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Base64

enum class LinkSource(val label: String, val example: String) {
    SPOTIFY("Spotify", "https://open.spotify.com/playlist/…"),
    APPLE_MUSIC("Apple Music", "https://music.apple.com/playlist/…"),
    TIDAL("Tidal", "https://tidal.com/browse/playlist/…"),
    DEEZER("Deezer", "https://www.deezer.com/playlist/…"),
    YOUTUBE("YouTube Music", "https://music.youtube.com/playlist?list=…"),
    SOUNDCLOUD("SoundCloud", "https://soundcloud.com/…/sets/…"),
}

class LinkImportException(message: String) : Exception(message)

/**
 * Reads playlists, albums, or single tracks from share links across Spotify, Apple Music, Tidal,
 * Deezer, YouTube Music, and SoundCloud, with multi-country fallbacks, retry/backoff, and
 * signed-in module delegation when available.
 */
object LinkImporter {

    internal val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client by lazy {
        HttpClient(OkHttp) {
            engine { preconfigured = com.mochyy.mochymusic.utils.AppProxy.sharedClient }
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 30_000
                socketTimeoutMillis = 30_000
            }
            expectSuccess = false
        }
    }

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36"

    private val SPOTIFY_REGEX = Regex(
        """(?:open\.spotify\.com/(?:intl-[a-zA-Z-]+/)?(?:embed/)?(?:user/[^/?#]+/)?|spotify:(?:user:[^:]+:)?)(playlist|album|track)[/:]([A-Za-z0-9]{22})""",
        RegexOption.IGNORE_CASE,
    )
    private val APPLE_REGEX = Regex(
        """(?:music|geo\.music|beta\.music|classical\.music|itunes)\.apple\.com/(?:([a-zA-Z]{2})/)?(playlist|album|song)/(?:[^/?#]+/)?(pl\.[A-Za-z0-9._-]+|\d+)""",
        RegexOption.IGNORE_CASE,
    )
    private val APPLE_SONG_QUERY = Regex("""[?&]i=(\d+)""")
    private val TIDAL_REGEX = Regex(
        """(?:(?:listen|www)\.)?tidal\.com/(?:browse/)?(playlist|album|track)/([0-9a-fA-F-]{36}|\d+)""",
        RegexOption.IGNORE_CASE,
    )
    private val DEEZER_REGEX = Regex("""deezer\.com/(?:[a-zA-Z]{2}/)?(playlist|album|track)/(\d+)""", RegexOption.IGNORE_CASE)
    private val YT_LIST_REGEX = Regex("""[?&]list=([A-Za-z0-9_-]+)""")
    private val YT_BROWSE_REGEX = Regex("""music\.youtube\.com/(?:browse|playlist)/((?:VL|MPREb_)?[A-Za-z0-9_-]+)""")
    private val YT_VIDEO_REGEX = Regex("""(?:youtu\.be/|[?&]v=|music\.youtube\.com/watch\?v=)([A-Za-z0-9_-]{11})""")
    private val SHORT_LINK_HOSTS = listOf(
        "spotify.link", "spotify.app.link", "spoti.fi",
        "apple.co",
        "link.tidal.com",
        "deezer.page.link", "link.deezer.com", "dzr.page.link",
        "on.soundcloud.com",
    )

    // Tidal's public web-player read token (used across storefronts when fetching public playlist/album metadata)
    private val TIDAL_PUBLIC_TOKENS = listOf(
        "CzET4vdadNUFQ5JU",
        "49YxHP3bDTGTjJA5",
    )
    private val FALLBACK_COUNTRIES = listOf("US", "GB", "DE", "NO", "JP")

    /** works out which service a pasted link belongs to, or null if it isn't one we read */
    fun detect(link: String): LinkSource? {
        val text = link.trim().lowercase()
        return when {
            "spotify" in text || "spoti.fi" in text -> LinkSource.SPOTIFY
            "music.apple.com" in text || "itunes.apple.com" in text || "apple.co/" in text -> LinkSource.APPLE_MUSIC
            "tidal.com" in text -> LinkSource.TIDAL
            "deezer" in text || "dzr.page.link" in text -> LinkSource.DEEZER
            "soundcloud.com" in text -> LinkSource.SOUNDCLOUD
            "youtube.com" in text || "youtu.be" in text -> LinkSource.YOUTUBE
            else -> null
        }
    }

    suspend fun fetch(link: String): ParsedImport {
        val text = extractUrl(link.trim()) ?: throw LinkImportException("That doesn't look like a link.")
        val resolved = if (SHORT_LINK_HOSTS.any { text.contains(it, ignoreCase = true) }) resolveShortLink(text) else text
        return when (detect(resolved) ?: detect(text)) {
            LinkSource.SPOTIFY -> fetchSpotify(resolved)
            LinkSource.APPLE_MUSIC -> fetchApple(resolved)
            LinkSource.TIDAL -> fetchTidal(resolved)
            LinkSource.DEEZER -> fetchDeezer(resolved)
            LinkSource.YOUTUBE -> fetchYouTube(resolved)
            LinkSource.SOUNDCLOUD -> SoundCloudLink.fetch(resolved)
            null -> throw LinkImportException("Paste a Spotify, Apple Music, Tidal, Deezer, YouTube Music or SoundCloud link.")
        }
    }

    /** share sheets often paste "check out this playlist! https://…" — take just the url */
    private fun extractUrl(text: String): String? {
        if (text.startsWith("spotify:", ignoreCase = true)) return text
        return Regex("""https?://\S+""").find(text)?.value?.trimEnd('.', ',', ')', '"', '\'', '>', ']')
    }

    /** short links redirect to the real page; some go through an html page that holds the real url */
    private suspend fun resolveShortLink(url: String): String {
        val response = get(url)
        val finalUrl = response.call.request.url.toString()
        val matchers = listOf(SPOTIFY_REGEX, APPLE_REGEX, TIDAL_REGEX, DEEZER_REGEX, YT_LIST_REGEX)
        if (matchers.any { it.containsMatchIn(finalUrl) }) return finalUrl
        val body = runCatching { response.bodyAsText() }.getOrDefault("")
        SPOTIFY_REGEX.find(body)?.let { return "https://open.spotify.com/${it.groupValues[1].lowercase()}/${it.groupValues[2]}" }
        APPLE_REGEX.find(body)?.let {
            val sf = it.groupValues[1].ifBlank { "us" }.lowercase()
            return "https://music.apple.com/$sf/${it.groupValues[2].lowercase()}/${it.groupValues[3]}"
        }
        TIDAL_REGEX.find(body)?.let { return "https://tidal.com/browse/${it.groupValues[1].lowercase()}/${it.groupValues[2]}" }
        DEEZER_REGEX.find(body)?.let { return "https://www.deezer.com/${it.groupValues[1].lowercase()}/${it.groupValues[2]}" }
        metaContent(body, "og:url")?.let { return it }
        return finalUrl
    }

    internal suspend fun get(url: String, extraHeaders: Map<String, String> = emptyMap()): HttpResponse = try {
        client.get(url) {
            header("User-Agent", USER_AGENT)
            header("Accept-Language", "en-US,en;q=0.9")
            extraHeaders.forEach { (k, v) -> header(k, v) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw LinkImportException("Couldn't reach the server — check your connection.")
    }

    internal suspend fun getOk(url: String, what: String, extraHeaders: Map<String, String> = emptyMap()): String {
        var lastStatus = 0
        repeat(3) { attempt ->
            val response = get(url, extraHeaders)
            lastStatus = response.status.value
            when (lastStatus) {
                in 200..299 -> return response.bodyAsText()
                404 -> throw LinkImportException("$what wasn't found. Is it public?")
                429, 502, 503, 504 -> {
                    val waitMs = (response.headers["Retry-After"]?.toLongOrNull()?.coerceIn(1, 12) ?: (1L shl attempt)) * 1000L
                    if (attempt < 2) delay(waitMs)
                }
                else -> throw LinkImportException("$what answered with an error ($lastStatus).")
            }
        }
        if (lastStatus == 429) throw LinkImportException("$what is rate-limiting us. Try again in a minute.")
        throw LinkImportException("$what answered with an error ($lastStatus).")
    }

    // ---- Spotify (delegates to SpotifyModule for signed-in / full API / multi-market / embed) --

    private suspend fun fetchSpotify(url: String): ParsedImport {
        val match = SPOTIFY_REGEX.find(url)
            ?: throw LinkImportException("Paste a Spotify playlist, album, or track link.")
        val type = match.groupValues[1].lowercase()
        val id = match.groupValues[2]

        // 1. Try built-in Spotify integration module (unlimited tracks when signed in + multi-market API + embed fallback)
        ServiceIntegrationBackend.resolveLink(SpotifyModule.Id, url)?.takeIf { it.tracks.isNotEmpty() }?.let { resolved ->
            return resolved.toParsedImport(ImportSource.SPOTIFY)
        }

        // 2. Direct embed fallback (if module hasn't initialized yet or in unit tests)
        val parsed = parseSpotifyEmbed(getOk("https://open.spotify.com/embed/$type/$id", "Spotify"), type)
        val named = parsed.playlistOrigins.values.firstOrNull()?.author
        val profile = optional { spotifyProfile(type, id) }
        val author = profile?.copy(name = named?.name ?: profile.name) ?: named
        return parsed.from(PlaylistOrigin(remoteId = id, remoteUrl = "https://open.spotify.com/$type/$id", author = author))
    }

    private suspend fun spotifyProfile(type: String, id: String): PlaylistAuthor? {
        if (type == "track") return null
        val page = getOk("https://open.spotify.com/$type/$id", "Spotify")
        val profileUrl = metaContent(page, if (type == "album") "music:musician" else "music:creator") ?: return null
        val profile = getOk(profileUrl, "Spotify")
        val name = metaContent(profile, "og:title") ?: return null
        return PlaylistAuthor(name = name, avatarUrl = metaContent(profile, "og:image"), profileUrl = profileUrl)
    }

    internal fun parseSpotifyEmbed(html: String, type: String): ParsedImport {
        val entity = extractSpotifyEmbedEntity(html)
            ?: throw LinkImportException("That Spotify $type is private, unavailable in this region, or Spotify changed its page.")

        val name = entity.string("name") ?: entity.string("title") ?: "Spotify $type"
        val cover = (entity.path("coverArt", "sources") as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .maxByOrNull { it.long("width") ?: 0 }
            ?.string("url")
        val owner = entity.string("subtitle")?.replace('\u00A0', ' ')

        if (type == "track") {
            val artist = (entity["artists"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.string("name") }
                .joinToString(", ")
                .ifBlank { owner.orEmpty() }
            val uri = entity.string("uri")
            val track = ImportedTrack(
                title = name,
                artist = artist,
                album = null,
                durationMs = entity.long("duration"),
                thumbnailUrl = cover,
                sourceId = uri?.takeIf { it.startsWith("spotify:track:") },
            )
            return ParsedImport(
                likedSongs = emptyList(),
                playlists = mapOf(name to listOf(track)),
                provider = ImportSource.SPOTIFY,
                playlistCovers = coverFor(name, cover),
                playlistOrigins = authorFor(name, artist.takeIf { it.isNotBlank() }?.let { PlaylistAuthor(it) }),
            )
        }

        val albumName = if (type == "album") name else null
        val tracks = (entity["trackList"] as? JsonArray).orEmpty().mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val title = obj.string("title") ?: return@mapNotNull null
            ImportedTrack(
                title = title,
                artist = obj.string("subtitle").orEmpty().replace('\u00A0', ' '),
                album = albumName,
                durationMs = obj.long("duration"),
                sourceId = obj.string("uri")?.takeIf { it.startsWith("spotify:track:") },
            )
        }
        if (tracks.isEmpty()) throw LinkImportException("That Spotify $type has no songs we can read.")

        val warnings = buildList {
            if (type == "playlist" && tracks.size >= SPOTIFY_EMBED_LIMIT) {
                add("Public Spotify links only share the first $SPOTIFY_EMBED_LIMIT songs. Sign in under Settings → Integrations → Spotify to copy the full playlist.")
            }
        }
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(name to tracks),
            warnings = warnings,
            provider = ImportSource.SPOTIFY,
            playlistCovers = coverFor(name, cover),
            playlistOrigins = authorFor(name, owner?.let { PlaylistAuthor(it) }),
        )
    }

    private fun extractSpotifyEmbedEntity(html: String): JsonObject? {
        val nextRaw = Regex("""<script[^>]*id="?_?_NEXT_DATA__"?[^>]*>(.*?)</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(html)?.groupValues?.get(1)
        if (nextRaw != null) {
            (runCatching { json.parseToJsonElement(nextRaw) }.getOrNull()
                ?.path("props", "pageProps", "state", "data", "entity") as? JsonObject)?.let { return it }
        }
        val stateRaw = Regex("""<script[^>]*id="?initial-state"?[^>]*>(.*?)</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(html)?.groupValues?.get(1)?.trim()
        if (stateRaw != null) {
            val decoded = runCatching { String(Base64.getDecoder().decode(stateRaw), Charsets.UTF_8) }.getOrNull()
            val root = decoded?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }
            (root?.path("data", "entity") as? JsonObject ?: root?.path("entity") as? JsonObject)?.let { return it }
        }
        return null
    }

    internal const val SPOTIFY_EMBED_LIMIT = 100

    // ---- Apple Music (Catalog API + multi-storefront fallback + SSR HTML fallback) -------------

    private suspend fun fetchApple(url: String): ParsedImport {
        val match = APPLE_REGEX.find(url)
            ?: throw LinkImportException("Paste an Apple Music playlist, album, or song link.")
        val urlStorefront = match.groupValues[1].takeIf { it.length == 2 }?.lowercase()
        val rawType = match.groupValues[2].lowercase()
        val rawId = match.groupValues[3]
        val songParam = APPLE_SONG_QUERY.find(url)?.groupValues?.get(1)
        val effectiveType = if (rawType == "album" && songParam != null) "song" else rawType
        val effectiveId = if (effectiveType == "song" && songParam != null) songParam else rawId

        // 1. Prefer AppleMusicModule's Catalog API resolver (multi-storefront fallback + full pagination + ISRC + single-track)
        ServiceIntegrationBackend.resolveLink(AppleMusicModule.Id, url)?.takeIf { it.tracks.isNotEmpty() }?.let { resolved ->
            return resolved.toParsedImport(ImportSource.APPLE_MUSIC)
        }

        // 2. Fallback: scrape SSR HTML across fallback storefronts so country-restricted links still resolve
        val storefronts = listOfNotNull(urlStorefront, "us", "gb").distinct()
        var lastError: Exception? = null
        for (sf in storefronts) {
            val candidateUrl = if (sf == urlStorefront && rawType == effectiveType) {
                url.substringBefore('#')
            } else {
                "https://music.apple.com/$sf/$effectiveType/$effectiveId"
            }
            try {
                val parsed = parseApplePage(getOk(candidateUrl, "Apple Music"), effectiveType)
                val named = parsed.playlistOrigins.values.firstOrNull()?.author
                val author = named?.copy(avatarUrl = named.profileUrl?.let { optional { appleAvatar(it) } })
                return parsed.from(PlaylistOrigin(remoteId = effectiveId, remoteUrl = candidateUrl, author = author))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw (lastError as? LinkImportException) ?: LinkImportException("Couldn't open that Apple Music $effectiveType. Is it public?")
    }

    private suspend fun appleAvatar(profileUrl: String): String? =
        metaContent(getOk(profileUrl, "Apple Music"), "og:image")
            ?.replace(Regex("""/\d+x\d+[a-z]*\.(?:png|jpe?g|webp)$"""), "/300x300cc.jpg")

    internal fun parseApplePage(html: String, type: String): ParsedImport {
        val data = Regex("""<script[^>]*id="serialized-server-data"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.get(1)
            ?: throw LinkImportException("Apple Music didn't include track data on that page. Sign in under Integrations → Apple Music for full support.")
        val root = json.parseToJsonElement(data)
        val page = (root.path("data") as? JsonArray)?.firstOrNull()?.path("data")
            ?: (root as? JsonArray)?.firstOrNull()?.path("data")
            ?: throw LinkImportException("That Apple Music $type is private or doesn't exist.")
        val sections = (page.path("sections") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

        val header = sections.firstOrNull { it.string("itemKind") in setOf("containerDetailHeaderLockup", "songDetailHeaderLockup") }
            ?.let { (it["items"] as? JsonArray)?.firstOrNull() as? JsonObject }
        val name = header?.string("title") ?: "Apple Music $type"
        val ownerLink = (header?.get("subtitleLinks") as? JsonArray)?.firstOrNull().obj()
        val owner = ownerLink?.string("title")?.let { title ->
            PlaylistAuthor(name = title, profileUrl = ownerLink.path("segue", "destination", "contentDescriptor").obj()?.string("url"))
        }
        val albumArtist = owner?.name
        val declaredCount = header?.long("trackCount")?.toInt()

        val tracks = sections.filter { it.string("itemKind") in setOf("trackLockup", "songLockup", "musicTrackLockup") }
            .flatMap { (it["items"] as? JsonArray).orEmpty() }
            .mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val title = obj.string("title") ?: return@mapNotNull null
                val artists = (obj["subtitleLinks"] as? JsonArray).orEmpty()
                    .mapNotNull { (it.path("title") as? JsonPrimitive)?.contentOrNull }
                ImportedTrack(
                    title = title,
                    artist = obj.string("artistName") ?: artists.joinToString(", ").ifEmpty { albumArtist.orEmpty() },
                    album = if (type == "album") name
                    else (obj["tertiaryLinks"] as? JsonArray)?.firstOrNull()?.let { (it.path("title") as? JsonPrimitive)?.contentOrNull },
                    durationMs = obj.long("duration"),
                )
            }
        if (tracks.isEmpty()) throw LinkImportException("That Apple Music $type has no songs we can read.")

        val warnings = buildList {
            if (declaredCount != null && declaredCount > tracks.size) {
                add("Apple Music's web page only listed ${tracks.size} of $declaredCount songs. Sign in under Integrations → Apple Music for the full list.")
            }
        }
        val cover = (header?.path("artwork", "dictionary", "url") as? JsonPrimitive)?.contentOrNull
            ?.replace("{w}", "600")?.replace("{h}", "600")?.replace("{c}", "bb")?.replace("{f}", "jpg")
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(name to tracks),
            warnings = warnings,
            provider = ImportSource.APPLE_MUSIC,
            playlistCovers = coverFor(name, cover),
            playlistOrigins = authorFor(name, owner),
        )
    }

    // ---- Tidal (Public API with multi-country fallback + HTML JSON-LD fallback) ----------------

    private suspend fun fetchTidal(url: String): ParsedImport {
        val match = TIDAL_REGEX.find(url)
            ?: throw LinkImportException("Paste a Tidal playlist, album, or track link.")
        val type = match.groupValues[1].lowercase()
        val id = match.groupValues[2]

        // 1. Try Tidal public API across multiple countries so region locks don't break imports
        for (token in TIDAL_PUBLIC_TOKENS) {
            val headers = mapOf("x-tidal-token" to token, "Accept" to "application/json")
            for (country in FALLBACK_COUNTRIES) {
                val parsed = when (type) {
                    "playlist" -> fetchTidalPlaylistApi(id, country, headers)
                    "album" -> fetchTidalAlbumApi(id, country, headers)
                    "track" -> fetchTidalTrackApi(id, country, headers)
                    else -> null
                }
                if (parsed != null) return parsed
            }
        }

        // 2. Fallback: scrape Tidal's public browse page metadata / JSON-LD
        val pageUrl = "https://tidal.com/browse/$type/$id"
        val html = getOk(pageUrl, "Tidal")
        parseTidalHtml(html, type, id, pageUrl)?.let { return it }
        throw LinkImportException("Couldn't read that Tidal $type. Make sure it's public, or sign in through Tidal account import.")
    }

    private suspend fun fetchTidalPlaylistApi(id: String, country: String, headers: Map<String, String>): ParsedImport? {
        val metaResp = get("https://api.tidal.com/v1/playlists/$id?countryCode=$country", headers)
        if (metaResp.status.value !in 200..299) return null
        val meta = runCatching { json.parseToJsonElement(metaResp.bodyAsText()) as? JsonObject }.getOrNull() ?: return null
        val name = meta.string("title") ?: "Tidal playlist"
        val cover = (meta.string("squareImage") ?: meta.string("image"))?.let(::tidalImageUrl)
        val creator = meta["creator"].obj()?.string("name")

        val tracks = mutableListOf<ImportedTrack>()
        var offset = 0
        var pages = 0
        while (pages++ < 100) {
            val resp = get("https://api.tidal.com/v1/playlists/$id/items?countryCode=$country&limit=100&offset=$offset", headers)
            if (resp.status.value !in 200..299) break
            val page = runCatching { json.parseToJsonElement(resp.bodyAsText()) as? JsonObject }.getOrNull() ?: break
            val items = page["items"].array()
            items.forEach { elem ->
                val entry = elem.obj() ?: return@forEach
                if (entry.string("type") != null && entry.string("type") != "track") return@forEach
                val t = entry["item"].obj() ?: entry
                t.toTidalTrack()?.let { tracks += it }
            }
            offset += items.size
            val total = page.long("totalNumberOfItems")
            if (items.isEmpty() || (total != null && offset >= total)) break
        }
        if (tracks.isEmpty()) return null
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(name to tracks),
            provider = ImportSource.TIDAL,
            playlistCovers = coverFor(name, cover),
        ).from(PlaylistOrigin(remoteId = id, remoteUrl = "https://tidal.com/browse/playlist/$id", author = creator?.let { PlaylistAuthor(it) }))
    }

    private suspend fun fetchTidalAlbumApi(id: String, country: String, headers: Map<String, String>): ParsedImport? {
        val metaResp = get("https://api.tidal.com/v1/albums/$id?countryCode=$country", headers)
        if (metaResp.status.value !in 200..299) return null
        val meta = runCatching { json.parseToJsonElement(metaResp.bodyAsText()) as? JsonObject }.getOrNull() ?: return null
        val name = meta.string("title") ?: "Tidal album"
        val cover = meta.string("cover")?.let(::tidalImageUrl)
        val artist = meta["artists"].array().mapNotNull { it.obj()?.string("name") }.joinToString(", ")
            .ifBlank { meta["artist"].obj()?.string("name").orEmpty() }

        val tracks = mutableListOf<ImportedTrack>()
        var offset = 0
        var pages = 0
        while (pages++ < 30) {
            val resp = get("https://api.tidal.com/v1/albums/$id/tracks?countryCode=$country&limit=100&offset=$offset", headers)
            if (resp.status.value !in 200..299) break
            val page = runCatching { json.parseToJsonElement(resp.bodyAsText()) as? JsonObject }.getOrNull() ?: break
            val items = page["items"].array()
            items.forEach { elem ->
                elem.obj()?.toTidalTrack(fallbackAlbum = name, fallbackCover = cover)?.let { tracks += it }
            }
            offset += items.size
            val total = page.long("totalNumberOfItems")
            if (items.isEmpty() || (total != null && offset >= total)) break
        }
        if (tracks.isEmpty()) return null
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(name to tracks),
            provider = ImportSource.TIDAL,
            playlistCovers = coverFor(name, cover),
        ).from(PlaylistOrigin(remoteId = id, remoteUrl = "https://tidal.com/browse/album/$id", author = artist.takeIf { it.isNotBlank() }?.let { PlaylistAuthor(it) }))
    }

    private suspend fun fetchTidalTrackApi(id: String, country: String, headers: Map<String, String>): ParsedImport? {
        val resp = get("https://api.tidal.com/v1/tracks/$id?countryCode=$country", headers)
        if (resp.status.value !in 200..299) return null
        val obj = runCatching { json.parseToJsonElement(resp.bodyAsText()) as? JsonObject }.getOrNull() ?: return null
        val track = obj.toTidalTrack() ?: return null
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(track.title to listOf(track)),
            provider = ImportSource.TIDAL,
            playlistCovers = coverFor(track.title, track.thumbnailUrl),
        ).from(PlaylistOrigin(remoteId = id, remoteUrl = "https://tidal.com/browse/track/$id", author = track.artist.takeIf { it.isNotBlank() }?.let { PlaylistAuthor(it) }))
    }

    private fun JsonObject.toTidalTrack(fallbackAlbum: String? = null, fallbackCover: String? = null): ImportedTrack? {
        val rawTitle = string("title") ?: return null
        val version = string("version")?.takeIf { it.isNotBlank() }
        val title = if (version != null && !rawTitle.contains(version, ignoreCase = true)) "$rawTitle ($version)" else rawTitle
        val artist = this["artists"].array().mapNotNull { it.obj()?.string("name") }.joinToString(", ")
            .ifBlank { this["artist"].obj()?.string("name").orEmpty() }
        val albumObj = this["album"].obj()
        val album = albumObj?.string("title") ?: fallbackAlbum
        val cover = albumObj?.string("cover")?.let(::tidalImageUrl) ?: fallbackCover
        val tid = idString("id")
        return ImportedTrack(
            title = title,
            artist = artist,
            album = album,
            durationMs = long("duration")?.times(1000L),
            thumbnailUrl = cover,
            sourceId = tid?.let { "tidal:track:$it" },
            isrc = string("isrc"),
        )
    }

    internal fun parseTidalHtml(html: String, type: String, id: String, pageUrl: String): ParsedImport? {
        val ldBlocks = Regex("""<script[^>]*type="application/ld\+json"[^>]*>(.*?)</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .findAll(html).map { it.groupValues[1] }.toList()
        for (block in ldBlocks) {
            val obj = runCatching { json.parseToJsonElement(block) as? JsonObject }.getOrNull() ?: continue
            val name = obj.string("name") ?: continue
            val cover = obj.string("image") ?: metaContent(html, "og:image")
            val rawTracks = (obj["track"] as? JsonArray)?.mapNotNull { it.obj() }
                ?: (obj.path("track", "itemListElement") as? JsonArray)?.mapNotNull { it.obj()?.get("item").obj() ?: it.obj() }
                ?: if (type == "track") listOf(obj) else emptyList()
            val tracks = rawTracks.mapNotNull { t ->
                val title = t.string("name") ?: return@mapNotNull null
                val artist = t["byArtist"].obj()?.string("name")
                    ?: (t["byArtist"] as? JsonArray).orEmpty().mapNotNull { it.obj()?.string("name") }.joinToString(", ")
                ImportedTrack(
                    title = title,
                    artist = artist,
                    album = if (type == "album") name else t["inAlbum"].obj()?.string("name"),
                    isrc = t.string("isrcCode"),
                )
            }
            if (tracks.isNotEmpty()) {
                return ParsedImport(
                    likedSongs = emptyList(),
                    playlists = mapOf(name to tracks),
                    provider = ImportSource.TIDAL,
                    playlistCovers = coverFor(name, cover),
                ).from(PlaylistOrigin(remoteId = id, remoteUrl = pageUrl))
            }
        }
        return null
    }

    private fun tidalImageUrl(uuid: String): String =
        "https://resources.tidal.com/images/${uuid.replace('-', '/')}/640x640.jpg"

    // ---- Deezer (public API + quota retry + ISRC + single tracks) ------------------------------

    private suspend fun fetchDeezer(url: String): ParsedImport {
        val match = DEEZER_REGEX.find(url)
            ?: throw LinkImportException("Paste a Deezer playlist, album, or track link.")
        val type = match.groupValues[1].lowercase()
        val id = match.groupValues[2]

        if (type == "track") {
            val info = deezerJson("https://api.deezer.com/track/$id")
            val title = info.string("title") ?: throw LinkImportException("That Deezer track wasn't found.")
            val artist = info["artist"].obj()?.string("name").orEmpty()
            val album = info["album"].obj()?.string("title")
            val cover = info["album"].obj()?.string("cover_xl")
            val track = ImportedTrack(
                title = title,
                artist = artist,
                album = album,
                durationMs = info.long("duration")?.times(1000L),
                thumbnailUrl = cover,
                sourceId = "deezer:track:$id",
                isrc = info.string("isrc"),
            )
            return ParsedImport(
                likedSongs = emptyList(),
                playlists = mapOf(title to listOf(track)),
                provider = ImportSource.DEEZER,
                playlistCovers = coverFor(title, cover),
            ).from(PlaylistOrigin(remoteId = id, remoteUrl = "https://www.deezer.com/track/$id", author = artist.takeIf { it.isNotBlank() }?.let { PlaylistAuthor(it) }))
        }

        val info = deezerJson("https://api.deezer.com/$type/$id")
        val name = info.string("title") ?: "Deezer $type"
        val albumName = if (type == "album") name else null

        val tracks = mutableListOf<ImportedTrack>()
        var next: String? = "https://api.deezer.com/$type/$id/tracks?limit=100"
        var pages = 0
        while (next != null && pages < 100) {
            val page = deezerJson(next)
            (page["data"] as? JsonArray).orEmpty().forEach { element ->
                val obj = element as? JsonObject ?: return@forEach
                val title = obj.string("title") ?: return@forEach
                val tid = obj.idString("id")
                tracks += ImportedTrack(
                    title = title,
                    artist = obj["artist"]?.let { (it.path("name") as? JsonPrimitive)?.contentOrNull }.orEmpty(),
                    album = albumName ?: obj["album"]?.let { (it.path("title") as? JsonPrimitive)?.contentOrNull },
                    durationMs = obj.long("duration")?.times(1000),
                    sourceId = tid?.let { "deezer:track:$it" },
                    isrc = obj.string("isrc"),
                )
            }
            next = page.string("next")?.takeIf { it.startsWith("https://api.deezer.com/") }
            pages++
        }
        if (tracks.isEmpty()) throw LinkImportException("That Deezer $type has no songs we can read.")
        val cover = info.string("picture_xl") ?: info.string("cover_xl")
        val author = optional { deezerAuthor(type, info) }
        return ParsedImport(likedSongs = emptyList(), playlists = mapOf(name to tracks), provider = ImportSource.DEEZER, playlistCovers = coverFor(name, cover))
            .from(PlaylistOrigin(remoteId = id, remoteUrl = "https://www.deezer.com/$type/$id", author = author))
    }

    private suspend fun deezerAuthor(type: String, info: JsonObject): PlaylistAuthor? {
        if (type == "album") {
            val artist = info["artist"].obj() ?: return null
            val name = artist.string("name") ?: return null
            return PlaylistAuthor(name, artist.string("picture_medium"), artist.idString("id")?.let { "https://www.deezer.com/artist/$it" })
        }
        val creator = info["creator"].obj() ?: return null
        val name = creator.string("name") ?: return null
        val id = creator.idString("id")
        val avatar = id?.let { optional { deezerJson("https://api.deezer.com/user/$it").string("picture_medium") } }
        return PlaylistAuthor(name, avatar, id?.let { "https://www.deezer.com/profile/$it" })
    }

    private suspend fun deezerJson(url: String): JsonObject {
        repeat(4) { attempt ->
            val obj = json.parseToJsonElement(getOk(url, "Deezer")) as? JsonObject
                ?: throw LinkImportException("Deezer sent something we couldn't read.")
            val error = obj["error"]?.obj()
            if (error == null) return obj
            val code = error.long("code")?.toInt()
            val message = error.string("message")
            // Deezer returns HTTP 200 with error.code == 4 on quota throttling; retry with backoff
            if (code == 4 && attempt < 3) {
                delay((attempt + 1) * 1500L)
                return@repeat
            }
            throw LinkImportException(
                if (message?.contains("no data", true) == true) "That Deezer playlist is private or doesn't exist."
                else "Deezer: ${message ?: "unknown error"}",
            )
        }
        throw LinkImportException("Deezer is rate-limiting right now. Try again in a moment.")
    }

    // ---- YouTube / YouTube Music (playlists, curated RDCLAK5uy_, albums, single tracks) --------

    private suspend fun fetchYouTube(url: String): ParsedImport {
        val browseId = YT_BROWSE_REGEX.find(url)?.groupValues?.get(1)
        val listId = YT_LIST_REGEX.find(url)?.groupValues?.get(1)
        val videoId = YT_VIDEO_REGEX.find(url)?.groupValues?.get(1)
        return when {
            browseId != null && browseId.startsWith("MPREb_") -> fetchYouTubeAlbum(browseId)
            listId != null -> fetchYouTubePlaylist(listId)
            browseId != null -> fetchYouTubePlaylist(browseId.removePrefix("VL"))
            videoId != null -> fetchYouTubeSingleTrack(videoId)
            else -> throw LinkImportException("Paste a YouTube or YouTube Music playlist, album, or track link.")
        }
    }

    suspend fun fetchYouTubePlaylist(playlistId: String): ParsedImport {
        val normalized = playlistId.removePrefix("VL")
        // RDCLAK5uy_* are real curated YouTube Music playlists; only dynamic auto-mixes (RD..., RDAMVM...) are ephemeral
        if (normalized.startsWith("RD") && !normalized.startsWith("RDCLAK")) {
            throw LinkImportException("That's a dynamic YouTube mix that changes every time — save it as a playlist first.")
        }
        val page = CatalogBackend.playlist(normalized).completed().getOrElse {
            throw LinkImportException("Couldn't open that YouTube playlist. Is it public or unlisted?")
        }
        val tracks = page.songs.map { it.toImportedTrack() }
        if (tracks.isEmpty()) throw LinkImportException("That YouTube playlist is empty.")
        val author = page.playlist.author?.let { youTubeAuthor(it) }
        val warnings = buildList {
            if (page.songsContinuation != null) {
                add("YouTube only returned the first ${tracks.size} songs of this playlist right now.")
            }
        }
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(page.playlist.title to tracks),
            warnings = warnings,
            provider = ImportSource.YOUTUBE_MUSIC,
            playlistCovers = coverFor(page.playlist.title, page.playlist.thumbnail),
        ).from(PlaylistOrigin(remoteId = normalized, remoteUrl = "https://music.youtube.com/playlist?list=$normalized", author = author))
    }

    private suspend fun fetchYouTubeAlbum(browseId: String): ParsedImport {
        val page = CatalogBackend.album(browseId).getOrElse {
            throw LinkImportException("Couldn't open that YouTube Music album.")
        }
        val tracks = page.songs.map { it.toImportedTrack() }
        if (tracks.isEmpty()) throw LinkImportException("That album has no songs.")
        val author = page.album.artists?.firstOrNull()?.let { youTubeAuthor(it) }
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(page.album.title to tracks),
            provider = ImportSource.YOUTUBE_MUSIC,
            playlistCovers = coverFor(page.album.title, page.album.thumbnail),
        ).from(PlaylistOrigin(remoteId = browseId, remoteUrl = "https://music.youtube.com/browse/$browseId", author = author))
    }

    private suspend fun fetchYouTubeSingleTrack(videoId: String): ParsedImport {
        val queue = CatalogBackend.queue(videoIds = listOf(videoId)).getOrNull().orEmpty()
        val song = queue.firstOrNull()
        val track = song?.toImportedTrack() ?: ImportedTrack(
            title = "YouTube track $videoId",
            artist = "",
            album = null,
            videoId = videoId,
            thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
        )
        return ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(track.title to listOf(track)),
            provider = ImportSource.YOUTUBE_MUSIC,
            playlistCovers = coverFor(track.title, track.thumbnailUrl),
        ).from(PlaylistOrigin(remoteId = videoId, remoteUrl = "https://music.youtube.com/watch?v=$videoId"))
    }

    private suspend fun youTubeAuthor(channel: Artist): PlaylistAuthor {
        val id = channel.id
        val avatar = id?.let { optional { CatalogBackend.artist(it).getOrNull()?.artist?.thumbnail } }
        return PlaylistAuthor(channel.name, avatar, id?.let { "https://music.youtube.com/channel/$it" })
    }

    private fun coverFor(name: String, cover: String?): Map<String, String> =
        if (cover.isNullOrBlank()) emptyMap() else mapOf(name to cover)

    private fun authorFor(name: String, author: PlaylistAuthor?): Map<String, PlaylistOrigin> =
        if (author == null) emptyMap() else mapOf(name to PlaylistOrigin(author = author))

    /** reads a meta tag's content regardless of whether name/property or content comes first */
    private fun metaContent(html: String, key: String): String? {
        val esc = Regex.escape(key)
        val first = Regex("""<meta[^>]+(?:name|property)="$esc"[^>]+content="([^"]+)"""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
        val second = if (first == null) {
            Regex("""<meta[^>]+content="([^"]+)"[^>]+(?:name|property)="$esc"""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)
        } else null
        return (first ?: second)?.let(::decodeEntities)?.takeIf { it.isNotBlank() }
    }

    private fun decodeEntities(text: String): String = text
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    private suspend fun <T> optional(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun ParsedImport.from(origin: PlaylistOrigin) = copy(playlistOrigins = playlists.keys.associateWith { origin })
}
