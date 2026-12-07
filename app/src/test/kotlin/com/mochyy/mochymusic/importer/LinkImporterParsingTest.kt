package com.mochyy.mochymusic.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class LinkImporterParsingTest {

    @Test
    fun detectsAllSupportedServicesIncludingShortLinksAndTidal() {
        assertEquals(LinkSource.SPOTIFY, LinkImporter.detect("https://open.spotify.com/intl-id/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertEquals(LinkSource.SPOTIFY, LinkImporter.detect("https://spoti.fi/3abcXYZ"))
        assertEquals(LinkSource.APPLE_MUSIC, LinkImporter.detect("https://music.apple.com/playlist/pl.u-abc"))
        assertEquals(LinkSource.APPLE_MUSIC, LinkImporter.detect("https://geo.music.apple.com/jp/album/test/123?i=456"))
        assertEquals(LinkSource.APPLE_MUSIC, LinkImporter.detect("https://apple.co/3xyz"))
        assertEquals(LinkSource.TIDAL, LinkImporter.detect("https://tidal.com/browse/playlist/12345678-1234-1234-1234-1234567890ab"))
        assertEquals(LinkSource.TIDAL, LinkImporter.detect("https://link.tidal.com/abcde"))
        assertEquals(LinkSource.DEEZER, LinkImporter.detect("https://dzr.page.link/abc123"))
        assertEquals(LinkSource.YOUTUBE, LinkImporter.detect("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(LinkSource.SOUNDCLOUD, LinkImporter.detect("https://soundcloud.com/artist/sets/mix/s-secret123"))
        assertNull(LinkImporter.detect("https://example.com/not-a-music-link"))
    }

    @Test
    fun parsesSpotifyEmbedNextDataAndBase64InitialStateAndSingleTrack() {
        val nextHtml = """
            <html><body><script id="__NEXT_DATA__" type="application/json">
            {"props":{"pageProps":{"state":{"data":{"entity":{
              "name":"Late Night",
              "subtitle":"Curator\u00A0Name",
              "coverArt":{"sources":[{"url":"https://i.scdn.co/sm.jpg","width":300},{"url":"https://i.scdn.co/lg.jpg","width":640}]},
              "trackList":[{"title":"Nightcall","subtitle":"Kavinsky","duration":258000,"uri":"spotify:track:0U0ldCRmgCqhVvD6ksG63j"}]
            }}}}}}
            </script></body></html>
        """.trimIndent()
        val parsedNext = LinkImporter.parseSpotifyEmbed(nextHtml, "playlist")
        assertEquals(ImportSource.SPOTIFY, parsedNext.provider)
        assertEquals(1, parsedNext.playlists["Late Night"]?.size)
        assertEquals("Kavinsky", parsedNext.playlists["Late Night"]?.first()?.artist)
        assertEquals("https://i.scdn.co/lg.jpg", parsedNext.playlistCovers["Late Night"])

        // base64 initial-state fallback
        val b64Payload = Base64.getEncoder().encodeToString(
            """{"data":{"entity":{"name":"Solo Track","artists":[{"name":"Daft Punk"}],"duration":200000,"uri":"spotify:track:1111111111111111111111"}}}""".toByteArray(),
        )
        val b64Html = """<html><body><script id="initial-state" type="text/plain">$b64Payload</script></body></html>"""
        val parsedTrack = LinkImporter.parseSpotifyEmbed(b64Html, "track")
        assertEquals(1, parsedTrack.playlists["Solo Track"]?.size)
        assertEquals("Daft Punk", parsedTrack.playlists["Solo Track"]?.first()?.artist)
    }

    @Test
    fun parsesTidalJsonLdHtmlFallback() {
        val html = """
            <html><head>
            <meta property="og:image" content="https://resources.tidal.com/images/cover.jpg"/>
            <script type="application/ld+json">
            {
              "@type": "MusicPlaylist",
              "name": "Hi-Res Essentials",
              "track": [
                {"name": "Bohemian Rhapsody", "byArtist": {"name": "Queen"}, "inAlbum": {"name": "A Night at the Opera"}, "isrcCode": "GBUM71029604"}
              ]
            }
            </script>
            </head></html>
        """.trimIndent()
        val parsed = LinkImporter.parseTidalHtml(
            html = html,
            type = "playlist",
            id = "12345678-1234-1234-1234-1234567890ab",
            pageUrl = "https://tidal.com/browse/playlist/12345678-1234-1234-1234-1234567890ab",
        )
        assertNotNull(parsed)
        assertEquals(ImportSource.TIDAL, parsed!!.provider)
        val tracks = parsed.playlists["Hi-Res Essentials"]
        assertNotNull(tracks)
        assertEquals(1, tracks!!.size)
        assertEquals("Bohemian Rhapsody", tracks[0].title)
        assertEquals("Queen", tracks[0].artist)
        assertEquals("GBUM71029604", tracks[0].isrc)
    }
}
