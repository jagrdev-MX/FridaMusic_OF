package com.jagr.fridamusic.presentation.screens

import android.os.Bundle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.mochyy.mochymusic.R

@Composable
fun FirebaseNotificationTools(onResult: (String) -> Unit, canTriggerFatal: () -> Boolean) {
    val context = LocalContext.current
    var confirmCrash by remember { mutableStateOf(false) }

    OutlinedButton(onClick = {
        val ok = runCatching {
            FirebaseCrashlytics.getInstance().recordException(RuntimeException("FridaMusic internal non-fatal test"))
        }.isSuccess
        onResult(context.getString(if (ok) R.string.internal_crashlytics_nonfatal_sent else R.string.notification_test_failed))
    }) { Text(stringResource(R.string.internal_crashlytics_nonfatal)) }
    OutlinedButton(onClick = { confirmCrash = true }) { Text(stringResource(R.string.internal_crashlytics_fatal)) }
    OutlinedButton(onClick = {
        val ok = runCatching {
            FirebaseAnalytics.getInstance(context).logEvent("frida_internal_notification_test", Bundle())
        }.isSuccess
        onResult(context.getString(if (ok) R.string.notification_analytics_sent else R.string.notification_test_failed))
    }) { Text(stringResource(R.string.notification_analytics_test)) }

    if (confirmCrash) AlertDialog(
        onDismissRequest = { confirmCrash = false },
        title = { Text(stringResource(R.string.internal_crashlytics_fatal_confirm_title)) },
        text = { Text(stringResource(R.string.internal_crashlytics_fatal_confirm_message)) },
        confirmButton = { TextButton(onClick = {
            if (canTriggerFatal()) throw RuntimeException("FridaMusic internal fatal test")
        }) { Text(stringResource(R.string.internal_crashlytics_fatal_confirm)) } },
        dismissButton = { TextButton(onClick = { confirmCrash = false }) { Text(stringResource(R.string.back)) } },
    )
}
