package com.mochyy.mochymusic.ui.screens.settings.importsync

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AccountChannelHandleKey
import com.mochyy.mochymusic.constants.AccountEmailKey
import com.mochyy.mochymusic.constants.AccountNameKey
import com.mochyy.mochymusic.constants.LastFullSyncKey
import com.mochyy.mochymusic.constants.SelectedYtmPlaylistsKey
import com.mochyy.mochymusic.constants.UseLoginForBrowse
import com.mochyy.mochymusic.constants.YtAccountIsPremiumKey
import com.mochyy.mochymusic.constants.YtExcludeImportsKey
import com.mochyy.mochymusic.constants.YtPullHistoryKey
import com.mochyy.mochymusic.constants.YtReportPlaysKey
import com.mochyy.mochymusic.constants.YtSyncAlbumsKey
import com.mochyy.mochymusic.constants.YtSyncArtistsKey
import com.mochyy.mochymusic.constants.YtSyncHoldKey
import com.mochyy.mochymusic.constants.YtSyncLibraryKey
import com.mochyy.mochymusic.constants.YtSyncLikedSongsKey
import com.mochyy.mochymusic.constants.YtSyncNewPlaylistsKey
import com.mochyy.mochymusic.constants.YtSyncPlaylistsKey
import com.mochyy.mochymusic.constants.YtmSyncKey
import com.mochyy.mochymusic.ui.component.DefaultDialog
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationPageSubtitle
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordCard
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordCardTitle
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordColors
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordSectionTitle
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordSwitchCard
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.utils.SyncState
import com.mochyy.mochymusic.utils.SyncStatus
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.ImportSyncViewModel
import kotlinx.coroutines.launch

