package com.mochyy.mochymusic.module.spotify

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleStorage
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.StreamDrm
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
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

    @Test
    fun `resolves Spotify Widevine AAC 256 stream end-to-end`() = runBlocking {
        val trackId = "2qSkIjg1o9h3YT9RAgYN75" // base62 -> 32-char hex GID
        val gidHex = SpotifyModule.base62ToHexGid(trackId)
        assertNotNull(gidHex)
        assertEquals(32, gidHex!!.length)

        val psshB64 = Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3, 4))
        val (module, host) = signedInModule { req ->
            when {
                "/v1/search?" in req.url -> HttpResponse(
                    200,
                    """{"tracks":{"items":[{"id":"$trackId","name":"Espresso","duration_ms":175459,"artists":[{"name":"Sabrina Carpenter"}],"album":{"name":"Short n' Sweet"},"external_ids":{"isrc":"USUM72403305"},"external_urls":{"spotify":"https://open.spotify.com/track/$trackId"}}]}}""".toByteArray(),
                )
                "metadata/4/track/$gidHex" in req.url -> HttpResponse(
                    200,
                    """{"file":[{"file_id":"aabbccdd11223344","format":"MP4_256"},{"file_id":"1122334455667788","format":"MP4_128"}]}""".toByteArray(),
                )
                "storage-resolve/v2/files/audio/interactive/11/aabbccdd11223344" in req.url -> HttpResponse(
                    200,
                    """{"cdnurl":["https://audio-ak.spotifycdn.com/audio/aabbccdd11223344?token=ok"]}""".toByteArray(),
                )
                "seektable/aabbccdd11223344.json" in req.url -> HttpResponse(
                    200,
                    """{"pssh":"$psshB64"}""".toByteArray(),
                )
                "melody/v1/license_url" in req.url -> HttpResponse(
                    200,
                    """{"uri":"https://spclient.wg.spotify.com/widevine-license/v1/audio/license"}""".toByteArray(),
                )
                "widevine-license/v1/audio/license" in req.url -> HttpResponse(
                    200,
                    byteArrayOf(9, 8, 7, 6),
                )
                else -> null
            }
        }
        module.verifyAccount()

        assertTrue(ModuleFeature.AudioSource in module.adds)
        val result = module.resolve(
            TrackQuery("Espresso", listOf("Sabrina Carpenter"), durationMs = 175_000, isrc = "USUM72403305"),
            mapOf(SpotifyModule.ChoiceQuality to SpotifyModule.OptionAac256),
        )
        assertTrue(result is ResolveResult.Found)
        val stream = (result as ResolveResult.Found).stream
        assertEquals(StreamFormat.Progressive, stream.format)
        assertEquals("AAC", stream.codec)
        assertEquals("AAC 256", stream.qualityLabel)
        assertEquals("https://audio-ak.spotifycdn.com/audio/aabbccdd11223344?token=ok", stream.url)
        val drm = stream.drm as StreamDrm.Widevine
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), drm.initData.single())
        assertArrayEquals(byteArrayOf(9, 8, 7, 6), drm.license.acquire(byteArrayOf(4, 5)))
        assertTrue(host.requests.any { "widevine-license/v1/audio/license" in it.url && it.method == "POST" })
    }

    @Test
    fun `supports search, personalized shelves, recommendations fallback, top stats, link match and writes`() = runBlocking {
        val (module, host) = signedInModule { req ->
            when {
                req.url.contains("/v1/search?") && "artist" in req.url -> HttpResponse(
                    200,
                    """{"tracks":{"items":[{"id":"tr1","name":"Espresso","duration_ms":175000,"artists":[{"id":"ar1","name":"Sabrina Carpenter"}],"album":{"name":"Short n' Sweet"},"external_urls":{"spotify":"https://open.spotify.com/track/tr1"}}]},"artists":{"items":[{"id":"ar1","name":"Sabrina Carpenter","genres":["pop"],"external_urls":{"spotify":"https://open.spotify.com/artist/ar1"}}]},"albums":{"items":[{"id":"al1","name":"Short n' Sweet","release_date":"2024-08-23","total_tracks":12,"artists":[{"name":"Sabrina Carpenter"}]}]},"playlists":{"items":[{"id":"pl1","name":"Pop Mix","owner":{"display_name":"Spotify"},"tracks":{"total":50}}]}}""".toByteArray(),
                )
                req.url.contains("/v1/search?") -> HttpResponse(
                    200,
                    """{"tracks":{"items":[{"id":"tr1","name":"Espresso","duration_ms":175000,"artists":[{"name":"Sabrina Carpenter"}],"album":{"name":"Short n' Sweet"},"external_urls":{"spotify":"https://open.spotify.com/track/tr1"}}]}}""".toByteArray(),
                )
                req.url.contains("/v1/me/playlists") -> HttpResponse(
                    200,
                    """{"items":[{"id":"dw1","name":"Discover Weekly","owner":{"id":"spotify","display_name":"Spotify"},"tracks":{"total":30}},{"id":"dm1","name":"Daily Mix 1","owner":{"id":"spotify","display_name":"Spotify"},"tracks":{"total":50}}],"next":null}""".toByteArray(),
                )
                req.url.contains("/v1/me/player/recently-played") -> HttpResponse(
                    200,
                    """{"items":[{"played_at":"2026-01-01T12:00:00Z","track":{"id":"tr1","type":"track","name":"Espresso","duration_ms":175000,"artists":[{"name":"Sabrina Carpenter"}]}}]}""".toByteArray(),
                )
                req.url.contains("/v1/me/top/tracks") -> HttpResponse(
                    200,
                    """{"items":[{"id":"tr1","type":"track","name":"Espresso","duration_ms":175000,"artists":[{"name":"Sabrina Carpenter"}]}]}""".toByteArray(),
                )
                req.url.contains("/v1/me/top/artists") -> HttpResponse(
                    200,
                    """{"items":[{"id":"ar1","name":"Sabrina Carpenter","genres":["pop"]}]}""".toByteArray(),
                )
                req.url.contains("/v1/me/following") -> HttpResponse(200, """{"artists":{"items":[]}}""".toByteArray())
                // recommendations endpoint returns 404 -> falls back to related-artists + top-tracks
                req.url.contains("/v1/recommendations?") -> HttpResponse(404, ByteArray(0))
                req.url.contains("/v1/artists/ar1/related-artists") -> HttpResponse(
                    200,
                    """{"artists":[{"id":"ar2","name":"Chappell Roan"}]}""".toByteArray(),
                )
                req.url.contains("/v1/artists/ar2/top-tracks") -> HttpResponse(
                    200,
                    """{"tracks":[{"id":"tr2","type":"track","name":"Good Luck, Babe!","duration_ms":218000,"artists":[{"name":"Chappell Roan"}]}]}""".toByteArray(),
                )
                req.url.contains("/v1/me/tracks?ids=tr1") && req.method == "PUT" -> HttpResponse(200, ByteArray(0))
                req.url.contains("/v1/users/user123/playlists") && req.method == "POST" -> HttpResponse(
                    201,
                    """{"id":"newPl","name":"Roadtrip","description":"Vibes","external_urls":{"spotify":"https://open.spotify.com/playlist/newPl"}}""".toByteArray(),
                )
                req.url.contains("/v1/playlists/newPl/tracks") && (req.method == "POST" || req.method == "DELETE") ->
                    HttpResponse(200, """{"snapshot_id":"snap1"}""".toByteArray())
                req.url.endsWith("/v1/playlists/newPl") && req.method == "PUT" -> HttpResponse(200, ByteArray(0))
                else -> null
            }
        }
        module.verifyAccount()

        val search = module.search("Espresso", limit = 10)
        assertEquals("Espresso", search.tracks.single().title)
        assertEquals("Sabrina Carpenter", search.artists.single().name)
        assertEquals("Short n' Sweet", search.albums.single().name)
        assertEquals("Pop Mix", search.playlists.single().name)

        val shelves = module.personalizedShelves()
        val mfy = shelves.firstOrNull { it.id == "spotify:made_for_you" }
        assertNotNull(mfy)
        assertEquals(2, mfy!!.playlists.size)

        val recs = module.recommendations(seedArtists = listOf("ar1"), limit = 10)
        assertEquals("Good Luck, Babe!", recs.single().title)

        val stats = module.topStats("short_term", 5)
        assertEquals("Espresso", stats.topTracks.single().title)
        assertEquals("Sabrina Carpenter", stats.topArtists.single().name)

        val link = module.matchTrackLink("Espresso", listOf("Sabrina Carpenter"), durationMs = 175_000)
        assertEquals("https://open.spotify.com/track/tr1", link)

        assertTrue(module.setTrackLiked("tr1", true))
        val created = module.createServicePlaylist("Roadtrip", "Vibes")
        assertEquals("newPl", created?.id)
        assertTrue(module.renameServicePlaylist("newPl", "Night Roadtrip"))
        assertTrue(module.addTracksToPlaylist("newPl", listOf("tr1")))
        assertTrue(module.removeTracksFromPlaylist("newPl", listOf("tr1")))
        assertTrue(host.requests.any { it.method == "PUT" && it.url.endsWith("/v1/playlists/newPl") })
    }
}
