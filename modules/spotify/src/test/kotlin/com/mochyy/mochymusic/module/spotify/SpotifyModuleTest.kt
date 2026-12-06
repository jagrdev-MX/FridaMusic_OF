package com.mochyy.mochymusic.module.spotify

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleStorage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64
import kotlin.io.path.createTempDirectory

class SpotifyModuleTest {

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
        override val folder: File = createTempDirectory("spotify").toFile()
    }

    private fun signedInModule(routes: (HttpRequest) -> HttpResponse?): Pair<SpotifyModule, FakeHost> {
        val host = FakeHost { request ->
            routes(request) ?: when {
                request.url == "https://api.spotify.com/v1/me" -> HttpResponse(
                    200,
                    """{"id":"user123","display_name":"Mochy Listener","country":"ID","product":"premium","images":[{"url":"https://i.scdn.co/avatar.jpg","width":300}],"external_urls":{"spotify":"https://open.spotify.com/user/user123"}}""".toByteArray(),
                )
                else -> HttpResponse(404, ByteArray(0))
            }
        }
        val module = SpotifyModule().also { it.attach(host) }
        val tokenPayload = """{"token":"${"A".repeat(40)}","anonymous":false,"clientId":"cid123","clientVersion":"1.2.3"}"""
        assertTrue(module.onSignInHeader("mochy-spotify-token", tokenPayload, "https://open.spotify.com/"))
        return module to host
    }

    @Test
    fun `rejects anonymous tokens and accepts verified user tokens`() = runBlocking {
        val host = FakeHost { HttpResponse(200, """{"id":"user123"}""".toByteArray()) }
        val module = SpotifyModule().also { it.attach(host) }
        assertTrue(ModuleFeature.Integration in module.adds)

        val anon = """{"token":"${"B".repeat(40)}","anonymous":true}"""
        assertFalse(module.onSignInHeader("mochy-spotify-token", anon, "https://open.spotify.com/"))
        assertEquals(AccountState.SignedOut, module.accountState())

        // subsequent Authorization header carrying the same anonymous token stays ignored
        assertFalse(module.onSignInHeader("authorization", "Bearer ${"B".repeat(40)}", "https://api.spotify.com/v1/me"))
        assertEquals(AccountState.SignedOut, module.accountState())

        val real = """{"token":"${"C".repeat(40)}","anonymous":false}"""
        assertTrue(module.onSignInHeader("mochy-spotify-token", real, "https://open.spotify.com/"))
        assertTrue(module.verifyAccount() is AccountState.SignedIn)
    }

    @Test
    fun `verifies account and persists profile fields`() = runBlocking {
        val (module, _) = signedInModule { null }
        val state = module.verifyAccount()
        assertTrue(state is AccountState.SignedIn)
        val profile = module.profile()
        assertNotNull(profile)
        assertEquals("Mochy Listener", profile!!.displayName)
        assertEquals("user123", profile.handle)
        assertEquals("ID", profile.region)
        assertEquals("Premium", profile.planLabel)
        assertEquals("https://open.spotify.com/user/user123", profile.profileUrl)

        module.signOut()
        assertEquals(AccountState.SignedOut, module.accountState())
        assertNull(module.profile())
    }

    @Test
    fun `lists playlists, liked songs, saved albums, and listening history with fallback`() = runBlocking {
        val (module, _) = signedInModule { req ->
            when {
                req.url.contains("/v1/me/tracks?limit=1") -> HttpResponse(200, """{"total":42}""".toByteArray())
                req.url.contains("/v1/me/playlists") -> HttpResponse(
                    200,
                    """{"items":[{"id":"pl12345678901234567890","name":"Night Drive","owner":{"id":"user123","display_name":"Mochy"},"tracks":{"total":18},"images":[{"url":"https://i.scdn.co/pl.jpg","width":640}],"external_urls":{"spotify":"https://open.spotify.com/playlist/pl12345678901234567890"}}],"next":null}""".toByteArray(),
                )
                req.url.contains("/v1/playlists/pl12345678901234567890/tracks") -> HttpResponse(
                    200,
                    """{"items":[{"added_at":"2026-01-02T03:04:05Z","track":{"id":"tr1","type":"track","name":"Midnight City","duration_ms":243000,"artists":[{"name":"M83"}],"album":{"name":"Hurry Up"},"external_ids":{"isrc":"FRZ111100123"},"external_urls":{"spotify":"https://open.spotify.com/track/tr1"}}}],"next":null}""".toByteArray(),
                )
                req.url.contains("/v1/me/albums") -> HttpResponse(
                    200,
                    """{"items":[{"added_at":"2026-01-01T00:00:00Z","album":{"id":"alb1","name":"Random Access Memories","release_date":"2013-05-17","total_tracks":13,"artists":[{"name":"Daft Punk"}],"images":[{"url":"https://i.scdn.co/alb.jpg","width":640}],"external_urls":{"spotify":"https://open.spotify.com/album/alb1"}}}],"next":null}""".toByteArray(),
                )
                req.url.contains("/v1/me/player/recently-played") -> HttpResponse(403, ByteArray(0))
                req.url.contains("/v1/me/top/tracks") -> HttpResponse(
                    200,
                    """{"items":[{"id":"tr9","type":"track","name":"Instant Crush","duration_ms":337000,"artists":[{"name":"Daft Punk"}],"album":{"name":"RAM"},"external_urls":{"spotify":"https://open.spotify.com/track/tr9"}}]}""".toByteArray(),
                )
                else -> null
            }
        }
        module.verifyAccount()

        val playlists = module.playlists()
        assertEquals(2, playlists.size)
        assertTrue(playlists[0].isLiked)
        assertEquals(42, playlists[0].trackCount)
        assertEquals("Night Drive", playlists[1].name)
        assertEquals("https://open.spotify.com/playlist/pl12345678901234567890", playlists[1].shareUrl)

        val tracks = module.playlistTracks(playlists[1])
        assertEquals(1, tracks.size)
        assertEquals("Midnight City", tracks[0].title)
        assertEquals("M83", tracks[0].artist)
        assertEquals("FRZ111100123", tracks[0].isrc)
        assertEquals("spotify:track:tr1", tracks[0].sourceId)

        val albums = module.savedAlbums()
        assertEquals(1, albums.size)
        assertEquals("Random Access Memories", albums[0].name)
        assertEquals("2013", albums[0].releaseYear)

        // recently-played returned 403 -> gracefully falls back to short-term top tracks
        val history = module.listeningHistory()
        assertEquals(1, history.size)
        assertEquals("Instant Crush", history[0].track.title)
        assertEquals("Recent rotation", history[0].contextName)
    }

    @Test
    fun `resolveLink falls back across markets and parses base64 initial-state embed`() = runBlocking {
        // 1. Multi-market API fallback: account market ID returns 404, US succeeds
        val (module, host) = signedInModule { req ->
            when {
                req.url.contains("/v1/playlists/37i9dQZF1DXcBWIGoYBM5M?market=ID") -> HttpResponse(404, ByteArray(0))
                req.url.contains("/v1/playlists/37i9dQZF1DXcBWIGoYBM5M?market=US") -> HttpResponse(
                    200,
                    """{"id":"37i9dQZF1DXcBWIGoYBM5M","name":"Today's Top Hits","owner":{"display_name":"Spotify"},"images":[{"url":"https://i.scdn.co/top.jpg","width":640}]}""".toByteArray(),
                )
                req.url.contains("/v1/playlists/37i9dQZF1DXcBWIGoYBM5M/tracks") -> HttpResponse(
                    200,
                    """{"items":[{"track":{"id":"trA","type":"track","name":"Espresso","duration_ms":175000,"artists":[{"name":"Sabrina Carpenter"}],"album":{"name":"Short n' Sweet"},"external_ids":{"isrc":"USUM72403305"}}}],"next":null}""".toByteArray(),
                )
                else -> null
            }
        }
        module.verifyAccount()

        val resolved = module.resolveLink("https://open.spotify.com/intl-id/playlist/37i9dQZF1DXcBWIGoYBM5M")
        assertNotNull(resolved)
        assertEquals("Today's Top Hits", resolved!!.name)
        assertEquals(1, resolved.tracks.size)
        assertEquals("USUM72403305", resolved.tracks[0].isrc)
        assertTrue(host.requests.any { "market=ID" in it.url })
        assertTrue(host.requests.any { "market=US" in it.url })

        // 2. Signed-out embed base64 initial-state fallback
        val embedJson = """{"data":{"entity":{"name":"Indie Chill","subtitle":"Curator","trackList":[{"title":"Dreams","subtitle":"Fleetwood Mac","duration":257000,"uri":"spotify:track:0ofHAoxe9vBkTCp2UQIavz"}]}}}"""
        val b64 = Base64.getEncoder().encodeToString(embedJson.toByteArray())
        val embedHtml = """<html><body><script id="initial-state" type="text/plain">$b64</script></body></html>"""
        val anonHost = FakeHost { req ->
            if ("open.spotify.com/embed/playlist/" in req.url) HttpResponse(200, embedHtml.toByteArray())
            else HttpResponse(404, ByteArray(0))
        }
        val anonMod = SpotifyModule().also { it.attach(anonHost) }
        val fromEmbed = anonMod.resolveLink("https://open.spotify.com/playlist/1234567890123456789012")
        assertNotNull(fromEmbed)
        assertEquals("Indie Chill", fromEmbed!!.name)
        assertEquals(1, fromEmbed.tracks.size)
        assertEquals("Dreams", fromEmbed.tracks[0].title)
        assertEquals("Fleetwood Mac", fromEmbed.tracks[0].artist)

        assertEquals("https://open.spotify.com/playlist/abc", anonMod.shareUrlFor("playlist", "abc"))
        anonMod.trimMemory()
    }
}
