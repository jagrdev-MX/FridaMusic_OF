package com.mochyy.mochymusic.ui.screens.settings.integrations.apple

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.ServiceLinkResolver
import com.mochyy.mochymusic.constants.AppleMusicAutoSyncKey
import com.mochyy.mochymusic.constants.AppleMusicSyncHistoryKey
import com.mochyy.mochymusic.constants.AppleMusicSyncLikesKey
import com.mochyy.mochymusic.constants.AppleMusicSyncPlaylistsKey
import com.mochyy.mochymusic.constants.HomeSearchProviderKey
import com.mochyy.mochymusic.constants.PreferredShareLinkSourceKey
import com.mochyy.mochymusic.constants.SpotifyClientModeKey
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.ui.screens.settings.integrations.ServiceIntegrationPage
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordSectionTitle
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordSwitchCard
import com.mochyy.mochymusic.utils.rememberPreference

const val AppleMusicIntegrationRoute = "integrations_settings/apple_music"

private val AppleMusicPink = Color(0xFFFA233B)

@Composable
fun AppleMusicIntegrationScreen(navController: NavController) {
    val name = stringResource(R.string.integration_apple_music_name)
    val (homeProvider, setHomeProvider) = rememberPreference(HomeSearchProviderKey, defaultValue = "")
    val (_, setLegacySpotifyMode) = rememberPreference(SpotifyClientModeKey, defaultValue = false)
    val (preferredLinkSource, setPreferredLinkSource) = rememberPreference(
        PreferredShareLinkSourceKey,
        defaultValue = ServiceLinkResolver.SOURCE_AUTO,
    )
    val (autoSync, setAutoSync) = rememberPreference(AppleMusicAutoSyncKey, defaultValue = true)
    val (syncHistory, setSyncHistory) = rememberPreference(AppleMusicSyncHistoryKey, defaultValue = true)
    val (syncLikes, setSyncLikes) = rememberPreference(AppleMusicSyncLikesKey, defaultValue = true)
    val (syncPlaylists, setSyncPlaylists) = rememberPreference(AppleMusicSyncPlaylistsKey, defaultValue = true)

    val isAppleHomeActive = homeProvider == ServiceIds.APPLE_MUSIC

    ServiceIntegrationPage(
        serviceId = ServiceIds.APPLE_MUSIC,
        title = name,
        subtitle = stringResource(R.string.apple_integration_subtitle),
        packHighlights = stringResource(R.string.apple_pack_highlights),
        brandIcon = R.drawable.provider_apple_music,
        brandTint = AppleMusicPink,
        navController = navController,
        extraContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DiscordSectionTitle(stringResource(R.string.svc_home_search_section))
                DiscordSwitchCard(
                    title = stringResource(R.string.svc_use_for_home_search_title, name),
                    description = stringResource(R.string.svc_use_for_home_search_desc, name),
                    checked = isAppleHomeActive,
                    onCheckedChange = { on ->
                        setHomeProvider(if (on) ServiceIds.APPLE_MUSIC else "")
                        if (on) setLegacySpotifyMode(false)
                    },
                )
                DiscordSwitchCard(
                    title = stringResource(R.string.apple_copy_links_title),
                    description = stringResource(R.string.apple_copy_links_desc),
                    checked = preferredLinkSource == ServiceLinkResolver.SOURCE_APPLE_MUSIC,
                    onCheckedChange = { on ->
                        setPreferredLinkSource(
                            if (on) ServiceLinkResolver.SOURCE_APPLE_MUSIC else ServiceLinkResolver.SOURCE_AUTO,
                        )
                    },
                )

                DiscordSectionTitle(stringResource(R.string.svc_sync_section_title))
                DiscordSwitchCard(
                    title = stringResource(R.string.svc_sync_auto_title),
                    description = stringResource(R.string.svc_sync_auto_desc),
                    checked = autoSync,
                    onCheckedChange = setAutoSync,
                )
                DiscordSwitchCard(
                    title = stringResource(R.string.svc_sync_history_title),
                    description = stringResource(R.string.svc_sync_history_desc),
                    checked = syncHistory,
                    onCheckedChange = setSyncHistory,
                )
                DiscordSwitchCard(
                    title = stringResource(R.string.svc_sync_likes_title),
                    description = stringResource(R.string.svc_sync_likes_desc),
                    checked = syncLikes,
                    onCheckedChange = setSyncLikes,
                )
                DiscordSwitchCard(
                    title = stringResource(R.string.svc_sync_playlists_title),
                    description = stringResource(R.string.svc_sync_playlists_desc),
                    checked = syncPlaylists,
                    onCheckedChange = setSyncPlaylists,
                )
            }
        },
    )
}
