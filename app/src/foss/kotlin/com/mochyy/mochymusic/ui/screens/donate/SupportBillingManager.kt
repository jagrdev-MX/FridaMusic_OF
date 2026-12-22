package com.mochyy.mochymusic.ui.screens.donate

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class SupportBillingManager(context: Context) : SupportBilling {
    override val available = false
    private val unavailable = MutableStateFlow(SupportBillingState(loading = false))
    override val state = unavailable.asStateFlow()
    override fun start() = Unit
    override fun onResume() = Unit
    override fun refresh() = Unit
    override fun buy(activity: Activity, id: String) = Unit
}
