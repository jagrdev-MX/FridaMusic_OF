// behind every yearly page: the concept's diagonal gradient, and on the highlights a run of lightly streaked photos sliding in from the right

package com.mochyy.mochymusic.ui.screens.recap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.mochyy.mochymusic.ui.component.asAgslPaintShader
import com.mochyy.mochymusic.ui.component.createAgslShader
import com.mochyy.mochymusic.ui.component.setAgslInputShader
import com.mochyy.mochymusic.ui.component.setAgslUniform
import com.mochyy.mochymusic.ui.utils.resize
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------
// the colours, taken off the concept frames

// four colours along a slanted line from the top left, where they sit on it in concept pixels, and the dark band under the status bar
@Immutable
internal class RewarpTone(
    val glow: Color,
    val mid: Color,
    val low: Color,
    val bottom: Color,
    val stops: FloatArray,
    val slant: Float,
    val scrim: Float,
)

internal object RewarpTones {
    // teal into indigo into olive: the opening, "a small part of them" and the close
    val Aurora = RewarpTone(Color(0xFF5E908C), Color(0xFF514CAB), Color(0xFF3D3944), Color(0xFF35321C), floatArrayOf(180f, 450f, 780f, 930f), 0.46f, 1f)

    // coral into sand, under the minutes
    val Warm = RewarpTone(Color(0xFFBD6565), Color(0xFFA28985), Color(0xFF9E8B7E), Color(0xFF9A8068), floatArrayOf(180f, 420f, 620f, 900f), 0.30f, 1f)

    // coral into mauve into brown, the artist pages
    val Rose = RewarpTone(Color(0xFFC76969), Color(0xFF9F807E), Color(0xFF8B6C6A), Color(0xFF7E5A57), floatArrayOf(180f, 430f, 690f, 900f), 0.36f, 1f)

    // violet into slate into teal, the songs and the album
    val Violet = RewarpTone(Color(0xFF936DC7), Color(0xFF8288A0), Color(0xFF6D848E), Color(0xFF577E7E), floatArrayOf(180f, 420f, 660f, 900f), 0.38f, 1f)

    // the same, lifted to the very top with no dark band, for the genre page
    val VioletBright = RewarpTone(Color(0xFF9E5CE0), Color(0xFF887DAE), Color(0xFF778795), Color(0xFF577E7E), floatArrayOf(30f, 330f, 540f, 900f), 0.38f, 0f)

    val Scrim = Color(0xFF1E2F3A)

    fun of(chapter: RewarpChapter): RewarpTone = when (chapter) {
        RewarpChapter.INTRO, RewarpChapter.SMALL_PART, RewarpChapter.OUTRO -> Aurora
        RewarpChapter.MINUTES -> Warm
        RewarpChapter.ARTIST, RewarpChapter.ARTIST_LIST, RewarpChapter.STREAK -> Rose
        RewarpChapter.GENRE -> VioletBright
        else -> Violet
    }
}

// ---------------------------------------------------------------------------------------------
// one frame of the backdrop

// filled in place every frame, so drawing the backdrop allocates nothing
internal class RewarpSky {
    // glow, mid, low and bottom as rgb, then the four stops, the slant and the scrim
    val tone = FloatArray(20)
    var photoA: String? = null
    var amountA = 0f
    var slideA = 0f
    var smearA = 0f
    var photoB: String? = null
    var amountB = 0f
    var slideB = 0f
    var smearB = 0f

    // every picture showing this frame, before the two strongest are kept
    private val urls = arrayOfNulls<String>(MaxCandidates)
    private val amounts = FloatArray(MaxCandidates)
    private val slides = FloatArray(MaxCandidates)
    private val smears = FloatArray(MaxCandidates)
    private val orders = FloatArray(MaxCandidates)
    private var count = 0

    fun clearPhotos() {
        count = 0
        photoA = null
        amountA = 0f
        photoB = null
        amountB = 0f
    }

    fun offer(url: String, amount: Float, slide: Float, smear: Float, order: Float) {
        if (count == MaxCandidates) return
        urls[count] = url
        amounts[count] = amount
        slides[count] = slide
        smears[count] = smear
        orders[count] = order
        count++
    }

