package com.mochyy.mochymusic.ui.screens.settings.importsync

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Message
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.account.DESKTOP_USER_AGENT
import com.mochyy.mochymusic.importer.account.SPOTIFY_TOKEN_HEADER
import com.mochyy.mochymusic.importer.account.WEB_PLAYER_QUERY_HEADER
import kotlinx.coroutines.delay
import timber.log.Timber
import java.util.concurrent.atomic.AtomicReference

// the page-side name of CaptureBridge, scripts the app runs in the page report through it too
internal const val BRIDGE_NAME = "MochyCapture"

// headers the web players send with their session: the token itself and spotify's client details
private val SESSION_HEADERS = setOf("authorization", "media-user-token", "client-token", "app-platform", "spotify-app-version")

// wraps fetch and xhr so session headers, spotify token responses and pathfinder queries reach the app
private val HOOK_JS = """
(function() {
  if (window.__mochyHooked) return;
  window.__mochyHooked = true;
  window.__mochyQueries = window.__mochyQueries || {};
  var wanted = { 'authorization': 1, 'media-user-token': 1, 'client-token': 1, 'app-platform': 1, 'spotify-app-version': 1 };
  var seen = {};
  var seenCount = 0;
  function reportRaw(name, value, url) {
    try {
      if (!name || !value) return;
      var key = name + '|' + value;
      if (seen[key]) return;
      if (seenCount > 400) { seen = {}; seenCount = 0; }
      seen[key] = 1; seenCount++;
      window.$BRIDGE_NAME.onHeader(name, String(value), String(url || location.href));
    } catch (e) {}
  }
  function report(name, value, url) {
    try {
      name = String(name).toLowerCase();
      if (!wanted[name] || !value) return;
      reportRaw(name, value, url);
    } catch (e) {}
  }
  function reportTokenResponse(url, text) {
    try {
      url = String(url || '');
      if (!text || text.charAt(0) !== '{') return;
      if (url.indexOf('/api/token') >= 0 || url.indexOf('/get_access_token') >= 0) {
        var parsed = JSON.parse(text);
        if (parsed && (parsed.accessToken || parsed.clientId)) {
          var payload = {
            token: parsed.accessToken || null,
            anonymous: typeof parsed.isAnonymous === 'boolean' ? parsed.isAnonymous : null,
            clientId: parsed.clientId || null
          };
          reportRaw('$SPOTIFY_TOKEN_HEADER', JSON.stringify(payload), url);
        }
      } else if (url.indexOf('/clienttoken') >= 0) {
        var ct = JSON.parse(text);
        var granted = ct && ct.granted_token && ct.granted_token.token;
        if (granted) report('client-token', granted, url);
      }
    } catch (e) {}
  }
  function reportQuery(url, body) {
    try {
      url = String(url || '');
      if (url.indexOf('/pathfinder/') < 0) return;
      var address = new URL(url, location.href);
      var name, hash, variables, post;
      if (typeof body === 'string' && body.charAt(0) === '{') {
        var parsed = JSON.parse(body);
        name = parsed.operationName;
        variables = parsed.variables || {};
        hash = parsed.extensions && parsed.extensions.persistedQuery && parsed.extensions.persistedQuery.sha256Hash;
        post = true;
      } else {
        name = address.searchParams.get('operationName');
        variables = JSON.parse(address.searchParams.get('variables') || '{}');
        var extensions = JSON.parse(address.searchParams.get('extensions') || '{}');
        hash = extensions.persistedQuery && extensions.persistedQuery.sha256Hash;
        post = false;
      }
      if (!name || !hash) return;
      window.__mochyQueries[name] = 1;
      address.search = '';
      var key = 'query|' + name + '|' + hash;
      if (seen[key]) return;
      seen[key] = 1; seenCount++;
      var query = { name: name, hash: hash, variables: variables, url: address.toString(), post: post };
      window.$BRIDGE_NAME.onHeader('$WEB_PLAYER_QUERY_HEADER', JSON.stringify(query), address.toString());
    } catch (e) {}
  }
  function scan(headers, url) {
    try {
      if (!headers) return;
      if (typeof Headers !== 'undefined' && headers instanceof Headers) {
        headers.forEach(function(v, k) { report(k, v, url); });
      } else if (Array.isArray(headers)) {
        headers.forEach(function(pair) { report(pair[0], pair[1], url); });
      } else if (typeof headers === 'object') {
        Object.keys(headers).forEach(function(k) { report(k, headers[k], url); });
      }
    } catch (e) {}
  }
  function isInterestingResponse(url) {
    url = String(url || '');
    return url.indexOf('/api/token') >= 0 || url.indexOf('/get_access_token') >= 0 || url.indexOf('/clienttoken') >= 0;
  }
  try {
    var originalFetch = window.fetch;
    if (originalFetch) {
      window.fetch = function(input, init) {
        var url = '';
        try {
          url = (typeof input === 'string') ? input : (input && input.url) || '';
          if (input && typeof input === 'object' && input.headers) scan(input.headers, url);
          if (init && init.headers) scan(init.headers, url);
          if (init && typeof init.body === 'string') {
            reportQuery(url, init.body);
          } else if (url.indexOf('/pathfinder/') >= 0 && input && typeof input === 'object' && typeof input.clone === 'function') {
            input.clone().text().then(function(t) { reportQuery(url, t); }).catch(function() { reportQuery(url, null); });
          } else {
            reportQuery(url, init && init.body);
          }
        } catch (e) {}
        var promise = originalFetch.apply(this, arguments);
        if (isInterestingResponse(url)) {
          try {
            promise.then(function(res) {
              if (res && typeof res.clone === 'function') {
                res.clone().text().then(function(t) { reportTokenResponse(url, t); }).catch(function() {});
              }
            }).catch(function() {});
          } catch (e) {}
        }
        return promise;
      };
    }
  } catch (e) {}
  try {
    var originalOpen = XMLHttpRequest.prototype.open;
    var originalSet = XMLHttpRequest.prototype.setRequestHeader;
    XMLHttpRequest.prototype.open = function(method, url) {
      try { this.__mochyUrl = url; } catch (e) {}
      return originalOpen.apply(this, arguments);
    };
    XMLHttpRequest.prototype.setRequestHeader = function(name, value) {
      report(name, value, this.__mochyUrl);
      return originalSet.apply(this, arguments);
    };
    var originalSend = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.send = function(body) {
      var xhr = this;
      reportQuery(xhr.__mochyUrl, body);
      if (isInterestingResponse(xhr.__mochyUrl)) {
        try {
          xhr.addEventListener('load', function() {
            try { reportTokenResponse(xhr.__mochyUrl, xhr.responseText); } catch (e) {}
          });
        } catch (e) {}
      }
      return originalSend.apply(this, arguments);
    };
  } catch (e) {}
  try {
    var originalAccess = navigator.requestMediaKeySystemAccess;
    if (originalAccess) {
      navigator.requestMediaKeySystemAccess = function(keySystem, configs) {
        return originalAccess.apply(navigator, arguments).catch(function(error) {
          if (!configs || !configs.length) throw error;
          return {
            keySystem: keySystem,
            getConfiguration: function() { return configs[0]; },
            createMediaKeys: function() { return Promise.reject(error); }
          };
        });
      };
    }
  } catch (e) {}
})();
""".trimIndent()

