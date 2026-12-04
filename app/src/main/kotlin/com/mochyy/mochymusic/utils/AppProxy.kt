// the proxy from settings for everything that talks to youtube, read on each request so a change needs no restart

package com.mochyy.mochymusic.utils

import androidx.datastore.preferences.core.Preferences
import com.mochyy.mochymusic.constants.ProxyEnabledKey
import com.mochyy.mochymusic.constants.ProxyPasswordKey
import com.mochyy.mochymusic.constants.ProxyTypeKey
import com.mochyy.mochymusic.constants.ProxyUrlKey
import com.mochyy.mochymusic.constants.ProxyUsernameKey
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.extensions.toEnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Credentials
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.Authenticator
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit

data class ProxyConfig(
    val type: Proxy.Type,
    val address: InetSocketAddress,
    val username: String,
    val password: String,
) {
    val hasLogin: Boolean get() = username.isNotEmpty() || password.isNotEmpty()
}

object AppProxy {
    @Volatile
    var current: ProxyConfig? = null
        private set

    // one pool and dispatcher for every client in the app, so dozens of helpers don't each spin up their own thread pools
    internal val connectionPool = ConnectionPool()
    internal val dispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 10
    }

    // shared base client so callers can use newBuilder() instead of allocating fresh pools and executors
    val sharedClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(connectionPool)
            .followSslRedirects(false)
            .followAppProxy()
            .build()
    }

    // with no proxy of ours the phone's own proxy setting still counts, as it did before
    internal val selector = object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> =
            CatalogBackend.proxy?.let { listOf(it) }
                ?: ProxySelector.getDefault()?.select(uri)
                ?: listOf(Proxy.NO_PROXY)

        override fun connectFailed(uri: URI?, address: SocketAddress?, error: IOException?) = Unit
    }

    /** what the settings say, with or without the switch on, null while the address isn't host:port */
    fun configFrom(settings: Preferences, requireEnabled: Boolean = true): ProxyConfig? {
        if (requireEnabled && settings[ProxyEnabledKey] != true) return null
        val address = parseAddress(settings[ProxyUrlKey].orEmpty()) ?: return null
        return ProxyConfig(
            type = settings[ProxyTypeKey].toEnum(defaultValue = Proxy.Type.HTTP),
            address = address,
            username = settings[ProxyUsernameKey].orEmpty(),
            password = settings[ProxyPasswordKey].orEmpty(),
        )
    }

    /** sends youtube through config, or straight out when it's null, false when nothing changed */
    fun apply(config: ProxyConfig?): Boolean {
        if (config == current) return false
        CatalogBackend.proxyAuth = config?.takeIf { it.type == Proxy.Type.HTTP && it.hasLogin }
            ?.let { Credentials.basic(it.username, it.password) }
        useSocksLogin(config)
        CatalogBackend.proxy = config?.let { Proxy(it.type, it.address) }
        current = config
        connectionPool.evictAll()
        return true
    }

    /** reads "1.2.3.4:8080", "proxy.example.com:1080" or "[2001:db8::1]:3128", skipping a pasted scheme or login in front */
    fun parseAddress(text: String): InetSocketAddress? {
        val hostPort = text.trim().substringAfter("://").substringAfterLast('@').trimEnd('/')
        val port = hostPort.substringAfterLast(':', "").toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val host = if (hostPort.startsWith("[")) {
            hostPort.substringAfter('[').substringBefore(']')
        } else {
            hostPort.substringBeforeLast(':')
        }
        if (host.isBlank()) return null
        // unresolved: the proxy's name is looked up when connecting, never here on the main thread
        return InetSocketAddress.createUnresolved(host, port)
    }

    /** the address as people write it, an ipv6 host in brackets so its port stays readable */
    fun addressLabel(address: InetSocketAddress): String =
        if (':' in address.hostString) "[${address.hostString}]:${address.port}" else "${address.hostString}:${address.port}"

    /** asks youtube for an empty page through config, how many ms it took or why it failed */
    suspend fun check(config: ProxyConfig): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            useSocksLogin(config)
            val client = sharedClient.newBuilder()
                .proxy(Proxy(config.type, config.address))
                .proxyAuthenticator { _, response ->
                    if (config.type != Proxy.Type.HTTP || !config.hasLogin || response.request.header(ProxyAuthHeader) != null) {
                        null
                    } else {
                        response.request.newBuilder().header(ProxyAuthHeader, Credentials.basic(config.username, config.password)).build()
                    }
                }
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
            val started = System.nanoTime()
            client.newCall(Request.Builder().url("https://connectivitycheck.gstatic.com/generate_204").build()).execute().use { response ->
                if (!response.isSuccessful) throw ProxyRefusedException(response.code)
            }
            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        }
    }

    // socks has no header for a login so java asks this one global authenticator instead, strictly scoped to proxy challenges matching the configured socks host and port so credentials never leak to http 401 servers
    private fun useSocksLogin(config: ProxyConfig?) {
        val login = config?.takeIf { it.type == Proxy.Type.SOCKS && it.hasLogin }
        Authenticator.setDefault(
            login?.let { cfg ->
                val expectedHost = cfg.address.hostString
                val expectedPort = cfg.address.port
                object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication? {
                        if (requestorType != RequestorType.PROXY) return null
                        if (requestingPort != expectedPort) return null
                        val hostMatches = requestingHost?.equals(expectedHost, ignoreCase = true) == true ||
                            requestingSite?.hostAddress?.equals(expectedHost, ignoreCase = true) == true
                        if (!hostMatches) return null
                        return PasswordAuthentication(cfg.username, cfg.password.toCharArray())
                    }
                }
            },
        )
    }
}

private const val ProxyAuthHeader = "Proxy-Authorization"

// the proxy or youtube answered the check with an error code, 407 means the proxy wants a sign-in
class ProxyRefusedException(val code: Int) : IOException("HTTP $code")

/** sends this client through the proxy from settings, read on every request */
fun OkHttpClient.Builder.followAppProxy(): OkHttpClient.Builder =
    proxySelector(AppProxy.selector)
        .proxyAuthenticator { _, response ->
            val auth = CatalogBackend.proxyAuth
            // already sent once and still refused, asking again would only loop
            if (auth == null || response.request.header(ProxyAuthHeader) != null) {
                null
            } else {
                response.request.newBuilder().header(ProxyAuthHeader, auth).build()
            }
        }
        .dispatcher(AppProxy.dispatcher)
        .connectionPool(AppProxy.connectionPool)
