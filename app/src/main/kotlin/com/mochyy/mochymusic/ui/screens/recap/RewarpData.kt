// what the yearly story shows past the usual stats: your top albums, the artist that stayed on top for months, your genres and the pictures behind each page

package com.mochyy.mochymusic.ui.screens.recap

import android.content.Context
import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.utils.ArtistGenres
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Immutable
internal class RewarpAlbum(val title: String, val artist: String?, val coverUrl: String, val plays: Int, val firstPlay: LocalDate?)

// one artist on top of every month from [firstMonth] to [lastMonth] (1..12)
@Immutable
internal class RewarpStreak(val name: String, val thumbnailUrl: String?, val firstMonth: Int, val lastMonth: Int) {
    val months: Int get() = lastMonth - firstMonth + 1
}

@Immutable
internal class RewarpExtras(
    val topAlbum: RewarpAlbum?,
    val topAlbums: List<RewarpAlbum>,
    val albumCovers: List<String>,
    val streak: RewarpStreak?,
    // most played first: your top artist's songs, the streak artist's and the top album's, for the pages that show them
    val artistSongs: List<String>,
    val streakSongs: List<String>,
    val albumSongs: List<String>,
)

// [songIds] are your top songs from the favourite genre, for its page
@Immutable
internal class RewarpGenres(val shares: List<GenreShare>, val covers: List<String>, val songIds: List<String>)

// the pictures behind a page, one after another: each slides in from the right, drifts left and fades into the next
@Immutable
internal class PhotoTrack(
    val urls: List<String>,
    val enterAt: Float,
    val leaveAt: Float,
    val hold: Float,
    // keep going round the list until the page leaves, or stop on the last picture
    val loop: Boolean,
)

// a month only counts as someone's when they got at least this much of it
private const val StreakMonthMinMs = 20 * 60_000L

// how many songs each highlight may choose from when its first one already plays somewhere else
private const val SongChoices = 5

// a year only gets its story once it had this many different songs and artists
internal const val RewrapMinSongs = 15
internal const val RewrapMinArtists = 7

// the story is out from the 1st of december to the 6th of january, about the year that's ending or just ended
internal fun rewrapYearFor(today: LocalDate): Int? = when {
    today.monthValue == 12 -> today.year
    today.monthValue == 1 && today.dayOfMonth <= 6 -> today.year - 1
    else -> null
}

internal fun ListeningStats.unlocksRewrap(): Boolean = songCount >= RewrapMinSongs && artistCount >= RewrapMinArtists

// the year the story is about right now, when it's out and enough was played; [anytime] is the experimental preview, which also falls back to last year
internal suspend fun loadRewarpYear(db: MusicDatabase, today: LocalDate, anytime: Boolean = false): Pair<ListeningStats, RecapPlays>? {
    val years = if (anytime) listOf(today.year, today.year - 1) else listOfNotNull(rewrapYearFor(today))
    for (year in years) {
        val loaded = runCatching { RecapRepository.loadWithPlays(db, StatsRange.yearOf(LocalDate.of(year, 1, 1))) }.getOrNull()
        if (loaded != null && (if (anytime) !loaded.first.isEmpty else loaded.first.unlocksRewrap())) return loaded
    }
    return null
}

