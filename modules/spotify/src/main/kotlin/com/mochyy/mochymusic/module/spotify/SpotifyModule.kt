package com.mochyy.mochymusic.module.spotify

import com.mochyy.mochymusic.module.AccountState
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
import com.mochyy.mochymusic.module.IntegrationTopStats
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.LicenseServer
import com.mochyy.mochymusic.module.MatchedTrack
import com.mochyy.mochymusic.module.ModuleChoice
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleInfo
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.ResolvedLinkResult
import com.mochyy.mochymusic.module.ServiceHeaders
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.math.BigInteger
import java.net.URLEncoder
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Separate Spotify integration & audio source module.
 * Provides persistent encrypted sign-in, Widevine AAC 256/128 streaming, catalog search,
 * Made For You / personalized recommendations & custom algorithm feeds, Wrapped-style top stats,
 * playlists, saved albums, listening history, exact track link matching/copy, link resolution,
 * two-way likes/playlist writes, and Canvas session sharing.
 */
class SpotifyModule : SourceModule, ServiceIntegrationModule {

    override val info = ModuleInfo(
        id = Id,
        name = "Spotify",
        version = "2.0",
        description = "Full Spotify client module: Widevine audio streaming, Search, Made For You recommendations, Top Stats, playlists, albums, history, links, and Canvas",
    )

    override val adds: Set<ModuleFeature> = setOf(ModuleFeature.AudioSource, ModuleFeature.Integration)

    override val integrationCapabilities: Set<IntegrationCapability> = setOf(
        IntegrationCapability.Playlists,
        IntegrationCapability.Albums,
        IntegrationCapability.LikedSongs,
        IntegrationCapability.History,
        IntegrationCapability.LinkCopy,
        IntegrationCapability.LinkResolve,
        IntegrationCapability.Canvas,
        IntegrationCapability.Playback,
        IntegrationCapability.Search,
        IntegrationCapability.Recommendations,
        IntegrationCapability.TopStats,
        IntegrationCapability.MadeForYou,
        IntegrationCapability.Radio,
        IntegrationCapability.WriteLibrary,
        IntegrationCapability.WritePlaylists,
    )

    override val choices: List<ModuleChoice> = listOf(
        ModuleChoice(
            id = ChoiceQuality,
            label = "Stream",
            options = listOf(
                StreamOption(OptionAac256, "AAC 256", "Spotify web player high quality (Premium)"),
                StreamOption(OptionAac128, "AAC 128", "Standard stereo stream (works on Free & metered networks)"),
            ),
        ),
        ModuleChoice(
            id = ChoiceMarket,
            label = "Market",
            options = listOf(StreamOption(MarketAuto, "Your account's", "Searches and resolves using your Spotify account's region")) +
                Markets.map { (code, name) -> StreamOption(code, name, "Uses the $name catalog for search & matching") },
        ),
    )

    override val signIn = SignInSpec(
        startUrl = "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F",
        origins = listOf(
            "https://accounts.spotify.com",
            "https://open.spotify.com",
            "https://www.spotify.com",
            "https://spotify.com",
            "https://challenge.spotify.com",
            "https://api.spotify.com",
            "https://api-partner.spotify.com",
        ),
        sessionOrigins = setOf("https://open.spotify.com"),
        desktopSite = false,
        title = "Sign in to Spotify",
        subtitle = "Sync playlists, albums, history & links",
    )

    private lateinit var host: ModuleHost
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val anonymousTokens = ConcurrentHashMap.newKeySet<String>()
    private val pathfinderQueries = ConcurrentHashMap<String, SavedQuery>()
    private val matchCache = ConcurrentHashMap<String, CatalogTrack>()
    private val missCache = ConcurrentHashMap<String, Long>()
    @Volatile private var cachedAnonToken: String? = null
    @Volatile private var cachedAnonExpiryMs: Long = 0L
    @Volatile private var cachedLicenseUrl: String? = null

    @Serializable
    internal data class SavedQuery(
        val name: String,
        val hash: String,
        val url: String = "https://api-partner.spotify.com/pathfinder/v2/query",
        val post: Boolean = true,
        val guessed: Boolean = false,
    )

    override fun attach(host: ModuleHost) {
        this.host = host
        loadSavedQueries()
    }

    // ---- persisted encrypted credentials -------------------------------------------------------

    private var accessToken: String?
        get() = host.storage.get(KeyAccessToken)
        set(value) = host.storage.set(KeyAccessToken, value)

    private var spDc: String?
        get() = host.storage.get(KeySpDc)
        set(value) = host.storage.set(KeySpDc, value)

    private var clientToken: String?
        get() = host.storage.get(KeyClientToken)
        set(value) = host.storage.set(KeyClientToken, value)

    private var clientId: String?
        get() = host.storage.get(KeyClientId)
        set(value) = host.storage.set(KeyClientId, value)

    private var clientVersion: String?
        get() = host.storage.get(KeyClientVersion)
        set(value) = host.storage.set(KeyClientVersion, value)

    private var appPlatform: String?
        get() = host.storage.get(KeyAppPlatform)
        set(value) = host.storage.set(KeyAppPlatform, value)

    private var appVersion: String?
        get() = host.storage.get(KeyAppVersion)
        set(value) = host.storage.set(KeyAppVersion, value)

    private var tokenVerified: Boolean
        get() = host.storage.get(KeyVerified) == "1"
        set(value) = host.storage.set(KeyVerified, if (value) "1" else null)

    override fun accountState(): AccountState = when {
        accessToken == null && spDc == null -> AccountState.SignedOut
        host.storage.get(KeyExpired) != null -> AccountState.Expired(host.storage.get(KeyExpired)!!)
        else -> AccountState.SignedIn(host.storage.get(KeyAccountLabel) ?: "Signed in")
    }

    override fun profile(): IntegrationProfile? {
        if (accountState() !is AccountState.SignedIn) return null
        return IntegrationProfile(
            displayName = host.storage.get(KeyProfileName),
            handle = host.storage.get(KeyProfileHandle),
            avatarUrl = host.storage.get(KeyProfileAvatar),
            region = host.storage.get(KeyProfileRegion),
            planLabel = host.storage.get(KeyProfilePlan),
            profileUrl = host.storage.get(KeyProfileUrl),
        )
    }

    override fun onSignInHeader(name: String, value: String, url: String): Boolean {
        val trimmed = value.trim()
        when (name.trim().lowercase()) {
            "authorization" -> {
                if (!trimmed.startsWith("Bearer ", ignoreCase = true)) return false
                val token = trimmed.substring(7).trim()
                if (token.length < 20 || token in anonymousTokens) return false
                accessToken = token
                host.storage.set(KeyExpired, null)
            }
            "client-token" -> if (trimmed.isNotBlank()) clientToken = trimmed
            "app-platform" -> if (trimmed.isNotBlank()) appPlatform = trimmed
            "spotify-app-version" -> if (trimmed.isNotBlank()) appVersion = trimmed
            HeaderSpotifyCookie -> {
                if (trimmed.length >= 16) {
                    spDc = trimmed
                    host.storage.set(KeyExpired, null)
                }
            }
            HeaderSpotifyToken -> {
                val obj = parseObj(trimmed) ?: return false
                obj.str("clientId")?.takeIf { it.isNotBlank() }?.let { clientId = it }
                obj.str("clientVersion")?.takeIf { it.isNotBlank() }?.let { clientVersion = it }
                val tok = obj.str("token")?.trim()?.takeIf { it.length >= 20 }
                val anon = (obj["anonymous"] as? JsonPrimitive)?.booleanOrNull
                if (tok != null) {
                    if (anon == true) {
                        anonymousTokens += tok
                        if (accessToken == tok) accessToken = null
                        return false
                    }
                    anonymousTokens.remove(tok)
                    accessToken = tok
                    host.storage.set(KeyExpired, null)
                    if (anon == false) tokenVerified = true
                }
            }
            HeaderWebPlayerQuery -> {
                val obj = parseObj(trimmed) ?: return false
                val qName = obj.str("name") ?: return false
                val hash = obj.str("hash") ?: return false
                val qUrl = obj.str("url")?.takeIf { it.startsWith("https://") }
                    ?: "https://api-partner.spotify.com/pathfinder/v2/query"
                val post = (obj["post"] as? JsonPrimitive)?.booleanOrNull ?: true
                val guessed = (obj["guessed"] as? JsonPrimitive)?.booleanOrNull ?: false
                val existing = pathfinderQueries[qName]
                if (existing == null || (existing.guessed && !guessed)) {
                    pathfinderQueries[qName] = SavedQuery(qName, hash, qUrl, post, guessed)
                    persistSavedQueries()
                }
            }
        }
        return (tokenVerified && accessToken != null) || (spDc != null && accessToken != null)
    }

    override suspend fun verifyAccount(): AccountState {
        if (accessToken == null && spDc == null) return AccountState.SignedOut
        if (accessToken == null) refreshAccessTokenFromCookie()

        var me = webApiGet("$ApiBase/me", retryRefresh = true)
        if (me != null && me.ok) {
            val obj = parseObj(me.text)
            val id = obj?.str("id")
            if (id != null) {
                val displayName = obj.str("display_name")?.takeIf { it.isNotBlank() } ?: id
                val avatar = largestImage(obj["images"] as? JsonArray)
                val region = obj.str("country")?.uppercase()
                val plan = obj.str("product")?.replaceFirstChar { it.uppercase() }
                val profileUrl = obj.obj("external_urls")?.str("spotify") ?: "https://open.spotify.com/user/$id"
                saveProfile(displayName, id, avatar, region, plan, profileUrl)
                return AccountState.SignedIn(formatAccountLabel(displayName, region, plan))
            }
        }

        // fallback: Pathfinder profileAttributes when Web API /me is restricted on web tokens
        val pfProfile = queryPathfinderProfile()
        if (pfProfile != null) {
            saveProfile(
                displayName = pfProfile.displayName ?: "Spotify",
                handle = pfProfile.handle,
                avatar = pfProfile.avatarUrl,
                region = pfProfile.region,
                plan = pfProfile.planLabel,
                profileUrl = pfProfile.profileUrl,
            )
            return AccountState.SignedIn(formatAccountLabel(pfProfile.displayName ?: "Spotify", pfProfile.region, pfProfile.planLabel))
        }

        // final check: try Pathfinder libraryV* to verify session is genuinely signed in
        val libQuery = bestLibraryQuery()
        if (libQuery != null) {
            val page = runPathfinder(libQuery, defaultLibraryVariables(offset = 0, limit = 1))
            if (page?.path("data", "me") is JsonObject) {
                val label = host.storage.get(KeyAccountLabel) ?: "Signed in"
                host.storage.set(KeyAccountLabel, label)
                host.storage.set(KeyExpired, null)
                tokenVerified = true
                return AccountState.SignedIn(label)
            }
        }

        if (me?.code == 401 || me?.code == 403) {
            host.storage.set(KeyExpired, "Spotify signed this session out")
            return AccountState.Expired("Spotify signed this session out")
        }
        return if (tokenVerified && (accessToken != null || spDc != null)) {
            AccountState.SignedIn(host.storage.get(KeyAccountLabel) ?: "Signed in")
        } else {
            AccountState.Expired("Spotify didn't confirm sign-in")
        }
    }

