package com.jagr.fridamusic.db.entities

import androidx.room.Entity
import androidx.room.Index

/** A catalog ID observed for an artist; baseline entries never trigger an alert. */
@Entity(tableName = "notification_known_release", primaryKeys = ["artistId", "releaseId"], indices = [Index(value = ["observedAt"])])
data class KnownNotificationRelease(
    val artistId: String,
    val releaseId: String,
    val observedAt: Long,
    val releaseAt: Long,
    val title: String,
    val artistName: String,
    val artworkUrl: String?,
    val pending: Boolean,
)

@Entity(tableName = "notification_artist_scan")
data class NotificationArtistScan(
    @androidx.room.PrimaryKey val artistId: String,
    val scannedAt: Long,
)
