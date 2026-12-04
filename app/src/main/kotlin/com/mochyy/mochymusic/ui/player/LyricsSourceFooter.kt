// LyricsSourceFooter.kt

package com.mochyy.mochymusic.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.lyrics.EmbeddedLyrics
import com.mochyy.mochymusic.lyrics.LyricsProviderRegistry
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.safeOpenUri
import com.mochyy.mochymusic.viewmodels.LyricsMenuViewModel
import com.mochyy.mochymusic.ui.component.RemoteFocus

private val LabelColor = Color.White.copy(alpha = 0.55f)
private val ValueColor = Color.White.copy(alpha = 0.38f)
private val StarColor = Color(0xFFFFD60A)

private val FooterTextStyleCache = com.mochyy.mochymusic.ui.theme.globalTextStyle(
    TextStyle(fontSize = 17.sp, letterSpacing = (-0.01).em, color = ValueColor),
)
private val FooterTextStyle: TextStyle get() = FooterTextStyleCache.current()

private val ButtonTextStyleCache = com.mochyy.mochymusic.ui.theme.globalTextStyle(
    TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
)
private val ButtonTextStyle: TextStyle get() = ButtonTextStyleCache.current()

/**
 * The end of the lyrics page: where these lyrics came from, a button to pick another source and,
 * when the source is open source, a button that opens its project on GitHub to star it.
 */
@Composable
internal fun LyricsSourceFooter(
    provider: String,
    onSwitchSource: (() -> Unit)?,
    modifier: Modifier = Modifier,
    rawLyrics: String? = null,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val project = remember(provider) { LyricsProviderRegistry.getProject(provider) }
    val website = remember(provider) { LyricsProviderRegistry.getWebsite(provider) }
    // some community lyrics providers include a header credit line for song and submitter links
    val unisonCredit = remember(provider, rawLyrics) {
        if (provider == "Unison") parseLyricsCredit(rawLyrics) else null
    }
    val sourceUrl = unisonCredit?.songUrl ?: website

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LabeledText(
                label = stringResource(R.string.pc_lyrics_source),
                value = sourceName(provider),
                onValueClick = sourceUrl?.let { url -> { uriHandler.safeOpenUri(context, url) } },
            )
            if (onSwitchSource != null) {
                Spacer(modifier = Modifier.width(10.dp))
                SwitchSourceButton(onClick = onSwitchSource)
            }
        }
        val submitterName = unisonCredit?.submitterName
        if (submitterName != null) {
            LabeledText(
                label = stringResource(R.string.pc_lyrics_submitted_by),
                value = submitterName,
                onValueClick = unisonCredit.submitterUrl?.let { url -> { uriHandler.safeOpenUri(context, url) } },
            )
        }
        if (project != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LabeledText(label = project.name, value = null)
                Spacer(modifier = Modifier.width(10.dp))
                StarOnGitHubButton(onClick = { uriHandler.safeOpenUri(context, project.repoUrl) })
            }
        }
    }
}

/** The name to show for a saved provider, including the two that aren't online sources. */
@Composable
private fun sourceName(provider: String): String = when (provider) {
    EmbeddedLyrics.Provider -> stringResource(R.string.pc_lyrics_song_file)
    LyricsMenuViewModel.USER_EDITED -> stringResource(R.string.pc_lyrics_your_edit)
    else -> LyricsProviderRegistry.getDisplayName(provider)
}

@Composable
private fun LabeledText(label: String, value: String?, onValueClick: (() -> Unit)? = null) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = LabelColor)) { append(label) }
            if (value == null) return@buildAnnotatedString
            append(" ")
            // an underline tells people the source name opens its website
            if (onValueClick != null) {
                withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append(value) }
            } else {
                append(value)
            }
        },
        style = FooterTextStyle,
        maxLines = 1,
        modifier = if (onValueClick != null) Modifier.clickable(onClick = onValueClick) else Modifier,
    )
}

@Composable
private fun SwitchSourceButton(onClick: () -> Unit) {
    FooterButton(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        background = Color.White.copy(alpha = 0.08f),
    ) {
        FooterIcon(Icons.Rounded.SwapVert, tint = LabelColor)
        Text(text = stringResource(R.string.pc_lyrics_switch), style = ButtonTextStyle.copy(color = LabelColor))
    }
}

// A pill with a gold star, so it reads as something to tap rather than a link.
@Composable
private fun StarOnGitHubButton(onClick: () -> Unit) {
    FooterButton(
        onClick = onClick,
        shape = CircleShape,
        background = Color.White.copy(alpha = 0.12f),
    ) {
        Icon(
            painter = painterResource(R.drawable.github),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(15.dp),
        )
        Text(text = stringResource(R.string.pc_star_github), style = ButtonTextStyle.copy(color = Color.White.copy(alpha = 0.85f)))
        FooterIcon(Icons.Rounded.Star, tint = StarColor)
    }
}

/** Shrinks a little while held, so a tap feels like pressing something. */
@Composable
private fun FooterButton(
    onClick: () -> Unit,
    shape: Shape,
    background: Color,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "footerButtonScale",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(background)
            .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        content()
    }
}

@Composable
private fun FooterIcon(icon: ImageVector, tint: Color) {
    Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
}

internal data class LyricsCredit(val songUrl: String?, val submitterName: String?, val submitterUrl: String?)

internal fun parseLyricsCredit(raw: String?): LyricsCredit? {
    if (raw.isNullOrBlank()) return null
    val line = raw.lineSequence().firstOrNull { it.trim().startsWith("[unison:") }?.trim() ?: return null
    val inner = line.removePrefix("[unison:").removeSuffix("]")
    val parts = inner.split("|", limit = 3)
    if (parts.size != 3) return null
    val videoId = parts[0].trim().takeIf { it.isNotEmpty() }
    val keyId = parts[1].trim().takeIf { it.isNotEmpty() }
    val displayName = parts[2].trim().takeIf { it.isNotEmpty() }
    if (videoId == null && displayName == null) return null
    return LyricsCredit(
        songUrl = videoId?.let { "https://unison.betterlyrics.org/song/$it" } ?: "https://unison.betterlyrics.org",
        submitterName = displayName,
        submitterUrl = keyId?.let { "https://unison.betterlyrics.org/curator/$it" },
    )
}
