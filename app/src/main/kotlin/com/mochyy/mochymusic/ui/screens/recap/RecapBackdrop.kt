// RecapBackdrop.kt
//
// Random-per-month fluid color harmonies and an upgraded double-domain-warped liquid silk AGSL
// shader (with a matching multi-layer Canvas fallback for API < 33 and software export canvases).
// Everything animates strictly inside draw lambdas so the background runs at 60/120fps with zero
// recomposition.

package com.mochyy.mochymusic.ui.screens.recap

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.asAgslPaintShader
import com.mochyy.mochymusic.ui.component.createAgslShader
import com.mochyy.mochymusic.ui.component.setAgslUniform
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Five harmonized tones for the fluid liquid silk backdrop:
 * - [deep]: dark anchor so white typography always reads effortlessly
 * - [mid]: primary atmospheric body
 * - [glow]: luminous diagonal silk ribbon
 * - [secondary]: complementary harmonic counter-current
 * - [highlight]: crisp accent used for specular folds and card focus outlines
 */
@Immutable
internal data class MonthlyFluidPalette(
    val deep: Color,
    val mid: Color,
    val glow: Color,
    val secondary: Color,
    val highlight: Color,
) {
    companion object {
        val Midnight = MonthlyFluidPalette(
            deep = Color(0xFF0A141E),
            mid = Color(0xFF1E3C54),
            glow = Color(0xFF4A7C9E),
            secondary = Color(0xFF172B42),
            highlight = Color(0xFF7CB8E4),
        )
    }
}

internal fun lerp(a: MonthlyFluidPalette, b: MonthlyFluidPalette, t: Float): MonthlyFluidPalette {
    val c = t.coerceIn(0f, 1f)
    if (c <= 0.0005f) return a
    if (c >= 0.9995f) return b
    return MonthlyFluidPalette(
        deep = lerp(a.deep, b.deep, c),
        mid = lerp(a.mid, b.mid, c),
        glow = lerp(a.glow, b.glow, c),
        secondary = lerp(a.secondary, b.secondary, c),
        highlight = lerp(a.highlight, b.highlight, c),
    )
}

/**
 * Generates a unique, elegant, deterministically random color mood for every month (and year),
 * plus smooth conversions from extracted artist/song artwork palettes.
 */
internal object MonthlyPaletteEngine {

    // 12 well-spaced curated editorial hue families (sapphire, jade, plum, copper, lagoon, rose,
    // cobalt, forest, amber, orchid, slate-ocean, crimson) shuffled uniquely per year so two
    // neighbouring months never repeat the same mood.
    private val BaseHues = floatArrayOf(
        208f, // Oceanic sapphire (echoes the Figma October blue mood)
        146f, // Silk emerald (echoes the Figma green mood)
        274f, // Velvet violet
        22f,  // Burnished copper
        182f, // Glacial teal
        336f, // Crimson rose
        232f, // Deep indigo
        118f, // Forest jade
        42f,  // Warm amber-gold
        304f, // Orchid dusk
        164f, // Pine lagoon
        356f, // Ruby garnet
    )

    fun forRange(range: StatsRange): MonthlyFluidPalette {
        val yearSeed = mixSeed(range.year * 7919L + range.kind.ordinal * 131L + 0x51A7L)
        val order = BaseHues.indices.toMutableList()
        val yearRng = Random(yearSeed)
        for (i in order.lastIndex downTo 1) {
            val j = yearRng.nextInt(i + 1)
            val tmp = order[i]
            order[i] = order[j]
            order[j] = tmp
        }
        val monthIdx = (range.month - 1).coerceIn(0, 11)
        val monthSeed = mixSeed(range.year * 10007L + range.month * 499L + 0x9E3779B9L)
        val rng = Random(monthSeed)

        val baseHue = wrapHue(BaseHues[order[monthIdx]] + rng.nextFloat() * 22f - 11f)
        val secondaryShift = if (rng.nextBoolean()) 28f + rng.nextFloat() * 24f else -(28f + rng.nextFloat() * 24f)
        val glowShift = if (rng.nextBoolean()) 12f + rng.nextFloat() * 14f else -(10f + rng.nextFloat() * 12f)
        val satBias = 0.88f + rng.nextFloat() * 0.24f

        return buildHarmony(
            baseHue = baseHue,
            glowHue = wrapHue(baseHue + glowShift),
            secondaryHue = wrapHue(baseHue + secondaryShift),
            satBias = satBias,
        )
    }

