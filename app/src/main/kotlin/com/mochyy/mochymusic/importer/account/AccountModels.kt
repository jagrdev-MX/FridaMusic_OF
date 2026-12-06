package com.mochyy.mochymusic.importer.account

import com.mochyy.mochymusic.importer.ImportedTrack
import com.mochyy.mochymusic.importer.obj
import com.mochyy.mochymusic.importer.string
import com.mochyy.mochymusic.importer.toImportedTrack
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.util.concurrent.ConcurrentHashMap

enum class AccountService(
    val route: String,
    val label: String,
    // where sign-in starts, null for youtube music which uses the app's own account
    val loginUrl: String?,
    // sites whose cookies and storage belong to this service, cleared when switching accounts
    val webOrigins: List<String>,
    // web player page origins where hooks and session capture are allowed to run
    val playerOrigins: Set<String> = emptySet(),
    // parent domains that the web player sends api requests to while signed in
    val apiHosts: Set<String> = emptySet(),
    // tidal's web player turns phones away so it opens as a desktop site from the start
    val desktopSite: Boolean = false,
) {
    SPOTIFY(
        route = "spotify",
        label = "Spotify",
        loginUrl = "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F",
        webOrigins = listOf(
            "https://accounts.spotify.com",
            "https://open.spotify.com",
            "https://www.spotify.com",
            "https://spotify.com",
            "https://challenge.spotify.com",
            "https://api.spotify.com",
            "https://api-partner.spotify.com",
        ),
        playerOrigins = setOf("https://open.spotify.com"),
        apiHosts = setOf("spotify.com"),
    ),
    APPLE_MUSIC(
        route = "apple_music",
        label = "Apple Music",
        // regionless path lets Apple route users directly to their own country's storefront
        loginUrl = "https://music.apple.com/library/playlists",
        webOrigins = listOf("https://music.apple.com", "https://idmsa.apple.com", "https://authorize.music.apple.com", "https://www.apple.com"),
        playerOrigins = setOf("https://music.apple.com"),
        apiHosts = setOf("apple.com"),
    ),
    TIDAL(
        route = "tidal",
        label = "Tidal",
        loginUrl = "https://listen.tidal.com/login",
        webOrigins = listOf("https://listen.tidal.com", "https://login.tidal.com", "https://tidal.com"),
        playerOrigins = setOf("https://listen.tidal.com"),
        apiHosts = setOf("tidal.com"),
        desktopSite = true,
    ),
    YOUTUBE_MUSIC(
        route = "youtube_music",
        label = "YouTube Music",
        loginUrl = null,
        webOrigins = emptyList(),
    );

    companion object {
        fun fromRoute(route: String?): AccountService? = entries.firstOrNull { it.route == route }
    }
}

data class RemotePlaylist(
    val id: String,
    val name: String,
    val trackCount: Int?,
    val subtitle: String? = null,
    // goes into liked songs instead of becoming a playlist
    val isLiked: Boolean = false,
    // the account's whole song library rather than a playlist, goes straight into library songs
    val isLibrary: Boolean = false,
    val coverUrl: String? = null,
)

// matches a playlist by name for a re-sync without a saved id, trying without a duplicate suffix too
internal fun List<RemotePlaylist>.named(name: String): RemotePlaylist? {
    val plain = name.replace(Regex("""\s\(\d+\)$"""), "")
    return firstOrNull { it.name == name }
        ?: firstOrNull { it.name == plain }
        ?: firstOrNull { it.name.equals(plain, ignoreCase = true) }
}

// a signed-in account's library, read on demand
interface AccountLibrary {
    val accountName: String?
    // the account's own picture, to start the mochy profile from
    val accountPhotoUrl: String? get() = null
    suspend fun playlists(): List<RemotePlaylist>
    suspend fun tracks(playlist: RemotePlaylist): List<ImportedTrack>
}

class AccountImportException(message: String, val signedOut: Boolean = false) : Exception(message)

// the service asked us to slow down or wait for more page data before trying again
class AccountRetryLater(val seconds: Long) : Exception()

// desktop chrome user agent used for tidal and spotify's desktop web player
internal const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36"

// pseudo header carrying a captured spotify pathfinder query as json
const val WEB_PLAYER_QUERY_HEADER = "mochy-web-player-query"

// pseudo header carrying spotify's /api/token or page session json so we know if a token is real or anonymous
const val SPOTIFY_TOKEN_HEADER = "mochy-spotify-token"

// one query the web player was seen making or that was extracted from its script bundle
class WebPlayerQuery(
    val name: String,
    val hash: String,
    val variables: JsonObject,
    val url: String,
    val post: Boolean,
    // true when read out of the bundle script rather than seen live on the wire
    val guessed: Boolean = false,
    val seenAtMs: Long = System.currentTimeMillis(),
)

