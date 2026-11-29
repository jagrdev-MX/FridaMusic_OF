package com.mochyy.mochymusic.modules.security

import java.util.concurrent.ConcurrentHashMap

// which modules may reach the home network and tailscale; every other module only ever gets the public internet
internal object ModuleNetworkAccess {
    private val allowed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun allows(moduleId: String?): Boolean = moduleId != null && moduleId in allowed

    fun reachOf(moduleId: String?): ModuleUrlGuard.Reach =
        if (allows(moduleId)) ModuleUrlGuard.Reach.LocalNetwork else ModuleUrlGuard.Reach.Public

    /** only the module registry calls this, from the switch on the module's page or when a module is added from a local link */
    fun set(moduleId: String, on: Boolean) {
        if (on) allowed += moduleId else allowed -= moduleId
    }
}
