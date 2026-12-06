package com.mochyy.mochymusic.ui.screens.settings.integrations

import android.text.format.DateUtils
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.IntegrationAlbum
import com.mochyy.mochymusic.module.IntegrationHistoryEntry
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.ui.component.DefaultDialog
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.settings.importsync.PendingImportHost
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordCard
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordCardTitle
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordColors
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordSectionTitle
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordTextField
import com.mochyy.mochymusic.ui.screens.settings.modules.moduleRoute
import com.mochyy.mochymusic.ui.screens.settings.modules.showModuleSignInSheet
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.viewmodels.CollectionPreview
import com.mochyy.mochymusic.viewmodels.ImportSyncViewModel
import com.mochyy.mochymusic.viewmodels.IntegrationTab
import com.mochyy.mochymusic.viewmodels.ModulesViewModel
import com.mochyy.mochymusic.viewmodels.ServiceIntegrationUiState
import com.mochyy.mochymusic.viewmodels.ServiceIntegrationViewModel

private val ConnectedGreen = Color(0xFF34C759)
private val WarningAmber = Color(0xFFFFB340)
private val DangerRed = Color(0xFFFF453A)

/**
 * Shared native-like integration page shell used by Apple Music and Spotify.
 * Hosts account hero card, sign-in via built-in module, link paste/import,
 * Playlists / Saved Albums / Listening History browser, copyable links, and optional service extras.
 */
