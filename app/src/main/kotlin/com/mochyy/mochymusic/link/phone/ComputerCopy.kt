// ComputerCopy.kt

package com.mochyy.mochymusic.link.phone

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.importer.importLocalAudio
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.utils.LanHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

// copies a song file from a paired computer onto this phone as a real file in Music/Mochy, then adds it to the library like any song file here
object ComputerCopy {
    // a few megabytes at a time, so a long flac carries on from the same byte when the wi-fi blinks instead of starting over
    private const val PieceBytes = 8L * 1024 * 1024
    private const val Tries = 6
    private const val Folder = "Mochy"

    // copies outlive the sheet that started them, a long flac takes a while
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = ConcurrentHashMap.newKeySet<String>()

    // starts copying a song and says how it went; a second tap while it's on its way does nothing
    fun start(context: Context, database: MusicDatabase, song: ComputerFiles.ComputerSong) {
        val app = context.applicationContext
        val title = song.song.title
        if (!running.add(song.song.id)) return
        TopToaster.show(app.getString(R.string.computer_copying, title), thumbnail = song.song.thumbnailUrl, iconRes = R.drawable.download)
        scope.launch {
            try {
                if (copy(app, database, song)) {
                    TopToaster.show(app.getString(R.string.computer_copied, title), thumbnail = song.song.thumbnailUrl, iconRes = R.drawable.download)
                } else {
                    TopToaster.error(app.getString(R.string.computer_copy_failed, title))
                }
            } finally {
                running.remove(song.song.id)
            }
        }
    }

    // true once the file is on this phone and in the library
    suspend fun copy(context: Context, database: MusicDatabase, song: ComputerFiles.ComputerSong): Boolean {
        val uri = withContext(Dispatchers.IO) {
            val target = Target.open(context, fileName(song), song.mime.ifBlank { "audio/mpeg" }) ?: return@withContext null
            val pulled = runCatching { target.output.use { pull(song.song.id, it) } }
                .onFailure { Timber.tag("Link").w(it, "copy from the computer failed") }
                .getOrDefault(false)
            if (pulled) target.finish(context) else null.also { target.discard(context) }
        } ?: return false
        return runCatching { importLocalAudio(context, database, uri) }.isSuccess
    }

    // the whole file in ranged pieces, each with a freshly signed link; a piece that won't come is tried again a few times before giving up
    private fun pull(songId: String, out: OutputStream): Boolean {
        var at = 0L
        var total: Long? = null
        var misses = 0
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val url = ComputerFiles.streamUrl(songId) ?: return false
            val before = at
            runCatching {
                LanHttpClient.execute("GET", url, mapOf("Range" to "bytes=$at-${at + PieceBytes - 1}"), readTimeoutMs = 60_000).use { response ->
                    if (response.code == 403 || response.code == 404) return false
                    // asked past the end of a file whose size never came, so it's all here
                    if (response.code == 416 && at > 0) total = at
                    if (!response.isSuccessful) return@use
                    if (total == null) total = response.header("content-range")?.substringAfterLast('/')?.toLongOrNull() ?: response.body.contentLength.takeIf { it >= 0 }
                    // a server that ignored the range sent the file from its start, so what's already here is skipped
                    var skip = if (response.code == 200) at else 0L
                    val input = response.body.byteStream()
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        val dropped = minOf(skip, read.toLong()).toInt()
                        skip -= dropped
                        out.write(buffer, dropped, read - dropped)
                        at += read - dropped
                    }
                }
            }
            if (total?.let { at >= it } == true) return true
            misses = if (at > before) 0 else misses + 1
            if (misses > Tries) return false
            if (misses > 0) Thread.sleep(500L * misses)
        }
    }

    // the computer's own file name when it said one, otherwise the artist and title with an ending for the format
    private fun fileName(song: ComputerFiles.ComputerSong): String {
        val given = song.fileName?.replace(Regex("[\\\\/:*?\"<>|]"), "_")?.takeIf { it.isNotBlank() }
        if (given != null) return given
        val artist = song.song.artists.firstOrNull()?.name
        val stem = listOfNotNull(artist, song.song.title).joinToString(" - ").replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return "$stem.${extensionFor(song.mime)}"
    }

    private fun extensionFor(mime: String) = when (mime.substringBefore(';').trim()) {
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/ogg" -> "ogg"
        "audio/opus" -> "opus"
        "audio/wav", "audio/x-wav" -> "wav"
        "audio/webm" -> "webm"
        else -> "m4a"
    }

    // where the copy is written: a pending entry in Music/Mochy from android 10, which needs no permission, or mochy's own music folder before that
    private class Target(val output: OutputStream, private val entry: Uri?, private val file: File?) {
        fun finish(context: Context): Uri? {
            val entry = entry
            if (entry != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                runCatching { context.contentResolver.update(entry, done, null, null) }
                return entry
            }
            return file?.let(Uri::fromFile)
        }

        fun discard(context: Context) {
            runCatching { output.close() }
            entry?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            file?.delete()
        }

        companion object {
            fun open(context: Context, name: String, mime: String): Target? = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$Folder")
                        // hidden from other apps until the copy is whole
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val entry = context.contentResolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return null
                    val output = context.contentResolver.openOutputStream(entry) ?: return null.also { context.contentResolver.delete(entry, null, null) }
                    Target(output, entry, null)
                } else {
                    val folder = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, Folder).apply { mkdirs() }
                    var file = File(folder, name)
                    var n = 2
                    while (file.exists()) file = File(folder, "${name.substringBeforeLast('.')} ($n).${name.substringAfterLast('.', "m4a")}").also { n++ }
                    Target(file.outputStream(), null, file)
                }
            }.getOrNull()
        }
    }
}
