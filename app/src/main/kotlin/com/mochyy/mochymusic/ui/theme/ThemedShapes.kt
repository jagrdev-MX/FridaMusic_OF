// the corners mochy's own screens draw with: compose's own, unless a look's theme squares every one of them (docs/notes/modules.md, a whole-app theme)

package com.mochyy.mochymusic.ui.theme

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty
import androidx.compose.foundation.shape.CircleShape as ComposeCircle
import androidx.compose.foundation.shape.RoundedCornerShape as ComposeRounded

// screens import these instead of compose's, so one switch reaches every corner without touching each call; the other player styles keep compose's
object LookShapes {
    /** set by the theme that's on; read in composition, so flipping it redraws what's on screen with its new corners */
    var square by mutableStateOf(false)
}

private val Square = ComposeRounded(0)

val CircleShape: ComposeRounded get() = if (LookShapes.square) Square else ComposeCircle

fun RoundedCornerShape(corner: CornerSize): ComposeRounded = if (LookShapes.square) Square else ComposeRounded(corner)

fun RoundedCornerShape(size: Dp): ComposeRounded = if (LookShapes.square) Square else ComposeRounded(size)

fun RoundedCornerShape(size: Float): ComposeRounded = if (LookShapes.square) Square else ComposeRounded(size)

fun RoundedCornerShape(percent: Int): ComposeRounded = if (LookShapes.square) Square else ComposeRounded(percent)

fun RoundedCornerShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
): ComposeRounded = if (LookShapes.square) Square else ComposeRounded(topStart, topEnd, bottomEnd, bottomStart)

fun RoundedCornerShape(
    topStart: Float = 0f,
    topEnd: Float = 0f,
    bottomEnd: Float = 0f,
    bottomStart: Float = 0f,
): ComposeRounded = if (LookShapes.square) Square else ComposeRounded(topStart, topEnd, bottomEnd, bottomStart)

fun RoundedCornerShape(
    topStartPercent: Int = 0,
    topEndPercent: Int = 0,
    bottomEndPercent: Int = 0,
    bottomStartPercent: Int = 0,
): ComposeRounded = if (LookShapes.square) Square else ComposeRounded(topStartPercent, topEndPercent, bottomEndPercent, bottomStartPercent)

fun RoundedCornerShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
): ComposeRounded = if (LookShapes.square) Square else ComposeRounded(topStart, topEnd, bottomEnd, bottomStart)

/** a shape kept at the top of a file: built once, and still squared by a theme that turns on long after the file first loaded */
fun squarable(build: () -> ComposeRounded): ReadOnlyProperty<Any?, ComposeRounded> = SquarableShape(build)

private class SquarableShape(private val build: () -> ComposeRounded) : ReadOnlyProperty<Any?, ComposeRounded> {
    private var rounded: ComposeRounded? = null

    override fun getValue(thisRef: Any?, property: KProperty<*>): ComposeRounded {
        if (LookShapes.square) return Square
        return rounded ?: build().also { rounded = it }
    }
}