@Composable
internal fun ServiceIntegrationPage(
    serviceId: String,
    title: String,
    subtitle: String,
    @DrawableRes brandIcon: Int,
    brandTint: Color,
    navController: NavController,
    extraContent: (@Composable () -> Unit)? = null,
    viewModel: ServiceIntegrationViewModel = hiltViewModel(),
    modulesViewModel: ModulesViewModel = hiltViewModel(),
    importViewModel: ImportSyncViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val overlay = LocalZoomOutOverlayState.current
    val state by viewModel.state.collectAsState()
    var confirmSignOut by remember { mutableStateOf(false) }

    LaunchedEffect(serviceId) {
        viewModel.bind(serviceId)
    }

    fun startSignIn() {
        val mod = viewModel.module(serviceId) ?: return
        overlay.showModuleSignInSheet(mod, modulesViewModel) { result ->
            val msg = when (result) {
                is AccountState.SignedIn -> context.getString(R.string.module_signed_in, title)
                is AccountState.Expired -> context.getString(R.string.module_sign_in_refused, title, result.reason)
                AccountState.SignedOut -> context.getString(R.string.module_sign_in_refused, title, "")
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            viewModel.onSignedInComplete()
        }
    }

    val isSignedIn = state.accountState is AccountState.SignedIn

    SubSettingsScaffold(
        title = title,
        backLabel = stringResource(R.string.integrations),
        onBack = { navController.navigateUp() },
    ) {
        IntegrationPageSubtitle(subtitle)

        // Account hero card
        ServiceAccountHeroCard(
            title = title,
            brandIcon = brandIcon,
            brandTint = brandTint,
            state = state,
            onCopyProfileLink = { url -> viewModel.copyLink(url, title) },
            onOpenModuleSettings = { navController.navigate(moduleRoute(serviceId)) },
        )

        Spacer(Modifier.height(12.dp))

        // Primary sign-in or refresh/verify/sign-out bar
        if (!isSignedIn) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = ::startSignIn),
            ) {
                Text(
                    text = stringResource(R.string.svc_integration_sign_in, title),
                    color = Color.Black,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                CompactPillAction(
                    text = stringResource(R.string.svc_integration_refresh),
                    loading = state.loadingTab,
                    onClick = viewModel::refreshActiveTab,
                    modifier = Modifier.weight(1f),
                )
                CompactPillAction(
                    text = stringResource(R.string.svc_integration_verify),
                    loading = state.verifying,
                    onClick = viewModel::verifyAccount,
                    modifier = Modifier.weight(1f),
                )
                CompactPillAction(
                    text = stringResource(R.string.svc_integration_sign_out),
                    textColor = DangerRed,
                    onClick = { confirmSignOut = true },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Optional service-specific section (e.g., Spotify Canvas switch)
        if (extraContent != null) {
            Spacer(Modifier.height(14.dp))
            extraContent()
        }

        // Quick link paste & import card (works even when signed out!)
        Spacer(Modifier.height(14.dp))
        ServiceLinkPasteCard(
            serviceName = title,
            value = state.linkInput,
            resolving = state.linkResolving,
            error = state.linkError,
            onValueChange = viewModel::updateLinkInput,
            onImport = {
                viewModel.resolveLinkInput { parsed, sourceLabel ->
                    importViewModel.offer(parsed, sourceLabel)
                }
            },
        )

        // Signed-in library explorer (Playlists / Saved Albums / Listening History)
        if (isSignedIn) {
            DiscordSectionTitle(title)
            ServiceSegmentedTabs(
                selected = state.selectedTab,
                onSelect = viewModel::selectTab,
            )
            Spacer(Modifier.height(12.dp))

            when {
                state.loadingTab && !hasContentForTab(state) -> {
                    DiscordCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.svc_integration_loading, title),
                                color = DiscordColors.Secondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                state.tabError != null -> {
                    DiscordCard {
                        Text(
                            text = state.tabError.orEmpty(),
                            color = DiscordColors.Secondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        CompactPillAction(
                            text = stringResource(R.string.svc_integration_refresh),
                            onClick = viewModel::refreshActiveTab,
                        )
                    }
                }

                else -> {
                    when (state.selectedTab) {
                        IntegrationTab.Playlists -> PlaylistsSection(
                            playlists = state.playlists,
                            preparingImport = state.preparingImport,
                            onOpen = viewModel::openPlaylist,
                            onCopyLink = { url, name -> viewModel.copyLink(url, name) },
                            onImport = { playlist ->
                                viewModel.importPlaylist(playlist) { parsed, label ->
                                    importViewModel.offer(parsed, label)
                                }
                            },
                        )

                        IntegrationTab.Albums -> AlbumsSection(
                            albums = state.albums,
                            preparingImport = state.preparingImport,
                            onOpen = viewModel::openAlbum,
                            onCopyLink = { url, name -> viewModel.copyLink(url, name) },
                            onImport = { album ->
                                viewModel.importAlbum(album) { parsed, label ->
                                    importViewModel.offer(parsed, label)
                                }
                            },
                        )

                        IntegrationTab.History -> HistorySection(
                            entries = state.history,
                            onCopyLink = { url, name -> viewModel.copyLink(url, name) },
                            onImportAll = {
                                viewModel.importHistoryAsPlaylist { parsed, label ->
                                    importViewModel.offer(parsed, label)
                                }
                            },
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.svc_integration_signed_out_hint),
                color = DiscordColors.Secondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            )
        }

        Spacer(Modifier.height(140.dp))
    }

    // Tracklist inspection dialog for tapped playlist or album
    state.preview?.let { preview ->
        CollectionPreviewDialog(
            preview = preview,
            preparingImport = state.preparingImport,
            onDismiss = viewModel::closePreview,
            onCopyLink = { url, name -> viewModel.copyLink(url, name) },
            onImportCollection = {
                preview.playlist?.let { pl ->
                    viewModel.closePreview()
                    viewModel.importPlaylist(pl, preview.tracks) { parsed, label ->
                        importViewModel.offer(parsed, label)
                    }
                }
                preview.album?.let { alb ->
                    viewModel.closePreview()
                    viewModel.importAlbum(alb, preview.tracks) { parsed, label ->
                        importViewModel.offer(parsed, label)
                    }
                }
            },
        )
    }

    if (confirmSignOut) {
        DefaultDialog(
            onDismiss = { confirmSignOut = false },
            horizontalAlignment = Alignment.Start,
            title = { Text(stringResource(R.string.svc_integration_sign_out_title, title)) },
            buttons = {
                TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.yt_sync_cancel)) }
                TextButton(onClick = {
                    confirmSignOut = false
                    viewModel.signOut()
                }) { Text(stringResource(R.string.svc_integration_sign_out)) }
            },
        ) {
            Text(
                text = stringResource(R.string.svc_integration_sign_out_body, title),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    PendingImportHost(viewModel = importViewModel, navController = navController)
}

private fun hasContentForTab(state: ServiceIntegrationUiState): Boolean = when (state.selectedTab) {
    IntegrationTab.Playlists -> state.playlists.isNotEmpty()
    IntegrationTab.Albums -> state.albums.isNotEmpty()
    IntegrationTab.History -> state.history.isNotEmpty()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServiceAccountHeroCard(
    title: String,
    @DrawableRes brandIcon: Int,
    brandTint: Color,
    state: ServiceIntegrationUiState,
    onCopyProfileLink: (String) -> Unit,
    onOpenModuleSettings: () -> Unit,
) {
    val acct = state.accountState
    val profile = state.profile
    val signedIn = acct is AccountState.SignedIn
    val expired = acct as? AccountState.Expired

    DiscordCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (!profile?.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = profile?.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(DiscordColors.Field),
                )
            } else {
                Image(
                    painter = painterResource(brandIcon),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(brandTint),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = when {
                        signedIn -> profile?.displayName?.takeIf { it.isNotBlank() } ?: title
                        expired != null -> expired.reason
                        else -> stringResource(R.string.svc_integration_not_connected)
                    },
                    color = DiscordColors.Primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = when {
                    signedIn -> listOfNotNull(
                        profile?.handle?.takeIf { it.isNotBlank() && it != profile.displayName },
                        profile?.region?.takeIf { it.isNotBlank() },
                    ).joinToString(" · ").ifBlank { acct.label }
                    expired != null -> stringResource(R.string.svc_integration_sign_in, title)
                    else -> title
                }
                Text(
                    text = sub,
                    color = DiscordColors.Secondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            profile?.profileUrl?.takeIf { signedIn }?.let { profileUrl ->
                IconButton(onClick = { onCopyProfileLink(profileUrl) }) {
                    Icon(
                        painter = painterResource(R.drawable.link),
                        contentDescription = stringResource(R.string.svc_integration_copy_link),
                        tint = DiscordColors.Secondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BadgeChip(
                text = when {
                    signedIn -> stringResource(R.string.integration_connected)
                    expired != null -> expired.reason
                    else -> stringResource(R.string.svc_integration_not_connected)
                },
                dotColor = when {
                    signedIn -> ConnectedGreen
                    expired != null -> WarningAmber
                    else -> Color.White.copy(alpha = 0.3f)
                },
            )
            profile?.planLabel?.takeIf { signedIn }?.let { plan ->
                BadgeChip(text = plan, dotColor = null)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(DiscordColors.FieldSelected)
                    .clickable(onClick = onOpenModuleSettings)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.svc_integration_module_settings),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
private fun BadgeChip(text: String, dotColor: Color?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .background(DiscordColors.Field)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = DiscordColors.Primary.copy(alpha = 0.85f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompactPillAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    textColor: Color = Color.White,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(DiscordColors.Card)
            .clickable(enabled = !loading, onClick = onClick)
            .padding(horizontal = 10.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(15.dp),
                strokeWidth = 2.dp,
                color = Color.White,
            )
        } else {
            Text(
                text = text,
                color = textColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ServiceLinkPasteCard(
    serviceName: String,
    value: String,
    resolving: Boolean,
    error: String?,
    onValueChange: (String) -> Unit,
    onImport: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    DiscordCard {
        DiscordCardTitle(stringResource(R.string.svc_integration_paste_link_title))
        Spacer(Modifier.height(10.dp))
        DiscordTextField(
            value = value,
            onValueChange = onValueChange,
            hint = stringResource(R.string.svc_integration_paste_link_hint, serviceName),
        )
        if (!error.isNullOrBlank()) {
            Text(
                text = error,
                color = DangerRed,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(DiscordColors.Field)
                    .clickable(enabled = !resolving) {
                        clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let(onValueChange)
                    },
            ) {
                Text(
                    text = stringResource(R.string.svc_integration_paste_button),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            val canImport = value.isNotBlank() && !resolving
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(if (canImport) Color.White else DiscordColors.FieldSelected)
                    .clickable(enabled = canImport, onClick = onImport),
            ) {
                if (resolving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.svc_integration_import_button),
                        color = if (canImport) Color.Black else DiscordColors.Secondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun ServiceSegmentedTabs(
    selected: IntegrationTab,
    onSelect: (IntegrationTab) -> Unit,
) {
    val tabs = listOf(
        IntegrationTab.Playlists to stringResource(R.string.svc_integration_tab_playlists),
        IntegrationTab.Albums to stringResource(R.string.svc_integration_tab_albums),
        IntegrationTab.History to stringResource(R.string.svc_integration_tab_history),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(CircleShape)
            .background(DiscordColors.Field)
            .padding(4.dp),
    ) {
        tabs.forEach { (tab, label) ->
            val active = tab == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(if (active) DiscordColors.FieldSelected else Color.Transparent)
                    .clickable { onSelect(tab) },
            ) {
                Text(
                    text = label,
                    color = if (active) DiscordColors.Primary else DiscordColors.Secondary,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PlaylistsSection(
    playlists: List<IntegrationPlaylist>,
    preparingImport: Boolean,
    onOpen: (IntegrationPlaylist) -> Unit,
    onCopyLink: (String, String) -> Unit,
    onImport: (IntegrationPlaylist) -> Unit,
) {
    if (playlists.isEmpty()) {
        EmptyStateCard(stringResource(R.string.svc_integration_empty_playlists))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        playlists.forEach { playlist ->
            val sub = listOfNotNull(
                playlist.trackCount?.let { stringResource(R.string.svc_integration_tracks_count, it) },
                playlist.ownerName?.let { "by $it" },
                playlist.description?.takeIf { playlist.isLibrary },
            ).joinToString(" · ").ifBlank { null }

            CollectionItemCard(
                title = playlist.name,
                subtitle = sub,
                artworkUrl = playlist.artworkUrl,
                fallbackIcon = when {
                    playlist.isLiked -> R.drawable.favorite
                    playlist.isLibrary -> R.drawable.library_music
                    else -> R.drawable.playlist_play
                },
                shareUrl = playlist.shareUrl,
                importEnabled = !preparingImport,
                onClick = { onOpen(playlist) },
                onCopyLink = { url -> onCopyLink(url, playlist.name) },
                onImport = { onImport(playlist) },
            )
        }
    }
}

@Composable
private fun AlbumsSection(
    albums: List<IntegrationAlbum>,
    preparingImport: Boolean,
    onOpen: (IntegrationAlbum) -> Unit,
    onCopyLink: (String, String) -> Unit,
    onImport: (IntegrationAlbum) -> Unit,
) {
    if (albums.isEmpty()) {
        EmptyStateCard(stringResource(R.string.svc_integration_empty_albums))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        albums.forEach { album ->
            val sub = listOfNotNull(
                album.artist.takeIf { it.isNotBlank() },
                album.releaseYear,
                album.trackCount?.let { stringResource(R.string.svc_integration_tracks_count, it) },
            ).joinToString(" · ").ifBlank { null }

            CollectionItemCard(
                title = album.name,
                subtitle = sub,
                artworkUrl = album.artworkUrl,
                fallbackIcon = R.drawable.album,
                shareUrl = album.shareUrl,
                importEnabled = !preparingImport,
                onClick = { onOpen(album) },
                onCopyLink = { url -> onCopyLink(url, album.name) },
                onImport = { onImport(album) },
            )
        }
    }
}

@Composable
private fun HistorySection(
    entries: List<IntegrationHistoryEntry>,
    onCopyLink: (String, String) -> Unit,
    onImportAll: () -> Unit,
) {
    if (entries.isEmpty()) {
        EmptyStateCard(stringResource(R.string.svc_integration_empty_history))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(CircleShape)
                .background(DiscordColors.Card)
                .clickable(onClick = onImportAll)
                .padding(horizontal = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.playlist_add),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.svc_integration_import_all_history),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        entries.forEach { entry ->
            val track = entry.track
            val relTime = remember(entry.playedAtMs) {
                entry.playedAtMs?.let {
                    DateUtils.getRelativeTimeSpanString(
                        it,
                        System.currentTimeMillis(),
                        DateUtils.MINUTE_IN_MILLIS,
                        DateUtils.FORMAT_ABBREV_RELATIVE,
                    ).toString()
                }
            }
            val sub = listOfNotNull(
                track.artist.takeIf { it.isNotBlank() },
                relTime ?: entry.contextName,
            ).joinToString(" · ").ifBlank { track.album }

            DiscordCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ArtworkTile(url = track.artworkUrl, fallbackIcon = R.drawable.music_note, sizeDp = 44)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = DiscordColors.Primary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!sub.isNullOrBlank()) {
                            Text(
                                text = sub,
                                color = DiscordColors.Secondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    track.shareUrl?.let { url ->
                        IconButton(onClick = { onCopyLink(url, track.title) }) {
                            Icon(
                                painter = painterResource(R.drawable.link),
                                contentDescription = stringResource(R.string.svc_integration_copy_link),
                                tint = DiscordColors.Secondary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionItemCard(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    @DrawableRes fallbackIcon: Int,
    shareUrl: String?,
    importEnabled: Boolean,
    onClick: () -> Unit,
    onCopyLink: (String) -> Unit,
    onImport: () -> Unit,
) {
    DiscordCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick),
        ) {
            ArtworkTile(url = artworkUrl, fallbackIcon = fallbackIcon, sizeDp = 48)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = DiscordColors.Primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = DiscordColors.Secondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (!shareUrl.isNullOrBlank()) {
                IconButton(
                    onClick = { onCopyLink(shareUrl) },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.link),
                        contentDescription = stringResource(R.string.svc_integration_copy_link),
                        tint = DiscordColors.Secondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            IconButton(
                onClick = onImport,
                enabled = importEnabled,
                modifier = Modifier
                    .size(36.dp)
                    .graphicsLayer { alpha = if (importEnabled) 1f else 0.4f },
            ) {
                Icon(
                    painter = painterResource(R.drawable.playlist_add),
                    contentDescription = stringResource(R.string.svc_integration_import_playlist),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ArtworkTile(
    url: String?,
    @DrawableRes fallbackIcon: Int,
    sizeDp: Int,
) {
    if (!url.isNullOrBlank()) {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DiscordColors.Field),
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DiscordColors.Field),
        ) {
            Icon(
                painter = painterResource(fallbackIcon),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.75f),
                modifier = Modifier.size((sizeDp * 0.45f).dp),
            )
        }
    }
}

@Composable
private fun EmptyStateCard(message: String) {
    DiscordCard {
        Text(
            text = message,
            color = DiscordColors.Secondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
        )
    }
}

@Composable
private fun CollectionPreviewDialog(
    preview: CollectionPreview,
    preparingImport: Boolean,
    onDismiss: () -> Unit,
    onCopyLink: (String, String) -> Unit,
    onImportCollection: () -> Unit,
) {
    DefaultDialog(
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtworkTile(
                    url = preview.artworkUrl,
                    fallbackIcon = if (preview.album != null) R.drawable.album else R.drawable.playlist_play,
                    sizeDp = 42,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = preview.title,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    preview.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        buttons = {
            preview.shareUrl?.let { url ->
                TextButton(onClick = { onCopyLink(url, preview.title) }) {
                    Text(stringResource(R.string.svc_integration_copy_link))
                }
            }
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.yt_sync_cancel))
            }
            TextButton(
                enabled = !preview.loading && preview.tracks.isNotEmpty() && !preparingImport,
                onClick = onImportCollection,
            ) {
                Text(stringResource(R.string.svc_integration_import_playlist))
            }
        },
    ) {
        when {
            preview.loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 16.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.svc_integration_loading_tracks), style = MaterialTheme.typography.bodyMedium)
                }
            }

            preview.error != null -> {
                Text(preview.error, style = MaterialTheme.typography.bodyMedium, color = DangerRed)
            }

            preview.tracks.isEmpty() -> {
                Text(stringResource(R.string.svc_integration_no_tracks), style = MaterialTheme.typography.bodyMedium)
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(preview.tracks) { index, track ->
                        PreviewTrackRow(
                            index = index + 1,
                            track = track,
                            onCopyLink = { url -> onCopyLink(url, track.title) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewTrackRow(
    index: Int,
    track: IntegrationTrack,
    onCopyLink: (String) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = "$index",
            color = DiscordColors.Secondary,
            fontSize = 11.sp,
            modifier = Modifier.width(24.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = listOfNotNull(
                track.artist.takeIf { it.isNotBlank() },
                track.album?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        track.shareUrl?.let { url ->
            IconButton(
                onClick = { onCopyLink(url) },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.link),
                    contentDescription = stringResource(R.string.svc_integration_copy_link),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
