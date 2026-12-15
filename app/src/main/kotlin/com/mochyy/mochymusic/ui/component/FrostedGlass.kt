// FrostedGlass.kt

package com.mochyy.mochymusic.ui.component

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.constants.ChromeGlassStyle
import com.mochyy.mochymusic.constants.ChromeGlassStyleKey
import com.mochyy.mochymusic.constants.DisableBlurKey
import com.mochyy.mochymusic.ui.theme.LookShapes
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference

// the floating chrome, the nav bar and the mini player, drawn to the figma with 131313 at 78% over the blurred app, a 2px white hairline at 5% just inside the edge and a faint shadow under it, both bars use what's here so they can't drift apart

/** How much of the chrome colour covers the blurred app. */
private const val FrostTintAlpha = 0.78f

/** The hairline is 2 real pixels on every screen, not 2dp: any thicker and it reads as a border. */
private const val ChromeOutlineWidthPx = 2f
private val ChromeOutlineColor = Color.White.copy(alpha = 0.05f)
private val ChromeOutlineStroke = Stroke(ChromeOutlineWidthPx)

/** Lifts the chrome off a light page without looking like a dark halo on a black one. */
val ChromeShadow = Shadow(radius = 6.3.dp, color = Color.Black.copy(alpha = 0.12f), spread = 2.dp)

/** The lit tab's pill in the nav bar, and the round press behind the mini player's buttons. */
val ChromeHighlightColor: Color get() = if (LookTheme.pureOutline || LookTheme.noGrey) Color.Transparent else Color.White.copy(alpha = 0.1f)

// a faint grain over the glass, a dark blur only has a few shades to work with so without it the glass shows bands, this breaks them up and is too faint to see as grain
private const val FrostGrainAlpha = 0.035f
private const val FrostGrainTileSize = 64

