package com.jagr.fridamusic.presentation.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavController
import com.jagr.fridamusic.notifications.RecommendationNotificationManager
import com.jagr.fridamusic.notifications.NotificationCandidateType
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.constants.FridaReminderNotificationsKey
import com.mochyy.mochymusic.constants.MusicRecommendationNotificationsKey
import com.mochyy.mochymusic.constants.LastRecommendationNotificationAtKey
import com.mochyy.mochymusic.constants.MutedArtistReleaseNotificationsKey
import com.mochyy.mochymusic.constants.NewReleaseNotificationsKey
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.component.rememberInteractionHaptic
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.rememberPreference
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

const val NotificationSettingsRoute = "notification_settings"
const val NotificationArtistsRoute = "notification_artists"
const val NotificationHistoryRoute = "notification_history"

@Composable
fun NotificationSettingsScreen(navController: NavController) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(RecommendationNotificationManager.canPost(context, NotificationCandidateType.RECOMMENDED_SONG)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) allowed = RecommendationNotificationManager.canPost(context, NotificationCandidateType.RECOMMENDED_SONG)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    var enabled by rememberPreference(MusicRecommendationNotificationsKey, false)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = RecommendationNotificationManager.canPost(context, NotificationCandidateType.RECOMMENDED_SONG)
        if (granted && allowed) enabled = true
    }
    var releases by rememberPreference(NewReleaseNotificationsKey, true)
    var reminders by rememberPreference(FridaReminderNotificationsKey, true)
    val (lastDelivered) = rememberPreference(LastRecommendationNotificationAtKey, 0L)
    SubSettingsScaffold(title = stringResource(R.string.notification_settings_title), onBack = { navController.navigateUp() }) {
        NotificationSection(stringResource(R.string.notification_section_preferences)) {
            NotificationToggle(stringResource(R.string.music_recommendation_notifications),
                stringResource(R.string.music_recommendation_notifications_desc), enabled && allowed) { value ->
                if (!value) enabled = false
                else if (allowed) enabled = true
                else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            NotificationToggle(stringResource(R.string.new_release_notifications),
                stringResource(R.string.new_release_notifications_desc), releases, enabled && allowed) { releases = it }
            NotificationToggle(stringResource(R.string.frida_reminder_notifications),
                stringResource(R.string.frida_reminder_notifications_desc), reminders, enabled && allowed) { reminders = it }
        }
        Spacer(Modifier.height(24.dp))
        NotificationSection(stringResource(R.string.notification_section_library)) {
            NotificationLink(stringResource(R.string.notification_artist_alerts),
                stringResource(R.string.notification_artist_alerts_desc), R.drawable.notification) {
                navController.navigate(NotificationArtistsRoute)
            }
            NotificationLink(stringResource(R.string.notification_history_title),
                stringResource(R.string.notification_history_desc), R.drawable.music_history) {
                navController.navigate(NotificationHistoryRoute)
            }
        }
        Spacer(Modifier.height(24.dp))
        NotificationSection(stringResource(R.string.notification_section_system)) {
            Text(stringResource(R.string.notification_last_sent), style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(if (lastDelivered > 0L) {
                val date = java.util.Date(lastDelivered)
                "${DateFormat.getMediumDateFormat(context).format(date)} · ${DateFormat.getTimeFormat(context).format(date)}"
            } else stringResource(R.string.notification_none_sent),
                style = MaterialTheme.typography.bodySmall, color = Color(0xFFAAAAAF))
            if (!allowed) Text(stringResource(R.string.notifications_disabled), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 12.dp))
            NotificationLink(stringResource(R.string.open_notification_settings),
                stringResource(R.string.notification_system_desc), R.drawable.settings) {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            }
            context.startActivity(intent)
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
fun NotificationArtistsScreen(navController: NavController) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val artists by remember(database) { database.artistsBookmarkedByNameAsc() }.collectAsState(emptyList())
    val muted by remember(context) { context.dataStore.data.map { it[MutedArtistReleaseNotificationsKey].orEmpty() } }.collectAsState(emptySet())
    val scope = rememberCoroutineScope()
    val feedback = rememberInteractionHaptic()
    SubSettingsScaffold(title = stringResource(R.string.notification_artist_alerts), onBack = { navController.navigateUp() }, headerGlassOpacity = 0.85f) {
        artists.filter { !it.artist.isLocal }.forEach { artist ->
            val checked = artist.id !in muted
            NotificationArtistRow(artist.title, checked, onOpen = {
                navController.navigate("artist/${Uri.encode(artist.id)}")
            }) { value ->
                feedback()
                scope.launch {
                    context.dataStore.edit { prefs ->
                        val updated = prefs[MutedArtistReleaseNotificationsKey].orEmpty().toMutableSet()
                        if (value) updated.remove(artist.id) else updated.add(artist.id)
                        prefs[MutedArtistReleaseNotificationsKey] = updated
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(120.dp))
    }
}

@Composable
private fun NotificationSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF1C1C1E))
        .padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp), content = content)
}

@Composable
private fun NotificationLink(title: String, description: String, icon: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.padding(end = 14.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Spacer(Modifier.height(5.dp))
            Text(description, style = MaterialTheme.typography.bodySmall, color = Color(0xFFAAAAAF))
        }
        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = Color(0xFFAAAAAF))
    }
}

@Composable
private fun NotificationArtistRow(title: String, checked: Boolean, onOpen: () -> Unit, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF1C1C1E))
        .clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Color.White)
        Text(stringResource(R.string.notification_open_artist), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 20.dp)
                .clip(RoundedCornerShape(12.dp)).background(Color(0xFF303036))
                .clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 10.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun NotificationToggle(title: String, description: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val feedback = rememberInteractionHaptic()
    val change: (Boolean) -> Unit = { if (enabled) { feedback(); onChange(it) } }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled) { change(!checked) }
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text(description, style = MaterialTheme.typography.bodySmall, color = Color(0xFFAAAAAF))
        }
        Switch(checked = checked, onCheckedChange = change, enabled = enabled)
    }
}