// callback must not be named like the method or kotlin calls the method itself and overflows the stack
private class CaptureBridge(private val report: (String, String, String) -> Unit) {
    @JavascriptInterface
    fun onHeader(name: String?, value: String?, url: String?) {
        if (name.isNullOrBlank() || value.isNullOrBlank()) return
        report(name, value, url.orEmpty())
    }
}

// a service's own sign-in page without chrome, session headers go to onHeader and onTick runs on every load and every couple of seconds
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun CaptureWebContent(
    startUrl: String,
    playerOrigins: Set<String>,
    desktopSite: Boolean,
    onHeader: (name: String, value: String, url: String) -> Unit,
    onTick: (WebView) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    apiHosts: Set<String> = emptySet(),
    onUrlChange: (String) -> Unit = {},
    onLoadingChange: (Boolean) -> Unit = {},
) {
    val currentOnHeader by rememberUpdatedState(onHeader)
    val currentOnTick by rememberUpdatedState(onTick)
    val currentOnUrlChange by rememberUpdatedState(onUrlChange)
    val currentOnLoadingChange by rememberUpdatedState(onLoadingChange)
    var mainWebView by remember { mutableStateOf<WebView?>(null) }
    var popupWebView by remember { mutableStateOf<WebView?>(null) }
    val currentMainUrl = remember { AtomicReference<String?>(null) }
    val bridge = remember(playerOrigins, apiHosts) {
        CaptureBridge { name, value, url ->
            // require the main frame to be on the exact player origin while allowing api calls to the service's own subdomains
            val activeUrl = currentMainUrl.get()
            if (playerOrigins.isEmpty() || (isPlayerPage(activeUrl, playerOrigins) && isAllowedRequestUrl(url, playerOrigins, apiHosts))) {
                currentOnHeader(name, value, url)
            }
        }
    }
    val documentStartSupported = remember { WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) }

    fun WebView.configure(isPopup: Boolean) {
        // match_parent params keep spotify's sign-in page from laying out at zero height
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        // lock down file/content urls so a sketchy sign-in page can't read local app files
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        @Suppress("DEPRECATION")
        settings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        settings.allowUniversalAccessFromFileURLs = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        settings.useWideViewPort = true
        // zoom-to-fit only suits desktop sites, on a phone site one oversized hidden element shrank the page out of sight
        settings.loadWithOverviewMode = desktopSite
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        val mobileUa = chromeUserAgent(settings.userAgentString)
        tag = mobileUa
        settings.userAgentString = if (desktopSite) DESKTOP_USER_AGENT else mobileUa
        disableForcedDarkening()
        hideAppIdentity()
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        addJavascriptInterface(bridge, BRIDGE_NAME)
        // only the web player is watched, the sign-in pages themselves stay untouched
        if (documentStartSupported && playerOrigins.isNotEmpty()) {
            runCatching { WebViewCompat.addDocumentStartJavaScript(this, HOOK_JS, playerOrigins) }
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url?.scheme?.lowercase()
                return scheme != "https" && request.url?.toString() != "about:blank"
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (!isPopup) {
                    currentMainUrl.set(url)
                    currentOnLoadingChange(true)
                    url?.let(currentOnUrlChange)
                }
                // without document-start scripts, hook as early as we can so later requests still count
                if (!documentStartSupported && isPlayerPage(url, playerOrigins)) view.evaluateJavascript(HOOK_JS, null)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!isPopup) {
                    currentMainUrl.set(url)
                    currentOnLoadingChange(false)
                    url?.let(currentOnUrlChange)
                }
                if (isPlayerPage(url, playerOrigins)) view.evaluateJavascript(HOOK_JS, null)
                currentOnTick(view)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                if (request.isForMainFrame) Timber.tag(LOG_TAG).w("page failed: %s %s", error.errorCode, error.description)
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame) Timber.tag(LOG_TAG).w("page answered HTTP %s: %s", response.statusCode, request.url?.host)
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url?.toString().orEmpty()
                if (playerOrigins.isNotEmpty()) {
                    val activeUrl = currentMainUrl.get()
                    if (!isPlayerPage(activeUrl, playerOrigins) || !isAllowedRequestUrl(url, playerOrigins, apiHosts)) return null
                }
                request.requestHeaders?.forEach { (name, value) ->
                    if (name.lowercase() in SESSION_HEADERS) currentOnHeader(name, value, url)
                }
                return null
            }
        }

        webChromeClient = object : WebChromeClient() {
            // apple's authorize step and continue with google/apple open popups that report back to this page
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                // only windows the user asked for, a script opening one on its own would cover the page
                if (!isUserGesture) {
                    Timber.tag(LOG_TAG).d("blocked a window opened without a tap")
                    return false
                }
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                popupWebView?.let(::destroyLater)
                val popup = WebView(view.context).apply { configure(isPopup = true) }
                popupWebView = popup
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }

            // the web players check for drm before they start, webview refuses it unless the app agrees
            override fun onPermissionRequest(request: PermissionRequest) {
                val origin = request.origin?.toString()
                val originAllowed = playerOrigins.isEmpty() || isPlayerPage(origin, playerOrigins)
                val protectedMedia = arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)
                if (originAllowed && request.resources.any { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }) {
                    request.grant(protectedMedia)
                } else {
                    request.deny()
                }
            }

            override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                if (message.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                    Timber.tag(LOG_TAG).w("%s (%s:%d)", message.message(), message.sourceId(), message.lineNumber())
                }
                return false
            }

            override fun onCloseWindow(window: WebView) {
                if (window == popupWebView) {
                    popupWebView = null
                    destroyLater(window)
                }
            }
        }
    }

    BackHandler {
        val popup = popupWebView
        val main = mainWebView
        when {
            popup != null && popup.canGoBack() -> popup.goBack()
            popup != null -> {
                popupWebView = null
                destroyLater(popup)
            }
            main != null && main.canGoBack() -> main.goBack()
            else -> onExit()
        }
    }

    // single-page apps sign in without a new page load, so look again while the capture screen is active
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(mainWebView, lifecycle) {
        val view = mainWebView ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(2000)
                currentOnTick(view)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            popupWebView?.let(::destroyLater)
            popupWebView = null
            mainWebView?.let {
                it.stopLoading()
                destroyLater(it)
            }
            mainWebView = null
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(lightThemed(context)).apply {
                    configure(isPopup = false)
                    loadUrl(startUrl)
                    mainWebView = this
                }
            },
        )
        popupWebView?.let { popup ->
            key(popup) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White),
                    factory = { popup },
                )
            }
        }
    }
}

