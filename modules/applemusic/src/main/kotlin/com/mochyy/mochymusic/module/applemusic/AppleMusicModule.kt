package com.mochyy.mochymusic.module.applemusic

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.AppleMusicFavorites
import com.mochyy.mochymusic.module.CatalogTrack
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.IntegrationAlbum
import com.mochyy.mochymusic.module.IntegrationArtist
import com.mochyy.mochymusic.module.IntegrationCapability
import com.mochyy.mochymusic.module.IntegrationHistoryEntry
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.IntegrationProfile
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationShelf
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.LicenseServer
import com.mochyy.mochymusic.module.MatchedTrack
import com.mochyy.mochymusic.module.ModuleChoice
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleInfo
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.ResolvedLinkResult
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import com.mochyy.mochymusic.module.SignInSpec
import com.mochyy.mochymusic.module.SourceModule
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.StreamDrm
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.StreamOption
import com.mochyy.mochymusic.module.TrackMatcher
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

// plays the user's own apple music subscription inside mochy AND provides full account integration:
// playlists, library songs, saved albums, recently played history, copyable links, and country-resilient link resolving.
class AppleMusicModule : SourceModule, ServiceIntegrationModule {

    override val info = ModuleInfo(
        id = Id,
        name = "Apple Music",
        version = "2.0",
        description = "Plays your Apple Music subscription in AAC 256 and integrates your playlists, albums, history, and links",
    )

    override val adds: Set<ModuleFeature> = setOf(ModuleFeature.AudioSource, ModuleFeature.Integration)

    override val integrationCapabilities: Set<IntegrationCapability> = setOf(
        IntegrationCapability.Playlists,
        IntegrationCapability.Albums,
        IntegrationCapability.LikedSongs,
        IntegrationCapability.LibrarySongs,
        IntegrationCapability.History,
        IntegrationCapability.LinkCopy,
        IntegrationCapability.LinkResolve,
        IntegrationCapability.Playback,
        IntegrationCapability.Search,
        IntegrationCapability.Recommendations,
        IntegrationCapability.MadeForYou,
        IntegrationCapability.Radio,
        IntegrationCapability.WriteLibrary,
        IntegrationCapability.WritePlaylists,
    )

    private lateinit var host: ModuleHost
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val matches = ConcurrentHashMap<String, CatalogTrack>()
    private val misses = ConcurrentHashMap<String, Long>()

    override fun attach(host: ModuleHost) {
        this.host = host
    }

    override val signIn = SignInSpec(
        // regionless path lets Apple route users directly to their own country's storefront
        startUrl = "https://music.apple.com/library/playlists",
        origins = listOf("https://music.apple.com", "https://idmsa.apple.com", "https://authorize.music.apple.com", "https://www.apple.com"),
        sessionOrigins = setOf("https://music.apple.com"),
        desktopSite = false,
        title = "Sign in to Apple Music",
        subtitle = "Streams in Mochy and syncs your library",
    )

    override val choices = listOf(
        ModuleChoice(
            id = ChoiceQuality,
            label = "Stream",
            options = listOf(
                StreamOption(OptionAac256, "AAC 256", "Apple Music's standard stereo stream"),
                StreamOption(OptionHe64, "HE-AAC 64", "A quarter of the data, for slow or metered networks"),
            ),
        ),
        ModuleChoice(
            id = ChoiceRegion,
            label = "Region",
            options = listOf(StreamOption(RegionAuto, "Your account's", "Searches the catalog of your Apple account's country")) +
                Regions.map { (code, name) -> StreamOption(code, name, "Searches the $name catalog. Songs your account's country doesn't license may still be refused") },
        ),
    )

    // ---- account ------------------------------------------------------------------------------

    private var userToken: String?
        get() = host.storage.get("user_token")
        set(value) = host.storage.set("user_token", value)

    private var capturedDeveloperToken: String?
        get() = host.storage.get("developer_token")
        set(value) = host.storage.set("developer_token", value)

    private var storefront: String?
        get() = host.storage.get("storefront")
        set(value) = host.storage.set("storefront", value)

    private var storefrontName: String?
        get() = host.storage.get("storefront_name")
        set(value) = host.storage.set("storefront_name", value)

    /** exposes active tokens so account importers can reuse this signed-in session without re-prompting */
    fun currentTokens(): Pair<String, String>? {
        val user = userToken ?: return null
        val dev = developerToken().takeIf { it.isNotBlank() } ?: return null
        return dev to user
    }

    fun currentStorefront(): String? = storefront

    override fun accountState(): AccountState = when {
        userToken == null -> AccountState.SignedOut
        host.storage.get("expired") != null -> AccountState.Expired(host.storage.get("expired")!!)
        else -> AccountState.SignedIn(host.storage.get("account_label") ?: "Signed in")
    }

    override fun profile(): IntegrationProfile? {
        if (accountState() !is AccountState.SignedIn) return null
        val sf = storefront
        val country = storefrontName
        return IntegrationProfile(
            displayName = "Apple Music",
            handle = sf?.uppercase(),
            region = country ?: sf?.uppercase(),
            planLabel = sf?.let { "Storefront · ${it.uppercase()}" },
            profileUrl = "https://music.apple.com/${sf ?: "us"}/library/playlists",
        )
    }

    override fun onSignInHeader(name: String, value: String, url: String): Boolean {
        val trimmed = value.trim()
        when (name.trim().lowercase()) {
            "authorization" -> {
                val token = trimmed.removePrefix("Bearer ").removePrefix("bearer ").trim()
                if (token.startsWith("eyJ") && jwtExpiryMs(token) > System.currentTimeMillis()) capturedDeveloperToken = token
            }
            "media-user-token" -> if (trimmed.length >= 20) {
                userToken = trimmed
                host.storage.set("expired", null)
            }
        }
        return userToken != null && capturedDeveloperToken != null
    }

    override suspend fun verifyAccount(): AccountState = verifyAccount(retried = false)

    private fun verifyAccount(retried: Boolean): AccountState {
        if (userToken == null) return AccountState.SignedOut
        val response = api("/v1/me/storefront")
        if (response.code == 401 || response.code == 403) {
            // the developer token may just have rotated; try the current one, once, before giving up
            if (!retried && refreshDeveloperToken()) return verifyAccount(retried = true)
            host.storage.set("expired", "Apple signed this session out")
            return AccountState.Expired("Apple signed this session out")
        }
        if (!response.ok) return AccountState.Expired("Apple Music didn't answer (${response.code})")
        val front = parse(response).array("data")?.firstOrNull()?.jsonObject
        val id = front?.string("id")
        val country = front?.get("attributes")?.jsonObject?.string("name")
        if (id != null) storefront = id
        if (country != null) storefrontName = country
        val label = "Signed in${country?.let { " · $it" }.orEmpty()}"
        host.storage.set("account_label", label)
        host.storage.set("expired", null)
        return AccountState.SignedIn(label)
    }

    override fun signOut() {
        listOf("user_token", "developer_token", "storefront", "storefront_name", "account_label", "expired")
            .forEach { host.storage.set(it, null) }
        matches.clear()
        misses.clear()
    }

    override fun trimMemory() {
        matches.clear()
        misses.clear()
    }

