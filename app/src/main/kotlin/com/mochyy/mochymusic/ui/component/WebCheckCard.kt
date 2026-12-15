// the small card a module's site check shows in when cloudflare wants a tap, dropped in at the top like a toast

package com.mochyy.mochymusic.ui.component

import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.browser.WebCheckRunner
import com.mochyy.mochymusic.ui.utils.stableSystemBars

private val CardFill: Color get() = com.mochyy.mochymusic.ui.theme.LookTheme.cardFill(Color(0xFF1E1E1E))
private val CardShape = RoundedCornerShape(30.dp)

/** shows a running site check over everything once it wants a tap; until then its page sits out of sight above the screen, still attached so the check keeps running */
@Composable
fun WebCheckCardHost() {
    LifecycleStartEffect(Unit) {
        WebCheckRunner.screenShowing(true)
        onStopOrDispose { WebCheckRunner.screenShowing(false) }
    }
    val running by WebCheckRunner.running.collectAsState()
    val check = running ?: return
    BackHandler(check.needsTap) { WebCheckRunner.cancel() }
    val top = WindowInsets.stableSystemBars.asPaddingValues().calculateTopPadding()
    val shown = animateFloatAsState(
        targetValue = if (check.needsTap) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "webCheckShown",
    )
    Box(Modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = top + 8.dp, start = 14.dp, end = 14.dp)
                .graphicsLayer {
                    val s = shown.value
                    alpha = s
                    // fully hidden it's parked well above the screen, so it can't catch a touch meant for the app
                    translationY = if (s < 0.01f) -(size.height + 400.dp.toPx()) else (1f - s) * -24.dp.toPx()
                }
                .clip(CardShape)
                .background(CardFill)
                .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.web_check_title, check.check.site),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
            )
            Text(
                text = stringResource(R.string.web_check_body, check.check.site),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp,
            )
            key(check) {
                AndroidView(
                    factory = {
                        // a recreated screen takes the same view over, so the old one lets go of it first
                        (check.view.parent as? ViewGroup)?.removeView(check.view)
                        check.view
                    },
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(WebCheckRunner.CardWidthDp.dp, WebCheckRunner.CardHeightDp.dp),
                )
            }
        }
    }
}
