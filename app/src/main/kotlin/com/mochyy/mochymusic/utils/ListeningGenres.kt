// genre family mapping stays local; artist genre lookups delegate only to installed metadata packs

package com.mochyy.mochymusic.utils

import com.mochyy.mochymusic.backend.ExtendedMetadataBackend
import kotlinx.coroutines.runBlocking
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object ListeningGenres {
    private val artistGenres = ConcurrentHashMap<String, String>()

    /** asks installed metadata packs for an artist's primary genre; returns null with zero network traffic when none is installed */
    suspend fun artistGenre(artistName: String): String? {
        val name = artistName.trim()
        val key = name.lowercase(Locale.ROOT)
        if (key.isEmpty()) return null
        artistGenres[key]?.let { return it.ifEmpty { null } }
        val genre = ExtendedMetadataBackend.artistGenre(name)
        if (!genre.isNullOrBlank()) artistGenres[key] = genre
        return genre
    }

    /** blocking bridge for callers on io dispatchers */
    fun itunesGenre(artistName: String): String? = runBlocking { artistGenre(artistName) }

    fun <T> match(genre: String, catalogGenres: List<T>, title: (T) -> String): T? {
        val family = familyOf(genre) ?: return null
        return catalogGenres.firstOrNull { family.matchesExactly(title(it)) }
            ?: catalogGenres.firstOrNull { family.matches(title(it)) }
    }

    fun genreScore(titles: List<String>): Int = titles.count(::isGenre)

    fun isGenre(title: String): Boolean = GenreFamily.entries.any { it.matches(title) }

    private fun familyOf(genre: String): GenreFamily? {
        val lower = genre.lowercase(Locale.ROOT)
        return GenreFamily.entries.firstOrNull { family -> family.source.any { lower.contains(it) } }
    }
}

private enum class GenreFamily(val source: List<String>, val catalog: List<String>) {
    KPop(listOf("k-pop"), listOf("k-pop", "kpop")),
    JPop(listOf("j-pop", "anime"), listOf("j-pop", "jpop")),
    Mandopop(listOf("mandopop", "cantopop", "c-pop", "chinese"), listOf("mandopop", "cantopop")),
    HipHop(listOf("hip-hop", "hip hop", "rap"), listOf("hip-hop", "hip hop", "hiphop", "rap")),
    RnB(listOf("r&b", "soul", "funk"), listOf("r&b", "soul")),
    Electronic(
        listOf("electronic", "dance", "house", "techno", "trance", "edm", "dubstep"),
        listOf("dance", "electr", "elektr", "dansa", "électr", "eletr"),
    ),
    Metal(listOf("metal"), listOf("metal")),
    Latin(listOf("latin", "reggaeton", "salsa", "bachata"), listOf("latin")),
    Alternative(listOf("alternative", "indie"), listOf("indie", "altern")),
    Rock(listOf("rock", "punk", "grunge"), listOf("rock")),
    Jazz(listOf("jazz"), listOf("jazz")),
    Classical(listOf("classical", "opera"), listOf("classical", "klasik", "clásic", "classiq", "klassik", "clássic", "classic")),
    Country(listOf("country", "americana"), listOf("country")),
    Reggae(listOf("reggae", "dancehall", "caribbean"), listOf("reggae")),
    Blues(listOf("blues"), listOf("blues")),
    Folk(listOf("folk", "singer/songwriter", "acoustic"), listOf("folk", "akustik", "acoustic", "acústic")),
    Christian(listOf("christian", "gospel"), listOf("christian", "gospel", "kristen", "rohani", "cristian", "chrétien")),
    Soundtrack(listOf("soundtrack"), listOf("soundtrack", "musical")),
    African(listOf("afro", "african", "amapiano"), listOf("afric", "afrika", "afro")),
    Arabic(listOf("arabic"), listOf("arab")),
    Indian(listOf("bollywood", "indian", "hindi", "punjabi", "tamil"), listOf("india")),
    Brazilian(listOf("brazil", "mpb", "sertanejo", "samba", "bossa"), listOf("brazil", "brasil")),
    Dangdut(listOf("dangdut"), listOf("dangdut")),
    Pop(listOf("pop"), listOf("pop"));

    fun matches(title: String): Boolean {
        val t = title.lowercase(Locale.ROOT)
        return catalog.any { t.contains(it) }
    }

    fun matchesExactly(title: String): Boolean {
        val t = title.trim().lowercase(Locale.ROOT)
        return catalog.any { t == it }
    }
}
