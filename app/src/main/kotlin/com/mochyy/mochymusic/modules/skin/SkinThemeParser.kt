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
        val (motion, motionWhen) = switch(o["motion"], ThemeMotion.Mochy) { if (it == "flicker") ThemeMotion.Flicker else null }
        val theme = SkinTheme(
            corners = if (o.string("corners")?.lowercase() == "square") ThemeCorners.Square else ThemeCorners.Mochy,
            colors = colors(o["colors"] as? JsonObject),
            outline = (o.float("outline") ?: 0f).coerceIn(0f, 4f).dp,
            press = press,
            pressWhen = pressWhen,
            motion = motion,
            motionWhen = motionWhen,
            cover = shaders(o["cover"], fromZip),
            screen = shaders(o["screen"], fromZip),
            startup = (o["startup"] as? JsonObject)?.let { startup(it, fromZip) },
        )
        return theme.takeIf { it != Empty }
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
