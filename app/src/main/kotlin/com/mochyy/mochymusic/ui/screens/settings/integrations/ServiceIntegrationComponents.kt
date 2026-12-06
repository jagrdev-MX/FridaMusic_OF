package com.mochyy.mochymusic.ui.screens.settings.integrations

import android.text.format.DateUtils
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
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
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.ServiceHistoryArchive
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.IntegrationAlbum
import com.mochyy.mochymusic.module.IntegrationArtist
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationShelf
import com.mochyy.mochymusic.module.IntegrationTopStats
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
import com.mochyy.mochymusic.ui.screens.settings.modules.ModulesRoute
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
 * Shared native-client integration shell for separate Apple Music and Spotify `.mochypck` packs.
 * Hosts pack install card (when absent), account hero + live two-way sync bar, link paste/import,
 * For You / Search / Playlists / Albums / All-Time History tabs, direct playback, Smart Radio, and Top Stats.
 */
@Composable
internal fun ServiceIntegrationPage(
    serviceId: String,
    title: String,
    subtitle: String,
    @DrawableRes brandIcon: Int,
    brandTint: Color,
    navController: NavController,
    packHighlights: String = "",
    extraContent: (@Composable () -> Unit)? = null,
    viewModel: ServiceIntegrationViewModel = hiltViewModel(),
    modulesViewModel: ModulesViewModel = hiltViewModel(),
    importViewModel: ImportSyncViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val overlay = LocalZoomOutOverlayState.current
    val playerConnection = LocalPlayerConnection.current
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

    val isSignedIn = state.installed && state.accountState is AccountState.SignedIn

    SubSettingsScaffold(
        title = title,
        backLabel = stringResource(R.string.integrations),
        onBack = { navController.navigateUp() },
    ) {
        IntegrationPageSubtitle(subtitle)

        if (!state.installed) {
            PackMissingHeroCard(
                title = title,
                highlights = packHighlights,
                brandIcon = brandIcon,
                brandTint = brandTint,
                onOpenModules = { navController.navigate(ModulesRoute) },
            )
        } else {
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

            // Primary sign-in or Sync + Refresh/Verify/Sign-out bar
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
                // Primary full two-way sync button
                val syncing = state.syncStatus.running
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(if (syncing) DiscordColors.FieldSelected else Color.White)
                        .clickable(enabled = !syncing, onClick = viewModel::syncNow),
                ) {
                    if (syncing) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = state.syncStatus.label.ifBlank { stringResource(R.string.svc_integration_sync_now) },
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.sync),
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.svc_integration_sync_now),
                                color = Color.Black,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                state.syncStatus.message?.takeIf { it.isNotBlank() }?.let { msg ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = msg,
                        color = DiscordColors.Secondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                Spacer(Modifier.height(8.dp))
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

            // Optional service-specific switches (Spotify Client Mode, Link Copy, Canvas, Two-Way Sync toggles)
            if (extraContent != null) {
                Spacer(Modifier.height(10.dp))
                extraContent()
            }
        }

        // Quick link paste & import card (works even when signed out or pack not installed!)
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

        // Signed-in full client explorer (For You / Search / Playlists / Albums / All-Time History)
        if (isSignedIn) {
            DiscordSectionTitle(title)
            ServiceScrollableTabs(
                selected = state.selectedTab,
                onSelect = viewModel::selectTab,
            )
            Spacer(Modifier.height(12.dp))

            when {
                state.selectedTab != IntegrationTab.Search && state.loadingTab && !hasContentForTab(state) -> {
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
                        IntegrationTab.ForYou -> ForYouSection(
                            serviceName = title,
                            shelves = state.shelves,
                            supportsTopStats = state.supportsTopStats,
                            topStats = state.topStats,
                            topStatsRange = state.topStatsRange,
                            loadingTopStats = state.loadingTopStats,
                            supportsRadio = state.supportsRadio,
                            busyTrackKey = state.busyTrackKey,
                            trackBusyKey = viewModel::trackBusyKey,
                            onSelectRange = viewModel::selectTopStatsRange,
                            onPlayTrack = { track -> viewModel.playTrack(track, playerConnection) },
                            onSmartRadio = { track -> viewModel.startSmartRadio(track, playerConnection) },
                            onArtistRadio = { artist -> viewModel.startArtistRadio(artist, playerConnection) },
                            onOpenPlaylist = viewModel::openPlaylist,
                            onOpenAlbum = viewModel::openAlbum,
                            onCopyLink = { url, name -> viewModel.copyLink(url, name) },
                        )

                        IntegrationTab.Search -> SearchSection(
                            serviceName = title,
                            query = state.searchQuery,
                            searching = state.searching,
                            result = state.searchResult,
                            supportsRadio = state.supportsRadio,
                            supportsWriteLikes = state.supportsWriteLikes,
                            busyTrackKey = state.busyTrackKey,
                            trackBusyKey = viewModel::trackBusyKey,
                            onQueryChange = viewModel::updateSearchQuery,
                            onSearch = viewModel::runSearch,
                            onPlayTrack = { track -> viewModel.playTrack(track, playerConnection) },
                            onSmartRadio = { track -> viewModel.startSmartRadio(track, playerConnection) },
                            onSaveTrack = viewModel::saveTrackToService,
                            onArtistRadio = { artist -> viewModel.startArtistRadio(artist, playerConnection) },
                            onOpenPlaylist = viewModel::openPlaylist,
                            onOpenAlbum = viewModel::openAlbum,
                            onCopyLink = { url, name -> viewModel.copyLink(url, name) },
                        )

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

                        IntegrationTab.History -> AllTimeHistorySection(
                            archived = state.archivedHistory,
                            syncing = state.syncStatus.running,
                            supportsRadio = state.supportsRadio,
                            busyTrackKey = state.busyTrackKey,
                            trackBusyKey = viewModel::trackBusyKey,
                            onSyncHistory = viewModel::syncHistoryNow,
                            onPlayTrack = { track -> viewModel.playTrack(track, playerConnection) },
                            onSmartRadio = { track -> viewModel.startSmartRadio(track, playerConnection) },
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
        } else if (state.installed) {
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

    // Tracklist inspection dialog for tapped playlist or album (with 1-tap Play per track!)
    state.preview?.let { preview ->
        CollectionPreviewDialog(
            preview = preview,
            preparingImport = state.preparingImport,
            onDismiss = viewModel::closePreview,
            onPlayTrack = { track -> viewModel.playTrack(track, playerConnection) },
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
    IntegrationTab.ForYou -> state.shelves.isNotEmpty() || state.topStats != null
    IntegrationTab.Search -> true
    IntegrationTab.Playlists -> state.playlists.isNotEmpty()
    IntegrationTab.Albums -> state.albums.isNotEmpty()
    IntegrationTab.History -> state.archivedHistory.isNotEmpty() || state.history.isNotEmpty()
}

@Composable
private fun PackMissingHeroCard(
    title: String,
    highlights: String,
    @DrawableRes brandIcon: Int,
    brandTint: Color,
    onOpenModules: () -> Unit,
) {
    DiscordCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Image(
                painter = painterResource(brandIcon),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(brandTint),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.svc_pack_missing_title, title),
                    color = DiscordColors.Primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.svc_pack_missing_body, title),
                    color = DiscordColors.Secondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        if (highlights.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = highlights,
                color = DiscordColors.Primary.copy(alpha = 0.85f),
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        Spacer(Modifier.height(14.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(onClick = onOpenModules),
        ) {
            Text(
                text = stringResource(R.string.svc_pack_install_button),
                color = Color.Black,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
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
    val lastSyncedRel = remember(state.syncStatus.lastSyncedAtSec) {
        state.syncStatus.lastSyncedAtSec.takeIf { it > 0L }?.let { sec ->
            DateUtils.getRelativeTimeSpanString(
                sec * 1000L,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE,
            ).toString()
        }
    }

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
                        lastSyncedRel?.let { stringResource(R.string.yt_integration_synced_ago, it) },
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
            if (signedIn && state.syncStatus.archivedHistoryCount > 0) {
                BadgeChip(
                    text = stringResource(R.string.svc_integration_archived_count, state.syncStatus.archivedHistoryCount),
                    dotColor = null,
                )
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
private fun ServiceScrollableTabs(
    selected: IntegrationTab,
    onSelect: (IntegrationTab) -> Unit,
) {
    val tabs = listOf(
        IntegrationTab.ForYou to stringResource(R.string.svc_integration_tab_for_you),
        IntegrationTab.Search to stringResource(R.string.svc_integration_tab_search),
        IntegrationTab.Playlists to stringResource(R.string.svc_integration_tab_playlists),
        IntegrationTab.Albums to stringResource(R.string.svc_integration_tab_albums),
        IntegrationTab.History to stringResource(R.string.svc_integration_tab_all_history),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        tabs.forEach { (tab, label) ->
            val active = tab == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(if (active) Color.White else DiscordColors.Field)
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 14.dp),
            ) {
                Text(
                    text = label,
                    color = if (active) Color.Black else DiscordColors.Secondary,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ForYouSection(
    serviceName: String,
    shelves: List<IntegrationShelf>,
    supportsTopStats: Boolean,
    topStats: IntegrationTopStats?,
    topStatsRange: String,
    loadingTopStats: Boolean,
    supportsRadio: Boolean,
    busyTrackKey: String?,
    trackBusyKey: (IntegrationTrack) -> String,
    onSelectRange: (String) -> Unit,
    onPlayTrack: (IntegrationTrack) -> Unit,
    onSmartRadio: (IntegrationTrack) -> Unit,
    onArtistRadio: (IntegrationArtist) -> Unit,
    onOpenPlaylist: (IntegrationPlaylist) -> Unit,
    onOpenAlbum: (IntegrationAlbum) -> Unit,
    onCopyLink: (String, String) -> Unit,
) {
    if (shelves.isEmpty() && topStats == null) {
        EmptyStateCard(stringResource(R.string.svc_integration_empty_for_you))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Personalized shelves (Made For You, Jump Back In, New Releases, Smart Picks, Listen Now)
        shelves.forEach { shelf ->
            DiscordCard {
                Text(
                    text = shelf.title,
                    color = DiscordColors.Primary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                shelf.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                    Text(
                        text = sub,
                        color = DiscordColors.Secondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))

                if (shelf.playlists.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        shelf.playlists.take(12).forEach { pl ->
                            ShelfSquareCard(
                                title = pl.name,
                                subtitle = pl.ownerName ?: pl.trackCount?.let { "$it songs" },
                                artworkUrl = pl.artworkUrl,
                                fallbackIcon = R.drawable.playlist_play,
                                onClick = { onOpenPlaylist(pl) },
                            )
                        }
                    }
                }
                if (shelf.albums.isNotEmpty()) {
                    if (shelf.playlists.isNotEmpty()) Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        shelf.albums.take(12).forEach { alb ->
                            ShelfSquareCard(
                                title = alb.name,
                                subtitle = alb.artist,
                                artworkUrl = alb.artworkUrl,
                                fallbackIcon = R.drawable.album,
                                onClick = { onOpenAlbum(alb) },
                            )
                        }
                    }
                }
                if (shelf.tracks.isNotEmpty()) {
                    if (shelf.playlists.isNotEmpty() || shelf.albums.isNotEmpty()) Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        shelf.tracks.take(8).forEach { track ->
                            ServiceTrackRow(
                                track = track,
                                subtitle = track.artist.ifBlank { track.album.orEmpty() },
                                busy = busyTrackKey == trackBusyKey(track),
                                showRadio = supportsRadio && track.id != null,
                                showLike = false,
                                onPlay = { onPlayTrack(track) },
                                onRadio = { onSmartRadio(track) },
                                onLike = {},
                                onCopyLink = { url -> onCopyLink(url, track.title) },
                            )
                        }
                    }
                }
            }
        }

        // Spotify Wrapped-style Top Stats card
        if (supportsTopStats) {
            DiscordCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.svc_integration_top_stats_title),
                        color = DiscordColors.Primary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (loadingTopStats) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val ranges = listOf(
                    "short_term" to stringResource(R.string.svc_integration_range_short),
                    "medium_term" to stringResource(R.string.svc_integration_range_medium),
                    "long_term" to stringResource(R.string.svc_integration_range_long),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ranges.forEach { (key, label) ->
                        val active = topStatsRange == key
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) Color.White else DiscordColors.Field)
                                .clickable { onSelectRange(key) }
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.Black else DiscordColors.Secondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                if (topStats != null && topStats.topArtists.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.svc_integration_top_artists),
                        color = DiscordColors.Secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        topStats.topArtists.take(10).forEach { artist ->
                            ArtistChipCard(
                                artist = artist,
                                onClick = {
                                    if (supportsRadio) onArtistRadio(artist)
                                    else artist.shareUrl?.let { onCopyLink(it, artist.name) }
                                },
                            )
                        }
                    }
                }

                if (topStats != null && topStats.topTracks.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.svc_integration_top_tracks),
                        color = DiscordColors.Secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        topStats.topTracks.take(10).forEachIndexed { idx, track ->
                            ServiceTrackRow(
                                track = track,
                                indexBadge = idx + 1,
                                subtitle = track.artist.ifBlank { serviceName },
                                busy = busyTrackKey == trackBusyKey(track),
                                showRadio = supportsRadio && track.id != null,
                                showLike = false,
                                onPlay = { onPlayTrack(track) },
                                onRadio = { onSmartRadio(track) },
                                onLike = {},
                                onCopyLink = { url -> onCopyLink(url, track.title) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSection(
    serviceName: String,
    query: String,
    searching: Boolean,
    result: IntegrationSearchResult?,
    supportsRadio: Boolean,
    supportsWriteLikes: Boolean,
    busyTrackKey: String?,
    trackBusyKey: (IntegrationTrack) -> String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onPlayTrack: (IntegrationTrack) -> Unit,
    onSmartRadio: (IntegrationTrack) -> Unit,
    onSaveTrack: (IntegrationTrack) -> Unit,
    onArtistRadio: (IntegrationArtist) -> Unit,
    onOpenPlaylist: (IntegrationPlaylist) -> Unit,
    onOpenAlbum: (IntegrationAlbum) -> Unit,
    onCopyLink: (String, String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DiscordCard {
            DiscordTextField(
                value = query,
                onValueChange = onQueryChange,
                hint = stringResource(R.string.svc_integration_search_hint, serviceName),
            )
            Spacer(Modifier.height(10.dp))
            val canSearch = query.isNotBlank() && !searching
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(if (canSearch) Color.White else DiscordColors.FieldSelected)
                    .clickable(enabled = canSearch, onClick = onSearch),
            ) {
                if (searching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.svc_integration_search_action),
                        color = if (canSearch) Color.Black else DiscordColors.Secondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        if (result == null) {
            EmptyStateCard(stringResource(R.string.svc_integration_search_empty, serviceName))
            return
        }

        if (result.tracks.isEmpty() && result.artists.isEmpty() && result.albums.isEmpty() && result.playlists.isEmpty()) {
            EmptyStateCard(stringResource(R.string.search_no_results))
            return
        }

        if (result.tracks.isNotEmpty()) {
            DiscordCard {
                DiscordCardTitle("Songs")
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    result.tracks.take(15).forEach { track ->
                        ServiceTrackRow(
                            track = track,
                            subtitle = listOfNotNull(
                                track.artist.takeIf { it.isNotBlank() },
                                track.album?.takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                            busy = busyTrackKey == trackBusyKey(track),
                            showRadio = supportsRadio && track.id != null,
                            showLike = supportsWriteLikes && track.id != null,
                            onPlay = { onPlayTrack(track) },
                            onRadio = { onSmartRadio(track) },
                            onLike = { onSaveTrack(track) },
                            onCopyLink = { url -> onCopyLink(url, track.title) },
                        )
                    }
                }
            }
        }

        if (result.artists.isNotEmpty()) {
            DiscordCard {
                DiscordCardTitle("Artists")
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    result.artists.take(10).forEach { artist ->
                        ArtistChipCard(
                            artist = artist,
                            onClick = {
                                if (supportsRadio) onArtistRadio(artist)
                                else artist.shareUrl?.let { onCopyLink(it, artist.name) }
                            },
                        )
                    }
                }
            }
        }

        if (result.albums.isNotEmpty()) {
            DiscordCard {
                DiscordCardTitle("Albums")
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    result.albums.take(10).forEach { album ->
                        ShelfSquareCard(
                            title = album.name,
                            subtitle = album.artist,
                            artworkUrl = album.artworkUrl,
                            fallbackIcon = R.drawable.album,
                            onClick = { onOpenAlbum(album) },
                        )
                    }
                }
            }
        }

        if (result.playlists.isNotEmpty()) {
            DiscordCard {
                DiscordCardTitle("Playlists")
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    result.playlists.take(10).forEach { playlist ->
                        ShelfSquareCard(
                            title = playlist.name,
                            subtitle = playlist.ownerName,
                            artworkUrl = playlist.artworkUrl,
                            fallbackIcon = R.drawable.playlist_play,
                            onClick = { onOpenPlaylist(playlist) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfSquareCard(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    @DrawableRes fallbackIcon: Int,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(120.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        ArtworkTile(url = artworkUrl, fallbackIcon = fallbackIcon, sizeDp = 120)
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            color = DiscordColors.Primary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = DiscordColors.Secondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArtistChipCard(
    artist: IntegrationArtist,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(84.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        if (!artist.artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = artist.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(DiscordColors.Field),
            )
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(DiscordColors.Field),
            ) {
                Icon(
                    painter = painterResource(R.drawable.artist),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = artist.name,
            color = DiscordColors.Primary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ServiceTrackRow(
    track: IntegrationTrack,
    subtitle: String,
    busy: Boolean,
    showRadio: Boolean,
    showLike: Boolean,
    onPlay: () -> Unit,
    onRadio: () -> Unit,
    onLike: () -> Unit,
    onCopyLink: (String) -> Unit,
    indexBadge: Int? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = !busy, onClick = onPlay)
            .padding(vertical = 4.dp),
    ) {
        if (indexBadge != null) {
            Text(
                text = "$indexBadge",
                color = DiscordColors.Secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(22.dp),
            )
        }
        ArtworkTile(url = track.artworkUrl, fallbackIcon = R.drawable.music_note, sizeDp = 42)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (busy) DiscordColors.Secondary else DiscordColors.Primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = DiscordColors.Secondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        if (showLike) {
            IconButton(onClick = onLike, modifier = Modifier.size(32.dp)) {
                Icon(
                    painter = painterResource(R.drawable.favorite_border),
                    contentDescription = null,
                    tint = DiscordColors.Secondary,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        if (showRadio) {
            IconButton(onClick = onRadio, enabled = !busy, modifier = Modifier.size(32.dp)) {
                Icon(
                    painter = painterResource(R.drawable.radio),
                    contentDescription = stringResource(R.string.svc_integration_smart_radio),
                    tint = DiscordColors.Secondary,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        track.shareUrl?.let { url ->
            IconButton(onClick = { onCopyLink(url) }, modifier = Modifier.size(32.dp)) {
                Icon(
                    painter = painterResource(R.drawable.link),
                    contentDescription = stringResource(R.string.svc_integration_copy_link),
                    tint = DiscordColors.Secondary,
                    modifier = Modifier.size(17.dp),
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
private fun AllTimeHistorySection(
    archived: List<ServiceHistoryArchive.ArchivedEntry>,
    syncing: Boolean,
    supportsRadio: Boolean,
    busyTrackKey: String?,
    trackBusyKey: (IntegrationTrack) -> String,
    onSyncHistory: () -> Unit,
    onPlayTrack: (IntegrationTrack) -> Unit,
    onSmartRadio: (IntegrationTrack) -> Unit,
    onCopyLink: (String, String) -> Unit,
    onImportAll: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            CompactPillAction(
                text = stringResource(R.string.svc_integration_sync_history_now),
                loading = syncing,
                onClick = onSyncHistory,
                modifier = Modifier.weight(1f),
            )
            if (archived.isNotEmpty()) {
                CompactPillAction(
                    text = stringResource(R.string.svc_integration_import_all_history),
                    onClick = onImportAll,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (archived.isEmpty()) {
            EmptyStateCard(stringResource(R.string.svc_integration_empty_history))
            return
        }

        val localTag = stringResource(R.string.svc_integration_local_play_tag)
        archived.take(200).forEach { entry ->
            val track = entry.track
            val relTime = remember(entry.playedAtMs) {
                DateUtils.getRelativeTimeSpanString(
                    entry.playedAtMs,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE,
                ).toString()
            }
            val sub = listOfNotNull(
                track.artist.takeIf { it.isNotBlank() },
                relTime,
                if (entry.origin == "mochy") localTag else entry.contextName,
            ).joinToString(" · ")

            DiscordCard {
                ServiceTrackRow(
                    track = track,
                    subtitle = sub,
                    busy = busyTrackKey == trackBusyKey(track),
                    showRadio = supportsRadio && track.id != null,
                    showLike = false,
                    onPlay = { onPlayTrack(track) },
                    onRadio = { onSmartRadio(track) },
                    onLike = {},
                    onCopyLink = { url -> onCopyLink(url, track.title) },
                )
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
    onPlayTrack: (IntegrationTrack) -> Unit,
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
                            onPlay = { onPlayTrack(track) },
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
    onPlay: () -> Unit,
    onCopyLink: (String) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onPlay)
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
