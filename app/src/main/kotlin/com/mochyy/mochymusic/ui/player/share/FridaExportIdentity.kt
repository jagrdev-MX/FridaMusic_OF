package com.mochyy.mochymusic.ui.player.share

import android.os.Environment
import java.io.File

/** Names and gallery locations shared by recap, Chirp and song exports. */
internal object FridaExportIdentity {
    fun file(dir: File, kind: String, label: String, extension: String): File {
        val safeKind = safe(kind, "Share")
        val safeLabel = safe(label, "Export")
        val safeExtension = extension.lowercase().takeIf { it in setOf("png", "jpg", "jpeg", "mp4") }
            ?: error("Unsupported export extension")
        return File(dir, "FridaMusic-$safeKind-$safeLabel-${System.currentTimeMillis()}-${System.nanoTime()}.$safeExtension")
    }

    fun galleryPath(video: Boolean): String =
        (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/FridaMusic"

    private fun safe(value: String, fallback: String): String = value.trim()
        .replace(Regex("[^\\p{L}\\p{N}]+"), "-")
        .trim('-')
        .take(64)
        .trim('-')
        .ifEmpty { fallback }
}