    /** Elevates a 4-tone [RecapPalette] extracted from artwork into a rich 5-tone fluid silk palette. */
    fun fromArtwork(source: RecapPalette, fallback: MonthlyFluidPalette): MonthlyFluidPalette {
        if (source === RecapPalette.Fallback) {
            return shifted(fallback, hueShiftDeg = 46f)
        }
        val h0 = hslOf(source.c0)
        val h1 = hslOf(source.c1)
        val h2 = hslOf(source.c2)
        val h3 = hslOf(source.c3)

        val isNeutral = h0[1] < 0.08f && h1[1] < 0.08f
        if (isNeutral) {
            return MonthlyFluidPalette(
                deep = hslColor(h0[0], 0.08f, 0.09f),
                mid = hslColor(h0[0], 0.12f, 0.22f),
                glow = hslColor(h1[0], 0.16f, 0.40f),
                secondary = hslColor(h3[0], 0.10f, 0.18f),
                highlight = hslColor(h1[0], 0.25f, 0.72f),
            )
        }

        val primaryHue = h1[0]
        val deepHue = h2[0]
        val secHue = h3[0]
        val baseSat = ((h0[1] + h1[1]) * 0.5f).coerceIn(0.32f, 0.68f)

        return MonthlyFluidPalette(
            deep = hslColor(deepHue, (baseSat * 0.78f).coerceIn(0.24f, 0.52f), 0.10f),
            mid = hslColor(h0[0], (baseSat * 0.92f).coerceIn(0.28f, 0.62f), 0.24f),
            glow = hslColor(primaryHue, (baseSat * 1.08f).coerceIn(0.38f, 0.74f), 0.42f),
            secondary = hslColor(secHue, (baseSat * 0.90f).coerceIn(0.26f, 0.60f), 0.22f),
            highlight = hslColor(primaryHue, (baseSat * 1.25f).coerceIn(0.55f, 0.88f), 0.68f),
        )
    }

    /** Produces a fresh harmonic sister mood shifted along the hue wheel (for genres / receipt). */
    fun shifted(base: MonthlyFluidPalette, hueShiftDeg: Float, darken: Float = 0f): MonthlyFluidPalette {
        val hMid = hslOf(base.mid)
        val hGlow = hslOf(base.glow)
        val hSec = hslOf(base.secondary)
        val d = darken.coerceIn(0f, 0.45f)
        return MonthlyFluidPalette(
            deep = hslColor(wrapHue(hMid[0] + hueShiftDeg - 10f), (hMid[1] * 0.75f).coerceIn(0.22f, 0.48f), (0.095f * (1f - d * 0.5f)).coerceAtLeast(0.05f)),
            mid = hslColor(wrapHue(hMid[0] + hueShiftDeg), hMid[1].coerceIn(0.30f, 0.62f), (0.24f * (1f - d)).coerceAtLeast(0.11f)),
            glow = hslColor(wrapHue(hGlow[0] + hueShiftDeg + 14f), hGlow[1].coerceIn(0.38f, 0.72f), (0.42f * (1f - d * 0.85f)).coerceAtLeast(0.20f)),
            secondary = hslColor(wrapHue(hSec[0] + hueShiftDeg - 26f), hSec[1].coerceIn(0.28f, 0.58f), (0.21f * (1f - d)).coerceAtLeast(0.10f)),
            highlight = hslColor(wrapHue(hGlow[0] + hueShiftDeg + 18f), (hGlow[1] * 1.2f).coerceIn(0.58f, 0.88f), 0.68f),
        )
    }

