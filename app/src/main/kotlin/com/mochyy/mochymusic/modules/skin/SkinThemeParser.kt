// reads a manifest's "theme", every value kept in range, and shaders only from a zip like every other shader

package com.mochyy.mochymusic.modules.skin

import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal object SkinThemeParser {

    fun theme(element: JsonElement?, fromZip: Boolean): SkinTheme? {
        val o = element as? JsonObject ?: return null
        val (press, pressWhen) = switch(o["press"], ThemePress.Mochy) { if (it == "flicker") ThemePress.Flicker else null }
        val (motion, motionWhen) = switch(o["motion"], ThemeMotion.Mochy) {
            when (it) {
                "flicker" -> ThemeMotion.Flicker
                "glitch" -> ThemeMotion.Glitch
                else -> null
            }
        }
        val motionFps = ((o["motion"] as? JsonObject)?.float("fps") ?: o.float("motionFps") ?: 12f).toInt().coerceIn(4, 30)
        val (topBar, topBarWhen) = when {
            o.bool("hideTopBar") == true -> ThemeTopBar.Hidden to null
            else -> switch(o["topBar"], ThemeTopBar.Mochy) { if (it == "hidden" || it == "none" || it == "off") ThemeTopBar.Hidden else null }
        }
        val (blur, blurWhen) = parseBlur(o["blur"])
        val coverTint = o.bool("coverTint") ?: o.bool("tint") ?: true
        val (lyrics, lyricsWhen) = switch(o["lyrics"], ThemeLyrics.Mochy) { if (it == "terminal") ThemeLyrics.Terminal else null }
        val lyricsObj = o["lyrics"] as? JsonObject
        val lyricsConfig = if (lyricsObj != null) ThemeLyricsConfig(
            header = lyricsObj.string("header")?.take(32) ?: "LYRICS://TTY0",
            prompt = lyricsObj.string("prompt")?.take(8) ?: "> ",
            timestamps = lyricsObj.bool("timestamps") ?: true,
            cursor = lyricsObj.bool("cursor") ?: true,
            transport = lyricsObj.bool("transport") ?: true,
        ) else ThemeLyricsConfig()
        val (queue, queueWhen) = switch(o["queue"], ThemeQueue.Mochy) { if (it == "tree" || it == "terminal") ThemeQueue.Tree else null }
        val queueObj = o["queue"] as? JsonObject
        val queueConfig = if (queueObj != null) ThemeQueueConfig(
            header = queueObj.string("header")?.take(32) ?: "QUEUE://TREE",
            collapsible = queueObj.bool("collapsible") ?: true,
            reorder = queueObj.bool("reorder") ?: true,
            remove = queueObj.bool("remove") ?: true,
        ) else ThemeQueueConfig()
        val (detailLayout, detailLayoutWhen) = switch(o["detailLayout"] ?: o["playlistLayout"], ThemeDetailLayout.Mochy) {
            when (it) {
                "terminal", "retro", "framed" -> ThemeDetailLayout.Terminal
                "compact" -> ThemeDetailLayout.Compact
                else -> null
            }
        }
        val dropdownEl = o["dropdown"] ?: o["chevron"]
        val (dropdown, dropdownWhen) = switch(dropdownEl, ThemeDropdown.Mochy) {
            if (it == "outlined" || it == "terminal" || it == "custom") ThemeDropdown.Outlined else null
        }
        val dropdownObj = dropdownEl as? JsonObject
        val dropdownConfig = if (dropdownObj != null) ThemeDropdownConfig(
            chevron = dropdownObj.string("chevron")?.take(6),
            chevronOpen = dropdownObj.string("chevronOpen")?.take(6),
        ) else ThemeDropdownConfig()
        val theme = SkinTheme(
            corners = if (o.string("corners")?.lowercase() == "square") ThemeCorners.Square else ThemeCorners.Mochy,
            colors = colors(o["colors"] as? JsonObject),
            outline = (o.float("outline") ?: 0f).coerceIn(0f, 4f).dp,
            press = press,
            pressWhen = pressWhen,
            motion = motion,
            motionWhen = motionWhen,
            motionFps = motionFps,
            topBar = topBar,
            topBarWhen = topBarWhen,
            blur = blur,
            blurWhen = blurWhen,
            coverTint = coverTint,
            lyrics = lyrics,
            lyricsWhen = lyricsWhen,
            lyricsConfig = lyricsConfig,
            queue = queue,
            queueWhen = queueWhen,
            queueConfig = queueConfig,
            detailLayout = detailLayout,
            detailLayoutWhen = detailLayoutWhen,
            dropdown = dropdown,
            dropdownWhen = dropdownWhen,
            dropdownConfig = dropdownConfig,
            cover = shaders(o["cover"], fromZip),
            screen = shaders(o["screen"], fromZip),
            startup = (o["startup"] as? JsonObject)?.let { startup(it, fromZip) },
        )
        return theme.takeIf { it != Empty }
    }

    // false / "none" / "off", or { "enabled": false, "when": "..." }
    private fun parseBlur(element: JsonElement?): Pair<Boolean, SkinCondition?> = when (element) {
        is JsonPrimitive -> {
            val s = element.contentOrNull?.trim()?.lowercase()
            val enabled = s != "false" && s != "none" && s != "off" && s != "0"
            enabled to null
        }
        is JsonObject -> {
            val enabled = element.bool("enabled") ?: (element.string("style")?.lowercase() !in setOf("none", "off", "false"))
            enabled to element.string("when")?.let(SkinAnimationParser::condition)
        }
        else -> true to null
    }

    private fun colors(o: JsonObject?): ThemeColors {
        o ?: return ThemeColors()
        return ThemeColors(
            background = skinColor(o.string("background")),
            surface = skinColor(o.string("surface")),
            ink = skinColor(o.string("ink") ?: o.string("text")),
            muted = skinColor(o.string("muted")),
            accent = skinColor(o.string("accent")),
            line = skinColor(o.string("line")),
            press = skinColor(o.string("press")),
        )
    }

    // "flicker", or { "style": "flicker", "when": "taps" } so a module setting can turn it off
    private fun <T> switch(element: JsonElement?, mochy: T, read: (String) -> T?): Pair<T, SkinCondition?> = when (element) {
        is JsonPrimitive -> (element.contentOrNull?.trim()?.lowercase()?.let(read) ?: mochy) to null
        is JsonObject -> (element.string("style")?.lowercase()?.let(read) ?: mochy) to element.string("when")?.let(SkinAnimationParser::condition)
        else -> mochy to null
    }

    // one { "shader": …, "uniforms": …, "when": … }, or a list of them where the first that holds wins
    private fun shaders(element: JsonElement?, fromZip: Boolean): List<ThemeShader> {
        if (!fromZip) return emptyList()
        val list = when (element) {
            is JsonObject -> listOf(element)
            is JsonArray -> element.mapNotNull { it as? JsonObject }
            else -> emptyList()
        }
        return list.mapNotNull { shader(it) }.take(MaxShaders)
    }

    private fun shader(o: JsonObject): ThemeShader? {
        val program = program(o) ?: return null
        return ThemeShader(program, o.string("when")?.let(SkinAnimationParser::condition), settingUniforms(o["uniforms"]))
    }

    // "uniforms": { "curve": "$curve" }: a uniform that follows one of the module's settings, numbers stay with the program
    private fun settingUniforms(element: JsonElement?): Map<String, String> =
        (element as? JsonObject).orEmpty().entries
            .mapNotNull { (name, value) ->
                val key = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.startsWith("$") }?.drop(1)
                key?.takeIf { it.isNotBlank() && name !in ThemeUniforms && UniformName.matches(name) }?.let { name to it.take(60) }
            }
            .take(MaxSettingUniforms)
            .toMap()

    private fun program(o: JsonObject): SkinShaderSource? {
        val file = o.string("shader")?.takeIf { name -> ShaderKinds.any { name.endsWith(it, ignoreCase = true) } } ?: return null
        return SkinShaderSource(file, shaderUniforms(o["uniforms"], ThemeUniforms))
    }

    private fun startup(o: JsonObject, fromZip: Boolean): ThemeStartup? {
        val lines = (o["lines"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.take(MaxLineLength) }
            .take(MaxLines)
        val shader = if (fromZip) program(o) else null
        if (lines.isEmpty() && shader == null) return null
        return ThemeStartup(
            lines = lines,
            shader = shader,
            powerMs = (o.float("power") ?: 700f).toInt().coerceIn(0, 2_500),
            typeMs = (o.float("type") ?: 24f).toInt().coerceIn(4, 120),
            holdMs = (o.float("hold") ?: 600f).toInt().coerceIn(0, 2_500),
            cursor = o.bool("cursor") ?: true,
            condition = o.string("when")?.let(SkinAnimationParser::condition),
        )
    }

    private val Empty = SkinTheme(
        corners = ThemeCorners.Mochy,
        colors = ThemeColors(),
        outline = 0.dp,
        press = ThemePress.Mochy,
        pressWhen = null,
        motion = ThemeMotion.Mochy,
        motionWhen = null,
        cover = emptyList(),
        screen = emptyList(),
        startup = null,
    )

    /** the uniforms mochy fills in for a theme's shaders, which a module can't set itself */
    val ThemeUniforms = setOf("content", "size", "density", "time", "progress", "ink", "paper", "accent")

    private val ShaderKinds = listOf(".agsl", ".sksl")
    private val UniformName = Regex("[A-Za-z_][A-Za-z0-9_]{0,40}")
    private const val MaxSettingUniforms = 12
    private const val MaxShaders = 4
    private const val MaxLines = 12
    private const val MaxLineLength = 48
}
