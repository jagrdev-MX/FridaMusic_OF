package com.mochyy.mochymusic.scrobble

import com.music.lastfm.ScrobbleTrack
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.userAgent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

// listenbrainz api v1 client: authenticates with the user's token and posts json listens and recording feedback
internal class ListenBrainzClient(
    private val apiRoot: String = DEFAULT_API_ROOT,
    private val http: HttpClient = sharedClient,
) : ScrobbleBackend {
    override val isConfigured: Boolean = true
    override val maxBatch: Int = MAX_BATCH
    override val maxAgeSeconds: Long? = null

    override suspend fun signInWithToken(token: String): Pair<String, String> {
        val cleaned = token.trim()
        val response = http.get("$apiRoot/1/validate-token") {
            userAgent(USER_AGENT)
            header("Authorization", "Token $cleaned")
            header("Accept", "application/json")
        }
        val body = response.bodyAsText()
        val parsed = parseJson(body)
        if (response.status.value == 401 || response.status.value == 403) {
            throw ScrobbleBackendException(parsed.errorMessage("Invalid ListenBrainz user token"), isWrongLogin = true)
        }
        if (response.status.value !in 200..299 || parsed == null) {
            throw ScrobbleBackendException(
                parsed.errorMessage("ListenBrainz answered ${response.status.value}"),
                isTemporary = isTemporaryStatus(response.status.value),
            )
        }
        val username = parseValidatedUsername(parsed)
            ?: throw ScrobbleBackendException(parsed.errorMessage("That ListenBrainz token isn't valid"), isWrongLogin = true)
        return username to cleaned
    }

    override suspend fun updateNowPlaying(sessionKey: String, track: ScrobbleTrack) {
        val payload = buildNowPlayingPayload(track)
        submitJson("$apiRoot/1/submit-listens", sessionKey, payload)
    }

    override suspend fun scrobble(sessionKey: String, plays: List<Pair<ScrobbleTrack, Long>>) {
        if (plays.isEmpty()) return
        require(plays.size <= MAX_BATCH) { "At most $MAX_BATCH listens per request" }
        val payload = buildScrobblePayload(plays)
        submitJson("$apiRoot/1/submit-listens", sessionKey, payload)
    }

    override suspend fun love(sessionKey: String, artist: String, track: String, love: Boolean) {
        val mbid = lookupRecordingMbid(artist, track) ?: return
        val payload = buildJsonObject {
            put("recording_mbid", mbid)
            put("score", if (love) 1 else 0)
        }
        submitJson("$apiRoot/1/feedback/recording-feedback", sessionKey, payload)
    }

    // listenbrainz feedback needs a musicbrainz recording id, so resolve artist and title first and skip quietly if unmatched
    private suspend fun lookupRecordingMbid(artist: String, track: String): String? {
        val response = http.get("$apiRoot/1/metadata/lookup/") {
            userAgent(USER_AGENT)
            header("Accept", "application/json")
            parameter("artist_name", artist)
            parameter("recording_name", track)
        }
        if (response.status.value !in 200..299) return null
        val parsed = parseJson(response.bodyAsText()) ?: return null
        return (parsed["recording_mbid"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

    private suspend fun submitJson(url: String, token: String, payload: JsonObject) {
        val response = http.post(url) {
            userAgent(USER_AGENT)
            header("Authorization", "Token $token")
            header("Accept", "application/json")
            setBody(TextContent(payload.toString(), ContentType.Application.Json))
        }
        val status = response.status.value
        if (status in 200..299) return
        val parsed = parseJson(response.bodyAsText())
        val message = parsed.errorMessage("ListenBrainz answered $status")
        throw ScrobbleBackendException(
            message = message,
            isSignedOut = status == 401,
            isRejected = status == 400 || status == 413,
            isTemporary = isTemporaryStatus(status),
        )
    }

    private fun parseJson(text: String): JsonObject? =
        runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    private fun JsonObject?.errorMessage(fallback: String): String {
        val msg = (this?.get("error") as? JsonPrimitive)?.contentOrNull
            ?: (this?.get("message") as? JsonPrimitive)?.contentOrNull
        return msg?.takeIf { it.isNotBlank() } ?: fallback
    }

    private fun isTemporaryStatus(status: Int): Boolean =
        status == 429 || status == 408 || status >= 500

    companion object {
        const val DEFAULT_API_ROOT = "https://api.listenbrainz.org"
        const val MAX_BATCH = 100
        private const val USER_AGENT = "Mochy"
        private const val MAX_DURATION_MS = 2_073_600_000L

        private val json = Json { ignoreUnknownKeys = true }

        private val sharedClient by lazy {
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

        internal fun parseValidatedUsername(obj: JsonObject): String? {
            val valid = (obj["valid"] as? JsonPrimitive)?.booleanOrNull ?: false
            if (!valid) return null
            return (obj["user_name"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }

        internal fun buildNowPlayingPayload(track: ScrobbleTrack): JsonObject = buildJsonObject {
            put("listen_type", "playing_now")
            put("payload", buildJsonArray {
                add(buildJsonObject {
                    put("track_metadata", trackMetadata(track))
                })
            })
        }

        internal fun buildScrobblePayload(plays: List<Pair<ScrobbleTrack, Long>>): JsonObject = buildJsonObject {
            put("listen_type", if (plays.size == 1) "single" else "import")
            put("payload", JsonArray(plays.map { (track, startedAt) ->
                buildJsonObject {
                    put("listened_at", startedAt)
                    put("track_metadata", trackMetadata(track))
                }
            }))
        }

        private fun trackMetadata(track: ScrobbleTrack): JsonObject = buildJsonObject {
            put("artist_name", track.artist)
            put("track_name", track.track)
            track.album?.takeIf { it.isNotBlank() }?.let { put("release_name", it) }
            putJsonObject("additional_info") {
                put("media_player", "Mochy")
                put("submission_client", "Mochy")
                val durationMs = track.durationSeconds?.takeIf { it > 0 }?.toLong()?.times(1000L)
                if (durationMs != null && durationMs <= MAX_DURATION_MS) {
                    put("duration_ms", durationMs)
                }
            }
        }
    }
}
