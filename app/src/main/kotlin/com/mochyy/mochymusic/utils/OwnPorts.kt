// OwnPorts.kt

package com.mochyy.mochymusic.utils

import java.util.concurrent.ConcurrentHashMap

// the ports mochy's own servers (phone link, casting) listen on, so a module allowed onto this phone can never reach them
object OwnPorts {
    private val ports: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    fun add(port: Int) {
        if (port > 0) ports += port
    }

    fun remove(port: Int) {
        ports -= port
    }

    fun contains(port: Int): Boolean = port in ports
}
