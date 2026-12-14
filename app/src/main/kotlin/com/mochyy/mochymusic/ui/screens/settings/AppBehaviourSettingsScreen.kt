package com.mochyy.mochymusic.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.core.FridaDistribution
import com.mochyy.mochymusic.constants.AlbumsFromLikedSongsKey
import com.mochyy.mochymusic.constants.DataSaverKey
import com.mochyy.mochymusic.constants.DataSaverMobileOnlyKey
import com.mochyy.mochymusic.constants.DisableAiFilterKey
import com.mochyy.mochymusic.constants.HideUpdateNoticeKey
import com.mochyy.mochymusic.constants.FullHapticsKey
import com.mochyy.mochymusic.constants.FullHapticsStrengthKey
import com.mochyy.mochymusic.constants.KeepScreenOn
import com.mochyy.mochymusic.constants.KeepScreenOnAlwaysKey
import com.mochyy.mochymusic.constants.KeepScreenOnLyricsKey
import com.mochyy.mochymusic.constants.KeepScreenOnMusicKey
import com.mochyy.mochymusic.constants.KeepScreenOnVideoKey
import com.mochyy.mochymusic.constants.LarpLevelKey
import com.mochyy.mochymusic.constants.LarpModeKey
import com.mochyy.mochymusic.constants.LocalSongAutoMetadataKey
import com.mochyy.mochymusic.constants.LyricsOrderOverrideKey
import com.mochyy.mochymusic.constants.LyricsProviderOrderKey
import com.mochyy.mochymusic.constants.PreferredLyricsProvider
import com.mochyy.mochymusic.constants.PreferredLyricsProviderKey
import com.mochyy.mochymusic.constants.OfflineModeKey
import com.mochyy.mochymusic.constants.PauseSearchHistoryKey
import com.mochyy.mochymusic.constants.ProxyEnabledKey
import com.mochyy.mochymusic.constants.ProxyUrlKey
import com.mochyy.mochymusic.constants.SYSTEM_DEFAULT
import com.mochyy.mochymusic.constants.YtReportPlaysKey
import com.mochyy.mochymusic.core.updater.saveUpdateNotificationsSetting
import com.mochyy.mochymusic.i18n.AppLanguage
import com.mochyy.mochymusic.i18n.activityOrNull
import com.mochyy.mochymusic.lyrics.LyricsProviderRegistry
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.DefaultPlayerSeekBarSlider
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.hapticStrengthLevel
import com.mochyy.mochymusic.ui.component.hapticStrengthLevels
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.component.SubSettingsSearchBar
import com.mochyy.mochymusic.ui.player.LarpLevel
import com.mochyy.mochymusic.utils.AiMusicFilter
import com.mochyy.mochymusic.utils.AppProxy
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// settings > app behaviour: the app itself, its network and your library; playback and the player's looks have their own pages now
@Composable
fun AppBehaviourSettingsScreen(navController: NavController) {
    var query by remember { mutableStateOf("") }

    SubSettingsScaffold(
        title = stringResource(R.string.settings_app_behaviour),
        onBack = { navController.navigateUp() },
        searchBar = { SubSettingsSearchBar(query = query, onQueryChange = { query = it }) },
    ) {
        // larpaspriority
        SettingsSection(title = null, items = larpItems().matching(query))
        SettingsSection(stringResource(R.string.general_app_settings), generalItems().matching(query))
        SettingsSection(stringResource(R.string.settings_section_network), networkItems(navController).matching(query))
        SettingsSection(stringResource(R.string.settings_section_library_privacy), libraryItems().matching(query))
        SettingsSection(stringResource(R.string.settings_screen_awake_section), keepAwakeItems().matching(query))
        SettingsSection(stringResource(R.string.settings_section_recommendations), recommendationItems().matching(query))
        SettingsSection(stringResource(R.string.settings_section_lyrics), lyricsItems().matching(query))
        SettingsSection(stringResource(R.string.settings_related), relatedItems(navController).matching(query))
        Spacer(Modifier.height(140.dp))
    }
}

// there's no limit to the larp
@Composable
private fun larpItems(): List<SettingsItem> {
    val (larping, setLarping) = rememberPreference(LarpModeKey, defaultValue = false)
    val (level, setLevel) = rememberEnumPreference(LarpLevelKey, defaultValue = LarpLevel.MAXXING)
    val overlay = LocalZoomOutOverlayState.current
    // the design's plain circle, nothing drawn in it
    val blank = remember { ColorPainter(Color.Transparent) }
    val openSheet = {
        overlay.showLarpSheet(current = level) { picked ->
            setLevel(picked)
            setLarping(true)
        }
    }
    val title = stringResource(R.string.larp_mode)
    return listOf(
        // the row opens the sheet to change level too, the switch only turns it off without asking
        SettingsItem(
            title = { Text(title) },
            highlightKey = "Larp mode",
            searchText = title,
            descriptionText = if (larping) stringResource(level.title) else null,
            icon = blank,
            iconShape = CircleShape,
            onClick = openSheet,
            trailingContent = {
                AppSwitch(checked = larping, onCheckedChange = { on -> if (on) openSheet() else setLarping(false) })
            },
        ),
    )
}