private val YouTubeBrandRed = Color(0xFFFF0000)
private val StatusGreen = Color(0xFF34C759)
private val StatusAmber = Color(0xFFFFB340)
private val StatusRed = Color(0xFFFF453A)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YouTubeSyncScreen(
    navController: NavController,
    viewModel: ImportSyncViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val signedIn = rememberYouTubeSignedIn()
    val overlay = LocalZoomOutOverlayState.current
    val accountName by rememberPreference(AccountNameKey, "")
    val accountEmail by rememberPreference(AccountEmailKey, "")
    val accountHandle by rememberPreference(AccountChannelHandleKey, "")
    val isPremium by rememberPreference(YtAccountIsPremiumKey, false)
    val syncHold by rememberPreference(YtSyncHoldKey, false)
    val selectedYtmPlaylists by rememberPreference(SelectedYtmPlaylistsKey, "")
    val lastSyncedPref by rememberPreference(LastFullSyncKey, 0L)

    val (autoSync, onAutoSyncChange) = rememberPreference(YtmSyncKey, true)
    val (syncLikedSongs, onSyncLikedSongsChange) = rememberPreference(YtSyncLikedSongsKey, true)
    val (syncPlaylists, onSyncPlaylistsChange) = rememberPreference(YtSyncPlaylistsKey, true)
    val (syncNewPlaylists, onSyncNewPlaylistsChange) = rememberPreference(YtSyncNewPlaylistsKey, false)
    val (syncLibrary, onSyncLibraryChange) = rememberPreference(YtSyncLibraryKey, true)
    val (syncAlbums, onSyncAlbumsChange) = rememberPreference(YtSyncAlbumsKey, true)
    val (syncArtists, onSyncArtistsChange) = rememberPreference(YtSyncArtistsKey, true)
    val (pullHistory, onPullHistoryChange) = rememberPreference(YtPullHistoryKey, true)
    val (reportPlays, onReportPlaysChange) = rememberPreference(YtReportPlaysKey, true)
    val (useLoginForBrowse, onUseLoginForBrowseChange) = rememberPreference(UseLoginForBrowse, true)
    val (excludeImports, onExcludeImportsChange) = rememberPreference(YtExcludeImportsKey, false)

    val state by viewModel.youTubeState.collectAsState()
    val liveSync by viewModel.liveSyncState.collectAsState()
    val isBusy = state.running || liveSync.overallStatus is SyncStatus.Syncing

    LaunchedEffect(signedIn) {
        viewModel.refreshYouTubeMeta()
    }

    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmUpload by remember { mutableStateOf(false) }
    var confirmUndo by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var lostLikes by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()

    val lastSyncedSec = maxOf(lastSyncedPref, state.lastSyncedAtSec, liveSync.lastSyncedAtSec)
    val lastSyncedText = remember(lastSyncedSec) {
        if (lastSyncedSec <= 0L) {
            null
        } else {
            DateUtils.getRelativeTimeSpanString(
                lastSyncedSec * 1000L,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE,
            ).toString()
        }
    }

    SubSettingsScaffold(
        title = stringResource(R.string.module_youtube_name),
        backLabel = stringResource(R.string.integrations),
        onBack = { navController.navigateUp() },
    ) {
        IntegrationPageSubtitle(stringResource(R.string.yt_integration_subtitle))

        // Account hero card
        YouTubeAccountHeroCard(
            signedIn = signedIn,
            accountName = accountName,
            accountEmail = accountEmail,
            accountHandle = accountHandle,
            isPremium = isPremium,
            syncHold = syncHold,
            pendingCount = state.pendingCount,
            lastSyncedText = lastSyncedText,
            onCopyChannel = { handle ->
                val normalized = if (handle.startsWith("@")) handle else "@$handle"
                val url = "https://music.youtube.com/$normalized"
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText(accountName.ifBlank { "YouTube Music" }, url))
                TopToaster.show(text = context.getString(R.string.link_copied), iconRes = R.drawable.link)
            },
        )

        Spacer(Modifier.height(12.dp))

        // Primary action button
        PrimaryPillButton(
            text = if (signedIn) {
                if (isBusy) state.label.ifBlank { liveSync.currentOperation.ifBlank { stringResource(R.string.yt_sync_now_title) } }
                else stringResource(R.string.yt_sync_now_title)
            } else {
                stringResource(R.string.yt_sync_sign_in_title)
            },
            loading = signedIn && isBusy,
            enabled = !signedIn || !isBusy,
            onClick = {
                if (signedIn) viewModel.syncNow() else overlay.showYouTubeSignInSheet()
            },
        )

        // Paused-by-undo banner
        AnimatedVisibility(visible = signedIn && syncHold && !isBusy) {
            Column {
                Spacer(Modifier.height(12.dp))
                DiscordCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(StatusAmber),
                        )
                        Spacer(Modifier.width(10.dp))
                        DiscordCardTitle(stringResource(R.string.yt_integration_hold_title))
                    }
                    Text(
                        text = stringResource(R.string.yt_integration_hold_desc),
                        color = DiscordColors.Secondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryPillButton(
                        text = stringResource(R.string.yt_integration_hold_resume),
                        onClick = viewModel::resumePausedSync,
                    )
                }
            }
        }

        // Live sync activity & result banner
        AnimatedVisibility(visible = isBusy || state.message != null) {
            Column {
                Spacer(Modifier.height(12.dp))
                YouTubeLiveSyncCard(
                    running = isBusy,
                    label = state.label.ifBlank { liveSync.currentOperation },
                    message = state.message,
                    liveSync = liveSync,
                    onDismissMessage = viewModel::clearYouTubeMessage,
                )
            }
        }

        // Quick actions when signed in
        if (signedIn) {
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                QuickActionCard(
                    title = stringResource(R.string.yt_integration_quick_history),
                    icon = R.drawable.history,
                    enabled = !isBusy,
                    onClick = viewModel::pullHistoryNow,
                    modifier = Modifier.weight(1f),
                )
                QuickActionCard(
                    title = stringResource(R.string.yt_integration_quick_upload),
                    icon = R.drawable.cloud,
                    enabled = !isBusy,
                    onClick = { confirmUpload = true },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Active onboarding filter notice
        if (signedIn && selectedYtmPlaylists.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            DiscordCard {
                DiscordCardTitle(stringResource(R.string.yt_integration_filter_active_title))
                Text(
                    text = stringResource(R.string.yt_integration_filter_active_desc),
                    color = DiscordColors.Secondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(10.dp))
                SecondaryPillButton(
                    text = stringResource(R.string.yt_integration_filter_reset),
                    enabled = !isBusy,
                    onClick = viewModel::resetSelectedPlaylists,
                )
            }
        }

        // What stays in sync
        DiscordSectionTitle(stringResource(R.string.yt_integration_section_sync))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DiscordSwitchCard(
                title = stringResource(R.string.yt_sync_auto_sync_title),
                description = stringResource(R.string.yt_integration_auto_sync_desc),
                checked = autoSync,
                enabled = signedIn,
                onCheckedChange = onAutoSyncChange,
            )
            DiscordSwitchCard(
                title = stringResource(R.string.yt_integration_liked_songs_title),
                description = stringResource(R.string.yt_integration_liked_songs_desc),
                checked = syncLikedSongs,
                enabled = signedIn,
                onCheckedChange = onSyncLikedSongsChange,
            )
            DiscordSwitchCard(
                title = stringResource(R.string.yt_integration_playlists_title),
                description = stringResource(R.string.yt_integration_playlists_desc),
                checked = syncPlaylists,
                enabled = signedIn,
                onCheckedChange = onSyncPlaylistsChange,
            )
            DiscordSwitchCard(
                title = stringResource(R.string.yt_sync_new_playlists_title),
                description = stringResource(R.string.yt_integration_new_playlists_desc),
                checked = syncNewPlaylists,
                enabled = signedIn && syncPlaylists,
                onCheckedChange = onSyncNewPlaylistsChange,
            )
            DiscordSwitchCard(
                title = stringResource(R.string.yt_integration_library_title),
                description = stringResource(R.string.yt_integration_library_desc),
                checked = syncLibrary,
                enabled = signedIn,
                onCheckedChange = onSyncLibraryChange,
            )
            DiscordSwitchCard(
                title = stringResource(R.string.yt_integration_albums_title),
                description = stringResource(R.string.yt_integration_albums_desc),
                checked = syncAlbums,
                enabled = signedIn,
                onCheckedChange = onSyncAlbumsChange,
            )
            DiscordSwitchCard(
                title = stringResource(R.string.yt_integration_artists_title),
                description = stringResource(R.string.yt_integration_artists_desc),
                checked = syncArtists,
                enabled = signedIn,
                onCheckedChange = onSyncArtistsChange,
            )
            DiscordSwitchCard(
                title = stringResource(R.string.yt_sync_pull_history_title),
                description = stringResource(R.string.yt_integration_pull_history_desc),
                checked = pullHistory,
                enabled = signedIn,
                onCheckedChange = onPullHistoryChange,
            )
            DiscordSwitchCard(
                title = stringResource(R.string.yt_sync_report_plays_title),
                description = stringResource(R.string.yt_integration_report_plays_desc),
                checked = reportPlays,
                enabled = signedIn,
                onCheckedChange = onReportPlaysChange,
            )
        }

        // Library & playback preferences
        DiscordSectionTitle(stringResource(R.string.yt_integration_section_library))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DiscordSwitchCard(
                title = stringResource(R.string.yt_integration_browse_login_title),
                description = stringResource(R.string.yt_integration_browse_login_desc),
                checked = useLoginForBrowse,
                enabled = signedIn,
                onCheckedChange = onUseLoginForBrowseChange,
            )
            DiscordSwitchCard(
                title = stringResource(R.string.yt_sync_exclude_title),
                description = stringResource(R.string.yt_integration_exclude_imports_desc),
                checked = excludeImports,
                enabled = true,
                onCheckedChange = onExcludeImportsChange,
            )
        }

        // Recovery & maintenance
        DiscordSectionTitle(stringResource(R.string.yt_integration_section_recovery))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionRowCard(
                title = stringResource(R.string.yt_sync_undo_title),
                description = stringResource(R.string.yt_sync_undo_both_hint),
                icon = R.drawable.undo,
                enabled = state.canUndo && !isBusy,
                onClick = { confirmUndo = true },
            )
            ActionRowCard(
                title = stringResource(R.string.yt_sync_lost_likes_title),
                description = stringResource(R.string.yt_sync_lost_likes_dialog_body),
                icon = R.drawable.restore,
                enabled = !isBusy,
                onClick = { scope.launch { lostLikes = viewModel.lostLikesCount() } },
            )
            ActionRowCard(
                title = stringResource(R.string.yt_integration_cleanup_dupes_title),
                description = stringResource(R.string.yt_integration_cleanup_dupes_desc),
                icon = R.drawable.content_copy,
                enabled = !isBusy,
                onClick = viewModel::cleanupDuplicatePlaylists,
            )
            ActionRowCard(
                title = stringResource(R.string.yt_integration_clear_synced_title),
                description = stringResource(R.string.yt_integration_clear_synced_desc),
                icon = R.drawable.delete,
                enabled = !isBusy,
                destructive = true,
                onClick = { confirmClear = true },
            )
            if (signedIn) {
                ActionRowCard(
                    title = stringResource(R.string.yt_sync_sign_out),
                    description = stringResource(R.string.yt_sync_dialog_sign_out_body),
                    icon = R.drawable.logout,
                    enabled = !isBusy,
                    destructive = true,
                    onClick = { confirmSignOut = true },
                )
            }
        }

        Spacer(Modifier.height(140.dp))
    }

    if (confirmSignOut) {
        DefaultDialog(
            onDismiss = { confirmSignOut = false },
            horizontalAlignment = Alignment.Start,
            title = { Text(stringResource(R.string.yt_sync_dialog_sign_out_title)) },
            buttons = {
                TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.yt_sync_cancel)) }
                TextButton(onClick = {
                    confirmSignOut = false
                    viewModel.signOut()
                }) { Text(stringResource(R.string.yt_sync_sign_out)) }
            },
        ) {
            Text(
                stringResource(R.string.yt_sync_dialog_sign_out_body),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    if (confirmUndo) {
        DefaultDialog(
            onDismiss = { confirmUndo = false },
            horizontalAlignment = Alignment.Start,
            title = { Text(stringResource(R.string.yt_sync_undo_dialog_title)) },
            buttons = {
                TextButton(onClick = { confirmUndo = false }) { Text(stringResource(R.string.yt_sync_cancel)) }
                TextButton(onClick = {
                    confirmUndo = false
                    viewModel.undoLastSync(withYouTube = false)
                }) { Text(stringResource(R.string.yt_sync_undo_phone)) }
                TextButton(
                    enabled = signedIn,
                    onClick = {
                        confirmUndo = false
                        viewModel.undoLastSync(withYouTube = true)
                    },
                ) { Text(stringResource(R.string.yt_sync_undo_both)) }
            },
        ) {
            Text(
                stringResource(R.string.yt_sync_undo_dialog_body),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.yt_sync_undo_both_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    lostLikes?.let { count ->
        LostLikesDialog(
            count = count,
            onDismiss = { lostLikes = null },
            onConfirm = {
                lostLikes = null
                viewModel.bringBackLikes()
            },
        )
    }

    if (confirmUpload) {
        DefaultDialog(
            onDismiss = { confirmUpload = false },
            horizontalAlignment = Alignment.Start,
            title = { Text(stringResource(R.string.yt_sync_dialog_upload_title)) },
            buttons = {
                TextButton(onClick = { confirmUpload = false }) { Text(stringResource(R.string.yt_sync_cancel)) }
                TextButton(onClick = {
                    confirmUpload = false
                    viewModel.uploadLocalPlaylists()
                }) { Text(stringResource(R.string.yt_sync_dialog_upload_create)) }
            },
        ) {
            Text(
                stringResource(R.string.yt_sync_dialog_upload_body),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    if (confirmClear) {
        DefaultDialog(
            onDismiss = { confirmClear = false },
            horizontalAlignment = Alignment.Start,
            title = { Text(stringResource(R.string.yt_integration_clear_dialog_title)) },
            buttons = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.yt_sync_cancel)) }
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clearSyncedContent()
                }) { Text(stringResource(R.string.yt_integration_clear_confirm)) }
            },
        ) {
            Text(
                stringResource(R.string.yt_integration_clear_dialog_body),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YouTubeAccountHeroCard(
    signedIn: Boolean,
    accountName: String,
    accountEmail: String,
    accountHandle: String,
    isPremium: Boolean,
    syncHold: Boolean,
    pendingCount: Int,
    lastSyncedText: String?,
    onCopyChannel: (String) -> Unit,
) {
    DiscordCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Image(
                painter = painterResource(R.drawable.provider_youtube_music),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(YouTubeBrandRed),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (signedIn) accountName.ifBlank { stringResource(R.string.yt_sync_signed_in) }
                    else stringResource(R.string.yt_integration_not_signed_in),
                    color = DiscordColors.Primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = if (signedIn) {
                    listOfNotNull(
                        accountEmail.takeIf { it.isNotBlank() },
                        accountHandle.takeIf { it.isNotBlank() },
                    ).joinToString(" · ").ifBlank { stringResource(R.string.module_youtube_name) }
                } else {
                    stringResource(R.string.yt_integration_not_signed_in_desc)
                }
                Text(
                    text = subtitle,
                    color = DiscordColors.Secondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (signedIn && accountHandle.isNotBlank()) {
                IconButton(onClick = { onCopyChannel(accountHandle) }) {
                    Icon(
                        painter = painterResource(R.drawable.link),
                        contentDescription = stringResource(R.string.copy_link),
                        tint = DiscordColors.Secondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        if (signedIn) {
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(
                    text = if (syncHold) stringResource(R.string.yt_integration_hold_title) else stringResource(R.string.integration_connected),
                    dotColor = if (syncHold) StatusAmber else StatusGreen,
                )
                if (isPremium) {
                    StatusPill(
                        text = stringResource(R.string.yt_integration_premium_badge),
                        dotColor = YouTubeBrandRed,
                    )
                }
                if (pendingCount > 0) {
                    StatusPill(
                        text = stringResource(R.string.yt_integration_pending_badge, pendingCount),
                        dotColor = StatusAmber,
                    )
                }
                StatusPill(
                    text = lastSyncedText?.let { stringResource(R.string.yt_integration_synced_ago, it) }
                        ?: stringResource(R.string.yt_integration_never_synced),
                    dotColor = null,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YouTubeLiveSyncCard(
    running: Boolean,
    label: String,
    message: String?,
    liveSync: SyncState,
    onDismissMessage: () -> Unit,
) {
    DiscordCard {
        if (running) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = label.ifBlank { stringResource(R.string.yt_sync_now_title) },
                    color = DiscordColors.Primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SyncSectionChip(stringResource(R.string.yt_integration_chip_likes), liveSync.likedSongs)
                SyncSectionChip(stringResource(R.string.yt_integration_chip_library), liveSync.librarySongs)
                SyncSectionChip(stringResource(R.string.yt_integration_chip_playlists), liveSync.playlists)
                SyncSectionChip(stringResource(R.string.yt_integration_chip_albums), liveSync.likedAlbums)
                SyncSectionChip(stringResource(R.string.yt_integration_chip_artists), liveSync.artists)
                SyncSectionChip(stringResource(R.string.yt_integration_chip_history), liveSync.history)
            }
        } else if (message != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = message,
                    color = DiscordColors.Primary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismissMessage) {
                    Text(stringResource(R.string.import_sync_btn_ok))
                }
            }
        }
    }
}

@Composable
private fun SyncSectionChip(label: String, status: SyncStatus) {
    val dotColor = when (status) {
        is SyncStatus.Syncing -> StatusAmber
        is SyncStatus.Completed -> StatusGreen
        is SyncStatus.Error -> StatusRed
        is SyncStatus.Idle -> Color.White.copy(alpha = 0.25f)
    }
    StatusPill(text = label, dotColor = dotColor)
}

@Composable
private fun StatusPill(text: String, dotColor: Color?) {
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
private fun PrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    loading: Boolean = false,
    enabled: Boolean = true,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(CircleShape)
            .background(if (enabled) Color.White else Color.White.copy(alpha = 0.55f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Color.Black,
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text,
                color = Color.Black,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SecondaryPillButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(CircleShape)
            .background(DiscordColors.Field)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    @DrawableRes icon: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(DiscordColors.Card)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            color = DiscordColors.Primary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ActionRowCard(
    title: String,
    description: String,
    @DrawableRes icon: Int,
    enabled: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    DiscordCard(
        modifier = Modifier.graphicsLayer { alpha = if (enabled) 1f else 0.45f },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (destructive) StatusRed.copy(alpha = 0.16f) else DiscordColors.Field),
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = if (destructive) StatusRed else Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (destructive) StatusRed else DiscordColors.Primary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = description,
                    color = DiscordColors.Secondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun LostLikesDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    DefaultDialog(
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        title = {
            Text(
                if (count == 0) stringResource(R.string.yt_sync_lost_likes_none_title)
                else pluralStringResource(R.plurals.yt_sync_lost_likes_dialog_title, count, count),
            )
        },
        buttons = {
            if (count == 0) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.import_sync_btn_ok)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.yt_sync_cancel)) }
                TextButton(onClick = onConfirm) { Text(stringResource(R.string.yt_sync_lost_likes_confirm)) }
            }
        },
    ) {
        Text(
            stringResource(if (count == 0) R.string.yt_sync_lost_likes_none_body else R.string.yt_sync_lost_likes_dialog_body),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
