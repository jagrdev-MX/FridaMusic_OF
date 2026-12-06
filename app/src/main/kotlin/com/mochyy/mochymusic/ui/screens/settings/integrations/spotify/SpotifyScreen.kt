package com.mochyy.mochymusic.ui.screens.settings.integrations.spotify

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CanvasBackend
import com.mochyy.mochymusic.backend.ServiceLinkResolver
import com.mochyy.mochymusic.constants.HomeSearchProviderKey
import com.mochyy.mochymusic.constants.PreferredShareLinkSourceKey
import com.mochyy.mochymusic.constants.SpotifyAutoSyncKey
import com.mochyy.mochymusic.constants.SpotifyCanvasKey
import com.mochyy.mochymusic.constants.SpotifyClientModeKey
import com.mochyy.mochymusic.constants.SpotifySyncHistoryKey
import com.mochyy.mochymusic.constants.SpotifySyncLikesKey
import com.mochyy.mochymusic.constants.SpotifySyncPlaylistsKey
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.ui.screens.settings.integrations.ServiceIntegrationPage
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordSectionTitle
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordSwitchCard
import com.mochyy.mochymusic.utils.rememberPreference

const val SpotifyRoute = "integrations_settings/spotify"

private val SpotifyGreen = Color(0xFF1DB954)

@Composable
fun SpotifyScreen(navController: NavController) {
    val name = stringResource(R.string.integration_spotify_name)
    val (homeProvider, setHomeProvider) = rememberPreference(HomeSearchProviderKey, defaultValue = "")
    val (legacySpotifyMode, setLegacySpotifyMode) = rememberPreference(SpotifyClientModeKey, defaultValue = false)
    val (preferredLinkSource, setPreferredLinkSource) = rememberPreference(
        PreferredShareLinkSourceKey,
        defaultValue = ServiceLinkResolver.SOURCE_AUTO,
    )
    val (canvasEnabled, setCanvasEnabled) = rememberPreference(SpotifyCanvasKey, defaultValue = false)
    val (autoSync, setAutoSync) = rememberPreference(SpotifyAutoSyncKey, defaultValue = true)
    val (syncHistory, setSyncHistory) = rememberPreference(SpotifySyncHistoryKey, defaultValue = true)
    val (syncLikes, setSyncLikes) = rememberPreference(SpotifySyncLikesKey, defaultValue = true)
    val (syncPlaylists, setSyncPlaylists) = rememberPreference(SpotifySyncPlaylistsKey, defaultValue = true)

    val isSpotifyHomeActive = homeProvider == ServiceIds.SPOTIFY || (homeProvider.isBlank() && legacySpotifyMode)

    ServiceIntegrationPage(
        serviceId = ServiceIds.SPOTIFY,
        title = name,
        subtitle = stringResource(R.string.spotify_integration_subtitle),
        packHighlights = stringResource(R.string.spotify_pack_highlights),
        brandIcon = R.drawable.provider_spotify,
        brandTint = SpotifyGreen,
        navController = navController,
        extraContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DiscordSectionTitle(stringResource(R.string.svc_home_search_section))
                DiscordSwitchCard(
                    title = stringResource(R.string.svc_use_for_home_search_title, name),
                    description = stringResource(R.string.svc_use_for_home_search_desc, name),
                    checked = isSpotifyHomeActive,
                    onCheckedChange = { on ->
                        setHomeProvider(if (on) ServiceIds.SPOTIFY else "")
                        setLegacySpotifyMode(on)
                    },
                )
                DiscordSwitchCard(
                    title = stringResource(R.string.spotify_copy_links_title),
                    description = stringResource(R.string.spotify_copy_links_desc),
                    checked = preferredLinkSource == ServiceLinkResolver.SOURCE_SPOTIFY,
                    onCheckedChange = { on ->
                        setPreferredLinkSource(
                            if (on) ServiceLinkResolver.SOURCE_SPOTIFY else ServiceLinkResolver.SOURCE_AUTO,
                        )
                    },
                )
                DiscordSwitchCard(
                    title = stringResource(R.string.spotify_canvas_use),
                    description = stringResource(R.string.spotify_canvas_use_desc),
                    checked = canvasEnabled,
                    onCheckedChange = { on ->
                        setCanvasEnabled(on)
                        if (on) CanvasBackend.warmUp()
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
