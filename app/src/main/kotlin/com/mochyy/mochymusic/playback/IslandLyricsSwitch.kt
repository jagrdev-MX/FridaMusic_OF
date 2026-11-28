// IslandLyricsSwitch.kt

package com.mochyy.mochymusic.playback

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.IslandLyricsKey
import com.mochyy.mochymusic.utils.rememberAllowedSwitch

// live updates came with android 16, older phones never see the switch
val IslandLyricsSupported: Boolean = Build.VERSION.SDK_INT >= 36

// the island lyrics switch; it only reads as on once mochy may post live updates, which people can turn off per app
@Composable
fun rememberIslandLyricsSwitch(): Pair<Boolean, (Boolean) -> Unit> =
    rememberAllowedSwitch(IslandLyricsKey, isAllowed = ::liveUpdatesAllowed, ask = ::askForLiveUpdates)

private fun liveUpdatesAllowed(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 36) return false
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    return manager.areNotificationsEnabled() && manager.canPostPromotedNotifications()
}

// false when no screen to ask on could be opened at all
private fun askForLiveUpdates(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 36) return false
    Toast.makeText(context, R.string.settings_island_lyrics_permission, Toast.LENGTH_LONG).show()
    val notificationsOn = context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
    // with notifications off altogether the live update page can't help, the app's notification page turns them on first
    val page = if (notificationsOn) Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS else Settings.ACTION_APP_NOTIFICATION_SETTINGS
    fun open(action: String) = context.startActivity(
        Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    // some skins leave out the live update page, the notification page usually has the same switch
    return runCatching { open(page) }.recoverCatching { open(Settings.ACTION_APP_NOTIFICATION_SETTINGS) }.isSuccess
}
