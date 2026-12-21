package com.mochyy.mochymusic.ui.screens.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.DontSkipOnFailureKey
import com.mochyy.mochymusic.constants.MixWithOtherAppsKey
import com.mochyy.mochymusic.constants.PauseOnMute
import com.mochyy.mochymusic.constants.PersistentQueueKey
import com.mochyy.mochymusic.constants.PersistentShuffleAcrossQueuesKey
import com.mochyy.mochymusic.constants.PreviousHoldSpeedKey
import com.mochyy.mochymusic.constants.NextHoldSpeedKey
import com.mochyy.mochymusic.constants.ResumeOnBluetoothConnectKey
import com.mochyy.mochymusic.constants.SkipSilenceKey
import com.mochyy.mochymusic.constants.StopPlaybackOnTaskRemovedKey
import com.mochyy.mochymusic.constants.StreamFailureTimeoutKey
import com.mochyy.mochymusic.ui.component.DefaultPlayerSeekBarSlider
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.component.SubSettingsSearchBar
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.player.HoldFastFactor
import com.mochyy.mochymusic.ui.player.HoldSlowFactor
import com.mochyy.mochymusic.ui.player.holdSpeedLabel
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.constants.*
import kotlin.math.roundToInt

const val PlaybackSettingsRoute = "playback_settings"

// settings > playback: how music keeps going, shares the speaker, and what happens when a song won't load
@Composable
fun PlaybackSettingsScreen(navController: NavController) {
    var query by remember { mutableStateOf("") }

    SubSettingsScaffold(
        title = stringResource(R.string.settings_playback_category),
        onBack = { navController.navigateUp() },
        searchBar = { SubSettingsSearchBar(query = query, onQueryChange = { query = it }) },
    ) {
        SettingsSection(stringResource(R.string.settings_section_listening), listeningItems().matching(query))
        SettingsSection(stringResource(R.string.frida_preload_title), preloadItems().matching(query))
        SettingsSection(stringResource(R.string.settings_section_failures), failureItems().matching(query))
        SettingsSection(stringResource(R.string.settings_related), relatedItems(navController).matching(query))
        Spacer(Modifier.height(140.dp))
    }
}

@Composable
private fun preloadItems(): List<SettingsItem> {
    val (enabled, setEnabled) = rememberPreference(PreloadNextSongEnabledKey, true)
    val (wifiOnly, setWifiOnly) = rememberPreference(PreloadWifiOnlyKey, false)
    val (modules, setModules) = rememberPreference(PreloadModulesKey, true)
    val (wifi, setWifi) = rememberPreference(PreloadWholeWifiKey, true)
    val (mobile, setMobile) = rememberPreference(PreloadWholeMobileKey, false)
    val (wifiSongs, setWifiSongs) = rememberPreference(PreloadAheadWifiKey, 1)
    val (mobileSongs, setMobileSongs) = rememberPreference(PreloadAheadMobileKey, 1)
    val (wifiSeconds, setWifiSeconds) = rememberPreference(PreloadSecondsWifiKey, 20)
    val (mobileSeconds, setMobileSeconds) = rememberPreference(PreloadSecondsMobileKey, 10)
    val (debug, setDebug) = rememberPreference(PreloadDebugKey, false)
    return buildList {
        add(switchItem(key = "Preload enabled", title = stringResource(R.string.frida_preload_enabled),
            description = stringResource(R.string.frida_preload_hint),
            icon = painterResource(R.drawable.download), checked = enabled, onCheckedChange = setEnabled))
        add(switchItem(key = "Preload wifi only", title = stringResource(R.string.frida_preload_wifi_only),
            icon = painterResource(R.drawable.download), checked = wifiOnly, onCheckedChange = setWifiOnly))
        add(switchItem(key = "Preload modules", title = stringResource(R.string.frida_preload_modules),
            icon = painterResource(R.drawable.download), checked = modules, onCheckedChange = setModules))
        add(switchItem(key = "Preload whole wifi", title = stringResource(R.string.frida_preload_whole_wifi),
            icon = painterResource(R.drawable.download), checked = wifi, onCheckedChange = setWifi))
        add(switchItem(key = "Preload whole mobile", title = stringResource(R.string.frida_preload_whole_mobile),
            icon = painterResource(R.drawable.download), checked = mobile, onCheckedChange = setMobile))
        add(preloadAmountItem(stringResource(R.string.frida_preload_songs_wifi), wifiSongs, false, setWifiSongs))
        add(preloadAmountItem(stringResource(R.string.frida_preload_seconds_wifi), wifiSeconds, true, setWifiSeconds))
        add(preloadAmountItem(stringResource(R.string.frida_preload_songs_mobile), mobileSongs, false, setMobileSongs))
        add(preloadAmountItem(stringResource(R.string.frida_preload_seconds_mobile), mobileSeconds, true, setMobileSeconds))
        if (com.mochyy.mochymusic.BuildConfig.FRIDA_DISTRIBUTION == "local") {
            add(switchItem(key = "Preload diagnostics", title = stringResource(R.string.frida_preload_debug),
                icon = painterResource(R.drawable.info), checked = debug, onCheckedChange = setDebug))
        }
    }
}

