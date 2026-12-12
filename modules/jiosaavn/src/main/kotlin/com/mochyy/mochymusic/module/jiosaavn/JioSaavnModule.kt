package com.mochyy.mochymusic.module.jiosaavn

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.CatalogTrack
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.MatchedTrack
import com.mochyy.mochymusic.module.ModuleChoice
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleInfo
import com.mochyy.mochymusic.module.NO_ACCOUNT_LABEL
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.SourceModule
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.StreamOption
import com.mochyy.mochymusic.module.TrackMatcher
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URLEncoder
import kotlin.math.abs
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

/** jiosaavn's catalog as plain aac files up to 320 kbps, no account and no drm; it has no lossless and misses many big international labels */
class JioSaavnModule : SourceModule {

    override val info = ModuleInfo(
        id = Id,
        name = "JioSaavn",
        version = "2.0",
        description = "JioSaavn music catalog in AAC up to 320 kbps, with optimized search for international and regional songs, subject to availability",
    )

    private lateinit var host: ModuleHost
    private val json = Json { ignoreUnknownKeys = true }
    private val matches = ConcurrentHashMap<String, SaavnSong>()
    private val misses = ConcurrentHashMap<String, Long>()
    private val verifiedRenditions = ConcurrentHashMap<String, Long>()

    override fun attach(host: ModuleHost) {
        this.host = host
    }

    override val choices = listOf(
        ModuleChoice(
            id = ChoiceQuality,
            label = "Stream",
            options = listOf(
                StreamOption(Option320, "AAC 320", "JioSaavn's best, 160 for the songs that don't have it"),
                StreamOption(Option160, "AAC 160", "Half the data, still clear"),
                StreamOption(Option96, "AAC 96", "For slow or metered networks"),
            ),
        ),
    )

    // the same short pause monochrome takes: a server that didn't answer is left alone for a bit instead of costing every song a timeout
    override fun accountState(): AccountState {
        val reason = host.storage.get("unreachable") ?: return AccountState.SignedIn(NO_ACCOUNT_LABEL)
        val markedAt = host.storage.get("unreachable_at")?.toLongOrNull() ?: 0L
        return if (System.currentTimeMillis() - markedAt < UnreachableRetryMs) AccountState.Expired(reason) else AccountState.SignedIn(NO_ACCOUNT_LABEL)
    }

    override suspend fun verifyAccount(): AccountState {
        val response = runCatching { host.http(HttpRequest(searchUrl("test", 1), headers = headers)) }.getOrNull()
        return if (response?.ok == true) {
            host.storage.set("unreachable", null)
            AccountState.SignedIn("$NO_ACCOUNT_LABEL · server reachable")
        } else {
            val reason = "JioSaavn didn't answer (${response?.code ?: "offline"})"
            markUnreachable(reason)
            AccountState.Expired(reason)
        }
    }

    override fun signOut() {
        matches.clear()
        misses.clear()
        verifiedRenditions.clear()
    }

    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult =
        resolveInternal(track, picks, {}, useNegativeCache = true)

    override suspend fun diagnose(track: TrackQuery, picks: Map<String, String>, report: (DiagnosticStep) -> Unit): ResolveResult =
        resolveInternal(track, picks, report, useNegativeCache = false)

