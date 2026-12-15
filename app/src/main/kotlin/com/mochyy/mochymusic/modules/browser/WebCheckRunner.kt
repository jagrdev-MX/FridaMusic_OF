// Monochrome's official check in a WebView, visible when interaction is needed.

package com.mochyy.mochymusic.modules.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.mochyy.mochymusic.core.MonochromeAccess
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mochyy.mochymusic.module.WebCheck
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.io.ByteArrayInputStream

object WebCheckRunner {
    // Bounded time for a person to complete the challenge while the app is visible.
    private const val TimeoutMs = 90_000L
    // with no screen to show the card on, a check that hasn't passed by itself by now won't
    private const val PollMs = 400L
    // the page is empty while the check runs quietly, anything taller is the check showing itself for a tap
    private const val ShownHeightPx = 8

    // the size of cloudflare's check box, so the page lays out the same with or without a screen showing it
    const val CardWidthDp = 300
    const val CardHeightDp = 65

    /** the check running now; the card shows its view while [needsTap] */
    class Running(val check: WebCheck, val view: WebView) {
        var needsTap by mutableStateOf(false)
            internal set
    }

    private val current = MutableStateFlow<Running?>(null)
    val running: StateFlow<Running?> = current.asStateFlow()

    // how many screens can show the card right now, set by the card's host while its activity is started
    @Volatile
    private var screens = 0

    private val main = Handler(Looper.getMainLooper())
    private val oneAtATime = Any()
    @Volatile private var activeToken: CompletableFuture<String?>? = null

    fun screenShowing(showing: Boolean) {
        screens = (screens + if (showing) 1 else -1).coerceAtLeast(0)
        if (screens == 0) cancel()
    }

    fun cancel() {
        activeToken?.complete(null)
        main.post(::finish)
    }

    /** blocks until [check] gives its token, fails or runs out of time; never on the main thread, which the webview runs on */
    fun run(context: Context, check: WebCheck): String? {
        if (Looper.myLooper() == Looper.getMainLooper() || screens == 0 ||
            check.url != "https://monochrome.st/challenge" || check.tokenField != "cf-turnstile-response") return null
        synchronized(oneAtATime) {
            val token = CompletableFuture<String?>()
            activeToken = token
            main.post { start(context.applicationContext, check, token) }
            val result = runCatching { token.get(TimeoutMs, TimeUnit.MILLISECONDS) }.getOrNull()
            main.post(::finish)
            activeToken = null
            Timber.tag(Tag).i("%s check %s", check.site, if (result != null) "passed" else "didn't pass")
            return result
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun start(context: Context, check: WebCheck, token: CompletableFuture<String?>) {
        if (token.isDone || screens == 0) { token.complete(null); return }
        val view = runCatching { WebView(context) }.getOrNull()
        if (view == null) {
            token.complete(null)
            return
        }
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.userAgentString = "${view.settings.userAgentString} ${MonochromeAccess.userAgent}"
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.setBackgroundColor(Color.TRANSPARENT)
        // cloudflare's box is a frame from its own site, which keeps its cookie like it would in a browser
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        // a link on the check (cloudflare's privacy page) stays out of this little view
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.isForMainFrame || !officialResource(request.url.toString())

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (officialResource(request.url.toString())) null
                else WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
        }
        // Keep the official challenge at its normal interaction size.
        val density = context.resources.displayMetrics.density
        val width = (CardWidthDp * density).toInt()
        val height = (CardHeightDp * density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)

        val running = Running(check, view)
        current.value = running
        view.loadUrl(check.url)
        poll(running, token, SystemClock.elapsedRealtime())
    }

    private fun poll(running: Running, token: CompletableFuture<String?>, startedAt: Long) {
        if (token.isDone || current.value !== running) return
        if (screens == 0 || (running.view.url != null && running.view.url != running.check.url)) {
            token.complete(null)
            return
        }
        if (running.view.url == null) {
            main.postDelayed({ poll(running, token, startedAt) }, PollMs)
            return
        }
        running.view.evaluateJavascript(readScript(running.check.tokenField)) { result ->
            val reading = runCatching { JSONArray(result) }.getOrNull()
            val found = reading?.optString(0).orEmpty()
            if (found.isNotEmpty()) {
                token.complete(found)
                return@evaluateJavascript
            }
            running.needsTap = (reading?.optInt(1) ?: 0) > ShownHeightPx
            val waited = SystemClock.elapsedRealtime() - startedAt
            if (screens == 0 || waited > TimeoutMs) {
                token.complete(null)
                return@evaluateJavascript
            }
            main.postDelayed({ poll(running, token, startedAt) }, PollMs)
        }
    }

    // the token field's value and how tall the page is, as [token, height]
    private fun readScript(field: String): String {
        val name = JSONObject.quote(field)
        return "(function(){var f=document.getElementsByName($name)[0];return [f?f.value:'',document.body?document.body.scrollHeight:0];})()"
    }

    // the card lets go of the view first, then it's destroyed, a webview kept around costs tens of megabytes
    private fun finish() {
        val running = current.value ?: return
        current.value = null
        main.postDelayed({
            (running.view.parent as? ViewGroup)?.removeView(running.view)
            running.view.destroy()
        }, 300)
    }

    private fun officialResource(url: String): Boolean {
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme == "https" && (host == "monochrome.st" || host.endsWith(".monochrome.st") ||
            host == "challenges.cloudflare.com")
    }

    private const val Tag = "WebCheck"
}
