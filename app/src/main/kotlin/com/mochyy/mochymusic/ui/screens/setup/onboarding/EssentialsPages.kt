// what a modulepack is and why someone would want one, then the pack that comes with mochy and the essential packs from mochy's signed list, only one of them

package com.mochyy.mochymusic.ui.screens.setup.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.EssentialList
import com.mochyy.mochymusic.modules.EssentialPack
import com.mochyy.mochymusic.modules.pack.InstalledPackInfo
import com.mochyy.mochymusic.modules.pack.isBundledEssentialPack
import com.mochyy.mochymusic.ui.component.rememberRevealSeenState
import com.mochyy.mochymusic.ui.component.revealOnAppear
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import java.io.File

@Composable
internal fun ModulePackPage(onContinue: () -> Unit, onSkip: () -> Unit) {
    OnboardingPage(
        // Keep the full box pose above the title.
        badge = { PoppingMascot(R.drawable.frida_box, width = 128.dp) },
        title = stringResource(R.string.onb_pack_title),
        contentTop = Onb.TopClearance + 6.dp,
        footer = {
            Text(
                stringResource(R.string.onb_pack_note),
                color = Onb.Faint,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
            )
            OnbButton(stringResource(R.string.onb_continue_button), onClick = onContinue)
            OnbButton(stringResource(R.string.onb_pack_skip), onClick = onSkip, style = OnbButtonStyle.Secondary)
        },
    ) {
        Text(
            stringResource(R.string.onb_pack_body),
            color = Onb.Subtitle,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = OnbSubtitleTracking,
        )
    }
}

/** [list] null while it loads; [preinstalled] is the pack that came with mochy; [installing] and [installed] are pack ids */
@Composable
internal fun EssentialsPage(
    list: EssentialList?,
    preinstalled: InstalledPackInfo?,
    installing: String?,
    installed: String?,
    problem: String?,
    onPick: (EssentialPack) -> Unit,
    onRetry: () -> Unit,
    onContinue: () -> Unit,
    onBack: () -> Unit,
) {
    OnboardingPage(
        badge = { PageBadge(painterResource(R.drawable.puzzle)) },
        title = stringResource(R.string.essentials_title),
        subtitle = stringResource(R.string.essentials_subtitle),
        footer = {
            AnimatedVisibility(visible = installed != null || preinstalled != null, enter = fadeIn(tween(240)) + scaleIn(tween(320), initialScale = 0.94f)) {
                OnbButton(stringResource(R.string.onb_continue_button), onClick = onContinue)
            }
            OnbButton(stringResource(R.string.onb_go_back), onClick = onBack, style = OnbButtonStyle.Secondary)
        },
    ) {
        if (preinstalled != null) {
            PreinstalledRow(preinstalled)
            Spacer(Modifier.height(10.dp))
        }
        AnimatedContent(
            targetState = list,
            contentKey = { it?.javaClass },
            transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) },
            label = "essentialsList",
        ) { shown ->
            when (shown) {
                null -> Notice(stringResource(R.string.essentials_loading), loading = true)
                EssentialList.Unavailable -> Column {
                    Notice(stringResource(R.string.essentials_unavailable), problem = true)
                    Spacer(Modifier.height(12.dp))
                    OnbButton(stringResource(R.string.onb_try_again), onClick = onRetry, style = OnbButtonStyle.Secondary)
                }
                is EssentialList.Found -> if (shown.packs.isEmpty()) {
                    // nothing else to pick is no news when one already came with the app
                    if (preinstalled == null) Notice(stringResource(R.string.essentials_empty))
                } else {
                    PackList(shown.packs, installing, installed, onPick)
                }
            }
        }
        if (problem != null) {
            Spacer(Modifier.height(12.dp))
            Notice(problem, problem = true)
        }
    }
}

@Composable
private fun PackList(packs: List<EssentialPack>, installing: String?, installed: String?, onPick: (EssentialPack) -> Unit) {
    val seen = rememberRevealSeenState()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        packs.forEachIndexed { index, pack ->
            // only one pack: once one is in, or going in, the rest step back
            val settled = installing != null || installed != null
            val isThis = pack.id == installing || pack.id == installed
            PackRow(
                pack = pack,
                busy = pack.id == installing,
                done = pack.id == installed,
                dimmed = settled && !isThis,
                onClick = { onPick(pack) },
                modifier = Modifier.revealOnAppear(pack.id, seen, delayMillis = index * 60),
            )
        }
    }
}

@Composable
private fun PackRow(pack: EssentialPack, busy: Boolean, done: Boolean, dimmed: Boolean, onClick: () -> Unit, modifier: Modifier) {
    OnbCard(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = if (dimmed) 0.4f else 1f
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        onClick = onClick.takeUnless { dimmed || busy || done },
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            PackIcon(pack.icon)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(pack.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val by = when {
                    done -> stringResource(R.string.essentials_installed)
                    busy -> stringResource(R.string.essentials_installing)
                    pack.version != null -> stringResource(R.string.essentials_by_version, pack.author, pack.version)
                    else -> stringResource(R.string.essentials_by, pack.author)
                }
                Text(by, color = Onb.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pack.description.isNotBlank()) {
                    Text(pack.description, color = Onb.Subtitle, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(10.dp))
            AnimatedContent(
                targetState = when {
                    done -> 2
                    busy -> 1
                    else -> 0
                },
                transitionSpec = { (fadeIn(tween(200)) + scaleIn(tween(260), initialScale = 0.7f)) togetherWith fadeOut(tween(140)) },
                label = "packState",
            ) { state ->
                when (state) {
                    1 -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                    2 -> DoneCheck()
                    else -> Spacer(Modifier.size(24.dp))
                }
            }
        }
    }
}

// the pack that comes with mochy: already in, so it only says so and where to turn it off
@Composable
private fun PreinstalledRow(pack: InstalledPackInfo) {
    val icon = remember(pack.iconPath) { pack.iconPath?.let(::File) }
    OnbCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (pack.isBundledEssentialPack) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Onb.Field), contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Image(
                        painterResource(R.drawable.frida_mark),
                        contentDescription = null,
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White),
                        modifier = Modifier.size(29.dp),
                    )
                }
            } else PackIcon(icon)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(if (pack.isBundledEssentialPack) stringResource(R.string.frida_essentials_name) else pack.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.essentials_preinstalled), color = Onb.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.essentials_preinstalled_note), color = Onb.Subtitle, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            DoneCheck()
        }
    }
}

@Composable
private fun DoneCheck() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(24.dp).clip(CircleShape).background(Color.White),
    ) {
        Icon(painterResource(R.drawable.check), contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
    }
}

// the pack's own icon (a link from the list, or the preinstalled pack's file), or a puzzle piece when it has none
@Composable
private fun PackIcon(icon: Any?) {
    val shape = RoundedCornerShape(12.dp)
    if (icon != null) {
        AsyncImage(
            model = icon,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(40.dp).clip(shape).background(Onb.Field),
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(40.dp).clip(shape).background(Onb.Badge),
        ) {
            Icon(painterResource(R.drawable.puzzle), contentDescription = null, tint = Onb.Page, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun Notice(text: String, loading: Boolean = false, problem: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
            Spacer(Modifier.width(12.dp))
        }
        Text(text, color = if (problem) OnbError else Onb.Subtitle, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
    }
}
