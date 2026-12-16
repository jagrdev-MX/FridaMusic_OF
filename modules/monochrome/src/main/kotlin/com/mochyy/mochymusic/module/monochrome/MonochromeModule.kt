package com.mochyy.mochymusic.module.monochrome

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.CatalogTrack
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.MatchedTrack
import com.mochyy.mochymusic.module.ModuleChoice
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleInfo
import com.mochyy.mochymusic.module.ModuleServer
import com.mochyy.mochymusic.module.NO_ACCOUNT_LABEL
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.ServerListModule
import com.mochyy.mochymusic.module.ServerProblem
import com.mochyy.mochymusic.module.SignInSpec
import com.mochyy.mochymusic.module.SourceModule
import com.mochyy.mochymusic.module.StreamOption
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.TrackMatcher
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.module.WebCheck
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

// lossless flac from monochrome's own track streamer, and from any server people add off a monochrome site (docs/notes/modules.md)
class MonochromeModule : SourceModule, ServerListModule {

    override val info = ModuleInfo(
        id = Id,
        name = "Monochrome",
        version = "2.2",
        description = "Monochrome catalog and audio with an interactive check, no account needed",
        sourceUrl = "https://github.com/monochrome-music/mobile",
    )

    // the two kinds of server monochrome sites play from: its own track streamer, and the audio relay some forks run
    internal enum class Kind { Streamer, Relay }

    internal data class Server(val url: String, val kind: Kind, val name: String)

    // where a song streams from, and the file's first bytes to check it by
    private class Opened(val url: String, val head: ByteArray)

    private lateinit var host: ModuleHost
    private val json = Json { ignoreUnknownKeys = true }
    private val matches = ConcurrentHashMap<String, CatalogTrack>()
    private val misses = ConcurrentHashMap<String, Long>()

    // the servers people added, tried before the built-in one since they were added for a reason
    @Volatile
    private var added: List<Server> = emptyList()

    // Legacy custom servers stay stored, but are never an automatic escape route from Conductor.
    private val all: List<Server> get() = listOf(DefaultServer) + added

    private val headers: Map<String, String> get() = mapOf("Accept" to "application/json", "User-Agent" to userAgent)
    private val streamHeaders: Map<String, String> get() = mapOf("User-Agent" to userAgent)
    private val pageHeaders: Map<String, String> get() = streamHeaders
    private val relayHeaders: Map<String, String> get() = headers + ("X-Relay-Client" to "relay/2")
    private val userAgent: String get() = host.providerUserAgent ?: "FridaMusic/unknown (Android; unknown)"

    // what monochrome's api handed out after its quick check: the value streams carry as s (blank when it says none is needed) and when it runs out, in unix seconds
    private class Session(val value: String, val expiresAt: Long)

    @Volatile
    private var session: Session? = null
    private val checkLock = Any()
    private var checking: CompletableFuture<Session?>? = null
    // a check that didn't pass rests longer each time, so a phone nobody's looking at doesn't open a browser for every song
    private var failedChecks = 0
    private var lastFailedAt = 0L
    @Volatile private var retryAfterCheckAt = 0L

    override fun attach(host: ModuleHost) {
        this.host = host
        added = readServers()
        session = readSession()
    }

    override val signIn: SignInSpec? = null

    /** Start the official check as soon as the user enables this built-in provider. */
    fun prepareSession() {
        if (liveSession() == null) startCheck(force = true)
    }

    override val choices: List<ModuleChoice>
        get() = if (added.isEmpty()) emptyList() else listOf(ModuleChoice(
            "server", "Server", all.map { StreamOption(it.url, it.name, it.url) },
        ))

    override val servers: List<ModuleServer>
        get() = all.map { ModuleServer(it.url, it.name, builtIn = it == DefaultServer) }

    // a failed server is only left alone for a while, since playback passes over a module that isn't signed in and nothing would check it again
    override fun accountState(): AccountState {
        val reasons = listOf(DefaultServer).map { downReason(it) }
        val down = reasons.filterNotNull()
        return if (down.size == reasons.size) AccountState.Expired(down.first()) else AccountState.SignedIn(NO_ACCOUNT_LABEL)
    }

