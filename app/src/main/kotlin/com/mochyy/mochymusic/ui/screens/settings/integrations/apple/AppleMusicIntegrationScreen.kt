package com.mochyy.mochymusic.ui.screens.settings.integrations.apple

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.module.applemusic.AppleMusicModule
import com.mochyy.mochymusic.ui.screens.settings.integrations.ServiceIntegrationPage

const val AppleMusicIntegrationRoute = "integrations_settings/apple_music"

private val AppleMusicPink = Color(0xFFFA233B)

@Composable
fun AppleMusicIntegrationScreen(navController: NavController) {
    ServiceIntegrationPage(
        serviceId = AppleMusicModule.Id,
        title = stringResource(R.string.integration_apple_music_name),
        subtitle = stringResource(R.string.apple_integration_subtitle),
        brandIcon = R.drawable.provider_apple_music,
        brandTint = AppleMusicPink,
        navController = navController,
    )
}
