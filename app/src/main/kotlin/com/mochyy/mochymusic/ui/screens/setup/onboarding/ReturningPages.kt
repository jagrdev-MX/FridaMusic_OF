// the fork after the terms: someone new goes on to importing and their profile, someone coming back gets their backup from a cloud or a file

package com.mochyy.mochymusic.ui.screens.setup.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.FridaMascot
import com.mochyy.mochymusic.backup.CloudKind
import com.mochyy.mochymusic.ui.component.revealOnAppear
import com.mochyy.mochymusic.ui.component.rememberRevealSeenState
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape

// the clouds a backup can come back from, the same ones the backup page offers
internal val OnboardingClouds = listOf(CloudKind.Dropbox, CloudKind.GoogleDrive, CloudKind.WebDav)

// each card lands a beat after the one above it
private const val CardStaggerMillis = 70

@Composable
internal fun BeforeThatPage(onNew: () -> Unit, onReturning: () -> Unit) {
    val seen = rememberRevealSeenState()
    OnboardingPage(
        badge = { FridaMascot(R.drawable.frida_curious, Modifier.size(58.dp, 80.dp)) },
        title = stringResource(R.string.onb_before_title),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PathCard(
                icon = painterResource(R.drawable.sparks),
                title = stringResource(R.string.onb_new_title),
                description = stringResource(R.string.onb_new_desc),
                onClick = onNew,
                modifier = Modifier.revealOnAppear("new", seen),
            )
            PathCard(
                icon = painterResource(R.drawable.history),
                title = stringResource(R.string.onb_old_title),
                description = stringResource(R.string.onb_old_desc),
                onClick = onReturning,
                modifier = Modifier.revealOnAppear("returning", seen, delayMillis = CardStaggerMillis),
            )
        }
    }
}

// a tall card: its glyph up top, then what it means
@Composable
private fun PathCard(icon: Painter, title: String, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OnbCard(modifier = modifier.fillMaxWidth(), onClick = onClick, shape = RoundedCornerShape(26.dp)) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
            PageBadge(icon = icon, size = 44.dp)
            Spacer(Modifier.height(34.dp))
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = OnbTitleTracking)
            Spacer(Modifier.height(4.dp))
            Text(description, color = Onb.Subtitle, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/** [waiting] is the cloud being signed in to, [message] a line under the choices (a problem, or where to finish signing in) */
@Composable
internal fun WelcomeBackPage(
    waiting: CloudKind?,
    message: String?,
    isProblem: Boolean,
    onCloud: (CloudKind) -> Unit,
    onLocal: () -> Unit,
    onBack: () -> Unit,
) {
    val seen = rememberRevealSeenState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val availableClouds = OnboardingClouds.filter {
        it != CloudKind.GoogleDrive || com.mochyy.mochymusic.backup.GoogleDriveSignIn.available(context)
    }
    OnboardingPage(
        badge = {
            Icon(painterResource(R.drawable.ic_mochy_mark), contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
        },
        title = stringResource(R.string.onb_welcome_back_title),
        subtitle = stringResource(R.string.onb_welcome_back_subtitle),
        footer = { OnbButton(stringResource(R.string.onb_go_back), onClick = onBack, style = OnbButtonStyle.Secondary) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            availableClouds.forEachIndexed { index, kind ->
                BackRow(
                    icon = painterResource(if (kind == CloudKind.WebDav) R.drawable.storage else R.drawable.cloud),
                    label = stringResource(R.string.onb_log_in_to),
                    title = kind.label,
                    busy = waiting == kind,
                    onClick = { onCloud(kind) },
                    modifier = Modifier.revealOnAppear("cloud_$kind", seen, delayMillis = index * CardStaggerMillis),
                )
            }
            OrDivider()
            BackRow(
                icon = painterResource(R.drawable.restore),
                label = null,
                title = stringResource(R.string.onb_import_local_title),
                description = stringResource(R.string.onb_import_local_desc),
                busy = false,
                onClick = onLocal,
                modifier = Modifier.revealOnAppear("local", seen, delayMillis = availableClouds.size * CardStaggerMillis),
            )
            AnimatedContent(
                targetState = message,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "welcomeBackMessage",
            ) { shown ->
                if (shown != null) {
                    Text(
                        shown,
                        color = if (isProblem) OnbError else Onb.Subtitle,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                }
            }
        }
    }
}

// a row with a square glyph, a small line above its name or a line of detail under it, and a spinner while it works
@Composable
private fun BackRow(
    icon: Painter,
    label: String?,
    title: String,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    OnbCard(modifier = modifier.fillMaxWidth(), onClick = onClick, shape = RoundedCornerShape(20.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Onb.Badge),
            ) {
                Icon(icon, contentDescription = null, tint = Onb.Page, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (label != null) Text(label, color = Onb.Muted, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (description != null) Text(description, color = Onb.Muted, fontSize = 12.sp, maxLines = 2)
            }
            if (busy) {
                Spacer(Modifier.width(10.dp))
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
            }
        }
    }
}