    override fun onSignInHeader(name: String, value: String, url: String): Boolean = false

    override suspend fun verifyAccount(): AccountState {
        val reachable = listOf(DefaultServer).count { reachable(it) }
        return when {
            reachable == 0 -> accountState()
            all.size == 1 -> AccountState.SignedIn("$NO_ACCOUNT_LABEL ┬╖ server reachable")
            else -> AccountState.SignedIn("$NO_ACCOUNT_LABEL ┬╖ $reachable of ${all.size} servers reachable")
        }
    }

    override fun signOut() {
        matches.clear()
        misses.clear()
        forgetSession()
    }

    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult =
        diagnose(track, picks, Quiet)

    override suspend fun diagnose(track: TrackQuery, picks: Map<String, String>, report: (DiagnosticStep) -> Unit): ResolveResult {
        // a server that just failed waits its turn, unless every one of them did
        val selected = all.firstOrNull { it.url == picks["server"] } ?: DefaultServer
        val usable = listOf(selected).filter { downReason(it) == null }
        if (usable.isEmpty()) return ResolveResult.Unavailable("Monochrome is temporarily unavailable")
        var result: ResolveResult = ResolveResult.NotFound("Not on Monochrome")
        for (server in usable) {
            result = resolveOn(server, track, report)
            if (result is ResolveResult.Found) return result
        }
        return result
    }

    private fun resolveOn(server: Server, track: TrackQuery, report: (DiagnosticStep) -> Unit): ResolveResult {
        val key = "${server.url}|${track.title}|${track.artists.joinToString(",")}"
        val missedAt = misses[key]
        if (missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) {
            report(DiagnosticStep("Find the song", false, "Not on ${server.name}"))
            return ResolveResult.NotFound("Not on Monochrome")
        }

        report(DiagnosticStep("Find the song", null, "Searching ${server.name}ΓÇª"))
        val found = matches[key] ?: run {
            val query = "${track.artists.firstOrNull().orEmpty()} ${TrackMatcher.core(track.title)}".trim()
            val response = runCatching { host.http(searchRequest(server, query, SearchLimit)) }.getOrElse {
                val reason = "${server.name} didn't answer"
                report(DiagnosticStep("Find the song", false, reason))
                markDown(server.url, reason)
                return ResolveResult.Unavailable(reason)
            }
            if (!response.ok) {
                if (response.code in setOf(429, 502, 503)) markDown(server.url, "${server.name} is busy",
                    if (response.header("Retry-After") != null) retryAfterMs(response) else 30_000L)
                report(DiagnosticStep("Find the song", false, "${server.name} answered ${response.code}"))
                return ResolveResult.Unavailable("${server.name} answered ${response.code}")
            }
            clearDown(server.url)
            val best = TrackMatcher.ranked(track, tracksIn(server.kind, response.text)).firstOrNull()
            if (best == null) {
                misses[key] = System.currentTimeMillis()
                report(DiagnosticStep("Find the song", false, "No matching recording of ΓÇ£${track.title}ΓÇ¥"))
                return ResolveResult.NotFound("No matching recording on Monochrome")
            }
            matches[key] = best.track
            best.track
        }
        report(DiagnosticStep("Find the song", true, "${found.title} ┬╖ ${found.artist}"))

        // the head of the file: it should open as flac, and its streaminfo says how fine it is
        report(DiagnosticStep("Stream", null, "Opening the streamΓÇª"))
        if (server == DefaultServer) return resolveConductor(track, found, report)
        val opened = open(server, found.id, report)
        if (opened == null) {
            val reason = if (needsSession(server) && liveSession() == null) "Monochrome's quick check hasn't passed yet" else "${server.name} gave no stream"
            report(DiagnosticStep("Stream", false, reason))
            return ResolveResult.Unavailable(reason)
        }
        val info = flacInfo(opened.head)
        if (info == null) {
            report(DiagnosticStep("Stream", false, "Not a FLAC file"))
            return ResolveResult.Unavailable("Monochrome's stream isn't FLAC")
        }
        report(DiagnosticStep("Stream", true, info.label))

        return ResolveResult.Found(
            SourceStream(
                url = opened.url,
                format = StreamFormat.Progressive,
                headers = streamHeaders,
                sourceLabel = "Monochrome",
                qualityLabel = info.shortLabel,
                codec = "FLAC",
                sampleRateHz = info.sampleRate,
                matched = MatchedTrack(
                    id = found.id,
                    title = found.title,
                    artist = found.artist,
                    album = found.album,
                    durationMs = found.durationMs,
                    confidence = TrackMatcher.score(track, found),
                ),
            )
        )
    }

