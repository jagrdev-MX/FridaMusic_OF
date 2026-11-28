// AllowedSwitch.kt

package com.mochyy.mochymusic.utils

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

// a switch that only reads as on once android allows what it needs; ask opens android's screen for it and says false when none would open
@Composable
fun rememberAllowedSwitch(
    key: Preferences.Key<Boolean>,
    isAllowed: (Context) -> Boolean,
    ask: (Context) -> Boolean,
): Pair<Boolean, (Boolean) -> Unit> {
    val context = LocalContext.current
    val (wanted, setWanted) = rememberPreference(key, defaultValue = false)
    var allowed by remember { mutableStateOf(isAllowed(context)) }
    // the switch slides on straight away while android asks, instead of sitting off until mochy comes back
    var asking by remember { mutableStateOf(false) }
    val currentSetWanted by rememberUpdatedState(setWanted)
    val currentIsAllowed by rememberUpdatedState(isAllowed)
    // the permission is given on android's own screen, so it's checked again whenever mochy comes back
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            allowed = currentIsAllowed(context)
            // turned down on android's screen: the switch slides back off and stays off
            if (asking && !allowed) currentSetWanted(false)
            asking = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val onChange: (Boolean) -> Unit = { on ->
        setWanted(on)
        if (on && !isAllowed(context)) asking = ask(context)
    }
    return (wanted && (allowed || asking)) to onChange
}