    // ---- service integration: playlists, albums, history, links -------------------------------

    override suspend fun playlists(limit: Int): List<IntegrationPlaylist> {
        if (userToken == null) return emptyList()
        if (storefront == null) verifyAccount()
        val sf = storefront ?: "us"
        val maxItems = limit.coerceIn(1, 500)
        val result = mutableListOf<IntegrationPlaylist>()

        // Apple's /v1/me/library/playlists rejects include=catalog with HTTP 400 on web tokens; query clean path.
        forEachApiPage("/v1/me/library/playlists?limit=100", maxItems = maxItems) { item ->
            val id = item.string("id") ?: return@forEachApiPage
            val attrs = item["attributes"]?.jsonObject ?: return@forEachApiPage
            val name = attrs.string("name") ?: "Untitled playlist"
            val isFav = isFavoriteSongsPlaylist(attrs)
            val catalogObj = item["relationships"]?.jsonObject
                ?.get("catalog")?.jsonObject
                ?.array("data")?.firstOrNull()?.jsonObject
            val catalogAttrs = catalogObj?.get("attributes")?.jsonObject
            val globalId = attrs["playParams"]?.jsonObject?.string("globalId") ?: catalogObj?.string("id")
            val shareUrl = catalogAttrs?.string("url")
                ?: globalId?.let { "https://music.apple.com/$sf/playlist/$it" }
                ?: "https://music.apple.com/library/playlist/$id"
            val artwork = attrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl)
                ?: catalogAttrs?.get("artwork")?.jsonObject?.string("url")?.let(::artworkUrl)
            val desc = attrs["description"]?.jsonObject?.string("standard")
                ?: catalogAttrs?.get("description")?.jsonObject?.string("standard")
            val owner = catalogAttrs?.string("curatorName")
            val canEdit = (attrs["canEdit"] as? JsonPrimitive)?.booleanOrNull == true

            result += IntegrationPlaylist(
                id = id,
                name = name,
                description = desc,
                trackCount = null,
                ownerName = owner,
                artworkUrl = artwork,
                shareUrl = shareUrl,
                isLiked = isFav,
                isEditable = canEdit,
            )
        }

