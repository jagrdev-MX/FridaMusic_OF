// LinkSettings.kt

package com.mochyy.mochymusic.link

import android.content.Context
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AppleMusicLyricsBlurKey
import com.mochyy.mochymusic.constants.AudioNormalizationKey
import com.mochyy.mochymusic.constants.AudioQuality
import com.mochyy.mochymusic.constants.AudioQualityKey
import com.mochyy.mochymusic.constants.CanvasBestQualityKey
import com.mochyy.mochymusic.constants.CanvasThumbnailAnimationKey
import com.mochyy.mochymusic.constants.CrossfadeDurationKey
import com.mochyy.mochymusic.constants.CrossfadeEnabledKey
import com.mochyy.mochymusic.constants.CrossmixMode
import com.mochyy.mochymusic.constants.CrossmixModeKey
import com.mochyy.mochymusic.constants.DataSaverKey
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.InfiniteQueueKey
import com.mochyy.mochymusic.constants.PauseOnMute
import com.mochyy.mochymusic.constants.PersistentQueueKey
import com.mochyy.mochymusic.constants.PersistentShuffleAcrossQueuesKey
import com.mochyy.mochymusic.constants.PlayVideoBackgroundKey
import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.constants.PlayerStyleKey
import com.mochyy.mochymusic.constants.SkipSilenceKey
import com.mochyy.mochymusic.constants.StudioForVideosKey
import com.mochyy.mochymusic.constants.TransportFadeEnabledKey
import com.mochyy.mochymusic.constants.VideoQuality
import com.mochyy.mochymusic.constants.VideoQualityKey
import com.mochyy.mochymusic.constants.transitionModeOf
import com.mochyy.mochymusic.eq.AudioLabStore
import com.mochyy.mochymusic.eq.EqPresets
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface LinkSettingsEntryPoint {
    fun audioLabStore(): AudioLabStore
}

// the settings a controlling device may change on this one, sent with their labels, and the ones that follow a controller onto whatever it steers
internal class LinkSettings(context: Context) {
    private val context = context.applicationContext
    private val audioLab: AudioLabStore by lazy {
        EntryPointAccessors.fromApplication(this.context, LinkSettingsEntryPoint::class.java).audioLabStore()
    }

    // a tv has no headphones or mobile data, so those settings never show up for it
    private val available: List<LinkSetting> by lazy {
        val tv = DeviceKind.of(this.context).isTv
        all().filter { !(tv && it.phoneOnly) }
    }

    // called from a link server thread, so the wait for the settings store is fine here
    fun read(): JSONArray = runBlocking {
        val prefs = context.dataStore.data.first()
        JSONArray(available.map { it.toJson(context, prefs, audioLab) })
    }

    // this phone's own settings that the steered device has too, in that device's sections and order, so settings shows the same list it does
    fun readFor(kind: DeviceKind): JSONArray = runBlocking {
        val prefs = context.dataStore.data.first()
        val computer = kind == DeviceKind.Desktop
        val shown = available.filter { it.follows && !(kind.isTv && it.phoneOnly) && (!computer || it.key in ComputerSections) }
        val ordered = if (computer) {
            shown.sortedBy { ComputerPages.indexOf(ComputerSections.getValue(it.key)) }
        } else {
            shown.sortedBy { PhonePages.indexOf(it.section).let { i -> if (i < 0) PhonePages.size else i } }
        }
        JSONArray(
            ordered.map { setting ->
                val sectionRes = if (computer) ComputerSections.getValue(setting.key) else setting.section
                setting.toJson(context, prefs, audioLab).apply {
                    put("section", context.getString(sectionRes))
                    put("sectionId", sectionIdOf(sectionRes))
                }
            },
        )
    }

    // false when the key is unknown here or the value doesn't fit it
    fun write(key: String, value: Any?): Boolean = runBlocking {
        val setting = available.firstOrNull { it.key == key } ?: return@runBlocking false
        writeOne(setting, value)
    }

    // a controller's whole set at once; keys this device doesn't have or values that don't fit are let go, the rest still land
    fun writeAll(values: JSONObject) = runBlocking {
        val keys = values.keys().asSequence().toList().sortedBy { key -> WrittenFirst.indexOf(key).let { if (it < 0) WrittenFirst.size else it } }
        for (key in keys) {
            val setting = available.firstOrNull { it.key == key } ?: continue
            writeOne(setting, values.opt(key))
        }
    }

