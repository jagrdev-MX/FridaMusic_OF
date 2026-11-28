// CodeBoxes.kt

package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Boxes the typed code fills in, over a hidden field that takes the keyboard. [masked] shows a dot
 * for each digit, [splitAfter] leaves a wider gap after that many boxes (a passcode reads as 3 + 3).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CodeBoxes(
    code: String,
    focus: FocusRequester,
    onCode: (String) -> Unit,
    modifier: Modifier = Modifier,
    length: Int = 6,
    masked: Boolean = false,
    splitAfter: Int = 0,
    boxColor: Color = Color(0xFF2A2A2E),
    enabled: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val bringIntoView = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }

    Box(modifier.fillMaxWidth().bringIntoViewRequester(bringIntoView)) {
        BasicTextField(
            value = code,
            onValueChange = { typed -> onCode(typed.filter(Char::isDigit).take(length)) },
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier
                .matchParentSize()
                .alpha(0f)
                .focusRequester(focus)
                .onFocusChanged { state ->
                    focused = state.isFocused
                    if (state.isFocused) {
                        scope.launch {
                            delay(140)
                            bringIntoView.bringIntoView()
                        }
                    }
                },
        )
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled) {
                    runCatching { focus.requestFocus() }
                    keyboard?.show()
                    scope.launch {
                        delay(140)
                        bringIntoView.bringIntoView()
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(length) { index ->
                if (splitAfter in 1 until length && index == splitAfter) Spacer(Modifier.width(SplitGap))
                CodeBox(
                    digit = code.getOrNull(index),
                    active = enabled && focused && index == code.length,
                    masked = masked,
                    color = boxColor,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private val SplitGap: Dp = 10.dp

@Composable
private fun CodeBox(digit: Char?, active: Boolean, masked: Boolean, color: Color, modifier: Modifier) {
    val ring by animateFloatAsState(if (active) 1f else 0f, tween(180), label = "codeBoxRing")
    val pop by animateFloatAsState(
        targetValue = if (digit != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
        label = "codeBoxPop",
    )
    val boxShape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .aspectRatio(0.8f)
            .clip(boxShape)
            .background(color)
            .border(1.5.dp, Color.White.copy(alpha = 0.06f + 0.68f * ring), boxShape),
        contentAlignment = Alignment.Center,
    ) {
        if (digit != null) {
            Box(
                modifier = Modifier.graphicsLayer {
                    val s = 0.45f + 0.55f * pop
                    scaleX = s
                    scaleY = s
                    alpha = pop.coerceIn(0f, 1f)
                },
                contentAlignment = Alignment.Center,
            ) {
                if (masked) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(Color.White))
                } else {
                    Text(digit.toString(), fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = Color.White)
                }
            }
        }
    }
}