    private fun resolveInternal(
        track: TrackQuery,
        picks: Map<String, String>,
        report: (DiagnosticStep) -> Unit,
        useNegativeCache: Boolean,
    ): ResolveResult {
        val key = "${track.title}|${track.artists.joinToString(",")}"
        val missedAt = misses[key]
        if (useNegativeCache && missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) {
            report(DiagnosticStep("Find the song", false, "Previous search found no match; retry from module diagnostics"))
            return ResolveResult.NotFound("Previous JioSaavn search found no match")
        }
        if (!useNegativeCache) misses.remove(key)

        report(DiagnosticStep("Find the song", null, "Searching JioSaavn…"))
        val started = System.nanoTime()
        var temporaryFailure = false
        var validSearches = 0
        val candidates = LinkedHashMap<String, SaavnSong>()
        matches[key]?.let { candidates[it.catalog.id] = it }
        if (candidates.isEmpty()) for ((index, query) in queries(track).withIndex()) {
            if (elapsedMs(started) >= SearchBudgetMs) break
            val queryStep = "Query ${index + 1}"
            report(DiagnosticStep(queryStep, null, query))
            val response = try { host.http(HttpRequest(searchUrl(query, 10), headers = headers)) } catch (e: Exception) {
                temporaryFailure = true
                markUnreachable("JioSaavn didn't answer")
                report(DiagnosticStep(queryStep, false, "$query: network error"))
                report(DiagnosticStep("HTTP ${index + 1}", false, "$query: network error"))
                break
            }
            report(DiagnosticStep("HTTP ${index + 1}", response.ok, "$query: ${response.code}"))
            if (!response.ok) {
                temporaryFailure = true
                report(DiagnosticStep(queryStep, false, "$query: HTTP ${response.code}"))
                if (response.code == 429) markUnreachable("JioSaavn answered ${response.code}")
                break
            }
            val songs = parseSearch(response.text)
            if (songs == null) {
                temporaryFailure = true
                report(DiagnosticStep(queryStep, false, "$query: invalid search response"))
                break
            }
            validSearches++
            host.storage.set("unreachable", null)
            report(DiagnosticStep(queryStep, true, query))
            report(DiagnosticStep("Candidates ${index + 1}", true, "$query: ${songs.size}"))
            songs.forEach { candidates.putIfAbsent(it.catalog.id, it) }
            if (ranked(track, candidates.values.toList(), report).any { it.first.encryptedUrl.isNotBlank() && it.second >= 0.90f }) break
        }
        var song: SaavnSong? = null
        var given: String? = null
        for ((candidate, score) in ranked(track, candidates.values.toList(), report).take(MaxDetails)) {
            if (elapsedMs(started) >= ResolutionBudgetMs) { temporaryFailure = true; break }
            val candidateUrl = decryptMediaUrl(candidate.encryptedUrl)
            val detailed = if (candidateUrl != null &&
                ((picks[ChoiceQuality] ?: Option320) != Option320 || candidate.has320)
            ) candidate else {
                val response = runCatching { host.http(HttpRequest(detailsUrl(candidate.catalog.id), headers = headers)) }.getOrNull()
                report(DiagnosticStep("Details ${candidate.catalog.id}", response?.ok, "HTTP ${response?.code ?: "error"}"))
                if (response?.ok == true) parseDetails(response.text, candidate.catalog.id) ?: candidate else candidate
            }
            if (detailed.encryptedUrl.isBlank()) {
                temporaryFailure = true
                report(DiagnosticStep("Reject ${candidate.catalog.id}", false, "No stream in details"))
                continue
            }
            if (TrackMatcher.score(track, detailed.catalog) < 0.68f || !durationAllowed(track, detailed)) {
                report(DiagnosticStep("Reject ${candidate.catalog.id}", false, "Details changed recording identity"))
                continue
            }
            val url = if (detailed === candidate) candidateUrl else decryptMediaUrl(detailed.encryptedUrl)
            if (url == null) {
                temporaryFailure = true
                report(DiagnosticStep("Reject ${candidate.catalog.id}", false, "Unreadable stream"))
                continue
            }
            report(DiagnosticStep("Match", true, "${candidate.catalog.id}: ${"%.2f".format(java.util.Locale.ROOT, score)}"))
            song = detailed
            given = url
            break
        }
        if (song == null || given == null) {
            if (validSearches > 0 && !temporaryFailure && elapsedMs(started) < ResolutionBudgetMs) misses[key] = System.currentTimeMillis()
            val reason = if (temporaryFailure || validSearches == 0) "JioSaavn temporarily unavailable" else "No matching recording in JioSaavn search results"
            report(DiagnosticStep("Find the song", false, reason))
            return if (temporaryFailure || validSearches == 0) ResolveResult.Unavailable(reason) else ResolveResult.NotFound(reason)
        }
        matches[key] = song
        misses.remove(key)
        report(DiagnosticStep("Find the song", true, "${song.catalog.title} · ${song.catalog.artist}"))

        report(DiagnosticStep("Stream", null, "Opening the stream…"))
        val wanted = when (picks[ChoiceQuality] ?: Option320) {
            Option96 -> 96
            Option160 -> 160
            else -> if (song.has320) 320 else 160
        }
        val stream = streamAt(given, wanted)
        report(DiagnosticStep("Stream", true, "AAC ${stream.kbps ?: "?"} kbps"))

        return ResolveResult.Found(
            SourceStream(
                url = stream.url,
                format = StreamFormat.Progressive,
                headers = streamHeaders,
                sourceLabel = "JioSaavn",
                qualityLabel = stream.kbps?.let { "AAC $it" } ?: "AAC",
                codec = "AAC",
                matched = MatchedTrack(
                    id = song.catalog.id,
                    title = song.catalog.title,
                    artist = song.catalog.artist,
                    album = song.catalog.album,
                    durationMs = song.catalog.durationMs,
                    confidence = TrackMatcher.score(track, song.catalog),
                ),
            )
        )
    }

