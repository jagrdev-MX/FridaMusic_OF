package com.mochyy.mochymusic.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.transfer.TransferExporter
import com.mochyy.mochymusic.importer.transfer.TransferImporter
import com.mochyy.mochymusic.importer.transfer.TransferManifest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipFile
import java.util.zip.ZipException
import javax.inject.Inject
import javax.inject.Singleton

/** Manual document-picker backups; no cloud account or Google services are involved. */
@Singleton
class SafBackup @Inject constructor(
    @ApplicationContext private val context: Context,
    private val exporter: TransferExporter,
    private val importer: TransferImporter,
) {
    private var preparedExport: File? = null
    private var preparedImport: File? = null

    init {
        // Only our abandoned scratch files from a previous process, never selected documents.
        context.cacheDir.listFiles().orEmpty().filter {
            it.isFile && (it.name.startsWith("fridamusic-saf-") || it.name.startsWith("fridamusic-saf-import-")) && it.name.endsWith(".zip")
        }.forEach { it.delete() }
    }

    suspend fun prepareExport(onProgress: (Float) -> Unit): String = withContext(Dispatchers.IO) {
        discardExport()
        val file = File.createTempFile("fridamusic-saf-", ".zip", context.cacheDir)
        try {
            exporter.exportBackup(file, onProgress).getOrThrow()
            if (file.length() == 0L) throw IOException(context.getString(R.string.saf_backup_invalid))
            preparedExport = file
            BackupNames.newName(BackupNames.thisDevice(android.os.Build.MODEL),
                java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")))
        } catch (error: Throwable) {
            file.delete()
            throw error
        }
    }

    suspend fun save(uri: Uri, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val source = preparedExport ?: throw IOException(context.getString(R.string.saf_backup_invalid))
        try {
            val size = source.length()
            val output = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                ?: context.contentResolver.openOutputStream(uri, "w")
                ?: throw IOException(context.getString(R.string.saf_backup_unavailable))
            output.use { target ->
                source.inputStream().buffered().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        target.write(buffer, 0, count)
                        copied += count
                        onProgress(copied.toFloat() / size)
                    }
                    target.flush()
                    if (copied != size) throw IOException(context.getString(R.string.saf_backup_invalid))
                }
            }
        } catch (error: Throwable) {
            // ACTION_CREATE_DOCUMENT made a new document, so remove only this incomplete one.
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            throw error
        } finally {
            discardExport()
        }
    }

    suspend fun inspect(uri: Uri, onProgress: (Float?) -> Unit): TransferManifest = withContext(Dispatchers.IO) {
        discardImport()
        val file = File.createTempFile("fridamusic-saf-import-", ".zip", context.cacheDir)
        try {
            val reportedSize = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
                }
            }.getOrNull()?.takeIf { it > 0 }
            if (reportedSize != null && reportedSize > MaxArchiveBytes) throw IOException(context.getString(R.string.saf_backup_too_large))
            val source = context.contentResolver.openInputStream(uri)
                ?: throw IOException(context.getString(R.string.saf_backup_unavailable))
            source.use { input ->
                file.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        copied += count
                        if (copied > MaxArchiveBytes || context.cacheDir.usableSpace < count + SpareBytes) {
                            throw IOException(context.getString(R.string.saf_backup_too_large))
                        }
                        output.write(buffer, 0, count)
                        onProgress(reportedSize?.let { (copied.toFloat() / it).coerceIn(0f, 0.95f) })
                    }
                }
            }
            if (file.length() == 0L) throw IOException(context.getString(R.string.saf_backup_invalid))
            val manifest = importer.peek(Uri.fromFile(file)).getOrThrow()
            onProgress(null)
            try {
                validateZip(file, manifest)
            } catch (error: ZipException) {
                throw IOException(context.getString(R.string.saf_backup_invalid), error)
            }
            preparedImport = file
            manifest
        } catch (error: Throwable) {
            file.delete()
            throw error
        }
    }

    suspend fun restore(onProgress: (Float) -> Unit): TransferManifest = withContext(Dispatchers.IO) {
        val source = preparedImport ?: throw IOException(context.getString(R.string.saf_backup_invalid))
        try {
            importer.stage(Uri.fromFile(source), onProgress).getOrThrow()
        } finally {
            discardImport()
        }
    }

    fun discardExport() { preparedExport?.delete(); preparedExport = null }
    fun discardImport() { preparedImport?.delete(); preparedImport = null }

    private fun validateZip(file: File, manifest: TransferManifest) {
        if (manifest.bytes < 0 || manifest.bytes > MaxArchiveBytes) throw IOException(context.getString(R.string.saf_backup_invalid))
        ZipFile(file).use { archive ->
            val entries = archive.entries()
            val names = HashSet<String>()
            var total = 0L
            var count = 0
            var libraryFound = false
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name
                count++
                if (count > MaxEntries || !names.add(name) || name.startsWith('/') || name.contains('\\') ||
                    name.split('/').any { it == ".." || it == "." } || name.contains('\u0000')) {
                    throw IOException(context.getString(R.string.saf_backup_invalid))
                }
                if (name == "database/library.db") libraryFound = true
                if (entry.isDirectory) continue
                val crc = CRC32()
                archive.getInputStream(entry).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > manifest.bytes + MaxExtraBytes) throw IOException(context.getString(R.string.saf_backup_too_large))
                        crc.update(buffer, 0, read)
                    }
                }
                if (entry.crc != crc.value) throw IOException(context.getString(R.string.saf_backup_invalid))
            }
            if (!libraryFound) throw IOException(context.getString(R.string.saf_backup_invalid))
        }
    }

    private companion object {
        const val MaxArchiveBytes = 512L * 1024 * 1024
        const val MaxExtraBytes = 512L * 1024 * 1024
        const val SpareBytes = 16L * 1024 * 1024
        const val MaxEntries = 10_000
    }
}
