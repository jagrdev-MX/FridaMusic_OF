// ProfileSwap.kt

package com.mochyy.mochymusic.profiles

import android.app.Application
import android.content.Context
import android.util.Log
import com.mochyy.mochymusic.importer.transfer.TransferRestore
import com.mochyy.mochymusic.utils.isMainProcess
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// moves one profile's data out of the app's folders and another's in, at the very start of a launch before anything has a file open; see docs/notes/profiles.md
object ProfileSwap {
    private const val Tag = "ProfileSwap"
    private const val NextName = "next.json"
    private const val JournalName = "swap.json"
    private const val TrashName = "trash"
    private const val IconName = "app_icon.xml"

    // the system's own folders, the shared profile folder and a waiting import stay where they are
    private val Fixed = setOf("lib", "code_cache", "profiles")

    /** asks the next start to put [from] away (or throw it out when [drop]) and open [to]; [externalLeftovers] are song folders to delete once it's done */
    fun request(context: Context, from: String, to: String, drop: Boolean, externalLeftovers: List<File> = emptyList()) {
        val json = JSONObject()
            .put("from", from)
            .put("to", to)
            .put("drop", drop)
            .put("leftovers", JSONArray(externalLeftovers.map { it.path }))
        writeAtomically(File(Profiles.root(context), NextName), json.toString())
    }

    /** called first thing in App.attachBaseContext, before any content provider or preference is opened */
    fun applyPending(app: Application) {
        // the crash screen runs in its own process and must never move anything
        if (!isMainProcess(app)) return
        Profiles.load(app)
        val root = Profiles.root(app)
        val journalFile = File(root, JournalName)
        val nextFile = File(root, NextName)
        val journal = readJson(journalFile) ?: readJson(nextFile)?.also {
            // the journal goes down before the request is cleared, so a cut in between still finishes this swap
            writeAtomically(journalFile, it.put("phase", 1).toString())
            nextFile.delete()
        } ?: return
        nextFile.delete()
        runCatching { swap(app, journal, journalFile) }
            .onFailure { Log.e(Tag, "Couldn't finish switching profiles", it) }
        emptyTrashLater(app, journal.optJSONArray("leftovers"))
    }

    private fun swap(app: Application, journal: JSONObject, journalFile: File) {
        val from = journal.getString("from")
        val to = journal.getString("to")
        val drop = journal.optBoolean("drop")
        val data = app.dataDir
        val root = Profiles.root(app)
        val trash = File(root, "$TrashName/${System.nanoTime()}")
        val fixed = Fixed + TransferRestore.stagingDir(app).name
        if (from == to) {
            journalFile.delete()
            return
        }

        if (journal.optInt("phase", 1) == 1) {
            // the launcher icon is the phone's, not a profile's, so its setting travels with every switch
            val icon = File(data, "shared_prefs/$IconName")
            if (icon.exists()) icon.copyTo(File(root, IconName), overwrite = true) else File(root, IconName).delete()
            val parked = Profiles.parkedDir(app, from)
            for (entry in data.listFiles().orEmpty()) {
                if (entry.name in fixed) continue
                // nobody's cache is kept: it would grow forever where android can't clear it
                val keep = !drop && entry.name != "cache"
                // one already parked is the real data, and this one what a start after a failed swap made in its place
                val parkedAlready = keep && File(parked, entry.name).exists()
                moveInto(entry, if (keep && !parkedAlready) parked else trash)
            }
            writeAtomically(journalFile, journal.put("phase", 2).toString())
        }

        val waiting = Profiles.parkedDir(app, to)
        for (entry in waiting.listFiles().orEmpty()) {
            // anything here of the same name was made by a start that came before this swap finished, the parked one is real
            File(data, entry.name).takeIf { it.exists() }?.let { moveInto(it, trash) }
            moveInto(entry, data)
        }
        waiting.delete()
        File(root, IconName).takeIf { it.exists() }?.copyTo(File(data, "shared_prefs/$IconName").apply { parentFile?.mkdirs() }, overwrite = true)

        if (drop) {
            Profiles.remove(app, from)
            Profiles.deleteAvatars(app, from)
        }
        Profiles.setActive(app, to)
        journalFile.delete()
    }

    // a rename inside the app's own storage: instant, even for gigabytes of downloads; it never deletes, a clash is sorted out by the caller
    private fun moveInto(entry: File, folder: File) {
        folder.mkdirs()
        if (!entry.renameTo(File(folder, entry.name))) Log.w(Tag, "Couldn't move ${entry.name} into ${folder.name}")
    }

    // thrown out data and a deleted profile's songs on a card go away in the background, the app starts without waiting for them
    private fun emptyTrashLater(context: Context, leftovers: JSONArray?) {
        val folders = buildList {
            add(File(Profiles.root(context), TrashName))
            leftovers?.let { for (i in 0 until it.length()) add(File(it.optString(i))) }
        }
        Thread({ folders.forEach { runCatching { it.deleteRecursively() } } }, "ProfileTrash").apply {
            priority = Thread.MIN_PRIORITY
            isDaemon = true
            start()
        }
    }

    /** deletes a closed profile's own folders; the same quiet thread does the work */
    fun deleteParked(context: Context, id: String, externalLeftovers: List<File>) {
        val trash = File(Profiles.root(context), "$TrashName/${System.nanoTime()}")
        Profiles.parkedDir(context, id).takeIf { it.exists() }?.let { moveInto(it, trash) }
        Profiles.deleteAvatars(context, id)
        emptyTrashLater(context, JSONArray(externalLeftovers.map { it.path }))
    }

    private fun readJson(file: File): JSONObject? = runCatching { JSONObject(file.readText()) }.getOrNull()
}
