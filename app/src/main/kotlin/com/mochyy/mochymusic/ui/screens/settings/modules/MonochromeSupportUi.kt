package com.mochyy.mochymusic.ui.screens.settings.modules

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.core.MonochromeAccess
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.screens.donate.DonatePillButton
import com.mochyy.mochymusic.ui.screens.donate.isPlaySupport
import com.mochyy.mochymusic.ui.screens.donate.openSupportUrl
import com.mochyy.mochymusic.ui.screens.donate.showDonateSheet

@Composable
internal fun MonochromeSupportCard() {
    val context = LocalContext.current
    val popup = LocalZoomOutOverlayState.current
    PageCard {
        Text(stringResource(R.string.monochrome_support_title), color = Color.White, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(if (isPlaySupport) R.string.frida_monochrome_play_body else R.string.monochrome_support_body), color = PageSoftText, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        PillButton(
            text = stringResource(if (isPlaySupport) R.string.frida_monochrome_play_button else R.string.monochrome_support_button),
            filled = true,
            enabled = MonochromeAccess.donationsEnabled,
            onClick = { if (isPlaySupport) popup.showDonateSheet() else context.openSupportUrl(MonochromeAccess.donationUrl) },
        )
        Spacer(Modifier.height(8.dp))
        PillButton(
            text = stringResource(R.string.monochrome_star_repo),
            onClick = { context.openSupportUrl(MonochromeAccess.repositoryUrl) },
        )
    }
}

/** The same bottom sheet style as FridaMusic's existing support prompt. */
internal fun PopupSheetState.showMonochromeSupportSheet(): com.mochyy.mochymusic.ui.component.PopupSheetHandle {
    val popup = this
    return showWithHandle(
        fullBleed = true,
        buttonBar = {
            val context = LocalContext.current
            val haptic = LocalHapticFeedback.current
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DonatePillButton(
                    text = stringResource(if (isPlaySupport) R.string.frida_monochrome_play_button else R.string.monochrome_support_button),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (isPlaySupport) popup.showDonateSheet()
                        else {
                            popup.dismiss()
                            context.openSupportUrl(MonochromeAccess.donationUrl)
                        }
                    },
                )
                DonatePillButton(
                    text = stringResource(R.string.monochrome_star_repo),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        popup.dismiss()
                        context.openSupportUrl(MonochromeAccess.repositoryUrl)
                    },
                )
                DonatePillButton(
                    text = stringResource(R.string.monochrome_support_later),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        popup.dismiss()
                    },
                    quiet = true,
                )
            }
        },
    ) {
        val haptic = LocalHapticFeedback.current
        DisposableEffect(haptic) {
            onDispose { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.frida_monochrome_banner),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.monochrome_support_title),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 27.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(if (isPlaySupport) R.string.frida_monochrome_play_body else R.string.monochrome_support_body),
                color = PageSoftText,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
