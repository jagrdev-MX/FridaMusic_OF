// the terms of use right after the welcome: mochy pops up in place, the terms scroll in a card, and continue wakes up once they were read and agreed to

package com.mochyy.mochymusic.ui.screens.setup.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.rememberResourcePainter
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.squarable
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** bump it when the terms change, so the version people agreed to can be told apart */
internal const val AppTermsVersion = 1

private val TermsUpdatedOn: LocalDate = LocalDate.of(2026, 11, 27)
// only the top is rounded: the card carries on off the bottom of the screen under the fade
private val TermsShape by squarable { RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp) }
private val MascotWidth = 124.dp
// both mascot pictures are 480 by 459
private const val MascotAspect = 459f / 480f
// the card's bottom, where the tick and the button float over the words as they darken away
private val FooterRoom = 150.dp
// a slow start and a long soft landing, so she rises in without a bounce
private val RiseEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
internal fun TermsPage(
    // 0 while the wipe still covers the page, 1 once it's gone; mochy pops up as it uncovers her
    entrance: () -> Float,
    onAgree: () -> Unit,
) {
    val scroll = rememberScrollState()
    val read = rememberReadToEnd(scroll)
    var agreed by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val side = rememberSidePadding(maxWidth)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = Onb.MaxContentWidth)
                .fillMaxSize()
                .padding(horizontal = side)
                .padding(top = Onb.TopClearance + 4.dp),
        ) {
            PoppingMascot(R.drawable.mochy_reading, entrance)
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.terms_of_use_title),
                color = Onb.Title,
                fontSize = 32.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = OnbTitleTracking,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(TermsShape)
                    .background(Onb.Card),
            ) {
                TermsText(scroll, bottomRoom = FooterRoom + navBottom)
                // the page's own dark rises over the card's bottom, so the words fade out and the card never shows an end
                Spacer(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(FooterRoom + 40.dp + navBottom)
                        .drawWithCache {
                            val fade = Brush.verticalGradient(0f to Color.Transparent, 0.45f to Onb.Page.copy(alpha = 0.92f), 1f to Onb.Page)
                            onDrawBehind { drawRect(fade) }
                        },
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp)
                        .padding(top = 14.dp, bottom = 18.dp),
                ) {
                    AnimatedVisibility(
                        visible = read,
                        enter = fadeIn(tween(260)) + expandVertically(tween(320), expandFrom = Alignment.Bottom),
                    ) {
                        AgreeTick(checked = agreed, onToggle = { agreed = !agreed })
                    }
                    Spacer(Modifier.height(10.dp))
                    OnbButton(
                        text = stringResource(if (read) R.string.onb_continue_button else R.string.onb_terms_read_first),
                        onClick = onAgree,
                        enabled = read && agreed,
                    )
                }
            }
        }
    }
}

/** mochy, [picture] being one of her drawings, gliding up a little in place as she fades in, her shoulders melting into the page */
@Composable
internal fun PoppingMascot(
    @DrawableRes picture: Int,
    entrance: () -> Float = { 1f },
    width: Dp = MascotWidth,
    modifier: Modifier = Modifier,
) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { entrance() > 0.3f }.first { it }
        pop.animateTo(1f, tween(640, easing = RiseEasing))
    }
    Image(
        painter = rememberResourcePainter(picture),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(width, width * MascotAspect)
            .graphicsLayer {
                val p = pop.value
                translationY = (1f - p) * 34.dp.toPx()
                alpha = p.coerceIn(0f, 1f)
                // the picture and its fade are two draws, faded together without an offscreen pass
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .drawWithCache {
                val fade = Brush.verticalGradient(0.66f to Color.Transparent, 1f to Onb.Page)
                onDrawWithContent {
                    drawContent()
                    drawRect(fade)
                }
            },
    )
}

@Composable
private fun TermsText(scroll: ScrollState, bottomRoom: Dp) {
    val updated = remember { TermsUpdatedOn.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 24.dp)
            .padding(top = 26.dp, bottom = bottomRoom),
    ) {
        Text(stringResource(R.string.onb_terms_updated, updated), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.terms_of_use_body),
            color = Onb.Subtitle.copy(alpha = 0.78f),
            fontSize = 14.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Normal,
        )
    }
}

// a round tick that fills in white with a little bounce
@Composable
private fun AgreeTick(checked: Boolean, onToggle: () -> Unit) {
    val fill by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 520f),
        label = "termsTick",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Checkbox, onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .border(1.6.dp, Color.White.copy(alpha = 0.55f), CircleShape),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        alpha = fill.coerceIn(0f, 1f)
                        scaleX = fill
                        scaleY = fill
                    }
                    .clip(CircleShape)
                    .background(Color.White),
            ) {
                Icon(painterResource(R.drawable.check), contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.onb_terms_agree), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

// true once the terms were scrolled to their end, and it stays true if they scroll back up to reread
@Composable
private fun rememberReadToEnd(scroll: ScrollState): Boolean {
    var read by rememberSaveable { mutableStateOf(false) }
    val slack = with(LocalDensity.current) { 24.dp.roundToPx() }
    LaunchedEffect(scroll) {
        if (read) return@LaunchedEffect
        // maxValue is Int.MAX_VALUE until the words are laid out the first time
        snapshotFlow { scroll.maxValue != Int.MAX_VALUE && scroll.value >= scroll.maxValue - slack }.first { it }
        read = true
    }
    return read
}
