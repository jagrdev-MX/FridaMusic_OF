package com.mochyy.mochymusic.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.Embedded
import androidx.room.Ignore
import androidx.room.Junction
import androidx.room.Relation

@Immutable
data class Song
@JvmOverloads
constructor(
    @Embedded val song: SongEntity,

    // in whatever order sqlite reads them, read artists instead
    @Relation(
        entity = ArtistEntity::class,
        entityColumn = "id",
        parentColumn = "id",
        associateBy =
            Junction(
                value = SortedSongArtistMap::class,
                parentColumn = "songId",
                entityColumn = "artistId",
            ),
    )
    val unorderedArtists: List<ArtistEntity>,

    @Relation(
        entity = AlbumEntity::class,
        entityColumn = "id",
        parentColumn = "id",
        associateBy =
            Junction(
                value = SongAlbumMap::class,
                parentColumn = "songId",
                entityColumn = "albumId",
            ),
    )
    val album: AlbumEntity? = null,

    @Relation(
        parentColumn = "id",
        entityColumn = "id"
    )
    val format: FormatEntity? = null,

    // where each artist sits in the song's credits
    @Relation(
        parentColumn = "id",
        entityColumn = "songId",
    )
    val artistPositions: List<SongArtistMap> = emptyList(),
) : LocalItem() {
    // android 14+ sqlite drops the view's sort inside the join and reads artists in id order, which put a featured artist first and scrobbled the song under them
    @Ignore
    val artists: List<ArtistEntity> = inCreditOrder(unorderedArtists, artistPositions)

    override val id: String
        get() = song.id
    override val title: String
        get() = song.title
    override val thumbnailUrl: String?
        get() = song.thumbnailUrl
    val romanizeLyrics: Boolean
        get() = song.romanizeLyrics
}

private fun inCreditOrder(artists: List<ArtistEntity>, positions: List<SongArtistMap>): List<ArtistEntity> {
    if (artists.size < 2 || positions.isEmpty()) return artists
    val positionOf = positions.associate { it.artistId to it.position }
    return artists.sortedBy { positionOf[it.id] ?: Int.MAX_VALUE }
}
