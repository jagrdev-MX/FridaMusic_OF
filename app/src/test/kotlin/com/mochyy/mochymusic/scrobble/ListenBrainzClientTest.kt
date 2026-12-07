package com.mochyy.mochymusic.scrobble

import com.mochyy.mochymusic.constants.EnableListenBrainzScrobblingKey
import com.mochyy.mochymusic.constants.ListenBrainzTokenKey
import com.mochyy.mochymusic.constants.ListenBrainzUsernameKey
import com.mochyy.mochymusic.importer.transfer.TransferArchive
import com.mochyy.mochymusic.utils.CrashHandler
import com.mochyy.mochymusic.utils.SecretPreferences
import com.music.lastfm.ScrobbleTrack
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class ListenBrainzClientTest {

    @Test
    fun nowPlayingPayloadOmitsListenedAtAndBlankOptionalFields() {
        val payload = ListenBrainzClient.buildNowPlayingPayload(
            ScrobbleTrack(artist = "Daft Punk", track = "Voyager", album = "Discovery", durationSeconds = 227),
        )
        assertEquals("playing_now", (payload["listen_type"] as JsonPrimitive).content)
        val item = (payload["payload"] as JsonArray).single() as JsonObject
        assertNull(item["listened_at"])
        val meta = item["track_metadata"] as JsonObject
        assertEquals("Daft Punk", (meta["artist_name"] as JsonPrimitive).content)
        assertEquals("Voyager", (meta["track_name"] as JsonPrimitive).content)
        assertEquals("Discovery", (meta["release_name"] as JsonPrimitive).content)
        val extra = meta["additional_info"] as JsonObject
        assertEquals(227_000L, (extra["duration_ms"] as JsonPrimitive).longOrNull)
        assertEquals("Mochy", (extra["media_player"] as JsonPrimitive).content)

        val bare = ListenBrainzClient.buildNowPlayingPayload(
            ScrobbleTrack(artist = "Artist", track = "Song", album = "  ", durationSeconds = 0),
        )
        val bareMeta = ((bare["payload"] as JsonArray).single() as JsonObject)["track_metadata"] as JsonObject
        assertNull(bareMeta["release_name"])
        assertNull((bareMeta["additional_info"] as JsonObject)["duration_ms"])
    }

    @Test
    fun scrobblePayloadUsesSingleOrImportByCount() {
        val trackA = ScrobbleTrack(artist = "A", track = "One", album = "Album", durationSeconds = 180)
        val trackB = ScrobbleTrack(artist = "B", track = "Two", album = null, durationSeconds = 200)

        val single = ListenBrainzClient.buildScrobblePayload(listOf(trackA to 1_700_000_000L))
        assertEquals("single", (single["listen_type"] as JsonPrimitive).content)
        val singleItem = (single["payload"] as JsonArray).single() as JsonObject
        assertEquals(1_700_000_000L, (singleItem["listened_at"] as JsonPrimitive).longOrNull)

        val batch = ListenBrainzClient.buildScrobblePayload(listOf(trackA to 1_700_000_000L, trackB to 1_700_000_300L))
        assertEquals("import", (batch["listen_type"] as JsonPrimitive).content)
        assertEquals(2, (batch["payload"] as JsonArray).size)
    }

    @Test
    fun validateSubmitAndLoveAgainstLocalServer() = runBlocking {
        val requests = mutableListOf<RecordedRequest>()
        val responses = ArrayDeque(
            listOf(
                MockResponse(200, """{"code":200,"message":"Token valid.","valid":true,"user_name":"mochy_user"}"""),
                MockResponse(200, """{"code":200,"message":"Token invalid.","valid":false}"""),
                MockResponse(200, """{"status":"ok"}"""),
                MockResponse(401, """{"code":401,"error":"Invalid token"}"""),
                MockResponse(200, """{"recording_mbid":"c8ecea4a-b955-416d-866b-c218a73fa588"}"""),
                MockResponse(200, """{"status":"ok"}"""),
                MockResponse(200, """{}"""),
            ),
        )
        ServerSocket(0, 10, InetAddress.getByName("127.0.0.1")).use { server ->
            val worker = thread(isDaemon = true) {
                while (responses.isNotEmpty()) {
                    val reply = responses.removeFirst()
                    server.accept().use { socket ->
                        requests += readHttpRequest(socket)
                        val bytes = reply.body.toByteArray(Charsets.UTF_8)
                        val header = "HTTP/1.1 ${reply.status} OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().write(header.toByteArray(Charsets.US_ASCII))
                        socket.getOutputStream().write(bytes)
                        socket.getOutputStream().flush()
                    }
                }
            }

            val client = ListenBrainzClient(apiRoot = "http://127.0.0.1:${server.localPort}")
            val (user, token) = client.signInWithToken("  abc-123-token  ")
            assertEquals("mochy_user", user)
            assertEquals("abc-123-token", token)

            var wrongLogin = false
            try {
                client.signInWithToken("bad-token")
            } catch (e: ScrobbleBackendException) {
                wrongLogin = e.isWrongLogin
            }
            assertTrue(wrongLogin)

            client.scrobble("abc-123-token", listOf(ScrobbleTrack("Artist", "Title", "Album", 210) to 1_710_000_000L))

            var signedOut = false
            try {
                client.updateNowPlaying("revoked-token", ScrobbleTrack("Artist", "Title"))
            } catch (e: ScrobbleBackendException) {
                signedOut = e.isSignedOut
            }
            assertTrue(signedOut)

            client.love("abc-123-token", "Pearl Jam", "Alive", love = true)
            // lookup returning {} should skip feedback quietly without throwing
            client.love("abc-123-token", "Unknown Artist", "Unknown Track", love = false)

            worker.join(3000)
        }

        assertEquals(7, requests.size)
        assertEquals("GET /1/validate-token", requests[0].requestLine)
        assertEquals("Token abc-123-token", requests[0].headers["authorization"])
        assertEquals("POST /1/submit-listens", requests[2].requestLine)
        assertEquals("Token abc-123-token", requests[2].headers["authorization"])
        assertTrue(requests[4].requestLine.startsWith("GET /1/metadata/lookup/"))
        assertEquals("POST /1/feedback/recording-feedback", requests[5].requestLine)
        val feedback = Json.parseToJsonElement(requests[5].body) as JsonObject
        assertEquals("c8ecea4a-b955-416d-866b-c218a73fa588", (feedback["recording_mbid"] as JsonPrimitive).contentOrNull)
        assertEquals(1, (feedback["score"] as JsonPrimitive).intOrNull)
    }

    @Test
    fun listenBrainzSecretsAreProtectedAndRedacted() {
        assertTrue(ListenBrainzTokenKey in SecretPreferences.SecretKeys)
        assertTrue(ListenBrainzTokenKey.name in TransferArchive.LoginKeys)
        assertTrue(ListenBrainzUsernameKey.name in TransferArchive.LoginKeys)
        assertTrue(EnableListenBrainzScrobblingKey.name in TransferArchive.LoginKeys)

        val cleaned = CrashHandler.sanitizeCrashLog("failed header Token 12345678-abcd-efgh-ijkl-123456789abc")
        assertFalse(cleaned.contains("12345678-abcd"))
    }

    private data class MockResponse(val status: Int, val body: String)
    private data class RecordedRequest(val requestLine: String, val headers: Map<String, String>, val body: String)

    private fun readHttpRequest(socket: java.net.Socket): RecordedRequest {
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        val first = reader.readLine().orEmpty()
        val requestLine = first.substringBeforeLast(" HTTP/")
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        val chars = CharArray(length)
        var read = 0
        while (read < length) {
            val n = reader.read(chars, read, length - read)
            if (n <= 0) break
            read += n
        }
        return RecordedRequest(requestLine, headers, String(chars, 0, read))
    }
}