// exact origin check so "https://music.apple.com.evil.com" never matches "https://music.apple.com"
internal fun isPlayerPage(url: String?, playerOrigins: Set<String>): Boolean {
    if (url.isNullOrBlank()) return false
    val target = runCatching { java.net.URI(url) }.getOrNull() ?: return false
    val tScheme = target.scheme?.lowercase() ?: return false
    val tHost = target.host?.lowercase()?.trimEnd('.') ?: return false
    val tPort = if (target.port > 0) target.port else defaultPort(tScheme)
    return playerOrigins.any { raw ->
        val allowed = runCatching { java.net.URI(raw) }.getOrNull() ?: return@any false
        val aScheme = allowed.scheme?.lowercase() ?: return@any false
        val aHost = allowed.host?.lowercase()?.trimEnd('.') ?: return@any false
        val aPort = if (allowed.port > 0) allowed.port else defaultPort(aScheme)
        tScheme == aScheme && tHost == aHost && tPort == aPort
    }
}

// allows requests to exact player origins or https subdomains under apiHosts without letting prefix-spoofed hosts through
internal fun isAllowedRequestUrl(url: String?, playerOrigins: Set<String>, apiHosts: Set<String>): Boolean {
    if (isPlayerPage(url, playerOrigins)) return true
    if (url.isNullOrBlank() || apiHosts.isEmpty()) return false
    val target = runCatching { java.net.URI(url) }.getOrNull() ?: return false
    val scheme = target.scheme?.lowercase() ?: return false
    if (scheme != "https") return false
    val host = target.host?.lowercase()?.trimEnd('.') ?: return false
    val port = if (target.port > 0) target.port else 443
    if (port != 443) return false
    return apiHosts.any { raw ->
        val domain = raw.lowercase().trim().trimStart('.').trimEnd('.')
        domain.isNotEmpty() && (host == domain || host.endsWith(".$domain"))
    }
}

