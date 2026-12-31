package com.jagr.fridamusic.presentation.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.work.WorkManager
import com.jagr.fridamusic.notifications.NotificationCandidateType
import com.jagr.fridamusic.notifications.RecommendationNotificationScheduler
import com.jagr.fridamusic.notifications.RecommendationNotificationWorker
import com.mochyy.mochymusic.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun InternalNotificationTools() {
    val context = LocalContext.current
    val scheduler = remember(context) { RecommendationNotificationScheduler(context) }
    if (!scheduler.isInternalTestBuild()) return
    val labels = context.resources.getStringArray(R.array.internal_notification_test_type_labels)
    var selected by remember { mutableStateOf(NotificationCandidateType.NEW_RELEASE) }
    var expanded by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Column(Modifier.padding(vertical = 12.dp)) {
        Text(stringResource(R.string.internal_notification_test_type))
        Button(onClick = { expanded = true }) { Text(labels.getOrElse(selected.ordinal) { selected.name }) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            NotificationCandidateType.entries.forEach { type ->
                DropdownMenuItem(text = { Text(labels.getOrElse(type.ordinal) { type.name }) }, onClick = {
                    selected = type
                    expanded = false
                })
            }
        }
        Button(onClick = {
            val id = scheduler.enqueueInternalTestNotification(selected)
            result = if (id == null) context.getString(R.string.notification_test_failed) else context.getString(R.string.internal_notification_test_queued, labels[selected.ordinal])
            if (id != null) scope.launch {
                val status = withContext(Dispatchers.IO) {
                    repeat(120) {
                        val info = WorkManager.getInstance(context).getWorkInfoById(id).get()
                        if (info?.state?.isFinished == true) return@withContext info.outputData.getString(RecommendationNotificationWorker.TEST_RESULT_KEY)
                        delay(500)
                    }
                    null
                }
                result = when (status) {
                    "posted" -> context.getString(R.string.notification_test_sent)
                    "no_content" -> context.getString(R.string.notification_test_no_content)
                    else -> context.getString(R.string.notification_test_failed)
                }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.internal_notification_test_title)) }
        Text(stringResource(R.string.internal_notification_test_desc))
        if (result.isNotBlank()) Text(result)
        FirebaseNotificationTools(
            onResult = { result = it },
            canTriggerFatal = { scheduler.isInternalTestBuild() },
        )
    }
}
