// RecapReceipt.kt

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.rememberDeviceTilt
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Fades only the top edge of what it wraps into whatever is behind, once the user starts scrolling. */
private fun Modifier.fadingTopEdge(
    topFadeFraction: () -> Float,
): Modifier = this
    .graphicsLayer {
        compositingStrategy = if (topFadeFraction() > 0.002f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithContent {
        drawContent()
        val topF = topFadeFraction().coerceIn(0f, 0.45f)
        if (topF > 0.002f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color.Transparent,
                        (topF * 0.42f) to Color.Black.copy(alpha = 0.45f),
                        topF to Color.Black,
                        1f to Color.Black,
                    ),
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }


private val ReceiptPaper = Color(0xFFF2F0EA)
private val ReceiptInk = Color(0xFF191919)
private val ReceiptMonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.5.sp,
    lineHeight = 17.sp,
    color = ReceiptInk,
    textAlign = TextAlign.Center,
)

private object ReceiptZigzagShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val tooth = with(density) { 28.dp.toPx() }
        val depth = with(density) { 12.dp.toPx() }
        val teeth = (size.width / tooth).roundToInt().coerceAtLeast(6)
        val step = size.width / teeth
        val path = Path().apply {
            moveTo(0f, depth)
            for (i in 0 until teeth) {
                lineTo(i * step + step * 0.5f, 0f)
                lineTo((i + 1) * step, depth)
            }
            lineTo(size.width, size.height - depth)
            for (i in teeth downTo 1) {
                lineTo(i * step - step * 0.5f, size.height)
                lineTo((i - 1) * step, size.height - depth)
            }
            close()
        }
        return Outline.Generic(path)
    }
}

@Composable
internal fun RecapReceiptScene(
    bundle: RecapBundle,
    progress: () -> Float,
    topSafe: Dp,
    bottomSafe: Dp,
    scrollState: ScrollState,
    onInteracting: (Boolean) -> Unit,
    interactive: Boolean,
) {
    val density = LocalDensity.current
    val deviceTilt = rememberDeviceTilt()

    // once you scroll the receipt it stops moving on by itself
    if (interactive) {
        LaunchedEffect(scrollState) {
            snapshotFlow { scrollState.isScrollInProgress || scrollState.value > 8 }.collect { active ->
                if (active) onInteracting(true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topSafe + 28.dp),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 26.dp)
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0.0f, 0.22f)
                    translationY = (1f - enter) * 24f
                    alpha = enter
                },
        ) {
            Text(
                text = stringResource(R.string.rc_new_receipt_title),
                style = editorialText(30f, FontWeight.ExtraBold),
            )
            Text(
                text = "${bundle.story.monthName} · ${stringResource(R.string.rc_new_receipt_subtitle)}",
                style = editorialText(13.5f, FontWeight.SemiBold, Color.White.copy(alpha = 0.68f)),
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        Spacer(Modifier.height(10.dp))

        // no fade on the bottom; a soft fade appears at the top only while scrolling
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .fadingTopEdge(
                    topFadeFraction = {
                        if (!interactive) {
                            val autoPan = smoothSeg(progress(), 0.34f, 0.94f)
                            lerpF(0f, 0.16f, smootherStep((autoPan * 3f).coerceIn(0f, 1f)))
                        } else {
                            val scrolled = (scrollState.value / with(density) { 48.dp.toPx() }).coerceIn(0f, 1f)
                            lerpF(0f, 0.16f, smootherStep(scrolled))
                        }
                    },
                )
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0.04f, 0.34f)
                    translationY = (1f - enter) * size.height * 0.72f
                    val sc = 0.94f + 0.06f * enter
                    scaleX = sc
                    scaleY = sc
                    rotationX = if (interactive) deviceTilt.rotationX * 0.35f else 0f
                    rotationY = if (interactive) deviceTilt.rotationY * 0.35f else 0f
                    cameraDistance = 18f * this.density
                    alpha = enter
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState, enabled = interactive),
            ) {
                RecapReceiptPaper(
                    bundle = bundle,
                    modifier = Modifier
                        .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = bottomSafe + 56.dp)
                        .graphicsLayer {
                            if (!interactive) {
                                val autoPan = morphSeg(progress(), 0.34f, 0.94f)
                                translationY = -autoPan * (size.height * 0.36f)
                            }
                        },
                )
            }
        }
    }
}

