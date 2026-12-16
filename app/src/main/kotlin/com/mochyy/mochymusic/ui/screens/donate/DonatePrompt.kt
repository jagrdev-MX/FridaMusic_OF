// Shares the existing support schedule between FridaMusic and Monochrome.

package com.mochyy.mochymusic.ui.screens.donate

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.core.MonochromeAccess
import com.mochyy.mochymusic.constants.DonateFirstPromptShownKey
import com.mochyy.mochymusic.constants.DonateFirstPromptPendingKey
import com.mochyy.mochymusic.constants.DonateOpenPromptAtKey
import com.mochyy.mochymusic.constants.DonatePlaytimeMsKey
import com.mochyy.mochymusic.constants.DonatePromptSlotsKey
import com.mochyy.mochymusic.constants.DonatePromptWindowStartKey
import com.mochyy.mochymusic.constants.LastDonateShownTimeKey
import com.mochyy.mochymusic.ui.component.LocalBottomSheetPageState
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.LocalPlayerBottomSheetState
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.modules.browser.WebCheckRunner
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.settings.modules.ModulesRoute
import com.mochyy.mochymusic.ui.screens.settings.modules.showMonochromeSupportSheet
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

// a new user gets asked once they've listened this long in total
private const val NewUserPlaytimeMs = 5L * 60 * 1000

// playback is counted in steps this long, a pause throws away the step it was in
private const val PlaytimeStepMs = 10_000L

// a song only counts as listened to after this much straight play, so skipping through a queue doesn't
private const val ListenThresholdMs = 30_000L

// each week has one app-open slot and 3 random slots, 4 in all
private const val WindowMs = 7L * 24 * 60 * 60 * 1000
private const val RandomPromptsPerWindow = 3

// nothing comes due in the first hours of a week, so the week's first ask can't follow the last one straight away
private const val WindowLeadInMs = 6L * 60 * 60 * 1000

// two asks never land closer than this, whatever came due
private const val MinGapMs = MonochromeAccess.supportMinGapMs

// let home draw its first frames before a sheet slides over it
private const val AppOpenSettleMs = 2_000L
private val SupportRoutes = setOf(Screens.Home.route, Screens.Library.route, Screens.Search.route, Screens.Settings.route, ModulesRoute)
private val promptMutex = Mutex()

/** place once inside PopupSheetHost's content, enabled = false (setup wizard still up) holds everything */
@Composable
fun DonatePromptScheduler(enabled: Boolean, currentRoute: String?) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sheet = LocalZoomOutOverlayState.current
    val otherSheets = listOf(LocalMenuState.current, LocalBottomSheetPageState.current)
    val isEnabled = rememberUpdatedState(enabled)
    val route = rememberUpdatedState(currentRoute)
    val webCheck = WebCheckRunner.running.collectAsState()
    val playerSheet = LocalPlayerBottomSheetState.current
    val isPlaying = playerConnection?.isPlaying?.collectAsState()
    val scope = rememberCoroutineScope()
    val ask = { scope.launch {
        showWhenFree(context, lifecycle, sheet, otherSheets, route, isEnabled, webCheck, playerSheet, isPlaying)
    } }

    // every time the app comes to the front counts as an open, leaving within the settle time cancels it
    LaunchedEffect(lifecycle) {
        lifecycle.currentStateFlow
            .map { it.isAtLeast(Lifecycle.State.RESUMED) }
            .distinctUntilChanged()
            .collectLatest { onScreen ->
                if (!onScreen) return@collectLatest
                delay(AppOpenSettleMs)
                if (isEnabled.value && dueOnNavigation(context, System.currentTimeMillis())) ask()
            }
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute !in SupportRoutes) return@LaunchedEffect
        delay(400)
        if (isEnabled.value && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            dueOnNavigation(context, System.currentTimeMillis())) ask()
    }

    if (playerConnection == null) return
    LaunchedEffect(playerConnection) {
        val dataStore = context.dataStore
        val initial = dataStore.data.first()
        var newUserDone = initial[DonateFirstPromptShownKey] == true || initial[DonateFirstPromptPendingKey] == true
        var lastCountedId: String? = null

        combine(playerConnection.mediaMetadata, playerConnection.isPlaying) { metadata, playing ->
            metadata?.id.takeIf { playing }
        }.collectLatest { playingId ->
            // restarts on every pause and track change, so only an unbroken stretch of play counts
            if (playingId == null) return@collectLatest
            var playedMs = 0L
            while (!newUserDone || playingId != lastCountedId) {
                delay(PlaytimeStepMs)
                playedMs += PlaytimeStepMs
                if (!isEnabled.value) continue
                val now = System.currentTimeMillis()

                if (!newUserDone) {
                    if (addPlaytime(dataStore, now, PlaytimeStepMs)) {
                        newUserDone = true
                        // this song already got its ask, it shouldn't also count toward a random one
                        lastCountedId = playingId
                        ask()
                    }
                    continue
                }

                if (playedMs < ListenThresholdMs) continue
                lastCountedId = playingId
                if (onSongListened(dataStore, now)) ask()
            }
        }
    }
}