    // keeps the two strongest pictures, the newer one on top
    fun settle() {
        var first = -1
        var second = -1
        for (i in 0 until count) {
            when {
                first < 0 || amounts[i] > amounts[first] -> {
                    second = first
                    first = i
                }
                second < 0 || amounts[i] > amounts[second] -> second = i
            }
        }
        if (first < 0) return
        val older = if (second >= 0 && orders[second] < orders[first]) second else first
        val newer = if (older == first) second else first
        photoA = urls[older]
        amountA = amounts[older]
        slideA = slides[older]
        smearA = smears[older]
        if (newer >= 0) {
            photoB = urls[newer]
            amountB = amounts[newer]
            slideB = slides[newer]
            smearB = smears[newer]
        }
    }

    private companion object {
        const val MaxCandidates = 6
    }
}

@Immutable
internal class RewarpPhoto(val bitmap: Bitmap, val shownFrom: Float)

// how long one picture takes to hand over to the next
private const val PhotoFade = 1.0f

// the backdrop at story second [t]: the page colours blended across each hand-off, and the pictures sliding through
internal fun RewarpBundle.skyAt(
    chapters: List<RewarpChapter>,
    starts: FloatArray,
    t: Float,
    photos: Map<String, RewarpPhoto>,
    out: RewarpSky,
) {
    var index = 0
    for (i in chapters.indices) if (t >= starts[i] - 0.3f) index = i
    val tone = RewarpTones.of(chapters[index])
    val previous = if (index > 0) RewarpTones.of(chapters[index - 1]) else tone
    val blend = smootherStep(seg(t, starts[index] - 0.3f, starts[index] + 1.1f))
    writeTone(previous, tone, if (index > 0) blend else 1f, out.tone)

    out.clearPhotos()
    for (i in (index - 1).coerceAtLeast(0)..(index + 1).coerceAtMost(chapters.lastIndex)) {
        val track = photoTrack(chapters[i]) ?: continue
        offerTrack(track, t - starts[i], starts[i], t, photos, out)
    }
    out.settle()
}

// the picture a page's run is on at local second [s], and the one it's handing over from
private fun offerTrack(track: PhotoTrack, s: Float, pageStart: Float, t: Float, photos: Map<String, RewarpPhoto>, out: RewarpSky) {
    if (s < track.enterAt) return
    val n = track.urls.size
    var current = floor((s - track.enterAt) / track.hold).toInt()
    if (!track.loop) current = current.coerceAtMost(n - 1)
    for (j in (current - 1).coerceAtLeast(0)..current) {
        val start = track.enterAt + j * track.hold
        // a picture that would only flash in as the page leaves is skipped
        if (j > 0 && start > track.leaveAt - 0.5f) continue
        val nextStart = start + track.hold
        val hasNext = (track.loop || j < n - 1) && nextStart <= track.leaveAt - 0.5f
        val handover = if (hasNext) nextStart else track.leaveAt
        val url = track.urls[j % n]
        val photo = photos[url] ?: continue
        val inT = smoothSeg(s, start, start + PhotoFade)
        val outT = morphSeg(s, handover, handover + PhotoFade)
        val shown = smootherStep(seg(t, photo.shownFrom, photo.shownFrom + 0.8f))
        val amount = inT * (1f - outT) * shown
        if (amount <= 0.003f) continue
        // a slow drift left the whole time it's up, quicker as it comes in and as it goes
        val life = seg(s, start, handover + PhotoFade)
        val slide = lerpF(0.06f, -0.06f, life) + 0.16f * (1f - inT) - 0.16f * outT
        val smear = 0.025f * (sin(PI.toFloat() * inT) + sin(PI.toFloat() * outT))
        out.offer(url, amount, slide, smear, pageStart + start)
    }
}

private fun writeTone(a: RewarpTone, b: RewarpTone, t: Float, out: FloatArray) {
    fun put(at: Int, x: Color, y: Color) {
        out[at] = lerpF(x.red, y.red, t)
        out[at + 1] = lerpF(x.green, y.green, t)
        out[at + 2] = lerpF(x.blue, y.blue, t)
    }
    put(0, a.glow, b.glow)
    put(3, a.mid, b.mid)
    put(6, a.low, b.low)
    put(9, a.bottom, b.bottom)
    for (k in 0 until 4) out[12 + k] = lerpF(a.stops[k], b.stops[k], t)
    out[16] = lerpF(a.slant, b.slant, t)
    out[17] = lerpF(a.scrim, b.scrim, t)
}

// ---------------------------------------------------------------------------------------------
// the pictures

