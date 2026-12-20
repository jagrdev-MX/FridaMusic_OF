package com.mochyy.mochymusic.ui.screens.settings.importsync

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AccountChannelHandleKey
import com.mochyy.mochymusic.constants.AccountEmailKey
import com.mochyy.mochymusic.constants.AccountNameKey
import com.mochyy.mochymusic.constants.AuthUserKey
import com.mochyy.mochymusic.constants.DataSyncIdKey
import com.mochyy.mochymusic.constants.InnerTubeCookieKey
import com.mochyy.mochymusic.constants.PageIdKey
import com.mochyy.mochymusic.constants.VisitorDataKey
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.AccountInfo
import com.mochyy.mochymusic.module.catalog.extractBrandPageId
import com.mochyy.mochymusic.module.catalog.normalizeDataSyncId
import com.mochyy.mochymusic.module.catalog.parseCookieString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber

private const val LOGIN_URL = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"

private val YOUTUBE_SESSION_ORIGINS = listOf(
    "https://music.youtube.com",
    "https://www.youtube.com",
    "https://youtube.com",
    "https://accounts.google.com",
    "https://google.com",
)

internal fun isYouTubeMusicOrigin(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.lowercase() ?: return false
    val port = if (uri.port > 0) uri.port else 443
    return scheme == "https" && host == "music.youtube.com" && port == 443
}

/** reads the session ids youtube music keeps in its page config */
private const val READ_CONFIG_JS = """
(function() {
  try {
    var get = function(k) {
      if (window.ytcfg && ytcfg.get) { var v = ytcfg.get(k); if (v !== undefined && v !== null) return String(v); }
      if (window.yt && yt.config_ && yt.config_[k] !== undefined && yt.config_[k] !== null) return String(yt.config_[k]);
      return null;
    };
    return { visitorData: get('VISITOR_DATA'), dataSyncId: get('DATASYNC_ID'),
      delegatedSessionId: get('DELEGATED_SESSION_ID'), sessionIndex: get('SESSION_INDEX') };
  } catch (e) { return null; }
})();
"""

/** google sign-in in a webview without chrome, once signed in on music.youtube.com it saves the session where the app reads it */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeLoginWebContent(
    onSignedIn: (AccountInfo?) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    onUrlChange: (String) -> Unit = {},
    onLoadingChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnSignedIn by rememberUpdatedState(onSignedIn)
    val currentOnUrlChange by rememberUpdatedState(onUrlChange)
    val currentOnLoadingChange by rememberUpdatedState(onLoadingChange)
    var webView by remember { mutableStateOf<WebView?>(null) }
    var saving by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }

    fun finishLogin(
        view: WebView,
        url: String,
    ) {
        if (saving || finished) return
        val cookie = CookieManager.getInstance().getCookie(url) ?: return
        if ("SAPISID" !in runCatching { parseCookieString(cookie) }.getOrDefault(emptyMap())) return
        saving = true
        view.evaluateJavascript(READ_CONFIG_JS) { raw ->
            val config = runCatching { JSONObject(raw) }.getOrNull()
            val visitorData = config?.optString("visitorData")?.takeIf { it.isNotBlank() && it != "null" }
            val dataSyncId = config?.optString("dataSyncId")?.trim()?.takeIf { it.isNotBlank() && it != "null" }
            val delegatedId = config?.optString("delegatedSessionId")?.trim()?.takeIf { it.isNotBlank() && it != "null" }
            val authUser = config?.optString("sessionIndex")?.trim()?.takeIf { it.isNotBlank() && it.all(Char::isDigit) }
            val pageId = extractBrandPageId(delegatedId, dataSyncId)
            scope.launch(Dispatchers.IO) {
                try {
                    // account details need the new session, the app would set these from prefs anyway
                    CatalogBackend.cookie = cookie
                    visitorData?.let { CatalogBackend.visitorData = it }
                    CatalogBackend.pageId = pageId
                    CatalogBackend.authUser = authUser
                    CatalogBackend.dataSyncId = pageId ?: normalizeDataSyncId(dataSyncId)
                    val info = CatalogBackend.accountInfo().getOrNull()
                    context.dataStore.edit { settings ->
                        settings[InnerTubeCookieKey] = cookie
                        visitorData?.let { settings[VisitorDataKey] = it }
                        if (dataSyncId != null) settings[DataSyncIdKey] = dataSyncId else settings.remove(DataSyncIdKey)
                        if (authUser != null) settings[AuthUserKey] = authUser else settings.remove(AuthUserKey)
                        if (pageId != null) settings[PageIdKey] = pageId else settings.remove(PageIdKey)
                        settings[AccountNameKey] = info?.name.orEmpty()
                        settings[AccountEmailKey] = info?.email.orEmpty()
                        settings[AccountChannelHandleKey] = info?.channelHandle.orEmpty()
                    }
                    withContext(Dispatchers.Main) {
                        // Session cookies are now encrypted in DataStore; purge live Google cookies from global WebView storage
                        clearWebSession(YOUTUBE_SESSION_ORIGINS)
                        finished = true
                        currentOnSignedIn(info)
                    }
                } catch (e: Exception) {
                    Timber.e(e, "Saving YouTube login failed")
                    withContext(Dispatchers.Main) {
                        saving = false
                        Toast.makeText(context, context.getString(R.string.yt_login_failed), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    BackHandler {
        val view = webView
        if (view != null && view.canGoBack() && !saving) view.goBack() else onExit()
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.apply {
                stopLoading()
                destroy()
            }
            webView = null
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    // see CaptureWebContent: wrap_content makes chromium lay pages out at zero height
                    layoutParams =
                        android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    @Suppress("DEPRECATION")
                    settings.allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    settings.allowUniversalAccessFromFileURLs = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    // google refuses sign-in from pages that announce themselves as an embedded webview
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    disableForcedDarkening()
                    hideAppIdentity()
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient =
                        object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest,
                            ): Boolean {
                                val scheme = request.url?.scheme?.lowercase()
                                return scheme != "https" && request.url?.toString() != "about:blank"
                            }

                            override fun onPageStarted(
                                view: WebView,
                                url: String?,
                                favicon: Bitmap?,
                            ) {
                                currentOnLoadingChange(true)
                                url?.let(currentOnUrlChange)
                            }

                            override fun onPageFinished(
                                view: WebView,
                                url: String?,
                            ) {
                                currentOnLoadingChange(false)
                                url?.let(currentOnUrlChange)
                                if (url != null && isYouTubeMusicOrigin(url)) finishLogin(view, url)
                            }
                        }
                    loadUrl(LOGIN_URL)
                    webView = this
                }
            },
        )
        if (saving) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.6f)),
            ) {
                CircularProgressIndicator()
            }
        }
    }
}
