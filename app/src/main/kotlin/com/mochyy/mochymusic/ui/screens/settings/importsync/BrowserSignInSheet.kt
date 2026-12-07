// BrowserSignInSheet.kt

package com.mochyy.mochymusic.ui.screens.settings.importsync

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.account.AccountService
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.screens.setup.onboarding.BrowserSheetBar
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProviderSquircle

// the browser sheet's own grey, the same as the library import's browser
internal val SignInSheetSurface = Color(0xFF1C1C1C)

// what a sign-in sheet's page gets: where to report the address it's on, a way to close the sheet, and the size to fill
typealias SignInPage = @Composable (onUrlChange: (String) -> Unit, close: () -> Unit, modifier: Modifier) -> Unit

// a sign-in page in a sheet over everything, like the library import's browser, since full pages left the mini player over the fields; onClosed runs once it's gone, however it closed
fun PopupSheetState.showBrowserSignInSheet(
    title: @Composable () -> String,
    icon: @Composable () -> Unit,
    startUrl: String,
    onClosed: () -> Unit = {},
    page: SignInPage,
): PopupSheetHandle {
    var sheet: PopupSheetHandle? = null
    sheet = showWithHandle(fullBleed = true, surface = SignInSheetSurface, onClosed = onClosed) {
        BrowserSignInContent(title(), icon, startUrl, close = { sheet?.dismiss() }, page)
    }
    return sheet
}

// the app's own youtube account, through google's sign-in page; a toast says who signed in and the sheet closes itself
fun PopupSheetState.showYouTubeSignInSheet(onClosed: () -> Unit = {}): PopupSheetHandle =
    showBrowserSignInSheet(
        title = { stringResource(R.string.yt_login_title) },
        icon = { ProviderSquircle(AccountService.YOUTUBE_MUSIC, size = 38.dp) },
        startUrl = "https://accounts.google.com",
        onClosed = onClosed,
    ) { onUrlChange, close, modifier ->
        val context = LocalContext.current
        YouTubeLoginWebContent(
            onSignedIn = { info ->
                val said = info?.name?.let { context.getString(R.string.yt_login_signed_in_as, it) }
                    ?: context.getString(R.string.yt_login_signed_in_general)
                Toast.makeText(context, said, Toast.LENGTH_SHORT).show()
                close()
            },
            onExit = close,
            onUrlChange = onUrlChange,
            modifier = modifier,
        )
    }

@Composable
private fun BrowserSignInContent(
    title: String,
    icon: @Composable () -> Unit,
    startUrl: String,
    close: () -> Unit,
    page: SignInPage,
) {
    // tall enough for a whole sign-in, short enough to stay a sheet
    val pageHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp
    var url by remember { mutableStateOf(startUrl) }
    Column(Modifier.fillMaxWidth()) {
        BrowserSheetBar(icon = icon, title = title, url = url, onClose = close)
        Spacer(Modifier.height(12.dp))
        page({ url = it }, close, Modifier.fillMaxWidth().height(pageHeight))
    }
}
