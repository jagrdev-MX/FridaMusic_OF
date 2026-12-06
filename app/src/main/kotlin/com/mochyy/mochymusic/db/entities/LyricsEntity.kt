package com.mochyy.mochymusic.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey val id: String,
    val lyrics: String,
    @ColumnInfo(defaultValue = "Unknown") val provider: String = "Unknown",
    @ColumnInfo(defaultValue = "") val translatedLyrics: String = "",
    @ColumnInfo(defaultValue = "") val translationLanguage: String = "",
    @ColumnInfo(defaultValue = "") val translationMode: String = "",
    // when every source came back with nothing, so the song is left alone for a week instead of asking them all on each play
    @ColumnInfo(defaultValue = "0") val missedAt: Long = 0L,
) {
    // a saved answer that still counts: real lyrics, or a "no lyrics" younger than a week
    fun stillStands(now: Long = System.currentTimeMillis()): Boolean =
        lyrics != LYRICS_NOT_FOUND || now - missedAt < MISS_KEPT_MS

    companion object {
        const val LYRICS_NOT_FOUND = "LYRICS_NOT_FOUND"

        // how long a song no source had lyrics for is left alone, long enough to spare the servers and short enough to pick up lyrics added later
        const val MISS_KEPT_MS = 7L * 24 * 60 * 60 * 1000

        // a lookup's answer as a row, a "no lyrics" stamped with when it was asked
        fun fromLookup(id: String, lyrics: String, provider: String) = LyricsEntity(
            id = id,
            lyrics = lyrics,
            provider = provider,
            missedAt = if (lyrics == LYRICS_NOT_FOUND) System.currentTimeMillis() else 0L,
        )
    }
}