    private fun buildHarmony(
        baseHue: Float,
        glowHue: Float,
        secondaryHue: Float,
        satBias: Float,
    ): MonthlyFluidPalette = MonthlyFluidPalette(
        deep = hslColor(wrapHue(baseHue - 10f), (0.40f * satBias).coerceIn(0.26f, 0.54f), 0.095f),
        mid = hslColor(baseHue, (0.44f * satBias).coerceIn(0.30f, 0.60f), 0.245f),
        glow = hslColor(glowHue, (0.52f * satBias).coerceIn(0.36f, 0.72f), 0.435f),
        secondary = hslColor(secondaryHue, (0.44f * satBias).coerceIn(0.28f, 0.62f), 0.23f),
        highlight = hslColor(wrapHue(glowHue + 8f), (0.72f * satBias).coerceIn(0.56f, 0.90f), 0.69f),
    )

    private fun mixSeed(raw: Long): Long {
        var z = raw + 0x9E3779B97F4A7C15UL.toLong()
        z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9UL.toLong()
        z = (z xor (z ushr 27)) * 0x94D049BB133111EBUL.toLong()
        return z xor (z ushr 31)
    }

    private fun wrapHue(h: Float): Float {
        val m = h % 360f
        return if (m < 0f) m + 360f else m
    }

    private fun hslOf(c: Color): FloatArray = FloatArray(3).also { ColorUtils.colorToHSL(c.toArgb(), it) }

    private fun hslColor(h: Float, s: Float, l: Float): Color =
        Color(ColorUtils.HSLToColor(floatArrayOf(wrapHue(h), s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))))
}

/**
 * Fluid liquid-silk backdrop:
 * - On API 33+ hardware canvases, runs a single-pass double-domain-warped AGSL shader with 5
 *   orbiting harmonic color wells, undulating silk-ribbon diagonal sheen, soft radial vignette,
 *   and zero-banding film dither.
 * - On API < 33 or software export canvases, falls back seamlessly to a matching multi-blob
 *   silk-sheen Canvas renderer so video/photo export never blanks out on any device.
 */
@Composable
internal fun FluidLiquidBackdrop(
    palette: () -> MonthlyFluidPalette,
    seconds: () -> Float,
    driftX: () -> Float = { 0f },
    driftY: () -> Float = { 0f },
    alpha: () -> Float = { 1f },
    modifier: Modifier = Modifier,
) {
    val shader = remember {
        if (Build.VERSION.SDK_INT >= 33) createAgslShader(FluidSilkShaderSource) else null
    }
    Spacer(
        modifier = modifier.drawWithCache {
            onDrawBehind {
                val a = alpha().coerceIn(0f, 1f)
                if (a <= 0.003f) return@onDrawBehind
                val p = palette()
                val t = seconds() * 0.34f
                val dx = driftX()
                val dy = driftY()
                val aspect = (size.height / size.width.coerceAtLeast(1f)).coerceIn(0.4f, 3.0f)

                // Five organic orbital anchors computed once per frame on CPU
                val c0x = 0.16f + 0.24f * sin(t * 0.72f + dx * 0.5f)
                val c0y = aspect * (0.14f + 0.12f * cos(t * 0.58f + dy * 0.4f))

                val c1x = 0.84f + 0.22f * cos(t * 0.64f + 1.4f - dx * 0.6f)
                val c1y = aspect * (0.30f + 0.18f * sin(t * 0.52f + 0.9f))

                val c2x = 0.52f + 0.32f * sin(t * 0.48f + 2.6f + dx * 0.4f)
                val c2y = aspect * (0.48f + 0.16f * cos(t * 0.62f + 1.8f + dy * 0.5f))

                val c3x = 0.20f + 0.26f * cos(t * 0.55f + 3.8f)
                val c3y = aspect * (0.76f + 0.14f * sin(t * 0.74f + 2.2f))

                val c4x = 0.82f + 0.20f * sin(t * 0.68f + 5.1f)
                val c4y = aspect * (0.90f + 0.10f * cos(t * 0.46f + 4.3f))

                val useAgsl = shader != null &&
                    Build.VERSION.SDK_INT >= 33 &&
                    drawContext.canvas.nativeCanvas.isHardwareAccelerated

                if (useAgsl) {
                    FluidSilkUniforms.apply(
                        shader = shader,
                        w = size.width,
                        h = size.height,
                        t = t,
                        driftX = dx,
                        driftY = dy,
                        pts = floatArrayOf(c0x, c0y, c1x, c1y, c2x, c2y, c3x, c3y, c4x, c4y),
                        p = p,
                    )
                    drawRect(ShaderBrush(shader.asAgslPaintShader()), alpha = a)
                } else {
                    drawFluidSilkFallback(
                        p = p,
                        t = t,
                        dx = dx,
                        pts = floatArrayOf(c0x, c0y, c1x, c1y, c2x, c2y, c3x, c3y, c4x, c4y),
                        alpha = a,
                    )
                }
            }
        },
    )
}

