// RecapVisuals.kt
//
// The pieces the Mochy page, the recap story and Stats share: one clock, the dot grid, the giant
// slow-moving words behind everything, palettes read from a picture and odometer numbers. All of
// them animate in draw or layer lambdas only, so a running page redraws but never recomposes.

package com.mochyy.mochymusic.ui.screens.recap

import android.content.Context
import android.os.Build
import android.util.LruCache
import android.util.SparseArray
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.resize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Clock

/**
 * One time base for the page and the story. The giant words' positions are a pure function of it,
 * so when the story takes over from the page the column carries on exactly where it was.
 */
internal object RecapClock {
    private val epoch = System.nanoTime()
    fun seconds(frameNanos: Long): Double = (frameNanos - epoch) / 1_000_000_000.0
}

@Stable
internal class RecapTime {
    var frameNanos by mutableLongStateOf(System.nanoTime())

    val seconds: Double get() = RecapClock.seconds(frameNanos)

    /** Seconds wrapped to a small range, for sin/cos sway where float precision matters more than continuity. */
    val sway: Float get() = (seconds % 3600.0).toFloat()
}

/**
 * Ticks every frame while [running] and not [held]. Read it only inside draw/graphicsLayer lambdas.
 * [held] is read as a lambda so flipping it never recomposes the caller.
 */
@Composable
internal fun rememberRecapTime(running: Boolean = true, held: () -> Boolean = { false }): RecapTime {
    val time = remember { RecapTime() }
    val isHeld by rememberUpdatedState(held)
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        while (true) {
            if (isHeld()) snapshotFlow { isHeld() }.first { !it }
            withInfiniteAnimationFrameNanos { time.frameNanos = it }
        }
    }
    return time
}

// ---------------------------------------------------------------------------------------------
// Easing

internal fun easeOutCubic(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)
internal fun easeInCubic(t: Float): Float = t * t * t
internal fun easeInOutCubic(t: Float): Float =
    if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).let { it * it * it } / 2f

internal fun easeOutBack(t: Float, overshoot: Float = 1.5f): Float {
    val c3 = overshoot + 1f
    val x = t - 1f
    return 1f + c3 * x * x * x + overshoot * x * x
}

internal fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Item [index] of [count]'s share of a staggered 0..1 [progress]; each item runs for [length] of it. */
internal fun stagger(progress: Float, index: Int, count: Int, length: Float = 0.55f): Float {
    if (count <= 1) return progress.coerceIn(0f, 1f)
    val start = index * (1f - length) / (count - 1)
    return ((progress - start) / length).coerceIn(0f, 1f)
}

// ---------------------------------------------------------------------------------------------
// Dot grid

/** The square dot pattern behind the page header and the story: one tiled shader, one draw. */
internal fun Modifier.recapDots(
    color: () -> Color,
    alpha: () -> Float = { 1f },
    spacing: Dp = 17.dp,
    radius: Dp = 1.3.dp,
): Modifier = drawWithCache {
    val step = spacing.toPx().roundToInt().coerceAtLeast(4)
    val tile = ImageBitmap(step, step)
    androidx.compose.ui.graphics.Canvas(tile).drawCircle(
        Offset(step / 2f, step / 2f),
        radius.toPx(),
        Paint().apply {
            this.color = Color.White
            isAntiAlias = true
        },
    )
    val brush = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    var lastColor = Color.Unspecified
    var filter: ColorFilter? = null
    // behind the content: over the giant words (drawn before this), under any children
    onDrawBehind {
        val a = alpha()
        if (a <= 0.004f) return@onDrawBehind
        val c = color()
        if (c != lastColor) {
            lastColor = c
            filter = ColorFilter.tint(c, BlendMode.SrcIn)
        }
        drawRect(brush, alpha = a, colorFilter = filter)
    }
}

// ---------------------------------------------------------------------------------------------
// Giant words

/** The text-plane font size: one size everywhere, so a column handed between screens matches. */
internal val GiantFontSize = 178.dp

@Stable
internal class GiantRow(word: String, filled: Boolean) {
    var word by mutableStateOf(word)

    /** 0 = empty, 1 = full. Falling, it slides out to [side]; rising, it slides in from [side]. */
    val fill = Animatable(if (filled) 1f else 0f)
    var side by mutableFloatStateOf(1f)