    /** A fresh play grant is requested for every resolution. Only catalog matches are cached. */
    private fun resolveConductor(track: TrackQuery, found: CatalogTrack, report: (DiagnosticStep) -> Unit): ResolveResult {
        var renewed = false
        var failedRid: String? = null
        repeat(3) { attempt ->
            val sessionValue = sessionFor(report) ?: return ResolveResult.Unavailable("Monochrome verification is pending")
            val path = "$ApiRoot/v2/play/${enc(found.id)}?q=lossless" +
                (failedRid?.let { "&failed=${enc(it)}" } ?: "")
            val response = host.httpOrNull(HttpRequest(withSession(path, sessionValue), headers = headers))
                ?: return ResolveResult.Unavailable("Monochrome did not answer")
            when (response.code) {
                401 -> {
                    if (renewed) return ResolveResult.Unavailable("Monochrome verification expired")
                    renewed = true
                    forgetSession()
                    return@repeat
                }
                403 -> return ResolveResult.Unavailable("Monochrome denied this request")
                404 -> return ResolveResult.NotFound("No Monochrome source for this recording")
                410 -> {
                    if (attempt == 2) return ResolveResult.Unavailable("Monochrome playback link expired")
                    return@repeat
                }
                429, 502, 503 -> {
                    markDown(ApiRoot, "Monochrome is busy",
                        if (response.header("Retry-After") != null) retryAfterMs(response) else 30_000L)
                    return ResolveResult.Unavailable("Monochrome is busy (${response.code})")
                }
            }
            if (!response.ok) return ResolveResult.Unavailable("Monochrome answered ${response.code}")
            val descriptor = runCatching { json.parseToJsonElement(response.text) as? JsonObject }.getOrNull()
                ?: return ResolveResult.Unavailable("Invalid Monochrome playback response")
            val rid = descriptor.string("rid")?.takeIf { it.isNotBlank() }
                ?: return ResolveResult.Unavailable("Missing Monochrome request ID")
            val rawUrl = descriptor.string("url") ?: return ResolveResult.Unavailable("Missing Monochrome audio URL")
            val url = if (rawUrl.startsWith("/a/")) "$ApiRoot$rawUrl" else rawUrl
            if (!url.startsWith("https://")) return ResolveResult.Unavailable("Invalid Monochrome audio URL")
            val expiry = (descriptor["exp"] as? JsonPrimitive)?.longOrNull
                ?: return ResolveResult.Unavailable("Missing Monochrome URL expiry")
            if (expiry <= nowSeconds() + 60) {
                if (attempt == 2) return ResolveResult.Unavailable("Expired Monochrome audio URL")
                return@repeat
            }
            val started = System.currentTimeMillis()
            val probe = host.httpOrNull(HttpRequest(url, headers = streamHeaders + HeadRange))
            val elapsed = System.currentTimeMillis() - started
            val lossless = (descriptor["lossless"] as? JsonPrimitive)?.booleanOrNull == true ||
                probe?.header("X-Lossless") == "1"
            val format = descriptor.string("format")?.lowercase().orEmpty()
            val info = if (probe?.ok == true) flacInfo(probe.body) else null
            val actualLossless = info != null || (lossless && format == "flac" && probe?.ok == true)
            val ok = probe?.ok == true && probe.body.isNotEmpty()
            val note = buildJsonObject {
                put("ok", ok)
                put("ms", elapsed)
                put("lossless", actualLossless)
            }.toString().encodeToByteArray()
            host.httpOrNull(HttpRequest("$ApiRoot/v2/report/${enc(rid)}", method = "POST",
                headers = streamHeaders, body = note, contentType = "text/plain"))
            if (ok) {
                clearDown(ApiRoot)
                val codec = if (actualLossless) "FLAC" else when (format) {
                    "m4a" -> "AAC"
                    "ogg" -> "Opus"
                    "mp3" -> "MP3"
                    else -> probe?.header("Content-Type")?.substringAfter("audio/", "")?.uppercase()
                        ?.takeIf { it.isNotBlank() && !it.contains("FLAC") } ?: "Audio"
                }
                report(DiagnosticStep("Stream", true, info?.label ?: codec))
                return ResolveResult.Found(SourceStream(
                    url = url, format = StreamFormat.Progressive, headers = streamHeaders,
                    sourceLabel = "Monochrome", qualityLabel = info?.shortLabel ?: codec,
                    codec = codec, sampleRateHz = info?.sampleRate,
                    matched = MatchedTrack(found.id, found.title, found.artist, found.album,
                        found.durationMs, TrackMatcher.score(track, found)),
                ))
            }
            if (probe?.code == 429 || probe?.code == 502 || probe?.code == 503) {
                markDown(ApiRoot, "Monochrome audio is busy",
                    probe?.takeIf { it.header("Retry-After") != null }?.let(::retryAfterMs) ?: 30_000L)
                return ResolveResult.Unavailable("Monochrome audio is busy")
            }
            if (probe?.code == 403) return ResolveResult.Unavailable("Monochrome denied audio access")
            if (attempt == 2) return ResolveResult.Unavailable("Monochrome audio could not be opened")
            failedRid = rid
        }
        return ResolveResult.Unavailable("Monochrome audio could not be opened")
    }

