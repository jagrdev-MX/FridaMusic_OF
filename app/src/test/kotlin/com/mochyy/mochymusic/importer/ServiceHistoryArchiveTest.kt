package com.mochyy.mochymusic.importer

import com.mochyy.mochymusic.module.IntegrationHistoryEntry
import com.mochyy.mochymusic.module.IntegrationTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceHistoryArchiveTest {

    private fun track(id: String?, title: String, artist: String = "Artist") = IntegrationTrack(
        id = id,
        title = title,
        artist = artist,
        durationMs = 180_000L,
    )

    @Test
    fun `merges timestamped Spotify listens permanently and deduplicates same minute`() {
        val t1 = 1_700_000_000_000L
        val t2 = t1 + 120_000L
        val firstBatch = listOf(
            IntegrationHistoryEntry(track = track("sp1", "Espresso"), playedAtMs = t1, contextName = "Daily Mix 1"),
        )
        val (after1, added1) = ServiceHistoryArchive.mergeEntries(emptyList(), firstBatch, nowMs = t2)
        assertEquals(1, after1.size)
        assertEquals(1, added1.size)
        assertFalse(after1.single().mirroredToRoom)

        // Simulate marking mirrored + receiving a newer listen alongside a duplicate within the same minute
        val mirrored = after1.map { it.copy(mirroredToRoom = true) }
        val secondBatch = listOf(
            IntegrationHistoryEntry(track = track("sp2", "Please Please Please"), playedAtMs = t2),
            IntegrationHistoryEntry(track = track("sp1", "Espresso"), playedAtMs = t1 + 10_000L), // same minute bucket
        )
        val (after2, added2) = ServiceHistoryArchive.mergeEntries(mirrored, secondBatch, nowMs = t2 + 5_000L)
        assertEquals(2, after2.size)
        assertEquals(1, added2.size)
        assertEquals("sp2", after2[0].track.id)
        assertFalse(after2[0].mirroredToRoom)
        assertEquals("sp1", after2[1].track.id)
        assertTrue(after2[1].mirroredToRoom)
    }

    @Test
    fun `deduplicates timestamp-less Apple Music history inside two-hour window and allows later replay`() {
        val now = 1_700_000_000_000L
        val batch = listOf(
            IntegrationHistoryEntry(track = track("am1", "Nights", "Frank Ocean"), playedAtMs = null),
            IntegrationHistoryEntry(track = track("am2", "Pink + White", "Frank Ocean"), playedAtMs = null),
        )
        val (first, added1) = ServiceHistoryArchive.mergeEntries(emptyList(), batch, nowMs = now)
        assertEquals(2, first.size)
        assertEquals(2, added1.size)

        // Polling again 30 minutes later with the same rolling window adds 0 duplicates
        val (second, added2) = ServiceHistoryArchive.mergeEntries(first, batch, nowMs = now + 30L * 60_000L)
        assertEquals(2, second.size)
        assertEquals(0, added2.size)

        // Listening again 3 hours later records a new play in all-time history
        val (third, added3) = ServiceHistoryArchive.mergeEntries(
            second,
            listOf(IntegrationHistoryEntry(track = track("am1", "Nights", "Frank Ocean"), playedAtMs = null)),
            nowMs = now + 3L * 60L * 60_000L,
        )
        assertEquals(3, third.size)
        assertEquals(1, added3.size)
    }
}
