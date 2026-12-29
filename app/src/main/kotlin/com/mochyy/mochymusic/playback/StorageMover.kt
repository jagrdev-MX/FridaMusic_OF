// StorageMover.kt

package com.mochyy.mochymusic.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.transfer.TransferRestore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

// how a move is going, for the storage page and the place sheet
sealed interface MoveStep {
    data object Idle : MoveStep
    data class Working(val kind: StoredKind, val progress: Float) : MoveStep
    data class Failed(val kind: StoredKind, val message: String) : MoveStep
}

// moves downloads (copied, every song kept) or the song cache (started fresh) to another drive, then restarts so the player opens the new folder
@Singleton
class StorageMover @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadUtil: DownloadUtil,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _step = MutableStateFlow<MoveStep>(MoveStep.Idle)
    val step: StateFlow<MoveStep> = _step.asStateFlow()

    // what moving [kind] there would need, so the sheet can say it won't fit before anyone taps
    fun bytesToMove(kind: StoredKind): Long =
        if (kind == StoredKind.Downloads) sizeOf(StoragePlaces.dir(context, kind)) else 0L

    fun move(kind: StoredKind, to: StoragePlace) {
        if (_step.value is MoveStep.Working) return
        _step.value = MoveStep.Working(kind, 0f)
        scope.launch {
            val from = StoragePlaces.dir(context, kind)
            runCatching {
                if (kind == StoredKind.Downloads && StoragePlaces.hasUnavailablePlace(context, kind)) throw IOException("saved downloads must be recovered first")
                if (StoragePlaces.places(context).none { it.root == to.root }) throw IOException("unsupported storage place")
                if (!to.isPhone) checkWritable(to.root)
                if (kind == StoredKind.Downloads) copyDownloads(from, to)
                else if (!File(to.root, kind.folder).let { it.isDirectory || it.mkdirs() }) throw IOException("couldn't prepare cache folder")
                StoragePlaces.choose(context, kind, to)
            }.onSuccess {
                _step.value = MoveStep.Working(kind, 1f)
                // a beat on the full bar, so the restart doesn't look like a crash
                delay(600)
                withContext(Dispatchers.Main) { TransferRestore.restartToFinish(context) }
            }.onFailure {
                Log.e("StorageMover", "Couldn't move ${kind.folder}", it)
                _step.value = MoveStep.Failed(kind, context.getString(R.string.storage_move_failed))
            }
        }
    }

    fun clearFailure() {
        if (_step.value is MoveStep.Failed) _step.value = MoveStep.Idle
    }

    // The user selects the old folder explicitly. SAF is only the source; Media3 still uses an
    // app-private File cache after restart. Neither the old folder nor the current cache is removed.
    fun recoverLegacyDownloads(tree: Uri) {
        if (_step.value is MoveStep.Working) return
        _step.value = MoveStep.Working(StoredKind.Downloads, 0f)
        scope.launch {
            runCatching {
                if (StoragePlaces.legacySharedRoot(context, StoredKind.Downloads) == null) {
                    throw IOException("no legacy shared folder")
                }
                context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val picked = DocumentFile.fromTreeUri(context, tree) ?: throw IOException("folder unavailable")
                if (!picked.canRead()) throw IOException("folder access revoked")
                val source = if (picked.name == StoredKind.Downloads.folder) picked
                    else picked.findFile(StoredKind.Downloads.folder)
                if (source == null || !source.isDirectory || !source.canRead()) throw IOException("select the folder containing download")
                val files = ArrayList<Pair<DocumentFile, String>>()
                fun collect(folder: DocumentFile, prefix: String) {
                    for (child in folder.listFiles()) {
                        val name = child.name ?: throw IOException("unnamed document")
                        if (name.isBlank() || name == "." || name == ".." || '/' in name || '\\' in name) throw IOException("unsafe document name")
                        val relative = if (prefix.isEmpty()) name else "$prefix/$name"
                        if (child.isDirectory) collect(child, relative)
                        else if (child.isFile) files += child to relative
                    }
                }
                collect(source, "")
                if (files.none { it.second.endsWith(".uid") }) throw IOException("not a Media3 download cache")
                val knownBytes = files.sumOf { it.first.length().coerceAtLeast(0L) }
                if (knownBytes + 50_000_000L > context.filesDir.usableSpace) throw IOException("not enough space for recovery")
                val manager = downloadUtil.downloadManager
                val wasPaused = withContext(Dispatchers.Main) { manager.downloadsPaused.also { manager.pauseDownloads() } }
                var committed = false
                val root = File(context.filesDir, "recovered_downloads_${System.currentTimeMillis()}")
                val staging = File(root.parentFile, "${root.name}.moving")
                try {
                    // Switching to the recovered cache would hide chunks downloaded since the
                    // fallback started. Keep both locations unchanged instead of losing access.
                    if (StoragePlaces.dir(context, StoredKind.Downloads).walkTopDown()
                            .any { it.isFile && it.extension == "exo" }) {
                        throw IOException("active cache contains downloads")
                    }
                    if (root.exists() || staging.exists() || !staging.mkdirs()) throw IOException("couldn't prepare recovery folder")
                    val target = File(staging, StoredKind.Downloads.folder)
                    if (!target.mkdir()) throw IOException("couldn't prepare download folder")
                    var copied = 0L
                    val buffer = ByteArray(256 * 1024)
                    for ((document, relative) in files) {
                        val out = File(target, relative)
                        if (out.parentFile?.mkdirs() == false && !out.parentFile.isDirectory) throw IOException("couldn't create destination folder")
                        val input = context.contentResolver.openInputStream(document.uri) ?: throw IOException("document disappeared")
                        input.use { sourceStream ->
                            out.outputStream().use { output ->
                                while (true) {
                                    val count = sourceStream.read(buffer)
                                    if (count < 0) break
                                    if (context.filesDir.usableSpace < count + 10_000_000L) throw IOException("storage filled during recovery")
                                    output.write(buffer, 0, count)
                                    copied += count
                                    _step.value = MoveStep.Working(StoredKind.Downloads,
                                        if (knownBytes > 0) (copied.toFloat() / knownBytes).coerceIn(0f, 0.99f) else 0f)
                                }
                            }
                        }
                        if (document.length() > 0 && out.length() != document.length()) throw IOException("incomplete document copy")
                    }
                    if (!staging.renameTo(root)) throw IOException("couldn't finalize recovery folder")
                    StoragePlaces.pointToRoot(context, StoredKind.Downloads, root)
                    committed = true
                } finally {
                    if (!committed) {
                        staging.deleteRecursively()
                        if (!wasPaused) withContext(Dispatchers.Main) { manager.resumeDownloads() }
                    }
                }
            }.onSuccess {
                _step.value = MoveStep.Working(StoredKind.Downloads, 1f)
                delay(600)
                withContext(Dispatchers.Main) { TransferRestore.restartToFinish(context) }
            }.onFailure {
                Log.e("StorageMover", "Couldn't recover legacy downloads", it)
                val message = if (it.message == "active cache contains downloads") R.string.storage_recovery_existing
                    else R.string.storage_recovery_failed
                _step.value = MoveStep.Failed(StoredKind.Downloads, context.getString(message))
            }
        }
    }

    // copied next to where it goes and renamed in one step, so a move cut short never leaves a half folder in use
    private suspend fun copyDownloads(from: File, to: StoragePlace) {
        val manager = downloadUtil.downloadManager
        val wasPaused = withContext(Dispatchers.Main) { manager.downloadsPaused.also { manager.pauseDownloads() } }
        if (!wasPaused) delay(400)
        var moved = false
        try {
            val staging = File(to.root, "${StoredKind.Downloads.folder}.moving")
            val target = File(to.root, StoredKind.Downloads.folder)
            if (staging.exists()) throw IOException("unfinished copy must be inspected first")
            if (target.exists() && target.listFiles()?.isNotEmpty() != false) throw IOException("destination already holds downloads")
            val files = from.walkTopDown().filter { it.isFile }.toList()
            val total = files.sumOf { it.length() }.coerceAtLeast(1L)
            if (total > to.free) throw IOException("not enough room")
            var copied = 0L
            var shown = 0f
            // reuse one copy buffer across every file chunk to avoid allocating 256 KB per file
            val buffer = ByteArray(256 * 1024)
            try {
            for (file in files) {
                val out = File(staging, file.relativeTo(from).path)
                out.parentFile?.mkdirs()
                file.inputStream().use { input ->
                    out.outputStream().use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            val progress = (copied.toFloat() / total).coerceAtMost(0.99f)
                            // a step every half percent is plenty for a bar, and spares the page thousands of updates
                            if (progress - shown >= 0.005f) {
                                shown = progress
                                _step.value = MoveStep.Working(StoredKind.Downloads, progress)
                            }
                        }
                    }
                }
                if (out.length() != file.length()) throw IOException("${file.name} came out a different size")
            }
            if (target.exists() && !target.delete()) throw IOException("couldn't remove empty target folder")
            if (!staging.renameTo(target)) {
                throw IOException("couldn't put the copied folder in place")
            }
            moved = true
            } catch (error: Throwable) {
                staging.deleteRecursively()
                throw error
            }
        } finally {
            // after a move they stay paused until the restart, or they'd write into the folder that's about to go
            if (!moved && !wasPaused) withContext(Dispatchers.Main) { manager.resumeDownloads() }
        }
    }

    // writes and removes a small file first, so a folder android won't let mochy write in fails here instead of after the restart
    private fun checkWritable(root: File) {
        if (!root.exists() && !root.mkdirs()) throw IOException("couldn't make ${root.path}")
        val probe = File(root, ".mochy-write-check")
        probe.writeText("")
        if (!probe.delete()) throw IOException("couldn't tidy up in ${root.path}")
    }

    private fun sizeOf(dir: File): Long =
        runCatching { dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)
}