    // the values that follow this device onto one it steers, again whenever any of them changes
    fun followed(): Flow<Map<String, Any>> {
        val lab = combine(audioLab.eq, audioLab.loudness, audioLab.reverb, audioLab.spatial, audioLab.playback) { _, _, _, _, _ -> }
        return combine(context.dataStore.data, lab) { prefs, _ ->
            available.filter { it.follows }.associate { it.key to it.valueOf(prefs, audioLab) }
        }.distinctUntilChanged()
    }

    // audio lab's processors are fed from the main thread everywhere else, so they are here too
    private suspend fun writeOne(setting: LinkSetting, value: Any?): Boolean =
        runCatching { withContext(Dispatchers.Main) { setting.write(context, audioLab, value) } }.getOrDefault(false)

    private fun all(): List<LinkSetting> = listOf(
        LinkSetting.Choice(
            key = "transition",
            section = R.string.link_section_playback,
            title = R.string.link_setting_transition,
            options = { context, _ ->
                listOf(
                    CrossmixMode.OFF.name to context.getString(R.string.link_transition_off),
                    CrossmixMode.AUTO_CROSSFADE.name to context.getString(R.string.link_transition_auto),
                    CrossmixMode.MANUAL_CROSSFADE.name to context.getString(R.string.link_transition_manual),
                    CrossmixMode.CROSSMIX.name to context.getString(R.string.link_transition_crossmix),
                )
            },
            read = { prefs, _ -> transitionOf(prefs).name },
            write = { context, _, value ->
                val mode = CrossmixMode.valueOf(value)
                context.dataStore.edit { prefs ->
                    prefs[CrossmixModeKey] = mode.name
                    prefs[CrossfadeEnabledKey] = mode != CrossmixMode.OFF
                    if (mode == CrossmixMode.AUTO_CROSSFADE) prefs[CrossfadeDurationKey] = AutoCrossfadeSeconds
                }
            },
        ),
        LinkSetting.Slider(
            key = "crossfadeSeconds",
            section = R.string.link_section_playback,
            title = R.string.link_setting_crossfade_length,
            min = 1f,
            max = 20f,
            step = 1f,
            read = { prefs, _ -> (prefs[CrossfadeDurationKey] ?: AutoCrossfadeSeconds).coerceIn(1f, 20f) },
            write = { context, _, seconds ->
                context.dataStore.edit { prefs ->
                    prefs[CrossfadeDurationKey] = seconds.coerceIn(1f, 20f)
                    // auto ignores the length, so picking one means the person wants their own
                    val mode = transitionOf(prefs)
                    if (mode == CrossmixMode.AUTO_CROSSFADE || mode == CrossmixMode.OFF) {
                        prefs[CrossmixModeKey] = CrossmixMode.MANUAL_CROSSFADE.name
                        prefs[CrossfadeEnabledKey] = true
                    }
                }
            },
        ),
        LinkSetting.Switch("transportFade", R.string.link_section_playback, R.string.link_setting_transport_fade, read = { prefs, _ -> prefs[TransportFadeEnabledKey] ?: true }, write = preference(TransportFadeEnabledKey)),
        LinkSetting.Switch("skipSilence", R.string.link_section_playback, R.string.link_setting_skip_silence, read = { prefs, _ -> prefs[SkipSilenceKey] ?: false }, write = preference(SkipSilenceKey)),
        LinkSetting.Switch("normalize", R.string.link_section_playback, R.string.link_setting_normalize, read = { prefs, _ -> prefs[AudioNormalizationKey] ?: true }, write = preference(AudioNormalizationKey)),
        LinkSetting.Switch("autoplay", R.string.link_section_playback, R.string.link_setting_autoplay, read = { prefs, _ -> prefs[InfiniteQueueKey] ?: true }, write = preference(InfiniteQueueKey)),
        LinkSetting.Switch("pauseOnMute", R.string.link_section_playback, R.string.link_setting_pause_on_mute, read = { prefs, _ -> prefs[PauseOnMute] ?: false }, write = preference(PauseOnMute)),
        LinkSetting.Switch("rememberState", R.string.link_section_playback, R.string.link_setting_remember_state, read = { prefs, _ -> prefs[PersistentQueueKey] ?: true }, write = preference(PersistentQueueKey)),
        LinkSetting.Switch("keepShuffle", R.string.link_section_playback, R.string.link_setting_keep_shuffle, read = { prefs, _ -> prefs[PersistentShuffleAcrossQueuesKey] ?: true }, write = preference(PersistentShuffleAcrossQueuesKey)),

        LinkSetting.Switch("eq", R.string.link_section_audio_lab, R.string.link_setting_eq, read = { _, lab -> lab.eq.value.enabled }, write = { _, lab, on -> lab.updateEq { it.copy(enabled = on) } }),
        LinkSetting.Choice(
            key = "eqPreset",
            section = R.string.link_section_audio_lab,
            title = R.string.link_setting_eq_preset,
            options = { _, lab -> EqPresets.BuiltIn.map { it.id to it.name } + lab.presets.value.map { it.id to it.name } },
            read = { _, lab -> lab.eq.value.presetId.orEmpty() },
            write = { _, lab, id ->
                val builtIn = EqPresets.BuiltIn.firstOrNull { it.id == id }
                val own = lab.presets.value.firstOrNull { it.id == id }
                // picking a curve from the other phone means hearing it, so the equalizer comes on with it
                lab.updateEq { eq ->
                    when {
                        builtIn != null -> eq.copy(enabled = true, nodes = builtIn.nodes, presetId = id)
                        own != null -> eq.copy(enabled = true, nodes = own.nodes, preamp = own.preamp, presetId = id)
                        else -> eq
                    }
                }
            },
        ),
        LinkSetting.Switch("loudness", R.string.link_section_audio_lab, R.string.link_setting_loudness, read = { _, lab -> lab.loudness.value.enabled }, write = { _, lab, on -> lab.updateLoudness { it.copy(enabled = on) } }),
        LinkSetting.Switch("reverb", R.string.link_section_audio_lab, R.string.link_setting_reverb, read = { _, lab -> lab.reverb.value.enabled }, write = { _, lab, on -> lab.updateReverb { it.copy(enabled = on) } }),
        LinkSetting.Switch("spatial", R.string.link_section_audio_lab, R.string.link_setting_spatial, phoneOnly = true, read = { _, lab -> lab.spatial.value.enabled }, write = { _, lab, on -> lab.updateSpatial { it.copy(enabled = on) } }),
        LinkSetting.Choice(
            key = "speed",
            section = R.string.link_section_audio_lab,
            title = R.string.link_setting_speed,
            options = { context, _ -> Speeds.map { it.toString() to context.getString(R.string.link_speed_times, speedLabel(it)) } },
            read = { _, lab -> lab.playback.value.speed.toString() },
            write = { _, lab, value -> lab.updatePlayback { it.copy(speed = value.toFloat()) } },
        ),

        LinkSetting.Choice(
            key = "audioQuality",
            section = R.string.link_section_youtube,
            title = R.string.link_setting_audio_quality,
            options = { context, _ ->
                listOf(
                    AudioQuality.AUTO.name to context.getString(R.string.link_quality_auto),
                    AudioQuality.HIGH.name to context.getString(R.string.link_quality_high),
                    AudioQuality.MEDIUM.name to context.getString(R.string.link_quality_medium),
                    AudioQuality.LOW.name to context.getString(R.string.link_quality_low),
                )
            },
            read = { prefs, _ -> prefs[AudioQualityKey] ?: AudioQuality.AUTO.name },
            write = { context, _, value -> context.dataStore.edit { it[AudioQualityKey] = AudioQuality.valueOf(value).name } },
        ),
        LinkSetting.Choice(
            key = "videoQuality",
            section = R.string.link_section_youtube,
            title = R.string.link_setting_video_quality,
            options = { context, _ ->
                VideoQualities.map { quality ->
                    quality.name to when {
                        quality == VideoQuality.AUTO -> context.getString(R.string.link_quality_auto)
                        quality.shortSide >= 2160 -> context.getString(R.string.video_quality_4k)
                        else -> context.getString(R.string.link_video_lines, quality.shortSide)
                    }
                }
            },
            read = { prefs, _ -> prefs[VideoQualityKey] ?: VideoQuality.AUTO.name },
            write = { context, _, value -> context.dataStore.edit { it[VideoQualityKey] = VideoQuality.valueOf(value).name } },
        ),
        LinkSetting.Switch("studioForVideos", R.string.link_section_youtube, R.string.link_setting_studio_for_videos, read = { prefs, _ -> prefs[StudioForVideosKey] ?: false }, write = preference(StudioForVideosKey)),
        LinkSetting.Switch("dataSaver", R.string.link_section_youtube, R.string.link_setting_data_saver, phoneOnly = true, read = { prefs, _ -> prefs[DataSaverKey] ?: false }, write = preference(DataSaverKey)),
        LinkSetting.Switch("hideExplicit", R.string.link_section_youtube, R.string.link_setting_hide_explicit, read = { prefs, _ -> prefs[HideExplicitKey] ?: false }, write = preference(HideExplicitKey)),

        LinkSetting.Switch("lyricsBlur", R.string.link_section_now_playing, R.string.link_setting_lyrics_blur, read = { prefs, _ -> prefs[AppleMusicLyricsBlurKey] ?: true }, write = preference(AppleMusicLyricsBlurKey)),
        LinkSetting.Switch("animatedCovers", R.string.link_section_now_playing, R.string.link_setting_animated_covers, read = { prefs, _ -> prefs[CanvasThumbnailAnimationKey] ?: true }, write = preference(CanvasThumbnailAnimationKey)),
        LinkSetting.Switch("animatedCoversBest", R.string.link_section_now_playing, R.string.link_setting_animated_covers_best, read = { prefs, _ -> prefs[CanvasBestQualityKey] ?: true }, write = preference(CanvasBestQualityKey)),
        LinkSetting.Switch("videoBackground", R.string.link_section_now_playing, R.string.link_setting_video_background, read = { prefs, _ -> prefs[PlayVideoBackgroundKey] ?: false }, write = preference(PlayVideoBackgroundKey)),

        // a look is each screen's own, a tv only has the big screen ones, so it never follows a controller
        LinkSetting.Choice(
            key = "playerStyle",
            section = R.string.link_section_player,
            title = R.string.link_setting_player_style,
            follows = false,
            options = { context, _ -> stylesOn(context).map { it.name to it.selectorName } },
            read = { prefs, _ -> prefs[PlayerStyleKey] ?: PlayerStyle.FLAGSHIP.name },
            write = { context, _, value ->
                val style = stylesOn(context).first { it.name == value }
                context.dataStore.edit { it[PlayerStyleKey] = style.name }
            },
        ),
    )

