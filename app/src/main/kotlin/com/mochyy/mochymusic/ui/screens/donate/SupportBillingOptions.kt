package com.mochyy.mochymusic.ui.screens.donate

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R

private val supportNames = listOf(
    R.string.frida_support_5, R.string.frida_support_10,
    R.string.frida_support_20, R.string.frida_support_50,
    R.string.frida_support_100, R.string.frida_support_200,
    R.string.frida_support_500, R.string.frida_support_1000,
)

private tailrec fun Context.hostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.hostActivity()
    else -> null
}

@Composable
internal fun SupportBillingOptions() {
    val context = LocalContext.current
    val billing = remember(context.applicationContext) { SupportBillingSession.get(context) }
    if (!billing.available) return
    val state by billing.state.collectAsState()
    LaunchedEffect(billing) { billing.start() }
    val activity = context.hostActivity()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.frida_support_play_title), fontWeight = FontWeight.Bold, color = DonateSoftText)
        if (state.loading) Text(stringResource(R.string.frida_support_loading), color = DonateSoftText)
        state.message?.let { Text(it, color = DonateSoftText) }
        if (state.offers.isEmpty() && !state.loading) {
            DonatePillButton(stringResource(R.string.frida_support_retry), onClick = billing::refresh)
        }
        state.offers.forEach { offer ->
            val label = supportNames[supportProductIds.indexOf(offer.id)]
            val processing = state.purchase is SupportPurchaseStatus.Processing
            DonatePillButton(
                text = "${stringResource(label)} · ${offer.price}",
                onClick = { activity?.let { billing.buy(it, offer.id) } },
                modifier = Modifier.padding(vertical = 2.dp),
                quiet = !state.canPurchase || processing,
                enabled = state.canPurchase && !processing && activity != null,
            )
        }
        when (val purchase = state.purchase) {
            is SupportPurchaseStatus.Pending -> Text(stringResource(R.string.frida_support_pending), color = DonateSoftText)
            is SupportPurchaseStatus.Processing -> Text(stringResource(R.string.frida_support_processing), color = DonateSoftText)
            is SupportPurchaseStatus.Complete -> Text(stringResource(R.string.frida_support_complete), color = DonateSoftText)
            is SupportPurchaseStatus.Message -> Text(purchase.text, color = DonateSoftText)
            SupportPurchaseStatus.Idle -> Unit
        }
    }
}
