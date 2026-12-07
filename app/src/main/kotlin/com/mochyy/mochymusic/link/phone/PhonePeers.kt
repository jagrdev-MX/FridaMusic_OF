// PhonePeers.kt

package com.mochyy.mochymusic.link.phone

import android.content.Context
import com.mochyy.mochymusic.link.DeviceKind
import com.mochyy.mochymusic.link.LinkAuth
import com.mochyy.mochymusic.link.LinkCredentials
import com.mochyy.mochymusic.link.LinkIdentity
import com.mochyy.mochymusic.link.LinkSkews
import com.mochyy.mochymusic.link.LinkWire
import com.mochyy.mochymusic.link.discoverPeers
import com.mochyy.mochymusic.utils.LanHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

// while mochy is on screen, a phone says hello to the other phones and tablets it's paired with, so each knows the other is there to steer
internal class PhonePeers(
    private val context: Context,
    private val host: PhoneLinkHost,
    private val scope: CoroutineScope,
) {
    private var loop: Job? = null

    // looking a peer up on the wi-fi keeps the radio busy for seconds, so a missing one is looked for now and then
    private val lookedAt = ConcurrentHashMap<String, Long>()

    // turned away by a device too old to say why, how many times in a row and since when
    private val strikes = ConcurrentHashMap<String, Pair<Int, Long>>()

    @Synchronized
    fun start() {
        if (loop?.isActive == true) return
        loop = scope.launch(Dispatchers.IO) {
            while (isActive) {
                checkAll()
                delay(HeartbeatMs)
            }
        }
    }

    @Synchronized
    fun stop() {
        loop?.cancel()
        loop = null
    }

    fun poke() {
        scope.launch(Dispatchers.IO) { checkAll() }
    }

    private suspend fun checkAll() {
        val myPort = host.port.takeIf { it > 0 } ?: return
        host.devices.value.filter { !it.kind.isTv }.forEach { peer -> reach(peer, myPort) }
    }

    private suspend fun reach(peer: PairedDevice, myPort: Int) {
        val address = peer.host
        if (address != null && hello(peer, address, peer.port, myPort)) return
        val now = System.currentTimeMillis()
        if (now - (lookedAt[peer.id] ?: 0L) < LookEveryMs) return
        lookedAt[peer.id] = now
        // it moved to another address, or never said where it was: find it by its id
        val found = withTimeoutOrNull(LookForMs) {
            discoverPeers(context, LinkWire.PhoneServiceType)
                .first { peers -> peers.any { it.id == peer.id } }
                .first { it.id == peer.id }
        } ?: return
        hello(peer, found.host, found.port, myPort)
    }

    // true when the peer answered, and false when it couldn't be reached or the address belongs to someone else now, so it's looked for by its id
    private fun hello(peer: PairedDevice, address: String, port: Int, myPort: Int, retried: Boolean = false): Boolean = try {
        val url = "${LinkWire.baseUrl(address, port)}/hello?port=$myPort&kind=${DeviceKind.of(context).wire}"
        LinkWire.get(url, LinkCredentials(LinkIdentity.id(context), peer.key, LinkSkews.of(peer.id))).use { response ->
            when (response.code) {
                200 -> {
                    strikes.remove(peer.id)
                    host.markLive(peer, address, port)
                    true
                }
                401 -> when (refused(peer, response)) {
                    // the other device unlinked this one while they were apart
                    Turned.Unlinked -> {
                        host.forget(peer.id)
                        true
                    }
                    // a clock that was off is put right and asked once more straight away
                    Turned.Retry -> !retried && hello(peer, address, port, myPort, retried = true)
                    Turned.Elsewhere -> false
                }
                else -> false
            }
        }
    } catch (_: IOException) {
        false
    }

    // only the paired device itself saying it doesn't know this one unpairs; anything else at that address is someone else or a passing problem
    private fun refused(peer: PairedDevice, response: LanHttpClient.Response): Turned {
        val by = response.header(LinkAuth.RefusedBy) ?: return strike(peer.id)
        if (by != peer.id) return Turned.Elsewhere
        return when (response.header(LinkAuth.RefusedFor)) {
            "unknown" -> Turned.Unlinked
            "clock" -> response.header(LinkAuth.RefusedAt)?.toLongOrNull()?.let {
                LinkSkews.learn(peer.id, it)
                Turned.Retry
            } ?: Turned.Elsewhere
            else -> Turned.Elsewhere
        }
    }

    // a device too old to say why it turned a call away only counts as unlinked after three in a row over ten minutes, never from one
    private fun strike(id: String): Turned {
        val now = System.currentTimeMillis()
        val (count, since) = strikes[id] ?: (0 to now)
        if (count + 1 >= OldStrikes && now - since >= OldStrikeSpanMs) {
            strikes.remove(id)
            return Turned.Unlinked
        }
        strikes[id] = (count + 1) to since
        return Turned.Elsewhere
    }

    private enum class Turned { Retry, Unlinked, Elsewhere }

    private companion object {
        const val HeartbeatMs = 20_000L
        const val LookForMs = 6_000L
        const val LookEveryMs = 2 * 60_000L
        const val OldStrikes = 3
        const val OldStrikeSpanMs = 10 * 60_000L
    }
}