    private fun preference(key: Preferences.Key<Boolean>): suspend (Context, AudioLabStore, Boolean) -> Unit =
        { context, _, on -> context.dataStore.edit { it[key] = on } }

    companion object {
        private const val AutoCrossfadeSeconds = 5f
        // the settings mochy on a computer has too, under the page it keeps each one on, the same as core/src/link/follow.rs in mochy-rs
        private val ComputerSections = mapOf(
            "eq" to R.string.link_section_audio_lab,
            "audioQuality" to R.string.link_section_audio_lab,
            "autoplay" to R.string.link_section_playback,
            "normalize" to R.string.link_section_playback,
            "pauseOnMute" to R.string.link_section_playback,
            "rememberState" to R.string.link_section_playback,
            "keepShuffle" to R.string.link_section_playback,
            "transition" to R.string.link_section_playback,
            "crossfadeSeconds" to R.string.link_section_playback,
            "skipSilence" to R.string.link_section_playback,
            "lyricsBlur" to R.string.link_section_now_playing,
            "animatedCovers" to R.string.link_section_now_playing,
            "animatedCoversBest" to R.string.link_section_now_playing,
            "videoBackground" to R.string.link_section_now_playing,
            "dataSaver" to R.string.settings_app_behaviour,
            "hideExplicit" to R.string.settings_app_behaviour,
        )
        private val ComputerPages = listOf(R.string.link_section_audio_lab, R.string.link_section_playback, R.string.link_section_now_playing, R.string.settings_app_behaviour)
        private val PhonePages = listOf(R.string.link_section_audio_lab, R.string.link_section_playback, R.string.link_section_now_playing, R.string.link_section_youtube)

        private fun sectionIdOf(@StringRes section: Int): String = when (section) {
            R.string.link_section_audio_lab -> "audio_lab"
            R.string.link_section_playback -> "playback"
            R.string.link_section_now_playing -> "now_playing"
            R.string.settings_app_behaviour -> "app_behaviour"
            R.string.link_section_youtube -> "youtube"
            R.string.link_section_player -> "player"
            else -> "section_$section"
        }

        // a length moves the transition to crossfade and a curve turns the equalizer on, so both go before the switches they'd undo
        private val WrittenFirst = listOf("crossfadeSeconds", "eqPreset")
        private val Speeds = listOf(0.75f, 1f, 1.25f, 1.5f)
        // 4k and 1440p too, or a phone set to one showed no pick at all on the other screen
        private val VideoQualities = listOf(VideoQuality.AUTO, VideoQuality.Q2160, VideoQuality.Q1440, VideoQuality.Q1080, VideoQuality.Q720, VideoQuality.Q480, VideoQuality.Q360)

        // the transition that really plays, read the way the player reads it
        private fun transitionOf(prefs: Preferences): CrossmixMode = transitionModeOf(prefs)

        // a tv only draws the looks made for a big screen
        fun stylesOn(context: Context): List<PlayerStyle> =
            if (DeviceKind.of(context).isTv) PlayerStyle.entries.filter { it.availableOnTv } else PlayerStyle.entries

        private fun speedLabel(speed: Float): String =
            if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()
    }
}