    override fun signOut() {
        AllStorageKeys.forEach { host.storage.set(it, null) }
        anonymousTokens.clear()
        pathfinderQueries.clear()
        matchCache.clear()
        missCache.clear()
        cachedLicenseUrl = null
    }

    override fun trimMemory() {
        cachedAnonToken = null
        cachedAnonExpiryMs = 0L
        anonymousTokens.clear()
        matchCache.clear()
        missCache.clear()
        cachedLicenseUrl = null
    }

    // ---- Widevine audio streaming (SourceModule) -----------------------------------------------

    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult =
        resolveInternal(track, picks) {}

    override suspend fun diagnose(
        track: TrackQuery,
        picks: Map<String, String>,
        report: (DiagnosticStep) -> Unit,
    ): ResolveResult = resolveInternal(track, picks, report)

    private fun resolveInternal(
        track: TrackQuery,
        picks: Map<String, String>,
        report: (DiagnosticStep) -> Unit,
    ): ResolveResult {
        val token = ensureToken()
            ?: return ResolveResult.Unavailable("Sign in to Spotify to stream")
        val qualityPick = picks[ChoiceQuality] ?: OptionAac256
        val market = picks[ChoiceMarket]?.takeIf { it != MarketAuto && it.length == 2 }?.uppercase()
            ?: host.storage.get(KeyProfileRegion)?.takeIf { it.length == 2 }?.uppercase()
            ?: "US"

        report(DiagnosticStep("Search", null, "Searching Spotify ($market) for \"${track.title}\"…"))
        val matched = matchCatalogTrack(track, market)
        if (matched == null) {
            report(DiagnosticStep("Search", false, "No matching Spotify track for \"${track.title}\""))
            return ResolveResult.NotFound("Not found on Spotify")
        }
        val confidence = TrackMatcher.score(track, matched)
        report(DiagnosticStep("Search", true, "${matched.title} — ${matched.artist} (${(confidence * 100).toInt()}%)"))

        val gidHex = base62ToHexGid(matched.id)
            ?: return ResolveResult.Unavailable("Invalid Spotify track ID")

        report(DiagnosticStep("Metadata", null, "Requesting Spotify stream files…"))
        val meta = fetchTrackMetadata(gidHex, token)
        if (meta == null) {
            report(DiagnosticStep("Metadata", false, "Spotify track metadata unavailable"))
            return ResolveResult.Unavailable("Spotify couldn't load track metadata")
        }

        val preferHigh = qualityPick != OptionAac128 && !host.storage.get(KeyProfilePlan).equals("free", ignoreCase = true)
        val pickedFile = pickAudioFile(meta, preferHigh)
        if (pickedFile == null) {
            report(DiagnosticStep("Metadata", false, "No Widevine MP4 audio file available for this track"))
            return ResolveResult.Unavailable("No playable MP4 stream on Spotify for this track")
        }
        val (fileId, formatName) = pickedFile
        val is256 = "256" in formatName
        val qualityLabel = if (is256) "AAC 256" else "AAC 128"
        report(DiagnosticStep("Metadata", true, "$formatName ($qualityLabel)"))

        report(DiagnosticStep("Stream", null, "Resolving Spotify audio CDN…"))
        val cdnUrl = resolveStorageUrl(fileId, token)
        if (cdnUrl == null) {
            report(DiagnosticStep("Stream", false, "Spotify storage-resolve returned no CDN URL"))
            return ResolveResult.Unavailable("Couldn't resolve Spotify stream URL")
        }
        report(DiagnosticStep("Stream", true, "Resolved $qualityLabel audio stream"))

        val pssh = fetchSeektablePssh(fileId)
        val licenseUrl = resolveLicenseUrl(token)
        val license = LicenseServer { challenge -> acquireWidevineLicense(licenseUrl, challenge) }

        return ResolveResult.Found(
            SourceStream(
                url = cdnUrl,
                format = StreamFormat.Progressive,
                headers = mapOf(
                    "Origin" to "https://open.spotify.com",
                    "Referer" to "https://open.spotify.com/",
                    "User-Agent" to DesktopUserAgent,
                ),
                drm = StreamDrm.Widevine(license, listOfNotNull(pssh)),
                sourceLabel = "Spotify",
                qualityLabel = qualityLabel,
                matched = MatchedTrack(
                    id = matched.id,
                    title = matched.title,
                    artist = matched.artist,
                    album = matched.album,
                    durationMs = matched.durationMs,
                    confidence = confidence,
                ),
                codec = "AAC",
                sampleRateHz = 44_100,
            ),
        )
    }

    private fun matchCatalogTrack(query: TrackQuery, market: String): CatalogTrack? {
        val cacheKey = "${query.isrc.orEmpty()}|${query.title.lowercase()}|${query.artists.joinToString(",").lowercase()}|$market"
        matchCache[cacheKey]?.let { return it }
        missCache[cacheKey]?.let { if (System.currentTimeMillis() - it < MissTtlMs) return null }

        val candidates = mutableListOf<CatalogTrack>()
        // 1. Exact ISRC lookup when available
        val isrc = query.isrc?.trim()?.takeIf { it.length >= 10 }
        if (isrc != null) {
            val isrcRes = webApiGetJson("$ApiBase/search?q=${enc("isrc:$isrc")}&type=track&limit=5&market=$market")
            (isrcRes?.path("tracks", "items") as? JsonArray).orEmpty().forEach { elem ->
                (elem as? JsonObject)?.toCatalogTrack()?.let { candidates += it }
            }
        }
        // 2. Title + lead artist search
        if (candidates.isEmpty()) {
            val leadArtist = query.artists.firstOrNull().orEmpty()
            val cleanTitle = query.title.replace(Regex("""\s*[\[(].*?[\])]"""), "").trim().ifBlank { query.title }
            val q = "$cleanTitle $leadArtist".trim()
            val searchRes = webApiGetJson("$ApiBase/search?q=${enc(q)}&type=track&limit=10&market=$market")
            (searchRes?.path("tracks", "items") as? JsonArray).orEmpty().forEach { elem ->
                (elem as? JsonObject)?.toCatalogTrack()?.let { candidates += it }
            }
        }

        val best = candidates.maxByOrNull { TrackMatcher.score(query, it) }
        val score = best?.let { TrackMatcher.score(query, it) } ?: 0f
        if (best != null && (score >= 0.72f || (isrc != null && score >= 0.50f))) {
            if (matchCache.size > 512) matchCache.clear()
            matchCache[cacheKey] = best
            return best
        }
        if (missCache.size > 512) missCache.clear()
        missCache[cacheKey] = System.currentTimeMillis()
        return null
    }

    private fun fetchTrackMetadata(gidHex: String, initialToken: String): JsonObject? {
        val ct = ensureClientToken()
        val urls = listOf(
            "https://spclient.wg.spotify.com/metadata/4/track/$gidHex?market=from_token",
            "https://gue1-spclient.spotify.com/metadata/4/track/$gidHex?market=from_token",
            "https://gew1-spclient.spotify.com/metadata/4/track/$gidHex?market=from_token",
        )
        var token = initialToken
        var refreshed = false
        for (url in urls) {
            val res = spclientGet(url, token, ct)
            if (res.code == 401 && !refreshed && refreshAccessTokenFromCookie()) {
                refreshed = true
                token = accessToken ?: return null
                val retry = spclientGet(url, token, ensureClientToken())
                if (retry.ok) return parseObj(retry.text)
            }
            if (res.ok) return parseObj(res.text)
        }
        return null
    }

    private fun pickAudioFile(meta: JsonObject, preferHigh: Boolean): Pair<String, String>? {
        val files = mutableListOf<JsonObject>()
        (meta["file"] as? JsonArray).orEmpty().mapNotNullTo(files) { it as? JsonObject }
        (meta["alternative"] as? JsonArray).orEmpty().forEach { alt ->
            ((alt as? JsonObject)?.get("file") as? JsonArray).orEmpty().mapNotNullTo(files) { it as? JsonObject }
        }
        val priority = if (preferHigh) {
            listOf("MP4_256", "MP4_256_DUAL", "MP4_128", "MP4_128_DUAL")
        } else {
            listOf("MP4_128", "MP4_128_DUAL", "MP4_256", "MP4_256_DUAL")
        }
        for (wanted in priority) {
            val match = files.firstOrNull { it.str("format").equals(wanted, ignoreCase = true) }
            val fileId = match?.str("file_id")?.takeIf { it.isNotBlank() }
            if (fileId != null) return fileId to wanted
        }
        return null
    }