    private fun open(server: Server, id: String, report: (DiagnosticStep) -> Unit): Opened? = when (server.kind) {
        Kind.Streamer -> openStreamer(server, id, report)
        // the relay finds the file on the first ask and hands back a link of its own, which plays without the relay's header
        Kind.Relay -> {
            val response = host.httpOrNull(HttpRequest("${server.url}/s/${enc(id)}?q=flac", headers = relayHeaders + HeadRange))?.takeIf { it.ok }
            val link = response?.header("X-Relay-Stream")?.takeIf { it.startsWith("${originOf(server.url)}/") }
            if (response != null && link != null) Opened(link, response.body) else null
        }
    }

    // monochrome's own servers only stream to a session from its quick check, one they turn down is dropped and the check runs once more
    private fun openStreamer(server: Server, id: String, report: (DiagnosticStep) -> Unit): Opened? {
        val base = "${server.url}/track/$id"
        val gated = needsSession(server)
        var held = if (gated) sessionFor(report) ?: return null else null
        repeat(2) { attempt ->
            val url = withSession(base, held)
            val response = host.httpOrNull(HttpRequest(url, headers = streamHeaders + HeadRange))
            if (response?.ok == true) return Opened(url, response.body)
            if (response?.code == 429) markDown(server.url, "${server.name} is busy", retryAfterMs(response))
            if (!gated || response?.code != 401 || attempt == 1) return null
            forgetSession()
            held = sessionFor(report) ?: return null
        }
        return null
    }

    private fun searchRequest(server: Server, query: String, limit: Int): HttpRequest = when (server.kind) {
        Kind.Streamer -> HttpRequest("${server.url}/${if (server == DefaultServer) "catalog/" else ""}search/tracks?q=${enc(query)}&limit=$limit", headers = headers)
        Kind.Relay -> HttpRequest("${server.url}/search?q=${enc(query)}&n=$limit", headers = relayHeaders)
    }

