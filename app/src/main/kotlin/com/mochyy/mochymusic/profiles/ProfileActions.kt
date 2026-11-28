// ProfileActions.kt

package com.mochyy.mochymusic.profiles

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.importer.transfer.TransferRestore
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.StoragePlaces
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File

// everything the picker and the profile sheet can do to profiles; switching and deleting the open one restart the app
object ProfileActions {

    /** opens [id]: what's playing is saved, then the app starts again as that profile */
    suspend fun switchTo(context: Context, id: String, player: MusicService?) = withContext(NonCancellable) {
        val app = context.applicationContext
        val active = Profiles.activeId.value
        if (id == active || Profiles.byId(id) == null) return@withContext
        ProfileSwap.request(app, from = active, to = id, drop = false)
        restart(app, player)
    }

    /** adds someone new with nothing in it yet, and opens them; setup greets them like a fresh install */
    suspend fun createAndOpen(context: Context, name: String, photo: Uri?, passcode: String?, player: MusicService?) = withContext(NonCancellable) {
        val app = context.applicationContext
        val fresh = Profiles.newProfile(name, avatarPath = null)
        val avatar = photo?.let { copyAvatar(app, fresh.id, it) }
        // its own settings don't exist yet, so the name and picture are written into them when it first opens
        Profiles.add(app, fresh.copy(avatarPath = avatar, passcode = passcode?.let { ProfileLock.hash(it) }, identityPending = true))
        ProfileSwap.request(app, from = Profiles.activeId.value, to = fresh.id, drop = false)
        restart(app, player)
    }

    /**
     * Deletes [id] with all its data. A closed one just goes; the open one hands over to [next], or to a
     * brand new empty profile when it was the last, and the app restarts into it.
     */
    suspend fun delete(context: Context, id: String, next: String?, player: MusicService?) = withContext(NonCancellable) {
        val app = context.applicationContext
        val profile = Profiles.byId(id) ?: return@withContext
        if (id != Profiles.activeId.value) {
            val songs = StoragePlaces.outsideFoldersOf(app, profile, File(Profiles.parkedDir(app, id), "no_backup"))
            Profiles.remove(app, id)
            ProfileSwap.deleteParked(app, id, songs)
            return@withContext
        }
        val songs = StoragePlaces.outsideFoldersOf(app, profile, app.noBackupFilesDir)
        val target = next?.takeIf { it != id && Profiles.byId(it) != null } ?: run {
            // nobody left: a clean profile takes over, and the first-profile folders on a card go to it
            val fresh = Profiles.newProfile(name = "", avatarPath = null, primary = profile.primary)
            Profiles.add(app, fresh)
            fresh.id
        }
        ProfileSwap.request(app, from = id, to = target, drop = true, externalLeftovers = songs)
        restart(app, player, skipPicker = Profiles.byId(target)?.hasPasscode != true)
    }

    /** sets, changes or (with null) removes a profile's passcode; the backup question only matters while there is one */
    suspend fun setPasscode(context: Context, id: String, passcode: String?) {
        val hashed = passcode?.let { ProfileLock.hash(it) }
        Profiles.update(context.applicationContext, id) {
            if (hashed == null) it.copy(passcode = null, question = null, answer = null, failedTries = 0, lockedUntil = 0L)
            else it.copy(passcode = hashed, failedTries = 0, lockedUntil = 0L)
        }
    }

    suspend fun setBackupQuestion(context: Context, id: String, question: String, answer: String) {
        val hashed = ProfileLock.hash(ProfileLock.normalizeAnswer(answer))
        Profiles.update(context.applicationContext, id) { it.copy(question = question.trim(), answer = hashed) }
    }

    /** a closed profile's new name or picture, kept here until its own settings are open to take them */
    suspend fun editClosed(context: Context, id: String, name: String, photo: Uri?) = withContext(NonCancellable + Dispatchers.IO) {
        val app = context.applicationContext
        val avatar = photo?.let { copyAvatar(app, id, it) }
        Profiles.update(app, id) { it.copy(name = name.trim(), avatarPath = avatar ?: it.avatarPath, identityPending = true) }
        if (avatar != null) Profiles.deleteAvatars(app, id, keep = avatar)
    }

    // the picker shows everyone's picture while their own files are put away, so it keeps a copy of its own
    internal fun copyAvatar(context: Context, id: String, from: Uri): String? = runCatching {
        val file = Profiles.newAvatarFile(context, id)
        context.contentResolver.openInputStream(from)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        file.path
    }.onFailure { Timber.w(it, "Couldn't keep a copy of the profile picture") }.getOrNull()

    private suspend fun restart(context: Context, player: MusicService?, skipPicker: Boolean = true) {
        // the queue is written first, so this profile picks up where it was the next time it's opened
        runCatching { player?.saveBeforeRestart() }.onFailure { Timber.w(it, "Couldn't save the queue before switching") }
        // waits for any settings write still on its way, the restart would cut it off
        runCatching { context.dataStore.edit { } }
        // preferences saved with apply() reach the disk a moment later
        delay(300)
        if (skipPicker) {
            Profiles.markPickedBeforeRestart(context)
            Profiles.clearMustPick(context)
        } else {
            Profiles.markMustPick(context)
        }
        withContext(Dispatchers.Main) { TransferRestore.restartToFinish(context) }
    }
}
