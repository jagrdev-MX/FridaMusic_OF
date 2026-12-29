// StoragePlaces.kt

package com.mochyy.mochymusic.playback

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.util.Log
import androidx.core.content.getSystemService
import com.mochyy.mochymusic.R
import java.io.File

// the two big folders mochy can keep on another drive, named after the folder they use on any drive
enum class StoredKind(val folder: String) {
    Downloads("download"),
    SongCache("exoplayer"),
}

// a place mochy can save onto: the phone, its own folder on a memory card, or a folder the user picked
data class StoragePlace(
    // mochy's own folder there, the kind's folder goes inside it
    val root: File,
    val label: String,
    val isPhone: Boolean,
    val total: Long,
    val free: Long,
    // a legacy shared folder; never offered as a new player-cache destination
    val isFolder: Boolean = false,
)

// where downloads and the song cache live, read before hilt opens them, so a move only needs a restart
object StoragePlaces {
    private const val Tag = "StoragePlaces"
    private fun markerOf(context: Context, kind: StoredKind) = File(context.noBackupFilesDir, "storage_place_${kind.folder}.txt")

    // Media3 SimpleCache needs a File. Legacy shared-storage markers are retained for recovery.
    fun dir(context: Context, kind: StoredKind): File {
        val phone = File(context.filesDir, kind.folder)
        val root = chosenRoot(context, kind) ?: return phone
        if (!isOwnFolder(context, root)) {
            Log.w(Tag, "${kind.folder} has a legacy shared-storage location; using app storage until recovered")
            return phone
        }
        if (!root.path.startsWith(context.filesDir.path) && Environment.getExternalStorageState(root) != Environment.MEDIA_MOUNTED) {
            Log.w(Tag, "${kind.folder} lives on a drive that isn't there, using the phone for now")
            return phone
        }
        return File(root, kind.folder)
    }

    // the place [kind] lives in, or the phone when its drive isn't there
    fun placeOf(context: Context, kind: StoredKind): StoragePlace {
        val all = places(context)
        val root = dir(context, kind).parentFile
        return all.firstOrNull { it.root == root }
            ?: root?.takeIf { isOwnFolder(context, it) }?.let {
                val onPhone = it.canonicalFile.toPath().startsWith(context.filesDir.canonicalFile.toPath())
                describe(it, if (onPhone) context.getString(R.string.storage_place_phone) else null,
                    isPhone = onPhone, storage = context.getSystemService(), context = context)
            } ?: all.first()
    }

    // every profile but the first keeps its songs in a folder of its own on a card or a picked folder, two profiles sharing one would have the cache delete each other's songs
    private fun forProfile(root: File): File = com.mochyy.mochymusic.profiles.Profiles.externalSubfolder()?.let { File(root, it) } ?: root

    /** the song folders [profile] keeps outside the app's own storage, to delete with it; [noBackup] is its no_backup folder, wherever that is now */
    fun outsideFoldersOf(context: Context, profile: com.mochyy.mochymusic.profiles.MochyProfile, noBackup: File): List<File> {
        val ownFolder = "profiles/${profile.id}"
        val drives = context.getExternalFilesDirs(null).filterNotNull().map { if (profile.primary) it else File(it, ownFolder) }
        val picked = StoredKind.entries.mapNotNull { kind ->
            runCatching { File(noBackup, "storage_place_${kind.folder}.txt").readText().trim() }.getOrNull()
                ?.takeIf { it.isNotEmpty() }?.let(::File)?.takeIf { isOwnFolder(context, it) }
        }
        return (drives + picked).distinct().flatMap { root ->
            // a profile's own folder goes whole, a shared root only loses the folders mochy made in it
            if (root.path.endsWith("/$ownFolder")) listOf(root)
            else StoredKind.entries.map { File(root, it.folder) } + File(root, com.mochyy.mochymusic.importer.transfer.TransferRestore.DownloadsStagingName)
        }
    }

    fun legacySharedRoot(context: Context, kind: StoredKind): File? =
        chosenRoot(context, kind)?.takeUnless { isOwnFolder(context, it) }

    fun hasUnavailablePlace(context: Context, kind: StoredKind): Boolean =
        chosenRoot(context, kind)?.let { it != dir(context, kind).parentFile } == true

    private fun isOwnFolder(context: Context, folder: File): Boolean = runCatching {
        val path = folder.canonicalFile.toPath()
        (listOf(context.filesDir) + context.getExternalFilesDirs(null).filterNotNull()).any { own ->
            path.startsWith(own.canonicalFile.toPath())
        }
    }.getOrDefault(false)

    // the phone first, then every memory card or drive android gives mochy a folder on
    fun places(context: Context): List<StoragePlace> {
        val storage = context.getSystemService<StorageManager>()
        val phone = describe(context.filesDir, context.getString(R.string.storage_place_phone), isPhone = true, storage = null, context = context)
        val drives = context.getExternalFilesDirs(null).drop(1).filterNotNull()
            .filter { Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED }
            .map { describe(forProfile(it), null, isPhone = false, storage = storage, context = context) }
        return listOf(phone) + drives
    }

    // mounted memory cards that give mochy its own writable folder with no extra permission
    fun sdCards(context: Context): List<StoragePlace> = places(context).drop(1)

    private fun describe(root: File, label: String?, isPhone: Boolean, storage: StorageManager?, context: Context): StoragePlace {
        // create the app folder on a freshly inserted card before StatFs, otherwise StatFs fails and reports 0 free bytes
        if (!root.exists()) runCatching { root.mkdirs() }
        var existing: File? = root
        while (existing != null && !existing.exists()) existing = existing.parentFile
        val stat = runCatching { StatFs((existing ?: root).path) }.getOrNull()
        val name = label
            ?: runCatching { storage?.getStorageVolume(root)?.getDescription(context) }.getOrNull()
            ?: context.getString(R.string.storage_place_card)
        return StoragePlace(root, name, isPhone, stat?.totalBytes ?: 0L, stat?.availableBytes ?: 0L)
    }

    private fun chosenRoot(context: Context, kind: StoredKind): File? {
        val marker = markerOf(context, kind)
        if (!marker.exists()) return null
        val path = runCatching { marker.readText().trim() }.getOrNull()
        return path?.takeIf { it.isNotEmpty() }?.let(::File)
    }

    // The previous copy is deliberately kept; replacing a marker must never delete user data.
    fun choose(context: Context, kind: StoredKind, place: StoragePlace) {
        require(isOwnFolder(context, place.root))
        val marker = markerOf(context, kind)
        if (place.isPhone) marker.delete() else marker.writeText(place.root.path)
    }

    // points [kind] at a card root during a restore without scheduling the target for cleanup
    fun pointToRoot(context: Context, kind: StoredKind, root: File) {
        require(isOwnFolder(context, root))
        val marker = markerOf(context, kind)
        if (root == context.filesDir) marker.delete() else marker.writeText(root.path)
    }

    // an import brings its downloads back onto the phone, so whatever lived on a card is left behind
    fun resetToPhone(context: Context, kind: StoredKind) {
        markerOf(context, kind).delete()
    }
}
