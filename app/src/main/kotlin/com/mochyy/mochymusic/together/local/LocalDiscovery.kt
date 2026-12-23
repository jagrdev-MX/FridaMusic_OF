// finding a room on the same wi-fi by its code: the host phone announces it over nsd, a guest looks for that name

package com.mochyy.mochymusic.together.local

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.net.InetAddress

class LocalDiscovery(context: Context) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    private val networks = context.getSystemService(ConnectivityManager::class.java)

    private fun multicastLock(): WifiManager.MulticastLock? {
        if (Build.VERSION.SDK_INT >= 33) return null
        return runCatching { wifi?.createMulticastLock("fridamusic-together")?.also { it.acquire() } }.getOrNull()
    }

    /** Announces the room; call the returned function to stop. */
    fun advertise(code: String, port: Int, address: InetAddress, onFailure: () -> Unit = {}): () -> Unit {
        val lock = multicastLock()
        val info = NsdServiceInfo().apply {
            serviceName = "$NamePrefix$code"
            serviceType = ServiceType
            setPort(port)
            setAttribute("code", code)
            if (Build.VERSION.SDK_INT >= 33) {
                val manager = networks
                network = manager?.allNetworks?.firstOrNull { candidate ->
                    manager.getLinkProperties(candidate)?.linkAddresses?.any { it.address == address } == true
                }
            }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                onFailure()
                runCatching { lock?.release() }
            }
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        if (nsd == null || runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }.isFailure) {
            runCatching { lock?.release() }
            throw IllegalStateException("Local service discovery unavailable")
        }
        return { runCatching { nsd.unregisterService(listener) }; runCatching { if (lock?.isHeld == true) lock.release() } }
    }

    /** The host phone's address and port for [code], or null when no phone on this wi-fi has it within a few seconds. */
    @Suppress("DEPRECATION")
    suspend fun find(code: String, timeoutMs: Long = 6_000): Pair<String, Int>? {
        val manager = nsd ?: return null
        val lock = multicastLock()
        return try { withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { continuation ->
                var resolving = false
                lateinit var discovery: NsdManager.DiscoveryListener
                discovery = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(serviceType: String) = Unit
                    override fun onDiscoveryStopped(serviceType: String) = Unit
                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                    override fun onServiceLost(info: NsdServiceInfo) = Unit
                    override fun onServiceFound(info: NsdServiceInfo) {
                        if (resolving || info.serviceName != "$NamePrefix$code") return
                        if (Build.VERSION.SDK_INT >= 33 && info.network != null &&
                            networks?.getNetworkCapabilities(info.network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return
                        resolving = true
                        manager.resolveService(info, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                                resolving = false
                            }

                            override fun onServiceResolved(info: NsdServiceInfo) {
                                val host = info.host?.hostAddress ?: return
                                runCatching { manager.stopServiceDiscovery(discovery) }
                                if (continuation.isActive) continuation.resume(host to info.port)
                            }
                        })
                    }
                }
                runCatching { manager.discoverServices(ServiceType, NsdManager.PROTOCOL_DNS_SD, discovery) }
                continuation.invokeOnCancellation { runCatching { manager.stopServiceDiscovery(discovery) } }
            }
        } } finally { runCatching { if (lock?.isHeld == true) lock.release() } }
    }

    private companion object {
        const val ServiceType = "_fridal2g._tcp"
        const val NamePrefix = "FridaMusic room "
    }
}