@Composable
private fun generalItems(): List<SettingsItem> {
    val context = LocalContext.current
    val (fullHaptics, setFullHaptics) = rememberPreference(FullHapticsKey, defaultValue = true)
    val (hapticStrength, setHapticStrength) = rememberPreference(FullHapticsStrengthKey, defaultValue = 50)
    val strengthLevel = hapticStrengthLevel(hapticStrength)
    val (noticeHidden, onNoticeHidden) = rememberPreference(HideUpdateNoticeKey, defaultValue = false)
    // the launch check's notification reads its own switch, so it follows this one too
    val setNoticeHidden = { hidden: Boolean ->
        onNoticeHidden(hidden)
        saveUpdateNotificationsSetting(context, !hidden)
    }
    return listOf(
        languageItem(),
        switchItem(
            key = "Full Haptics",
            title = stringResource(R.string.full_haptics_title),
            description = stringResource(R.string.full_haptics_description) + "\n" + stringResource(R.string.full_haptics_notice),
            icon = painterResource(R.drawable.tune),
            checked = fullHaptics,
            onCheckedChange = setFullHaptics,
        ),
        SettingsItem(
            title = { Text(stringResource(R.string.full_haptics_strength) + " · $strengthLevel%") },
            highlightKey = "Haptic strength",
            searchText = stringResource(R.string.full_haptics_strength),
            description = {
                DefaultPlayerSeekBarSlider(
                    value = hapticStrengthLevels.indexOf(strengthLevel).toFloat(),
                    onValueChange = { setHapticStrength(hapticStrengthLevels[it.roundToInt().coerceIn(0, hapticStrengthLevels.lastIndex)]) },
                    valueRange = 0f..hapticStrengthLevels.lastIndex.toFloat(),
                    steps = hapticStrengthLevels.size - 2,
                    modifier = Modifier,
                )
            },
            icon = painterResource(R.drawable.tune),
            iconShape = CircleShape,
            isVisible = fullHaptics,
            isSubOption = true,
        ),
    ) + if (FridaDistribution.externalUpdates) listOf(switchItem(
            key = "Disable App Updates notice",
            title = stringResource(R.string.settings_updates_notice),
            icon = painterResource(R.drawable.update),
            checked = noticeHidden,
            onCheckedChange = setNoticeHidden,
        )) else emptyList()
}

@Composable
private fun keepAwakeItems(): List<SettingsItem> {
    val (enabled, setEnabled) = rememberPreference(KeepScreenOn, defaultValue = false)
    val (music, setMusic) = rememberPreference(KeepScreenOnMusicKey, defaultValue = true)
    val (video, setVideo) = rememberPreference(KeepScreenOnVideoKey, defaultValue = true)
    val (lyrics, setLyrics) = rememberPreference(KeepScreenOnLyricsKey, defaultValue = true)
    val (always, setAlways) = rememberPreference(KeepScreenOnAlwaysKey, defaultValue = true)
    return listOf(
        switchItem(
            key = "Keep screen on",
            title = stringResource(R.string.menu_keep_screen_on),
            icon = painterResource(R.drawable.lock_open),
            checked = enabled,
            onCheckedChange = setEnabled,
        ),
        switchItem(
            key = "Keep awake with music",
            title = stringResource(R.string.settings_awake_music),
            icon = painterResource(R.drawable.music_note),
            checked = music,
            onCheckedChange = { setMusic(it); if (!it) setAlways(false) },
            subOptionOf = enabled,
        ),
        switchItem(
            key = "Keep awake with video",
            title = stringResource(R.string.settings_awake_video),
            icon = painterResource(R.drawable.slow_motion_video),
            checked = video,
            onCheckedChange = { setVideo(it); if (!it) setAlways(false) },
            subOptionOf = enabled,
        ),
        switchItem(
            key = "Keep awake with lyrics",
            title = stringResource(R.string.settings_awake_lyrics),
            icon = painterResource(R.drawable.lyrics),
            checked = lyrics,
            onCheckedChange = { setLyrics(it); if (!it) setAlways(false) },
            subOptionOf = enabled,
        ),
        switchItem(
            key = "Keep awake always",
            title = stringResource(R.string.settings_awake_always),
            icon = painterResource(R.drawable.fullscreen),
            checked = always,
            onCheckedChange = { on ->
                if (on) {
                    setMusic(true)
                    setVideo(true)
                    setLyrics(true)
                }
                setAlways(on)
            },
            subOptionOf = enabled,
        ),
    )
}