// session tokens, client headers and pathfinder queries captured while the user signs in
class CapturedCredentials {
    private val bearers = LinkedHashMap<String, String>()
    private val bearerSeenAt = HashMap<String, Long>()
    private val verifiedUserTokens = LinkedHashSet<String>()
    private val anonymousTokens = HashSet<String>()
    private val tried = HashSet<String>()
    private val sessionHeaders = HashMap<String, String>()
    private val queries = LinkedHashMap<String, WebPlayerQuery>()
    private var spotifyClientId: String? = null
    private var spotifyClientVersion: String? = null

    @Volatile var appleUserToken: String? = null
        private set

    fun addHeader(name: String, value: String, url: String) {
        val trimmed = value.trim()
        when (name.trim().lowercase()) {
            "authorization" -> {
                if (!trimmed.startsWith("Bearer ", ignoreCase = true)) return
                val token = trimmed.substring(7).trim()
                if (token.length < 20) return
                synchronized(this) {
                    if (token in anonymousTokens) return
                    recordBearerLocked(token, hostOf(url))
                }
            }
            "media-user-token" -> if (trimmed.length >= 20) appleUserToken = trimmed
            "client-token", "app-platform", "spotify-app-version" ->
                if (trimmed.isNotEmpty()) synchronized(this) { sessionHeaders[name.trim().lowercase()] = trimmed }
            SPOTIFY_TOKEN_HEADER -> parseSpotifyToken(trimmed)
            WEB_PLAYER_QUERY_HEADER -> parseQuery(trimmed)?.let { query ->
                synchronized(this) {
                    val known = queries[query.name]
                    // a live query seen on the network always replaces one guessed from a script bundle
                    if (known == null || (known.guessed && !query.guessed)) queries[query.name] = query
                }
            }
        }
    }

    // lets the connector cache a freshly minted client-token so every follow-up request reuses it
    fun putSessionHeader(name: String, value: String) {
        val key = name.trim().lowercase()
        val cleaned = value.trim()
        if (key.isEmpty() || cleaned.isEmpty()) return
        synchronized(this) { sessionHeaders[key] = cleaned }
    }

    private fun parseSpotifyToken(raw: String) {
        val json = AccountHttp.parse(raw) ?: return
        synchronized(this) {
            json.string("clientId")?.takeIf { it.isNotBlank() }?.let { spotifyClientId = it }
            json.string("clientVersion")?.takeIf { it.isNotBlank() }?.let { spotifyClientVersion = it }
            val token = json.string("token")?.trim()?.takeIf { it.length >= 20 } ?: return
            val anonymous = (json["anonymous"] as? JsonPrimitive)?.booleanOrNull
            if (anonymous == true) {
                anonymousTokens += token
                verifiedUserTokens.remove(token)
                bearers.remove(token)
                bearerSeenAt.remove(token)
                return
            }
            anonymousTokens.remove(token)
            if (anonymous == false) {
                verifiedUserTokens.remove(token)
                verifiedUserTokens += token
            }
            recordBearerLocked(token, "open.spotify.com")
        }
    }

    private fun recordBearerLocked(token: String, host: String) {
        bearers.remove(token)
        bearers[token] = host
        bearerSeenAt.getOrPut(token) { System.currentTimeMillis() }
        while (bearers.size > MAX_TOKENS) {
            val oldest = bearers.keys.first()
            bearers.remove(oldest)
            bearerSeenAt.remove(oldest)
            verifiedUserTokens.remove(oldest)
        }
    }

    // web player client headers such as client-token, app-platform and spotify-app-version
    fun sessionHeaders(): Map<String, String> = synchronized(this) { HashMap(sessionHeaders) }

    fun spotifyClientId(): String? = synchronized(this) { spotifyClientId }

    fun spotifyClientVersion(): String? = synchronized(this) { spotifyClientVersion }

    // first query seen under each name, preferring live captures over bundle-extracted ones
    fun queries(): List<WebPlayerQuery> = synchronized(this) { queries.values.toList() }

    private fun parseQuery(raw: String): WebPlayerQuery? {
        val json = AccountHttp.parse(raw) ?: return null
        return WebPlayerQuery(
            name = json.string("name") ?: return null,
            hash = json.string("hash") ?: return null,
            variables = json["variables"].obj() ?: JsonObject(emptyMap()),
            url = json.string("url")?.takeIf { it.startsWith("https://") } ?: return null,
            post = (json["post"] as? JsonPrimitive)?.booleanOrNull ?: false,
            guessed = (json["guessed"] as? JsonPrimitive)?.booleanOrNull ?: false,
        )
    }

    // newest first, skipping tokens already marked dead or confirmed anonymous
    fun untriedBearers(hostSuffix: String): List<String> = synchronized(this) {
        val ordered = LinkedHashSet<String>()
        verifiedUserTokens.toList().asReversed().forEach { token ->
            val host = bearers[token].orEmpty()
            if (token !in tried && token !in anonymousTokens && (host.isEmpty() || host.endsWith(hostSuffix))) {
                ordered += token
            }
        }
        bearers.entries.toList().asReversed().forEach { (token, host) ->
            if (token !in tried && token !in anonymousTokens && (host.isEmpty() || host.endsWith(hostSuffix))) {
                ordered += token
            }
        }
        ordered.toList()
    }

