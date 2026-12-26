package com.jagr.fridamusic.presentation.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.jagr.fridamusic.db.entities.NotificationHistoryEntity
import com.jagr.fridamusic.notifications.RecommendationNotificationManager
import com.jagr.fridamusic.viewmodels.NotificationHistoryViewModel
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationHistoryScreen(
    onBack: () -> Unit,
    onOpenDeepLink: (Uri) -> Unit,
    viewModel: NotificationHistoryViewModel = hiltViewModel(),
) {
    val notifications by viewModel.notifications.collectAsState()
    val unreadCount by viewModel.unreadCount.collectAsState()
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteAll by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var canPostNotifications by remember {
        mutableStateOf(RecommendationNotificationManager.canPost(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canPostNotifications = RecommendationNotificationManager.canPost(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SubSettingsScaffold(title = stringResource(R.string.notification_history_title), onBack = onBack,
        headerGlassOpacity = 0.85f) {
        if (selecting) {
            Text(stringResource(R.string.notification_selected_count, selectedIds.size),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { selectedIds = notifications.mapTo(mutableSetOf()) { it.id } }) {
                    Text(stringResource(R.string.notification_select_all))
                }
                TextButton(onClick = { deleteAll = false; confirmDelete = true }, enabled = selectedIds.isNotEmpty()) {
                    Text(stringResource(R.string.notification_delete_selected))
                }
                TextButton(onClick = { selecting = false; selectedIds = emptySet() }) { Text(stringResource(R.string.cancel)) }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (unreadCount > 0 || notifications.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (!selecting && unreadCount > 0) TextButton(onClick = viewModel::markAllAsRead) { Text(stringResource(R.string.mark_all_read)) }
                if (!selecting && notifications.isNotEmpty()) TextButton(onClick = { deleteAll = true; confirmDelete = true }) {
                    Text(stringResource(R.string.notification_history_clear))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (!canPostNotifications) {
            NotificationsDisabledCard(onOpenSettings = {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                } else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                context.startActivity(intent)
            })
            Spacer(Modifier.height(16.dp))
        }
        if (notifications.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.NotificationsNone, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.notifications_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else notifications.forEach { notification ->
            key(notification.id) {
                val swipe = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
                    if (value == SwipeToDismissBoxValue.EndToStart && !selecting) {
                        viewModel.delete(notification.id)
                        selectedIds = selectedIds - notification.id
                        true
                    } else false
                })
                SwipeToDismissBox(state = swipe, enableDismissFromStartToEnd = false,
                    enableDismissFromEndToStart = !selecting,
                    backgroundContent = {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.errorContainer).padding(end = 22.dp),
                            contentAlignment = Alignment.CenterEnd) {
                            Icon(painterResource(R.drawable.delete), stringResource(R.string.notification_delete_one))
                        }
                    }) {
                    NotificationHistoryCard(notification = notification, selected = notification.id in selectedIds,
                        selecting = selecting,
                        onLongClick = { selecting = true; selectedIds = selectedIds + notification.id },
                        onClick = {
                            if (selecting) selectedIds = if (notification.id in selectedIds) selectedIds - notification.id else selectedIds + notification.id
                            else {
                                viewModel.markAsRead(notification.id)
                                notification.deepLink?.takeIf(String::isNotBlank)?.let { link ->
                                    runCatching { Uri.parse(link) }.getOrNull()?.let(onOpenDeepLink)
                                }
                            }
                        })
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(if (deleteAll) R.string.notification_history_clear else R.string.notification_delete_selected)) },
        text = { Text(stringResource(R.string.notification_delete_confirm)) },
        confirmButton = { TextButton(onClick = {
            if (deleteAll) viewModel.clear() else viewModel.deleteSelected(selectedIds)
            selectedIds = emptySet()
            selecting = false
            confirmDelete = false
        }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun NotificationsDisabledCard(onOpenSettings: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.NotificationsOff, contentDescription = null)
                Text(stringResource(R.string.notifications_disabled), fontWeight = FontWeight.Bold)
            }
            Text(
                stringResource(R.string.notifications_disabled_desc),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onOpenSettings) { Text(stringResource(R.string.open_notification_settings)) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NotificationHistoryCard(
    notification: NotificationHistoryEntity,
    selected: Boolean,
    selecting: Boolean,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val timestamp = remember(notification.deliveredAt) {
        val date = Date(notification.deliveredAt)
        "${DateFormat.getMediumDateFormat(context).format(date)} ┬╖ ${DateFormat.getTimeFormat(context).format(date)}"
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else if (notification.readAt == null) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (selecting) Checkbox(checked = selected, onCheckedChange = { onClick() })
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                AsyncImage(
                    model = notification.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        notification.title,
                        modifier = Modifier.weight(1f),
                        fontWeight = if (notification.readAt == null) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (notification.readAt == null) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
                Text(
                    notification.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val category = remember(notification.type) {
                    val type = runCatching { com.jagr.fridamusic.notifications.NotificationCandidateType.valueOf(notification.type) }.getOrNull()
                    type?.let { context.resources.getStringArray(R.array.internal_notification_test_type_labels).getOrNull(it.ordinal) }
                        ?: notification.type.replace('_', ' ')
                }
                Text(category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    timestamp,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                )
            }
        }
    }
}