        result.sortBy { if (it.isLiked) 0 else 1 }
        val libraryAt = result.indexOfLast { it.isLiked } + 1
        result.add(
            libraryAt,
            IntegrationPlaylist(
                id = LibrarySongsId,
                name = "Library Songs",
                description = "Every song saved in your Apple Music library",
                shareUrl = "https://music.apple.com/$sf/library/songs",
                isLibrary = true,
            ),
        )
        return result
    }

    override suspend fun playlistTracks(playlist: IntegrationPlaylist): List<IntegrationTrack> {
        if (userToken == null && !playlist.id.startsWith("pl.")) return emptyList()
        val sf = storefront ?: "us"
        // Catalog / Listen Now / Search playlists use catalog ids (pl.xxxx), not library ids (p.xxxx)
        if (playlist.id.startsWith("pl.")) {
            val dev = developerToken().takeIf { it.isNotBlank() } ?: return emptyList()
            return resolveCatalogPlaylist(sf, playlist.id, dev)?.tracks.orEmpty()
        }
        val path = if (playlist.id == LibrarySongsId || playlist.isLibrary) {
            "/v1/me/library/songs?limit=100&include=catalog"
        } else {
            "/v1/me/library/playlists/${playlist.id}/tracks?limit=100&include=catalog"
        }
        val tracks = mutableListOf<IntegrationTrack>()
        forEachApiPage(path, maxItems = 5_000) { item ->
            parseAppleTrackItem(item, sf)?.let { tracks += it }
        }
        return tracks
    }

    override suspend fun savedAlbums(limit: Int): List<IntegrationAlbum> {
        if (userToken == null) return emptyList()
        if (storefront == null) verifyAccount()
        val sf = storefront ?: "us"
        val albums = mutableListOf<IntegrationAlbum>()
        forEachApiPage("/v1/me/library/albums?limit=100", maxItems = limit.coerceIn(1, 500)) { item ->
            val id = item.string("id") ?: return@forEachApiPage
            val attrs = item["attributes"]?.jsonObject ?: return@forEachApiPage
            val name = attrs.string("name") ?: return@forEachApiPage
            val catalogObj = item["relationships"]?.jsonObject
                ?.get("catalog")?.jsonObject
                ?.array("data")?.firstOrNull()?.jsonObject
            val catalogAttrs = catalogObj?.get("attributes")?.jsonObject
            val catalogId = attrs["playParams"]?.jsonObject?.string("catalogId") ?: catalogObj?.string("id")
            val shareUrl = catalogAttrs?.string("url")
                ?: catalogId?.let { "https://music.apple.com/$sf/album/$it" }
                ?: "https://music.apple.com/library/album/$id"
            val artwork = attrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl)
                ?: catalogAttrs?.get("artwork")?.jsonObject?.string("url")?.let(::artworkUrl)
            albums += IntegrationAlbum(
                id = id,
                name = name,
                artist = attrs.string("artistName").orEmpty(),
                trackCount = (attrs["trackCount"] as? JsonPrimitive)?.intOrNull,
                releaseYear = (attrs.string("releaseDate") ?: catalogAttrs?.string("releaseDate"))?.take(4)?.takeIf { it.length == 4 },
                artworkUrl = artwork,
                shareUrl = shareUrl,
                addedAtMs = parseIsoMs(attrs.string("dateAdded")),
            )
        }
        return albums
    }

    override suspend fun albumTracks(album: IntegrationAlbum): List<IntegrationTrack> {
        val sf = storefront ?: "us"
        // Catalog / Listen Now / Search albums have numeric catalog ids
        if (album.id.all(Char::isDigit)) {
            val catalogTracks = resolveCatalogAlbumTracks(sf, album.id, album.name, album.artworkUrl)
            if (catalogTracks.isNotEmpty()) return catalogTracks
        }
        if (userToken == null) return emptyList()
        val tracks = mutableListOf<IntegrationTrack>()
        forEachApiPage("/v1/me/library/albums/${album.id}/tracks?limit=100&include=catalog", maxItems = 500) { item ->
            parseAppleTrackItem(item, sf, fallbackAlbum = album.name, fallbackArt = album.artworkUrl)?.let { tracks += it }
        }
        if (tracks.isNotEmpty()) return tracks

        // fallback: if shareUrl holds a catalog album id, fetch catalog tracks directly
        val catalogId = album.shareUrl?.let { AppleUrlRegex.find(it)?.groupValues?.get(3) }
        if (catalogId != null) {
            return resolveCatalogAlbumTracks(sf, catalogId, album.name, album.artworkUrl)
        }
        return emptyList()
    }

    override suspend fun listeningHistory(limit: Int): List<IntegrationHistoryEntry> {
        if (userToken == null) return emptyList()
        if (storefront == null) verifyAccount()
        val sf = storefront ?: "us"
        val wanted = limit.coerceIn(1, 60)
        val entries = mutableListOf<IntegrationHistoryEntry>()

        // 1. Recently played tracks endpoint (Apple caps limit at 30 per page)
        val firstLimit = wanted.coerceAtMost(30)
        forEachApiPage("/v1/me/recent/played/tracks?limit=$firstLimit", maxItems = wanted) { item ->
            parseAppleTrackItem(item, sf)?.let { track ->
                entries += IntegrationHistoryEntry(
                    track = track,
                    playedAtMs = null,
                    contextName = track.album,
                    contextUrl = track.shareUrl,
                )
            }
        }
        if (entries.isNotEmpty()) return entries

        // 2. Fallback: recently played containers (albums/playlists)
        val containers = apiWithRefresh("/v1/me/recent/played?limit=10")
        if (containers.ok) {
            parse(containers).array("data").orEmpty().forEach { elem ->
                val obj = elem.jsonObject
                val type = obj.string("type").orEmpty()
                val attrs = obj["attributes"]?.jsonObject ?: return@forEach
                val title = attrs.string("name") ?: return@forEach
                val art = attrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl)
                val url = attrs.string("url")
                if ("songs" in type) {
                    parseAppleTrackItem(obj, sf)?.let { entries += IntegrationHistoryEntry(track = it, contextUrl = url) }
                } else {
                    entries += IntegrationHistoryEntry(
                        track = IntegrationTrack(
                            id = obj.string("id"),
                            title = title,
                            artist = attrs.string("artistName") ?: attrs.string("curatorName").orEmpty(),
                            album = if ("albums" in type) title else null,
                            artworkUrl = art,
                            shareUrl = url,
                        ),
                        contextName = if ("playlists" in type) "Playlist" else "Album",
                        contextUrl = url,
                    )
                }
            }
        }
        return entries.take(wanted)
    }

    override fun shareUrlFor(kind: String, id: String): String {
        val sf = storefront ?: "us"
        val cleanKind = when (kind.lowercase()) {
            "playlist" -> "playlist"
            "album" -> "album"
            "artist" -> "artist"
            else -> "song"
        }
        return "https://music.apple.com/$sf/$cleanKind/$id"
    }

    // ---- search, personalized shelves, recommendations, link matching & two-way writes ---------

    override suspend fun search(query: String, limit: Int): IntegrationSearchResult {
        val clean = query.trim()
        if (clean.isEmpty()) return IntegrationSearchResult()
        val dev = developerToken().takeIf { it.isNotBlank() } ?: return IntegrationSearchResult()
        val sf = storefront ?: "us"
        val count = limit.coerceIn(1, 25)
        val res = catalogGet("/v1/catalog/$sf/search?types=songs,albums,artists,playlists&limit=$count&term=${enc(clean)}", dev)
        if (!res.ok) return IntegrationSearchResult()
        val results = parse(res)["results"]?.jsonObject ?: return IntegrationSearchResult()

        val tracks = results["songs"]?.jsonObject?.array("data").orEmpty()
            .mapNotNull { parseAppleTrackItem(it.jsonObject, sf) }
        val albums = results["albums"]?.jsonObject?.array("data").orEmpty().mapNotNull { el ->
            val o = el.jsonObject
            val id = o.string("id") ?: return@mapNotNull null
            val attrs = o["attributes"]?.jsonObject ?: return@mapNotNull null
            IntegrationAlbum(
                id = id,
                name = attrs.string("name") ?: return@mapNotNull null,
                artist = attrs.string("artistName").orEmpty(),
                trackCount = (attrs["trackCount"] as? JsonPrimitive)?.intOrNull,
                releaseYear = attrs.string("releaseDate")?.take(4)?.takeIf { it.length == 4 },
                artworkUrl = attrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl),
                shareUrl = attrs.string("url") ?: "https://music.apple.com/$sf/album/$id",
            )
        }
        val artists = results["artists"]?.jsonObject?.array("data").orEmpty().mapNotNull { el ->
            val o = el.jsonObject
            val id = o.string("id") ?: return@mapNotNull null
            val attrs = o["attributes"]?.jsonObject ?: return@mapNotNull null
            IntegrationArtist(
                id = id,
                name = attrs.string("name") ?: return@mapNotNull null,
                genres = attrs.array("genreNames").orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
                artworkUrl = attrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl),
                shareUrl = attrs.string("url") ?: "https://music.apple.com/$sf/artist/$id",
            )
        }
        val playlists = results["playlists"]?.jsonObject?.array("data").orEmpty().mapNotNull { el ->
            val o = el.jsonObject
            val id = o.string("id") ?: return@mapNotNull null
            val attrs = o["attributes"]?.jsonObject ?: return@mapNotNull null
            IntegrationPlaylist(
                id = id,
                name = attrs.string("name") ?: return@mapNotNull null,
                description = attrs["description"]?.jsonObject?.string("standard"),
                ownerName = attrs.string("curatorName"),
                artworkUrl = attrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl),
                shareUrl = attrs.string("url") ?: "https://music.apple.com/$sf/playlist/$id",
            )
        }
        return IntegrationSearchResult(tracks = tracks, albums = albums, artists = artists, playlists = playlists)
    }

    override suspend fun personalizedShelves(): List<IntegrationShelf> {
        if (userToken == null) return emptyList()
        if (storefront == null) verifyAccount()
        val sf = storefront ?: "us"
        val shelves = mutableListOf<IntegrationShelf>()

        // 1. Apple Music Listen Now / Made For You shelves
        val recRes = apiWithRefresh("/v1/me/recommendations?limit=8")
        if (recRes.ok) {
            parse(recRes).array("data").orEmpty().forEach { el ->
                val group = el.jsonObject
                val id = group.string("id") ?: return@forEach
                val attrs = group["attributes"]?.jsonObject ?: return@forEach
                val title = attrs["title"]?.jsonObject?.string("stringForDisplay") ?: return@forEach
                val contents = group["relationships"]?.jsonObject?.get("contents")?.jsonObject?.array("data").orEmpty()
                val playlists = mutableListOf<IntegrationPlaylist>()
                val albums = mutableListOf<IntegrationAlbum>()
                contents.forEach { c ->
                    val item = c.jsonObject
                    val type = item.string("type").orEmpty()
                    val cid = item.string("id") ?: return@forEach
                    val cAttrs = item["attributes"]?.jsonObject ?: return@forEach
                    val cname = cAttrs.string("name") ?: return@forEach
                    val art = cAttrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl)
                    when {
                        "playlists" in type -> playlists += IntegrationPlaylist(
                            id = cid,
                            name = cname,
                            description = cAttrs["description"]?.jsonObject?.string("standard"),
                            ownerName = cAttrs.string("curatorName"),
                            artworkUrl = art,
                            shareUrl = cAttrs.string("url") ?: "https://music.apple.com/$sf/playlist/$cid",
                        )
                        "albums" in type -> albums += IntegrationAlbum(
                            id = cid,
                            name = cname,
                            artist = cAttrs.string("artistName").orEmpty(),
                            trackCount = (cAttrs["trackCount"] as? JsonPrimitive)?.intOrNull,
                            releaseYear = cAttrs.string("releaseDate")?.take(4)?.takeIf { it.length == 4 },
                            artworkUrl = art,
                            shareUrl = cAttrs.string("url") ?: "https://music.apple.com/$sf/album/$cid",
                        )
                    }
                }
                if (playlists.isNotEmpty() || albums.isNotEmpty()) {
                    shelves += IntegrationShelf(
                        id = "apple:rec:$id",
                        title = title,
                        kind = if (playlists.size >= albums.size) "playlists" else "albums",
                        playlists = playlists,
                        albums = albums,
                    )
                }
            }
        }

        // 2. Heavy Rotation
        val heavy = apiWithRefresh("/v1/me/history/heavy-rotation?limit=12")
        if (heavy.ok) {
            val albums = mutableListOf<IntegrationAlbum>()
            val playlists = mutableListOf<IntegrationPlaylist>()
            parse(heavy).array("data").orEmpty().forEach { el ->
                val item = el.jsonObject
                val type = item.string("type").orEmpty()
                val cid = item.string("id") ?: return@forEach
                val attrs = item["attributes"]?.jsonObject ?: return@forEach
                val cname = attrs.string("name") ?: return@forEach
                val art = attrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl)
                when {
                    "playlists" in type -> playlists += IntegrationPlaylist(
                        id = cid,
                        name = cname,
                        ownerName = attrs.string("curatorName"),
                        artworkUrl = art,
                        shareUrl = attrs.string("url") ?: "https://music.apple.com/$sf/playlist/$cid",
                    )
                    "albums" in type -> albums += IntegrationAlbum(
                        id = cid,
                        name = cname,
                        artist = attrs.string("artistName").orEmpty(),
                        artworkUrl = art,
                        shareUrl = attrs.string("url") ?: "https://music.apple.com/$sf/album/$cid",
                    )
                }
            }
            if (albums.isNotEmpty() || playlists.isNotEmpty()) {
                shelves += IntegrationShelf(
                    id = "apple:heavy_rotation",
                    title = "Heavy Rotation",
                    subtitle = "What you've been playing most on Apple Music",
                    kind = if (albums.size >= playlists.size) "albums" else "playlists",
                    albums = albums,
                    playlists = playlists,
                )
            }
        }

        // 3. Recently Played Tracks on Apple Music
        val recentTracks = listeningHistory(limit = 16).map { it.track }
            .distinctBy { it.id ?: "${it.title}|${it.artist}" }
        if (recentTracks.size >= 4) {
            shelves += IntegrationShelf(
                id = "apple:recently_played",
                title = "Recently Played",
                subtitle = "Jump back in from Apple Music",
                kind = "tracks",
                tracks = recentTracks,
            )
        }

        // 4. Apple Music Storefront Top Charts
        val dev = developerToken().takeIf { it.isNotBlank() }
        if (dev != null) {
            val chartRes = catalogGet("/v1/catalog/$sf/charts?types=songs&limit=15", dev)
            if (chartRes.ok) {
                val chartTracks = parse(chartRes)["results"]?.jsonObject
                    ?.get("songs")?.jsonObject
                    ?.array("data")?.firstOrNull()?.jsonObject
                    ?.array("data").orEmpty()
                    .mapNotNull { parseAppleTrackItem(it.jsonObject, sf) }
                if (chartTracks.size >= 4) {
                    shelves += IntegrationShelf(
                        id = "apple:charts",
                        title = "Apple Music Top Songs",
                        subtitle = "Popular in ${storefrontName ?: sf.uppercase()}",
                        kind = "tracks",
                        tracks = chartTracks,
                    )
                }
            }
        }
        return shelves
    }

    override suspend fun recommendations(
        seedTracks: List<String>,
        seedArtists: List<String>,
        limit: Int,
    ): List<IntegrationTrack> {
        if (userToken == null) return emptyList()
        val sf = storefront ?: "us"
        val dev = developerToken().takeIf { it.isNotBlank() } ?: return emptyList()
        val out = LinkedHashMap<String, IntegrationTrack>()

        val resolvedArtists = LinkedHashSet<String>()
        resolvedArtists += seedArtists.filter { it.isNotBlank() }

        // Resolve artist ids from seed tracks so track-seeded Smart Radio works natively on Apple Music
        for (songId in seedTracks.filter { it.all(Char::isDigit) }.take(2)) {
            val sRes = catalogGet("/v1/catalog/$sf/songs/$songId?include=artists", dev)
            if (sRes.ok) {
                parse(sRes).array("data")?.firstOrNull()?.jsonObject
                    ?.get("relationships")?.jsonObject
                    ?.get("artists")?.jsonObject
                    ?.array("data").orEmpty()
                    .mapNotNull { it.jsonObject.string("id") }
                    .forEach { resolvedArtists += it }
            }
        }

        // Expand via Apple Music's similar-artists view for genuine discovery
        val similarArtists = LinkedHashSet<String>()
        for (aid in resolvedArtists.take(2)) {
            val simRes = catalogGet("/v1/catalog/$sf/artists/$aid/view/similar-artists?limit=6", dev)
            if (simRes.ok) {
                parse(simRes).array("data").orEmpty()
                    .mapNotNull { it.jsonObject.string("id") }
                    .forEach { similarArtists += it }
            }
        }

        val targetArtists = (similarArtists + resolvedArtists).take(5)
        for (aid in targetArtists) {
            val res = catalogGet("/v1/catalog/$sf/artists/$aid/view/top-songs?limit=6", dev)
            if (!res.ok) continue
            parse(res).array("data").orEmpty().forEach { el ->
                parseAppleTrackItem(el.jsonObject, sf)?.let { t ->
                    if (t.id !in seedTracks) out.putIfAbsent(t.id ?: "${t.title}|${t.artist}", t)
                }
            }
            if (out.size >= limit) break
        }
        if (out.isEmpty()) {
            listeningHistory(limit = limit).forEach { entry ->
                val t = entry.track
                out.putIfAbsent(t.id ?: "${t.title}|${t.artist}", t)
            }
        }
        return out.values.take(limit.coerceIn(1, 50))
    }

    override suspend fun matchTrackLink(
        title: String,
        artists: List<String>,
        album: String?,
        durationMs: Long?,
        isrc: String?,
    ): String? {
        if (title.isBlank()) return null
        val dev = developerToken().takeIf { it.isNotBlank() } ?: return null
        val sf = storefront ?: "us"
        val query = TrackQuery(title = title, artists = artists, album = album, durationMs = durationMs, isrc = isrc)

        // 1. Exact ISRC catalog filter
        val cleanIsrc = isrc?.trim()?.takeIf { it.length >= 10 }
        if (cleanIsrc != null) {
            val res = catalogGet("/v1/catalog/$sf/songs?filter[isrc]=${enc(cleanIsrc)}", dev)
            if (res.ok) {
                val best = parse(res).array("data").orEmpty().firstOrNull()?.jsonObject
                val id = best?.string("id")
                val url = best?.get("attributes")?.jsonObject?.string("url")
                if (url != null) return url
                if (id != null) return shareUrlFor("song", id)
            }
        }

        // 2. Title + artist catalog search scored with TrackMatcher
        val term = "$title ${artists.firstOrNull().orEmpty()}".trim()
        val res = catalogGet("/v1/catalog/$sf/search?types=songs&limit=8&term=${enc(term)}", dev)
        if (!res.ok) return null
        val songs = parse(res)["results"]?.jsonObject?.get("songs")?.jsonObject?.array("data").orEmpty()
        var bestScore = 0f
        var bestUrl: String? = null
        for (el in songs) {
            val obj = el.jsonObject
            val id = obj.string("id") ?: continue
            val attrs = obj["attributes"]?.jsonObject ?: continue
            val candidate = CatalogTrack(
                id = id,
                title = attrs.string("name") ?: continue,
                artist = attrs.string("artistName").orEmpty(),
                album = attrs.string("albumName"),
                durationMs = (attrs["durationInMillis"] as? JsonPrimitive)?.longOrNull,
                isrc = attrs.string("isrc"),
            )
            val s = TrackMatcher.score(query, candidate)
            if (s > bestScore) {
                bestScore = s
                bestUrl = attrs.string("url") ?: shareUrlFor("song", id)
            }
        }
        return if (bestScore >= 0.72f) bestUrl else null
    }

    override suspend fun setTrackLiked(trackId: String, liked: Boolean): Boolean {
        if (userToken == null) return false
        val clean = trackId.removePrefix("apple:song:").removePrefix("apple:library-song:").trim()
        if (clean.isEmpty()) return false
        val path = "/v1/me/ratings/songs/$clean"
        return if (liked) {
            val body = buildJsonObject {
                put("type", "ratings")
                putJsonObject("attributes") { put("value", 1) }
            }.toString()
            apiMutate(path, "PUT", body).ok
        } else {
            apiMutate(path, "DELETE", null).ok
        }
    }

    override suspend fun createServicePlaylist(name: String, description: String?): IntegrationPlaylist? {
        if (userToken == null || name.isBlank()) return null
        val body = buildJsonObject {
            putJsonObject("attributes") {
                put("name", name.trim())
                description?.takeIf { it.isNotBlank() }?.let { put("description", it) }
            }
        }.toString()
        val res = apiMutate("/v1/me/library/playlists", "POST", body)
        if (!res.ok) return null
        val item = parse(res).array("data")?.firstOrNull()?.jsonObject ?: return null
        val id = item.string("id") ?: return null
        val attrs = item["attributes"]?.jsonObject
        return IntegrationPlaylist(
            id = id,
            name = attrs?.string("name") ?: name.trim(),
            description = attrs?.get("description")?.jsonObject?.string("standard"),
            shareUrl = "https://music.apple.com/library/playlist/$id",
            isEditable = true,
        )
    }

    override suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>): Boolean {
        if (userToken == null || playlistId.isBlank() || trackIds.isEmpty()) return false
        val body = buildJsonObject {
            put("data", buildJsonArray {
                trackIds.forEach { raw ->
                    val isLib = raw.startsWith("i.") || raw.startsWith("apple:library-song:")
                    val clean = raw.removePrefix("apple:song:").removePrefix("apple:library-song:").trim()
                    if (clean.isNotEmpty()) {
                        add(buildJsonObject {
                            put("id", clean)
                            put("type", if (isLib) "library-songs" else "songs")
                        })
                    }
                }
            })
        }.toString()
        return apiMutate("/v1/me/library/playlists/$playlistId/tracks", "POST", body).ok
    }

    private fun apiMutate(path: String, method: String, body: String?): HttpResponse {
        val first = rawApiMutate(path, method, body)
        if ((first.code == 401 || first.code == 403) && refreshDeveloperToken()) {
            return rawApiMutate(path, method, body)
        }
        return first
    }

    private fun rawApiMutate(path: String, method: String, body: String?): HttpResponse =
        runCatching {
            host.http(
                HttpRequest(
                    url = "https://amp-api.music.apple.com$path",
                    method = method,
                    headers = webHeaders + mapOf(
                        "Authorization" to "Bearer ${developerToken()}",
                        "Media-User-Token" to userToken.orEmpty(),
                        "Accept" to "application/json",
                    ),
                    body = body?.toByteArray(Charsets.UTF_8),
                    contentType = if (body != null) "application/json" else null,
                ),
            )
        }.getOrElse { HttpResponse(599, ByteArray(0)) }

    /**
     * Country-resilient Apple Music link resolver using the official Catalog API (with anonymous
     * or signed-in developer JWT) and automatic multi-storefront fallback + full track pagination.
     */
    override suspend fun resolveLink(url: String): ResolvedLinkResult? {
        val parsed = parseAppleUrl(url) ?: return null
        val devToken = developerToken().takeIf { it.isNotBlank() } ?: return null
        val storefronts = buildList {
            parsed.storefront?.let { add(it.lowercase()) }
            storefront?.let { add(it.lowercase()) }
            add("us")
            add("gb")
            add("jp")
        }.distinct()

        for (sf in storefronts) {
            val result = when (parsed.kind) {
                "song" -> resolveCatalogSong(sf, parsed.id, devToken)
                "album" -> resolveCatalogAlbum(sf, parsed.id, devToken)
                "playlist" -> resolveCatalogPlaylist(sf, parsed.id, devToken)
                else -> null
            }
            if (result != null && result.tracks.isNotEmpty()) return result
        }
        return null
    }

    internal data class ParsedAppleUrl(val storefront: String?, val kind: String, val id: String)

    internal fun parseAppleUrl(rawUrl: String): ParsedAppleUrl? {
        val trimmed = rawUrl.trim()
        val m = AppleUrlRegex.find(trimmed) ?: return null
        val sf = m.groupValues[1].takeIf { it.length == 2 }?.lowercase()
        val rawKind = m.groupValues[2].lowercase()
        val rawId = m.groupValues[3]
        // album link with ?i=123456 points to a single song on that album
        val songParam = AppleSongQueryRegex.find(trimmed)?.groupValues?.get(1)
        return if (rawKind == "album" && songParam != null) {
            ParsedAppleUrl(sf, "song", songParam)
        } else {
            ParsedAppleUrl(sf, rawKind, rawId)
        }
    }

    private fun resolveCatalogSong(sf: String, songId: String, devToken: String): ResolvedLinkResult? {
        val resp = catalogGet("/v1/catalog/$sf/songs/$songId", devToken)
        if (!resp.ok) return null
        val item = parse(resp).array("data")?.firstOrNull()?.jsonObject ?: return null
        val track = parseAppleTrackItem(item, sf) ?: return null
        return ResolvedLinkResult(
            kind = "track",
            id = songId,
            name = track.title,
            ownerName = track.artist.ifBlank { null },
            artworkUrl = track.artworkUrl,
            shareUrl = track.shareUrl ?: "https://music.apple.com/$sf/song/$songId",
            tracks = listOf(track),
        )
    }

    private fun resolveCatalogAlbum(sf: String, albumId: String, devToken: String): ResolvedLinkResult? {
        val resp = catalogGet("/v1/catalog/$sf/albums/$albumId?include=tracks", devToken)
        if (!resp.ok) return null
        val albumObj = parse(resp).array("data")?.firstOrNull()?.jsonObject ?: return null
        val attrs = albumObj["attributes"]?.jsonObject ?: return null
        val name = attrs.string("name") ?: "Apple Music album"
        val artist = attrs.string("artistName")
        val art = attrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl)
        val shareUrl = attrs.string("url") ?: "https://music.apple.com/$sf/album/$albumId"
        val tracksRel = albumObj["relationships"]?.jsonObject?.get("tracks")?.jsonObject
        val tracks = mutableListOf<IntegrationTrack>()
        tracksRel?.array("data").orEmpty().forEach { elem ->
            parseAppleTrackItem(elem.jsonObject, sf, fallbackAlbum = name, fallbackArt = art)?.let { tracks += it }
        }
        var next = tracksRel?.string("next")?.takeIf { it.startsWith("/v1/") }
        var pages = 0
        while (next != null && pages++ < 30) {
            val p = catalogGet(appendLimit(next, 100), devToken)
            if (!p.ok) break
            val pObj = parse(p)
            pObj.array("data").orEmpty().forEach { elem ->
                parseAppleTrackItem(elem.jsonObject, sf, fallbackAlbum = name, fallbackArt = art)?.let { tracks += it }
            }
            next = pObj.string("next")?.takeIf { it.startsWith("/v1/") }
        }
        if (tracks.isEmpty()) return null
        return ResolvedLinkResult(
            kind = "album",
            id = albumId,
            name = name,
            ownerName = artist,
            artworkUrl = art,
            shareUrl = shareUrl,
            tracks = tracks,
        )
    }

    private fun resolveCatalogPlaylist(sf: String, playlistId: String, devToken: String): ResolvedLinkResult? {
        val resp = catalogGet("/v1/catalog/$sf/playlists/$playlistId?include=tracks", devToken)
        if (!resp.ok) return null
        val plObj = parse(resp).array("data")?.firstOrNull()?.jsonObject ?: return null
        val attrs = plObj["attributes"]?.jsonObject ?: return null
        val name = attrs.string("name") ?: "Apple Music playlist"
        val curator = attrs.string("curatorName")
        val art = attrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl)
        val shareUrl = attrs.string("url") ?: "https://music.apple.com/$sf/playlist/$playlistId"
        val tracksRel = plObj["relationships"]?.jsonObject?.get("tracks")?.jsonObject
        val tracks = mutableListOf<IntegrationTrack>()
        tracksRel?.array("data").orEmpty().forEach { elem ->
            parseAppleTrackItem(elem.jsonObject, sf)?.let { tracks += it }
        }
        var next = tracksRel?.string("next")?.takeIf { it.startsWith("/v1/") }
        var pages = 0
        while (next != null && pages++ < 50 && tracks.size < 2_500) {
            val p = catalogGet(appendLimit(next, 100), devToken)
            if (!p.ok) break
            val pObj = parse(p)
            pObj.array("data").orEmpty().forEach { elem ->
                parseAppleTrackItem(elem.jsonObject, sf)?.let { tracks += it }
            }
            next = pObj.string("next")?.takeIf { it.startsWith("/v1/") }
        }
        if (tracks.isEmpty()) return null
        return ResolvedLinkResult(
            kind = "playlist",
            id = playlistId,
            name = name,
            ownerName = curator,
            artworkUrl = art,
            shareUrl = shareUrl,
            tracks = tracks,
        )
    }

    private fun resolveCatalogAlbumTracks(sf: String, albumId: String, albumName: String, albumArt: String?): List<IntegrationTrack> {
        val dev = developerToken().takeIf { it.isNotBlank() } ?: return emptyList()
        val resolved = resolveCatalogAlbum(sf, albumId, dev)
        return resolved?.tracks?.map {
            it.copy(album = it.album ?: albumName, artworkUrl = it.artworkUrl ?: albumArt)
        }.orEmpty()
    }

    private fun parseAppleTrackItem(
        item: JsonObject,
        sf: String,
        fallbackAlbum: String? = null,
        fallbackArt: String? = null,
    ): IntegrationTrack? {
        val attrs = item["attributes"]?.jsonObject ?: return null
        val title = attrs.string("name") ?: return null
        val catalogObj = item["relationships"]?.jsonObject
            ?.get("catalog")?.jsonObject
            ?.array("data")?.firstOrNull()?.jsonObject
        val catalogAttrs = catalogObj?.get("attributes")?.jsonObject
        val catalogId = catalogObj?.string("id")
            ?: attrs["playParams"]?.jsonObject?.string("catalogId")
            ?: item.string("id")?.takeIf { it.all(Char::isDigit) }
        val isrc = attrs.string("isrc") ?: catalogAttrs?.string("isrc")
        val art = attrs["artwork"]?.jsonObject?.string("url")?.let(::artworkUrl)
            ?: catalogAttrs?.get("artwork")?.jsonObject?.string("url")?.let(::artworkUrl)
            ?: fallbackArt
        val shareUrl = attrs.string("url")
            ?: catalogAttrs?.string("url")
            ?: catalogId?.let { "https://music.apple.com/$sf/song/$it" }
        return IntegrationTrack(
            id = catalogId ?: item.string("id"),
            title = title,
            artist = attrs.string("artistName").orEmpty(),
            album = attrs.string("albumName") ?: fallbackAlbum,
            durationMs = (attrs["durationInMillis"] as? JsonPrimitive)?.longOrNull,
            artworkUrl = art,
            shareUrl = shareUrl,
            isrc = isrc,
            addedAtMs = parseIsoMs(attrs.string("dateAdded")),
            sourceId = catalogId?.let { "apple:song:$it" },
        )
    }

    private fun forEachApiPage(firstPath: String, maxItems: Int, onItem: (JsonObject) -> Unit) {
        var next: String? = firstPath
        var pages = 0
        var count = 0
        while (next != null && pages++ < MaxApiPages && count < maxItems) {
            var response = apiWithRefresh(next)
            // Some Apple Music library endpoints reject include=catalog with 400 on certain accounts/tokens; retry cleanly without it.
            if (!response.ok && "&include=catalog" in next) {
                val stripped = next.replace("&include=catalog", "")
                response = apiWithRefresh(stripped)
            }
            if (!response.ok) return
            val page = parse(response)
            val data = page.array("data").orEmpty()
            for (elem in data) {
                onItem(elem.jsonObject)
                count++
                if (count >= maxItems) return
            }
            next = page.string("next")?.takeIf { it.startsWith("/v1/") }?.let { appendLimit(it, 100) }
        }
    }

    private fun appendLimit(path: String, limit: Int): String =
        if ("limit=" in path) path else path + (if ('?' in path) "&" else "?") + "limit=$limit"

    private fun catalogGet(path: String, devToken: String): HttpResponse =
        runCatching {
            host.http(
                HttpRequest(
                    "https://amp-api.music.apple.com$path",
                    headers = webHeaders + buildMap {
                        put("Authorization", "Bearer $devToken")
                        userToken?.let { put("Media-User-Token", it) }
                    },
                ),
            )
        }.getOrElse { HttpResponse(599, ByteArray(0)) }

    private fun apiWithRefresh(path: String): HttpResponse {
        val first = api(path)
        if ((first.code == 401 || first.code == 403) && refreshDeveloperToken()) {
            return api(path)
        }
        return first
    }

    // ---- finding and streaming a song ---------------------------------------------------------

    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult =
        diagnose(track, picks) {}

    override suspend fun diagnose(track: TrackQuery, picks: Map<String, String>, report: (DiagnosticStep) -> Unit): ResolveResult {
        val token = userToken ?: return ResolveResult.Unavailable("Sign in to Apple Music first").also {
            report(DiagnosticStep("Account", false, "Not signed in"))
        }
        if (storefront == null) {
            report(DiagnosticStep("Account", null, "Checking your account…"))
            val state = verifyAccount()
            if (state !is AccountState.SignedIn) {
                report(DiagnosticStep("Account", false, (state as? AccountState.Expired)?.reason ?: "Signed out"))
                return ResolveResult.Unavailable("Apple Music account isn't signed in")
            }
        }
        report(DiagnosticStep("Account", true, host.storage.get("account_label") ?: "Signed in"))

        val region = picks[ChoiceRegion]?.takeIf { it != RegionAuto } ?: storefront ?: "us"
        val quality = picks[ChoiceQuality] ?: OptionAac256
        val key = "$region|${track.title}|${track.artists.joinToString(",")}"
        val missedAt = misses[key]
        if (missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) {
            report(DiagnosticStep("Find the song", false, "Not on Apple Music"))
            return ResolveResult.NotFound("Not on Apple Music")
        }
        report(DiagnosticStep("Find the song", null, "Searching Apple Music ($region)…"))
        val ranked = matches[key]?.let { listOf(TrackMatcher.Scored(it, 1f)) } ?: match(track, region)
        if (ranked.isEmpty()) {
            misses[key] = System.currentTimeMillis()
            report(DiagnosticStep("Find the song", false, "No matching recording of “${track.title}” in $region"))
            return ResolveResult.NotFound("No matching recording on Apple Music")
        }
        val best = ranked.first()
        report(DiagnosticStep("Find the song", true, "${best.track.title} · ${best.track.artist}" +
            if (ranked.size > 1) " (${ranked.size} copies)" else ""))

        // apple's web playback stream, the one its web player uses in chrome, since the enhanced hls streams license fine but their audio is labelled with an all zero key id so widevine can't decrypt a sample, and the same recording's copies are tried in turn best match first
        report(DiagnosticStep("Stream", null, "Opening the stream…"))
        val nearEqual = ranked.filter { it.score >= best.score - 0.06f }.take(4)
        var lastProblem = "No stream for this song in $region"
        for (candidate in nearEqual) {
            when (val result = webPlaybackStream(candidate.track, quality, token, track)) {
                is StreamAttempt.Ok -> {
                    matches[key] = candidate.track
                    report(DiagnosticStep("Stream", true, result.detail))
                    return ResolveResult.Found(result.stream)
                }
                is StreamAttempt.Problem -> lastProblem = result.reason
            }
        }
        report(DiagnosticStep("Stream", false, lastProblem))
        return ResolveResult.Unavailable(lastProblem)
    }

    private sealed interface StreamAttempt {
        class Ok(val stream: SourceStream, val detail: String) : StreamAttempt
        class Problem(val reason: String) : StreamAttempt
    }

    // apple's web playback stream, aac 256 or he aac 64 for every song behind one widevine key whose real id the playlist names
    private fun webPlaybackStream(song: CatalogTrack, quality: String, token: String, track: TrackQuery): StreamAttempt {
        val body = buildJsonObject {
            put("salableAdamId", song.id)
            put("language", "en-US")
        }.toString().toByteArray()
        val response = host.http(
            HttpRequest(
                WebPlaybackUrl,
                method = "POST",
                headers = webHeaders + mapOf("Authorization" to "Bearer ${developerToken()}", "Media-User-Token" to token),
                body = body,
                contentType = "application/json",
            )
        )
        if (!response.ok) return StreamAttempt.Problem("Web playback answered ${response.code}")
        val answer = parse(response)
        val entry = answer.array("songList")?.firstOrNull()?.jsonObject
            ?: return StreamAttempt.Problem(answer.string("customerMessage") ?: "Web playback has no stream for this song")
        val assets = entry.array("assets").orEmpty().map { it.jsonObject }
        val wantedFlavor = if (quality == OptionHe64) "ctrp64" else "ctrp256"
        val asset = assets.firstOrNull { it.string("flavor")?.endsWith(wantedFlavor) == true }
            ?: assets.firstOrNull { it.string("flavor")?.contains("ctrp") == true }
            ?: return StreamAttempt.Problem("Web playback offers only ${assets.mapNotNull { it.string("flavor") }.joinToString()}")
        val url = asset.string("URL") ?: return StreamAttempt.Problem("Web playback stream has no address")
        val media = host.http(HttpRequest(url, headers = webHeaders))
        if (!media.ok) return StreamAttempt.Problem("Web playback playlist answered ${media.code}")
        val (keyUri, keyId) = AppleHls.legacyKey(media.text)
            ?: return StreamAttempt.Problem("Web playback stream has no Widevine key")
        val pssh = AppleHls.psshFor(keyId)
        val playlist = AppleHls.rewriteLegacy(media.text, url, keyUri, pssh)
        val key = AppleHls.WidevineKey(keyUri, pssh, keyId)
        val songId = song.id
        val flavor = asset.string("flavor").orEmpty()
        val label = when {
            flavor.endsWith("ctrp256") -> "AAC 256"
            flavor.endsWith("ctrp64") -> "HE-AAC 64"
            else -> "AAC"
        }
        return StreamAttempt.Ok(
            stream = SourceStream(
                url = "data:application/vnd.apple.mpegurl;base64," + Base64.getEncoder().encodeToString(playlist.toByteArray()),
                format = StreamFormat.Hls,
                drm = StreamDrm.Widevine(LicenseServer { acquireLicense(it, listOf(key), songId, token) }, listOf(pssh)),
                sourceLabel = "Apple Music",
                qualityLabel = label,
                matched = matched(song, track),
                // "32:ctrp64" is HE-AAC, which its container reads as plain AAC
                codec = if (flavor.endsWith("ctrp64")) "HE-AAC" else "AAC",
            ),
            detail = "$label · ${AppleHls.segmentCount(playlist)} segments",
        )
    }

    private fun matched(song: CatalogTrack, track: TrackQuery) = MatchedTrack(
        id = song.id,
        title = song.title,
        artist = song.artist,
        album = song.album,
        durationMs = song.durationMs,
        confidence = TrackMatcher.score(track, song),
    )

    private fun match(track: TrackQuery, region: String): List<TrackMatcher.Scored> {
        val isrc = track.isrc
        if (isrc != null) {
            val byIsrc = api("/v1/catalog/$region/songs?filter[isrc]=${enc(isrc)}")
            if (byIsrc.ok) {
                val songs = songsIn(parse(byIsrc).array("data"))
                if (songs.isNotEmpty()) return songs.map { TrackMatcher.Scored(it, 1f) }
            }
        }
        val term = "${TrackMatcher.core(track.title)} ${track.artists.firstOrNull().orEmpty()}".trim()
        val search = api("/v1/catalog/$region/search?term=${enc(term)}&types=songs&limit=15")
        if (!search.ok) throw IOException("Apple Music search answered ${search.code}")
        val songs = songsIn(parse(search).jsonObject["results"]?.jsonObject?.get("songs")?.jsonObject?.get("data") as? JsonArray)
        return TrackMatcher.ranked(track, songs)
    }

    private fun songsIn(data: JsonArray?): List<CatalogTrack> = data.orEmpty().mapNotNull { element ->
        val obj = element.jsonObject
        val a = obj["attributes"]?.jsonObject ?: return@mapNotNull null
        CatalogTrack(
            id = obj.string("id") ?: return@mapNotNull null,
            title = a.string("name") ?: return@mapNotNull null,
            artist = a.string("artistName").orEmpty(),
            album = a.string("albumName"),
            durationMs = (a["durationInMillis"] as? JsonPrimitive)?.longOrNull,
            isrc = a.string("isrc"),
        )
    }

    /** trades the CDM's challenge for a license, for whichever of the song's keys it's asking about */
    private fun acquireLicense(challenge: ByteArray, keys: List<AppleHls.WidevineKey>, songId: String, token: String): ByteArray {
        val key = keys.firstOrNull { challenge.indexOf(it.keyId) >= 0 } ?: keys.last()
        val body = buildJsonObject {
            put("challenge", Base64.getEncoder().encodeToString(challenge))
            put("key-system", "com.widevine.alpha")
            put("uri", key.uri)
            put("adamId", songId)
            put("isLibrary", false)
            put("user-initiated", true)
        }.toString().toByteArray()
        val response = host.http(
            HttpRequest(
                LicenseUrl,
                method = "POST",
                headers = webHeaders + mapOf(
                    "Authorization" to "Bearer ${developerToken()}",
                    "Media-User-Token" to token,
                ),
                body = body,
                contentType = "application/json",
            )
        )
        if (!response.ok) throw IOException("Apple's license server answered ${response.code}")
        val answer = parse(response)
        val status = (answer["status"] as? JsonPrimitive)?.intOrNull
        val license = answer.string("license")
        if (status != 0 || license == null) {
            val message = answer.string("customerMessage") ?: "status $status"
            if (status == -1002) host.storage.set("expired", message)
            throw IOException("Apple refused the license: $message")
        }
        return Base64.getDecoder().decode(license)
    }

    // ---- HTTP ----------------------------------------------------------------------------------

    private fun api(path: String): HttpResponse = host.http(
        HttpRequest(
            "https://amp-api.music.apple.com$path",
            headers = webHeaders + buildMap {
                put("Authorization", "Bearer ${developerToken()}")
                put("Accept", "application/json")
                userToken?.let { put("Media-User-Token", it) }
            },
        )
    )

    /** the web player's developer token: the one seen at sign-in while it lasts, then the page's current one */
    private fun developerToken(): String {
        capturedDeveloperToken?.takeIf { jwtExpiryMs(it) > System.currentTimeMillis() + 60_000 }?.let { return it }
        refreshDeveloperToken()
        return capturedDeveloperToken ?: ""
    }

    /** reads the token the web player ships in its main script */
    private fun refreshDeveloperToken(): Boolean {
        val page = runCatching { host.http(HttpRequest("https://music.apple.com/us/browse", headers = webHeaders)) }.getOrNull()
            ?.takeIf { it.ok } ?: return false
        val scripts = Regex("""/assets/index(?:-legacy)?[~-][a-zA-Z0-9_-]+\.js""").findAll(page.text).map { it.value }.distinct()
        for (path in scripts) {
            val script = runCatching { host.http(HttpRequest("https://music.apple.com$path", headers = webHeaders)) }.getOrNull()
                ?.takeIf { it.ok } ?: continue
            val token = Regex("""eyJ[a-zA-Z0-9_-]+\.eyJ[a-zA-Z0-9_-]+\.[a-zA-Z0-9_-]+""").findAll(script.text)
                .map { it.value }
                .filter { jwtExpiryMs(it) > System.currentTimeMillis() }
                .sortedByDescending { jwtPayload(it)?.contains("AMPWebPlay") == true }
                .firstOrNull()
            if (token != null) {
                capturedDeveloperToken = token
                return true
            }
        }
        return false
    }

    private fun parse(response: HttpResponse): JsonObject =
        runCatching { json.parseToJsonElement(response.text).jsonObject }.getOrElse { JsonObject(emptyMap()) }

    private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.array(name: String): JsonArray? = this[name] as? JsonArray
    /** the object, or an empty one: Apple leaves fields out freely */
    private val JsonElement.jsonObject: JsonObject get() = this as? JsonObject ?: JsonObject(emptyMap())

    private fun enc(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun artworkUrl(template: String): String =
        template.replace("{w}", "600").replace("{h}", "600").replace("{c}", "bb").replace("{f}", "jpg")

    private fun parseIsoMs(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()
    }

    companion object {
        const val Id = ServiceIds.APPLE_MUSIC
        const val LibrarySongsId = "apple:library-songs"
        const val ChoiceQuality = "quality"
        const val ChoiceRegion = "region"
        const val RegionAuto = "auto"
        const val OptionAac256 = "aac256"
        const val OptionHe64 = "he64"

        private const val MaxApiPages = 200
        private const val LicenseUrl = "https://play.itunes.apple.com/WebObjects/MZPlay.woa/wa/acquireWebPlaybackLicense"
        private const val WebPlaybackUrl = "https://play.itunes.apple.com/WebObjects/MZPlay.woa/wa/webPlayback"

        internal val AppleUrlRegex = Regex(
            """(?:music|geo\.music|beta\.music|classical\.music|itunes)\.apple\.com/(?:([a-zA-Z]{2})/)?(playlist|album|song)/(?:[^/?#]+/)?(pl\.[A-Za-z0-9._-]+|\d+)""",
            RegexOption.IGNORE_CASE,
        )
        private val AppleSongQueryRegex = Regex("""[?&]i=(\d+)""")

        val FavoriteSongsNames: Set<String> = AppleMusicFavorites.Names

        fun isFavoriteSongsPlaylist(attributes: JsonObject): Boolean =
            AppleMusicFavorites.isFavoriteSongs(
                name = (attributes["name"] as? JsonPrimitive)?.contentOrNull,
                explicitFlag = (attributes["isFavoriteSongs"] as? JsonPrimitive)?.booleanOrNull,
            )

        private val Regions = listOf(
            "us" to "United States", "gb" to "United Kingdom", "jp" to "Japan", "kr" to "South Korea",
            "id" to "Indonesia", "sg" to "Singapore", "my" to "Malaysia", "ph" to "Philippines", "th" to "Thailand",
            "in" to "India", "au" to "Australia", "ca" to "Canada", "de" to "Germany", "fr" to "France",
            "br" to "Brazil", "mx" to "Mexico",
        )
        private const val MissMemoryMs = 30L * 60 * 1000

        /** Apple turns non-browser clients away; the web player's own headers */
        private val webHeaders = mapOf(
            "Origin" to "https://music.apple.com",
            "Referer" to "https://music.apple.com/",
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36",
        )

        internal fun jwtPayload(token: String): String? = runCatching {
            String(Base64.getUrlDecoder().decode(token.split(".")[1]), Charsets.UTF_8)
        }.getOrNull()

        internal fun jwtExpiryMs(token: String): Long =
            jwtPayload(token)?.let { Regex(""""exp":(\d+)""").find(it)?.groupValues?.get(1)?.toLongOrNull() }?.times(1000) ?: 0L
    }
}