internal suspend fun rewarpExtras(plays: RecapPlays, topArtists: List<RecapArtist>): RewarpExtras = withContext(Dispatchers.Default) {
    class AlbumAcc(val id: String, val title: String, val artist: String?, val cover: String?) {
        var plays = 0
        var ms = 0L
        var first = Long.MAX_VALUE
    }

    val albums = HashMap<String, AlbumAcc>()
    val monthMs = Array(12) { HashMap<String, Long>() }
    val artistNames = HashMap<String, Pair<String, String?>>()
    // each song's plays, and which songs each artist and album had, for picking every page's own song
    val songPlays = HashMap<String, Int>()
    val songsByArtist = HashMap<String, MutableSet<String>>()
    val songsByAlbum = HashMap<String, MutableSet<String>>()
    for (e in plays.events) {
        val song = plays.songs[e.songId] ?: continue
        val ms = e.playTime.coerceAtLeast(0L)
        songPlays[e.songId] = (songPlays[e.songId] ?: 0) + 1
        val albumId = song.album?.id ?: song.song.albumId
        val albumTitle = song.album?.title ?: song.song.albumName
        if (albumId != null && !albumTitle.isNullOrBlank()) {
            val acc = albums.getOrPut(albumId) {
                AlbumAcc(albumId, albumTitle, song.artists.firstOrNull()?.name, song.album?.thumbnailUrl ?: song.song.thumbnailUrl)
            }
            acc.plays++
            acc.ms += ms
            if (e.timestamp < acc.first) acc.first = e.timestamp
            songsByAlbum.getOrPut(albumId) { HashSet() } += e.songId
        }
        val month = storedMillisToDateTime(e.timestamp).monthValue - 1
        song.artists.distinctBy { it.name.trim().lowercase() }.forEach { artist ->
            val key = artist.name.trim().lowercase()
            if (key.isEmpty()) return@forEach
            monthMs[month][key] = (monthMs[month][key] ?: 0L) + ms
            if (key !in artistNames) artistNames[key] = artist.name.trim() to artist.thumbnailUrl
            songsByArtist.getOrPut(key) { HashSet() } += e.songId
        }
    }
    fun mostPlayed(ids: Set<String>?): List<String> =
        ids.orEmpty().sortedByDescending { songPlays[it] ?: 0 }.take(SongChoices)

    val ranked = albums.values.sortedWith(compareByDescending<AlbumAcc> { it.plays }.thenByDescending { it.ms })
    val top = ranked.firstOrNull()?.takeIf { it.plays >= 3 && !it.cover.isNullOrBlank() }
    fun album(acc: AlbumAcc) = RewarpAlbum(acc.title, acc.artist, acc.cover.orEmpty(), acc.plays, storedMillisToDateTime(acc.first).toLocalDate())
    val topAlbum = top?.let(::album)
    // the share card's row of four
    val topAlbums = ranked.filter { !it.cover.isNullOrBlank() }.take(4).map(::album)
    val albumCovers = ranked.mapNotNull { it.cover?.takeIf(String::isNotBlank) }.distinct().take(12)

    // each month's favourite, then the longest stretch one artist kept it (the later one on a tie)
    val leaders = Array(12) { m -> monthMs[m].maxByOrNull { it.value }?.takeIf { it.value >= StreakMonthMinMs }?.key }
    var bestKey: String? = null
    var bestStart = 0
    var bestLength = 0
    var m = 0
    while (m < 12) {
        val key = leaders[m]
        if (key == null) {
            m++
            continue
        }
        var end = m
        while (end + 1 < 12 && leaders[end + 1] == key) end++
        val length = end - m + 1
        if (length >= 2 && length >= bestLength) {
            bestKey = key
            bestStart = m
            bestLength = length
        }
        m = end + 1
    }
    val streak = bestKey?.let { key ->
        val (name, thumb) = artistNames[key] ?: (key to null)
        val merged = topArtists.firstOrNull { it.name.trim().lowercase() == key }
        RewarpStreak(merged?.name ?: name, merged?.thumbnailUrl ?: thumb, bestStart + 1, bestStart + bestLength)
    }

    RewarpExtras(
        topAlbum = topAlbum,
        topAlbums = topAlbums,
        albumCovers = albumCovers,
        streak = streak,
        artistSongs = mostPlayed(songsByArtist[topArtists.firstOrNull()?.name?.trim()?.lowercase()]),
        streakSongs = mostPlayed(songsByArtist[bestKey]),
        albumSongs = mostPlayed(songsByAlbum[top?.id]),
    )
}