    private fun tracksIn(kind: Kind, text: String): List<CatalogTrack> = when (kind) {
        Kind.Streamer -> tracksIn(text)
        Kind.Relay -> relayTracksIn(text)
    }

    internal fun tracksIn(text: String): List<CatalogTrack> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val tracks = root["tracks"] as? JsonArray ?: return emptyList()
        return tracks.mapNotNull { element ->
            val t = element as? JsonObject ?: return@mapNotNull null
            if ((t["playable"] as? JsonPrimitive)?.booleanOrNull == false) return@mapNotNull null
            val id = t.string("trackId") ?: t.string("id") ?: return@mapNotNull null
            val artists = (t["artists"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.string("displayName") ?: (it as? JsonObject)?.string("name") }
                ?.takeIf { it.isNotEmpty() }
                ?: (t["artistNames"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            val duration = (t["duration"] as? JsonPrimitive)?.longOrNull
            CatalogTrack(
                id = id,
                title = t.string("title") ?: return@mapNotNull null,
                artist = artists.joinToString(", "),
                album = t.string("albumTitle") ?: t.string("releaseTitle"),
                durationMs = duration,
                isrc = t.string("isrc"),
            )
        }
    }

    // the relay's search: every artist on one line joined by a bare &, and seconds
    internal fun relayTracksIn(text: String): List<CatalogTrack> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val rows = root["data"] as? JsonArray ?: return emptyList()
        return rows.mapNotNull { element ->
            val t = element as? JsonObject ?: return@mapNotNull null
            CatalogTrack(
                id = t.string("id") ?: return@mapNotNull null,
                title = t.string("title") ?: return@mapNotNull null,
                artist = t.string("artist").orEmpty().split(RelayArtistJoin).joinToString(", ") { it.trim() },
                album = t.string("album")?.takeIf { it.isNotBlank() },
                durationMs = (t["duration"] as? JsonPrimitive)?.longOrNull?.let { if (it > 10_000) it else it * 1000 },
                isrc = t.string("isrc"),
            )
        }
    }

    // ---- monochrome's quick check ---------------------------------------------------------------

    // a session with time left plays straight away and one near its end is renewed alongside, with none the song waits a few seconds for the check
    private fun sessionFor(report: (DiagnosticStep) -> Unit): String? {
        val testing = report !== Quiet
        val held = liveSession()
        if (held != null && held.expiresAt - RenewAheadS > nowSeconds()) return held.value
        val running = startCheck(force = testing)
        if (held != null) return held.value
        if (running == null) return null
        report(DiagnosticStep("Quick check", null, "Running Monochrome's quick checkΓÇª"))
        val fresh = runCatching { running.get(if (testing) TestCheckWaitMs else CheckWaitMs, TimeUnit.MILLISECONDS) }.getOrNull()
        report(DiagnosticStep("Quick check", fresh != null, if (fresh != null) "Passed" else "Not passed yet; FridaMusic will show the challenge when interaction is needed"))
        return fresh?.value
    }

    // one check for every song that asks at once, and none while a failed one rests unless someone's testing the module
    private fun startCheck(force: Boolean): CompletableFuture<Session?>? = synchronized(checkLock) {
        checking?.let { return it }
        if (System.currentTimeMillis() < retryAfterCheckAt) return null
        val rest = CheckRestMs[failedChecks.coerceAtMost(CheckRestMs.lastIndex)]
        if (!force && System.currentTimeMillis() - lastFailedAt < rest) return null
        val future = CompletableFuture<Session?>()
        checking = future
        thread(name = "MonochromeCheck", isDaemon = true) {
            val fresh = runCatching { newSession() }.getOrNull()
            synchronized(checkLock) {
                checking = null
                if (fresh != null) {
                    failedChecks = 0
                } else {
                    failedChecks++
                    lastFailedAt = System.currentTimeMillis()
                }
            }
            future.complete(fresh)
        }
        future
    }

    // cloudflare's check runs on monochrome's own page in mochy's browser, and its token is traded for a session at monochrome's api
    private fun newSession(): Session? {
        val token = host.webCheck(WebCheck(CheckUrl, TurnstileField, "Monochrome")) ?: return null
        val body = buildJsonObject { put("token", token) }.toString().encodeToByteArray()
        val response = host.httpOrNull(HttpRequest(SessionUrl, method = "POST", headers = headers, body = body, contentType = "application/json"))
        if (response?.ok != true) {
            if (response?.code == 429) retryAfterCheckAt = System.currentTimeMillis() + (response?.let(::retryAfterMs) ?: UnreachableRetryMs)
            host.log("Monochrome turned the quick check down (${response?.code ?: "offline"})")
            return null
        }
        val root = runCatching { json.parseToJsonElement(response.text) as? JsonObject }.getOrNull() ?: return null
        val value = root.string("session").orEmpty()
        val now = nowSeconds()
        // Never persist a nonempty session without a valid expiry.
        val expiresAt = if (value.isEmpty()) now + NoSessionS else
            (root["expires"] as? JsonPrimitive)?.longOrNull?.takeIf { it > now } ?: return null
        val fresh = Session(value, expiresAt)
        session = fresh
        host.storage.set(SessionKey, value)
        host.storage.set(SessionExpiresKey, expiresAt.toString())
        return fresh
    }

    private fun liveSession(): Session? = session?.takeIf { it.expiresAt > nowSeconds() }

    private fun readSession(): Session? {
        val value = host.storage.get(SessionKey) ?: return null
        val expiresAt = host.storage.get(SessionExpiresKey)?.toLongOrNull() ?: return null
        return Session(value, expiresAt)
    }

    private fun forgetSession() {
        session = null
        host.storage.set(SessionKey, null)
        host.storage.set(SessionExpiresKey, null)
    }

    // only monochrome's own servers ask for it, ones people add from other sites don't
    private fun needsSession(server: Server): Boolean = hostOf(server.url) in SessionHosts

    private fun withSession(url: String, value: String?): String =
        if (value.isNullOrEmpty()) url else "$url${if ('?' in url) '&' else '?'}s=${enc(value)}"

    private fun nowSeconds(): Long = System.currentTimeMillis() / 1000

    // ---- servers people add ---------------------------------------------------------------------

    override suspend fun addServer(link: String): ServerProblem? {
        val (base, origin) = linkParts(link) ?: return ServerProblem.NotALink
        // a server's own link answers a search, a site's doesn't, so then its scripts get read for the server it plays from
        val direct = listOf(base, origin).distinct().firstNotNullOfOrNull { identify(it) }
        val found = direct ?: run {
            val page = host.httpOrNull(HttpRequest(origin, headers = pageHeaders)) ?: return ServerProblem.Unreachable
            if (!page.ok) return ServerProblem.NotAServer
            serverInSite(origin, page.text)?.copy(name = hostOf(origin))
        } ?: return ServerProblem.NotAServer
        if (all.any { it.url == found.url }) return ServerProblem.AlreadyAdded
        added = added + found
        saveServers()
        clearDown(found.url)
        return null
    }

    override fun removeServer(url: String) {
        added = added.filterNot { it.url == url }
        saveServers()
        clearDown(url)
        matches.keys.removeIf { it.startsWith("$url|") }
        misses.keys.removeIf { it.startsWith("$url|") }
    }

    // which kind of server answers a search at this link, if either does
    private fun identify(base: String): Server? = Kind.entries.firstNotNullOfOrNull { kind ->
        val server = Server(base, kind, hostOf(base))
        host.httpOrNull(searchRequest(server, "test", 1))?.takeIf { it.ok && answersSearch(kind, it.text) }?.let { server }
    }

    // a real search answer of that kind, not a web page or some other api that happens to say 200
    private fun answersSearch(kind: Kind, text: String): Boolean {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return false
        return root[if (kind == Kind.Streamer) "tracks" else "data"] is JsonArray
    }

    // a monochrome site names its server in its own scripts, so each server-looking link in them gets tried
    private fun serverInSite(origin: String, html: String): Server? = ScriptSrc.findAll(html)
        .mapNotNull { runCatching { URI("$origin/").resolve(it.groupValues[1]).toString() }.getOrNull() }
        .filter { it.startsWith("$origin/") }
        .take(MaxScripts)
        .mapNotNull { script -> host.httpOrNull(HttpRequest(script, headers = pageHeaders))?.takeIf { it.ok }?.text }
        .flatMap { script -> ServerLink.findAll(script).map { it.value } }
        .filter { link -> hostOf(link).let { it.startsWith("tracks.") || "relay" in it } }
        .distinct()
        .take(MaxCandidates)
        .firstNotNullOfOrNull { identify(it) }

    // a pasted link as its own base and its site's origin, spaces and a missing https:// forgiven
    private fun linkParts(link: String): Pair<String, String>? {
        val text = link.trim().replace(" ", "%20").let { if ("://" in it) it else "https://$it" }
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank()) return null
        val origin = "${uri.scheme}://${uri.rawAuthority}"
        return (origin + uri.rawPath.orEmpty()).trimEnd('/') to origin
    }

