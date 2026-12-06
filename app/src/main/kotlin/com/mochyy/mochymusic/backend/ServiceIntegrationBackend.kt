// host gateway for separate .mochypck and built-in ServiceIntegrationModule instances (Spotify, Apple Music, etc.)

package com.mochyy.mochymusic.backend

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationShelf
import com.mochyy.mochymusic.module.IntegrationTopStats
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ResolvedLinkResult
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/** tracks loaded ServiceIntegrationModule instances and routes search, recommendations, link matching & memory trimming */
object ServiceIntegrationBackend {

    private val byId = ConcurrentHashMap<String, ServiceIntegrationModule>()

    private val _modules = MutableStateFlow<List<ServiceIntegrationModule>>(emptyList())
    val modules: StateFlow<List<ServiceIntegrationModule>> = _modules.asStateFlow()

    /** monotonically incremented whenever packs load or a service signs in/out, so Home & Search react live */
    private val _stateVersion = MutableStateFlow(0)
    val stateVersion: StateFlow<Int> = _stateVersion.asStateFlow()

    fun setModules(list: List<ServiceIntegrationModule>) {
        byId.clear()
        list.forEach { byId[it.serviceId] = it }
        _modules.value = list
        _stateVersion.value++
    }

    fun notifyAccountChanged() {
        _stateVersion.value++
    }

    fun module(serviceId: String): ServiceIntegrationModule? = byId[serviceId]

    fun all(): List<ServiceIntegrationModule> = _modules.value

    fun isInstalled(serviceId: String): Boolean = byId.containsKey(serviceId)

    fun isSignedIn(serviceId: String): Boolean =
        byId[serviceId]?.accountState() is AccountState.SignedIn

    suspend fun resolveLink(serviceId: String, url: String): ResolvedLinkResult? {
        val module = byId[serviceId] ?: return null
        return runCatching { module.resolveLink(url) }.getOrNull()
    }

    suspend fun search(serviceId: String, query: String, limit: Int = 20): IntegrationSearchResult {
        val module = byId[serviceId] ?: return IntegrationSearchResult()
        return runCatching { module.search(query, limit) }.getOrDefault(IntegrationSearchResult())
    }

    suspend fun personalizedShelves(serviceId: String): List<IntegrationShelf> {
        val module = byId[serviceId] ?: return emptyList()
        return runCatching { module.personalizedShelves() }.getOrDefault(emptyList())
    }

    suspend fun recommendations(
        serviceId: String,
        seedTracks: List<String> = emptyList(),
        seedArtists: List<String> = emptyList(),
        limit: Int = 25,
    ): List<IntegrationTrack> {
        val module = byId[serviceId] ?: return emptyList()
        return runCatching { module.recommendations(seedTracks, seedArtists, limit) }.getOrDefault(emptyList())
    }

    suspend fun topStats(serviceId: String, timeRange: String = "short_term", limit: Int = 25): IntegrationTopStats {
        val module = byId[serviceId] ?: return IntegrationTopStats(timeRange)
        return runCatching { module.topStats(timeRange, limit) }.getOrDefault(IntegrationTopStats(timeRange))
    }

    suspend fun matchTrackLink(
        serviceId: String,
        title: String,
        artists: List<String>,
        album: String? = null,
        durationMs: Long? = null,
        isrc: String? = null,
    ): String? {
        val module = byId[serviceId] ?: return null
        return runCatching { module.matchTrackLink(title, artists, album, durationMs, isrc) }.getOrNull()
    }

    fun trimMemory() {
        _modules.value.forEach { runCatching { it.trimMemory() } }
        ServiceLinkResolver.trimMemory()
    }
}
