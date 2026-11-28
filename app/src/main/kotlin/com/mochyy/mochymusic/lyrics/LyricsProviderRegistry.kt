// lyrics provider registry: zero built-in online providers; populated dynamically by installed .mochypck packs and lyrics modules

package com.mochyy.mochymusic.lyrics

import com.mochyy.mochymusic.constants.PreferredLyricsProvider

object LyricsProviderRegistry {

    @Volatile
    private var moduleProviders: Map<String, ModuleLyricsProvider> = emptyMap()

    @Volatile
    private var packProviders: LinkedHashMap<String, PackLyricsProvider> = linkedMapOf()

    fun setModuleProviders(providers: List<ModuleLyricsProvider>, packEntries: List<PackLyricsProvider> = emptyList()) {
        moduleProviders = providers.associateBy { it.name }
        val sortedPack = packEntries.sortedBy { it.descriptor.defaultOrder }
        val map = LinkedHashMap<String, PackLyricsProvider>(sortedPack.size)
        for (p in sortedPack) map[p.name] = p
        packProviders = map
    }

    val hasOnlineProviders: Boolean get() = moduleProviders.isNotEmpty() || packProviders.isNotEmpty()

    val providerNames: List<String> get() = (moduleProviders.keys + packProviders.keys).distinct()

    fun getProviderByName(name: String): LyricsProvider? = moduleProviders[name] ?: packProviders[name]

    fun isLastResort(name: String): Boolean = packProviders[name]?.descriptor?.isLastResort == true

    fun deserializeProviderOrder(orderString: String): List<String> {
        val all = providerNames
        if (all.isEmpty()) return emptyList()
        if (orderString.isBlank()) return getDefaultProviderOrder()
        val saved = orderString.split(",").map { it.trim() }.filter { it in all }.distinct()
        val newModules = moduleProviders.keys.filter { it !in saved }
        return newModules + saved + getDefaultProviderOrder().filter { it !in saved && it !in newModules }
    }

    fun effectiveProviderOrder(orderString: String, preferred: PreferredLyricsProvider): List<String> {
        val all = providerNames
        if (all.isEmpty()) return emptyList()
        if (orderString.isNotBlank()) return deserializeProviderOrder(orderString)
        val preferredName = getProviderNameForEnum(preferred)
        val defaultOrder = getDefaultProviderOrder()
        return if (preferredName in defaultOrder) {
            listOf(preferredName) + defaultOrder.filter { it != preferredName }
        } else {
            defaultOrder
        }
    }

    fun serializeProviderOrder(providers: List<String>): String =
        providers.filter { it in providerNames }.joinToString(",")

    fun getDefaultProviderOrder(): List<String> =
        (moduleProviders.keys.toList() + packProviders.keys.toList()).distinct()

    fun getProviderNameForEnum(enum: PreferredLyricsProvider): String = when (enum) {
        PreferredLyricsProvider.LRCLIB -> "LrcLib"
        PreferredLyricsProvider.KUGOU -> "Kugou"
        PreferredLyricsProvider.BETTER_LYRICS -> "BetterLyrics"
        PreferredLyricsProvider.SIMPMUSIC -> "SimpMusic"
        PreferredLyricsProvider.YOULYPLUS -> "YouLyPlus"
        PreferredLyricsProvider.PAXSENIX -> "Paxsenix"
    }

    fun getDisplayName(name: String): String =
        packProviders[name]?.displayName
            ?: moduleProviders[name]?.displayName
            ?: name

    fun getProject(name: String): LyricsProject? {
        val desc = packProviders[name]?.descriptor ?: return null
        val projectName = desc.projectName ?: return null
        val projectUrl = desc.projectUrl ?: return null
        return LyricsProject(projectName, projectUrl)
    }

    fun getWebsite(name: String): String? = packProviders[name]?.descriptor?.websiteUrl
}

data class LyricsProject(val name: String, val repoUrl: String)