    private fun readServers(): List<Server> = runCatching {
        val saved = json.parseToJsonElement(host.storage.get(ServersKey) ?: return emptyList()) as JsonArray
        saved.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val kind = Kind.entries.firstOrNull { it.name == o.string("kind") } ?: return@mapNotNull null
            Server(o.string("url") ?: return@mapNotNull null, kind, o.string("name").orEmpty())
        }
    }.getOrDefault(emptyList())

    private fun saveServers() {
        val list = buildJsonArray {
            added.forEach { server ->
                addJsonObject {
                    put("url", server.url)
                    put("kind", server.kind.name)
                    put("name", server.name)
                }
            }
        }
        host.storage.set(ServersKey, list.toString())
    }

    // ---- servers that didn't answer -------------------------------------------------------------

    // one small search, and the server's mark set or cleared by how it went
    private fun reachable(server: Server): Boolean {
        val response = host.httpOrNull(searchRequest(server, "test", 1))
        if (response?.ok == true) {
            clearDown(server.url)
            return true
        }
        markDown(server.url, "${server.name} didn't answer (${response?.code ?: "offline"})",
            if (response?.code == 429) response?.let(::retryAfterMs) ?: UnreachableRetryMs else UnreachableRetryMs)
        return false
    }

    // kept in storage so a restart remembers, and set by a song's lookup too, so a dead server costs one song a timeout, not every song
    private fun markDown(url: String, reason: String, restMs: Long = UnreachableRetryMs) {
        host.storage.set("$DownKey$url", reason)
        host.storage.set("$DownAtKey$url", (System.currentTimeMillis() + restMs - UnreachableRetryMs).toString())
    }

    private fun retryAfterMs(response: HttpResponse): Long {
        val value = response.header("Retry-After") ?: return UnreachableRetryMs
        val seconds = value.toLongOrNull()?.coerceIn(1L, 3600L)?.times(1000L)
        val date = runCatching {
            java.time.ZonedDateTime.parse(value, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant().toEpochMilli() - System.currentTimeMillis()
        }.getOrNull()
        return (seconds ?: date ?: UnreachableRetryMs).coerceIn(1_000L, 3_600_000L)
    }

    private fun clearDown(url: String) = host.storage.set("$DownKey$url", null)

    // why the server is being left alone right now, null once its time is up
    private fun downReason(server: Server): String? {
        val reason = host.storage.get("$DownKey${server.url}") ?: return null
        val markedAt = host.storage.get("$DownAtKey${server.url}")?.toLongOrNull() ?: 0L
        return reason.takeIf { System.currentTimeMillis() - markedAt < UnreachableRetryMs }
    }

    /** what a FLAC file's STREAMINFO says: its bit depth and sample rate */
    internal class FlacInfo(val bitsPerSample: Int, val sampleRate: Int) {
        val hiRes: Boolean get() = bitsPerSample > 16 || sampleRate > 48_000
        private val rate: String get() = if (sampleRate % 1000 == 0) "${sampleRate / 1000}" else String.format("%.1f", sampleRate / 1000.0)
        val shortLabel: String get() = if (hiRes) "Hi-Res FLAC" else "FLAC"
        val label: String get() = "$shortLabel ┬╖ $bitsPerSample-bit / $rate kHz"
    }

    // the flac marker then the streaminfo block, 4 bytes of header then after the block and frame sizes 20 bits of sample rate, 3 of channels minus 1 and 5 of bits per sample minus 1
    internal fun flacInfo(bytes: ByteArray): FlacInfo? {
        if (bytes.size < 4 || bytes.copyOfRange(0, 4).decodeToString() != "fLaC") return null
        if (bytes.size < 4 + 4 + 18) return FlacInfo(16, 44_100)
        val b = bytes.copyOfRange(8, 26).map { it.toInt() and 0xff }
        val sampleRate = (b[10] shl 12) or (b[11] shl 4) or (b[12] shr 4)
        val bits = (((b[12] and 0x01) shl 4) or (b[13] shr 4)) + 1
        return if (sampleRate in 8_000..768_000 && bits in 8..32) FlacInfo(bits, sampleRate) else FlacInfo(16, 44_100)
    }

    private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private fun ModuleHost.httpOrNull(request: HttpRequest): HttpResponse? = runCatching { http(request) }.getOrNull()

    private fun enc(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun hostOf(url: String): String = runCatching { URI(url).host }.getOrNull().orEmpty()

    private fun originOf(url: String): String = URI(url).let { "${it.scheme}://${it.rawAuthority}" }

    companion object {
        const val Id = "monochrome"
        // playback's resolve, told apart from someone testing the module, who's there to tap the check and waits for it
        private val Quiet: (DiagnosticStep) -> Unit = {}
        private const val CheckUrl = "https://monochrome.st/challenge"
        private const val TurnstileField = "cf-turnstile-response"
        private const val ApiRoot = "https://conductor.monochrome.st"
        private const val SessionUrl = "$ApiRoot/session"
        private const val SessionKey = "conductor_session"
        private const val SessionExpiresKey = "conductor_session_expires"
        // the hosts monochrome's own site adds the session to
        private val SessionHosts = setOf("conductor.monochrome.st")
        // renewed this long before it runs out, the same as monochrome's site, so a song never starts on one about to end
        private const val RenewAheadS = 30L * 60
        private const val NoSessionS = 40L * 60
        // a song waits this long for a first check inside mochy's 12 s for a module, the test page as long as someone needs to tap
        private const val CheckWaitMs = 8_000L
        private const val TestCheckWaitMs = 60_000L
        // how long a check that didn't pass rests before the next, by how many in a row didn't
        private val CheckRestMs = longArrayOf(0L, 60_000L, 5 * 60_000L, 15 * 60_000L)
        private val DefaultServer = Server(ApiRoot, Kind.Streamer, "conductor.monochrome.st")
        private const val ServersKey = "servers"
        private const val DownKey = "unreachable@"
        private const val DownAtKey = "unreachable_at@"
        private const val SearchLimit = 8
        private const val MissMemoryMs = 30L * 60 * 1000
        // how long a server that didn't answer is left alone before it's tried again
        private const val UnreachableRetryMs = 10L * 60 * 1000
        // a site has a script or two of its own, and only a handful of its links look like servers
        private const val MaxScripts = 4
        private const val MaxCandidates = 8
        private val HeadRange = "Range" to "bytes=0-41"
        // a bare & between artists, so a name like Simon & Garfunkel keeps its spaced one
        private val RelayArtistJoin = Regex("""(?<! )&(?! )""")
        private val ScriptSrc = Regex("""<script[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val ServerLink = Regex("""https://[a-z0-9-]+(?:\.[a-z0-9-]+)+""")
    }
}