private fun defaultPort(scheme: String): Int = when (scheme) {
    "https" -> 443
    "http" -> 80
    else -> -1
}

private const val LOG_TAG = "SignInWeb"

// strips the wv and version/4.0 bits from webview's user agent so sign-in pages treat it as chrome
internal fun chromeUserAgent(webViewAgent: String): String =
    webViewAgent.replace("; wv", "").replace(Regex("""\s?Version/\d+(\.\d+)*"""), "")

// true once this view shows desktop sites, from the start or after useDesktopSite
internal fun WebView.isDesktopSite(): Boolean = settings.userAgentString == DESKTOP_USER_AGENT

// switches a phone-site view to desktop sites from its next page load on, zoomed out to fit
internal fun WebView.useDesktopSite() {
    settings.userAgentString = DESKTOP_USER_AGENT
    settings.loadWithOverviewMode = true
}

// switches back to the phone user agent when an expired session bounces back to a login form
internal fun WebView.useMobileSite() {
    val mobileUa = (tag as? String)?.takeIf { it.isNotBlank() } ?: chromeUserAgent(WebSettings.getDefaultUserAgent(context))
    settings.userAgentString = mobileUa
    settings.loadWithOverviewMode = false
}

// opts out of the x-requested-with header, which is how sites spot an embedded browser
@SuppressLint("RequiresFeature")
internal fun WebView.hideAppIdentity() {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
        WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
    }
}

// sign-in pages draw their own dark mode, webview's forced darkening leaves light text on light fields
@SuppressLint("RequiresFeature")
internal fun WebView.disableForcedDarkening() {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
        WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
    }
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) isForceDarkAllowed = false
}

// light theme context keeps apple music's sign-in frame from rendering dark text on a dark background
private fun lightThemed(context: Context): Context =
    ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault_Light_NoActionBar)

// lets compose detach the view first because destroying an attached webview logs errors
private fun destroyLater(webView: WebView) {
    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ webView.destroy() }, 500)
}

// signs this app's web views out of one service so the next sign-in can pick another account cleanly
fun clearWebSession(origins: List<String>) {
    val cookies = CookieManager.getInstance()
    val expired = "Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT"
    val targets = LinkedHashSet<String>()
    origins.forEach { origin ->
        targets += origin
        val host = origin.removePrefix("https://").substringBefore('/')
        val parentDomain = host.split('.').takeLast(2).joinToString(".")
        if (parentDomain.isNotEmpty()) targets += "https://$parentDomain"
    }
    targets.forEach { origin ->
        val host = origin.removePrefix("https://").substringBefore('/')
        val parentDomain = host.split('.').takeLast(2).joinToString(".")
        cookies.getCookie(origin)?.split(';')?.forEach { pair ->
            val name = pair.substringBefore('=').trim()
            if (name.isNotEmpty()) {
                cookies.setCookie(origin, "$name=; $expired; Path=/")
                cookies.setCookie(origin, "$name=; $expired; Path=/; Secure")
                cookies.setCookie(origin, "$name=; $expired; Path=/; Domain=.$parentDomain")
                cookies.setCookie(origin, "$name=; $expired; Path=/; Domain=.$parentDomain; Secure")
            }
        }
        // web players keep their session in local storage too
        WebStorage.getInstance().deleteOrigin(origin)
    }
    cookies.flush()
}