@Composable
internal fun RecapReceiptPaper(
    bundle: RecapBundle,
    modifier: Modifier = Modifier,
) {
    val data = bundle.story
    val now = remember { LocalDateTime.now() }
    val dashes = remember { "-".repeat(48) }
    val totalMinutes = (data.stats.totalMs / 60_000L).coerceAtLeast(1L)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ReceiptPaper, ReceiptZigzagShape)
            .padding(horizontal = 22.dp, vertical = 32.dp),
    ) {
        ReceiptCenterLine(dashes)
        Text(
            text = stringResource(R.string.frida_brand_name),
            style = editorialText(20f, FontWeight.ExtraBold, ReceiptInk, trackingEm = 0.12f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        )
        ReceiptCenterLine(stringResource(R.string.rc_story_receipt_recap, data.monthName).uppercase())
        ReceiptCenterLine(
            stringResource(
                R.string.rc_story_receipt_printed,
                now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                now.format(DateTimeFormatter.ofPattern("HH:mm")),
            ),
        )
        ReceiptCenterLine(dashes)

        if (data.artists.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            ReceiptSectionTitle(stringResource(R.string.rc_story_receipt_top_artist))
            data.artists.take(6).forEachIndexed { i, artist ->
                ReceiptEntryRow(
                    url = artist.thumbnailUrl,
                    shape = CircleShape,
                    label = "${i + 1}. ${artist.name}",
                    value = "${formatHoursDecimal(artist.playTimeMs)}h",
                )
            }
        }

        if (data.songs.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            ReceiptSectionTitle(stringResource(R.string.rc_story_receipt_top_music))
            data.songs.take(6).forEachIndexed { i, song ->
                ReceiptEntryRow(
                    url = song.thumbnailUrl,
                    shape = RoundedCornerShape(5.dp),
                    label = "${i + 1}. ${song.title}",
                    value = "${song.plays}x",
                )
            }
        }

        if (bundle.genres.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            ReceiptSectionTitle(stringResource(R.string.rc_new_receipt_top_genres))
            bundle.genres.take(4).forEachIndexed { i, genre ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(GenreColors.getOrElse(i) { GenreOther }),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = genre.name,
                        style = editorialText(13f, FontWeight.SemiBold, Color(0xFF2E2E2E), trackingEm = -0.01f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${(genre.fraction * 100f).roundToInt().coerceAtLeast(1)}%",
                        style = ReceiptMonoStyle.copy(textAlign = TextAlign.End, fontWeight = FontWeight.Bold),
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        ReceiptCenterLine(dashes)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = stringResource(R.string.frida_recap_total),
                style = ReceiptMonoStyle.copy(textAlign = TextAlign.Start, fontWeight = FontWeight.Bold),
            )
            Text(
                text = "${formatNumber(totalMinutes)} MIN · ${formatHoursMinutes(data.stats.totalMs)}",
                style = ReceiptMonoStyle.copy(textAlign = TextAlign.End, fontWeight = FontWeight.Bold),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.rc_story_receipt_counts, data.stats.plays, data.stats.songCount, data.stats.artistCount),
            style = ReceiptMonoStyle.copy(textAlign = TextAlign.Start, color = ReceiptInk.copy(alpha = 0.62f)),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))

        // a made-up barcode, the same every time for your card and month
        val barcodeSeed = remember(data.cardNumber, data.monthName) {
            (data.cardNumber + data.monthName).hashCode()
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(horizontal = 10.dp),
        ) {
            val bars = 46
            val unitW = size.width / (bars * 1.45f)
            var x = 0f
            var state = barcodeSeed xor 0x5A3C91
            for (i in 0 until bars) {
                state = state * 1664525 + 1013904223
                val thick = ((state ushr 16) and 3)
                val barW = unitW * when (thick) {
                    0 -> 0.55f
                    1 -> 1.0f
                    2 -> 1.45f
                    else -> 0.8f
                }
                if (x + barW <= size.width) {
                    drawRect(
                        color = ReceiptInk.copy(alpha = 0.88f),
                        topLeft = Offset(x, 0f),
                        size = Size(barW, size.height),
                    )
                }
                x += barW + unitW * (if (((state ushr 8) and 1) == 0) 0.55f else 0.95f)
            }
        }

        Spacer(Modifier.height(10.dp))
        ReceiptCenterLine(stringResource(R.string.rc_story_receipt_end))
        ReceiptCenterLine(dashes)
    }
}

@Composable
private fun ReceiptCenterLine(text: String) {
    Text(
        text = text,
        style = ReceiptMonoStyle,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        softWrap = false,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ReceiptSectionTitle(text: String) {
    Text(
        text = text,
        style = editorialText(16.5f, FontWeight.ExtraBold, ReceiptInk, trackingEm = -0.02f),
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun ReceiptEntryRow(
    url: String?,
    shape: Shape,
    label: String,
    value: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.5.dp),
    ) {
        RecapArtwork(
            url = url,
            decodePx = ArtSmall,
            shape = shape,
            fallbackTint = Color(0xFFD6D3CB),
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = editorialText(13.5f, FontWeight.SemiBold, Color(0xFF2B2B2B), trackingEm = -0.01f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = ReceiptMonoStyle.copy(textAlign = TextAlign.End, fontWeight = FontWeight.Bold, color = Color(0xFF3A3A3A)),
        )
    }
}
