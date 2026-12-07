// PhoneLibraryRoutes.kt

package com.mochyy.mochymusic.link.phone

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.exoplayer.offline.Download
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mochyy.mochymusic.db.InternalDatabase
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.importer.LocalArtwork
import com.mochyy.mochymusic.importer.transfer.snapshotDatabase
import com.mochyy.mochymusic.link.LinkRequest
import com.mochyy.mochymusic.link.LinkResponse
import com.mochyy.mochymusic.link.LinkRows
import com.mochyy.mochymusic.playback.DownloadUtil
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.util.zip.GZIPOutputStream

// what a paired tv can ask the phone's library for: a copy of it, the song files it keeps, and the plays and likes made on the tv
internal class PhoneLibraryRoutes(
    private val context: Context,
    private val database: MusicDatabase,
    private val internalDatabase: InternalDatabase,
    private val downloadUtil: dagger.Lazy<DownloadUtil>,
) {
    // the whole library database, copied under its lock and squeezed on the way out
    fun snapshot(): LinkResponse {
        val work = File(context.cacheDir, "link_snapshot_${System.nanoTime()}.db")
        try {
            val live = database.openHelper.writableDatabase
            snapshotDatabase(File(requireNotNull(live.path)), work, begin = live::beginTransaction, end = live::endTransaction)
            // sign-in state and the phone's own searches stay on the phone
            SQLiteDatabase.openDatabase(work.path, null, SQLiteDatabase.OPEN_READWRITE).use { copy ->
                runCatching { copy.execSQL("DELETE FROM search_history") }
                runCatching { copy.execSQL("VACUUM") }
            }
        } catch (t: Throwable) {
            work.delete()
            throw t
        }
        return LinkResponse.stream(SnapshotType) { out ->
            try {
                GZIPOutputStream(out, 64 * 1024).use { zip -> work.inputStream().use { it.copyTo(zip, 64 * 1024) } }
            } finally {
                work.delete()
            }
        }
    }

    // every song the phone can play without the internet: its finished downloads and its own song files
    fun files(): JSONArray {
        val out = JSONArray()
        val downloads = downloadUtil.get()
        val cache = downloads.downloadCache
        val formats = mimeTypes()
        downloads.downloads.value.values
            .filter { it.state == Download.STATE_COMPLETED }
            .forEach { download ->
                val id = download.request.id
                val length = ContentMetadata.getContentLength(cache.getContentMetadata(id))
                if (length <= 0 || !cache.isCached(id, 0, length)) return@forEach
                out.put(JSONObject().put("id", id).put("bytes", length).put("mime", formats[id] ?: "audio/mp4").put("local", false))
            }
        localFiles().forEach { (id, uri) ->
            val length = lengthOf(uri) ?: return@forEach
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "audio/mpeg"
            out.put(JSONObject().put("id", id).put("bytes", length).put("mime", mime).put("local", true))
        }
        return out
    }

    // one song's bytes, in whatever range the tv's player asks for
    fun file(request: LinkRequest, songId: String): LinkResponse {
        localFile(songId)?.let { uri ->
            val length = lengthOf(uri) ?: return LinkResponse.status(404)
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "audio/mpeg"
            return LinkResponse.ranged(request, length, mime) { start, count, out -> copyLocal(uri, start, count, out) }
        }
        val cache = downloadUtil.get().downloadCache
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(songId))
        if (length <= 0 || !cache.isCached(songId, 0, length)) return LinkResponse.status(404)
        val mime = mimeTypeOf(songId) ?: "audio/mp4"
        return LinkResponse.ranged(request, length, mime) { start, count, out ->
            // no upstream: only what's already downloaded is read, nothing goes to youtube from here
            val source = CacheDataSource(cache, null)
            try {
                source.open(DataSpec.Builder().setUri(Uri.parse(songId)).setKey(songId).setPosition(start).setLength(count).build())
                val buffer = ByteArray(64 * 1024)
                var left = count
                while (left > 0) {
                    val read = source.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    left -= read
                }
            } finally {
                source.close()
            }
        }
    }

    // a song's cover for a computer showing this phone's own files: the picture saved when it was imported, else the one inside the file
    fun cover(songId: String): LinkResponse {
        val (thumbnail, localUri) = database.openHelper.readableDatabase
            .query("SELECT thumbnailUrl, localUri FROM song WHERE id = ?", arrayOf<Any?>(songId))
            .use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) to cursor.getString(1) else return LinkResponse.status(404) }
        val saved = thumbnail?.let(Uri::parse)?.takeIf { it.scheme == "file" }?.lastPathSegment?.let { LocalArtwork.fileFor(context, it) }
        val bytes = saved?.let { runCatching { it.readBytes() }.getOrNull() }
            ?: localUri?.let { embeddedPicture(Uri.parse(it)) }
            ?: return LinkResponse.status(404)
        return LinkResponse.bytes(bytes, if (bytes.size > 4 && bytes[1] == 'P'.code.toByte()) "image/png" else "image/jpeg")
    }

    private fun embeddedPicture(uri: Uri): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    // plays, likes and library adds made on the tv or a computer, folded into this phone's library so they count here too
    fun applyChanges(changes: JSONObject, fromDevice: String) {
        val db = database.openHelper.writableDatabase
        db.beginTransaction()
        try {
            // the songs the tv talks about, so a play of something new to this phone has a row to point at
            val rows = changes.optJSONObject("rows") ?: JSONObject()
            for (table in ParentTables) LinkRows.write(db, table, rows.optJSONArray(table), SQLiteDatabase.CONFLICT_IGNORE)
            val plays = unheard(db, changes.optJSONArray("plays") ?: JSONArray())
            LinkRows.write(db, "event", plays, SQLiteDatabase.CONFLICT_IGNORE, skip = setOf("id"))
            for (i in 0 until plays.length()) {
                val play = plays.optJSONObject(i) ?: continue
                db.execSQL("UPDATE song SET totalPlayTime = totalPlayTime + ? WHERE id = ?", arrayOf<Any?>(play.optLong("playTime"), play.optString("songId")))
            }
            val now = System.currentTimeMillis()
            changes.optJSONArray("liked").forEachId { db.execSQL("UPDATE song SET liked = 1, likedDate = ? WHERE id = ? AND liked = 0", arrayOf<Any?>(now, it)) }
            changes.optJSONArray("unliked").forEachId { db.execSQL("UPDATE song SET liked = 0, likedDate = NULL WHERE id = ?", arrayOf<Any?>(it)) }
            changes.optJSONArray("added").forEachId { db.execSQL("UPDATE song SET inLibrary = ? WHERE id = ? AND inLibrary IS NULL", arrayOf<Any?>(now, it)) }
            changes.optJSONArray("removed").forEachId { db.execSQL("UPDATE song SET inLibrary = NULL WHERE id = ?", arrayOf<Any?>(it)) }
            changes.optJSONArray("playlists")?.let { mirrorPlaylists(db, it, fromDevice) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        // written past room, so its screens are told by hand
        internalDatabase.invalidationTracker.refreshVersionsAsync()
    }

    // a computer's play can come over the wi-fi and through the cloud both, so one already here at the same moment isn't counted twice
    private fun unheard(db: SupportSQLiteDatabase, plays: JSONArray): JSONArray {
        val out = JSONArray()
        for (i in 0 until plays.length()) {
            val play = plays.optJSONObject(i) ?: continue
            val known = db.query("SELECT 1 FROM event WHERE songId = ? AND timestamp = ? LIMIT 1", arrayOf<Any?>(play.optString("songId"), play.optLong("timestamp"))).use { it.moveToFirst() }
            if (!known) out.put(play)
        }
        return out
    }

    // a short sum of what a tv shows from this library: likes, library songs, saved albums and artists, playlists and their order; plays leave it alone
    fun mark(): String {
        val db = database.openHelper.readableDatabase
        var sum = 1_125_899_906_842_597L
        fun add(sql: String) {
            db.query(sql).use { cursor ->
                while (cursor.moveToNext()) {
                    for (i in 0 until cursor.columnCount) sum = 31 * sum + (cursor.getString(i)?.hashCode() ?: 0)
                }
            }
        }
        add("SELECT id, likedDate FROM song WHERE liked = 1 ORDER BY id")
        add("SELECT id FROM song WHERE inLibrary IS NOT NULL ORDER BY id")
        add("SELECT id FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY id")
        add("SELECT id FROM artist WHERE bookmarkedAt IS NOT NULL ORDER BY id")
        add("SELECT id, name, bookmarkedAt FROM playlist ORDER BY id")
        add("SELECT playlistId, songId, position FROM playlist_song_map ORDER BY playlistId, position")
        return java.lang.Long.toHexString(sum)
    }

    private fun mimeTypes(): Map<String, String> =
        database.openHelper.readableDatabase.query("SELECT id, mimeType FROM format").use { cursor ->
            buildMap { while (cursor.moveToNext()) cursor.getString(1)?.let { put(cursor.getString(0), it) } }
        }

    // single-row lookups avoid full-table scans on every ranged byte request from a paired tv
    private fun mimeTypeOf(songId: String): String? =
        database.openHelper.readableDatabase
            .query("SELECT mimeType FROM format WHERE id = ? LIMIT 1", arrayOf<Any?>(songId))
            .use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    private fun localFile(songId: String): Uri? =
        database.openHelper.readableDatabase
            .query("SELECT localUri FROM song WHERE id = ? AND localUri IS NOT NULL LIMIT 1", arrayOf<Any?>(songId))
            .use { cursor -> if (cursor.moveToFirst()) cursor.getString(0)?.let(Uri::parse) else null }

    private fun localFiles(): Map<String, Uri> =
        database.openHelper.readableDatabase.query("SELECT id, localUri FROM song WHERE localUri IS NOT NULL").use { cursor ->
            buildMap { while (cursor.moveToNext()) put(cursor.getString(0), Uri.parse(cursor.getString(1))) }
        }

    private fun lengthOf(uri: Uri): Long? = runCatching {
        if (uri.scheme == "file" || uri.scheme == null) return File(requireNotNull(uri.path)).length().takeIf { it > 0 }
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.takeIf { length -> length > 0 } }
    }.getOrNull()

    private fun copyLocal(uri: Uri, start: Long, count: Long, out: OutputStream) {
        val descriptor = if (uri.scheme == "file" || uri.scheme == null) null else context.contentResolver.openFileDescriptor(uri, "r")
        try {
            val input = descriptor?.let { FileInputStream(it.fileDescriptor) } ?: FileInputStream(File(requireNotNull(uri.path)))
            input.use { stream ->
                stream.channel.position(start)
                val buffer = ByteArray(64 * 1024)
                var left = count
                while (left > 0) {
                    val read = stream.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    left -= read
                }
            }
        } finally {
            descriptor?.close()
        }
    }

    // a computer's own playlists, kept here under ids of its own so they follow its renames and deletes; it always sends the whole list
    private fun mirrorPlaylists(db: SupportSQLiteDatabase, lists: JSONArray, fromDevice: String) {
        val prefix = "pc:$fromDevice:"
        val now = System.currentTimeMillis()
        val keep = HashSet<String>()
        for (i in 0 until lists.length()) {
            val list = lists.optJSONObject(i) ?: continue
            val source = list.optString("id").takeIf { it.isNotBlank() } ?: continue
            val id = prefix + source
            keep += id
            val name = list.optString("name").ifBlank { "Playlist" }
            val created = list.optLong("createdAt", now)
            db.execSQL(
                "INSERT OR IGNORE INTO playlist (id, name, createdAt, lastUpdateTime, isEditable, bookmarkedAt, isLocal) VALUES (?, ?, ?, ?, 1, ?, 1)",
                arrayOf<Any?>(id, name, created, now, created),
            )
            db.execSQL("UPDATE playlist SET name = ?, lastUpdateTime = ? WHERE id = ?", arrayOf<Any?>(name, now, id))
            db.execSQL("DELETE FROM playlist_song_map WHERE playlistId = ?", arrayOf<Any?>(id))
            val songs = list.optJSONArray("songIds") ?: JSONArray()
            for (j in 0 until songs.length()) {
                val songId = songs.optString(j).takeIf { it.isNotBlank() } ?: continue
                // only songs this phone has a row for, so the map never points at nothing
                db.execSQL(
                    "INSERT INTO playlist_song_map (playlistId, songId, position) SELECT ?, ?, ? WHERE EXISTS (SELECT 1 FROM song WHERE id = ?)",
                    arrayOf<Any?>(id, songId, j, songId),
                )
            }
        }
        val gone = ArrayList<String>()
        db.query("SELECT id FROM playlist WHERE id LIKE ?", arrayOf<Any?>("$prefix%")).use { rows ->
            while (rows.moveToNext()) rows.getString(0).takeIf { it.startsWith(prefix) && it !in keep }?.let(gone::add)
        }
        for (id in gone) {
            db.execSQL("DELETE FROM playlist_song_map WHERE playlistId = ?", arrayOf<Any?>(id))
            db.execSQL("DELETE FROM playlist WHERE id = ?", arrayOf<Any?>(id))
        }
    }

    private inline fun JSONArray?.forEachId(action: (String) -> Unit) {
        this ?: return
        for (i in 0 until length()) optString(i).takeIf { it.isNotBlank() }?.let(action)
    }

    companion object {
        const val SnapshotType = "application/x-mochy-library+gzip"

        // parents before the maps that point at them, so nothing is turned away by a foreign key
        val ParentTables = listOf("song", "artist", "album", "song_artist_map", "song_album_map", "album_artist_map")
    }
}
