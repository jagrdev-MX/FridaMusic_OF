package com.jagr.fridamusic.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

/** Creates one app-owned export in Download/FridaMusic without storage-wide permissions. */
object PublicDownloads {
    private val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/FridaMusic/"

    suspend fun <T> save(
        context: Context,
        originalName: String,
        mimeType: String,
        write: suspend (Uri) -> Result<T>,
    ): Result<T> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext Result.failure(IOException("Use the system file picker on this Android version."))
        }
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        var created: Uri? = null
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, availableName(context, originalName))
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val target = resolver.insert(collection, values) ?: throw IOException("Couldn't create the export in Downloads.")
            created = target
            val result = write(target)
            if (result.isFailure) return@withContext result
            val visible = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            if (resolver.update(target, visible, null, null) != 1) throw IOException("Couldn't finish the export in Downloads.")
            val finished = result
            created = null
            finished
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            created?.let { runCatching { resolver.delete(it, null, null) } }
        }
    }

    private fun availableName(context: Context, original: String): String {
        val taken = HashSet<String>()
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf(relativePath),
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) cursor.getString(0)?.lowercase(Locale.ROOT)?.let(taken::add)
        }
        if (original.lowercase(Locale.ROOT) !in taken) return original
        val dot = original.lastIndexOf('.')
        val stem = if (dot > 0) original.substring(0, dot) else original
        val extension = if (dot > 0) original.substring(dot) else ""
        for (number in 2..9999) {
            val candidate = "$stem ($number)$extension"
            if (candidate.lowercase(Locale.ROOT) !in taken) return candidate
        }
        throw IOException("Too many exports with this name in Downloads.")
    }
}