/** A small tile of grain, half lighter and half darker pixels, repeated over the glass. Made once. */
private val FrostGrainBrush: ShaderBrush by lazy {
    val random = java.util.Random(0x6A55)
    val pixels = IntArray(FrostGrainTileSize * FrostGrainTileSize) {
        val alpha = random.nextInt(256) shl 24
        if (random.nextBoolean()) alpha or 0xFFFFFF else alpha
    }
    val tile = android.graphics.Bitmap.createBitmap(
        pixels, FrostGrainTileSize, FrostGrainTileSize, android.graphics.Bitmap.Config.ARGB_8888,
    )
    ShaderBrush(ImageShader(tile.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

// the frosted glass behind the nav bar and the mini player, the blur reads a margin of the app around the glass becuase it used to repeat the edge row and smear anything bright touching an edge across the whole bar, the parent has to clip it to its shape
@Composable
fun FrostedChromeGlass(
    state: GlassState,
    pureBlack: Boolean,
    accentWash: (() -> Color)?,
    modifier: Modifier = Modifier,
    // which bar this is, so a look's glass shader can draw each one its own way
    surface: ChromeSurface = ChromeSurface.NavBar,
    // the lit tab's pill for a glass that draws it, given the bar's size; read while drawing
    pill: ((Size) -> ChromePill?)? = null,
    // enables live gpu fallback blur on android 10-11 whenever blur is on
    fallbackBlur: Boolean = true,
    // lets chrome bars outside LocalAppContentObscured pause fallback captures behind the open player
    obscured: (() -> Boolean)? = null,
) {
    if (LookTheme.noBlur) {
        Box(modifier = modifier.fillMaxSize().background(LookTheme.cardFill(Color.Black)))
        return
    }
    val moduleGlass = rememberChromeModuleGlass()
    // if the captured backdrop was discarded, keep mochy's own frosted chrome until a fresh capture lands
    if (moduleGlass != null) {
        if (moduleGlass.isNative && moduleGlass.shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (state.hasBackdropContent) {
                ModuleChromeGlass(state, moduleGlass, pureBlack, accentWash, surface, modifier, pill)
                return
            }
        } else {
            val transpiled = moduleGlass.shader as? TranspiledAgsl
            var showStaticFallback = true
            if (!moduleGlass.isNative && transpiled != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var glFailed by remember(moduleGlass) { mutableStateOf(false) }
                if (!glFailed) {
                    showStaticFallback = false
                    // mount directly on api 29-30 so FallbackModuleChromeGlass registers its own fallback reader instead of thrashing through GlassPillBackground first
                    FallbackModuleChromeGlass(
                        state = state,
                        glass = moduleGlass,
                        transpiled = transpiled,
                        pureBlack = pureBlack,
                        accentWash = accentWash,
                        surface = surface,
                        onFailed = { glFailed = true },
                        modifier = modifier,
                        pill = pill,
                        obscuredOverride = obscured,
                    )
                    return
                }
            }
            if (showStaticFallback) {
                moduleGlass.fallback?.let { staticFallback ->
                    StaticFallbackChromeGlass(staticFallback, pureBlack, accentWash, modifier)
                    return
                }
            }
        }
    }
    val color = if (pureBlack) Color.Black else GlassChromeColor
    // the grain only matters on the finer, high quality glass
    val grain = LocalBlurQuality.current == com.mochyy.mochymusic.constants.BlurQuality.HIGH
    Box(
        modifier = modifier.drawWithContent {
            drawContent()
            if (grain) drawRect(brush = FrostGrainBrush, alpha = FrostGrainAlpha)
        }
    ) {
        GlassPillBackground(
            state = state,
            blurRadius = { GlassChromeBlurRadius },
            tint = color.copy(alpha = FrostTintAlpha),
            foundationColor = color,
            accentWash = accentWash,
            // Only reaches the margin's outer edge now, too far out to show.
            tileMode = android.graphics.Shader.TileMode.CLAMP,
            bleed = true,
            fallbackBlur = fallbackBlur,
            obscured = obscured,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** the look's glass while the bars draw it, so a bar can leave out the hairline, shadow or pill the glass draws itself; null while they keep mochy's frost */
@Composable
internal fun rememberChromeModuleGlass(): com.mochyy.mochymusic.modules.skin.ActiveGlass? {
    // android 13+ runs native agsl, 10-12 runs the gles 3.0 fallback, and 7-9 uses an optional static fallback; blur off keeps plain chrome
    val (style) = rememberEnumPreference(ChromeGlassStyleKey, defaultValue = ChromeGlassStyle.FROSTED)
    val (blurOff) = rememberPreference(DisableBlurKey, defaultValue = false)
    val glass = com.mochyy.mochymusic.modules.skin.ActiveSkin.glass ?: return null
    if (style != ChromeGlassStyle.MODULE || blurOff || LookTheme.noBlur) return null
    val liveSupported = when {
        glass.isNative -> glass.shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        else -> glass.shader is TranspiledAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }
    return glass.takeIf { liveSupported || it.fallback != null }
}

/** the bars that share the chrome glass; [kind] is the number a look's glass shader gets for each */
enum class ChromeSurface(val kind: Float) { NavBar(0f), MiniPlayer(1f), WideBar(2f) }

// the chrome's hairline round a rounded rect kept just inside it so the parent's clip can't shave half of it off, alpha fades it for the mini player as it opens
fun DrawScope.drawChromeOutline(
    topLeft: Offset,
    size: Size,
    cornerRadius: Float,
    alpha: Float = 1f,
) {
    // a theme that draws things as lines puts its own line round the bars, square when its corners are
    val line = LookTheme.line?.takeIf { LookTheme.outline > 0.dp }
    val width = if (line != null) LookTheme.outline.toPx() else ChromeOutlineWidthPx
    val half = width / 2f
    drawRoundRect(
        color = line ?: ChromeOutlineColor,
        topLeft = Offset(topLeft.x + half, topLeft.y + half),
        size = Size(size.width - width, size.height - width),
        cornerRadius = CornerRadius(if (LookShapes.square) 0f else (cornerRadius - half).coerceAtLeast(0f)),
        style = if (line != null) Stroke(width) else ChromeOutlineStroke,
        alpha = alpha,
    )
}