private fun DrawScope.drawFluidSilkFallback(
    p: MonthlyFluidPalette,
    t: Float,
    dx: Float,
    pts: FloatArray,
    alpha: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(p.deep, p.mid, p.deep),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        ),
        alpha = alpha,
    )
    val blobs = arrayOf(p.mid, p.glow, p.glow, p.secondary, p.mid)
    val radii = floatArrayOf(w * 0.95f, w * 1.05f, w * 0.98f, w * 0.92f, w * 0.90f)
    val alphas = floatArrayOf(0.75f, 0.80f, 0.65f, 0.72f, 0.68f)
    for (i in blobs.indices) {
        val center = Offset(pts[i * 2] * w, pts[i * 2 + 1] * w)
        val r = radii[i]
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to blobs[i].copy(alpha = alphas[i]),
                    0.55f to blobs[i].copy(alpha = alphas[i] * 0.38f),
                    1f to Color.Transparent,
                ),
                center = center,
                radius = r,
            ),
            radius = r,
            center = center,
            alpha = alpha,
        )
    }
    // Signature diagonal silk sheen ribbon moving subtly with time & camera drift
    val shift = sin(t * 0.6f + dx * 0.8f) * w * 0.16f
    drawRect(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.38f to p.glow.copy(alpha = 0.22f),
                0.50f to p.highlight.copy(alpha = 0.20f),
                0.64f to p.glow.copy(alpha = 0.12f),
                1f to Color.Transparent,
            ),
            start = Offset(shift - w * 0.2f, 0f),
            end = Offset(w + shift + w * 0.2f, h * 0.85f),
        ),
        alpha = alpha,
    )
    // Soft deep vignette for effortless white-text legibility
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to p.deep.copy(alpha = 0.42f),
                0.24f to Color.Transparent,
                0.74f to Color.Transparent,
                1f to p.deep.copy(alpha = 0.62f),
            ),
        ),
        alpha = alpha,
    )
}

private object FluidSilkUniforms {
    @RequiresApi(33)
    fun apply(
        shader: Any,
        w: Float,
        h: Float,
        t: Float,
        driftX: Float,
        driftY: Float,
        pts: FloatArray,
        p: MonthlyFluidPalette,
    ) {
        shader.setAgslUniform("resolution", w, h)
        shader.setAgslUniform("time", t)
        val s = shader as android.graphics.RuntimeShader
        s.setFloatUniform("drift", driftX, driftY)
        s.setFloatUniform("p0", pts[0], pts[1])
        s.setFloatUniform("p1", pts[2], pts[3])
        s.setFloatUniform("p2", pts[4], pts[5])
        s.setFloatUniform("p3", pts[6], pts[7])
        s.setFloatUniform("p4", pts[8], pts[9])
        s.setFloatUniform("cDeep", p.deep.red, p.deep.green, p.deep.blue)
        s.setFloatUniform("cMid", p.mid.red, p.mid.green, p.mid.blue)
        s.setFloatUniform("cGlow", p.glow.red, p.glow.green, p.glow.blue)
        s.setFloatUniform("cSec", p.secondary.red, p.secondary.green, p.secondary.blue)
        s.setFloatUniform("cHi", p.highlight.red, p.highlight.green, p.highlight.blue)
    }
}