@Composable
private fun preloadAmountItem(label: String, amount: Int, seconds: Boolean, change: (Int) -> Unit): SettingsItem {
    val min = if (seconds) PreloadSecondsMin else 1
    val max = if (seconds) PreloadSecondsMax else PreloadAheadMax
    val step = if (seconds) 5 else 1
    return SettingsItem(
        title = { Text("$label: ${amount.coerceIn(min, max)}") },
        highlightKey = label,
        searchText = label,
        icon = painterResource(R.drawable.queue_music),
        iconShape = CircleShape,
        description = {
            DefaultPlayerSeekBarSlider(
                value = amount.coerceIn(min, max).toFloat(),
                onValueChange = { change(((it / step).roundToInt() * step).coerceIn(min, max)) },
                valueRange = min.toFloat()..max.toFloat(),
                steps = (max - min) / step - 1,
                modifier = Modifier.padding(top = 8.dp),
            )
        },
    )
}

@Composable
private fun listeningItems(): List<SettingsItem> {
    val (stopOnTaskRemoved, onStopOnTaskRemoved) = rememberPreference(StopPlaybackOnTaskRemovedKey, defaultValue = false)
    val (mixWithOtherApps, onMixWithOtherAppsChange) = rememberPreference(MixWithOtherAppsKey, defaultValue = false)
    val (resumeOnBluetooth, onResumeOnBluetoothChange) = rememberPreference(ResumeOnBluetoothConnectKey, defaultValue = false)
    val (pauseOnMute, onPauseOnMuteChange) = rememberPreference(PauseOnMute, defaultValue = false)
    val (persistentQueue, onPersistentQueueChange) = rememberPreference(PersistentQueueKey, defaultValue = true)
    val (persistentShuffle, onPersistentShuffleChange) = rememberPreference(PersistentShuffleAcrossQueuesKey, defaultValue = true)
    val (skipSilence, onSkipSilenceChange) = rememberPreference(SkipSilenceKey, defaultValue = false)
    val (previousSpeed, setPreviousSpeed) = rememberPreference(PreviousHoldSpeedKey, HoldSlowFactor)
    val (nextSpeed, setNextSpeed) = rememberPreference(NextHoldSpeedKey, HoldFastFactor)
    var editingPrevious by remember { mutableStateOf<Boolean?>(null) }
    val options = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)
    editingPrevious?.let { previous ->
        AlertDialog(
            onDismissRequest = { editingPrevious = null },
            title = { Text(stringResource(if (previous) R.string.playback_hold_previous else R.string.playback_hold_next)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    options.forEach { speed ->
                        TextButton(
                            onClick = {
                                if (previous) setPreviousSpeed(speed) else setNextSpeed(speed)
                                editingPrevious = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            RadioButton(selected = speed == (if (previous) previousSpeed else nextSpeed), onClick = null)
                            Text(holdSpeedLabel(speed), modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingPrevious = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
    return listOf(
        switchItem(
            key = "Keep playing even when closed",
            title = stringResource(R.string.playback_keep_playing),
            icon = painterResource(R.drawable.clear_all),
            checked = !stopOnTaskRemoved,
            onCheckedChange = { onStopOnTaskRemoved(!it) },
        ),
        switchItem(
            key = "Play alongside other apps",
            title = stringResource(R.string.playback_mix_other_apps),
            icon = painterResource(R.drawable.volume_up),
            checked = mixWithOtherApps,
            onCheckedChange = onMixWithOtherAppsChange,
        ),
        switchItem(
            key = "Resume on Bluetooth connection",
            title = stringResource(R.string.playback_resume_bluetooth),
            icon = painterResource(R.drawable.bluetooth),
            checked = resumeOnBluetooth,
            onCheckedChange = onResumeOnBluetoothChange,
        ),
        switchItem(
            key = "Pause when muted",
            title = stringResource(R.string.pause_music_when_media_is_muted),
            icon = painterResource(R.drawable.volume_off),
            checked = pauseOnMute,
            onCheckedChange = onPauseOnMuteChange,
        ),
        switchItem(
            key = "Persistent queue",
            title = stringResource(R.string.persistent_queue_title),
            description = stringResource(R.string.persistent_queue_description),
            icon = painterResource(R.drawable.cached),
            checked = persistentQueue,
            onCheckedChange = onPersistentQueueChange,
        ),
        // shuffle stays on from one playlist to the next, like spotify, until it's turned off
        switchItem(
            key = "Keep shuffle on",
            title = stringResource(R.string.settings_persistent_shuffle),
            icon = painterResource(R.drawable.shuffle),
            checked = persistentShuffle,
            onCheckedChange = onPersistentShuffleChange,
        ),
        switchItem(
            key = "Skip Silence",
            title = stringResource(R.string.playback_skip_silence),
            icon = painterResource(R.drawable.skip_next),
            checked = skipSilence,
            onCheckedChange = onSkipSilenceChange,
        ),
        SettingsItem(
            title = { ValueTitle(stringResource(R.string.playback_hold_previous), holdSpeedLabel(previousSpeed)) },
            description = { Text(stringResource(R.string.playback_hold_description)) },
            highlightKey = "Previous arrow hold speed",
            searchText = stringResource(R.string.playback_hold_previous),
            icon = painterResource(R.drawable.skip_previous),
            iconShape = CircleShape,
            onClick = { editingPrevious = true },
        ),
        SettingsItem(
            title = { ValueTitle(stringResource(R.string.playback_hold_next), holdSpeedLabel(nextSpeed)) },
            description = { Text(stringResource(R.string.playback_hold_description)) },
            highlightKey = "Next arrow hold speed",
            searchText = stringResource(R.string.playback_hold_next),
            icon = painterResource(R.drawable.skip_next),
            iconShape = CircleShape,
            onClick = { editingPrevious = false },
        ),
    )
}

@Composable
private fun failureItems(): List<SettingsItem> {
    val (dontSkipOnFailure, onDontSkipOnFailureChange) = rememberPreference(DontSkipOnFailureKey, defaultValue = false)
    val (failureTimeout, onFailureTimeoutChange) = rememberPreference(StreamFailureTimeoutKey, defaultValue = 6)
    return listOf(
        switchItem(
            key = "Don't skip on failure",
            title = stringResource(R.string.settings_dont_skip_failure),
            icon = painterResource(R.drawable.skip_next),
            checked = dontSkipOnFailure,
            onCheckedChange = onDontSkipOnFailureChange,
        ),
        SettingsItem(
            title = { ValueTitle(stringResource(R.string.settings_skip_timeout), stringResource(R.string.settings_seconds_short, failureTimeout)) },
            highlightKey = "Skip timeout failure",
            searchText = stringResource(R.string.settings_skip_timeout),
            description = {
                DefaultPlayerSeekBarSlider(
                    value = failureTimeout.toFloat(),
                    onValueChange = { onFailureTimeoutChange(it.toInt()) },
                    valueRange = 5f..20f,
                    steps = 14,
                    modifier = Modifier.padding(top = 8.dp),
                )
            },
            icon = painterResource(R.drawable.speed),
            iconShape = CircleShape,
            isVisible = !dontSkipOnFailure,
            isSubOption = true,
        ),
    )
}

// the sound side of playback lives in audio lab, these take people there
@Composable
private fun relatedItems(navController: NavController): List<SettingsItem> = listOf(
    linkItem(
        key = "Transition crossfade",
        title = stringResource(R.string.transition_title),
        icon = painterResource(R.drawable.linear_scale),
        onClick = { navController.navigate("crossmix_settings") },
    ),
    linkItem(
        key = "Audio Pass output usb dac",
        title = stringResource(R.string.audiopass_hub_title),
        icon = rememberVectorPainter(Icons.Rounded.GraphicEq),
        onClick = { navController.navigate("audio_pass") },
    ),
)
