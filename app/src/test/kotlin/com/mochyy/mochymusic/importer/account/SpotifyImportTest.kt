package com.mochyy.mochymusic.importer.account

import com.mochyy.mochymusic.importer.ImportedTrack
import com.mochyy.mochymusic.ui.screens.settings.importsync.isAllowedRequestUrl
import com.mochyy.mochymusic.ui.screens.settings.importsync.isSpotifyPostLoginUrl
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyImportTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun allowedRequestUrlPermitsServiceApiSubdomainsAndBlocksSpoofs() {
        val origins = AccountService.SPOTIFY.playerOrigins
        val apiHosts = AccountService.SPOTIFY.apiHosts

        assertTrue(isAllowedRequestUrl("https://open.spotify.com/api/token", origins, apiHosts))
        assertTrue(isAllowedRequestUrl("https://api-partner.spotify.com/pathfinder/v2/query", origins, apiHosts))
        assertTrue(isAllowedRequestUrl("https://api.spotify.com/v1/me", origins, apiHosts))
        assertTrue(isAllowedRequestUrl("https://clienttoken.spotify.com/v1/clienttoken", origins, apiHosts))

        assertFalse(isAllowedRequestUrl("http://api-partner.spotify.com/pathfinder/v2/query", origins, apiHosts))
        assertFalse(isAllowedRequestUrl("https://api-partner.spotify.com:8443/pathfinder/v2/query", origins, apiHosts))
        assertFalse(isAllowedRequestUrl("https://spotify.com.evil.com/pathfinder/v2/query", origins, apiHosts))
        assertFalse(isAllowedRequestUrl("https://evilspotify.com/v1/me", origins, apiHosts))
        // without apiHosts, third-party modules stay restricted to exact playerOrigins
        assertFalse(isAllowedRequestUrl("https://api-partner.spotify.com/pathfinder/v2/query", origins, emptySet()))
    }

    @Test
    fun spotifyPostLoginUrlDistinguishesLoginFromStatusAndPlayer() {
        assertFalse(isSpotifyPostLoginUrl("https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"))
        assertFalse(isSpotifyPostLoginUrl("https://accounts.spotify.com/en/login"))
        assertFalse(isSpotifyPostLoginUrl("https://challenge.spotify.com/c/123"))
        assertFalse(isSpotifyPostLoginUrl("https://accounts.google.com/o/oauth2/auth"))

        assertTrue(isSpotifyPostLoginUrl("https://accounts.spotify.com/en/status"))
        assertTrue(isSpotifyPostLoginUrl("https://accounts.spotify.com/status"))
        assertTrue(isSpotifyPostLoginUrl("https://open.spotify.com/"))
        assertTrue(isSpotifyPostLoginUrl("https://open.spotify.com/intl-id/collection/tracks"))
        assertTrue(isSpotifyPostLoginUrl("https://www.spotify.com/us/account/overview/"))
    }

    @Test
    fun capturedCredentialsEvictsAnonymousTokensAndPrefersVerifiedAndLiveQueries() {
        val creds = CapturedCredentials()
        val anon = "BQAnonymousTokenValue1234567890"
        val real = "BQVerifiedUserTokenValue1234567890"
        val other = "BQOtherBearerTokenValue1234567890"

        creds.addHeader("authorization", "Bearer $anon", "https://api-partner.spotify.com/pathfinder/v2/query")
        creds.addHeader("authorization", "Bearer $other", "https://api-partner.spotify.com/pathfinder/v2/query")
        creds.addHeader(
            SPOTIFY_TOKEN_HEADER,
            """{"token":"$anon","anonymous":true,"clientId":"cid-1","clientVersion":"1.2.3"}""",
            "https://open.spotify.com/api/token",
        )
        creds.addHeader(
            SPOTIFY_TOKEN_HEADER,
            """{"token":"$real","anonymous":false,"clientId":"cid-1"}""",
            "https://open.spotify.com/api/token",
        )
        // reporting the anonymous token again through authorization must stay ignored
        creds.addHeader("authorization", "Bearer $anon", "https://api-partner.spotify.com/pathfinder/v2/query")

        val bearers = creds.bearers("spotify.com")
        assertFalse(anon in bearers)
        assertEquals(real, bearers.first())
        assertEquals(listOf(real, other), bearers)
        assertEquals("cid-1", creds.spotifyClientId())
        assertEquals("1.2.3", creds.spotifyClientVersion())

        creds.addHeader(
            WEB_PLAYER_QUERY_HEADER,
            """{"name":"libraryV3","hash":"${"a".repeat(64)}","variables":{},"url":"https://api-partner.spotify.com/pathfinder/v2/query","post":true,"guessed":true}""",
            "https://open.spotify.com/collection/tracks",
        )
        assertTrue(creds.queries().single().guessed)
        creds.addHeader(
            WEB_PLAYER_QUERY_HEADER,
            """{"name":"libraryV3","hash":"${"b".repeat(64)}","variables":{"limit":50},"url":"https://api-partner.spotify.com/pathfinder/v2/query","post":true,"guessed":false}""",
            "https://api-partner.spotify.com/pathfinder/v2/query",
        )
        assertFalse(creds.queries().single().guessed)
        assertEquals("b".repeat(64), creds.queries().single().hash)
    }

    @Test
    fun spotifyWebPlayerParsesLegacyUrisAlternateShapesAndLocalTracks() {
        assertEquals("37i9dQZF1DXcBWIGoYBM5M", SpotifyWebPlayer.extractPlaylistId("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M"))
        assertEquals("4abcDEF1234567890xyzAB", SpotifyWebPlayer.extractPlaylistId("spotify:user:legacyuser:playlist:4abcDEF1234567890xyzAB"))
        assertNull(SpotifyWebPlayer.extractPlaylistId("spotify:album:12345"))

        val libraryPage = json.parseToJsonElement(
            """
            {
              "data": {
                "me": {
                  "libraryV3": {
                    "totalCount": 3,
                    "items": [
                      {
                        "item": {
                          "_uri": "spotify:collection:tracks",
                          "data": { "__typename": "PseudoPlaylist", "count": 42 }
                        }
                      },
                      {
                        "item": {
                          "_uri": "spotify:user:oldacct:playlist:legacy1234567890123456",
                          "data": {
                            "__typename": "Playlist",
                            "name": "Roadtrip",
                            "ownerV2": { "data": { "name": "Alex" } },
                            "content": { "totalCount": 18 }
                          }
                        }
                      }
                    ]
                  }
                }
              }
            }
            """.trimIndent(),
        ) as JsonObject

        val playlists = LinkedHashMap<String, RemotePlaylist>()
        val liked = SpotifyWebPlayer.LikedCount()
        SpotifyWebPlayer.collectPlaylists(libraryPage, null, playlists, liked)
        assertEquals(42, liked.value)
        assertEquals(1, playlists.size)
        val roadtrip = playlists["legacy1234567890123456"]!!
        assertEquals("Roadtrip", roadtrip.name)
        assertEquals(18, roadtrip.trackCount)
        assertEquals("by Alex", roadtrip.subtitle)

        val tracksPage = json.parseToJsonElement(
            """
            {
              "data": {
                "playlistV2": {
                  "content": {
                    "totalCount": 3,
                    "items": [
                      {
                        "addedAt": { "isoString": "2026-05-01T10:00:00Z" },
                        "itemV2": {
                          "data": {
                            "__typename": "Track",
                            "uri": "spotify:track:1111111111111111111111",
                            "name": "Starlight",
                            "artists": { "items": [ { "data": { "profile": { "name": "Muse" } } } ] },
                            "albumOfTrack": { "name": "Black Holes" },
                            "trackDuration": { "totalMilliseconds": 240000 }
                          }
                        }
                      },
                      {
                        "addedAt": "2026-05-02T10:00:00Z",
                        "itemV2": {
                          "data": {
                            "__typename": "Episode",
                            "uri": "spotify:episode:2222222222222222222222",
                            "name": "Podcast Ep"
                          }
                        }
                      },
                      {
                        "addedAt": { "isoString": "2026-05-03T10:00:00Z" },
                        "itemV2": {
                          "data": {
                            "__typename": "LocalTrack",
                            "uri": "spotify:local:Artist:Album:Demo:180",
                            "name": "Demo",
                            "artistName": "Indie Band",
                            "albumName": "Tape",
                            "localTrackDuration": { "totalMilliseconds": 180000 }
                          }
                        }
                      }
                    ]
                  }
                }
              }
            }
            """.trimIndent(),
        ) as JsonObject

        val list = SpotifyWebPlayer.trackPageList(tracksPage, isLiked = false)!!
        val tracks: List<ImportedTrack> = SpotifyWebPlayer.tracksOf(list.items)
        assertEquals(2, tracks.size)
        assertEquals("Starlight", tracks[0].title)
        assertEquals("Muse", tracks[0].artist)
        assertEquals("Black Holes", tracks[0].album)
        assertEquals(240_000L, tracks[0].durationMs)
        assertEquals("spotify:track:1111111111111111111111", tracks[0].sourceId)
        assertTrue((tracks[0].addedAtMs ?: 0L) > 0L)

        assertEquals("Demo", tracks[1].title)
        assertEquals("Indie Band", tracks[1].artist)
        assertEquals("Tape", tracks[1].album)
        assertEquals(180_000L, tracks[1].durationMs)
    }
}
