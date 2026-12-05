// SteeredSettings.kt

package com.mochyy.mochymusic.ui.screens.devices

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.link.LinkSettings
import com.mochyy.mochymusic.link.remote.RemoteTarget
import com.mochyy.mochymusic.ui.component.DefaultPlayerSeekBarSlider
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.component.SubSettingsSearchBar
import com.mochyy.mochymusic.ui.player.menu.LocalMenuSheetClose
import com.mochyy.mochymusic.ui.player.menu.MenuSheetSurface
import com.mochyy.mochymusic.ui.player.video.QualityRow
import com.mochyy.mochymusic.ui.screens.settings.CategoryBubble
import com.mochyy.mochymusic.ui.screens.settings.SettingsSection
import com.mochyy.mochymusic.ui.screens.settings.ValueTitle
import com.mochyy.mochymusic.ui.screens.settings.linkItem
import com.mochyy.mochymusic.ui.screens.settings.matching
import com.mochyy.mochymusic.ui.screens.settings.switchItem
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.roundToInt

const val SteeredSettingsRoute = "steered_settings/{section}"

fun steeredSettingsRoute(sectionId: String) = "steered_settings/$sectionId"

// one setting as settings shows it while steering, read from this phone's own list
@Immutable
internal data class SharedSetting(
    val key: String,
    val sectionId: String,
    val section: String,
    val title: String,
    val type: String,
    val value: Any?,
    val options: List<Pair<String, String>>,
    val min: Float,
    val max: Float,
    val step: Float,
)

@Immutable
internal data class SteeredSection(
    val id: String,
    val title: String,
    @DrawableRes val iconRes: Int,
    val items: List<SharedSetting>,
)

@Composable
internal fun rememberSteeredSections(target: RemoteTarget): List<SteeredSection> {
    val context = LocalContext.current
    val settings = remember(context) { LinkSettings(context) }
    var list by remember(target.id) { mutableStateOf<List<SharedSetting>>(emptyList()) }
    LaunchedEffect(target.id) {
        settings.followed().collect {
            list = withContext(Dispatchers.IO) { parse(settings.readFor(target.kind)) }
        }
    }
    return remember(list) {
        list.groupBy { it.sectionId }.map { (id, items) ->
            SteeredSection(
                id = id,
                title = items.first().section,
                iconRes = sectionIcon(id),
                items = items,
            )
        }
    }
}

// the settings list while steering: the same category bubbles as the phone's own settings, reflecting the steered device's sections
@Composable
internal fun SteeredSettingsCategories(
    sections: List<SteeredSection>,
    selected: String?,
    open: (String) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        sections.forEach { section ->
            val route = steeredSettingsRoute(section.id)
            CategoryBubble(
                title = section.title,
                iconRes = section.iconRes,
                selected = selected == route,
                onClick = { open(route) },
            )
        }
        CategoryBubble(
            title = stringResource(R.string.devices_title),
            iconRes = R.drawable.cast_connected,
            selected = false,
            onClick = { open(DeviceIntegrationRoute) },
        )
        CategoryBubble(
            title = stringResource(R.string.remote_stop),
            iconRes = R.drawable.close,
            selected = false,
            onClick = onStop,
        )
    }
}