    fun newestBearer(hostSuffix: String): String? = synchronized(this) {
        verifiedUserTokens.lastOrNull { token ->
            val host = bearers[token].orEmpty()
            token !in anonymousTokens && (host.isEmpty() || host.endsWith(hostSuffix))
        } ?: bearers.entries.lastOrNull { (token, host) ->
            token !in anonymousTokens && (host.isEmpty() || host.endsWith(hostSuffix))
        }?.key
    }

    // every non-anonymous token seen for hostSuffix, verified user tokens first, newest first
    fun bearers(hostSuffix: String): List<String> = synchronized(this) {
        val ordered = LinkedHashSet<String>()
        verifiedUserTokens.toList().asReversed().forEach { token ->
            val host = bearers[token].orEmpty()
            if (token !in anonymousTokens && (host.isEmpty() || host.endsWith(hostSuffix))) ordered += token
        }
        bearers.entries.toList().asReversed().forEach { (token, host) ->
            if (token !in anonymousTokens && (host.isEmpty() || host.endsWith(hostSuffix))) ordered += token
        }
        ordered.toList()
    }

    fun isVerifiedUserToken(token: String): Boolean = synchronized(this) { token in verifiedUserTokens }

    fun markAnonymous(token: String) {
        synchronized(this) {
            anonymousTokens += token
            verifiedUserTokens.remove(token)
            bearers.remove(token)
            bearerSeenAt.remove(token)
        }
    }

    // how long ago token was first seen, or 0 for one never seen
    fun bearerAgeMs(token: String): Long = synchronized(this) {
        bearerSeenAt[token]?.let { System.currentTimeMillis() - it } ?: 0
    }

    fun isTried(key: String): Boolean = synchronized(this) { key in tried }

    fun markTried(key: String) {
        synchronized(this) { tried += key }
    }

    fun clear() {
        synchronized(this) {
            bearers.clear()
            bearerSeenAt.clear()
            verifiedUserTokens.clear()
            anonymousTokens.clear()
            tried.clear()
            sessionHeaders.clear()
            queries.clear()
            spotifyClientId = null
            spotifyClientVersion = null
        }
        appleUserToken = null
    }

    private fun hostOf(url: String): String =
        runCatching { java.net.URI(url).host }.getOrNull()?.lowercase().orEmpty()

    private companion object {
        const val MAX_TOKENS = 24
    }
}

// turns captured credentials into a library once they belong to a signed-in account
interface AccountConnector {
    suspend fun connect(credentials: CapturedCredentials): AccountLibrary?
}

/** adapts an already signed-in ServiceIntegrationModule so account imports and re-syncs work without re-prompting WebView */
internal class ServiceIntegrationAccountLibrary(
    private val module: ServiceIntegrationModule,
    override val accountName: String?,
    override val accountPhotoUrl: String?,
) : AccountLibrary {
    private val playlistCache = ConcurrentHashMap<String, IntegrationPlaylist>()

    override suspend fun playlists(): List<RemotePlaylist> {
        val list = module.playlists(limit = 500)
        playlistCache.clear()
        return list.map { p ->
            playlistCache[p.id] = p
            RemotePlaylist(
                id = p.id,
                name = p.name,
                trackCount = p.trackCount,
                subtitle = when {
                    p.isLiked -> "Imports as Liked songs"
                    p.isLibrary -> p.description ?: "Every song in your library, into Library → Songs"
                    !p.ownerName.isNullOrBlank() -> "by ${p.ownerName}"
                    else -> null
                },
                isLiked = p.isLiked,
                isLibrary = p.isLibrary,
                coverUrl = p.artworkUrl,
            )
        }
    }

    override suspend fun tracks(playlist: RemotePlaylist): List<ImportedTrack> {
        val target = playlistCache[playlist.id] ?: IntegrationPlaylist(
            id = playlist.id,
            name = playlist.name,
            trackCount = playlist.trackCount,
            artworkUrl = playlist.coverUrl,
            isLiked = playlist.isLiked,
            isLibrary = playlist.isLibrary,
        )
        return module.playlistTracks(target).map { it.toImportedTrack() }
    }

    companion object {
        suspend fun fromModule(module: ServiceIntegrationModule?): AccountLibrary? {
            if (module == null) return null
            if (module.accountState() !is AccountState.SignedIn) return null
            val verified = runCatching { module.verifyAccount() }.getOrNull() ?: return null
            if (verified !is AccountState.SignedIn) return null
            val profile = module.profile()
            return ServiceIntegrationAccountLibrary(
                module = module,
                accountName = profile?.displayName ?: verified.label,
                accountPhotoUrl = profile?.avatarUrl,
            )
        }
    }
}
