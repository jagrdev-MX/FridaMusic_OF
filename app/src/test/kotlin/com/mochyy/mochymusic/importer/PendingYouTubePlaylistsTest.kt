package com.mochyy.mochymusic.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingYouTubePlaylistsTest {

    private val remoteTwenty = (1..20).map { "VLPL$it" }

    @Test
    fun shortReadNeverDeletesLocalPlaylists() {
        val dropped = PendingYouTubePlaylists.droppedRemotePlaylists(
            localLinkedBrowseIds = remoteTwenty,
            seenRemote = remoteTwenty.toSet(),
            remoteIds = remoteTwenty.take(5).toSet(),
            wholeList = false,
        )
        assertNull(dropped)
    }

    @Test
    fun firstSyncWithoutSeenHistoryTakesNothingOff() {
        val dropped = PendingYouTubePlaylists.droppedRemotePlaylists(
            localLinkedBrowseIds = remoteTwenty,
            seenRemote = null,
            remoteIds = remoteTwenty.take(5).toSet(),
            wholeList = true,
        )
        assertEquals(emptySet<String>(), dropped)
    }

    @Test
    fun singleRemoteDeletionIsMirroredLocally() {
        val dropped = PendingYouTubePlaylists.droppedRemotePlaylists(
            localLinkedBrowseIds = remoteTwenty,
            seenRemote = remoteTwenty.toSet(),
            remoteIds = (remoteTwenty - "VLPL3").toSet(),
            wholeList = true,
        )
        assertEquals(setOf("VLPL3"), dropped)
    }

    @Test
    fun emptyListHiccupWhenManyExistedIsRejected() {
        val dropped = PendingYouTubePlaylists.droppedRemotePlaylists(
            localLinkedBrowseIds = remoteTwenty,
            seenRemote = remoteTwenty.toSet(),
            remoteIds = emptySet(),
            wholeList = true,
        )
        assertNull(dropped)
    }

    @Test
    fun massWipeHiccupIsRejected() {
        // 15 of 20 playlists vanishing at once (>10 AND >1/3) is treated as a transient API truncation
        val dropped = PendingYouTubePlaylists.droppedRemotePlaylists(
            localLinkedBrowseIds = remoteTwenty,
            seenRemote = remoteTwenty.toSet(),
            remoteIds = remoteTwenty.take(5).toSet(),
            wholeList = true,
        )
        assertNull(dropped)
    }

    @Test
    fun smallAccountDeletingAllTwoPlaylistsStillMirrors() {
        val two = listOf("VLPL1", "VLPL2")
        val dropped = PendingYouTubePlaylists.droppedRemotePlaylists(
            localLinkedBrowseIds = two,
            seenRemote = two.toSet(),
            remoteIds = emptySet(),
            wholeList = true,
        )
        assertEquals(two.toSet(), dropped)
    }

    @Test
    fun pendingLocalDeletesAreExcludedFromRemoteDropSet() {
        val dropped = PendingYouTubePlaylists.droppedRemotePlaylists(
            localLinkedBrowseIds = remoteTwenty,
            seenRemote = remoteTwenty.toSet(),
            remoteIds = (remoteTwenty - setOf("VLPL1", "VLPL2")).toSet(),
            wholeList = true,
            pendingDeletes = setOf("VLPL1"),
        )
        assertEquals(setOf("VLPL2"), dropped)
    }

    @Test
    fun locallyCreatedNeverSeenPlaylistsStayUntouched() {
        val localWithExtra = remoteTwenty + listOf("VLPL_BRAND_NEW")
        val dropped = PendingYouTubePlaylists.droppedRemotePlaylists(
            localLinkedBrowseIds = localWithExtra,
            seenRemote = remoteTwenty.toSet(),
            remoteIds = remoteTwenty.toSet(),
            wholeList = true,
        )
        assertEquals(emptySet<String>(), dropped)
    }
}
