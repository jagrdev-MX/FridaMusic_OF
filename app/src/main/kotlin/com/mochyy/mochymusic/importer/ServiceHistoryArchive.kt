// ServiceHistoryArchive.kt

package com.mochyy.mochymusic.importer

import android.content.Context
import com.mochyy.mochymusic.module.IntegrationHistoryEntry
import com.mochyy.mochymusic.module.IntegrationTrack
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Durable per-service all-time listening history archive stored cleanly on disk
 * (zero Room DB schema changes, bounded memory, atomic tmp-rename writes).
 *
 * Preserves Spotify & Apple Music listens forever even after their rolling API windows (30–50 items) expire,
 * and tracks which entries have already been mirrored into Mochy's Room Event/Stats database.
 */
object ServiceHistoryArchive {

    private const val MAX_ENTRIES = 5_000
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class ArchivedEntry(
        val key: String,
        val track: IntegrationTrack,
        val playedAtMs: Long,
        val contextName: String? = null,
        val contextUrl: String? = null,
        val origin: String = "remote", // "remote" or "mochy"
        val mirroredToRoom: Boolean = false,
    )

    @Serializable
    data class ArchiveFile(
        val entries: List<ArchivedEntry> = emptyList(),
    )

    fun read(context: Context, serviceId: String): List<ArchivedEntry> = synchronized(lock) {
        loadLocked(context, serviceId).entries
    }

    fun count(context: Context, serviceId: String): Int = synchronized(lock) {
        loadLocked(context, serviceId).entries.size
    }

    /**
     * Merges freshly fetched remote listening history into the permanent on-disk archive.
     * Returns newly discovered entries (that have not yet been mirrored to Room) for DB insertion.
     */
    fun mergeRemote(
        context: Context,
        serviceId: String,
        incoming: List<IntegrationHistoryEntry>,
        nowMs: Long = System.currentTimeMillis(),
    ): List<ArchivedEntry> = synchronized(lock) {
        val current = loadLocked(context, serviceId)
        val (merged, added) = mergeEntries(current.entries, incoming, nowMs)
        if (added.isNotEmpty()) {
            writeLocked(context, serviceId, ArchiveFile(merged))
        }
        merged.filter { !it.mirroredToRoom }
    }

    /** marks specific archived entry keys as already inserted into Mochy's Room Event table */
    fun markMirrored(context: Context, serviceId: String, keys: Set<String>) {
        if (keys.isEmpty()) return
        synchronized(lock) {
            val current = loadLocked(context, serviceId)
            val updated = current.entries.map { e ->
                if (e.key in keys) e.copy(mirroredToRoom = true) else e
            }
            writeLocked(context, serviceId, ArchiveFile(updated))
        }
    }

    /** appends a local Mochy play into this service's all-time history archive (already present in Room) */
    fun appendLocalPlay(
        context: Context,
        serviceId: String,
        track: IntegrationTrack,
        playedAtMs: Long = System.currentTimeMillis(),
    ) = synchronized(lock) {
        val current = loadLocked(context, serviceId)
        val key = entryKey(track, playedAtMs)
        if (current.entries.any { it.key == key }) return@synchronized
        val nextEntry = ArchivedEntry(
            key = key,
            track = track.copy(playedAtMs = playedAtMs),
            playedAtMs = playedAtMs,
            contextName = "Played in FridaMusic",
            contextUrl = track.shareUrl,
            origin = "mochy",
            mirroredToRoom = true,
        )
        val combined = (listOf(nextEntry) + current.entries)
            .sortedByDescending { it.playedAtMs }
            .take(MAX_ENTRIES)
        writeLocked(context, serviceId, ArchiveFile(combined))
    }

    fun clear(context: Context, serviceId: String) = synchronized(lock) {
        file(context, serviceId).delete()
    }

    /** pure merge function for JVM unit testing */
    internal fun mergeEntries(
        existing: List<ArchivedEntry>,
        incoming: List<IntegrationHistoryEntry>,
        nowMs: Long = System.currentTimeMillis(),
    ): Pair<List<ArchivedEntry>, List<ArchivedEntry>> {
        val byKey = LinkedHashMap<String, ArchivedEntry>(existing.size + incoming.size)
        existing.forEach { byKey[it.key] = it }
        val newlyAdded = mutableListOf<ArchivedEntry>()

        // When a service omits timestamps (e.g. Apple Music /v1/me/recent/played/tracks), preserve relative order
        // and deduplicate against recent entries within 2 hours so repeated polls never duplicate the same listen.
        val recentIdentityWindowMs = 2L * 60 * 60 * 1000
        val recentTrackIds = existing
            .filter { nowMs - it.playedAtMs <= recentIdentityWindowMs }
            .mapTo(HashSet()) { trackIdentity(it.track) }

        incoming.forEachIndexed { index, entry ->
            val explicitTs = entry.playedAtMs
            val identity = trackIdentity(entry.track)
            if (explicitTs == null && identity in recentTrackIds) return@forEachIndexed

            val ts = explicitTs ?: (nowMs - index * 60_000L)
            val key = entryKey(entry.track, ts)
            if (key in byKey) return@forEachIndexed

            val archived = ArchivedEntry(
                key = key,
                track = entry.track.copy(playedAtMs = ts),
                playedAtMs = ts,
                contextName = entry.contextName,
                contextUrl = entry.contextUrl,
                origin = "remote",
                mirroredToRoom = false,
            )
            byKey[key] = archived
            newlyAdded += archived
            if (explicitTs == null) recentTrackIds += identity
        }

        val sorted = byKey.values
            .sortedByDescending { it.playedAtMs }
            .take(MAX_ENTRIES)
        return sorted to newlyAdded
    }

    internal fun entryKey(track: IntegrationTrack, playedAtMs: Long): String {
        val bucketMin = playedAtMs / 60_000L
        return "${trackIdentity(track)}@$bucketMin"
    }

    internal fun trackIdentity(track: IntegrationTrack): String =
        track.id?.takeIf { it.isNotBlank() }
            ?: "${track.title.trim().lowercase()}|${track.artist.trim().lowercase()}"

    private fun file(context: Context, serviceId: String): File {
        val safe = serviceId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(context.filesDir, "service_history_$safe.json")
    }

    private fun loadLocked(context: Context, serviceId: String): ArchiveFile = runCatching {
        val f = file(context, serviceId)
        if (!f.exists()) return ArchiveFile()
        json.decodeFromString<ArchiveFile>(f.readText())
    }.getOrDefault(ArchiveFile())

    private fun writeLocked(context: Context, serviceId: String, archive: ArchiveFile) {
        runCatching {
            val target = file(context, serviceId)
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(json.encodeToString(archive))
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }
}