// big enough that the face or cover still reads once it's laid over the colour
private const val PhotoPx = 320

// one highlight picture, small and already streaked sideways, so the shader only has to slide it; lightly, so it feels like motion and still reads
internal suspend fun loadRewarpPhoto(context: Context, url: String): Bitmap? = loadStreaked(context, url, along = 4, across = 1)

// the year card's glow: the same picture streaked hard, so only its colours and light run across the top of the card
internal suspend fun loadCardStreak(context: Context, url: String): Bitmap? = loadStreaked(context, url, along = 16, across = 3)

private suspend fun loadStreaked(context: Context, url: String, along: Int, across: Int): Bitmap? {
    val source = withContext(Dispatchers.IO) {
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(url.resize(PhotoPx * 2, PhotoPx * 2))
                .size(PhotoPx * 2, PhotoPx * 2)
                .allowHardware(false)
                .build()
            context.imageLoader.execute(request).image?.toBitmap()
        }.getOrNull()
    } ?: return null
    return withContext(Dispatchers.Default) { runCatching { streaked(source, along, across) }.getOrNull() }
}

// a centred square, blurred a long way sideways and only a little up and down, like a photo taken while panning
private fun streaked(source: Bitmap, along: Int, across: Int): Bitmap {
    val side = minOf(source.width, source.height).coerceAtLeast(1)
    val cropped = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
    val square = Bitmap.createScaledBitmap(cropped, PhotoPx, PhotoPx, true)
    val px = IntArray(PhotoPx * PhotoPx)
    square.getPixels(px, 0, PhotoPx, 0, 0, PhotoPx, PhotoPx)
    repeat(2) { boxBlur(px, PhotoPx, radius = along, horizontal = true) }
    boxBlur(px, PhotoPx, radius = across, horizontal = false)
    return Bitmap.createBitmap(px, PhotoPx, PhotoPx, Bitmap.Config.ARGB_8888)
}

