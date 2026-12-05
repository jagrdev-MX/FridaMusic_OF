// SteeredSettings.kt

package com.mochyy.mochymusic.ui.screens.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.link.LinkSettings
import com.mochyy.mochymusic.link.remote.RemoteTarget
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.roundToInt

// one setting as settings shows it while steering, read from this phone's own list
@Immutable
private data class SharedSetting(
    val key: String,
    val section: String,
    val title: String,
    val type: String,
    val value: Any?,
    val options: List<Pair<String, String>>,
    val min: Float,
    val max: Float,
    val step: Float,
)

// while this phone steers a device, settings is only what that device has too, changed here and followed over there
@Composable
internal fun SteeredSettings(target: RemoteTarget, onStop: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember { LinkSettings(context) }
    val scope = rememberCoroutineScope()
    var list by remember(target.id) { mutableStateOf<List<SharedSetting>>(emptyList()) }
    // read again whenever any of them changes, here or because of a write below
    LaunchedEffect(target.id) {
        settings.followed().collect { list = withContext(Dispatchers.IO) { parse(settings.readFor(target.kind)) } }
    }

    fun change(setting: SharedSetting, value: Any) {
        // the row moves at once, the store's own answer settles it
        list = list.map { if (it.key == setting.key) it.copy(value = value) else it }
        scope.launch(Dispatchers.IO) { settings.write(setting.key, value) }
    }

    Column(modifier.fillMaxWidth()) {
        list.groupBy { it.section }.forEach { (section, items) ->
            GroupLabel(section.uppercase())
            Card {
                items.forEach { setting -> SettingRow(setting) { change(setting, it) } }
            }
            Spacer(Modifier.height(16.dp))
        }
        // the rest of this phone's settings come back once it steers nothing
        Card { ActionRow(stringResource(R.string.remote_stop), onClick = onStop) }
    }
}

@Composable
private fun SettingRow(setting: SharedSetting, onChange: (Any) -> Unit) {
    when (setting.type) {
        "switch" -> ToggleRow(icon = null, title = setting.title, detail = null, checked = setting.value == true, onChange = onChange)
        "choice" -> ChoiceRow(setting, onChange)
        "seconds" -> SecondsRow(setting, onChange)
    }
}

// a setting with a few answers, each one a pill and the one in use lit
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceRow(setting: SharedSetting, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(setting.title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color.White)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            setting.options.forEach { (value, label) ->
                PillButton(label, bright = setting.value == value) { if (setting.value != value) onPick(value) }
            }
        }
    }
}

// a length in seconds, kept once the finger lets go so the device isn't sent every step
@Composable
private fun SecondsRow(setting: SharedSetting, onPick: (Float) -> Unit) {
    val stored = (setting.value as? Number)?.toFloat() ?: setting.min
    var dragged by remember(setting.key, stored) { mutableFloatStateOf(stored) }
    val steps = ((setting.max - setting.min) / setting.step).roundToInt() - 1
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(setting.title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color.White, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.remote_seconds, dragged.roundToInt()), fontFamily = InterFontFamily, fontSize = 13.sp, color = Muted)
        }
        Slider(
            value = dragged,
            onValueChange = { dragged = it },
            onValueChangeFinished = { if (dragged != stored) onPick(dragged) },
            valueRange = setting.min..setting.max,
            steps = steps.coerceAtLeast(0),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )
    }
}

private fun parse(array: JSONArray): List<SharedSetting> = (0 until array.length()).mapNotNull { i ->
    val item = array.optJSONObject(i) ?: return@mapNotNull null
    val options = item.optJSONArray("options")
    SharedSetting(
        key = item.optString("key"),
        section = item.optString("section"),
        title = item.optString("title"),
        type = item.optString("type"),
        value = item.opt("value"),
        options = (0 until (options?.length() ?: 0)).mapNotNull { o -> options?.optJSONObject(o)?.let { it.optString("value") to it.optString("label") } },
        min = item.optDouble("min", 0.0).toFloat(),
        max = item.optDouble("max", 1.0).toFloat(),
        step = item.optDouble("step", 1.0).toFloat(),
    )
}
