package com.mochyy.mochymusic.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import com.mochyy.mochymusic.ui.component.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.CrossmixTestToolsKey
import com.mochyy.mochymusic.constants.ForcePlaybackKey
import com.mochyy.mochymusic.constants.ShowStreamSourceToastKey
import com.mochyy.mochymusic.constants.ForceYtBackdropBlur1500Key
import com.mochyy.mochymusic.constants.HapticFocus
import com.mochyy.mochymusic.constants.HapticFocusKey
import com.mochyy.mochymusic.constants.HapticSensitivity
import com.mochyy.mochymusic.constants.MusicHapticsEnabledKey
import com.mochyy.mochymusic.constants.MusicHapticsSensitivityKey
import com.mochyy.mochymusic.constants.SetupCompletedKey
import com.mochyy.mochymusic.ui.component.SettingsGroup
import com.mochyy.mochymusic.ui.component.SettingsGroupStyle
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.constants.SimulateForkKey
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.core.MonochromeAccess
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.screens.donate.showSupportSheet
import com.mochyy.mochymusic.ui.screens.settings.modules.showMonochromeSupportSheet
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExperimentalSettingsScreen(navController: NavController) {
    val (musicHapticsEnabled, onMusicHapticsEnabledChange) = rememberPreference(MusicHapticsEnabledKey, defaultValue = false)
    val (musicHapticsSensitivity, onMusicHapticsSensitivityChange) = rememberEnumPreference(MusicHapticsSensitivityKey, defaultValue = HapticSensitivity.MEDIUM)
    val (hapticFocus, onHapticFocusChange) = rememberEnumPreference(HapticFocusKey, defaultValue = HapticFocus.VIBE)
    val (showBigDiscStyles, onShowBigDiscStylesChange) = rememberPreference(
        com.mochyy.mochymusic.constants.ShowBigDiscStylesKey,
        defaultValue = false,
    )
    val (forceRecap, onForceRecapChange) = rememberPreference(
        com.mochyy.mochymusic.constants.ForceMonthlyRecapKey,
        defaultValue = false,
    )
    val (forceYtBackdropBlur1500, onForceYtBackdropBlur1500Change) = rememberPreference(
        ForceYtBackdropBlur1500Key,
        defaultValue = false,
    )

    val (crossmixTestTools, onCrossmixTestToolsChange) = rememberPreference(
        CrossmixTestToolsKey,
        defaultValue = false,
    )
    val crossmixTools = crossmixTestItems(isVisible = crossmixTestTools)
    val (sourceBanner, onSourceBannerChange) = rememberPreference(ShowStreamSourceToastKey, defaultValue = false)
    val (forcePlayback, onForcePlaybackChange) = rememberPreference(ForcePlaybackKey, defaultValue = false)
    val (simulateFork, onSimulateForkChange) = rememberPreference(SimulateForkKey, defaultValue = false)
    val (streamBackend, onStreamBackendChange) = rememberEnumPreference(
        com.mochyy.mochymusic.constants.StreamBackendKey,
        defaultValue = com.mochyy.mochymusic.constants.StreamBackend.INNERTUBEX,
    )
    val streamBackendTitle = stringResource(R.string.experimental_stream_backend)
    // off by default: the whole app stays upright until the wide layout is ready
    val (landscapeUnlocked, onLandscapeUnlockedChange) = rememberPreference(
        com.mochyy.mochymusic.constants.LandscapeUnlockedKey,
        defaultValue = false,
    )
    val unlockLandscapeTitle = stringResource(R.string.experimental_unlock_landscape)

    val context = LocalContext.current
    val diagnosticOverlay = LocalZoomOutOverlayState.current
    val localDevelopment = BuildConfig.FRIDA_DISTRIBUTION == "local"
    val diagnosticIcon = if (localDevelopment) painterResource(R.drawable.info) else null
    val supportSimulation = remember { MonochromeAccess.SupportSimulation() }
    var simulationRevision by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val simulationText = remember(simulationRevision) { supportSimulation.snapshot() }
    var supportSnapshot by remember { mutableStateOf(MonochromeAccess.diagnosticSnapshot(context)) }
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(localDevelopment) {
        if (localDevelopment) supportSnapshot = com.mochyy.mochymusic.ui.screens.donate.supportDiagnostic(context)
    }
    var showRewarp by remember { mutableStateOf(false) }

    SubSettingsScaffold(
        title = stringResource(R.string.experimental_settings_title),
        onBack = { navController.navigateUp() },
    ) {
            SettingsGroup(
                style = SettingsGroupStyle.Grouped,
                items = buildList {
                    add(
                        SettingsItem(
                            title = { Text(unlockLandscapeTitle) },
                            highlightKey = unlockLandscapeTitle,
                            icon = painterResource(R.drawable.screen_rotation),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { onLandscapeUnlockedChange(!landscapeUnlocked) },
                            trailingContent = {
                                AppSwitch(checked = landscapeUnlocked, onCheckedChange = onLandscapeUnlockedChange)
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_import_sync_title)) },
                            highlightKey = "Import & sync",
                            icon = painterResource(R.drawable.sync),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { navController.navigate(com.mochyy.mochymusic.ui.screens.settings.importsync.ImportSyncRoute) }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_crossmix_tools_title)) },
                            highlightKey = "Crossmix test tools",
                            icon = painterResource(R.drawable.graphic_eq),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { onCrossmixTestToolsChange(!crossmixTestTools) },
                            trailingContent = {
                                AppSwitch(
                                    checked = crossmixTestTools,
                                    onCheckedChange = onCrossmixTestToolsChange,
                                )
                            }
                        )
                    )
                    crossmixTools.forEach { add(it.copy(isSubOption = true)) }
                    if (localDevelopment) {
                        add(SettingsItem(
                            title = { Text("Pruebas de avisos") },
                            highlightKey = "Pruebas de avisos",
                            icon = diagnosticIcon,
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                        ))
                        fun tool(label: String, action: () -> Unit) {
                            add(SettingsItem(
                                title = { Text(label) }, highlightKey = label,
                                icon = diagnosticIcon,
                                iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                                onClick = action,
                                isSubOption = true,
                            ))
                        }
                        tool("Mostrar popup de Frida Compras") { diagnosticOverlay.showSupportSheet() }
                        tool("Mostrar popup de Monochrome") { diagnosticOverlay.showMonochromeSupportSheet() }
                        tool("Simular 10 canciones") { supportSimulation.tenPlays(); simulationRevision++ }
                        tool("Simular 2 descargas individuales") { supportSimulation.twoDownloads(); simulationRevision++ }
                        tool("Simular lote de descargas") { supportSimulation.downloadBatch(); simulationRevision++ }
                        tool("Simular ambos avisos (prioridad Frida)") { supportSimulation.bothPending(); simulationRevision++ }
                        tool("Estado de avisos (actualizar)") {
                            coroutineScope.launch {
                                supportSnapshot = com.mochyy.mochymusic.ui.screens.donate.supportDiagnostic(context)
                            }
                        }
                        tool("Restablecer simulación") { supportSimulation.reset(); simulationRevision++ }
                        add(SettingsItem(
                            title = { Text("Diagnóstico aislado de avisos") },
                            highlightKey = "Diagnóstico aislado de avisos",
                            description = {
                                Text("Real: $supportSnapshot\nSimulación: $simulationText. No modifica el programador.")
                            },
                            icon = diagnosticIcon,
                            isSubOption = true,
                        ))
                    }
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_show_stream_source_title)) },
                            highlightKey = "Show where songs play from",
                            icon = painterResource(R.drawable.info),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { onSourceBannerChange(!sourceBanner) },
                            trailingContent = {
                                AppSwitch(checked = sourceBanner, onCheckedChange = onSourceBannerChange)
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(streamBackendTitle) },
                            highlightKey = streamBackendTitle,
                            description = {
                                Text(
                                    stringResource(
                                        when (streamBackend) {
                                            com.mochyy.mochymusic.constants.StreamBackend.INNERTUBEX -> R.string.experimental_stream_backend_innertubex
                                            com.mochyy.mochymusic.constants.StreamBackend.CLASSIC -> R.string.experimental_stream_backend_classic
                                        }
                                    )
                                )
                            },
                            icon = painterResource(R.drawable.key),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = {
                                onStreamBackendChange(
                                    when (streamBackend) {
                                        com.mochyy.mochymusic.constants.StreamBackend.INNERTUBEX -> com.mochyy.mochymusic.constants.StreamBackend.CLASSIC
                                        com.mochyy.mochymusic.constants.StreamBackend.CLASSIC -> com.mochyy.mochymusic.constants.StreamBackend.INNERTUBEX
                                    }
                                )
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_force_playback_title)) },
                            highlightKey = "Force playback",
                            icon = painterResource(R.drawable.play),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { onForcePlaybackChange(!forcePlayback) },
                            trailingContent = {
                                AppSwitch(checked = forcePlayback, onCheckedChange = onForcePlaybackChange)
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_simulate_fork_title)) },
                            highlightKey = "Pretend to be a fork",
                            icon = painterResource(R.drawable.lock),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { onSimulateForkChange(!simulateFork) },
                            trailingContent = {
                                AppSwitch(checked = simulateFork, onCheckedChange = onSimulateForkChange)
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_force_yt_blur_title)) },
                            highlightKey = "Force 1500 px YouTube blur",
                            icon = painterResource(R.drawable.tune),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { onForceYtBackdropBlur1500Change(!forceYtBackdropBlur1500) },
                            trailingContent = {
                                AppSwitch(
                                    checked = forceYtBackdropBlur1500,
                                    onCheckedChange = onForceYtBackdropBlur1500Change,
                                )
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_force_recap_title)) },
                            highlightKey = "Force show monthly recap",
                            icon = painterResource(R.drawable.history),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { onForceRecapChange(!forceRecap) },
                            trailingContent = {
                                AppSwitch(
                                    checked = forceRecap,
                                    onCheckedChange = onForceRecapChange,
                                )
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_rewarp_title)) },
                            highlightKey = "Rewarp",
                            icon = painterResource(R.drawable.ic_mochy_mark),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { showRewarp = true },
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_big_disc_title)) },
                            highlightKey = "Big disc cover styles",
                            icon = painterResource(R.drawable.album),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { onShowBigDiscStylesChange(!showBigDiscStyles) },
                            trailingContent = {
                                AppSwitch(
                                    checked = showBigDiscStyles,
                                    onCheckedChange = onShowBigDiscStylesChange,
                                )
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_music_haptics_title)) },
                            highlightKey = "Music haptics",
                            icon = painterResource(R.drawable.music_note),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { onMusicHapticsEnabledChange(!musicHapticsEnabled) },
                            trailingContent = {
                                AppSwitch(checked = musicHapticsEnabled, onCheckedChange = onMusicHapticsEnabledChange)
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_haptic_sensitivity_title)) },
                            description = {
                                Text(
                                    when (musicHapticsSensitivity) {
                                        HapticSensitivity.LOW -> stringResource(R.string.experimental_haptic_sensitivity_low)
                                        HapticSensitivity.MEDIUM -> stringResource(R.string.experimental_haptic_sensitivity_medium)
                                        HapticSensitivity.HIGH -> stringResource(R.string.experimental_haptic_sensitivity_high)
                                    }
                                )
                            },
                            icon = painterResource(R.drawable.sliders),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            enabled = musicHapticsEnabled,
                            onClick = {
                                onMusicHapticsSensitivityChange(
                                    when (musicHapticsSensitivity) {
                                        HapticSensitivity.LOW -> HapticSensitivity.MEDIUM
                                        HapticSensitivity.MEDIUM -> HapticSensitivity.HIGH
                                        HapticSensitivity.HIGH -> HapticSensitivity.LOW
                                    }
                                )
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_haptic_focus_title)) },
                            description = {
                                Text(
                                    when (hapticFocus) {
                                        HapticFocus.BALANCE -> stringResource(R.string.experimental_haptic_focus_balance)
                                        HapticFocus.VOCAL -> stringResource(R.string.experimental_haptic_focus_vocal)
                                        HapticFocus.VIBE -> stringResource(R.string.experimental_haptic_focus_vibe)
                                        HapticFocus.BASS -> stringResource(R.string.experimental_haptic_focus_bass)
                                    }
                                )
                            },
                            icon = painterResource(R.drawable.equalizer),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            enabled = musicHapticsEnabled,
                            onClick = {
                                onHapticFocusChange(
                                    when (hapticFocus) {
                                        HapticFocus.BALANCE -> HapticFocus.VOCAL
                                        HapticFocus.VOCAL -> HapticFocus.VIBE
                                        HapticFocus.VIBE -> HapticFocus.BASS
                                        HapticFocus.BASS -> HapticFocus.BALANCE
                                    }
                                )
                            }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_cipher_title)) },
                            highlightKey = "Cipher",
                            icon = painterResource(R.drawable.key),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { navController.navigate("cipher_settings") }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_playback_diagnostics_title)) },
                            highlightKey = "Playback diagnostics",
                            icon = painterResource(R.drawable.info),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = { navController.navigate("playback_diagnostics") }
                        )
                    )
                    add(
                        SettingsItem(
                            title = { Text(stringResource(R.string.experimental_repeat_setup_title)) },
                            highlightKey = "Repeat initial setup",
                            icon = painterResource(R.drawable.restore),
                            iconShape = com.mochyy.mochymusic.ui.theme.CircleShape,
                            onClick = {
                                coroutineScope.launch {
                                    context.dataStore.updateData { prefs ->
                                        prefs.toMutablePreferences().apply {
                                            set(SetupCompletedKey, false)
                                        }
                                    }
                                }
                            }
                        )
                    )
                }
            )
    }

    if (showRewarp) {
        com.mochyy.mochymusic.ui.screens.recap.RewarpStoryHost(onClosed = { showRewarp = false }, anytime = true)
    }
}
