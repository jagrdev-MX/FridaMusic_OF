package com.mochyy.mochymusic.ui.screens.donate

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mochyy.mochymusic.ui.launch.LaunchGate
import com.mochyy.mochymusic.core.MonochromeAccess
import com.mochyy.mochymusic.modules.browser.WebCheckRunner
import com.mochyy.mochymusic.ui.component.BottomSheetState
import com.mochyy.mochymusic.ui.component.LocalBottomSheetPageState
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.LocalPlayerBottomSheetState
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.screens.settings.modules.showMonochromeSupportSheet
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

private val LastDayKey = longPreferencesKey("frida_prompt_last_day")
private val SnoozeUntilKey = longPreferencesKey("frida_prompt_snooze_until")
private val SongsSinceKey = intPreferencesKey("frida_prompt_songs_since")
private const val LaterMs = 20L * 60_000L
private val promptMutex = Mutex()

/** One actual song transition counts for both optional notices, whatever source played it. */
suspend fun recordSupportSong(context: Context) {
    context.dataStore.edit { prefs ->
        prefs[SongsSinceKey] = ((prefs[SongsSinceKey] ?: 0) + 1).coerceAtMost(5)
    }
    MonochromeAccess.noteValidPlayback(context)
}

private suspend fun fridaDue(context: Context, now: Long): Boolean {
    val prefs = context.dataStore.data.first()
    val today = LocalDate.now().toEpochDay()
    val snoozeUntil = prefs[SnoozeUntilKey] ?: 0L
    if (now < snoozeUntil) return false
    if (snoozeUntil > 0L) return true
    if (prefs[LastDayKey] != today) return true
    return (prefs[SongsSinceKey] ?: 0) >= 5
}

private suspend fun noteFridaPresented(context: Context) {
    context.dataStore.edit { prefs ->
        prefs[LastDayKey] = LocalDate.now().toEpochDay()
        prefs[SnoozeUntilKey] = 0L
        prefs[SongsSinceKey] = 0
    }
}

private suspend fun postponeFrida(context: Context) {
    context.dataStore.edit { prefs -> prefs[SnoozeUntilKey] = System.currentTimeMillis() + LaterMs }
}

/** Lives inside PopupSheetHost; checks elapsed time even without navigation or playback. */
@Composable
fun DonatePromptScheduler(enabled: Boolean) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sheet = LocalZoomOutOverlayState.current
    val menu = LocalMenuState.current
    val page = LocalBottomSheetPageState.current
    val playerSheet = LocalPlayerBottomSheetState.current
    val webCheck = WebCheckRunner.running.collectAsState()
    val enabledState = rememberUpdatedState(enabled)
    val otherSheets = remember(menu, page) { listOf(menu, page) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(context, lifecycle, sheet, otherSheets, playerSheet) {
        LaunchGate.awaitIntro(timeoutMillis = 15_000L)
        delay(3_500L)
        while (true) {
            if (enabledState.value && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                (fridaDue(context, System.currentTimeMillis()) || MonochromeAccess.shouldRemind(context))
            ) {
                showWhenFree(context, lifecycle, sheet, otherSheets, playerSheet, webCheck, enabledState) {
                    scope.launch { promptMutex.withLock { postponeFrida(context) } }
                }
                // A failed first frame must not park the whole reminder loop forever.
                kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                    snapshotFlow { !sheet.isVisible }.first { it }
                }
            }
            delay(5_000L)
        }
    }
}

private suspend fun showWhenFree(
    context: Context,
    lifecycle: Lifecycle,
    sheet: PopupSheetState,
    otherSheets: List<PopupSheetState>,
    playerSheet: BottomSheetState?,
    webCheck: State<WebCheckRunner.Running?>,
    enabled: State<Boolean>,
    onLater: () -> Unit,
) = promptMutex.withLock {
    while (!enabled.value || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
        sheet.isVisible || otherSheets.any { it.isVisible } || webCheck.value != null ||
        playerSheet?.isExpandedOrExpanding == true
    ) delay(250L)

    // Recheck after waiting: a pending Frida notice always has priority.
    when {
        fridaDue(context, System.currentTimeMillis()) -> {
            val shown = sheet.showSupportSheet(onLater)
            if (awaitPresented(sheet)) {
                noteFridaPresented(context)
                MonochromeAccess.deferUntilNextPlay(context)
            } else shown.dismiss()
        }
        MonochromeAccess.shouldRemind(context) -> {
            val shown = sheet.showMonochromeSupportSheet()
            if (awaitPresented(sheet)) MonochromeAccess.noteShown(context)
            else shown.dismiss()
        }
    }
}

private suspend fun awaitPresented(sheet: PopupSheetState): Boolean =
    kotlinx.coroutines.withTimeoutOrNull(5_000L) {
        snapshotFlow { sheet.hasPresentedFrame }.first { it }
    } == true
