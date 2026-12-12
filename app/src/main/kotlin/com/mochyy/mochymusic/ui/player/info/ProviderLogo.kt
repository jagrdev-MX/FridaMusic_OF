// ProviderLogo.kt

package com.mochyy.mochymusic.ui.player.info

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.account.AccountService
import com.mochyy.mochymusic.modules.SourceModules
import com.mochyy.mochymusic.playback.PlayingFrom
import com.mochyy.mochymusic.ui.screens.settings.modules.ModuleLogo
import com.mochyy.mochymusic.ui.screens.settings.modules.artModel
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProviderSquircle
import com.mochyy.mochymusic.ui.screens.setup.onboarding.SquircleShape
import kotlinx.coroutines.flow.MutableStateFlow

/** a provider's own icon, the same squircle the onboarding uses; a module shows the icon it brought */
@Composable
internal fun ProviderLogo(providerId: String, name: String, size: Dp) {
    when (providerId) {
        SourceModules.YouTubeId -> ProviderSquircle(service = AccountService.YOUTUBE_MUSIC, size = size)
        "mochy.innertube" -> ModuleLogo(providerId, name, size = size.value.toInt(), fridaEssential = true)
        "applemusic" -> ProviderSquircle(service = AccountService.APPLE_MUSIC, size = size)
        "monochrome" -> Image(
            painter = painterResource(R.drawable.provider_monochrome),
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(SquircleShape),
        )
        PlayingFrom.Device, PlayingFrom.Downloads -> Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(size).clip(SquircleShape).background(Color.White.copy(alpha = 0.9f)),
        ) {
            Icon(
                imageVector = if (providerId == PlayingFrom.Device) Icons.Rounded.Smartphone else Icons.Rounded.DownloadDone,
                contentDescription = name,
                tint = Color.Black.copy(alpha = 0.75f),
                modifier = Modifier.size(size * 0.5f),
            )
        }
        else -> ModuleIcon(providerId, name, size)
    }
}

// a module's own icon from its zip or its link, and its first letter only when it brought none
@Composable
private fun ModuleIcon(providerId: String, name: String, size: Dp) {
    val modules = LocalPlayerConnection.current?.service?.sourceModules
    val entries by (modules?.entries ?: remember { MutableStateFlow(emptyList()) }).collectAsState()
    val art = remember(entries, providerId) { artModel(entries.firstOrNull { it.id == providerId }?.icon) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(SquircleShape).background(Color.White.copy(alpha = 0.16f)),
    ) {
        if (art == null) {
            Text(text = name.take(1).uppercase(), color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold)
        } else {
            AsyncImage(model = art, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        }
    }
}