// waits until the app is on screen and no other sheet is up, then asks
private suspend fun showWhenFree(
    context: android.content.Context,
    lifecycle: Lifecycle,
    sheet: PopupSheetState,
    otherSheets: List<PopupSheetState>,
    route: State<String?>,
    enabled: State<Boolean>,
    webCheck: State<WebCheckRunner.Running?>,
    playerSheet: com.mochyy.mochymusic.ui.component.BottomSheetState?,
    isPlaying: State<Boolean>?,
) = promptMutex.withLock {
    lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
    snapshotFlow {
        enabled.value && route.value in SupportRoutes && !sheet.isVisible &&
            otherSheets.none { it.isVisible } && webCheck.value == null &&
            playerSheet?.isExpanded != true && isPlaying?.value != true
    }.first { it }
    val now = System.currentTimeMillis()
    when (MonochromeAccess.nextAutomatic(context, fridaDue(context.dataStore, now)).choice) {
        MonochromeAccess.SupportChoice.Frida -> {
            sheet.showSupportSheet()
            consumeFridaDue(context.dataStore, now)
            MonochromeAccess.noteFridaPromptShown(context)
        }
        MonochromeAccess.SupportChoice.Monochrome -> {
            sheet.showMonochromeSupportSheet()
            MonochromeAccess.noteShown(context)
        }
        MonochromeAccess.SupportChoice.None -> Unit
    }
}

private suspend fun dueOnNavigation(context: android.content.Context, now: Long): Boolean =
    onAppOpened(context.dataStore, now) || onSongListened(context.dataStore, now) ||
        fridaDue(context.dataStore, now) || MonochromeAccess.shouldRemind(context)

/** Read-only view of the real shared schedule for local diagnostics. */
suspend fun supportDiagnostic(context: android.content.Context): String =
    MonochromeAccess.diagnosticSnapshot(context, fridaDue(context.dataStore, System.currentTimeMillis()))

private suspend fun fridaDue(dataStore: DataStore<Preferences>, now: Long): Boolean =
    dataStore.data.first().let { prefs ->
        if (prefs[DonateFirstPromptPendingKey] == true) return@let true
        if (prefs[DonateFirstPromptShownKey] != true || tooSoon(prefs, now)) return@let false
        val start = prefs[DonatePromptWindowStartKey] ?: return@let false
        if (now >= start + WindowMs) return@let false
        (prefs[DonateOpenPromptAtKey]?.takeIf { it > 0 } ?: Long.MAX_VALUE) <= now ||
            prefs[DonatePromptSlotsKey].orEmpty().split(',').mapNotNull { it.toLongOrNull() }.any { it <= now }
    }

