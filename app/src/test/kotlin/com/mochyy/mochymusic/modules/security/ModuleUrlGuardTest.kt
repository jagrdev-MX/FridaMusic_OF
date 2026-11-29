package com.mochyy.mochymusic.modules.security

import com.mochyy.mochymusic.module.MatchedTrack
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.modules.security.ModuleUrlGuard.Reach
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.Base64

// what modules may and may not reach, with and without local network access
class ModuleUrlGuardTest {

    private fun hls(vararg lines: String): String =
        "data:application/vnd.apple.mpegurl;base64," + Base64.getEncoder().encodeToString(lines.joinToString("\n").toByteArray())

    private fun stream(url: String) = SourceStream(
        url = url,
        format = StreamFormat.Hls,
        sourceLabel = "test",
        qualityLabel = "AAC",
        matched = MatchedTrack(id = "1", title = "song", artist = "artist", album = null, durationMs = null, confidence = 1f),
    )

    @Test
    fun publicModulesStayOffTheLan() {
        assertTrue(ModuleUrlGuard.isSafeRemoteUrl("https://amp-api.music.apple.com/v1/catalog"))
        assertFalse(ModuleUrlGuard.isSafeRemoteUrl("http://192.168.1.20:8080/"))
        assertFalse(ModuleUrlGuard.isSafeRemoteUrl("http://100.101.102.103/"))
        assertFalse(ModuleUrlGuard.isSafeRemoteUrl("http://nas.local/"))
        assertFalse(ModuleUrlGuard.isSafeRemoteUrl("http://[fd7a:115c:a1e0::1]/"))
    }

    @Test
    fun localModulesReachTheLanAndTailscaleButNeverThisPhone() {
        assertTrue(ModuleUrlGuard.isSafeRemoteUrl("http://192.168.1.20:8080/", reach = Reach.LocalNetwork))
        assertTrue(ModuleUrlGuard.isSafeRemoteUrl("http://100.101.102.103:10020/", reach = Reach.LocalNetwork))
        assertTrue(ModuleUrlGuard.isSafeRemoteUrl("http://nas.local/", reach = Reach.LocalNetwork))
        assertTrue(ModuleUrlGuard.isSafeRemoteUrl("http://[fd7a:115c:a1e0::1]/", reach = Reach.LocalNetwork))
        assertFalse(ModuleUrlGuard.isSafeRemoteUrl("http://127.0.0.1:10020/", reach = Reach.LocalNetwork))
        assertFalse(ModuleUrlGuard.isSafeRemoteUrl("http://localhost/", reach = Reach.LocalNetwork))
        assertFalse(ModuleUrlGuard.isSafeRemoteUrl("http://169.254.169.254/latest/meta-data", reach = Reach.LocalNetwork))
        assertFalse(ModuleUrlGuard.isSafeRemoteUrl("file:///data/data/x", reach = Reach.LocalNetwork))
        assertTrue(ModuleUrlGuard.isBlockedAddress(InetAddress.getByName("::ffff:127.0.0.1"), Reach.LocalNetwork))
    }

    @Test
    fun appleStylePlaylistIsAllowed() {
        val playlist = hls(
            "#EXTM3U",
            "#EXT-X-KEY:METHOD=SAMPLE-AES-CTR,URI=\"data:text/plain;base64,AAAA\",KEYFORMAT=\"urn:uuid:edef8ba9\"",
            "#EXT-X-MAP:URI=\"https://aod.itunes.apple.com/itunes-assets/x/init.mp4\"",
            "#EXTINF:10.0,",
            "https://aod.itunes.apple.com/itunes-assets/x/seg1.mp4",
        )
        assertNotNull(ModuleUrlGuard.sanitizeStream(stream(playlist)))
    }

    @Test
    fun playlistsPointingInsideAreRefused() {
        assertNull(ModuleUrlGuard.sanitizeStream(stream(hls("#EXTM3U", "#EXTINF:10.0,", "file:///data/data/com.mochyy.mochymusic/shared_prefs/x.xml"))))
        assertNull(ModuleUrlGuard.sanitizeStream(stream(hls("#EXTM3U", "#EXTINF:10.0,", "http://192.168.1.1/admin"))))
        assertNull(ModuleUrlGuard.sanitizeStream(stream(hls("#EXTM3U", "#EXT-X-KEY:METHOD=AES-128,URI=\"content://media/x\""))))
        // a playlist inside a playlist is opened up too
        val inner = hls("#EXTM3U", "#EXTINF:10.0,", "http://10.0.0.5/seg.ts")
        assertNull(ModuleUrlGuard.sanitizeStream(stream(hls("#EXTM3U", "#EXT-X-STREAM-INF:BANDWIDTH=1", inner))))
        // a data url that isn't a playlist isn't a stream
        assertNull(ModuleUrlGuard.sanitizeStream(stream("data:text/html;base64,PGgxPg==")))
    }

    @Test
    fun lanSegmentsNeedLocalNetworkAccess() {
        val playlist = hls("#EXTM3U", "#EXTINF:10.0,", "http://100.80.1.2:20020/seg1.ts")
        assertNull(ModuleUrlGuard.sanitizeStream(stream(playlist)))
        assertNotNull(ModuleUrlGuard.sanitizeStream(stream(playlist), Reach.LocalNetwork))
    }
}