    /** a song from the search, with what's needed to stream it */
    internal class SaavnSong(val catalog: CatalogTrack, val encryptedUrl: String, val has320: Boolean)

    internal class SaavnStream(val url: String, val kbps: Int?)

    internal fun songsIn(text: String): List<SaavnSong> = parseSearch(text).orEmpty()

    private fun parseSearch(text: String): List<SaavnSong>? {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val results = root["results"] as? JsonArray ?: return null
        return results.mapNotNull { (it as? JsonObject)?.let(::parseSong) }
    }

    private fun parseDetails(text: String, id: String): SaavnSong? {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val song = (root[id] as? JsonObject) ?: ((root["songs"] as? JsonArray)?.firstOrNull() as? JsonObject)
            ?: root.takeIf { it.string("id") == id } ?: return null
        return parseSong(song)?.takeIf { it.catalog.id == id && it.encryptedUrl.isNotBlank() }
    }

    private fun parseSong(song: JsonObject): SaavnSong? {
            val more = song["more_info"] as? JsonObject ?: return null
            val encrypted = more.string("encrypted_media_url").orEmpty()
            val artists = ((more["artistMap"] as? JsonObject)?.get("primary_artists") as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.string("name")?.let(::unescape) }
                .orEmpty()
            return SaavnSong(
                catalog = CatalogTrack(
                    id = song.string("id") ?: return null,
                    title = song.string("title")?.let(::unescape) ?: return null,
                    artist = artists.joinToString(", ").ifBlank { more.string("primary_artists")?.let(::unescape) ?: song.string("primary_artists")?.let(::unescape).orEmpty() },
                    album = more.string("album")?.let(::unescape),
                    durationMs = more.string("duration")?.toLongOrNull()?.times(1000),
                ),
                encryptedUrl = encrypted,
                has320 = more.string("320kbps").equals("true", ignoreCase = true),
            )
    }

    private fun ranked(track: TrackQuery, songs: List<SaavnSong>, report: (DiagnosticStep) -> Unit): List<Pair<SaavnSong, Float>> =
        songs.map { it to TrackMatcher.score(track, it.catalog) }
            .onEach { (song, score) ->
                val durationBad = !durationAllowed(track, song)
                report(DiagnosticStep("Candidate ${song.catalog.id}", if (score >= 0.68f && !durationBad) true else false,
                    "${song.catalog.title} — ${song.catalog.artist}; score ${"%.2f".format(java.util.Locale.ROOT, score)}${if (durationBad) ", duration mismatch" else if (score < 0.68f) ", title/artist/version mismatch" else ""}"))
            }
            .filter { (song, score) -> score >= 0.68f && durationAllowed(track, song) }
            .sortedByDescending { it.second }

    private fun durationAllowed(track: TrackQuery, song: SaavnSong): Boolean {
        val wanted = track.durationMs ?: return true
        val actual = song.catalog.durationMs ?: return true
        return abs(wanted - actual) <= 25_000L
    }

    private fun queries(track: TrackQuery): List<String> {
        val title = track.title.trim()
        val core = TrackMatcher.core(title).ifBlank { title.trim('(', ')', '[', ']', ' ') }
        val lead = track.artists.firstOrNull().orEmpty().trim()
        return listOf("$core $lead", core, "$title $lead").map { it.trim() }
            .filter { it.isNotBlank() }.distinctBy { it.lowercase(java.util.Locale.ROOT) }.take(3)
    }