// the app's own language, apart from the phone's; android 13+ keeps it in the system's per-app setting too
@Composable
private fun languageItem(): SettingsItem {
    val overlay = LocalZoomOutOverlayState.current
    val context = LocalContext.current
    val activity = remember(context) { context.activityOrNull() }
    val language = remember(context) { AppLanguage.selection(context) }
    val languageName = if (language == SYSTEM_DEFAULT) stringResource(R.string.system_default) else appLanguageNativeName(language)
    val failure = stringResource(R.string.app_language_update_failed)
    val scope = rememberCoroutineScope()
    val pick = { tag: String ->
        if (tag != language && activity != null) {
            scope.launch {
                try {
                    AppLanguage.select(activity, tag)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Toast.makeText(context, failure, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    return SettingsItem(
        title = { Text(stringResource(R.string.app_language)) },
        highlightKey = "App language",
        descriptionText = languageName,
        searchText = stringResource(R.string.app_language),
        icon = painterResource(R.drawable.translate),
        iconShape = CircleShape,
        enabled = activity != null,
        onClick = { overlay.showAppLanguageSheet(selected = language, onSelect = { pick(it) }) },
    )
}

@Composable
private fun networkItems(navController: NavController): List<SettingsItem> {
    val (offlineMode, onOfflineModeChange) = rememberPreference(OfflineModeKey, defaultValue = false)
    val (dataSaver, onDataSaverChange) = rememberPreference(DataSaverKey, defaultValue = false)
    val (dataSaverMobileOnly, onDataSaverMobileOnlyChange) = rememberPreference(DataSaverMobileOnlyKey, defaultValue = true)
    val (proxyOn) = rememberPreference(ProxyEnabledKey, defaultValue = false)
    val (proxyAddress) = rememberPreference(ProxyUrlKey, defaultValue = "")
    return listOf(
        switchItem(
            key = "Offline mode",
            title = stringResource(R.string.settings_offline_mode),
            icon = painterResource(R.drawable.download),
            checked = offlineMode,
            onCheckedChange = onOfflineModeChange,
        ),
        // lighter streams and still covers, for metered plans; the second switch decides whether wi-fi counts too
        switchItem(
            key = "Data saver",
            title = stringResource(R.string.settings_data_saver),
            icon = rememberVectorPainter(Icons.Rounded.DataSaverOn),
            checked = dataSaver,
            onCheckedChange = onDataSaverChange,
        ),
        switchItem(
            key = "Data saver only on mobile data",
            title = stringResource(R.string.settings_data_saver_mobile),
            icon = rememberVectorPainter(Icons.Rounded.SignalCellularAlt),
            checked = dataSaverMobileOnly,
            onCheckedChange = onDataSaverMobileOnlyChange,
            subOptionOf = dataSaver,
        ),
        linkItem(
            key = "Proxy",
            title = stringResource(R.string.proxy),
            value = if (proxyOn && AppProxy.parseAddress(proxyAddress) != null) {
                stringResource(R.string.proxy_status_on, proxyAddress)
            } else {
                stringResource(R.string.proxy_status_off)
            },
            icon = painterResource(R.drawable.wifi_proxy),
            onClick = { navController.navigate(ProxySettingsRoute) },
        ),
    )
}

@Composable
private fun libraryItems(): List<SettingsItem> {
    val (albumsFromLikes, onAlbumsFromLikesChange) = rememberPreference(AlbumsFromLikedSongsKey, defaultValue = false)
    val (autoMetadata, onAutoMetadataChange) = rememberPreference(LocalSongAutoMetadataKey, defaultValue = true)
    val (pauseSearchHistory, onPauseSearchHistoryChange) = rememberPreference(PauseSearchHistoryKey, defaultValue = false)
    val (reportPlays, onReportPlaysChange) = rememberPreference(YtReportPlaysKey, defaultValue = true)
    return listOf(
        switchItem(
            key = "Albums from liked songs",
            title = stringResource(R.string.settings_albums_from_likes),
            icon = painterResource(R.drawable.album),
            checked = albumsFromLikes,
            onCheckedChange = onAlbumsFromLikesChange,
        ),
        switchItem(
            key = "Local song auto metadata",
            title = stringResource(R.string.settings_local_auto_metadata),
            icon = painterResource(R.drawable.cached),
            checked = autoMetadata,
            onCheckedChange = onAutoMetadataChange,
        ),
        switchItem(
            key = "Pause search history",
            title = stringResource(R.string.pause_search_history),
            icon = painterResource(R.drawable.history),
            checked = pauseSearchHistory,
            onCheckedChange = onPauseSearchHistoryChange,
        ),
        // the same switch as sync's youtube history one, signed out it still counts the play
        switchItem(
            key = "Count plays on YouTube views",
            title = stringResource(R.string.settings_youtube_plays),
            icon = painterResource(R.drawable.trending_up),
            checked = reportPlays,
            onCheckedChange = onReportPlaysChange,
        ),
    )
}

// what youtube suggests on its own (home, radio, autoplay) can leave out ai-made music, and the artists you marked as ai are listed to take back
@Composable
private fun recommendationItems(): List<SettingsItem> {
    // the setting stores the filter being switched off, so it's on until someone turns it off
    val (aiFilterOff, setAiFilterOff) = rememberPreference(DisableAiFilterKey, defaultValue = false)
    val overlay = LocalZoomOutOverlayState.current
    val changes by AiMusicFilter.changes.collectAsState()
    val markedCount = remember(changes) { AiMusicFilter.artists.size }
    val title = stringResource(R.string.settings_hide_ai_music)
    return listOf(
        SettingsItem(
            title = { Text(title) },
            highlightKey = "Hide AI music",
            searchText = title,
            descriptionText = stringResource(R.string.settings_hide_ai_music_desc),
            icon = painterResource(R.drawable.sparks),
            iconShape = CircleShape,
            onClick = { setAiFilterOff(!aiFilterOff) },
            trailingContent = { AppSwitch(checked = !aiFilterOff, onCheckedChange = { on -> setAiFilterOff(!on) }) },
        ),
        linkItem(
            key = "Artists you marked as AI",
            title = stringResource(R.string.settings_ai_artists),
            value = if (markedCount == 0) {
                stringResource(R.string.settings_ai_artists_none)
            } else {
                pluralStringResource(R.plurals.settings_ai_artists_count, markedCount, markedCount)
            },
            icon = painterResource(R.drawable.artist),
            onClick = { overlay.showAiArtistsSheet() },
            visible = !aiFilterOff,
            isSubOption = true,
        ),
    )
}

// lyrics normally go to whoever has the most features, this lets the user's own provider order decide instead
@Composable
private fun lyricsItems(): List<SettingsItem> {
    val (overridden, setOverridden) = rememberPreference(LyricsOrderOverrideKey, defaultValue = false)
    val (savedOrder, setSavedOrder) = rememberPreference(LyricsProviderOrderKey, defaultValue = "")
    val (preferred) = rememberEnumPreference(PreferredLyricsProviderKey, defaultValue = PreferredLyricsProvider.YOULYPLUS)
    val overlay = LocalZoomOutOverlayState.current
    val order = remember(savedOrder, preferred) {
        LyricsProviderRegistry.effectiveProviderOrder(savedOrder, preferred).filterNot(LyricsProviderRegistry::isLastResort)
    }
    val openSheet = {
        overlay.showLyricsProviderSortSheet(order) { sorted ->
            setSavedOrder(LyricsProviderRegistry.serializeProviderOrder(sorted))
            setOverridden(true)
        }
    }
    val title = stringResource(R.string.settings_lyrics_order_override)
    return listOf(
        // like larp mode: the row opens the sheet, turning the switch on asks for an order first, off just stops using it
        SettingsItem(
            title = { Text(title) },
            highlightKey = "Override lyrics sorting",
            searchText = title,
            descriptionText = if (overridden) {
                stringResource(R.string.settings_lyrics_order_override_on, LyricsProviderRegistry.getDisplayName(order.first()))
            } else null,
            icon = rememberVectorPainter(Icons.AutoMirrored.Rounded.Sort),
            iconShape = CircleShape,
            onClick = openSheet,
            trailingContent = {
                AppSwitch(checked = overridden, onCheckedChange = { on -> if (on) openSheet() else setOverridden(false) })
            },
        ),
    )
}

// most of what used to sit here moved to its own page, these keep it a tap away for anyone who still looks here
@Composable
private fun relatedItems(navController: NavController): List<SettingsItem> = listOf(
    linkItem(
        key = "Playback page",
        title = stringResource(R.string.settings_playback_category),
        icon = painterResource(R.drawable.play),
        onClick = { navController.navigate(PlaybackSettingsRoute) },
    ),
    linkItem(
        key = "Now playing page",
        title = stringResource(R.string.settings_now_playing),
        icon = painterResource(R.drawable.lyrics),
        onClick = { navController.navigate(NowPlayingSettingsRoute) },
    ),
)