// one category page while steering, built with the phone's own SubSettingsScaffold and grouped rows
@Composable
fun SteeredSettingsCategoryScreen(
    navController: NavController,
    sectionId: String,
) {
    val devices = rememberDevicesLink()
    val steered by devices.remote.target.collectAsState()
    // if steering stops while inside a category, step back gracefully instead of showing an empty page
    LaunchedEffect(steered) {
        if (steered == null) navController.navigateUp()
    }
    val target = steered ?: return

    val context = LocalContext.current
    val settings = remember(context) { LinkSettings(context) }
    val scope = rememberCoroutineScope()
    var all by remember(target.id) { mutableStateOf<List<SharedSetting>>(emptyList()) }
    LaunchedEffect(target.id) {
        settings.followed().collect {
            all = withContext(Dispatchers.IO) { parse(settings.readFor(target.kind)) }
        }
    }

    val sectionItems = remember(all, sectionId) { all.filter { it.sectionId == sectionId } }
    val title = sectionItems.firstOrNull()?.section ?: sectionFallbackTitle(sectionId)
    var query by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf<SharedSetting?>(null) }

    fun change(setting: SharedSetting, value: Any) {
        all = all.map { if (it.key == setting.key) it.copy(value = value) else it }
        scope.launch(Dispatchers.IO) { settings.write(setting.key, value) }
    }

    val rows = sectionItems.mapNotNull { setting ->
        when (setting.type) {
            "switch" -> switchItem(
                key = setting.key,
                title = setting.title,
                icon = painterResource(settingIcon(setting.key)),
                checked = setting.value == true,
                onCheckedChange = { change(setting, it) },
            )
            "choice" -> {
                val currentLabel = setting.options.firstOrNull { it.first == setting.value }?.second
                    ?: setting.value?.toString().orEmpty()
                linkItem(
                    key = setting.key,
                    title = setting.title,
                    icon = painterResource(settingIcon(setting.key)),
                    value = currentLabel.ifBlank { null },
                    onClick = { picking = setting },
                )
            }
            "seconds" -> {
                val stored = (setting.value as? Number)?.toFloat() ?: setting.min
                val range = setting.min..setting.max.coerceAtLeast(setting.min + 1f)
                val stepCount = if (setting.step > 0f) ((setting.max - setting.min) / setting.step).roundToInt() - 1 else 0
                SettingsItem(
                    title = {
                        ValueTitle(
                            title = setting.title,
                            value = stringResource(R.string.remote_seconds, stored.roundToInt()),
                        )
                    },
                    highlightKey = setting.key,
                    searchText = setting.title,
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = stored.coerceIn(range),
                            onValueChange = { next ->
                                val rounded = next.roundToInt().toFloat()
                                if (rounded != stored) change(setting, rounded)
                            },
                            valueRange = range,
                            steps = stepCount.coerceAtLeast(0),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(settingIcon(setting.key)),
                    iconShape = CircleShape,
                )
            }
            // unknown future setting type: skip safely without crashing
            else -> null
        }
    }

    SubSettingsScaffold(
        title = title,
        onBack = { navController.navigateUp() },
        searchBar = { SubSettingsSearchBar(query = query, onQueryChange = { query = it }) },
    ) {
        SettingsSection(title = null, items = rows.matching(query))
        Spacer(Modifier.height(140.dp))
    }

    picking?.let { setting ->
        SteeredChoiceSheet(
            setting = setting,
            onPick = { picked ->
                if (setting.value != picked) change(setting, picked)
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun SteeredChoiceSheet(
    setting: SharedSetting,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    MenuSheetSurface(onDismiss = onDismiss, wrapHeight = true) { _ ->
        val close = LocalMenuSheetClose.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(top = 4.dp, bottom = 18.dp),
        ) {
            Text(
                text = setting.title,
                color = Color.White,
                fontFamily = InterFontFamily,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
            )
            setting.options.forEachIndexed { index, (value, label) ->
                if (index > 0) Spacer(modifier = Modifier.height(8.dp))
                QualityRow(
                    title = label,
                    description = null,
                    selected = setting.value == value,
                    onClick = {
                        onPick(value)
                        close()
                    },
                )
            }
        }
    }
}

@DrawableRes
internal fun sectionIcon(sectionId: String): Int = when (sectionId) {
    "audio_lab" -> R.drawable.equalizer
    "playback" -> R.drawable.play
    "now_playing" -> R.drawable.lyrics
    "app_behaviour" -> R.drawable.settings
    "youtube" -> R.drawable.slow_motion_video
    else -> R.drawable.settings
}

@DrawableRes
private fun settingIcon(key: String): Int = when (key) {
    "eq", "eqPreset" -> R.drawable.equalizer
    "audioQuality" -> R.drawable.star
    "loudness", "reverb", "spatial", "normalize" -> R.drawable.volume_up
    "speed" -> R.drawable.speed
    "transition", "crossfadeSeconds", "transportFade" -> R.drawable.linear_scale
    "skipSilence" -> R.drawable.skip_next
    "autoplay" -> R.drawable.auto_play
    "pauseOnMute" -> R.drawable.volume_off
    "rememberState" -> R.drawable.cached
    "keepShuffle" -> R.drawable.shuffle
    "lyricsBlur" -> R.drawable.lyrics
    "animatedCovers", "animatedCoversBest" -> R.drawable.star
    "videoBackground", "videoQuality", "studioForVideos" -> R.drawable.slow_motion_video
    "hideExplicit" -> R.drawable.explicit
    "dataSaver" -> R.drawable.tune
    else -> R.drawable.settings
}

@Composable
private fun sectionFallbackTitle(sectionId: String): String = when (sectionId) {
    "audio_lab" -> stringResource(R.string.settings_audio_lab_category)
    "playback" -> stringResource(R.string.settings_playback_category)
    "now_playing" -> stringResource(R.string.settings_now_playing)
    "app_behaviour" -> stringResource(R.string.settings_app_behaviour)
    "youtube" -> stringResource(R.string.link_section_youtube)
    else -> stringResource(R.string.settings)
}

private fun parse(array: JSONArray): List<SharedSetting> = (0 until array.length()).mapNotNull { i ->
    val item = array.optJSONObject(i) ?: return@mapNotNull null
    val options = item.optJSONArray("options")
    val section = item.optString("section")
    val sectionId = item.optString("sectionId").ifBlank { section.lowercase().replace(' ', '_') }
    SharedSetting(
        key = item.optString("key"),
        sectionId = sectionId,
        section = section,
        title = item.optString("title"),
        type = item.optString("type"),
        value = item.opt("value"),
        options = (0 until (options?.length() ?: 0)).mapNotNull { o ->
            options?.optJSONObject(o)?.let { it.optString("value") to it.optString("label") }
        },
        min = item.optDouble("min", 0.0).toFloat(),
        max = item.optDouble("max", 1.0).toFloat(),
        step = item.optDouble("step", 1.0).toFloat(),
    )
}
