// mochy → settings → integrations: a row per service, always all of them, tapping one opens its own page

package com.mochyy.mochymusic.ui.screens.settings.integrations

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.constants.AccountNameKey
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.scrobble.ScrobbleSite
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.settings.importsync.YouTubeSyncRoute
import com.mochyy.mochymusic.ui.screens.settings.importsync.rememberYouTubeSignedIn
import com.mochyy.mochymusic.ui.screens.settings.integrations.apple.AppleMusicIntegrationRoute
import com.mochyy.mochymusic.ui.screens.settings.integrations.backup.BackupRoute
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordRoute
import com.mochyy.mochymusic.ui.screens.settings.integrations.spotify.SpotifyRoute
import com.mochyy.mochymusic.utils.rememberPreference

const val IntegrationsRoute = "integrations_settings"

// brand tile colours so round logos read as crisp tiles
private val YouTubeMusicRed = Color(0xFFFF0000)
private val AppleMusicPink = Color(0xFFFA233B)
private val SpotifyGreen = Color(0xFF1DB954)
// backup has no brand of its own, so its white cloud sits on a plain blue tile
private val BackupBlue = Color(0xFF2F7CF6)

@Composable
fun IntegrationsScreen(navController: NavController) {
    var refreshTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshTick++ }

    val ytSignedIn = rememberYouTubeSignedIn()
    val ytName by rememberPreference(AccountNameKey, "")
    val showHiddenIntegrations = false
    val appleMod = remember(refreshTick) { if (showHiddenIntegrations) ServiceIntegrationBackend.module(ServiceIds.APPLE_MUSIC) else null }
    val appleState = remember(refreshTick) { appleMod?.accountState() }
    val appleProfile = remember(refreshTick) { appleMod?.profile() }
    val spotifyMod = remember(refreshTick) { if (showHiddenIntegrations) ServiceIntegrationBackend.module(ServiceIds.SPOTIFY) else null }
    val spotifyState = remember(refreshTick) { spotifyMod?.accountState() }
    val spotifyProfile = remember(refreshTick) { spotifyMod?.profile() }

    val ytDesc = if (ytSignedIn) {
        ytName.takeIf { it.isNotBlank() }?.let { stringResource(R.string.integration_connected_as, it) }
            ?: stringResource(R.string.integration_connected)
    } else {
        stringResource(R.string.module_youtube_desc)
    }

    val appleDesc = when {
        appleMod == null -> stringResource(R.string.integration_pack_not_installed)
        appleState is AccountState.SignedIn -> appleProfile?.region?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.integration_connected_as, it) }
            ?: stringResource(R.string.integration_connected)
        else -> stringResource(R.string.integration_apple_music_desc)
    }

    val spotifyDesc = when {
        spotifyMod == null -> stringResource(R.string.integration_pack_not_installed)
        spotifyState is AccountState.SignedIn -> spotifyProfile?.displayName?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.integration_connected_as, it) }
            ?: stringResource(R.string.integration_connected)
        else -> stringResource(R.string.integration_spotify_desc)
    }

    SubSettingsScaffold(
        title = stringResource(R.string.integrations),
        onBack = { navController.navigateUp() },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IntegrationRow(
                name = stringResource(R.string.module_youtube_name),
                description = ytDesc,
                icon = R.drawable.provider_youtube_music,
                iconBackground = YouTubeMusicRed,
                onClick = { navController.navigate(YouTubeSyncRoute) },
            )
            if (showHiddenIntegrations) {
                IntegrationRow(
                    name = stringResource(R.string.integration_apple_music_name),
                    description = appleDesc,
                    icon = R.drawable.provider_apple_music,
                    iconBackground = AppleMusicPink,
                    onClick = { navController.navigate(AppleMusicIntegrationRoute) },
                )
                IntegrationRow(
                    name = stringResource(R.string.integration_spotify_name),
                    description = spotifyDesc,
                    icon = R.drawable.provider_spotify,
                    iconBackground = SpotifyGreen,
                    onClick = { navController.navigate(SpotifyRoute) },
                )
            }
            IntegrationRow(
                name = "Discord",
                description = stringResource(R.string.integration_discord_desc),
                icon = R.drawable.integration_discord,
                onClick = { navController.navigate(DiscordRoute) },
            )
            if (showHiddenIntegrations) IntegrationRow(
                name = ScrobbleSite.LASTFM.label,
                description = stringResource(R.string.integration_scrobbling_desc, ScrobbleSite.LASTFM.label),
                icon = R.drawable.integration_lastfm,
                onClick = { navController.navigate(scrobbleServiceRoute(ScrobbleSite.LASTFM)) },
            )
            IntegrationRow(
                name = ScrobbleSite.LIBREFM.label,
                description = stringResource(R.string.integration_scrobbling_desc, ScrobbleSite.LIBREFM.label),
                icon = R.drawable.integration_librefm,
                onClick = { navController.navigate(scrobbleServiceRoute(ScrobbleSite.LIBREFM)) },
            )
            IntegrationRow(
                name = ScrobbleSite.LISTENBRAINZ.label,
                description = stringResource(R.string.integration_scrobbling_desc, ScrobbleSite.LISTENBRAINZ.label),
                icon = R.drawable.integration_listenbrainz,
                onClick = { navController.navigate(scrobbleServiceRoute(ScrobbleSite.LISTENBRAINZ)) },
            )
            IntegrationRow(
                name = stringResource(R.string.integration_backup_name),
                description = stringResource(R.string.integration_backup_desc),
                icon = R.drawable.backup,
                iconBackground = BackupBlue,
                iconPadding = 7.dp,
                onClick = { navController.navigate(BackupRoute) },
            )
        }

        Spacer(Modifier.height(140.dp))
    }
}
