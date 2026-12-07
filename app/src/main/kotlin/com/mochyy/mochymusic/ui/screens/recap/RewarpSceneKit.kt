// the few pieces every yearly page is built from: the concept's type, words placed by their baseline, pictures by their corner, and the curves

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.ui.theme.InterFontFamily

// the concept's labels sit at about this much white over the colour
internal const val RwSoft = 0.72f

internal fun Mock.sp(px: Float, density: Density): TextUnit = (s(px) / (density.density * density.fontScale)).sp

internal fun Mock.dp(px: Float, density: Density): Dp = with(density) { s(px).toDp() }

// the concept's type: inter bold at -5% tracking, sized on its 401 wide frame so a page matches on any phone
internal fun Mock.type(
    px: Float,
    density: Density,
    alpha: Float = 1f,
    lineHeight: Float = 1f,
    align: TextAlign = TextAlign.Start,
    color: Color = Color.White,
): TextStyle = TextStyle(
    fontFamily = InterFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = sp(px, density),
    letterSpacing = (-0.05).em,
    lineHeight = lineHeight.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    textAlign = align,
    color = color.copy(alpha = color.alpha * alpha),
)

// puts a text with its first baseline on the parent's top edge, so its layer moves that baseline to where the concept has it
internal fun Modifier.baselineOrigin(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = Constraints.Infinity))
    val baseline = p[FirstBaseline].let { if (it == AlignmentLine.Unspecified) 0 else it }
    layout(p.width.coerceAtMost(constraints.maxWidth), p.height) { p.place(0, -baseline) }
}

// an entrance with the silky settle, 0..1 over [length] seconds from [start]
internal fun inAt(s: Float, start: Float, length: Float = 1f): Float = smoothSeg(s, start, start + length)

// leaving: slow at first, then gone
internal fun outAt(s: Float, start: Float, length: Float = 0.9f): Float = exitSeg(s, start, start + length)

// travelling from one place to another
internal fun moveAt(s: Float, start: Float, length: Float = 1f): Float = morphSeg(s, start, start + length)

// sets the layer's alpha, and drops it and any blur once it's gone; false means the rest can be skipped
internal fun GraphicsLayerScope.showing(a: Float): Boolean {
    if (a <= 0.003f) {
        alpha = 0f
        renderEffect = null
        return false
    }
    alpha = a.coerceAtMost(1f)
    return true
}

// blurs along whichever way the thing is moving fastest right now: sideways, up and down, or every way at once
internal fun GraphicsLayerScope.blurAlong(sideways: Float, upDown: Float, both: Float = 0f) {
    when {
        both >= sideways && both >= upDown -> motionBlur(both)
        sideways >= upDown -> motionBlurX(sideways)
        else -> motionBlurY(upDown)
    }
}

// a line of the concept's type placed by its baseline; with a [width] it sits in that box and long names shrink to [minSize]
@Composable
internal fun RwText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    width: Dp = Dp.Unspecified,
    minSize: TextUnit = TextUnit.Unspecified,
    layer: GraphicsLayerScope.() -> Unit,
) {
    val boxed = width != Dp.Unspecified
    BasicText(
        text = text,
        style = style,
        softWrap = boxed,
        maxLines = if (boxed) 1 else Int.MAX_VALUE,
        overflow = if (boxed) TextOverflow.Ellipsis else TextOverflow.Clip,
        autoSize = if (boxed && minSize.isSpecified) {
            TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = style.fontSize, stepSize = 1.sp)
        } else {
            null
        },
        modifier = modifier
            .baselineOrigin()
            .graphicsLayer(layer)
            .then(if (boxed) Modifier.width(width) else Modifier),
    )
}

// a cover or a face [size] concept pixels across, placed by its top-left corner and moved only by [layer]
@Composable
internal fun RwArt(
    url: String?,
    m: Mock,
    density: Density,
    size: Float,
    shape: Shape,
    decodePx: Int,
    layer: GraphicsLayerScope.() -> Unit,
) {
    RecapArtwork(
        url = url,
        decodePx = decodePx,
        shape = shape,
        fallbackTint = Color(0x40FFFFFF),
        modifier = Modifier
            .placeOrigin()
            .graphicsLayer(layer)
            .requiredSize(m.dp(size, density)),
    )
}
