// ProfileIdentity.kt

package com.mochyy.mochymusic.profiles

import android.app.Application
import android.net.Uri
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.constants.ProfileCardNumberKey
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.ui.screens.profile.ProfileStore
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.isMainProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

// the open profile's name, picture and card number live in its own settings; the shared list keeps a copy for the picker
object ProfileIdentity {

    fun start(app: Application, scope: CoroutineScope) {
        if (!isMainProcess(app)) return
        scope.launch(Dispatchers.IO) {
            takePending(app)
            app.dataStore.data
                .map { Triple(it[UsernameKey].orEmpty(), it[ProfilePicUriKey].orEmpty(), it[ProfileCardNumberKey].orEmpty()) }
                .distinctUntilChanged()
                .collect { (name, photo, card) -> mirror(app, name, photo, card) }
        }
    }

    // a name or picture given while the profile was closed (or picked when it was made) goes into its own settings now
    private suspend fun takePending(app: Application) {
        val active = Profiles.active() ?: return
        if (!active.identityPending) return
        val photo = active.avatarPath?.let(::File)?.takeIf { it.exists() }?.let { ProfileStore.copyPhoto(app, Uri.fromFile(it)) }
        app.dataStore.edit { prefs ->
            if (active.name.isNotBlank()) prefs[UsernameKey] = active.name
            if (photo != null) prefs[ProfilePicUriKey] = photo
        }
        Profiles.update(app, active.id) { it.copy(identityPending = false, avatarSource = photo ?: it.avatarSource) }
    }

    private fun mirror(app: Application, name: String, photo: String, card: String) {
        val active = Profiles.active() ?: return
        if (active.identityPending) return
        val photoChanged = photo != active.avatarSource.orEmpty()
        if (name == active.name && card == active.cardNumber && !photoChanged) return
        val avatar = when {
            !photoChanged -> active.avatarPath
            photo.isBlank() -> null
            else -> ProfileActions.copyAvatar(app, active.id, if (photo.startsWith("/")) Uri.fromFile(File(photo)) else Uri.parse(photo))
        }
        Profiles.update(app, active.id) {
            it.copy(name = name, cardNumber = card, avatarPath = avatar, avatarSource = photo.ifBlank { null })
        }
        if (photoChanged) Profiles.deleteAvatars(app, active.id, keep = avatar)
    }
}