// one setting as the phone draws it; each kind knows how to read itself from the store and write a value back
internal sealed class LinkSetting(
    val key: String,
    @StringRes val section: Int,
    @StringRes val title: Int,
    val phoneOnly: Boolean,
    val follows: Boolean,
) {
    abstract suspend fun write(context: Context, lab: AudioLabStore, value: Any?): Boolean

    abstract fun valueOf(prefs: Preferences, lab: AudioLabStore): Any

    protected abstract fun fill(json: JSONObject, context: Context, prefs: Preferences, lab: AudioLabStore)

    protected abstract val type: String

    fun toJson(context: Context, prefs: Preferences, lab: AudioLabStore): JSONObject = JSONObject()
        .put("key", key)
        .put("section", context.getString(section))
        .put("title", context.getString(title))
        .put("type", type)
        .also { fill(it, context, prefs, lab) }

    class Switch(
        key: String,
        @StringRes section: Int,
        @StringRes title: Int,
        phoneOnly: Boolean = false,
        follows: Boolean = true,
        read: (Preferences, AudioLabStore) -> Boolean,
        write: suspend (Context, AudioLabStore, Boolean) -> Unit,
    ) : LinkSetting(key, section, title, phoneOnly, follows) {
        private val reader = read
        private val writer = write
        override val type = "switch"

        override fun valueOf(prefs: Preferences, lab: AudioLabStore): Any = reader(prefs, lab)

        override fun fill(json: JSONObject, context: Context, prefs: Preferences, lab: AudioLabStore) {
            json.put("value", reader(prefs, lab))
        }

        override suspend fun write(context: Context, lab: AudioLabStore, value: Any?): Boolean {
            writer(context, lab, value as? Boolean ?: return false)
            return true
        }
    }

    class Choice(
        key: String,
        @StringRes section: Int,
        @StringRes title: Int,
        phoneOnly: Boolean = false,
        follows: Boolean = true,
        private val options: (Context, AudioLabStore) -> List<Pair<String, String>>,
        read: (Preferences, AudioLabStore) -> String,
        write: suspend (Context, AudioLabStore, String) -> Unit,
    ) : LinkSetting(key, section, title, phoneOnly, follows) {
        private val reader = read
        private val writer = write
        override val type = "choice"

        override fun valueOf(prefs: Preferences, lab: AudioLabStore): Any = reader(prefs, lab)

        override fun fill(json: JSONObject, context: Context, prefs: Preferences, lab: AudioLabStore) {
            json.put("value", reader(prefs, lab))
            json.put("options", JSONArray(options(context, lab).map { (value, label) -> JSONObject().put("value", value).put("label", label) }))
        }

        override suspend fun write(context: Context, lab: AudioLabStore, value: Any?): Boolean {
            val picked = value as? String ?: return false
            if (options(context, lab).none { it.first == picked }) return false
            writer(context, lab, picked)
            return true
        }
    }

    class Slider(
        key: String,
        @StringRes section: Int,
        @StringRes title: Int,
        phoneOnly: Boolean = false,
        follows: Boolean = true,
        private val min: Float,
        private val max: Float,
        private val step: Float,
        read: (Preferences, AudioLabStore) -> Float,
        write: suspend (Context, AudioLabStore, Float) -> Unit,
    ) : LinkSetting(key, section, title, phoneOnly, follows) {
        private val reader = read
        private val writer = write
        override val type = "seconds"

        override fun valueOf(prefs: Preferences, lab: AudioLabStore): Any = reader(prefs, lab).toDouble()

        override fun fill(json: JSONObject, context: Context, prefs: Preferences, lab: AudioLabStore) {
            json.put("value", reader(prefs, lab).toDouble()).put("min", min.toDouble()).put("max", max.toDouble()).put("step", step.toDouble())
        }

        override suspend fun write(context: Context, lab: AudioLabStore, value: Any?): Boolean {
            val seconds = (value as? Number)?.toFloat() ?: return false
            writer(context, lab, seconds.coerceIn(min, max))
            return true
        }
    }
}
