package com.mochyy.mochymusic.ui.player.info.analysis

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.playback.analysis.Spectrogram
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.player.info.InfoMuted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

// the analysis sheet's own look, on top of the info sheets' cards

internal object AnalysisColors {
    val Good = Color(0xFF5BE49B)
    val Warn = Color(0xFFFFC45C)
    val Bad = Color(0xFFFF7A6B)
    val Accent = Color(0xFFFF9B4A)
    val Hairline = Color.White.copy(alpha = 0.08f)
    val Plot = Color(0xFF0B0B0E)
}

// the view shows -120 to 0 db, like every spectrogram people compare with
internal const val ViewFloorDb = -120f

/** matplotlib's inferno, from black through purple and red to pale yellow */
internal object Inferno {
    private val Stops = longArrayOf(
        0xFF000004, 0xFF160B39, 0xFF420A68, 0xFF6A176E, 0xFF932667, 0xFFBC3754,
        0xFFDD513A, 0xFFF37819, 0xFFFCA50A, 0xFFF6D746, 0xFFFCFFA4,
    )

    fun argb(t: Float): Int {
        val x = t.coerceIn(0f, 1f) * (Stops.size - 1)
        val i = x.toInt().coerceAtMost(Stops.size - 2)
        val u = x - i
        val a = Stops[i].toInt()
        val b = Stops[i + 1].toInt()
        fun mix(shift: Int): Int {
            val from = (a shr shift) and 0xFF
            val to = (b shr shift) and 0xFF
            return (from + (to - from) * u).toInt() and 0xFF
        }
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    /** a spectrogram cell's byte straight to its colour */
    val byCell = IntArray(256) { cell -> argb((Spectrogram.dbOf(cell.toByte()) - ViewFloorDb) / -ViewFloorDb) }
}

/** turns a spectrogram grid into a picture off the main thread, highest frequency at the top */
internal suspend fun spectrogramImage(grid: ByteArray, columns: Int, rows: Int): ImageBitmap = withContext(Dispatchers.Default) {
    val pixels = IntArray(columns * rows)
    val lut = Inferno.byCell
    for (c in 0 until columns) {
        val base = c * rows
        for (r in 0 until rows) pixels[(rows - 1 - r) * columns + c] = lut[grid[base + r].toInt() and 0xFF]
    }
    Bitmap.createBitmap(pixels, columns, rows, Bitmap.Config.ARGB_8888).asImageBitmap()
}

@Composable
internal fun CardTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.02).em,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

/** the small spaced capitals over a number, like a meter's legend */
@Composable
internal fun StatLabel(text: String, color: Color = InfoMuted) {
    Text(
        text = text.uppercase(Locale.getDefault()),
        color = color,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontFamily = FontFamily.Monospace,
        letterSpacing = 0.1.em,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun Stat(label: String, value: String, modifier: Modifier = Modifier, sub: String? = null, valueColor: Color = Color.White) {
    Column(modifier = modifier) {
        StatLabel(label)
        Spacer(Modifier.height(3.dp))
        Text(text = value, color = valueColor, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
        if (sub != null) Text(text = sub, color = InfoMuted, fontSize = 11.5.sp, lineHeight = 15.sp)
    }
}

/** stats side by side in equal columns; a row with fewer gets an empty weight so the grid still lines up */
@Composable
internal fun StatRow(content: @Composable RowScope.() -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        content = content,
    )
}

@Composable
internal fun Hairline() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .height(1.dp)
            .background(AnalysisColors.Hairline),
    )
}

/** a row of little toggles, the picked one filled */
@Composable
internal fun ToggleChips(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f))
            .padding(2.dp),
    ) {
        options.forEachIndexed { index, option ->
            val picked = index == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(26.dp)
                    .clip(shape)
                    .background(if (picked) Color.White.copy(alpha = 0.2f) else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = RemoteFocus,
                        onClick = { onSelect(index) },
                    )
                    .padding(horizontal = 11.dp),
            ) {
                Text(
                    text = option,
                    color = Color.White.copy(alpha = if (picked) 1f else 0.6f),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
internal fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(10.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
        Spacer(Modifier.width(5.dp))
        Text(text = text, color = InfoMuted, fontSize = 11.sp)
    }
}

// numbers in meters read the same everywhere, so they're written with a dot whatever the phone's language
internal fun decimal(value: Float, places: Int = 1): String = String.format(Locale.US, "%.${places}f", value)

internal fun signed(value: Float, places: Int = 1): String = String.format(Locale.US, "%+.${places}f", value)

/** "-0.10", or "-inf" for digital silence */
internal fun level(value: Float, places: Int = 1): String = if (value.isInfinite() || value < -300f) "-∞" else decimal(value, places)

internal fun clock(ms: Long, tenths: Boolean = false): String {
    val totalSeconds = ms / 1_000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (tenths) String.format(Locale.US, "%d:%02d.%d", minutes, seconds, (ms % 1_000) / 100) else String.format(Locale.US, "%d:%02d", minutes, seconds)
}

/** "15.4 kHz" from 1 khz up, whole hz under it */
@Composable
internal fun hzText(hz: Float): String = hzText(LocalContext.current, hz)

internal fun hzText(context: Context, hz: Float): String =
    if (hz >= 1_000f) context.getString(R.string.aa_khz, decimal(hz / 1_000f, if (hz >= 10_000f || abs(hz % 1_000f) < 50f) 1 else 2))
    else context.getString(R.string.aa_hz, hz.toInt().toString())
