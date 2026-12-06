// a module's sign-in in a sheet over its page: the library import's own browser bar, web view and apple scripts

package com.mochyy.mochymusic.ui.screens.settings.modules

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.account.AccountService
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.MochyModule
import com.mochyy.mochymusic.module.ServiceHeaders
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.modules.security.ModuleUrlGuard
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.screens.settings.importsync.CaptureWebContent
import com.mochyy.mochymusic.ui.screens.settings.importsync.onSignInTick
import com.mochyy.mochymusic.ui.screens.settings.importsync.showBrowserSignInSheet
import com.mochyy.mochymusic.ui.screens.settings.importsync.spotifySignedInCookie
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProviderSquircle
import com.mochyy.mochymusic.viewmodels.ModulesViewModel

// domains belonging to mochy's own logins that an untrusted third-party module can't hijack via shared webview cookies
private val ProtectedSignInHosts = setOf(
    "google.com", "youtube.com", "googleapis.com", "discord.com", "discordapp.com",
    "spotify.com", "dropbox.com", "onedrive.live.com", "live.com", "microsoftonline.com",
    "last.fm", "libre.fm", "listenbrainz.org", "musicbrainz.org", "feed.mochy.fun", "mochy-module-feed.mochyy.workers.dev",
)

private fun isAllowedSignInUrl(url: String, trusted: Boolean): Boolean {
    if (!url.startsWith("https://", ignoreCase = true)) return false
    if (!ModuleUrlGuard.isSafeRemoteUrl(url)) return false
    if (trusted) return true
    val host = runCatching { java.net.URI(url).host?.lowercase()?.trimEnd('.') }.getOrNull() ?: return false
    return ProtectedSignInHosts.none { blocked -> host == blocked || host.endsWith(".$blocked") }
}

/** opens the module's sign-in; [onDone] hears how it went once the account is in, the sheet closes itself */
fun PopupSheetState.showModuleSignInSheet(module: MochyModule, viewModel: ModulesViewModel, onDone: (AccountState) -> Unit) {
    val spec = module.signIn ?: return
    val id = module.info.id
    val trusted = (id == ServiceIds.APPLE_MUSIC || id == ServiceIds.SPOTIFY) && viewModel.isOfficialOrBuiltIn(id)
    if (!isAllowedSignInUrl(spec.startUrl, trusted) || spec.sessionOrigins.any { !isAllowedSignInUrl(it, trusted) }) {
        onDone(AccountState.Expired("lol nice try"))
        return
    }
    val importService = when (id) {
        ServiceIds.APPLE_MUSIC -> AccountService.APPLE_MUSIC
        ServiceIds.SPOTIFY -> AccountService.SPOTIFY
        else -> null
    }
    showBrowserSignInSheet(
        title = { stringResource(R.string.module_sign_in_to, module.info.name) },
        icon = {
            if (importService != null) ProviderSquircle(importService, size = 38.dp) else ModuleLogo(id, module.info.name, size = 38)
        },
        startUrl = spec.startUrl,
    ) { onUrlChange, close, modifier ->
        val finish: (AccountState) -> Unit = { state ->
            close()
            onDone(state)
        }
        DisposableEffect(Unit) {
            viewModel.resetSignIn()
            onDispose { }
        }
        CaptureWebContent(
            startUrl = spec.startUrl,
            playerOrigins = spec.sessionOrigins,
            apiHosts = importService?.apiHosts.orEmpty(),
            desktopSite = spec.desktopSite,
            onHeader = { name, value, at -> viewModel.onSignInHeader(id, name, value, at, finish) },
            onTick = { view ->
                importService?.onSignInTick(
                    view,
                    onApplePageProbe = { viewModel.onApplePageProbe(id, it, finish) },
                    onCookies = { viewModel.onAppleCookies(id, it, finish) },
                )
                if (id == ServiceIds.SPOTIFY) {
                    spotifySignedInCookie()?.let { spDc ->
                        viewModel.onSignInHeader(id, ServiceHeaders.SPOTIFY_COOKIE, spDc, "https://open.spotify.com/", finish)
                    }
                }
            },
            onExit = close,
            onUrlChange = onUrlChange,
            modifier = modifier,
        )
    }
}