private const val FluidSilkShaderSource = """
uniform float2 resolution;
uniform float time;
uniform float2 drift;
uniform float2 p0;
uniform float2 p1;
uniform float2 p2;
uniform float2 p3;
uniform float2 p4;
uniform float3 cDeep;
uniform float3 cMid;
uniform float3 cGlow;
uniform float3 cSec;
uniform float3 cHi;

float well(float2 uv, float2 center, float spread) {
    float2 d = uv - center;
    float w = 1.0 / (0.045 + dot(d, d) * spread);
    return w * w;
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(resolution.x, 1.0);
    float2 norm = fragCoord / max(resolution, float2(1.0));

    // Double-domain liquid silk warp: calm, continuous, zero harsh ripples
    float2 w1 = float2(
        sin(uv.y * 2.5 + time * 1.35 + drift.x * 0.9),
        cos(uv.x * 2.3 - time * 1.15 + drift.y * 0.8)
    );
    float2 warped = uv + 0.085 * w1;
    float2 w2 = float2(
        cos(warped.y * 3.6 - time * 0.95 + warped.x * 1.4),
        sin(warped.x * 3.2 + time * 1.10 - warped.y * 1.2)
    );
    warped += 0.045 * w2;

    float w0 = well(warped, p0, 2.2);
    float wa = well(warped, p1, 1.9);
    float wb = well(warped, p2, 1.7);
    float wc = well(warped, p3, 2.1);
    float wd = well(warped, p4, 2.3);
    float sum = w0 + wa + wb + wc + wd;

    float3 col = (cDeep * w0 + cGlow * wa + cMid * wb + cSec * wc + cDeep * wd) / sum;

    // Flowing diagonal silk-aurora specular ribbon
    float diag = (norm.x * 0.82 + norm.y * 0.56)
        + 0.14 * sin(norm.y * 3.1 + time * 0.85 + drift.x * 0.6)
        + 0.09 * cos(norm.x * 2.7 - time * 0.72);
    float ribbon = exp(-pow((diag - 0.68) * 3.4, 2.0));
    float ribbon2 = exp(-pow((diag - 0.34) * 4.2, 2.0));
    col = mix(col, cGlow, ribbon * 0.34);
    col += cHi * (ribbon * 0.12 + ribbon2 * 0.055);

    // Gentle top/bottom framing vignette so typography & progress pills stay crisp
    float topV = smoothstep(0.28, 0.0, norm.y);
    float botV = smoothstep(0.66, 1.0, norm.y);
    col = mix(col, cDeep * 0.72, topV * 0.38 + botV * 0.54);

    // Subtle film dither eliminates 8-bit banding on OLED dark tones
    float n1 = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453);
    float n2 = fract(sin(dot(fragCoord + float2(1.7, 3.1), float2(39.346, 11.135))) * 43758.5453);
    col += (n1 - n2) * (1.2 / 255.0);

    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

// ---------------------------------------------------------------------------------------------
// the story's backdrop: the grey page, the colour over it, the giant words and the dots

/** what the backdrop shows on this frame; read only in draw */
internal interface BackdropSource {
    /** 0 = the grey page, 1 = all colour */
    fun colour(): Float
    fun dots(): Float
    /** 0 = the story's dark grey, 1 = the mochy page header's grey */
    fun toHeader(): Float
    fun palette(): MonthlyFluidPalette
    fun fluidSeconds(): Float
    fun driftX(): Float

    /** fills the giant words; returns how strongly [second] shows over [first], for two chapters crossfading */
    fun giant(first: GiantLook, second: GiantLook): Float
}

@Composable
internal fun RecapBackdropLayer(source: BackdropSource, giantSeconds: () -> Double, measurer: TextMeasurer, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize()) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val toHeader = source.toHeader()
                    drawRect(greyBackground(toHeader))
                    // the grey page darkens toward the bottom, like the mochy page under its header
                    val vignette = (1f - source.colour()) * (1f - toHeader)
                    if (vignette > 0.01f) {
                        drawRect(
                            Brush.verticalGradient(GreyVignette, startY = size.height * 0.7f, endY = size.height),
                            topLeft = Offset(0f, size.height * 0.7f),
                            size = Size(size.width, size.height * 0.3f),
                            alpha = vignette,
                        )
                    }
                },
        )
        FluidLiquidBackdrop(
            palette = source::palette,
            seconds = source::fluidSeconds,
            driftX = source::driftX,
            alpha = source::colour,
            modifier = Modifier.fillMaxSize(),
        )
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val painter = GiantPainter(measurer, this)
                    val first = GiantLook(4)
                    val second = GiantLook(4)
                    onDrawBehind {
                        val weight = source.giant(first, second)
                        val color = giantColor(source.toHeader(), source.colour())
                        val seconds = giantSeconds()
                        if (weight > 0.003f) painter.draw(this, second, seconds, color, size.height / 2f, weight)
                        painter.draw(this, first, seconds, color, size.height / 2f, 1f - weight)
                    }
                }
                .recapDots(color = { greyDots(source.toHeader()) }, alpha = source::dots),
        )
    }
}

/** the little mochy mark in the bottom-left corner of every page, and of what gets shared */
@Composable
internal fun RecapWatermark(modifier: Modifier, bottom: Dp) {
    Icon(
        painter = painterResource(R.drawable.ic_mochy_mark),
        contentDescription = null,
        tint = Color.White.copy(alpha = 0.42f),
        modifier = modifier
            .padding(start = 24.dp, bottom = bottom)
            .size(width = 19.dp, height = 21.dp),
    )
}

internal enum class StoryPhase { Intro, Running, Exiting }

/** the backdrop of the story on screen: the mochy page's column on the way in, the chapters, and back into the page header */
@Stable
internal class LiveBackdrop(
    private val timeline: RecapTimeline,
    private val bundle: () -> RecapBundle,
    private val month: String,
    private val day: String,
    private val liftPx: Float,
) : BackdropSource {
    var phase by mutableStateOf(StoryPhase.Intro)

    /** set behind the closed band on the way in: the one column becomes three */
    var introSplit by mutableStateOf(false)

    /** 0..1 through the way back into the page, on a linear clock; each part eases on its own */
    val exit = Animatable(0f)

    // how the backdrop looked when the way back started
    private var fromColour = 0f
    private var fromDots = 1f
    private val fromLook = GiantLook(4)

    private val home: Float get() = FastOutSlowInEasing.transform(seg(exit.value, 0f, 0.83f))

    private fun seconds(): Float = timeline.progress * timeline.currentChapter.durationSec

    // how far the chapter coming in has taken over; 1 when nothing is changing
    private fun blend(): Float = if (timeline.isTransitioning) AppleEaseInOut.transform(timeline.transitionT) else 1f

    private inline fun mixed(f: (RecapChapter, Float) -> Float): Float {
        val now = f(timeline.currentChapter, seconds())
        val out = timeline.outgoingChapter
        if (out == null || !timeline.isTransitioning) return now
        return lerpF(f(out, timeline.outgoingProgress * out.durationSec), now, blend())
    }

    override fun colour(): Float = when (phase) {
        StoryPhase.Intro -> 0f
        StoryPhase.Running -> mixed(GreyScript::colour)
        StoryPhase.Exiting -> fromColour * (1f - home)
    }

    override fun dots(): Float = when (phase) {
        StoryPhase.Intro -> 1f
        StoryPhase.Running -> mixed(GreyScript::dots)
        StoryPhase.Exiting -> lerpF(fromDots, 1f, home)
    }

    override fun toHeader(): Float = if (phase == StoryPhase.Exiting) home else 0f

    override fun palette(): MonthlyFluidPalette {
        val b = bundle()
        val now = b.livePaletteAt(timeline.currentChapter, timeline.progress)
        val out = timeline.outgoingChapter
        if (out == null || !timeline.isTransitioning) return now
        return lerp(b.livePaletteAt(out, timeline.outgoingProgress), now, blend())
    }

    override fun fluidSeconds(): Float = timeline.fluidSeconds

    // the liquid drifts on with the story, without a jump where one chapter flows into the next
    override fun driftX(): Float {
        val now = (timeline.currentIndex + timeline.progress) * 0.55f
        val out = timeline.outgoingChapter
        if (out == null || !timeline.isTransitioning) return now
        val outIndex = timeline.chapters.indexOf(out).coerceAtLeast(0)
        return lerpF((outIndex + timeline.outgoingProgress) * 0.55f, now, blend())
    }

    override fun giant(first: GiantLook, second: GiantLook): Float {
        when (phase) {
            StoryPhase.Intro -> {
                if (introSplit) GreyScript.giant(RecapChapter.HELLO, 0f, month, day, liftPx, first) else GreyScript.headerColumn(first)
                return 0f
            }
            StoryPhase.Exiting -> {
                exitLook(first)
                return 0f
            }
            StoryPhase.Running -> {
                GreyScript.giant(timeline.currentChapter, seconds(), month, day, liftPx, first)
                val out = timeline.outgoingChapter
                if (out == null || !timeline.isTransitioning) return 0f
                GreyScript.giant(out, timeline.outgoingProgress * out.durationSec, month, day, liftPx, second)
                return 1f - blend()
            }
        }
    }

    /** the chapters fade while the backdrop goes home */
    fun sceneAlpha(): Float = if (phase == StoryPhase.Exiting) 1f - FastOutSlowInEasing.transform(seg(exit.value, 0f, 0.45f)) else 1f

    /** 0 = the whole screen, 1 = clipped to the page header */
    fun headerClip(): Float = if (phase == StoryPhase.Exiting) Emphasized.transform(seg(exit.value, 0.14f, 1f)) else 0f

    /** remembers how the backdrop looks right now and starts the way home from it */
    fun beginExit() {
        fromColour = colour()
        fromDots = dots()
        GreyScript.giant(timeline.currentChapter, seconds(), month, day, liftPx, fromLook)
        phase = StoryPhase.Exiting
    }

    // the rows slide away, the plane turns back into the page's single column, and mochy fills it
    private fun exitLook(into: GiantLook) {
        val e = exit.value
        val from = fromLook
        val move = Emphasized.transform(seg(e, 0.13f, 1f))
        into.plane(
            rotation = lerpF(from.rotation, 90f, move),
            centerX = lerpF(from.centerX, GiantTextState.PageColumnCenterX, move),
            offsetY = lerpF(from.offsetY, 0f, move),
            scale = lerpF(from.scale, 1f, move),
            alpha = lerpF(from.alpha, 1f, FastOutSlowInEasing.transform(seg(e, 0f, 0.55f))),
        )
        val leave = FastOutSlowInEasing.transform(seg(e, 0f, 0.5f))
        for (i in -from.half..from.half) {
            val word = from.words[i + from.half]
            val fill = from.fills[i + from.half]
            when {
                i != 0 -> into.row(i, word, fill * (1f - leave), -1f)
                word == GiantWord && fill > 0.5f -> into.row(0, GiantWord, lerpF(fill, 1f, e), 1f)
                e < 0.4f && fill > 0f -> into.row(0, word, fill * (1f - seg(e, 0f, 0.4f)), -1f)
                else -> into.row(0, GiantWord, FastOutSlowInEasing.transform(seg(e, 0.4f, 1f)), 1f)
            }
        }
    }
}

/** the backdrop for one chapter on its own, as the video export draws it */
internal class ChapterBackdrop(
    private val bundle: RecapBundle,
    private val chapter: RecapChapter,
    private val progress: () -> Float,
    private val seconds: () -> Float,
    private val month: String,
    private val day: String,
    private val liftPx: Float,
) : BackdropSource {
    private fun at(): Float = progress() * chapter.durationSec

    override fun colour(): Float = GreyScript.colour(chapter, at())
    override fun dots(): Float = GreyScript.dots(chapter, at())
    override fun toHeader(): Float = 0f
    override fun palette(): MonthlyFluidPalette = bundle.livePaletteAt(chapter, progress())
    override fun fluidSeconds(): Float = seconds()
    override fun driftX(): Float = progress() * 0.55f

    override fun giant(first: GiantLook, second: GiantLook): Float {
        GreyScript.giant(chapter, at(), month, day, liftPx, first)
        return 0f
    }
}