    private fun resolveStorageUrl(fileId: String, token: String): String? {
        val ct = ensureClientToken()
        val query = "storage-resolve/v2/files/audio/interactive/11/$fileId?version=10000000&product=9&platform=39&alt=json"
        val hosts = listOf(
            "https://gue1-spclient.spotify.com/$query",
            "https://gew1-spclient.spotify.com/$query",
            "https://spclient.wg.spotify.com/$query",
        )
        for (url in hosts) {
            val res = spclientGet(url, token, ct)
            if (!res.ok) continue
            val obj = parseObj(res.text) ?: continue
            val cdn = (obj["cdnurl"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .firstOrNull { it.startsWith("https://") }
            if (cdn != null) return cdn
        }
        return null
    }

    private fun fetchSeektablePssh(fileId: String): ByteArray? {
        val res = runCatching {
            host.http(
                HttpRequest(
                    url = "https://seektables.scdn.co/seektable/$fileId.json",
                    headers = mapOf("Accept" to "application/json", "User-Agent" to DesktopUserAgent),
                ),
            )
        }.getOrNull() ?: return null
        if (!res.ok) return null
        val psshB64 = parseObj(res.text)?.str("pssh")?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { Base64.getDecoder().decode(psshB64) }.getOrNull()
    }

    private fun resolveLicenseUrl(token: String): String {
        cachedLicenseUrl?.let { return it }
        val ct = ensureClientToken()
        val res = spclientGet(
            "https://spclient.wg.spotify.com/melody/v1/license_url?keysystem=com.widevine.alpha&mediatype=audio&sdk_name=harmony&sdk_version=4.43.0",
            token,
            ct,
        )
        val url = if (res.ok) parseObj(res.text)?.str("url")?.takeIf { it.startsWith("https://") } else null
        return (url ?: DefaultWidevineLicenseUrl).also { cachedLicenseUrl = it }
    }

    private fun acquireWidevineLicense(licenseUrl: String, challenge: ByteArray): ByteArray {
        val token = ensureToken() ?: throw IOException("Spotify session expired")
        val ct = ensureClientToken()
        val first = postWidevine(licenseUrl, token, ct, challenge)
        if (first.ok && first.body.isNotEmpty()) return first.body
        if (first.code == 401 && refreshAccessTokenFromCookie()) {
            val fresh = accessToken ?: throw IOException("Spotify signed you out")
            val retry = postWidevine(licenseUrl, fresh, ensureClientToken(), challenge)
            if (retry.ok && retry.body.isNotEmpty()) return retry.body
            if (retry.code == 401 || retry.code == 403) {
                host.storage.set(KeyExpired, "Spotify signed this session out")
            }
            throw IOException("Spotify Widevine license failed (${retry.code})")
        }
        if (first.code == 401 || first.code == 403) {
            host.storage.set(KeyExpired, "Spotify signed this session out")
        }
        throw IOException("Spotify Widevine license failed (${first.code})")
    }

    private fun postWidevine(url: String, token: String, clientTok: String?, challenge: ByteArray): HttpResponse =
        runCatching {
            host.http(
                HttpRequest(
                    url = url,
                    method = "POST",
                    headers = buildMap {
                        put("Authorization", "Bearer $token")
                        put("Origin", "https://open.spotify.com")
                        put("Referer", "https://open.spotify.com/")
                        put("User-Agent", DesktopUserAgent)
                        clientTok?.let { put("client-token", it) }
                    },
                    body = challenge,
                    contentType = "application/octet-stream",
                ),
            )
        }.getOrElse { HttpResponse(599, ByteArray(0)) }

    private fun spclientGet(url: String, token: String, clientTok: String?): HttpResponse =
        runCatching {
            host.http(
                HttpRequest(
                    url = url,
                    headers = buildMap {
                        put("Authorization", "Bearer $token")
                        put("Accept", "application/json")
                        put("Origin", "https://open.spotify.com")
                        put("Referer", "https://open.spotify.com/")
                        put("User-Agent", DesktopUserAgent)
                        clientTok?.let { put("client-token", it) }
                        appPlatform?.let { put("app-platform", it) }
                        appVersion?.let { put("spotify-app-version", it) }
                    },
                ),
            )
        }.getOrElse { HttpResponse(599, ByteArray(0)) }

    private fun JsonObject.toCatalogTrack(): CatalogTrack? {
        if (str("type") == "episode") return null
        val id = str("id") ?: return null
        val title = str("name") ?: return null
        val artist = (this["artists"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.str("name") }
            .joinToString(", ")
        val albumObj = obj("album")
        return CatalogTrack(
            id = id,
            title = title,
            artist = artist,
            album = albumObj?.str("name"),
            durationMs = num("duration_ms"),
            isrc = obj("external_ids")?.str("isrc"),
        )
    }

    // ---- search, personalized shelves, custom algorithm, top stats & two-way writes ------------

    override suspend fun search(query: String, limit: Int): IntegrationSearchResult {
        val clean = query.trim()
        if (clean.isEmpty()) return IntegrationSearchResult()
        val token = ensureToken() ?: fetchAnonymousWebToken() ?: return IntegrationSearchResult()
        val count = limit.coerceIn(1, 30)

        for (market in candidateMarkets()) {
            val res = httpGetWithToken(
                "$ApiBase/search?q=${enc(clean)}&type=track,album,artist,playlist&limit=$count&market=$market",
                token,
            )
            if (!res.ok) {
                if (res.code == 401) break
                continue
            }
            val root = parseObj(res.text) ?: continue
            val tracks = (root.path("tracks", "items") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let { o -> parseWebApiTrack(o) } }
            val albums = (root.path("albums", "items") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let(::parseWebApiAlbum) }
            val artists = (root.path("artists", "items") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let(::parseWebApiArtist) }
            val playlists = (root.path("playlists", "items") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let(::parseWebApiPlaylist) }
            return IntegrationSearchResult(
                tracks = tracks,
                albums = albums,
                artists = artists,
                playlists = playlists,
            )
        }
        return IntegrationSearchResult()
    }

    override suspend fun personalizedShelves(): List<IntegrationShelf> {
        ensureToken() ?: return emptyList()
        val shelves = mutableListOf<IntegrationShelf>()

        // 1. Made For You — Discover Weekly, Release Radar, Daily Mixes, Daylist, On Repeat, Blend
        val allPlaylists = runCatching { playlists(limit = 100) }.getOrDefault(emptyList())
        val madeForYou = allPlaylists.filter { p ->
            !p.isLiked && !p.isLibrary && isMadeForYouPlaylist(p)
        }
        if (madeForYou.isNotEmpty()) {
            shelves += IntegrationShelf(
                id = "spotify:made_for_you",
                title = "Made For You",
                subtitle = "Discover Weekly, Daily Mixes, Daylist & personalized Spotify mixes",
                kind = "playlists",
                playlists = madeForYou.take(16),
            )
        }

        // 2. Jump Back In — recently played unique tracks
        val recent = runCatching { listeningHistory(limit = 20) }.getOrDefault(emptyList())
            .map { it.track }
            .distinctBy { it.id ?: "${it.title}|${it.artist}" }
        if (recent.isNotEmpty()) {
            shelves += IntegrationShelf(
                id = "spotify:jump_back_in",
                title = "Jump Back In",
                subtitle = "Recently played on Spotify",
                kind = "tracks",
                tracks = recent.take(15),
            )
        }

        // 3. New Releases from Artists You Follow (Release Radar-style)
        val newReleases = fetchFollowedArtistsNewReleases(limitArtists = 6)
        if (newReleases.isNotEmpty()) {
            shelves += IntegrationShelf(
                id = "spotify:new_releases",
                title = "New Releases For You",
                subtitle = "Latest singles & albums from artists you follow",
                kind = "albums",
                albums = newReleases,
            )
        }

        // 4. Spotify Custom Algorithm / Recommended For You
        val stats = runCatching { topStats("short_term", limit = 10) }.getOrNull()
        val seedTracks = stats?.topTracks.orEmpty().mapNotNull { it.id }.take(3)
        val seedArtists = stats?.topArtists.orEmpty().map { it.id }.take(2)
        val recs = runCatching { recommendations(seedTracks = seedTracks, seedArtists = seedArtists, limit = 20) }
            .getOrDefault(emptyList())
        if (recs.isNotEmpty()) {
            shelves += IntegrationShelf(
                id = "spotify:recommended",
                title = "Spotify Smart Picks",
                subtitle = "Generated from your recent listening taste",
                kind = "tracks",
                tracks = recs,
            )
        }

        return shelves
    }

    override suspend fun recommendations(
        seedTracks: List<String>,
        seedArtists: List<String>,
        limit: Int,
    ): List<IntegrationTrack> {
        ensureToken() ?: return emptyList()
        val count = limit.coerceIn(1, 50)
        val market = candidateMarkets().firstOrNull() ?: "US"
        val cleanTracks = seedTracks.filter { it.isNotBlank() }.take(3)
        val cleanArtists = seedArtists.filter { it.isNotBlank() }.take(5 - cleanTracks.size)

        // 1. Official /v1/recommendations when permitted for this client token
        if (cleanTracks.isNotEmpty() || cleanArtists.isNotEmpty()) {
            val params = buildList {
                add("limit=$count")
                add("market=$market")
                if (cleanTracks.isNotEmpty()) add("seed_tracks=${enc(cleanTracks.joinToString(","))}")
                if (cleanArtists.isNotEmpty()) add("seed_artists=${enc(cleanArtists.joinToString(","))}")
            }.joinToString("&")
            val recPage = webApiGetJson("$ApiBase/recommendations?$params")
            val direct = (recPage?.get("tracks") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let { o -> parseWebApiTrack(o) } }
            if (direct.isNotEmpty()) return direct.take(count)
        }

        // 2. Resilient algorithmic fallback: derive artist seeds -> related artists -> interleaved top tracks
        val artistIds = LinkedHashSet<String>()
        artistIds += cleanArtists
        for (tid in cleanTracks.take(3)) {
            val tObj = webApiGetJson("$ApiBase/tracks/$tid?market=$market")
            (tObj?.get("artists") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.str("id") }
                .firstOrNull()?.let { artistIds += it }
        }
        if (artistIds.isEmpty()) {
            val topArt = webApiGetJson("$ApiBase/me/top/artists?time_range=short_term&limit=5")
            (topArt?.get("items") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.str("id") }
                .forEach { artistIds += it }
        }

        val relatedIds = LinkedHashSet<String>()
        for (aid in artistIds.take(3)) {
            val rel = webApiGetJson("$ApiBase/artists/$aid/related-artists")
            (rel?.get("artists") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.str("id") }
                .take(4)
                .forEach { relatedIds += it }
        }
        val poolArtists = (relatedIds + artistIds).take(6)
        val perArtist = mutableListOf<List<IntegrationTrack>>()
        val excludeIds = cleanTracks.toSet()
        for (aid in poolArtists) {
            val top = webApiGetJson("$ApiBase/artists/$aid/top-tracks?market=$market")
            val tracks = (top?.get("tracks") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let { o -> parseWebApiTrack(o) } }
                .filter { it.id == null || it.id !in excludeIds }
            if (tracks.isNotEmpty()) perArtist += tracks
        }

        // Round-robin interleave across artists so radio feels varied like Spotify's own algorithm
        val out = LinkedHashMap<String, IntegrationTrack>()
        var round = 0
        while (out.size < count && round < 10) {
            var added = false
            for (list in perArtist) {
                val track = list.getOrNull(round) ?: continue
                val key = track.id ?: "${track.title}|${track.artist}"
                if (out.putIfAbsent(key, track) == null) added = true
                if (out.size >= count) break
            }
            if (!added) break
            round++
        }
        return out.values.toList()
    }

    override suspend fun topStats(timeRange: String, limit: Int): IntegrationTopStats {
        ensureToken() ?: return IntegrationTopStats(timeRange)
        val range = if (timeRange in setOf("short_term", "medium_term", "long_term")) timeRange else "short_term"
        val count = limit.coerceIn(1, 50)
        val tracksJson = webApiGetJson("$ApiBase/me/top/tracks?time_range=$range&limit=$count")
        val artistsJson = webApiGetJson("$ApiBase/me/top/artists?time_range=$range&limit=$count")
        val topTracks = (tracksJson?.get("items") as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.let { o -> parseWebApiTrack(o) } }
        val topArtists = (artistsJson?.get("items") as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.let(::parseWebApiArtist) }
        return IntegrationTopStats(
            timeRange = range,
            topTracks = topTracks,
            topArtists = topArtists,
        )
    }

    override suspend fun matchTrackLink(
        title: String,
        artists: List<String>,
        album: String?,
        durationMs: Long?,
        isrc: String?,
    ): String? {
        if (title.isBlank()) return null
        val token = ensureToken() ?: fetchAnonymousWebToken() ?: return null
        val market = candidateMarkets().firstOrNull() ?: "US"
        val query = TrackQuery(title = title, artists = artists, album = album, durationMs = durationMs, isrc = isrc)
        val matched = if (accessToken != null) {
            matchCatalogTrack(query, market)
        } else {
            val q = "$title ${artists.firstOrNull().orEmpty()}".trim()
            val res = httpGetWithToken("$ApiBase/search?q=${enc(q)}&type=track&limit=8&market=$market", token)
            if (!res.ok) null
            else (parseObj(res.text)?.path("tracks", "items") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.toCatalogTrack() }
                .maxByOrNull { TrackMatcher.score(query, it) }
                ?.takeIf { TrackMatcher.score(query, it) >= 0.72f }
        }
        return matched?.id?.let { shareUrlFor("track", it) }
    }

    // ---- two-way library & playlist writes -----------------------------------------------------

    override suspend fun setTrackLiked(trackId: String, liked: Boolean): Boolean {
        val clean = trackId.removePrefix("spotify:track:").trim()
        if (clean.isEmpty()) return false
        val method = if (liked) "PUT" else "DELETE"
        return webApiMutate("$ApiBase/me/tracks?ids=${enc(clean)}", method, body = null)?.ok == true
    }

    override suspend fun createServicePlaylist(name: String, description: String?): IntegrationPlaylist? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        if (host.storage.get(KeyProfileHandle).isNullOrBlank()) verifyAccount()
        val userId = host.storage.get(KeyProfileHandle)
        val url = if (!userId.isNullOrBlank()) "$ApiBase/users/${enc(userId)}/playlists" else "$ApiBase/me/playlists"
        val body = buildJsonObject {
            put("name", clean)
            description?.let { put("description", it) }
            put("public", false)
        }.toString()
        val res = webApiMutate(url, "POST", body) ?: return null
        if (!res.ok) return null
        return parseObj(res.text)?.let(::parseWebApiPlaylist)
    }

    override suspend fun renameServicePlaylist(playlistId: String, newName: String): Boolean {
        val clean = newName.trim()
        if (playlistId.isBlank() || clean.isEmpty()) return false
        val body = buildJsonObject { put("name", clean) }.toString()
        return webApiMutate("$ApiBase/playlists/${enc(playlistId)}", "PUT", body)?.ok == true
    }

    override suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>): Boolean {
        if (playlistId.isBlank() || trackIds.isEmpty()) return false
        val uris = trackIds.map { if (it.startsWith("spotify:track:")) it else "spotify:track:$it" }.distinct()
        var allOk = true
        for (chunk in uris.chunked(100)) {
            val body = buildJsonObject {
                put("uris", buildJsonArray { chunk.forEach { add(JsonPrimitive(it)) } })
            }.toString()
            if (webApiMutate("$ApiBase/playlists/${enc(playlistId)}/tracks", "POST", body)?.ok != true) {
                allOk = false
            }
        }
        return allOk
    }

    override suspend fun removeTracksFromPlaylist(playlistId: String, trackIds: List<String>): Boolean {
        if (playlistId.isBlank() || trackIds.isEmpty()) return false
        val uris = trackIds.map { if (it.startsWith("spotify:track:")) it else "spotify:track:$it" }.distinct()
        var allOk = true
        for (chunk in uris.chunked(100)) {
            val body = buildJsonObject {
                put("tracks", buildJsonArray {
                    chunk.forEach { uri -> add(buildJsonObject { put("uri", uri) }) }
                })
            }.toString()
            if (webApiMutate("$ApiBase/playlists/${enc(playlistId)}/tracks", "DELETE", body)?.ok != true) {
                allOk = false
            }
        }
        return allOk
    }

    private fun webApiMutate(url: String, method: String, body: String?): HttpResponse? {
        val tok = ensureToken() ?: return null
        val first = httpMutateWithToken(url, method, tok, body)
        if (first.code == 401 && refreshAccessTokenFromCookie()) {
            val fresh = accessToken ?: return first
            return httpMutateWithToken(url, method, fresh, body)
        }
        return first
    }

    private fun httpMutateWithToken(url: String, method: String, token: String, body: String?): HttpResponse =
        runCatching {
            host.http(
                HttpRequest(
                    url = url,
                    method = method,
                    headers = mapOf(
                        "Authorization" to "Bearer $token",
                        "Accept" to "application/json",
                        "User-Agent" to DesktopUserAgent,
                    ),
                    body = body?.toByteArray(Charsets.UTF_8),
                    contentType = if (body != null) "application/json" else null,
                ),
            )
        }.getOrElse { HttpResponse(599, ByteArray(0)) }

    private fun fetchFollowedArtistsNewReleases(limitArtists: Int): List<IntegrationAlbum> {
        val followed = webApiGetJson("$ApiBase/me/following?type=artist&limit=$limitArtists")
            ?.path("artists", "items") as? JsonArray ?: return emptyList()
        val market = candidateMarkets().firstOrNull() ?: "US"
        val releases = LinkedHashMap<String, IntegrationAlbum>()
        followed.take(limitArtists).forEach { elem ->
            val aid = (elem as? JsonObject)?.str("id") ?: return@forEach
            val page = webApiGetJson("$ApiBase/artists/$aid/albums?include_groups=album,single&market=$market&limit=3")
            (page?.get("items") as? JsonArray).orEmpty().forEach { albEl ->
                val alb = (albEl as? JsonObject)?.let(::parseWebApiAlbum) ?: return@forEach
                releases.putIfAbsent(alb.id, alb)
            }
        }
        return releases.values.sortedByDescending { it.releaseYear.orEmpty() }.take(15)
    }

    private fun isMadeForYouPlaylist(p: IntegrationPlaylist): Boolean {
        val lower = p.name.lowercase()
        if (p.ownerName.equals("Spotify", ignoreCase = true)) return true
        return MadeForYouKeywords.any { it in lower }
    }

    private fun parseWebApiAlbum(album: JsonObject): IntegrationAlbum? {
        val id = album.str("id") ?: return null
        val name = album.str("name") ?: return null
        val artists = (album["artists"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.str("name") }
            .joinToString(", ")
        return IntegrationAlbum(
            id = id,
            name = name,
            artist = artists,
            trackCount = album.num("total_tracks")?.toInt(),
            releaseYear = album.str("release_date")?.take(4)?.takeIf { it.length == 4 },
            artworkUrl = largestImage(album["images"] as? JsonArray),
            shareUrl = album.obj("external_urls")?.str("spotify") ?: shareUrlFor("album", id),
        )
    }

    private fun parseWebApiArtist(artist: JsonObject): IntegrationArtist? {
        val id = artist.str("id") ?: return null
        val name = artist.str("name") ?: return null
        val genres = (artist["genres"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        return IntegrationArtist(
            id = id,
            name = name,
            genres = genres,
            followers = artist.obj("followers")?.num("total"),
            artworkUrl = largestImage(artist["images"] as? JsonArray),
            shareUrl = artist.obj("external_urls")?.str("spotify") ?: shareUrlFor("artist", id),
        )
    }

    private fun parseWebApiPlaylist(p: JsonObject): IntegrationPlaylist? {
        val id = p.str("id") ?: return null
        val name = p.str("name") ?: "Untitled playlist"
        val owner = p.obj("owner")
        val ownerName = owner?.str("display_name") ?: owner?.str("id")
        val ownerUrl = owner?.obj("external_urls")?.str("spotify")
        val count = (p.obj("tracks") ?: p.obj("items"))?.num("total")?.toInt()
        val myHandle = host.storage.get(KeyProfileHandle)
        return IntegrationPlaylist(
            id = id,
            name = name,
            description = p.str("description")?.takeIf { it.isNotBlank() },
            trackCount = count,
            ownerName = ownerName,
            ownerUrl = ownerUrl,
            artworkUrl = largestImage(p["images"] as? JsonArray),
            shareUrl = p.obj("external_urls")?.str("spotify") ?: shareUrlFor("playlist", id),
            isEditable = myHandle != null && owner?.str("id") == myHandle,
        )
    }

    /** exposes current verified bearer token for host importers reusing this module's session */
    fun currentAccessToken(): String? = accessToken?.takeIf { accountState() is AccountState.SignedIn }

    /** exposes sp_dc cookie so host Canvas/importer can keep sessions unified */
    fun currentSpDcCookie(): String? = spDc

    // ---- playlists -----------------------------------------------------------------------------

    override suspend fun playlists(limit: Int): List<IntegrationPlaylist> {
        ensureToken() ?: return emptyList()
        val maxItems = limit.coerceIn(1, 500)

        // try Pathfinder first (works even on restricted web-player tokens & returns folders flattened)
        bestLibraryQuery()?.let { query ->
            val pf = readPlaylistsViaPathfinder(query, maxItems)
            if (pf != null && pf.isNotEmpty()) return pf
        }

        // fallback: Spotify Web API
        val result = mutableListOf<IntegrationPlaylist>()
        val likedTotal = webApiGetJson("$ApiBase/me/tracks?limit=1")?.num("total")?.toInt()
        result += IntegrationPlaylist(
            id = LikedId,
            name = "Liked Songs",
            trackCount = likedTotal,
            shareUrl = "https://open.spotify.com/collection/tracks",
            isLiked = true,
            isEditable = true,
        )

        var next: String? = "$ApiBase/me/playlists?limit=50"
        var pages = 0
        while (next != null && pages++ < MaxPages && result.size < maxItems + 1) {
            val page = webApiGetJson(next) ?: break
            (page["items"] as? JsonArray).orEmpty().forEach { element ->
                val p = element as? JsonObject ?: return@forEach
                val id = p.str("id") ?: return@forEach
                val name = p.str("name") ?: "Untitled playlist"
                val owner = p.obj("owner")
                val ownerName = owner?.str("display_name") ?: owner?.str("id")
                val ownerUrl = owner?.obj("external_urls")?.str("spotify")
                val count = (p.obj("tracks") ?: p.obj("items"))?.num("total")?.toInt()
                val myHandle = host.storage.get(KeyProfileHandle)
                result += IntegrationPlaylist(
                    id = id,
                    name = name,
                    description = p.str("description")?.takeIf { it.isNotBlank() },
                    trackCount = count,
                    ownerName = ownerName,
                    ownerUrl = ownerUrl,
                    artworkUrl = largestImage(p["images"] as? JsonArray),
                    shareUrl = p.obj("external_urls")?.str("spotify") ?: shareUrlFor("playlist", id),
                    isEditable = myHandle != null && owner?.str("id") == myHandle,
                )
            }
            next = page.str("next")?.takeIf { it.startsWith(ApiBase) }
        }
        return result
    }

    override suspend fun playlistTracks(playlist: IntegrationPlaylist): List<IntegrationTrack> {
        ensureToken()

        // 1. Pathfinder when captured
        val pfCandidates = if (playlist.isLiked) likedQueries() else playlistQueries()
        for (query in pfCandidates) {
            val tracks = readTracksViaPathfinder(query, playlist)
            if (tracks != null && (tracks.isNotEmpty() || (playlist.trackCount ?: 0) == 0)) {
                return tracks
            }
        }

        // 2. Spotify Web API (trying /tracks and /items, plus market fallbacks)
        val webTracks = readPlaylistTracksViaWebApi(playlist)
        if (webTracks.isNotEmpty()) return webTracks

        // 3. Public embed fallback for non-liked playlists
        if (!playlist.isLiked) {
            val embed = resolveViaEmbed("playlist", playlist.id)
            if (embed != null && embed.tracks.isNotEmpty()) return embed.tracks
        }
        return emptyList()
    }

    // ---- saved albums --------------------------------------------------------------------------

    override suspend fun savedAlbums(limit: Int): List<IntegrationAlbum> {
        ensureToken() ?: return emptyList()
        val maxItems = limit.coerceIn(1, 500)
        val out = LinkedHashMap<String, IntegrationAlbum>()

        // 1. Spotify Web API /me/albums (includes added_at, release_date, total_tracks, shareUrl)
        var next: String? = "$ApiBase/me/albums?limit=50"
        var pages = 0
        while (next != null && pages++ < MaxPages && out.size < maxItems) {
            val page = webApiGetJson(next) ?: break
            (page["items"] as? JsonArray).orEmpty().forEach { element ->
                val entry = element as? JsonObject ?: return@forEach
                val album = entry.obj("album") ?: return@forEach
                val id = album.str("id") ?: return@forEach
                val name = album.str("name") ?: return@forEach
                val artists = (album["artists"] as? JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonObject)?.str("name") }
                    .joinToString(", ")
                out[id] = IntegrationAlbum(
                    id = id,
                    name = name,
                    artist = artists,
                    trackCount = album.num("total_tracks")?.toInt(),
                    releaseYear = album.str("release_date")?.take(4)?.takeIf { it.length == 4 },
                    artworkUrl = largestImage(album["images"] as? JsonArray),
                    shareUrl = album.obj("external_urls")?.str("spotify") ?: shareUrlFor("album", id),
                    addedAtMs = parseIsoMs(entry.str("added_at")),
                )
            }
            next = page.str("next")?.takeIf { it.startsWith(ApiBase) }
        }
        if (out.isNotEmpty()) return out.values.toList()

        // 2. Fallback: extract saved albums from Pathfinder libraryV*
        bestLibraryQuery()?.let { query ->
            var offset = 0
            var pfPages = 0
            while (pfPages++ < 20 && out.size < maxItems) {
                val page = runPathfinder(query, defaultLibraryVariables(offset, 50)) ?: break
                val before = out.size
                collectPathfinderAlbums(page, out)
                val count = libraryPageSize(page, query.name)
                if (count <= 0 || out.size == before && pfPages > 2) break
                offset += count
            }
        }
        return out.values.toList()
    }

    override suspend fun albumTracks(album: IntegrationAlbum): List<IntegrationTrack> {
        val tracks = fetchAlbumTracksWithMarketFallback(album.id, album.name, album.artworkUrl)
        if (tracks.isNotEmpty()) return tracks
        return resolveViaEmbed("album", album.id)?.tracks.orEmpty()
    }

    // ---- listening history ---------------------------------------------------------------------

    override suspend fun listeningHistory(limit: Int): List<IntegrationHistoryEntry> {
        ensureToken() ?: return emptyList()
        val count = limit.coerceIn(1, 50)

        // 1. Official Recently Played endpoint
        val recent = webApiGetJson("$ApiBase/me/player/recently-played?limit=$count")
        val recentItems = (recent?.get("items") as? JsonArray).orEmpty()
        if (recentItems.isNotEmpty()) {
            return recentItems.mapNotNull { element ->
                val entry = element as? JsonObject ?: return@mapNotNull null
                val trackObj = entry.obj("track") ?: return@mapNotNull null
                val playedAt = parseIsoMs(entry.str("played_at"))
                val track = parseWebApiTrack(trackObj, playedAtMs = playedAt) ?: return@mapNotNull null
                val ctx = entry.obj("context")
                val ctxUri = ctx?.str("uri")
                val ctxUrl = ctx?.obj("external_urls")?.str("spotify") ?: uriToUrl(ctxUri)
                val ctxName = ctx?.str("type")?.replaceFirstChar { it.uppercase() }
                IntegrationHistoryEntry(
                    track = track,
                    playedAtMs = playedAt,
                    contextName = ctxName,
                    contextUrl = ctxUrl,
                )
            }
        }

        // 2. Graceful fallback when web-player token lacks user-read-recently-played scope: short-term top tracks
        val top = webApiGetJson("$ApiBase/me/top/tracks?time_range=short_term&limit=$count")
        return (top?.get("items") as? JsonArray).orEmpty().mapNotNull { element ->
            val trackObj = element as? JsonObject ?: return@mapNotNull null
            val track = parseWebApiTrack(trackObj) ?: return@mapNotNull null
            IntegrationHistoryEntry(
                track = track,
                playedAtMs = null,
                contextName = "Recent rotation",
                contextUrl = track.shareUrl,
            )
        }
    }

    // ---- country-resilient link resolving & copyable share URLs --------------------------------

    override fun shareUrlFor(kind: String, id: String): String {
        val cleanKind = when (kind.lowercase()) {
            "playlist" -> "playlist"
            "album" -> "album"
            "artist" -> "artist"
            else -> "track"
        }
        return "https://open.spotify.com/$cleanKind/$id"
    }

    override suspend fun resolveLink(url: String): ResolvedLinkResult? {
        val match = SpotifyUrlRegex.find(url.trim()) ?: return null
        val kind = match.groupValues[1].lowercase()
        val id = match.groupValues[2]

        // 1. Try signed-in / refreshed token OR anonymous Spotify web token against Web API (unlimited pagination + multi-market)
        val token = ensureToken() ?: fetchAnonymousWebToken()
        if (token != null) {
            val apiResult = when (kind) {
                "playlist" -> resolvePlaylistViaApi(id, token)
                "album" -> resolveAlbumViaApi(id, token)
                "track" -> resolveTrackViaApi(id, token)
                else -> null
            }
            if (apiResult != null && apiResult.tracks.isNotEmpty()) return apiResult
        }

        // 2. If signed in with Pathfinder playlist query, try Pathfinder for full pagination
        if (kind == "playlist" && accessToken != null) {
            val stub = IntegrationPlaylist(id = id, name = "Spotify playlist", shareUrl = shareUrlFor("playlist", id))
            for (q in playlistQueries()) {
                val tracks = readTracksViaPathfinder(q, stub)
                if (!tracks.isNullOrEmpty()) {
                    val meta = resolveViaEmbed(kind, id)
                    return ResolvedLinkResult(
                        kind = kind,
                        id = id,
                        name = meta?.name ?: "Spotify playlist",
                        ownerName = meta?.ownerName,
                        ownerAvatarUrl = meta?.ownerAvatarUrl,
                        ownerUrl = meta?.ownerUrl,
                        artworkUrl = meta?.artworkUrl,
                        shareUrl = shareUrlFor("playlist", id),
                        tracks = tracks,
                    )
                }
            }
        }

        // 3. Universal public embed fallback (works in any country, supports __NEXT_DATA__ and initial-state)
        return resolveViaEmbed(kind, id)
    }

    private fun resolvePlaylistViaApi(id: String, token: String): ResolvedLinkResult? {
        val markets = candidateMarkets()
        var meta: JsonObject? = null
        var chosenMarket = "US"
        for (market in markets) {
            val res = httpGetWithToken("$ApiBase/playlists/$id?market=$market&fields=id,name,owner,images,external_urls,tracks.total", token)
            if (res.ok) {
                meta = parseObj(res.text)
                chosenMarket = market
                break
            }
            if (res.code == 401) break
        }
        val name = meta?.str("name") ?: return null
        val owner = meta.obj("owner")
        val ownerName = owner?.str("display_name") ?: owner?.str("id")
        val ownerUrl = owner?.obj("external_urls")?.str("spotify")
        val cover = largestImage(meta["images"] as? JsonArray)
        val tracks = mutableListOf<IntegrationTrack>()
        var next: String? = "$ApiBase/playlists/$id/tracks?limit=100&market=$chosenMarket"
        var triedItems = false
        var pages = 0
        while (next != null && pages++ < MaxPages) {
            val res = httpGetWithToken(next, token)
            if ((res.code == 403 || res.code == 404) && !triedItems) {
                triedItems = true
                next = "$ApiBase/playlists/$id/items?limit=100&market=$chosenMarket"
                continue
            }
            if (!res.ok) break
            triedItems = true
            val page = parseObj(res.text) ?: break
            (page["items"] as? JsonArray).orEmpty().forEach { elem ->
                val entry = elem as? JsonObject ?: return@forEach
                val tObj = entry.obj("track") ?: entry.obj("item") ?: return@forEach
                parseWebApiTrack(tObj, addedAtMs = parseIsoMs(entry.str("added_at")))?.let { tracks += it }
            }
            next = page.str("next")?.takeIf { it.startsWith(ApiBase) }
        }
        if (tracks.isEmpty()) return null
        return ResolvedLinkResult(
            kind = "playlist",
            id = id,
            name = name,
            ownerName = ownerName,
            ownerUrl = ownerUrl,
            artworkUrl = cover,
            shareUrl = shareUrlFor("playlist", id),
            tracks = tracks,
        )
    }

    private fun resolveAlbumViaApi(id: String, token: String): ResolvedLinkResult? {
        for (market in candidateMarkets()) {
            val res = httpGetWithToken("$ApiBase/albums/$id?market=$market", token)
            if (!res.ok) {
                if (res.code == 401) break
                continue
            }
            val album = parseObj(res.text) ?: continue
            val name = album.str("name") ?: continue
            val cover = largestImage(album["images"] as? JsonArray)
            val artist = (album["artists"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.str("name") }
                .joinToString(", ")
            val tracks = mutableListOf<IntegrationTrack>()
            val firstTracks = album.obj("tracks")
            (firstTracks?.get("items") as? JsonArray).orEmpty().forEach { elem ->
                val tObj = elem as? JsonObject ?: return@forEach
                parseWebApiTrack(tObj, fallbackAlbum = name, fallbackCover = cover)?.let { tracks += it }
            }
            var next = firstTracks?.str("next")?.takeIf { it.startsWith(ApiBase) }
            var pages = 0
            while (next != null && pages++ < 40) {
                val pRes = httpGetWithToken(next, token)
                if (!pRes.ok) break
                val page = parseObj(pRes.text) ?: break
                (page["items"] as? JsonArray).orEmpty().forEach { elem ->
                    val tObj = elem as? JsonObject ?: return@forEach
                    parseWebApiTrack(tObj, fallbackAlbum = name, fallbackCover = cover)?.let { tracks += it }
                }
                next = page.str("next")?.takeIf { it.startsWith(ApiBase) }
            }
            if (tracks.isNotEmpty()) {
                return ResolvedLinkResult(
                    kind = "album",
                    id = id,
                    name = name,
                    ownerName = artist.ifBlank { null },
                    artworkUrl = cover,
                    shareUrl = shareUrlFor("album", id),
                    tracks = tracks,
                )
            }
        }
        return null
    }

    private fun resolveTrackViaApi(id: String, token: String): ResolvedLinkResult? {
        for (market in candidateMarkets()) {
            val res = httpGetWithToken("$ApiBase/tracks/$id?market=$market", token)
            if (!res.ok) {
                if (res.code == 401) break
                continue
            }
            val obj = parseObj(res.text) ?: continue
            val track = parseWebApiTrack(obj) ?: continue
            return ResolvedLinkResult(
                kind = "track",
                id = id,
                name = track.title,
                ownerName = track.artist.ifBlank { null },
                artworkUrl = track.artworkUrl,
                shareUrl = shareUrlFor("track", id),
                tracks = listOf(track),
            )
        }
        return null
    }

    internal fun resolveViaEmbed(kind: String, id: String): ResolvedLinkResult? {
        val resp = runCatching {
            host.http(
                HttpRequest(
                    url = "https://open.spotify.com/embed/$kind/$id",
                    headers = mapOf(
                        "User-Agent" to DesktopUserAgent,
                        "Accept-Language" to "en-US,en;q=0.9",
                    ),
                ),
            )
        }.getOrNull() ?: return null
        if (!resp.ok) return null
        return parseEmbedHtml(resp.text, kind, id)
    }

    internal fun parseEmbedHtml(html: String, kind: String, id: String): ResolvedLinkResult? {
        val entity = extractNextDataEntity(html) ?: extractInitialStateEntity(html) ?: return null
        val name = entity.str("name") ?: entity.str("title") ?: "Spotify $kind"
        val cover = largestImage(entity.path("coverArt", "sources") as? JsonArray)
            ?: largestImage(entity.path("visualIdentity", "image") as? JsonArray)
        val owner = entity.str("subtitle")?.replace('\u00A0', ' ')

        if (kind == "track") {
            val artist = (entity["artists"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.str("name") }
                .joinToString(", ")
                .ifBlank { owner.orEmpty() }
            val track = IntegrationTrack(
                id = id,
                title = name,
                artist = artist,
                durationMs = entity.num("duration"),
                artworkUrl = cover,
                shareUrl = shareUrlFor("track", id),
                sourceId = "spotify:track:$id",
            )
            return ResolvedLinkResult(
                kind = "track",
                id = id,
                name = name,
                ownerName = artist.ifBlank { null },
                artworkUrl = cover,
                shareUrl = shareUrlFor("track", id),
                tracks = listOf(track),
            )
        }

        val albumName = if (kind == "album") name else null
        val tracks = (entity["trackList"] as? JsonArray).orEmpty().mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val title = obj.str("title") ?: return@mapNotNull null
            val uri = obj.str("uri")
            val trackId = uri?.removePrefix("spotify:track:")?.takeIf { uri.startsWith("spotify:track:") }
            IntegrationTrack(
                id = trackId,
                title = title,
                artist = obj.str("subtitle").orEmpty().replace('\u00A0', ' '),
                album = albumName,
                durationMs = obj.num("duration"),
                artworkUrl = if (kind == "album") cover else null,
                shareUrl = trackId?.let { shareUrlFor("track", it) },
                sourceId = uri?.takeIf { it.startsWith("spotify:track:") },
            )
        }
        if (tracks.isEmpty()) return null
        val warnings = buildList {
            if (kind == "playlist" && tracks.size >= 100) {
                add("Public Spotify links only include the first 100 songs. Sign in to the Spotify integration for full playlists.")
            }
        }
        return ResolvedLinkResult(
            kind = kind,
            id = id,
            name = name,
            ownerName = owner,
            artworkUrl = cover,
            shareUrl = shareUrlFor(kind, id),
            tracks = tracks,
            warnings = warnings,
        )
    }

    private fun extractNextDataEntity(html: String): JsonObject? {
        val raw = NextDataRegex.find(html)?.groupValues?.get(1) ?: return null
        return parseObj(raw)?.path("props", "pageProps", "state", "data", "entity") as? JsonObject
    }

    private fun extractInitialStateEntity(html: String): JsonObject? {
        val raw = InitialStateRegex.find(html)?.groupValues?.get(1)?.trim() ?: return null
        val decoded = runCatching { String(Base64.getDecoder().decode(raw), Charsets.UTF_8) }.getOrNull() ?: return null
        val root = parseObj(decoded) ?: return null
        return root.path("data", "entity") as? JsonObject
            ?: root.obj("entity")
    }

    // ---- Web API & Pathfinder helpers ----------------------------------------------------------

    private fun readPlaylistTracksViaWebApi(playlist: IntegrationPlaylist): List<IntegrationTrack> {
        val markets = candidateMarkets()
        for (market in markets) {
            val tracks = mutableListOf<IntegrationTrack>()
            var next: String? = if (playlist.isLiked) {
                "$ApiBase/me/tracks?limit=50&market=$market"
            } else {
                "$ApiBase/playlists/${playlist.id}/tracks?limit=100&market=$market"
            }
            var triedItems = playlist.isLiked
            var pages = 0
            while (next != null && pages++ < MaxPages) {
                val res = webApiGet(next, retryRefresh = true) ?: break
                if ((res.code == 403 || res.code == 404) && !triedItems) {
                    triedItems = true
                    next = "$ApiBase/playlists/${playlist.id}/items?limit=100&market=$market"
                    continue
                }
                if (!res.ok) break
                triedItems = true
                val page = parseObj(res.text) ?: break
                (page["items"] as? JsonArray).orEmpty().forEach { elem ->
                    val entry = elem as? JsonObject ?: return@forEach
                    val tObj = entry.obj("track") ?: entry.obj("item") ?: return@forEach
                    parseWebApiTrack(tObj, addedAtMs = parseIsoMs(entry.str("added_at")))?.let { tracks += it }
                }
                next = page.str("next")?.takeIf { it.startsWith(ApiBase) }
            }
            if (tracks.isNotEmpty()) return tracks
        }
        return emptyList()
    }

    private fun fetchAlbumTracksWithMarketFallback(
        albumId: String,
        albumName: String,
        albumCover: String?,
    ): List<IntegrationTrack> {
        val token = ensureToken() ?: fetchAnonymousWebToken() ?: return emptyList()
        for (market in candidateMarkets()) {
            val tracks = mutableListOf<IntegrationTrack>()
            var next: String? = "$ApiBase/albums/$albumId/tracks?limit=50&market=$market"
            var pages = 0
            while (next != null && pages++ < 40) {
                val res = httpGetWithToken(next, token)
                if (!res.ok) break
                val page = parseObj(res.text) ?: break
                (page["items"] as? JsonArray).orEmpty().forEach { elem ->
                    val tObj = elem as? JsonObject ?: return@forEach
                    parseWebApiTrack(tObj, fallbackAlbum = albumName, fallbackCover = albumCover)?.let { tracks += it }
                }
                next = page.str("next")?.takeIf { it.startsWith(ApiBase) }
            }
            if (tracks.isNotEmpty()) return tracks
        }
        return emptyList()
    }

    private fun readPlaylistsViaPathfinder(query: SavedQuery, maxItems: Int): List<IntegrationPlaylist>? {
        val playlists = LinkedHashMap<String, IntegrationPlaylist>()
        var likedCount: Int? = null
        var offset = 0
        var pages = 0
        while (pages++ < 40 && playlists.size < maxItems) {
            val page = runPathfinder(query, defaultLibraryVariables(offset, 50)) ?: return if (pages == 1) null else break
            val before = playlists.size
            collectPathfinderPlaylists(page, null, playlists) { likedCount = it }
            val count = libraryPageSize(page, query.name)
            if (count <= 0 || (playlists.size == before && count < 50)) break
            offset += count
        }
        val liked = IntegrationPlaylist(
            id = LikedId,
            name = "Liked Songs",
            trackCount = likedCount,
            shareUrl = "https://open.spotify.com/collection/tracks",
            isLiked = true,
            isEditable = true,
        )
        return listOf(liked) + playlists.values
    }

    private fun readTracksViaPathfinder(query: SavedQuery, playlist: IntegrationPlaylist): List<IntegrationTrack>? {
        val uri = if (playlist.isLiked) null else "spotify:playlist:${playlist.id}"
        val tracks = mutableListOf<IntegrationTrack>()
        var offset = 0
        var pages = 0
        while (pages++ < MaxPages) {
            val vars = buildJsonObject {
                put("offset", offset)
                put("limit", 100)
                if (uri != null) put("uri", uri)
                if (query.name == "fetchPlaylist" || query.name == "fetchPlaylistWithGatedEntityRelations") {
                    put("enableWatchFeedEntrypoint", false)
                }
            }
            val page = runPathfinder(query, vars) ?: return if (pages == 1) null else tracks
            val items = trackPageItems(page, playlist.isLiked)
            val found = mutableListOf<IntegrationTrack>()
            if (items != null) {
                items.forEach { item ->
                    val addedAt = parseIsoMs(item.path("addedAt")?.let { (it as? JsonObject)?.str("isoString") ?: (it as? JsonPrimitive)?.contentOrNull })
                    val sub = mutableListOf<IntegrationTrack>()
                    collectPathfinderTracks(item, null, sub)
                    sub.forEach { found += it.copy(addedAtMs = addedAt) }
                }
            } else {
                collectPathfinderTracks(page["data"] ?: page, null, found)
            }
            if (found.isEmpty()) break
            tracks += found
            val pageCount = items?.size ?: found.size
            val total = trackPageTotal(page, playlist.isLiked)
            offset += pageCount
            if (pageCount == 0 || (total != null && offset >= total)) break
        }
        return tracks
    }

    private fun queryPathfinderProfile(): IntegrationProfile? {
        val query = pathfinderQueries["profileAttributes"] ?: return null
        val page = runPathfinder(query, JsonObject(emptyMap())) ?: return null
        val prof = page.path("data", "me", "profile") as? JsonObject ?: return null
        val name = prof.str("name") ?: prof.str("username") ?: return null
        val handle = prof.str("username")
        val avatar = largestImage(prof.path("avatar", "sources") as? JsonArray)
        return IntegrationProfile(
            displayName = name,
            handle = handle,
            avatarUrl = avatar,
            profileUrl = handle?.let { "https://open.spotify.com/user/$it" },
        )
    }

    private fun runPathfinder(query: SavedQuery, variables: JsonObject): JsonObject? {
        val token = ensureToken() ?: return null
        val ct = ensureClientToken()
        val extensions = buildJsonObject {
            putJsonObject("persistedQuery") {
                put("version", 1)
                put("sha256Hash", query.hash)
            }
        }
        val headers = buildMap {
            put("Authorization", "Bearer $token")
            put("Accept", "application/json")
            put("Origin", "https://open.spotify.com")
            put("Referer", "https://open.spotify.com/")
            put("User-Agent", DesktopUserAgent)
            ct?.let { put("client-token", it) }
            appPlatform?.let { put("app-platform", it) }
            appVersion?.let { put("spotify-app-version", it) }
        }
        val resp = runCatching {
            if (query.post) {
                val body = buildJsonObject {
                    put("variables", variables)
                    put("operationName", query.name)
                    put("extensions", extensions)
                }.toString().toByteArray()
                host.http(HttpRequest(query.url, method = "POST", headers = headers, body = body, contentType = "application/json"))
            } else {
                val url = "${query.url}?operationName=${enc(query.name)}&variables=${enc(variables.toString())}&extensions=${enc(extensions.toString())}"
                host.http(HttpRequest(url, headers = headers))
            }
        }.getOrNull() ?: return null
        if (!resp.ok) return null
        val obj = parseObj(resp.text) ?: return null
        return if (obj["data"] is JsonObject) obj else null
    }

    private fun ensureToken(): String? {
        accessToken?.let { return it }
        return if (refreshAccessTokenFromCookie()) accessToken else null
    }

    private fun refreshAccessTokenFromCookie(): Boolean {
        val cookie = spDc ?: return false
        val headers = mapOf(
            "Cookie" to "sp_dc=$cookie",
            "User-Agent" to DesktopUserAgent,
            "Accept" to "application/json",
            "Origin" to "https://open.spotify.com",
            "Referer" to "https://open.spotify.com/",
        )
        // 1. Try /get_access_token
        val res = runCatching {
            host.http(HttpRequest("https://open.spotify.com/get_access_token?reason=transport&productType=web-player", headers = headers))
        }.getOrNull()
        if (res != null && res.ok) {
            val obj = parseObj(res.text)
            val tok = obj?.str("accessToken")?.takeIf { it.length >= 20 }
            val anon = (obj?.get("isAnonymous") as? JsonPrimitive)?.booleanOrNull
            if (tok != null && anon != true) {
                accessToken = tok
                obj.str("clientId")?.let { clientId = it }
                host.storage.set(KeyExpired, null)
                tokenVerified = true
                return true
            }
        }
        // 2. Try reading inline <script id="session"> on open.spotify.com
        val page = runCatching {
            host.http(HttpRequest("https://open.spotify.com/", headers = headers + ("Accept" to "text/html")))
        }.getOrNull()
        if (page != null && page.ok) {
            val sessionRaw = SessionScriptRegex.find(page.text)?.groupValues?.get(1)
            val session = sessionRaw?.let(::parseObj)
            val tok = session?.str("accessToken")?.takeIf { it.length >= 20 }
            val anon = (session?.get("isAnonymous") as? JsonPrimitive)?.booleanOrNull
            if (tok != null && anon != true) {
                accessToken = tok
                session.str("clientId")?.let { clientId = it }
                host.storage.set(KeyExpired, null)
                tokenVerified = true
                return true
            }
        }
        return false
    }

    private fun fetchAnonymousWebToken(): String? {
        val now = System.currentTimeMillis()
        cachedAnonToken?.takeIf { now < cachedAnonExpiryMs - 30_000 }?.let { return it }
        val res = runCatching {
            host.http(
                HttpRequest(
                    "https://open.spotify.com/get_access_token?reason=transport&productType=web-player",
                    headers = mapOf("User-Agent" to DesktopUserAgent, "Accept" to "application/json"),
                ),
            )
        }.getOrNull() ?: return null
        if (!res.ok) return null
        val obj = parseObj(res.text) ?: return null
        val tok = obj.str("accessToken")?.takeIf { it.length >= 20 } ?: return null
        cachedAnonToken = tok
        cachedAnonExpiryMs = obj.num("accessTokenExpirationTimestampMs") ?: (now + 20 * 60_000L)
        return tok
    }

    private fun ensureClientToken(): String? {
        clientToken?.takeIf { it.isNotBlank() }?.let { return it }
        val cid = clientId ?: return null
        val ver = clientVersion ?: fetchClientVersion() ?: return null
        val body = buildJsonObject {
            putJsonObject("client_data") {
                put("client_version", ver)
                put("client_id", cid)
                putJsonObject("js_sdk_data") {
                    put("device_brand", "unknown")
                    put("device_model", "unknown")
                    put("os", "windows")
                    put("os_version", "NT 10.0")
                    put("device_id", UUID.randomUUID().toString())
                    put("device_type", "computer")
                }
            }
        }.toString().toByteArray()
        val resp = runCatching {
            host.http(
                HttpRequest(
                    "https://clienttoken.spotify.com/v1/clienttoken",
                    method = "POST",
                    headers = mapOf("Accept" to "application/json", "User-Agent" to DesktopUserAgent),
                    body = body,
                    contentType = "application/json",
                ),
            )
        }.getOrNull() ?: return null
        if (!resp.ok) return null
        val granted = parseObj(resp.text)?.path("granted_token")?.let { it as? JsonObject }?.str("token")
            ?.takeIf { it.isNotBlank() } ?: return null
        clientToken = granted
        return granted
    }

    private fun fetchClientVersion(): String? {
        val resp = runCatching {
            host.http(HttpRequest("https://open.spotify.com/", headers = mapOf("User-Agent" to DesktopUserAgent)))
        }.getOrNull() ?: return null
        val raw = AppServerConfigRegex.find(resp.text)?.groupValues?.get(1)?.trim() ?: return null
        val decoded = runCatching { String(Base64.getDecoder().decode(raw), Charsets.UTF_8) }.getOrNull() ?: return null
        return parseObj(decoded)?.str("clientVersion")?.takeIf { it.isNotBlank() }?.also { clientVersion = it }
    }

    private fun webApiGet(url: String, retryRefresh: Boolean): HttpResponse? {
        val tok = accessToken ?: return null
        val first = httpGetWithToken(url, tok)
        if (first.code == 401 && retryRefresh && refreshAccessTokenFromCookie()) {
            val fresh = accessToken ?: return first
            return httpGetWithToken(url, fresh)
        }
        return first
    }

    private fun webApiGetJson(url: String): JsonObject? {
        val res = webApiGet(url, retryRefresh = true) ?: return null
        return if (res.ok) parseObj(res.text) else null
    }

    private fun httpGetWithToken(url: String, token: String): HttpResponse =
        runCatching {
            host.http(
                HttpRequest(
                    url = url,
                    headers = mapOf(
                        "Authorization" to "Bearer $token",
                        "Accept" to "application/json",
                        "User-Agent" to DesktopUserAgent,
                    ),
                ),
            )
        }.getOrElse { HttpResponse(599, ByteArray(0)) }

    private fun candidateMarkets(): List<String> = buildList {
        host.storage.get(KeyProfileRegion)?.takeIf { it.length == 2 }?.let { add(it.uppercase()) }
        add("US")
        add("GB")
        add("JP")
    }.distinct()

    // ---- JSON parsing helpers ------------------------------------------------------------------

    private fun parseWebApiTrack(
        obj: JsonObject,
        addedAtMs: Long? = null,
        playedAtMs: Long? = null,
        fallbackAlbum: String? = null,
        fallbackCover: String? = null,
    ): IntegrationTrack? {
        if (obj.str("type") == "episode") return null
        val title = obj.str("name") ?: return null
        val id = obj.str("id")
        val artists = (obj["artists"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.str("name") }
            .joinToString(", ")
        val albumObj = obj.obj("album")
        val album = albumObj?.str("name") ?: fallbackAlbum
        val cover = largestImage(albumObj?.get("images") as? JsonArray) ?: fallbackCover
        val isrc = obj.obj("external_ids")?.str("isrc")
        val shareUrl = obj.obj("external_urls")?.str("spotify") ?: id?.let { shareUrlFor("track", it) }
        return IntegrationTrack(
            id = id,
            title = title,
            artist = artists,
            album = album,
            durationMs = obj.num("duration_ms"),
            artworkUrl = cover,
            shareUrl = shareUrl,
            isrc = isrc,
            addedAtMs = addedAtMs,
            playedAtMs = playedAtMs,
            sourceId = id?.let { "spotify:track:$it" },
        )
    }

    private fun collectPathfinderPlaylists(
        element: JsonElement,
        parentUri: String?,
        out: MutableMap<String, IntegrationPlaylist>,
        onLikedCount: (Int) -> Unit,
    ) {
        when (element) {
            is JsonArray -> element.forEach { collectPathfinderPlaylists(it, null, out, onLikedCount) }
            is JsonObject -> {
                val uri = element.str("uri") ?: parentUri
                val name = element.str("name")
                val typename = element.str("__typename")
                if (uri == "spotify:collection:tracks" || (uri != null && uri.endsWith(":collection")) || typename == "PseudoPlaylist") {
                    element.num("count")?.let { onLikedCount(it.toInt()) }
                }
                val pid = uri?.let { PlaylistUriRegex.matchEntire(it)?.groupValues?.get(1) }
                if (pid != null && name != null) {
                    val owner = element.path("ownerV2", "data")?.let { (it as? JsonObject)?.str("name") }
                        ?: element.obj("owner")?.str("display_name")
                        ?: element.obj("owner")?.str("name")
                    val cover = largestImage((element.path("images", "items") as? JsonArray)?.firstOrNull()?.path("sources") as? JsonArray)
                        ?: largestImage(element["images"] as? JsonArray)
                    val count = (element.obj("content") ?: element.obj("tracks"))?.num("totalCount")?.toInt()
                    out.getOrPut(pid) {
                        IntegrationPlaylist(
                            id = pid,
                            name = name,
                            trackCount = count,
                            ownerName = owner,
                            artworkUrl = cover,
                            shareUrl = shareUrlFor("playlist", pid),
                        )
                    }
                    return
                }
                element.forEach { (key, value) ->
                    val childUri = if (key == "data") element.str("_uri") else null
                    collectPathfinderPlaylists(value, childUri, out, onLikedCount)
                }
            }
            else -> Unit
        }
    }

    private fun collectPathfinderAlbums(element: JsonElement, out: MutableMap<String, IntegrationAlbum>) {
        when (element) {
            is JsonArray -> element.forEach { collectPathfinderAlbums(it, out) }
            is JsonObject -> {
                val uri = element.str("uri")
                val typename = element.str("__typename")
                val albumId = uri?.takeIf { it.startsWith("spotify:album:") }?.removePrefix("spotify:album:")
                val name = element.str("name")
                if (albumId != null && name != null && (typename == null || "Album" in typename)) {
                    val artist = (element.path("artists", "items") as? JsonArray).orEmpty()
                        .mapNotNull { it.path("profile")?.let { p -> (p as? JsonObject)?.str("name") } ?: (it as? JsonObject)?.str("name") }
                        .joinToString(", ")
                    val cover = largestImage(element.path("coverArt", "sources") as? JsonArray)
                        ?: largestImage(element["images"] as? JsonArray)
                    out.getOrPut(albumId) {
                        IntegrationAlbum(
                            id = albumId,
                            name = name,
                            artist = artist,
                            artworkUrl = cover,
                            shareUrl = shareUrlFor("album", albumId),
                        )
                    }
                    return
                }
                element.values.forEach { collectPathfinderAlbums(it, out) }
            }
            else -> Unit
        }
    }

    private fun collectPathfinderTracks(element: JsonElement, parentUri: String?, out: MutableList<IntegrationTrack>) {
        when (element) {
            is JsonArray -> element.forEach { collectPathfinderTracks(it, null, out) }
            is JsonObject -> {
                val uri = element.str("uri") ?: parentUri
                val typename = element.str("__typename")
                if (typename == "Episode" || uri?.startsWith("spotify:episode:") == true) return
                val name = element.str("name")
                val isLocal = typename == "LocalTrack" || uri?.startsWith("spotify:local:") == true
                val isTrack = typename == "Track" || uri?.startsWith("spotify:track:") == true || isLocal
                if (isTrack && name != null) {
                    val artist = if (isLocal) {
                        element.str("artistName").orEmpty()
                    } else {
                        (element.path("artists", "items") as? JsonArray).orEmpty()
                            .mapNotNull {
                                (it.path("profile") as? JsonObject)?.str("name")
                                    ?: (it.path("data", "profile") as? JsonObject)?.str("name")
                                    ?: (it as? JsonObject)?.str("name")
                            }
                            .joinToString(", ")
                            .ifEmpty { element.str("artistName").orEmpty() }
                    }
                    val albumObj = element.obj("albumOfTrack") ?: element.obj("album")
                    val album = albumObj?.str("name") ?: element.str("albumName")
                    val cover = largestImage(albumObj?.path("coverArt", "sources") as? JsonArray)
                        ?: largestImage(albumObj?.get("images") as? JsonArray)
                    val dur = (element.path("trackDuration") ?: element.path("duration") ?: element.path("localTrackDuration"))
                        ?.let { (it as? JsonObject)?.num("totalMilliseconds") }
                        ?: element.num("duration_ms")
                    val trackId = uri?.takeIf { it.startsWith("spotify:track:") }?.removePrefix("spotify:track:")
                    out += IntegrationTrack(
                        id = trackId,
                        title = name,
                        artist = artist,
                        album = album,
                        durationMs = dur,
                        artworkUrl = cover,
                        shareUrl = trackId?.let { shareUrlFor("track", it) },
                        sourceId = uri?.takeIf { it.startsWith("spotify:track:") },
                    )
                    return
                }
                element.forEach { (key, value) ->
                    val childUri = if (key == "data") element.str("_uri") else null
                    collectPathfinderTracks(value, childUri, out)
                }
            }
            else -> Unit
        }
    }

    private fun bestLibraryQuery(): SavedQuery? =
        pathfinderQueries.values
            .filter { LibraryQueryRegex.matches(it.name) }
            .maxWithOrNull(
                compareBy<SavedQuery> { !it.guessed }
                    .thenBy { LibraryQueryRegex.find(it.name)?.groupValues?.get(1)?.toIntOrNull() ?: 0 },
            )

    private fun likedQueries(): List<SavedQuery> =
        pathfinderQueries.values
            .filter { it.name == "fetchLibraryTracks" || "LibraryTracks" in it.name || "LikedSongs" in it.name }
            .sortedWith(compareBy<SavedQuery> { it.guessed }.thenBy { if (it.name == "fetchLibraryTracks") 0 else 1 })

    private fun playlistQueries(): List<SavedQuery> =
        pathfinderQueries.values
            .filter { it.name.startsWith("fetchPlaylist") && "Metadata" !in it.name }
            .sortedWith(
                compareBy<SavedQuery> { it.guessed }
                    .thenBy {
                        when (it.name) {
                            "fetchPlaylistContents" -> 0
                            "fetchPlaylist" -> 1
                            "fetchPlaylistWithGatedEntityRelations" -> 2
                            else -> 3
                        }
                    },
            )

    private fun defaultLibraryVariables(offset: Int, limit: Int): JsonObject = buildJsonObject {
        put("filters", JsonArray(emptyList()))
        put("order", JsonNull)
        put("textFilter", "")
        put("features", JsonArray(listOf("LIKED_SONGS", "YOUR_EPISODES_V2").map(::JsonPrimitive)))
        put("limit", limit)
        put("offset", offset)
        put("flatten", true)
        put("expandedFolders", JsonArray(emptyList()))
        put("folderUri", JsonNull)
        put("includeFoldersWhenFlattening", true)
    }

    private fun libraryPageSize(page: JsonObject, queryName: String): Int {
        val candidates = listOf(queryName, "libraryV3", "libraryV2", "library")
        for (c in candidates) {
            val items = page.path("data", "me", c, "items") as? JsonArray
            if (items != null) return items.size
        }
        return 0
    }

    private fun trackPageItems(page: JsonObject, isLiked: Boolean): JsonArray? {
        val paths = if (isLiked) {
            listOf(
                arrayOf("data", "me", "library", "tracks", "items"),
                arrayOf("data", "me", "libraryV3", "tracks", "items"),
                arrayOf("data", "me", "tracks", "items"),
            )
        } else {
            listOf(
                arrayOf("data", "playlistV2", "content", "items"),
                arrayOf("data", "playlist", "content", "items"),
                arrayOf("data", "playlistV2", "tracks", "items"),
                arrayOf("data", "playlist", "tracks", "items"),
            )
        }
        return paths.firstNotNullOfOrNull { page.path(*it) as? JsonArray }
    }

    private fun trackPageTotal(page: JsonObject, isLiked: Boolean): Int? {
        val paths = if (isLiked) {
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
        return paths.firstNotNullOfOrNull { (page.path(*it) as? JsonObject)?.num("totalCount")?.toInt() }
    }

    private fun saveProfile(
        displayName: String,
        handle: String?,
        avatar: String?,
        region: String?,
        plan: String?,
        profileUrl: String?,
    ) {
        host.storage.set(KeyProfileName, displayName)
        host.storage.set(KeyProfileHandle, handle)
        host.storage.set(KeyProfileAvatar, avatar)
        host.storage.set(KeyProfileRegion, region)
        host.storage.set(KeyProfilePlan, plan)
        host.storage.set(KeyProfileUrl, profileUrl)
        host.storage.set(KeyAccountLabel, formatAccountLabel(displayName, region, plan))
        host.storage.set(KeyExpired, null)
        tokenVerified = true
    }

    private fun formatAccountLabel(name: String, region: String?, plan: String?): String =
        listOfNotNull(name.takeIf { it.isNotBlank() }, plan, region).joinToString(" · ").ifBlank { "Signed in" }

    private fun loadSavedQueries() {
        val raw = host.storage.get(KeyQueries) ?: return
        runCatching {
            json.decodeFromString<List<SavedQuery>>(raw).forEach { pathfinderQueries[it.name] = it }
        }
    }

    private fun persistSavedQueries() {
        runCatching {
            host.storage.set(KeyQueries, json.encodeToString(pathfinderQueries.values.toList()))
        }
    }

    private fun uriToUrl(uri: String?): String? {
        if (uri.isNullOrBlank()) return null
        val parts = uri.split(':')
        if (parts.size < 3 || parts[0] != "spotify") return null
        val kind = parts[parts.size - 2]
        val id = parts.last()
        return if (kind in setOf("playlist", "album", "track", "artist")) shareUrlFor(kind, id) else null
    }

    private fun parseObj(raw: String): JsonObject? =
        runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.num(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonElement.path(vararg keys: String): JsonElement? {
        var cur: JsonElement? = this
        for (k in keys) {
            cur = (cur as? JsonObject)?.get(k) ?: return null
        }
        return cur
    }

    private fun largestImage(array: JsonArray?): String? = array.orEmpty()
        .mapNotNull { it as? JsonObject }
        .maxByOrNull { it.num("width") ?: 0L }
        ?.str("url")

    private fun parseIsoMs(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        const val Id = ServiceIds.SPOTIFY
        const val LikedId = "spotify:liked"
        const val ChoiceQuality = "quality"
        const val ChoiceMarket = "market"
        const val OptionAac256 = "aac256"
        const val OptionAac128 = "aac128"
        const val MarketAuto = "auto"
        const val HeaderSpotifyToken = "mochy-spotify-token"
        const val HeaderWebPlayerQuery = "mochy-web-player-query"
        const val HeaderSpotifyCookie = ServiceHeaders.SPOTIFY_COOKIE

        private const val ApiBase = "https://api.spotify.com/v1"
        private const val DefaultWidevineLicenseUrl = "https://gue1-spclient.spotify.com/widevine-license/v1/audio/license"
        private const val MaxPages = 200
        private const val MissTtlMs = 20L * 60 * 1000
        private const val Base62Alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        private const val DesktopUserAgent =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36"

        private val MadeForYouKeywords = listOf(
            "discover weekly", "release radar", "daily mix", "daylist",
            "on repeat", "repeat rewind", "time capsule", "your top songs", "blend",
        )

        private val Markets = listOf(
            "US" to "United States", "GB" to "United Kingdom", "JP" to "Japan", "KR" to "South Korea",
            "ID" to "Indonesia", "SG" to "Singapore", "MY" to "Malaysia", "PH" to "Philippines",
            "TH" to "Thailand", "IN" to "India", "AU" to "Australia", "CA" to "Canada",
            "DE" to "Germany", "FR" to "France", "BR" to "Brazil", "MX" to "Mexico",
        )

        /** converts a 22-character Spotify base62 track ID into its 32-char lowercase hex GID for spclient metadata */
        fun base62ToHexGid(base62Id: String): String? {
            if (base62Id.isBlank()) return null
            var acc = BigInteger.ZERO
            val radix = BigInteger.valueOf(62)
            for (ch in base62Id) {
                val idx = Base62Alphabet.indexOf(ch)
                if (idx < 0) return null
                acc = acc.multiply(radix).add(BigInteger.valueOf(idx.toLong()))
            }
            val hex = acc.toString(16)
            return if (hex.length > 32) null else hex.padStart(32, '0')
        }

        private val LibraryQueryRegex = Regex("""^libraryV(\d+)$""")
        private val PlaylistUriRegex = Regex("""^spotify:(?:user:[^:]+:)?playlist:([A-Za-z0-9]+)$""")
        internal val SpotifyUrlRegex = Regex(
            """(?:open\.spotify\.com/(?:intl-[a-zA-Z-]+/)?(?:embed/)?(?:user/[^/?#]+/)?|spotify:(?:user:[^:]+:)?)(playlist|album|track)[/:]([A-Za-z0-9]{22})""",
            RegexOption.IGNORE_CASE,
        )
        private val NextDataRegex = Regex(
            """<script[^>]*id="?_?_NEXT_DATA__"?[^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val InitialStateRegex = Regex(
            """<script[^>]*id="?initial-state"?[^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val SessionScriptRegex = Regex(
            """<script[^>]*id="?session"?[^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val AppServerConfigRegex = Regex(
            """<script[^>]*id="?appServerConfig"?[^>]*>([^<]+)</script>""",
            RegexOption.IGNORE_CASE,
        )

        private const val KeyAccessToken = "access_token"
        private const val KeySpDc = "sp_dc"
        private const val KeyClientToken = "client_token"
        private const val KeyClientId = "client_id"
        private const val KeyClientVersion = "client_version"
        private const val KeyAppPlatform = "app_platform"
        private const val KeyAppVersion = "app_version"
        private const val KeyVerified = "verified"
        private const val KeyExpired = "expired"
        private const val KeyAccountLabel = "account_label"
        private const val KeyProfileName = "profile_name"
        private const val KeyProfileHandle = "profile_handle"
        private const val KeyProfileAvatar = "profile_avatar"
        private const val KeyProfileRegion = "profile_region"
        private const val KeyProfilePlan = "profile_plan"
        private const val KeyProfileUrl = "profile_url"
        private const val KeyQueries = "queries_json"

        private val AllStorageKeys = listOf(
            KeyAccessToken, KeySpDc, KeyClientToken, KeyClientId, KeyClientVersion,
            KeyAppPlatform, KeyAppVersion, KeyVerified, KeyExpired, KeyAccountLabel,
            KeyProfileName, KeyProfileHandle, KeyProfileAvatar, KeyProfileRegion,
            KeyProfilePlan, KeyProfileUrl, KeyQueries,
        )
    }
}