    suspend fun slideOut(durationMs: Int = 520) {
        side = -1f
        fill.animateTo(0f, androidx.compose.animation.core.tween(durationMs, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }

    suspend fun slideIn(newWord: String = word, durationMs: Int = 900) {
        if (fill.value <= 0.001f) {
            word = newWord
        } else if (newWord != word) {
            slideOut()
            word = newWord
        }
        side = 1f
        fill.animateTo(1f, androidx.compose.animation.core.tween(durationMs, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
}

/**
 * Rows of one huge word, endlessly sliding. Rotated 90° the rows read as columns (the page header
 * shows only row 0, hugging the right edge); turning the plane back is the story's "warp" from
 * columns into rows. Rows are indexed -[half]..[half] from the plane's centre.
 */
@Stable
internal class GiantTextState(word: String, val half: Int = 4, filledRows: IntRange = 0..0) {
    val rows: List<GiantRow> = (-half..half).map { GiantRow(word, it in filledRows) }
    fun row(index: Int): GiantRow = rows[index + half]

    val rotation = Animatable(90f)

    /** Plane centre as a fraction of the width. */
    val centerX = Animatable(PageColumnCenterX)

    /** Plane centre's offset from the vertical middle, in px, screen space. */
    val offsetY = Animatable(0f)
    val scale = Animatable(1f)
    val alpha = Animatable(1f)

    /** Read in draw, so a colour made of animated values follows them without recomposing. */
    var color: () -> Color = { Color(0xFF272727) }

    companion object {
        const val PageColumnCenterX = 0.86f
    }
}

/** one frame of the giant words, the plane and every row, filled in place so drawing allocates nothing */
internal class GiantLook(val half: Int) {
    var rotation = 90f
    var centerX = GiantTextState.PageColumnCenterX
    var offsetY = 0f
    var scale = 1f
    var alpha = 1f
    val words = Array(2 * half + 1) { "" }
    val fills = FloatArray(2 * half + 1)
    val sides = FloatArray(2 * half + 1) { 1f }

    fun plane(rotation: Float, centerX: Float, offsetY: Float, scale: Float, alpha: Float) {
        this.rotation = rotation
        this.centerX = centerX
        this.offsetY = offsetY
        this.scale = scale
        this.alpha = alpha
    }

    fun row(index: Int, word: String, fill: Float, side: Float) {
        val i = index + half
        words[i] = word
        fills[i] = fill
        sides[i] = side
    }

    fun clearRows() {
        fills.fill(0f)
    }

    fun copyFrom(other: GiantLook) {
        plane(other.rotation, other.centerX, other.offsetY, other.scale, other.alpha)
        other.words.copyInto(words)
        other.fills.copyInto(fills)
        other.sides.copyInto(sides)
    }
}

/** Half-resolution bitmaps of each word, so a 178dp glyph run is a textured quad, not a path fill. */
private class GiantWordCache(private val measurer: TextMeasurer) {
    class Word(val image: ImageBitmap, val tileWidth: Float, val drawSize: IntSize, val capCenterY: Float)

    private val words = HashMap<String, Word>()

    fun get(word: String, fontPx: Float, density: Density): Word = words.getOrPut(word) {
        val renderScale = 0.5f
        val sizePx = fontPx * renderScale
        val style = TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (sizePx / density.density / density.fontScale).sp,
            letterSpacing = (-0.03).em,
            color = Color.White,
        )
        val layout = measurer.measure(word, style, softWrap = false, maxLines = 1, overflow = TextOverflow.Visible)
        val w = layout.size.width.coerceAtLeast(1)
        val h = layout.size.height.coerceAtLeast(1)
        val image = ImageBitmap(w, h)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image), Size(w.toFloat(), h.toFloat())) {
            drawText(layout)
        }
        // Inter's cap height is ~0.727 em: centre the capitals, not the line box, on the row
        val capCenter = layout.firstBaseline - 0.727f * sizePx / 2f
        Word(
            image = image,
            tileWidth = (w + sizePx * 0.22f) / renderScale,
            drawSize = IntSize((w / renderScale).roundToInt(), (h / renderScale).roundToInt()),
            capCenterY = capCenter / renderScale,
        )
    }
}

/** draws giant looks; made once per drawWithCache since it holds the word bitmaps */
internal class GiantPainter(measurer: TextMeasurer, density: Density) {
    private val cache = GiantWordCache(measurer)
    private val fontPx = with(density) { GiantFontSize.toPx() }
    private val pitch = 0.727f * fontPx * 1.16f
    private val baseSpeed = with(density) { 22.dp.toPx() }
    private var lastColor = Color.Unspecified
    private var filter: ColorFilter? = null

    // alpha multiplies the look's own, for two looks crossfading
    fun draw(scope: DrawScope, look: GiantLook, seconds: Double, color: Color, centerY: Float, alpha: Float = 1f) {
        val planeAlpha = look.alpha * alpha
        if (planeAlpha <= 0.003f) return
        scope.drawPlane(look, seconds, color, centerY, planeAlpha)
    }

    private fun DrawScope.drawPlane(look: GiantLook, seconds: Double, color: Color, centerY: Float, planeAlpha: Float) {
        if (color != lastColor) {
            lastColor = color
            filter = ColorFilter.tint(color, BlendMode.SrcIn)
        }
        val span = hypot(size.width, size.height) * 1.1f / look.scale.coerceAtLeast(0.2f)
        withTransform({
            translate(look.centerX * size.width, centerY + look.offsetY)
            rotate(look.rotation, pivot = Offset.Zero)
            scale(look.scale, look.scale, pivot = Offset.Zero)
        }) {
            for (i in look.fills.indices) {
                val fill = look.fills[i]
                if (fill <= 0.002f) continue
                val index = i - look.half
                val word = cache.get(look.words[i], fontPx, this)
                val direction = if (index % 2 == 0) -1.0 else 1.0
                val speed = baseSpeed * (1.0 + 0.18 * ((index + 8) % 3))
                val phase = ((seconds * speed) % word.tileWidth) * direction
                val slide = (1f - easeOutCubic(fill)) * span * look.sides[i]
                val base = phase.toFloat() + slide
                val tiles = ceil((base + span / 2f) / word.tileWidth)
                var x = base - tiles * word.tileWidth
                val top = index * pitch - word.capCenterY
                while (x < span / 2f) {
                    drawImage(
                        image = word.image,
                        dstOffset = IntOffset(x.roundToInt(), top.roundToInt()),
                        dstSize = word.drawSize,
                        alpha = planeAlpha * fill,
                        colorFilter = filter,
                    )
                    x += word.tileWidth
                }
            }
        }
    }
}

/**
 * Draws a [GiantTextState] across the whole of its bounds. [centerY] puts the plane's centre
 * somewhere other than the middle - the page header pins it to the middle of the *screen*, so the
 * column it shows is the very one the full-screen story continues.
 */
internal fun Modifier.giantText(
    state: GiantTextState,
    time: RecapTime,
    measurer: TextMeasurer,
    centerY: (DrawScope.() -> Float)? = null,
): Modifier = drawWithCache {
    val painter = GiantPainter(measurer, this)
    val look = GiantLook(state.half)
    onDrawBehind {
        look.plane(state.rotation.value, state.centerX.value, state.offsetY.value, state.scale.value, state.alpha.value)
        state.rows.forEachIndexed { i, row -> look.row(i - state.half, row.word, row.fill.value, row.side) }
        painter.draw(this, look, time.seconds, state.color(), centerY?.invoke(this) ?: (size.height / 2f))
    }
}

// ---------------------------------------------------------------------------------------------
// Palette from a picture

/** Four tones taken from a cover or an artist photo, dark enough that white text always reads. */
@Stable
internal class RecapPalette(val c0: Color, val c1: Color, val c2: Color, val c3: Color) {
    companion object {
        /** The mock's red, for when a picture can't be read. */
        val Fallback = RecapPalette(Color(0xFF732C2A), Color(0xFF7A3B26), Color(0xFF4E1D1C), Color(0xFF6B3324))
    }
}

internal object RecapPalettes {
    private val cache = LruCache<String, RecapPalette>(24)

    suspend fun extract(context: Context, url: String?): RecapPalette {
        if (url.isNullOrBlank()) return RecapPalette.Fallback
        cache.get(url)?.let { return it }
        return try {
            withContext(Dispatchers.IO) {
                val request = ImageRequest.Builder(context)
                    .data(url.resize(120, 120))
                    .size(96, 96)
                    .allowHardware(false)
                    .build()
                val bitmap = context.imageLoader.execute(request).image?.toBitmap()
                    ?: return@withContext RecapPalette.Fallback
                val palette = withContext(Dispatchers.Default) {
                    val p = Palette.from(bitmap).maximumColorCount(16).generate()
                    val dominant = p.swatches.maxByOrNull { it.population }?.rgb ?: return@withContext RecapPalette.Fallback
                    RecapPalette(
                        c0 = tone(dominant, 0.30f, 0f),
                        c1 = tone(p.vibrantSwatch?.rgb ?: p.lightVibrantSwatch?.rgb ?: dominant, 0.35f, 14f),
                        c2 = tone(p.darkVibrantSwatch?.rgb ?: p.darkMutedSwatch?.rgb ?: dominant, 0.19f, -10f),
                        c3 = tone(p.mutedSwatch?.rgb ?: p.lightMutedSwatch?.rgb ?: dominant, 0.26f, 24f),
                    )
                }
                cache.put(url, palette)
                palette
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            RecapPalette.Fallback
        }
    }

    // the swatch's hue at a fixed lightness, saturation capped; [hueShift] keeps two swatches of
    // the same colour from collapsing into one flat tone
    private fun tone(argb: Int, lightness: Float, hueShift: Float): Color {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(argb, hsl)
        val grey = hsl[1] < 0.08f
        hsl[0] = (hsl[0] + if (grey) 0f else hueShift + 360f) % 360f
        hsl[1] = if (grey) hsl[1] else hsl[1].coerceIn(0.32f, 0.68f)
        hsl[2] = lightness
        return Color(ColorUtils.HSLToColor(hsl))
    }
}

// ---------------------------------------------------------------------------------------------
// Directional motion blur (cached & quantized for zero-allocation 60/120fps motion)

private val MotionBlurXCache = SparseArray<RenderEffect>()
private val MotionBlurYCache = SparseArray<RenderEffect>()
private val MotionBlurIsoCache = SparseArray<RenderEffect>()

private fun cachedDirectionalBlur(cache: SparseArray<RenderEffect>, radius: Float, axis: Int): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !com.mochyy.mochymusic.ui.utils.AppMotion.elementBlur) return null
    if (radius <= 0.6f) return null
    val clamped = radius.coerceAtMost(28f)
    val key = (clamped * 2f).roundToInt().coerceAtLeast(1)
    cache.get(key)?.let { return it }
    val primary = key / 2f
    val secondary = (primary * 0.26f).coerceAtLeast(0.5f)
    val rx = when (axis) {
        0 -> primary
        1 -> secondary
        else -> primary
    }
    val ry = when (axis) {
        0 -> secondary
        1 -> primary
        else -> primary
    }
    return BlurEffect(rx, ry, TileMode.Decal).also { cache.put(key, it) }
}

internal fun directionalBlurX(radius: Float): RenderEffect? = cachedDirectionalBlur(MotionBlurXCache, radius, axis = 0)
internal fun directionalBlurY(radius: Float): RenderEffect? = cachedDirectionalBlur(MotionBlurYCache, radius, axis = 1)
internal fun softElementBlur(radius: Float): RenderEffect? = cachedDirectionalBlur(MotionBlurIsoCache, radius, axis = 2)

// ---------------------------------------------------------------------------------------------
// Odometer

// elegant iOS-style odometer: short, deliberate per-digit rolls with subtle depth scale and soft vertical blur
@Composable
internal fun OdometerText(
    text: String,
    style: TextStyle,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: () -> Color = { style.color },
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tnum = remember(style) { style.copy(fontFeatureSettings = "tnum") }
    val full = remember(text, tnum) { measurer.measure(text, tnum, softWrap = false, maxLines = 1) }
    val lefts = remember(full) { FloatArray(text.length) { full.getBoundingBox(it).left } }
    val glyphs = remember(text, tnum) {
        val chars = (text.toSet() + ('0'..'9')).filter { it != ' ' }
        chars.associateWith { measurer.measure(it.toString(), tnum, softWrap = false, maxLines = 1) }
    }
    // each digit rolls only a few graceful steps (like iOS numericText), slightly more on lower places
    val stepCounts = remember(text) {
        IntArray(text.length).also { counts ->
            var runPos = 0
            for (i in text.indices) {
                val ch = text[i]
                when {
                    ch.isDigit() -> {
                        val digit = ch - '0'
                        counts[i] = if (runPos == 0) {
                            if (digit > 0) digit.coerceIn(1, 3) else 1
                        } else {
                            (2 + runPos).coerceAtMost(5)
                        }
                        runPos++
                    }
                    ch == ',' || ch == '.' -> {
                        // keep the digit run going across grouping separators (e.g. 2,324)
                    }
                    else -> runPos = 0
                }
            }
        }
    }
    val width = with(density) { full.size.width.toDp() }
    val height = with(density) { full.size.height.toDp() }
    Spacer(
        modifier = modifier
            .size(width, height)
            .drawWithCache {
                val lineH = full.size.height.toFloat()
                val travel = lineH * 0.56f
                val maxBlur = lineH * 0.055f
                val canBlur = Build.VERSION.SDK_INT >= 31
                val layers = if (canBlur) Array(text.length) { obtainGraphicsLayer() } else null
                onDrawBehind {
                    val p = progress().coerceIn(0f, 1f)
                    val c = color()
                    for (i in text.indices) {
                        val ch = text[i]
                        if (ch == ' ') continue
                        val local = stagger(p, i, text.length, length = 0.74f)
                        if (local <= 0f) continue
                        val glyph = glyphs[ch] ?: continue
                        val x = lefts[i]
                        if (local >= 0.998f) {
                            drawText(glyph, color = c, topLeft = Offset(x, 0f))
                            continue
                        }
                        val eased = AppleSmooth.transform(local)
                        val fadeIn = smootherStep((local * 3.2f).coerceIn(0f, 1f))
                        if (ch.isDigit()) {
                            val total = stepCounts[i]
                            val startDigit = Math.floorMod((ch - '0') - total, 10)
                            val value = total * eased
                            val base = floor(value).toInt().coerceAtMost(total)
                            val frac = if (base >= total) 0f else (value - base)
                            val eps = 0.015f
                            val hi = (local + eps).coerceAtMost(1f)
                            val lo = (local - eps).coerceAtLeast(0f)
                            val slope = (AppleSmooth.transform(hi) - AppleSmooth.transform(lo)) / (hi - lo).coerceAtLeast(0.001f)
                            val speed = total * slope
                            val blur = maxBlur * ((speed - 1.0f) / 7.5f).coerceIn(0f, 1f)
                            val current = glyphs['0' + Math.floorMod(startDigit + base, 10)] ?: glyph
                            val next = glyphs['0' + Math.floorMod(startDigit + base + 1, 10)] ?: glyph
                            val gw = glyph.size.width.toFloat()
                            rollingGlyph(layers?.get(i), blur, x, glyph.size.width, lineH, travel) { weight ->
                                val outScale = lerpF(1f, 0.88f, frac)
                                val outAlpha = (1f - frac) * (1f - frac * 0.25f) * fadeIn * weight
                                if (outAlpha > 0.004f) {
                                    withTransform({
                                        translate(top = -frac * travel)
                                        scale(outScale, outScale, pivot = Offset(gw * 0.5f, lineH * 0.5f))
                                    }) {
                                        drawText(current, color = c, alpha = outAlpha)
                                    }
                                }
                                if (frac > 0.001f) {
                                    val inScale = lerpF(0.88f, 1f, frac)
                                    val inAlpha = frac * (0.75f + 0.25f * frac) * fadeIn * weight
                                    if (inAlpha > 0.004f) {
                                        withTransform({
                                            translate(top = (1f - frac) * travel)
                                            scale(inScale, inScale, pivot = Offset(gw * 0.5f, lineH * 0.5f))
                                        }) {
                                            drawText(next, color = c, alpha = inAlpha)
                                        }
                                    }
                                }
                            }
                        } else {
                            val gw = glyph.size.width.toFloat()
                            val sc = lerpF(0.92f, 1f, eased)
                            val blur = (1f - eased) * maxBlur * 0.45f
                            rollingGlyph(layers?.get(i), blur, x, glyph.size.width, lineH, travel) { weight ->
                                withTransform({
                                    translate(top = (1f - eased) * lineH * 0.24f)
                                    scale(sc, sc, pivot = Offset(gw * 0.5f, lineH * 0.5f))
                                }) {
                                    drawText(glyph, color = c, alpha = fadeIn * weight)
                                }
                            }
                        }
                    }
                }
            },
    )
}

// one character of the odometer: through its own vertically blurred layer while it moves, a soft smear before android 12
private inline fun DrawScope.rollingGlyph(
    layer: GraphicsLayer?,
    blur: Float,
    x: Float,
    glyphWidth: Int,
    lineH: Float,
    travel: Float,
    crossinline glyph: DrawScope.(weight: Float) -> Unit,
) {
    val effect = if (blur > 0.6f) directionalBlurY(blur) else null
    if (effect == null) {
        if (blur > 0.6f && layer == null) {
            // no blur effect before android 12: faint copies along the motion add up to one glyph
            translate(left = x) { glyph(0.55f) }
            val d = blur * 0.55f
            translate(left = x, top = -d) { glyph(0.225f) }
            translate(left = x, top = d) { glyph(0.225f) }
            return
        }
        translate(left = x) { glyph(1f) }
        return
    }
    if (layer != null) {
        val pad = (blur * 3f).roundToInt().coerceAtLeast(4)
        val cellW = glyphWidth + pad * 2
        val cellH = (lineH + travel * 2f).roundToInt() + pad * 2
        layer.renderEffect = effect
        layer.record(IntSize(cellW, cellH)) {
            translate(left = pad.toFloat(), top = pad + travel) { glyph(1f) }
        }
        layer.topLeft = IntOffset((x - pad).roundToInt(), (-travel - pad).roundToInt())
        drawLayer(layer)
        return
    }
    translate(left = x) { glyph(1f) }
}