    private fun detailsUrl(id: String) = "$Api?__call=song.getDetails&_format=json&_marker=0&api_version=4&ctx=android&pids=${enc(id)}"

    private fun elapsedMs(started: Long) = (System.nanoTime() - started) / 1_000_000

    /** the link jiosaavn hides behind des, the same fixed key its apps use */
    internal fun decryptMediaUrl(encrypted: String): String? = runCatching {
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(MediaKey.toByteArray(), "DES"))
        cipher.doFinal(Base64.Mime.decode(encrypted.trim())).decodeToString().trim()
    }.getOrNull()?.takeIf { it.startsWith("http") }

    // the link names one bitrate's file, the others sit beside it under the same name; query parameters after it are kept
    internal fun streamAt(given: String, kbps: Int): SaavnStream {
        val rendition = RenditionPattern.find(given) ?: return SaavnStream(given, null)
        val offered = rendition.groupValues[1].toInt()
        if (offered == kbps) return SaavnStream(given, offered)
        val url = given.replaceRange(rendition.range, "_$kbps.${rendition.groupValues[2]}")
        val verifiedAt = verifiedRenditions[url]
        if (verifiedAt != null && System.currentTimeMillis() - verifiedAt < VerifiedRenditionMs) return SaavnStream(url, kbps)
        // a file the cdn doesn't have would fail mid-queue, so it's checked with one tiny request first
        val there = runCatching {
            val response = host.http(HttpRequest(url, headers = streamHeaders + ("Range" to "bytes=0-1")))
            // A partial audio response confirms this rendition; a 200 HTML page does not.
            response.code == 206 && response.header("content-type")?.let {
                it.startsWith("audio/") || it.startsWith("video/mp4") || it.startsWith("application/octet-stream")
            } != false
        }.getOrDefault(false)
        if (there) {
            if (verifiedRenditions.size >= MaxVerifiedRenditions) verifiedRenditions.clear()
            verifiedRenditions[url] = System.currentTimeMillis()
        }
        return if (there) SaavnStream(url, kbps) else SaavnStream(given, offered)
    }

    private fun markUnreachable(reason: String) {
        host.storage.set("unreachable", reason)
        host.storage.set("unreachable_at", System.currentTimeMillis().toString())
    }

    private fun searchUrl(query: String, count: Int) =
        "$Api?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=android&p=1&n=$count&q=${enc(query)}"

    // titles come html-escaped ("Tum Hi Ho (From &quot;Aashiqui 2&quot;)")
    private fun unescape(text: String): String = NumericEntity.replace(text) { match ->
        val digits = match.groupValues[1]
        val code = if (digits.startsWith('x', ignoreCase = true)) digits.drop(1).toIntOrNull(16) else digits.toIntOrNull()
        if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else match.value
    }
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .replace("&nbsp;", " ")
        .trim()

    private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private fun enc(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    companion object {
        const val Id = "jiosaavn"
        const val ChoiceQuality = "quality"
        const val Option320 = "320"
        const val Option160 = "160"
        const val Option96 = "96"
        private const val Api = "https://www.jiosaavn.com/api.php"
        private const val MediaKey = "38346591"
        private const val MissMemoryMs = 30L * 60 * 1000
        private const val SearchBudgetMs = 7_000L
        private const val ResolutionBudgetMs = 11_000L
        private const val MaxDetails = 3
        private const val MaxVerifiedRenditions = 96
        private const val VerifiedRenditionMs = 5L * 60 * 1000
        private const val UnreachableRetryMs = 10L * 60 * 1000
        private val RenditionPattern = Regex("_(12|48|96|160|320)\\.(mp4|m4a|aac|mp3)(?=[?#]|$)", RegexOption.IGNORE_CASE)
        private val NumericEntity = Regex("&#(x[0-9A-Fa-f]+|[0-9]+);")
        private val headers = mapOf(
            "Accept" to "application/json",
            "Accept-Language" to "en-IN,en;q=0.9",
            "X-Forwarded-For" to "49.36.0.1",
            "X-Real-IP" to "49.36.0.1",
        )
        private val streamHeaders = emptyMap<String, String>()
    }
}
