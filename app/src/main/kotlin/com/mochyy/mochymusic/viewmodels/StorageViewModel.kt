// StorageViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.documentfile.provider.DocumentFile
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadService
import coil3.SingletonImageLoader
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.playback.CachedSongs
import com.mochyy.mochymusic.playback.DownloadUtil
import com.mochyy.mochymusic.playback.ExoDownloadService
import com.mochyy.mochymusic.playback.DownloadExporter
import com.mochyy.mochymusic.playback.ExportChoice
import com.mochyy.mochymusic.playback.ExportStep
import com.mochyy.mochymusic.playback.MoveStep
import com.mochyy.mochymusic.playback.StorageMover
import com.mochyy.mochymusic.playback.StoragePlace
import com.mochyy.mochymusic.playback.StoragePlaces
import com.mochyy.mochymusic.playback.StoredKind
import com.mochyy.mochymusic.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** one drive mochy keeps things on, for its own overall card */
data class DriveUsage(
    val label: String,
    val isPhone: Boolean,
    val total: Long,
    val free: Long,
    /** what mochy has on this drive */
    val mochy: Long,
) {
    val othersUsed: Long get() = (total - free - mochy).coerceAtLeast(0L)
}

/** How much room Mochy takes, in the four parts the Storage page shows, and every drive it sits on. */
data class StorageUsage(
    /** the phone first, then any memory card holding downloads or the cache */
    val drives: List<DriveUsage>,
    /** songs streamed and kept for next time, cover pictures, and other throwaway files */
    val cache: Long,
    /** downloaded songs only: covers saved for local files count as app data, so importing a folder never looks like a download */
    val downloads: Long,
    val database: Long,
    /** cover pictures saved out of local audio files, the only thing local imports leave on the phone besides the library rows */
    val localCovers: Long,
    /** the app itself and its settings, everything not counted above */
    val appData: Long,
) {
    val mochy: Long get() = cache + downloads + database + localCovers + appData
    val phone: DriveUsage get() = drives.first()
}

/** A finished download, with what it costs on the phone. */
data class DownloadedSong(
    val song: Song,
    val bytes: Long,
    /** when the download finished, ms since 1970 */
    val downloadedAt: Long,
)

