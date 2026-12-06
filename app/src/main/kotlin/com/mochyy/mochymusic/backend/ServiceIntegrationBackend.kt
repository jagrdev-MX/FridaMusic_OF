// host gateway for built-in and external ServiceIntegrationModule instances (Apple Music, Spotify, etc.)

package com.mochyy.mochymusic.backend

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.ResolvedLinkResult
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/** tracks loaded ServiceIntegrationModule instances and routes link resolution / memory trimming to them */
object ServiceIntegrationBackend {

    private val byId = ConcurrentHashMap<String, ServiceIntegrationModule>()

    private val _modules = MutableStateFlow<List<ServiceIntegrationModule>>(emptyList())
    val modules: StateFlow<List<ServiceIntegrationModule>> = _modules.asStateFlow()

    fun setModules(list: List<ServiceIntegrationModule>) {
        byId.clear()
        list.forEach { byId[it.serviceId] = it }
        _modules.value = list
    }

    fun module(serviceId: String): ServiceIntegrationModule? = byId[serviceId]

    fun all(): List<ServiceIntegrationModule> = _modules.value

    fun isSignedIn(serviceId: String): Boolean =
        byId[serviceId]?.accountState() is AccountState.SignedIn

    /** asks registered service integration modules whether any of them can resolve [url] */
    suspend fun resolveLink(serviceId: String, url: String): ResolvedLinkResult? {
        val module = byId[serviceId] ?: return null
        return runCatching { module.resolveLink(url) }.getOrNull()
    }

    fun trimMemory() {
        _modules.value.forEach { runCatching { it.trimMemory() } }
    }
}
