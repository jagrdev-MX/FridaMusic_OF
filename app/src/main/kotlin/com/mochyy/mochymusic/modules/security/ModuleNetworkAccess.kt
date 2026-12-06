package com.mochyy.mochymusic.modules.security

import java.util.concurrent.ConcurrentHashMap

// which modules may reach the home network and tailscale, or a server on this phone; every other module only ever gets the public internet
internal object ModuleNetworkAccess {
    private val allowed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // modules added from a link to this phone, by the port that link named
    private val phonePorts = ConcurrentHashMap<String, Int>()

    // allow http in security & privacy; off (the default), no module reaches a server on this phone or uses plain http on the home network
    @Volatile var httpAllowed = false

    fun allows(moduleId: String?): Boolean = moduleId != null && moduleId in allowed

    fun reachOf(moduleId: String?): ModuleUrlGuard.Reach {
        val port = moduleId?.let { phonePorts[it] }
        return when {
            port != null -> if (httpAllowed) ModuleUrlGuard.Reach.ThisPhone(port) else ModuleUrlGuard.Reach.Public
            allows(moduleId) -> ModuleUrlGuard.Reach.LocalNetwork
            else -> ModuleUrlGuard.Reach.Public
        }
    }

    /** whether this module lives on a server on this phone, whatever the switch says */
    fun isOnThisPhone(moduleId: String?): Boolean = moduleId != null && phonePorts.containsKey(moduleId)

    /** only the module registry calls this, from the switch on the module's page or when a module is added from a local link */
    fun set(moduleId: String, on: Boolean) {
        if (on) allowed += moduleId else allowed -= moduleId
    }

    /** only the module registry calls this, with the port of the link the module was added from, or null when it goes */
    fun setPhonePort(moduleId: String, port: Int?) {
        if (port != null) phonePorts[moduleId] = port else phonePorts -= moduleId
    }
}