// the year's genres and the covers of songs from the favourite one, null when nobody could be named
internal suspend fun rewarpGenres(context: Context, stats: ListeningStats): RewarpGenres? {
    val shares = runCatching { RecapGenres.shares(context, stats.topArtists) }.getOrNull()
    if (shares.isNullOrEmpty()) return null
    val known = runCatching { ArtistGenres.load(context) }.getOrDefault(emptyMap())
    val top = shares.first().name
    val ofGenre = stats.topSongs.filter { known[ArtistGenres.keyOf(it.artistName.substringBefore(", "))] == top }
    val covers = (ofGenre.mapNotNull { it.thumbnailUrl } + stats.topSongs.mapNotNull { it.thumbnailUrl })
        .filter { it.isNotBlank() }
        .distinct()
        .take(8)
    return RewarpGenres(shares, covers, ofGenre.map { it.id })
}

@Immutable
internal data class RewarpBundle(
    val stats: ListeningStats,
    val extras: RewarpExtras,
    val genres: RewarpGenres?,
) {
    val year: Int get() = stats.range.year
    val heroArtist: RecapArtist? get() = stats.topArtists.firstOrNull()
    val heroSong: RecapSong? get() = stats.topSongs.firstOrNull()
    val totalMinutes: Long get() = (stats.totalMs / 60_000L).coerceAtLeast(1L)

    // the covers that stream behind the year rows and fill the song decks
    val songCovers: List<String> = stats.topSongs.mapNotNull { it.thumbnailUrl }.filter { it.isNotBlank() }.distinct()
    val yearCovers: List<String> = (songCovers + stats.topArtists.mapNotNull { it.thumbnailUrl })
        .filter { it.isNotBlank() }
        .distinct()
        .take(10)

    // the album cascade, padded with song covers when the year had few albums
    val cascadeCovers: List<String> = (extras.albumCovers + songCovers).distinct().take(12)

    // the artists that float up past "again and again", the winner kept for its own reveal
    val bubbleArtists: List<String> = (stats.topArtists.drop(1).mapNotNull { it.thumbnailUrl } + songCovers)
        .filter { it.isNotBlank() }
        .distinct()
        .take(13)
        .ifEmpty { listOfNotNull(heroArtist?.thumbnailUrl) }

    val listArtists: List<RecapArtist> = stats.topArtists.take(5)

    // where the streak's artist sits in the top artists list, so its circle can grow out of that row
    val streakListIndex: Int = extras.streak?.let { streak ->
        listArtists.indexOfFirst { it.name.trim().lowercase() == streak.name.trim().lowercase() }
    } ?: -1

    // the biggest day as the concept writes it, "sep 12", or the busiest month when days weren't kept
    val biggestDayLabel: String
        get() {
            val day = stats.habits?.biggestDay
            if (day != null) return day.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())).lowercase(Locale.getDefault())
            val peak = stats.bucketMs.indices.maxByOrNull { stats.bucketMs[it] } ?: 0
            return Month.of(peak + 1).getDisplayName(TextStyle.SHORT, Locale.getDefault()).lowercase(Locale.getDefault())
        }

    val chapters: List<RewarpChapter> = buildList {
        add(RewarpChapter.INTRO)
        add(RewarpChapter.SMALL_PART)
        add(RewarpChapter.MINUTES)
        if (heroArtist != null) {
            add(RewarpChapter.ARTIST)
            if (stats.topArtists.size >= 2) add(RewarpChapter.ARTIST_LIST)
            if (extras.streak != null) add(RewarpChapter.STREAK)
        }
        if (heroSong != null) {
            add(RewarpChapter.SONGS)
            add(RewarpChapter.TOP_SONG)
        }
        if (extras.topAlbum != null) {
            add(RewarpChapter.ALBUM_INTRO)
            add(RewarpChapter.TOP_ALBUM)
        }
        if (genres != null) add(RewarpChapter.GENRE)
        add(RewarpChapter.OUTRO)
    }

    // what runs behind each highlight page; the story opens and closes on your top songs going by
    fun photoTrack(chapter: RewarpChapter): PhotoTrack? {
        fun track(urls: List<String?>, enterAt: Float, leaveAt: Float, hold: Float, loop: Boolean): PhotoTrack? {
            val clean = urls.filterNotNull().filter { it.isNotBlank() }.distinct()
            return if (clean.isEmpty()) null else PhotoTrack(clean, enterAt, leaveAt, hold, loop)
        }
        val topSongCovers = songCovers.take(6)
        return when (chapter) {
            RewarpChapter.INTRO -> track(topSongCovers, 0f, 4.9f, 1.6f, loop = true)
            RewarpChapter.MINUTES -> track(stats.topArtists.drop(1).take(5).map { it.thumbnailUrl } + songCovers.drop(1).take(3), 0f, chapter.durationSec, 2.4f, loop = true)
            RewarpChapter.ARTIST -> track(bubbleArtists.take(3) + heroArtist?.thumbnailUrl, 0f, chapter.durationSec, 1.6f, loop = false)
            RewarpChapter.STREAK -> track(listOf(extras.streak?.thumbnailUrl ?: heroArtist?.thumbnailUrl), 0.2f, chapter.durationSec, 10f, loop = false)
            RewarpChapter.TOP_SONG -> track(listOf(heroSong?.thumbnailUrl), 0.2f, chapter.durationSec, 10f, loop = false)
            RewarpChapter.TOP_ALBUM -> track(listOf(extras.topAlbum?.coverUrl), 0.3f, chapter.durationSec, 10f, loop = false)
            RewarpChapter.OUTRO -> track(topSongCovers, 0.2f, Float.POSITIVE_INFINITY, 1.8f, loop = true)
            else -> null
        }
    }

    fun photoUrls(): List<String> = chapters.flatMap { photoTrack(it)?.urls.orEmpty() }.distinct()

    private val soundtrack: Map<RewarpChapter, String> = pickSoundtrack()

    // the song under a page; the opening pages stay quiet
    fun snippetFor(chapter: RewarpChapter): String? = soundtrack[chapter]

    // every song the story plays, so where each one starts can be found before its page comes
    fun soundtrackSongs(): List<String> = soundtrack.values.distinct()

    // each highlight its own song where the year has enough: the top song keeps its reveal, every other page takes its best one that isn't playing elsewhere
    private fun pickSoundtrack(): Map<RewarpChapter, String> {
        val taken = HashSet<String>()
        fun pick(candidates: List<String?>): String? {
            val clean = candidates.filterNotNull().distinct()
            return (clean.firstOrNull { it !in taken } ?: clean.firstOrNull())?.also { taken += it }
        }
        val ranked = stats.topSongs.map { it.id }
        val topSong = pick(ranked.take(1))
        val artist = pick(extras.artistSongs + heroArtist?.topSong?.id)
        val album = pick(extras.albumSongs)
        // the same artist on top for months carries on with their song instead of switching mid-artist
        val streakIsHero = extras.streak?.name?.trim()?.lowercase() == heroArtist?.name?.trim()?.lowercase()
        val streak = if (streakIsHero) artist else pick(extras.streakSongs)
        val genre = pick(genres?.songIds.orEmpty())
        val outro = pick(ranked.drop(1) + ranked.take(1))
        return buildMap {
            // a page whose own song couldn't be found plays the top song, as every page used to
            fun play(song: String?, vararg chapters: RewarpChapter) {
                val id = song ?: topSong ?: return
                chapters.forEach { put(it, id) }
            }
            play(artist, RewarpChapter.ARTIST, RewarpChapter.ARTIST_LIST)
            play(streak ?: artist, RewarpChapter.STREAK)
            play(topSong, RewarpChapter.SONGS, RewarpChapter.TOP_SONG)
            play(album, RewarpChapter.ALBUM_INTRO, RewarpChapter.TOP_ALBUM)
            play(genre, RewarpChapter.GENRE)
            play(outro, RewarpChapter.OUTRO)
        }
    }

    // every picture the pages show, warmed before they're needed
    fun allPictureUrls(): List<String> =
        (yearCovers + bubbleArtists + listArtists.mapNotNull { it.thumbnailUrl } + songCovers.take(10) + cascadeCovers +
            listOfNotNull(extras.topAlbum?.coverUrl, extras.streak?.thumbnailUrl) + genres?.covers.orEmpty())
            .filter { it.isNotBlank() }
            .distinct()
}
