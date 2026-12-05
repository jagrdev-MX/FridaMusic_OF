// a look that restyles the rest of mochy too, not only its own player: corners, colours, outlines, taps, motion, covers, the whole screen and the startup (docs/wiki, a whole-app theme)

package com.mochyy.mochymusic.modules.skin

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp

@Immutable
data class SkinTheme(
    val corners: ThemeCorners,
    val colors: ThemeColors,
    /** buttons, chips, switches and the lit tab drawn as a line this wide instead of filled; zero keeps mochy's fills */
    val outline: Dp,
    val press: ThemePress,
    val pressWhen: SkinCondition?,
    val motion: ThemeMotion,
    val motionWhen: SkinCondition?,
    /** target frame rate for stepped flicker/glitch transitions (4..30, default 12) */
    val motionFps: Int = 12,
    /** whether mochy's top bar stays or hides under this theme */
    val topBar: ThemeTopBar = ThemeTopBar.Mochy,
    val topBarWhen: SkinCondition? = null,
    /** false disables frosted/element/backdrop blurs everywhere so pure outlines stay crisp */
    val blur: Boolean = true,
    val blurWhen: SkinCondition? = null,
    /** false stops cover-extracted background gradients on playlists, albums, artists and home cards */
    val coverTint: Boolean = true,
    /** lyrics page style & terminal options */
    val lyrics: ThemeLyrics = ThemeLyrics.Mochy,
    val lyricsWhen: SkinCondition? = null,
    val lyricsConfig: ThemeLyricsConfig = ThemeLyricsConfig(),
    /** queue page style & tree options */
    val queue: ThemeQueue = ThemeQueue.Mochy,
    val queueWhen: SkinCondition? = null,
    val queueConfig: ThemeQueueConfig = ThemeQueueConfig(),
    /** playlist & album detail layout: mochy's own, terminal framed, or compact */
    val detailLayout: ThemeDetailLayout = ThemeDetailLayout.Mochy,
    val detailLayoutWhen: SkinCondition? = null,
    /** dropdown & chevron menu style across all pages */
    val dropdown: ThemeDropdown = ThemeDropdown.Mochy,
    val dropdownWhen: SkinCondition? = null,
    val dropdownConfig: ThemeDropdownConfig = ThemeDropdownConfig(),
    /** shaders over every cover mochy draws outside the other players, the first whose condition holds */
    val cover: List<ThemeShader>,
    /** shaders over the whole screen, the first whose condition holds */
    val screen: List<ThemeShader>,
    val startup: ThemeStartup?,
) {
    /** every shader file the theme names, so they compile off the main thread with the players' */
    val shaderFiles: Set<String>
        get() = (cover + screen).map { it.program.file }.toSet() + listOfNotNull(startup?.shader?.file)
}

enum class ThemeCorners { Mochy, Square }

/** what a tap leaves behind: mochy's soft highlight, or a flash that flickers out like an old screen */
enum class ThemePress { Mochy, Flicker }

/** how pages, the player and fades come in: mochy's slides and springs, a flicker, or a low-fps glitchy broken-tube cut */
enum class ThemeMotion { Mochy, Flicker, Glitch }

/** whether mochy's top app bar is shown or hidden */
enum class ThemeTopBar { Mochy, Hidden }

/** how the lyrics page renders under this theme */
enum class ThemeLyrics { Mochy, Terminal }

/** how the queue page renders under this theme */
enum class ThemeQueue { Mochy, Tree }

/** how playlist and album detail screens lay out their header and list */
enum class ThemeDetailLayout { Mochy, Terminal, Compact }

/** how dropdown menus and chevrons render across all pages */
enum class ThemeDropdown { Mochy, Outlined }

/** optional module-configurable strings/toggles for the terminal lyrics page */
@Immutable
data class ThemeLyricsConfig(
    val header: String = "LYRICS://TTY0",
    val prompt: String = "> ",
    val timestamps: Boolean = true,
    val cursor: Boolean = true,
    val transport: Boolean = true,
)

/** optional module-configurable strings/toggles for the functional queue tree */
@Immutable
data class ThemeQueueConfig(
    val header: String = "QUEUE://TREE",
    val collapsible: Boolean = true,
    val reorder: Boolean = true,
    val remove: Boolean = true,
)

/** optional module-configurable chevron glyphs for themed dropdown triggers */
@Immutable
data class ThemeDropdownConfig(
    val chevron: String? = null,
    val chevronOpen: String? = null,
)

/** colours the theme puts on mochy's own scheme; any left out stay mochy's */
@Immutable
data class ThemeColors(
    val background: SkinColor? = null,
    val surface: SkinColor? = null,
    val ink: SkinColor? = null,
    val muted: SkinColor? = null,
    val accent: SkinColor? = null,
    val line: SkinColor? = null,
    val press: SkinColor? = null,
)

/** one shader the theme lays over something, the module setting it waits for, and uniforms that follow settings ("curve": "$curve") */
@Immutable
data class ThemeShader(val program: SkinShaderSource, val condition: SkinCondition?, val settingUniforms: Map<String, String> = emptyMap()) {
    /** the fixed uniforms with the ones following a setting laid over them; a toggle reads as 1 or 0, a setting that isn't a number leaves the uniform out */
    fun uniforms(values: Map<String, String>): Map<String, Float> {
        if (settingUniforms.isEmpty()) return program.uniforms
        return program.uniforms + settingUniforms.mapNotNull { (name, key) ->
            val raw = values[key]?.trim() ?: return@mapNotNull null
            val value = when (raw.lowercase()) {
                "true" -> 1f
                "false" -> 0f
                else -> raw.toFloatOrNull()?.takeIf { it.isFinite() }
            }
            value?.let { name to it }
        }
    }
}

/** what plays on a cold start in place of mochy's own intro: an optional shader, then lines typed one letter at a time */
@Immutable
data class ThemeStartup(
    val lines: List<String>,
    val shader: SkinShaderSource?,
    /** how long the shader plays before the first letter */
    val powerMs: Int,
    /** each letter's turn */
    val typeMs: Int,
    /** how long the last line stays before the app shows */
    val holdMs: Int,
    val cursor: Boolean,
    val condition: SkinCondition?,
)
