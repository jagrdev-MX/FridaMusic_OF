package com.mochyy.mochymusic.ui.screens.settings.integrations.spotify

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CanvasBackend
import com.mochyy.mochymusic.constants.SpotifyCanvasKey
import com.mochyy.mochymusic.module.spotify.SpotifyModule
import com.mochyy.mochymusic.ui.screens.settings.integrations.ServiceIntegrationPage
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordSwitchCard
import com.mochyy.mochymusic.utils.rememberPreference

const val SpotifyRoute = "integrations_settings/spotify"

private val SpotifyGreen = Color(0xFF1DB954)

@Composable
fun SpotifyScreen(navController: NavController) {
    val (canvasEnabled, setCanvasEnabled) = rememberPreference(SpotifyCanvasKey, defaultValue = false)

    ServiceIntegrationPage(
        serviceId = SpotifyModule.Id,
        title = stringResource(R.string.integration_spotify_name),
        subtitle = stringResource(R.string.spotify_integration_subtitle),
        brandIcon = R.drawable.provider_spotify,
        brandTint = SpotifyGreen,
        navController = navController,
        extraContent = {
            Column {
                DiscordSwitchCard(
                    title = stringResource(R.string.spotify_canvas_use),
                    description = stringResource(R.string.spotify_canvas_use_desc),
                    checked = canvasEnabled,
                    onCheckedChange = { on ->
                        setCanvasEnabled(on)
                        if (on) CanvasBackend.warmUp()
                    },
                )
            }
        },
    )
}
