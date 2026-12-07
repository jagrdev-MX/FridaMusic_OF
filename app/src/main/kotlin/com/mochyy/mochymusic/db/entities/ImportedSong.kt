package com.mochyy.mochymusic.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import java.time.LocalDateTime

// a song that came into the app by an import and from where, a song imported from two services has two rows, deliberately no foreign key to the song since songs are re-inserted and replaced in places and a cascade would quietly drop the record, a row whose song is gone simply never joins, and the source is an import source key
@Immutable
@Entity(
    tableName = "imported_song",
    primaryKeys = ["songId", "source"],
    indices = [Index(value = ["source"])],
)
data class ImportedSong(
    val songId: String,
    val source: String,
    val importedAt: LocalDateTime,
)

/** How many songs each service brought in. */
data class ImportedSourceCount(
    val source: String,
    val songCount: Int,
)

// one album a service's songs come from, with its cover
data class ImportedAlbumRow(
    val source: String,
    val thumbnailUrl: String?,
)
