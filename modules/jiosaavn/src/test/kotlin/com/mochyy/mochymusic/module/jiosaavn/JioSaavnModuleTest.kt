package com.mochyy.mochymusic.module.jiosaavn

import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleStorage
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class JioSaavnModuleTest {

    private fun resource(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource(name)) { "missing fixture $name" }.readText()

    private class FakeHost(val routes: (HttpRequest) -> HttpResponse) : ModuleHost {
        val requests = ArrayList<HttpRequest>()
        override val storage = object : ModuleStorage {
            val map = HashMap<String, String>()
            override fun get(key: String) = map[key]
            override fun set(key: String, value: String?) {
                if (value == null) map.remove(key) else map[key] = value
            }
        }
        override fun http(request: HttpRequest): HttpResponse {
            requests += request
            return routes(request)
        }
        override fun log(message: String) = Unit
        override val folder: File = createTempDirectory("jiosaavn").toFile()
    }

    private fun module(fileThere: Boolean = true): Pair<JioSaavnModule, FakeHost> {
        val host = FakeHost { request ->
            when {
                "search.getResults" in request.url -> HttpResponse(200, resource("search_tum_hi_ho.json").toByteArray())
                "saavncdn.com" in request.url -> HttpResponse(if (fileThere) 206 else 404, ByteArray(2))
                else -> HttpResponse(404, ByteArray(0))
            }
        }
        return JioSaavnModule().also { it.attach(host) } to host
    }

    private val tumHiHo = TrackQuery("Tum Hi Ho", listOf("Arijit Singh"), durationMs = 262_000)

    @Test
    fun `reads songs with their artists and unescaped titles`() {
        val (saavn, _) = module()
        val songs = saavn.songsIn(resource("search_tum_hi_ho.json"))
        assertEquals(2, songs.size)
        assertEquals("Tum Hi Ho", songs[0].catalog.title)
        assertEquals("Mithoon, Arijit Singh", songs[0].catalog.artist)
        assertEquals(262_000L, songs[0].catalog.durationMs)
        assertEquals("Tum Hi Ho (From \"Aashiqui 2\")", songs[1].catalog.title)
        assertTrue(songs[0].has320)
        val escaped = resource("search_tum_hi_ho.json").replaceFirst("Tum Hi Ho", "Tum &#72;i Ho")
        assertEquals("Tum Hi Ho", saavn.songsIn(escaped).first().catalog.title)
    }

    @Test
    fun `decrypts the media link`() {
        val (saavn, _) = module()
        val encrypted = saavn.songsIn(resource("search_tum_hi_ho.json"))[0].encryptedUrl
        assertEquals("https://aac.saavncdn.com/430/5c5ea5cc00e3bff45616013226f376fe_96.mp4", saavn.decryptMediaUrl(encrypted))
    }

    @Test
    fun `streams the 320 file when the song has one`() = runBlocking {
        val (saavn, _) = module()
        val found = saavn.resolve(tumHiHo, emptyMap()) as ResolveResult.Found
        assertEquals("https://aac.saavncdn.com/430/5c5ea5cc00e3bff45616013226f376fe_320.mp4", found.stream.url)
        assertEquals("AAC 320", found.stream.qualityLabel)
    }

    @Test
    fun `keeps the given file when the cdn doesn't have the one asked for`() = runBlocking {
        val (saavn, _) = module(fileThere = false)
        val found = saavn.resolve(tumHiHo, emptyMap()) as ResolveResult.Found
        assertTrue(found.stream.url.endsWith("_96.mp4"))
        assertEquals("AAC 96", found.stream.qualityLabel)
    }

    @Test
    fun `keeps query parameters when changing the bitrate`() {
        val (saavn, _) = module()
        val stream = saavn.streamAt("https://aac.saavncdn.com/1/abc_96.mp4?t=1", 160)
        assertEquals("https://aac.saavncdn.com/1/abc_160.mp4?t=1", stream.url)
    }

    @Test
    fun `tries another query after an empty result and does not cache a temporary failure`() = runBlocking {
        var calls = 0
        val host = FakeHost { request ->
            when {
                "search.getResults" in request.url -> {
                    calls++
                    HttpResponse(200, (if (calls == 1) "{\"results\":[]}" else resource("search_tum_hi_ho.json")).toByteArray())
                }
                else -> HttpResponse(206, ByteArray(2))
            }
        }
        val saavn = JioSaavnModule().also { it.attach(host) }
        assertTrue(saavn.resolve(tumHiHo, emptyMap()) is ResolveResult.Found)
        assertEquals(2, calls)
    }

    @Test
    fun `search result without stream is resolved by song id`() = runBlocking {
        val full = resource("search_tum_hi_ho.json")
        val search = full.replace(Regex("\"encrypted_media_url\"\\s*:\\s*\"[^\"]+\","), "")
        val host = FakeHost { request ->
            when {
                "song.getDetails" in request.url -> HttpResponse(200, "{\"aRZbUYD7\":${Json.parseToJsonElement(full).jsonObject["results"]!!.jsonArray[0]}}".toByteArray())
                "search.getResults" in request.url -> HttpResponse(200, search.toByteArray())
                else -> HttpResponse(206, ByteArray(2))
            }
        }
        val saavn = JioSaavnModule().also { it.attach(host) }
        assertTrue(saavn.resolve(tumHiHo, emptyMap()) is ResolveResult.Found)
        assertTrue(host.requests.any { "song.getDetails" in it.url && "aRZbUYD7" in it.url })
    }

    @Test
    fun `invalid first stream falls through to next candidate`() = runBlocking {
        val full = resource("search_tum_hi_ho.json")
        val broken = full.replaceFirst("ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyRofh8YQPTqjR2tIxTYXqGEQHgqnNfsetouo4rsD0s4RZKObWAyHrEhw7tS9a8Gtq", "invalid")
        val host = FakeHost { request -> if ("search.getResults" in request.url) HttpResponse(200, broken.toByteArray()) else HttpResponse(206, ByteArray(2)) }
        val saavn = JioSaavnModule().also { it.attach(host) }
        val found = saavn.resolve(tumHiHo, emptyMap()) as ResolveResult.Found
        assertEquals("yXCLyL-9", found.stream.matched.id)
    }

    @Test
    fun `invalid response and server failure never become a negative cache hit`() = runBlocking {
        var calls = 0
        val host = FakeHost { request ->
            if ("search.getResults" in request.url) {
                calls++
                if (calls == 1) HttpResponse(200, "not json".toByteArray())
                else HttpResponse(200, resource("search_tum_hi_ho.json").toByteArray())
            } else HttpResponse(206, ByteArray(2))
        }
        val saavn = JioSaavnModule().also { it.attach(host) }
        assertTrue(saavn.resolve(tumHiHo, emptyMap()) is ResolveResult.Unavailable)
        assertTrue(saavn.resolve(tumHiHo, emptyMap()) is ResolveResult.Found)
        assertEquals(2, calls)
    }

    @Test
    fun `http 503 remains retryable instead of becoming not found`() = runBlocking {
        var calls = 0
        val host = FakeHost { request ->
            if ("search.getResults" in request.url) {
                calls++
                if (calls == 1) HttpResponse(503, ByteArray(0)) else HttpResponse(200, resource("search_tum_hi_ho.json").toByteArray())
            } else HttpResponse(206, ByteArray(2))
        }
        val saavn = JioSaavnModule().also { it.attach(host) }
        assertTrue(saavn.resolve(tumHiHo, emptyMap()) is ResolveResult.Unavailable)
        assertTrue(saavn.resolve(tumHiHo, emptyMap()) is ResolveResult.Found)
        assertEquals(2, calls)
    }

    @Test
    fun `diagnostics bypasses negative cache and a successful retry clears it`() = runBlocking {
        var calls = 0
        val host = FakeHost { request ->
            if ("search.getResults" in request.url) {
                calls++
                HttpResponse(200, (if (calls <= 2) "{\"results\":[]}" else resource("search_tum_hi_ho.json")).toByteArray())
            } else HttpResponse(206, ByteArray(2))
        }
        val saavn = JioSaavnModule().also { it.attach(host) }
        assertTrue(saavn.resolve(tumHiHo, emptyMap()) is ResolveResult.NotFound)
        assertTrue(saavn.resolve(tumHiHo, emptyMap()) is ResolveResult.NotFound)
        assertEquals(2, calls)
        val steps = mutableListOf<DiagnosticStep>()
        assertTrue(saavn.diagnose(tumHiHo, emptyMap(), steps::add) is ResolveResult.Found)
        assertTrue(steps.any { it.name.startsWith("HTTP ") })
        assertTrue(steps.groupBy { it.name }.filterKeys { it.startsWith("Query ") }.values.all { it.last().ok != null })
        assertTrue(saavn.resolve(tumHiHo, emptyMap()) is ResolveResult.Found)
        assertEquals(3, calls)
    }

    @Test
    fun `rejects wrong artist and recording with different duration`() = runBlocking {
        val full = resource("search_tum_hi_ho.json")
        val host = FakeHost { request -> if ("search.getResults" in request.url) HttpResponse(200, full.toByteArray()) else HttpResponse(206, ByteArray(2)) }
        val saavn = JioSaavnModule().also { it.attach(host) }
        assertTrue(saavn.resolve(TrackQuery("Tum Hi Ho", listOf("Another Singer"), durationMs = 262_000), emptyMap()) is ResolveResult.NotFound)
        assertTrue(saavn.resolve(TrackQuery("Tum Hi Ho", listOf("Arijit Singh"), durationMs = 400_000), emptyMap()) is ResolveResult.NotFound)
    }

    @Test
    fun `parses and matches regional international collaborations remixes and special characters`() = runBlocking {
        val sample = Json.parseToJsonElement(resource("search_tum_hi_ho.json")).jsonObject["results"]!!.jsonArray[0]
            .jsonObject["more_info"]!!.jsonObject["encrypted_media_url"]!!.jsonPrimitive.content
        val cases = listOf(
            "Bésame Mucho" to "Los Ángeles Azules",
            "Cielito Lindo" to "Mariachi Vargas",
            "Don't Stop!" to "Queen",
            "La Noche (feat. Ana)" to "Luna, Ana",
            "Corazón - Remix" to "Banda Norteña",
            "Tum Hi Ho" to "Arijit Singh",
        )
        cases.forEachIndexed { index, (title, artist) ->
            val row = """{"results":[{"id":"song$index","title":"$title","more_info":{"duration":"220","320kbps":"true","encrypted_media_url":"$sample","artistMap":{"primary_artists":[{"name":"$artist"}]}}}]}"""
            val host = FakeHost { request -> if ("search.getResults" in request.url) HttpResponse(200, row.toByteArray()) else HttpResponse(206, ByteArray(2)) }
            val saavn = JioSaavnModule().also { it.attach(host) }
            assertTrue("$title / $artist", saavn.resolve(TrackQuery(title, listOf(artist), durationMs = 220_000), emptyMap()) is ResolveResult.Found)
        }
    }

    @Test
    fun `keeps id and quality option for existing settings`() = runBlocking {
        val (saavn, _) = module()
        assertEquals("jiosaavn", saavn.info.id)
        assertEquals("2.0", saavn.info.version)
        assertEquals(listOf("320", "160", "96"), saavn.choices.first().options.map { it.id })
        val found = saavn.resolve(tumHiHo, mapOf("quality" to "96")) as ResolveResult.Found
        assertEquals("AAC 96", found.stream.qualityLabel)
    }

    @Test
    fun `Pacas de Billetes matches Natanael Cano when the catalog returns that recording`() = runBlocking {
        val sample = Json.parseToJsonElement(resource("search_tum_hi_ho.json")).jsonObject["results"]!!.jsonArray[0]
            .jsonObject["more_info"]!!.jsonObject["encrypted_media_url"]!!.jsonPrimitive.content
        val response = """{"results":[{"id":"pacas-recording","title":"Pacas De Billetes","more_info":{"album":"Pacas De Billetes","duration":"188","320kbps":"true","encrypted_media_url":"$sample","artistMap":{"primary_artists":[{"name":"Natanael Cano"}]}}}]}"""
        val host = FakeHost { request -> if ("search.getResults" in request.url) HttpResponse(200, response.toByteArray()) else HttpResponse(206, ByteArray(2)) }
        val saavn = JioSaavnModule().also { it.attach(host) }
        val found = saavn.resolve(TrackQuery("Pacas de Billetes", listOf("Natanael Cano"), durationMs = 188_000), emptyMap()) as ResolveResult.Found
        assertEquals("pacas-recording", found.stream.matched.id)
    }

    @Test
    fun `Pacas diagnosis closes each query when search returns unrelated songs and zero results`() = runBlocking {
        var calls = 0
        val unrelated = """{"results":[{"id":"wrong-cano","title":"Cano","more_info":{"duration":"896","artistMap":{"primary_artists":[{"name":"Hozan Remzi"}]}}}]}"""
        val host = FakeHost { request ->
            if ("search.getResults" in request.url) {
                calls++
                HttpResponse(200, (if (calls == 1) unrelated else "{\"results\":[]}").toByteArray())
            } else HttpResponse(404, ByteArray(0))
        }
        val saavn = JioSaavnModule().also { it.attach(host) }
        val steps = mutableListOf<DiagnosticStep>()
        val result = saavn.diagnose(TrackQuery("Pacas de Billetes", listOf("Natanael Cano"), durationMs = 188_000), emptyMap(), steps::add)
        assertTrue(result is ResolveResult.NotFound)
        assertEquals(2, calls)
        assertTrue(steps.groupBy { it.name }.filterKeys { it.startsWith("Query ") }.values.all { it.last().ok == true })
        assertTrue(steps.any { it.name == "Candidates 2" && it.detail.endsWith(": 0") })
        assertTrue(steps.any { it.name == "Candidate wrong-cano" && it.ok == false })
    }

    @Test
    fun `does not claim 320 when the cdn ignores a range request`() = runBlocking {
        val host = FakeHost { request -> if ("search.getResults" in request.url) HttpResponse(200, resource("search_tum_hi_ho.json").toByteArray()) else HttpResponse(200, "HTML".toByteArray()) }
        val saavn = JioSaavnModule().also { it.attach(host) }
        val found = saavn.resolve(tumHiHo, emptyMap()) as ResolveResult.Found
        assertEquals("AAC 96", found.stream.qualityLabel)
    }
}