// one running-sum box blur along every row or column, the edges held at their last pixel
private fun boxBlur(px: IntArray, size: Int, radius: Int, horizontal: Boolean) {
    val line = IntArray(size)
    val window = radius * 2 + 1
    for (a in 0 until size) {
        for (b in 0 until size) line[b] = px[if (horizontal) a * size + b else b * size + a]
        var r = 0
        var g = 0
        var bl = 0
        for (k in -radius..radius) {
            val c = line[k.coerceIn(0, size - 1)]
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            bl += c and 0xFF
        }
        for (b in 0 until size) {
            px[if (horizontal) a * size + b else b * size + a] =
                (0xFF shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (bl / window)
            val leaving = line[(b - radius).coerceIn(0, size - 1)]
            val entering = line[(b + radius + 1).coerceIn(0, size - 1)]
            r += ((entering shr 16) and 0xFF) - ((leaving shr 16) and 0xFF)
            g += ((entering shr 8) and 0xFF) - ((leaving shr 8) and 0xFF)
            bl += (entering and 0xFF) - (leaving and 0xFF)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// drawing it

private val sharedSkyShader: Any? by lazy {
    if (Build.VERSION.SDK_INT >= 33) {
        runCatching { createAgslShader(SkyShaderSource) }
            .onFailure { Log.e("RewarpBackdrop", "The yearly backdrop shader didn't compile", it) }
            .getOrNull()
    } else {
        null
    }
}

// the gradient and pictures; on screen it's drawn at half size, and full size for an export
@Composable
internal fun RewarpBackdrop(
    sky: (RewarpSky) -> Unit,
    photos: Map<String, RewarpPhoto>,
    forExport: Boolean,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier = modifier
            .then(if (forExport) Modifier else Modifier.halfScaleLayer())
            .drawWithCache {
                val frame = RewarpSky()
                val shaders = HashMap<String, BitmapShader>()
                val images = HashMap<String, ImageBitmap>()
                for ((url, photo) in photos) {
                    shaders[url] = BitmapShader(photo.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                        if (Build.VERSION.SDK_INT >= 33) filterMode = BitmapShader.FILTER_MODE_LINEAR
                    }
                    images[url] = photo.bitmap.asImageBitmap()
                }
                val blank = BitmapShader(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                val shader = sharedSkyShader
                val brush = if (shader != null && Build.VERSION.SDK_INT >= 33) ShaderBrush(shader.asAgslPaintShader()) else null
                val fallback = SkyFallback()
                onDrawBehind {
                    sky(frame)
                    val useAgsl = shader != null && brush != null && Build.VERSION.SDK_INT >= 33 &&
                        drawContext.canvas.nativeCanvas.isHardwareAccelerated
                    if (useAgsl) {
                        SkyUniforms.apply(
                            shader = shader,
                            w = size.width,
                            h = size.height,
                            sky = frame,
                            coverA = frame.photoA?.let(shaders::get) ?: blank,
                            coverB = frame.photoB?.let(shaders::get) ?: blank,
                        )
                        drawRect(brush)
                    } else {
                        fallback.draw(this, frame, images)
                    }
                }
            },
    )
}

// half size, scaled back up: the gradient never shows it, and the photo stays clear where a quarter size smeared it
private fun Modifier.halfScaleLayer(): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val small = measurable.measure(Constraints.fixed(((width + 1) / 2).coerceAtLeast(1), ((height + 1) / 2).coerceAtLeast(1)))
    layout(width, height) {
        small.placeWithLayer(0, 0) {
            scaleX = 2f
            scaleY = 2f
            transformOrigin = TransformOrigin(0f, 0f)
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }
}

// before android 13, and on a software canvas: the same gradient from brushes and the streaked pictures laid on plainly
private class SkyFallback {
    private val lastTone = FloatArray(20) { -1f }
    private var gradient: Brush? = null
    private var gradientSize = 0L
    private var scrim: Brush? = null

    fun draw(scope: DrawScope, sky: RewarpSky, images: Map<String, ImageBitmap>) {
        scope.paint(sky, images)
    }

    private fun DrawScope.paint(sky: RewarpSky, images: Map<String, ImageBitmap>) {
        val sizeKey = (size.width.roundToInt().toLong() shl 32) or size.height.roundToInt().toLong()
        if (gradient == null || sizeKey != gradientSize || !sky.tone.contentEquals(lastTone)) {
            sky.tone.copyInto(lastTone)
            gradientSize = sizeKey
            gradient = toneBrush(sky.tone, size.width, size.height)
            scrim = Brush.verticalGradient(
                0f to RewarpTones.Scrim.copy(alpha = sky.tone[17]),
                1f to Color.Transparent,
                startY = 0f,
                endY = size.height * 0.19f,
            )
        }
        drawRect(gradient!!)
        drawPicture(images[sky.photoA ?: ""], sky.amountA, sky.slideA)
        drawPicture(images[sky.photoB ?: ""], sky.amountB, sky.slideB)
        if (sky.tone[17] > 0.003f) drawRect(scrim!!)
    }

    private fun DrawScope.drawPicture(image: ImageBitmap?, amount: Float, slide: Float) {
        if (image == null || amount <= 0.003f) return
        val side = size.height * 1.08f
        val left = (size.width - side) / 2f + slide * side
        drawImage(
            image = image,
            dstOffset = IntOffset(left.roundToInt(), ((size.height - side) / 2f).roundToInt()),
            dstSize = IntSize(side.roundToInt(), side.roundToInt()),
            alpha = (amount * 0.45f).coerceIn(0f, 1f),
        )
    }

    // the slanted gradient: colour follows y + slant * x in concept pixels, so the line runs along that direction
    private fun toneBrush(tone: FloatArray, w: Float, h: Float): Brush {
        val sx = w / 401f
        val sy = h / 874f
        val ax = tone[16] / sx
        val ay = 1f / sy
        val reach = tone[15]
        val dot = (ax * ax + ay * ay).coerceAtLeast(1e-6f)
        val end = Offset(ax / dot * reach, ay / dot * reach)
        fun c(at: Int) = Color(tone[at], tone[at + 1], tone[at + 2])
        return Brush.linearGradient(
            0f to c(0),
            tone[12] / reach to c(0),
            tone[13] / reach to c(3),
            tone[14] / reach to c(6),
            1f to c(9),
            start = Offset.Zero,
            end = end,
        )
    }
}

private object SkyUniforms {
    @RequiresApi(33)
    fun apply(shader: Any, w: Float, h: Float, sky: RewarpSky, coverA: BitmapShader, coverB: BitmapShader) {
        val t = sky.tone
        shader.setAgslUniform("resolution", w, h)
        shader.setAgslUniform("photoSize", PhotoPx.toFloat(), PhotoPx.toFloat())
        shader.setAgslUniform("glow", t[0], t[1], t[2], 1f)
        shader.setAgslUniform("mid", t[3], t[4], t[5], 1f)
        shader.setAgslUniform("low", t[6], t[7], t[8], 1f)
        shader.setAgslUniform("bottom", t[9], t[10], t[11], 1f)
        shader.setAgslUniform("stops", t[12], t[13], t[14], t[15])
        shader.setAgslUniform("slant", t[16])
        shader.setAgslUniform("scrim", t[17])
        shader.setAgslUniform("scrimColor", RewarpTones.Scrim.red, RewarpTones.Scrim.green, RewarpTones.Scrim.blue, 1f)
        shader.setAgslUniform("photoA", sky.amountA, sky.slideA, sky.smearA, 0f)
        shader.setAgslUniform("photoB", sky.amountB, sky.slideB, sky.smearB, 0f)
        shader.setAgslInputShader("coverA", coverA)
        shader.setAgslInputShader("coverB", coverB)
    }
}

// the gradient, then each picture slid, lightly smeared and laid over it by its light and shade; agsl can't pass shaders to functions, so both sample in main
private const val SkyShaderSource = """
uniform float2 resolution;
uniform float2 photoSize;
uniform half4 glow;
uniform half4 mid;
uniform half4 low;
uniform half4 bottom;
uniform float4 stops;
uniform float slant;
uniform float scrim;
uniform half4 scrimColor;
uniform float4 photoA;
uniform float4 photoB;
uniform shader coverA;
uniform shader coverB;

half3 toneAt(float g) {
    float a = clamp((g - stops.x) / max(stops.y - stops.x, 1.0), 0.0, 1.0);
    float b = clamp((g - stops.y) / max(stops.z - stops.y, 1.0), 0.0, 1.0);
    float c = clamp((g - stops.z) / max(stops.w - stops.z, 1.0), 0.0, 1.0);
    half3 col = mix(glow.rgb, mid.rgb, half(a));
    col = mix(col, low.rgb, half(b));
    return mix(col, bottom.rgb, half(c));
}

float2 fitted(float2 uv, float aspect, float slide) {
    float2 q = float2((uv.x - 0.5) / aspect + 0.5, uv.y);
    q = (q - 0.5) * 0.9 + 0.5;
    q.x -= slide;
    return q;
}

half3 laid(half3 base, half3 pic, float amount) {
    half lum = dot(pic, half3(0.299, 0.587, 0.114));
    half3 lit = base * (0.55 + 0.95 * lum);
    half3 own = mix(lit, pic, 0.5);
    return mix(base, own, half(clamp(amount * 0.96, 0.0, 1.0)));
}

half4 main(float2 fragCoord) {
    float2 res = max(resolution, float2(1.0));
    float2 uv = fragCoord / res;
    half3 col = toneAt(uv.y * 874.0 + slant * uv.x * 401.0);
    float aspect = res.y / res.x;
    float band = smoothstep(0.03, 0.15, uv.y) * (1.0 - smoothstep(0.80, 0.98, uv.y));

    if (photoA.x > 0.003) {
        float2 p = fitted(uv, aspect, photoA.y) * photoSize;
        float2 dir = float2((0.005 + photoA.z) * photoSize.x, 0.0);
        half3 s = coverA.eval(p).rgb * 0.30 +
            (coverA.eval(p - dir).rgb + coverA.eval(p + dir).rgb) * 0.22 +
            (coverA.eval(p - dir * 2.0).rgb + coverA.eval(p + dir * 2.0).rgb) * 0.13;
        col = laid(col, s, photoA.x * band);
    }
    if (photoB.x > 0.003) {
        float2 p = fitted(uv, aspect, photoB.y) * photoSize;
        float2 dir = float2((0.005 + photoB.z) * photoSize.x, 0.0);
        half3 s = coverB.eval(p).rgb * 0.30 +
            (coverB.eval(p - dir).rgb + coverB.eval(p + dir).rgb) * 0.22 +
            (coverB.eval(p - dir * 2.0).rgb + coverB.eval(p + dir * 2.0).rgb) * 0.13;
        col = laid(col, s, photoB.x * band);
    }

    float dark = scrim * clamp(1.0 - uv.y / 0.19, 0.0, 1.0);
    col = mix(col, scrimColor.rgb, half(dark));
    float grain = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
    col += half(grain / 255.0);
    return half4(col, 1.0);
}
"""
