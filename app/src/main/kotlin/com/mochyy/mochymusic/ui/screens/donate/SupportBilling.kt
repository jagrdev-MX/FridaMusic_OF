package com.mochyy.mochymusic.ui.screens.donate

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.R
import kotlinx.coroutines.flow.StateFlow

internal val supportProductIds = listOf(
    "support_5", "support_10", "support_20", "support_50",
    "support_100", "support_200", "support_500", "support_1000",
)

internal val isPlaySupport: Boolean get() = BuildConfig.FRIDA_DISTRIBUTION == "play"

internal fun Context.openSupportUrl(url: String) {
    val uri = runCatching { Uri.parse(url) }.getOrNull()
    if (uri == null || uri.scheme != "https" || uri.host.isNullOrBlank() ||
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure
    ) Toast.makeText(this, R.string.frida_link_unavailable, Toast.LENGTH_SHORT).show()
}

internal data class SupportOffer(val id: String, val price: String)

internal sealed interface SupportPurchaseStatus {
    data object Idle : SupportPurchaseStatus
    data class Processing(val id: String?) : SupportPurchaseStatus
    data class Pending(val id: String?) : SupportPurchaseStatus
    data class Complete(val id: String) : SupportPurchaseStatus
    data class Message(val text: String) : SupportPurchaseStatus
}

internal data class SupportBillingState(
    val offers: List<SupportOffer> = emptyList(),
    val loading: Boolean = true,
    val message: String? = null,
    val purchase: SupportPurchaseStatus = SupportPurchaseStatus.Idle,
    val canPurchase: Boolean = false,
)

internal interface SupportBilling {
    val available: Boolean
    val state: StateFlow<SupportBillingState>
    fun start()
    fun onResume()
    fun refresh()
    fun buy(activity: Activity, id: String)
}

/** One client per process survives Activity recreation and receives purchase callbacks while sheets are closed. */
internal object SupportBillingSession {
    @Volatile private var instance: SupportBilling? = null

    fun get(context: Context): SupportBilling = instance ?: synchronized(this) {
        instance ?: SupportBillingManager(context.applicationContext).also { instance = it }
    }
}