/** the drives one kind of folder could go to, where it is now, and how much a move would copy */
data class PlaceChoice(
    val places: List<StoragePlace>,
    val current: StoragePlace,
    val bytesToMove: Long,
    val unavailable: Boolean,
    val legacySharedPath: String?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StorageViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val cachedSongs: CachedSongs,
    private val downloadUtil: DownloadUtil,
    private val mover: StorageMover,
    private val exporter: DownloadExporter,
) : ViewModel() {

    private val exportFolderPrefs = context.getSharedPreferences("storage_export_folder", Context.MODE_PRIVATE)

    val moveStep: StateFlow<MoveStep> = mover.step
    val exportStep: StateFlow<ExportStep> = exporter.step

    private val _usage = MutableStateFlow<StorageUsage?>(null)
    val usage: StateFlow<StorageUsage?> = _usage.asStateFlow()

    /** True while something is being deleted, so the buttons can't be tapped twice. */
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Every finished download, newest first; the sheet sorts it however it likes. */
    val downloads: StateFlow<List<DownloadedSong>?> = downloadUtil.downloads
        .map { all -> all.values.filter { it.state == Download.STATE_COMPLETED } }
        .distinctUntilChanged { old, new -> old.map { it.request.id } == new.map { it.request.id } }
        .mapLatest { done ->
            val byId = done.associateBy { it.request.id }
            val songs = if (byId.isEmpty()) emptyList() else database.getSongsByIds(byId.keys.toList())
            songs.mapNotNull { song ->
                val download = byId[song.id] ?: return@mapNotNull null
                DownloadedSong(song, download.bytesDownloaded.coerceAtLeast(0L), download.updateTimeMs)
            }.sortedByDescending { it.downloadedAt }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Walks Mochy's folders again. The page calls it on open and whenever the downloads change. */
    fun measure() {
        viewModelScope.launch { _usage.value = withContext(Dispatchers.IO) { readUsage() } }
    }

    /** Songs kept from streaming and every cover picture. Downloads and the library stay. */
    fun clearCaches() = runBusy {
        cachedSongs.clear().join()
        withContext(Dispatchers.IO) { com.mochyy.mochymusic.discord.CanvasGifStore.clear(context) }
        SingletonImageLoader.get(context).let { loader ->
            loader.memoryCache?.clear()
            withContext(Dispatchers.IO) { loader.diskCache?.clear() }
        }
    }

    /** Deletes the cover pictures saved for local songs. The songs and their files stay. */
    fun clearLocalCovers() = runBusy {
        com.mochyy.mochymusic.importer.LocalArtwork.clearAll(context, database)
    }

    fun removeAllDownloads() = runBusy {
        DownloadService.sendRemoveAllDownloads(context, ExoDownloadService::class.java, false)
        // the service deletes in the background; give it a moment before measuring again
        delay(1_200)
    }

    fun removeDownloads(songIds: Collection<String>) = runBusy {
        songIds.forEach { DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, it, false) }
        delay(800)
    }

    /** the drives on offer for [kind], read off the main thread since it measures the folder */
    suspend fun placeChoice(kind: StoredKind): PlaceChoice = withContext(Dispatchers.IO) {
        PlaceChoice(
            StoragePlaces.places(context), StoragePlaces.placeOf(context, kind), mover.bytesToMove(kind),
            StoragePlaces.hasUnavailablePlace(context, kind), StoragePlaces.legacySharedRoot(context, kind)?.path,
        )
    }

    fun recoverLegacyDownloads(tree: android.net.Uri) = mover.recoverLegacyDownloads(tree)

    /** A SAF folder is for exported plain files only, never Media3's active cache. */
    suspend fun selectedExportFolder(): Pair<Uri, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val tree = exportFolderPrefs.getString("tree", null)?.let(Uri::parse) ?: return@runCatching null
            if (context.contentResolver.persistedUriPermissions.none { it.uri == tree && it.isWritePermission }) return@runCatching null
            val folder = DocumentFile.fromTreeUri(context, tree)?.takeIf { it.isDirectory && it.canWrite() }
                ?: return@runCatching null
            tree to (folder.name ?: tree.lastPathSegment.orEmpty())
        }.getOrNull()
    }

    suspend fun selectExportFolder(tree: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            val folder = DocumentFile.fromTreeUri(context, tree)
                ?.takeIf { it.isDirectory && it.canRead() && it.canWrite() }
                ?: error("Selected folder is unavailable or read-only")
            check(exportFolderPrefs.edit().putString("tree", tree.toString()).commit())
            folder.name ?: tree.lastPathSegment.orEmpty()
        }
    }

    fun move(kind: StoredKind, to: StoragePlace) = mover.move(kind, to)

    fun clearMoveFailure() = mover.clearFailure()

    /** mounted SD cards where songs can be exported or stored with no extra permissions */
    suspend fun sdCards(): List<StoragePlace> = withContext(Dispatchers.IO) { StoragePlaces.sdCards(context) }

    /** label of the drive currently holding [kind], or null when on internal phone storage */
    suspend fun externalPlaceLabel(kind: StoredKind): String? = withContext(Dispatchers.IO) {
        StoragePlaces.placeOf(context, kind).takeIf { !it.isPhone }?.label
    }

    fun export(tree: android.net.Uri, choice: ExportChoice) = exporter.start(tree, choice)

    fun exportToFolder(root: File, choice: ExportChoice) = exporter.startToFolder(root, choice)

    fun clearExport() = exporter.clear()

    private fun runBusy(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                _usage.value = withContext(Dispatchers.IO) { readUsage() }
                _busy.value = false
            }
        }
    }

    private suspend fun readUsage(): StorageUsage {
        val stat = StatFs(Environment.getDataDirectory().path)
        val dataDir = context.dataDir
        val songCacheDir = StoragePlaces.dir(context, StoredKind.SongCache)
        val downloadDir = StoragePlaces.dir(context, StoredKind.Downloads)
        val databases = context.getDatabasePath("x").parentFile

        val songCache = sizeOf(songCacheDir)
        val downloadedSongs = sizeOf(downloadDir)
        val cache = songCache + sizeOf(context.cacheDir) + sizeOf(context.codeCacheDir)
        val downloads = downloadedSongs
        val db = sizeOf(databases)
        val localCovers = com.mochyy.mochymusic.importer.LocalArtwork.sizeOnDisk(context)
        // only what sits in the data folder comes off it before the rest is counted, a folder on a card was never in it
        val onCards = listOf(songCacheDir to songCache, downloadDir to downloadedSongs).filter { (dir, _) ->
            !dir.canonicalFile.toPath().startsWith(context.dataDir.canonicalFile.toPath())
        }
        val rest = (sizeOf(dataDir) - (cache + downloads - onCards.sumOf { it.second }) - db - localCovers).coerceAtLeast(0L)
        val apk = context.applicationInfo.run {
            (listOf(sourceDir) + splitSourceDirs.orEmpty()).sumOf { File(it).length() }
        }
        val total = cache + downloads + db + localCovers + rest + apk
        val phone = DriveUsage(
            label = context.getString(R.string.storage_place_phone),
            isPhone = true,
            total = stat.totalBytes,
            free = stat.availableBytes,
            mochy = total - onCards.sumOf { it.second },
        )
        // a card holding both downloads and the cache gets one card on the page, not two
        val cards = StoredKind.entries
            .map { StoragePlaces.placeOf(context, it) }
            .filter { !it.isPhone }
            .distinctBy { it.root }
            .map { place ->
                DriveUsage(
                    label = place.label,
                    isPhone = false,
                    total = place.total,
                    free = place.free,
                    mochy = onCards.filter { (dir, _) -> dir.parentFile == place.root }.sumOf { it.second },
                )
            }
        return StorageUsage(
            drives = listOf(phone) + cards,
            cache = cache,
            downloads = downloads,
            database = db,
            localCovers = localCovers,
            appData = rest + apk,
        )
    }

    private fun sizeOf(file: File?): Long {
        if (file == null || !file.exists()) return 0L
        // a cover shared by a whole album is one file under several names, and only takes its room once
        val counted = HashSet<Long>()
        return runCatching {
            file.walkTopDown().filter { it.isFile }.sumOf { entry ->
                val stat = runCatching { android.system.Os.lstat(entry.path) }.getOrNull()
                when {
                    stat == null -> entry.length()
                    stat.st_nlink > 1 && !counted.add(stat.st_ino) -> 0L
                    else -> stat.st_size
                }
            }
        }.getOrDefault(0L)
    }
}