/** Consume a scheduled turn only after the sheet has actually been requested. */
private suspend fun consumeFridaDue(dataStore: DataStore<Preferences>, now: Long) {
    dataStore.edit { prefs ->
        if (prefs[DonateFirstPromptPendingKey] == true) {
            prefs[DonateFirstPromptPendingKey] = false
            prefs[DonateFirstPromptShownKey] = true
            startWindow(prefs, now)
        } else {
            if (!weekIsRunning(prefs, now)) return@edit
            val due = prefs[DonateOpenPromptAtKey]?.takeIf { it > 0 } ?: Long.MAX_VALUE
            if (due <= now) prefs[DonateOpenPromptAtKey] = 0L
            else {
                val slots = prefs[DonatePromptSlotsKey].orEmpty().split(',').mapNotNull { it.toLongOrNull() }
                val firstDue = slots.indexOfFirst { it <= now }
                if (firstDue >= 0) prefs[DonatePromptSlotsKey] = slots.filterIndexed { index, _ -> index != firstDue }.joinToString(",")
            }
        }
        prefs[LastDonateShownTimeKey] = now
    }
}

/** adds listening time for a new user, true once they've reached the first ask */
private suspend fun addPlaytime(dataStore: DataStore<Preferences>, now: Long, stepMs: Long): Boolean {
    var show = false
    dataStore.edit { prefs ->
        if (prefs[DonateFirstPromptShownKey] == true || prefs[DonateFirstPromptPendingKey] == true) return@edit
        val played = (prefs[DonatePlaytimeMsKey] ?: 0L) + stepMs
        prefs[DonatePlaytimeMsKey] = played
        if (played < NewUserPlaytimeMs) return@edit
        prefs[DonateFirstPromptPendingKey] = true
        show = true
    }
    return show
}

/** true if this week's app-open ask has come due and nothing was shown too recently */
private suspend fun onAppOpened(dataStore: DataStore<Preferences>, now: Long): Boolean {
    var show = false
    dataStore.edit { prefs ->
        if (!weekIsRunning(prefs, now)) return@edit
        val due = prefs[DonateOpenPromptAtKey] ?: 0L
        if (due == 0L || now < due || tooSoon(prefs, now)) return@edit
        show = true
    }
    return show
}

/** true if one of this week's random slots has come due on a song or suitable navigation */
private suspend fun onSongListened(dataStore: DataStore<Preferences>, now: Long): Boolean {
    var show = false
    dataStore.edit { prefs ->
        if (!weekIsRunning(prefs, now)) return@edit
        val slots = prefs[DonatePromptSlotsKey].orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        val (due, _) = slots.partition { it <= now }
        if (due.isEmpty() || tooSoon(prefs, now)) return@edit
        // several overdue at once (app unused for days) still means one ask, not a burst
        show = true
    }
    return show
}

// false before the first ask, and on the call that had to start a fresh week (its times are still ahead)
private fun weekIsRunning(prefs: MutablePreferences, now: Long): Boolean {
    if (prefs[DonateFirstPromptShownKey] != true) return false
    val weekStart = prefs[DonatePromptWindowStartKey] ?: 0L
    // no open-ask time yet means the install still has the old schedule, so it moves to the weekly one now
    val oldSchedule = prefs[DonateOpenPromptAtKey] == null
    if (weekStart == 0L || now >= weekStart + WindowMs || oldSchedule) {
        // asks left over from a week that ended unused are dropped, not carried over
        startWindow(prefs, now)
        return false
    }
    return true
}

private fun tooSoon(prefs: Preferences, now: Long): Boolean =
    now - (prefs[LastDonateShownTimeKey] ?: 0L) < MinGapMs

private fun startWindow(prefs: MutablePreferences, now: Long) {
    prefs[DonatePromptWindowStartKey] = now
    prefs[DonateOpenPromptAtKey] = randomTimeInWindow(now)
    prefs[DonatePromptSlotsKey] = List(RandomPromptsPerWindow) { randomTimeInWindow(now) }
        .sorted()
        .joinToString(",")
}

private fun randomTimeInWindow(windowStart: Long): Long =
    windowStart + Random.nextLong(WindowLeadInMs, WindowMs)
