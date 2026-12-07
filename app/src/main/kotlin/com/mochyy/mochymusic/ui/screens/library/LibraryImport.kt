// what the library shows about importing, the banner at the top that opens the import sheet and turns into a progress bar whlie an import runs, and the import sources' icons for their category cards

package com.mochyy.mochymusic.ui.screens.library

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.ImportProgress
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.importer.account.AccountService
import com.mochyy.mochymusic.ui.screens.search.SearchColors
import com.mochyy.mochymusic.ui.component.damageBoundary
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProviderSquircle
import com.mochyy.mochymusic.ui.screens.setup.onboarding.SquircleShape
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.squarable
import kotlin.math.ceil

/** The services the banner flows past - the ones an account can be imported from. */
private val BannerServices = listOf(
    AccountService.SPOTIFY,
    AccountService.APPLE_MUSIC,
    AccountService.TIDAL,
    AccountService.YOUTUBE_MUSIC,
)

private val BannerShape by squarable { RoundedCornerShape(24.dp) }

/** How long the marquee takes to carry one service's icon past - the whole set is four of these. */
private const val MarqueeMsPerIcon = 2600

/** The account service a source stands for, where it has an app icon of its own to show. */
internal fun ImportSource.service(): AccountService? = when (this) {
    ImportSource.SPOTIFY -> AccountService.SPOTIFY
    ImportSource.APPLE_MUSIC -> AccountService.APPLE_MUSIC
    ImportSource.TIDAL -> AccountService.TIDAL
    ImportSource.YOUTUBE_MUSIC -> AccountService.YOUTUBE_MUSIC
    ImportSource.DEEZER, ImportSource.SOUNDCLOUD, ImportSource.OTHER -> null
}

/** The services the Imported tab always lists, in the mock's order, even before anything came from them. */
internal val ImportedTabServices = listOf(
    ImportSource.SPOTIFY,
    ImportSource.YOUTUBE_MUSIC,
    ImportSource.APPLE_MUSIC,
    ImportSource.TIDAL,
)

/** A service's name on a half-width card, where "YouTube Music" next to its icon would be cut off. */
internal val ImportSource.cardLabel: String
    get() = if (this == ImportSource.YOUTUBE_MUSIC) "YouTube" else label

/** A source's app icon, or - for one with no icon of ours - a neutral squircle with a note in it. */
@Composable
internal fun ImportSourceIcon(source: ImportSource, size: Dp, modifier: Modifier = Modifier) {
    val service = source.service()
    if (service != null) {
        ProviderSquircle(service, size = size, modifier = modifier)
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(SquircleShape)
                .background(SearchColors.TileHigh),
        ) {
            Icon(
                painter = painterResource(R.drawable.library_music),
                contentDescription = source.label,
                tint = SearchColors.Secondary,
                modifier = Modifier.size(size * 0.5f),
            )
        }
    }
}

// the banner at the top of the all and imported tabs, idle it invites an import with the services' icons flowing past and opens the import sheet, and while an import runs it's replaced by its progress
@Composable
fun LibraryImportBanner(
    progress: ImportProgress,
    onOpenSheet: () -> Unit,
    onOpenProgress: () -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    Crossfade(
        targetState = progress.isRunning,
        label = "libraryImportBanner",
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
    ) { running ->
        if (running) {
            ImportProgressBanner(progress = progress, onClick = onOpenProgress)
        } else {
            ImportPromoBanner(onClick = onOpenSheet, onDismiss = onDismiss)
        }
    }
}

@Composable
private fun ImportPromoBanner(onClick: () -> Unit, onDismiss: (() -> Unit)? = null) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BannerShape)
            .background(SearchColors.Tile)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 22.dp),
        ) {
            ProviderMarquee()
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.lib_import_banner_title),
                color = SearchColors.Primary,
                fontSize = 21.sp,
                lineHeight = 25.sp,
                letterSpacing = (-0.4).sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 22.dp),
            )
        }
        if (onDismiss != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(role = Role.Button, onClick = onDismiss),
            ) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = stringResource(R.string.close),
                    tint = SearchColors.Primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

// the services' icons in a row that carries on past both edges of the card moving left forever, one set of icons is its own period so the row slides one set's width before starting over, moved in a graphics layer so it costs a redraw a frame and no recomposition
@Composable
private fun ProviderMarquee(modifier: Modifier = Modifier) {
    val tile = 56.dp
    val gap = 14.dp
    val setWidth = (tile + gap) * BannerServices.size
    val setPx = with(LocalDensity.current) { setWidth.toPx() }

    val travel = rememberInfiniteTransition(label = "providerMarquee").animateFloat(
        initialValue = 0f,
        targetValue = setPx,
        animationSpec = infiniteRepeatable(tween(MarqueeMsPerIcon * BannerServices.size, easing = LinearEasing)),
        label = "providerMarqueeTravel",
    )

    // moves for as long as the library is open, bounded so it repaints the strip and not the whole screen and both glass bars on every frame
    BoxWithConstraints(modifier = modifier.fillMaxWidth().height(tile).clipToBounds().damageBoundary()) {
        // Enough sets to cover the card plus the one that slides out of view.
        val sets = ceil(maxWidth / setWidth).toInt() + 1
        Row(
            modifier = Modifier
                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                .graphicsLayer { translationX = -travel.value },
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            repeat(sets) {
                BannerServices.forEach { service ->
                    ProviderSquircle(service, size = tile)
                }
            }
        }
    }
}

/** The banner while an import runs: a white bar and what it is doing. */
@Composable
private fun ImportProgressBanner(progress: ImportProgress, onClick: () -> Unit) {
    val total = progress.totalTracks
    val done = minOf(progress.processedTracks, total)
    val fraction = animateFloatAsState(
        targetValue = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f,
        animationSpec = tween(350),
        label = "libraryImportFraction",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BannerShape)
            .background(SearchColors.Tile)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 26.dp),
    ) {
        // Drawn from the animated value in the draw phase: the bar moves without recomposing.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .drawBehind {
                    drawRoundRect(
                        color = Color.White,
                        size = Size(size.width * fraction.value.coerceAtLeast(0.02f), size.height),
                        cornerRadius = CornerRadius(size.height / 2f),
                    )
                },
        )
        Spacer(Modifier.height(24.dp))
        Text(
            text = when {
                progress.resync != null && total <= 0 ->
                    stringResource(R.string.lib_import_checking_resync, progress.resync.playlistName)
                progress.resync != null ->
                    stringResource(R.string.lib_import_adding_resync, done, total, progress.resync.playlistName)
                total <= 0 -> stringResource(R.string.lib_import_getting_ready)
                progress.source != null ->
                    stringResource(R.string.lib_import_adding_from, done, total, progress.source.label)
                else -> stringResource(R.string.lib_import_adding, done, total)
            },
            color = SearchColors.Primary,
            fontSize = 21.sp,
            lineHeight = 25.sp,
            letterSpacing = (-0.4).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
