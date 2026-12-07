package com.mochyy.mochymusic.modules.security

import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.utils.LanHttpClient
import com.mochyy.mochymusic.utils.OwnPorts
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

// keeps module http/streams off localhost, lan, file://, and mochy's own secrets; a module given local network access may reach the lan and tailscale, never this phone
internal object ModuleUrlGuard {

    /** how far a module may reach: the public internet, that plus the home network and tailscale, or that plus one server on this phone */
    sealed interface Reach {
        data object Public : Reach
        data object LocalNetwork : Reach
        // a server the person runs on this phone (termux and the like), on the one port their link named
        data class ThisPhone(val port: Int) : Reach
    }

    private const val Tag = "ModuleGuard"
    private const val MaxRedirects = 5
    private const val MaxRequestBodyBytes = 2 * 1024 * 1024
    private const val MaxResponseBodyBytes = 10 * 1024 * 1024
    private const val RateWindowMs = 10_000L
    // a playlist page can fire a lookup per song, so this is roomy; it's here to stop floods, not normal browsing
    private const val MaxRequestsPerWindow = 150
    // a module handing over its own rewritten playlist (apple's keys) as a data: url
    private const val MaxDataUrlChars = 4 * 1024 * 1024
    private val PlaylistTypes = setOf(
        "application/vnd.apple.mpegurl", "application/x-mpegurl", "audio/mpegurl", "audio/x-mpegurl", "application/dash+xml",
    )

    private val AllowedMethods = setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD")
    private val RedirectCodes = setOf(301, 302, 303, 307, 308)
    private val rateWindows = ConcurrentHashMap<String, ArrayDeque<Long>>()

    fun lolResponse(): HttpResponse = HttpResponse(
        code = 403,
        body = SecretGuard.LolJson.toByteArray(Charsets.UTF_8),
        headers = mapOf("content-type" to "application/json", "x-mochy-guard" to SecretGuard.LolText),
    )

    // blocks file://, content://, localhost (unless [reach] is this phone, then only its port), lan ips (unless [reach] allows them), embedded creds, and mochy's own hosts
    fun isSafeRemoteUrl(raw: String?, checkBlockedHosts: Boolean = true, reach: Reach = Reach.Public): Boolean {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text.length > 4096) return false
        if (text.any { it.code < 0x20 || it.code == 0x7F }) return false
        val uri = runCatching { URI(text) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https" && scheme != "http") return false
        if (!uri.rawUserInfo.isNullOrEmpty()) return false
        val host = uri.host?.lowercase()?.trimEnd('.')?.takeIf { it.isNotBlank() } ?: return false
        if (reach is Reach.ThisPhone && isLoopbackName(host)) return portOf(uri) == reach.port && !OwnPorts.contains(reach.port)
        return isSafeHostName(host, checkBlockedHosts, reach)
    }

    /** the port of a link to this phone itself (localhost or 127.0.0.1), null for anything else */
    fun thisPhonePortOf(raw: String?): Int? {
        val uri = runCatching { URI(raw?.trim().orEmpty()) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("http", "https") || !uri.rawUserInfo.isNullOrEmpty()) return null
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
        return portOf(uri).takeIf { isLoopbackName(host) && it in 1..65535 }
    }

    // just the two names network_security_config lets plain http through to; 0x7f000001 and friends still fall through to the sneaky ip check
    private fun isLoopbackName(host: String): Boolean = host == "localhost" || host == "127.0.0.1"

    private fun portOf(uri: URI): Int = if (uri.port != -1) uri.port else if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80

    fun isSafeHostName(rawHost: String, checkBlockedHosts: Boolean = true, reach: Reach = Reach.Public): Boolean {
        val host = rawHost.trim().lowercase().removePrefix("[").removeSuffix("]").trimEnd('.')
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".localhost")) return false
        if (reach != Reach.LocalNetwork && LocalNameSuffixes.any { host.endsWith(it) }) return false
        if (checkBlockedHosts && SecretGuard.isBlockedHost(host)) return false
        parseIpLiteral(host)?.let { if (isBlockedAddress(it, reach)) return false }
        // catch sneaky octal/hex/decimal ipv4 encodings like 0x7f000001 or 2130706433
        if (looksLikeSneakyIp(host)) return false
        return true
    }

    fun isBlockedAddress(addr: InetAddress, reach: Reach = Reach.Public): Boolean {
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isMulticastAddress) return true
        val bytes = addr.address
        if (addr is Inet4Address && bytes.size == 4) {
            if (isAlwaysBlockedIpv4(bytes)) return true
            if (isPrivateIpv4(bytes)) return reach != Reach.LocalNetwork || isThisPhone(addr)
            return false
        }
        if (addr is Inet6Address && bytes.size == 16) {
            // ipv4-mapped ::ffff:a.b.c.d
            val mapped = (0..9).all { bytes[it] == 0.toByte() } && bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
            if (mapped) return isBlockedAddress(InetAddress.getByAddress(bytes.copyOfRange(12, 16)), reach)
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // link-local fe80::/10, and the old site-local fec0::/10 nobody uses anymore
            if (b0 == 0xFE && (b1 and 0x80) == 0x80) return true
            // ula fc00::/7, where tailscale's fd7a:115c:a1e0:: lives
            if ((b0 and 0xFE) == 0xFC) return reach != Reach.LocalNetwork || isThisPhone(addr)
        }
        return false
    }

    /** true for the home network and tailscale ranges a module needs local network access for */
    fun isPrivateAddress(addr: InetAddress): Boolean {
        val bytes = addr.address
        if (addr is Inet4Address && bytes.size == 4) return isPrivateIpv4(bytes)
        if (addr is Inet6Address && bytes.size == 16) return ((bytes[0].toInt() and 0xFF) and 0xFE) == 0xFC
        return false
    }

    // nothing a module ever needs: unrouted, loopback, cloud metadata, benchmark and multicast space
    private fun isAlwaysBlockedIpv4(b: ByteArray): Boolean {
        val a = b[0].toInt() and 0xFF
        val c = b[1].toInt() and 0xFF
        return when {
            a == 0 -> true // 0.0.0.0/8
            a == 127 -> true // loopback
            a == 169 && c == 254 -> true // link-local / cloud metadata
            a == 198 && (c == 18 || c == 19) -> true // benchmark
            a >= 224 -> true // multicast / reserved / broadcast
            else -> false
        }
    }

    private fun isPrivateIpv4(b: ByteArray): Boolean {
        val a = b[0].toInt() and 0xFF
        val c = b[1].toInt() and 0xFF
        return when {
            a == 10 -> true // 10.0.0.0/8
            a == 100 && c in 64..127 -> true // cgnat 100.64.0.0/10, tailscale's addresses
            a == 172 && c in 16..31 -> true // 172.16.0.0/12
            a == 192 && c == 168 -> true // 192.168.0.0/16
            else -> false
        }
    }

    // this phone's own addresses (wifi, tailscale's tunnel): mochy's link and cast servers listen there, so they're never a module's to reach
    @Volatile private var ownAddresses: Set<InetAddress> = emptySet()
    @Volatile private var ownAddressesAt = 0L

    private fun isThisPhone(addr: InetAddress): Boolean {
        val now = System.currentTimeMillis()
        if (now - ownAddressesAt > OwnAddressesTtlMs) {
            ownAddresses = runCatching {
                java.net.NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                    .flatMap { it.inetAddresses.toList() }
                    .toSet()
            }.getOrDefault(emptySet())
            ownAddressesAt = now
        }
        return ownAddresses.any { it.address.contentEquals(addr.address) }
    }

    private const val OwnAddressesTtlMs = 15_000L

    // names that only mean something on a home network; a module with local network access may use them
    private val LocalNameSuffixes = listOf(".local", ".lan", ".internal", ".home.arpa")

    // parse plain ipv4/ipv6 literals without touching dns
    private fun parseIpLiteral(host: String): InetAddress? {
        val ipv4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(host)
        if (ipv4 != null) {
            val parts = ipv4.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
            if (parts.any { it !in 0..255 }) return null
            return runCatching { InetAddress.getByAddress(ByteArray(4) { parts[it].toByte() }) }.getOrNull()
        }
        if (':' in host) {
            return runCatching { InetAddress.getByName(host) }.getOrNull()
        }
        return null
    }

    // rejects 2130706433, 0x7f.0.0.1, 0177.0.0.1 etc. so nobody slips past with weird ip math
    private fun looksLikeSneakyIp(host: String): Boolean {
        if (host.all { it.isDigit() }) return true
        if (host.startsWith("0x", ignoreCase = true) && host.drop(2).all { it.isDigit() || it in 'a'..'f' }) return true
        val parts = host.split('.')
        if (parts.size in 2..4 && parts.all { p ->
                p.isNotEmpty() && (p.all { it.isDigit() } || (p.startsWith("0x", true) && p.drop(2).all { it.isDigit() || it in 'a'..'f' }))
            }
        ) {
            // standard dotted ipv4 was already checked by parseIpLiteral; anything else with leading zeros / hex / <4 octets is sketchy
            if (parts.size != 4 || parts.any { it.startsWith("0x", true) || (it.length > 1 && it.startsWith("0")) }) return true
        }
        return false
    }

    // checks resolved ips too so dns rebinding like 127.0.0.1.nip.io gets slammed shut
    val SafeModuleDns: Dns = guardedDns(Reach.Public)

    private fun guardedDns(reach: Reach): Dns = Dns { hostname ->
        // the port was checked on the link already; only the loopback names get loopback answers, so a public name pointing at 127.0.0.1 is still refused
        if (reach is Reach.ThisPhone && isLoopbackName(hostname)) {
            val resolved = Dns.SYSTEM.lookup(hostname)
            if (resolved.isEmpty() || !resolved.all { it.isLoopbackAddress }) throw UnknownHostException("lol blocked address for $hostname")
            return@Dns resolved
        }
        if (!isSafeHostName(hostname, reach = reach)) throw UnknownHostException("lol blocked host: $hostname")
        val resolved = Dns.SYSTEM.lookup(hostname)
        if (resolved.isEmpty() || resolved.any { isBlockedAddress(it, reach) }) {
            throw UnknownHostException("lol blocked address for $hostname")
        }
        resolved
    }

    fun buildSandboxedClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .dns(SafeModuleDns)
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        // a self-hosted server can take a while to answer a stream, so the whole call gets a minute
        .callTimeout(60, TimeUnit.SECONDS)
        .build()

    // tracked so background memory trim can evict idle local/phone module sockets too
    private val extraPools = java.util.concurrent.CopyOnWriteArrayList<okhttp3.ConnectionPool>()

    fun trimMemory() {
        extraPools.forEach { runCatching { it.evictAll() } }
    }

    // for modules allowed on the local network; its own pool, so a connection it opens to the lan is never handed to another module
    fun buildLocalClient(base: OkHttpClient): OkHttpClient {
        val pool = okhttp3.ConnectionPool()
        extraPools.add(pool)
        return buildSandboxedClient(base).newBuilder()
            .dns(guardedDns(Reach.LocalNetwork))
            .connectionPool(pool)
            .build()
    }

    // for a module on a server on this phone; its own pool too, and every link it opens was checked for that one port first
    fun buildPhoneClient(base: OkHttpClient, port: Int): OkHttpClient {
        val pool = okhttp3.ConnectionPool()
        extraPools.add(pool)
        return buildSandboxedClient(base).newBuilder()
            .dns(guardedDns(Reach.ThisPhone(port)))
            .connectionPool(pool)
            .build()
    }

    /** whether [url] points at the home network or tailscale, by its address or by what its name resolves to; does a dns lookup */
    fun isLocalNetworkUrl(url: String): Boolean {
        if (!isSafeRemoteUrl(url, reach = Reach.LocalNetwork)) return false
        val host = runCatching { URI(url.trim()).host?.lowercase()?.trimEnd('.') }.getOrNull() ?: return false
        if (LocalNameSuffixes.any { host.endsWith(it) } || host.endsWith(".ts.net")) return true
        val addresses = parseIpLiteral(host.removePrefix("[").removeSuffix("]"))?.let { listOf(it) }
            ?: runCatching { Dns.SYSTEM.lookup(host) }.getOrDefault(emptyList())
        return addresses.any(::isPrivateAddress)
    }

    // runs a module's http call inside the sandbox; any cred leak or ssrf attempt gets greeted with lol
    fun executeSandboxed(client: OkHttpClient, moduleId: String, request: HttpRequest, reach: Reach = Reach.Public): HttpResponse {
        if (!allowRate(moduleId)) {
            Timber.tag(Tag).w("rate limited module %s", moduleId)
            return HttpResponse(429, """{"error":"slow down"}""".toByteArray(), mapOf("content-type" to "application/json"))
        }
        if (!isSafeRemoteUrl(request.url, reach = reach)) {
            Timber.tag(Tag).w("blocked unsafe url from %s", moduleId)
            return lolResponse()
        }
        val bodyBytes = request.body
        if (bodyBytes != null && bodyBytes.size > MaxRequestBodyBytes) {
            return HttpResponse(413, """{"error":"body too big"}""".toByteArray(), mapOf("content-type" to "application/json"))
        }
        if (SecretGuard.containsSecret(request.url) || SecretGuard.containsSecret(bodyBytes) ||
            request.headers.any { (k, v) -> SecretGuard.containsSecret(k) || SecretGuard.containsSecret(v) }
        ) {
            Timber.tag(Tag).w("caught module %s trying to exfil a secret, greeting with lol", moduleId)
            return lolResponse()
        }

        val method = request.method.uppercase().takeIf { it in AllowedMethods } ?: "GET"
        var currentUrl = request.url.trim()
        var currentMethod = method
        var currentBody = if (currentMethod == "GET" || currentMethod == "HEAD") null else bodyBytes
        var currentHeaders = ModuleSanitizer.sanitizeHeaders(request.headers)

        for (hop in 0..MaxRedirects) {
            val parsed = currentUrl.toHttpUrlOrNull() ?: return lolResponse()
            if (!isSafeRemoteUrl(parsed.toString(), reach = reach)) return lolResponse()

            val bodiless = currentMethod == "GET" || currentMethod == "HEAD"
            val sendBody = if (bodiless) null else (currentBody ?: ByteArray(0))
            val answer = if (isLanHttp(parsed, reach)) {
                lanHop(parsed.toString(), currentMethod, currentHeaders, sendBody, request.contentType, MaxResponseBodyBytes)
            } else {
                okHop(client, parsed, currentMethod, currentHeaders, sendBody, request.contentType, MaxResponseBodyBytes) ?: return lolResponse()
            }

            if (answer.code !in RedirectCodes) return HttpResponse(answer.code, answer.body, answer.headers)
            val location = answer.headers["location"] ?: return HttpResponse(answer.code, ByteArray(0), answer.headers)
            val next = parsed.resolve(location) ?: return lolResponse()
            if (!isSafeRemoteUrl(next.toString(), reach = reach) || SecretGuard.containsSecret(next.toString())) return lolResponse()
            if (hop == MaxRedirects) throw IOException("too many redirects")
            // drop auth headers if a redirect jumps to another host
            if (!next.host.equals(parsed.host, ignoreCase = true)) {
                currentHeaders = currentHeaders.filterKeys { !it.equals("authorization", true) && !it.equals("cookie", true) }
            }
            if (answer.code == 303 || ((answer.code == 301 || answer.code == 302) && currentMethod == "POST")) {
                currentMethod = "GET"
                currentBody = null
            }
            currentUrl = next.toString()
        }
        throw IOException("too many redirects")
    }

    // one request without following redirects: its code, headers (lowercase names) and capped body
    private class Hop(val code: Int, val headers: Map<String, String>, val body: ByteArray)

    // null when the guarded dns refused the host
    private fun okHop(client: OkHttpClient, url: HttpUrl, method: String, headers: Map<String, String>, body: ByteArray?, contentType: String?, maxBytes: Int): Hop? {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        builder.method(method, body?.toRequestBody(contentType?.toMediaTypeOrNull()))
        val response = try {
            client.newCall(builder.build()).execute()
        } catch (e: UnknownHostException) {
            if (e.message?.contains("lol blocked") == true) return null
            throw e
        }
        return response.use { res ->
            val data = if (res.code in RedirectCodes) ByteArray(0) else readCapped(res.body.byteStream(), maxBytes)
            Hop(res.code, headerMap(res), data)
        }
    }

    // android only lets plain http through to this phone itself, so plain http on the home network goes over mochy's own lan client, which checks every address it connects to
    private fun lanHop(url: String, method: String, headers: Map<String, String>, body: ByteArray?, contentType: String?, maxBytes: Int): Hop {
        val sent = if (body != null && contentType != null) headers + ("Content-Type" to contentType) else headers
        return LanHttpClient.execute(method, url, sent, body, connectTimeoutMs = 12_000, readTimeoutMs = 30_000, allowAddress = ::isLanTarget).use { res ->
            val data = if (res.code in RedirectCodes) ByteArray(0) else readCapped(res.body.byteStream(), maxBytes)
            Hop(res.code, res.headers, data)
        }
    }

    // plain http to the home network or tailscale, for a module allowed there while allow http is on in security & privacy
    private fun isLanHttp(url: HttpUrl, reach: Reach): Boolean =
        reach == Reach.LocalNetwork && !url.isHttps && ModuleNetworkAccess.httpAllowed

    /** an address a module with local network access may reach over plain http: the home network or tailscale, never this phone */
    fun isLanTarget(addr: InetAddress): Boolean = isPrivateAddress(addr) && !isBlockedAddress(addr, Reach.LocalNetwork)

    // safe text fetch for manifests/updates with ssrf check, redirect checks, and size cap
    fun fetchCappedText(client: OkHttpClient, url: String, maxBytes: Int, reach: Reach = Reach.Public): String? {
        if (!isSafeRemoteUrl(url, reach = reach)) return null
        var current = url.trim()
        val headers = mapOf("Accept" to "application/json")
        for (hop in 0..MaxRedirects) {
            val parsed = current.toHttpUrlOrNull() ?: return null
            if (!isSafeRemoteUrl(parsed.toString(), reach = reach)) return null
            val answer = if (isLanHttp(parsed, reach)) {
                lanHop(parsed.toString(), "GET", headers, null, null, maxBytes)
            } else {
                okHop(client, parsed, "GET", headers, null, null, maxBytes) ?: throw UnknownHostException("lol blocked host: ${parsed.host}")
            }
            if (answer.code in RedirectCodes) {
                val next = answer.headers["location"]?.let(parsed::resolve) ?: return null
                if (!isSafeRemoteUrl(next.toString(), reach = reach)) return null
                current = next.toString()
                continue
            }
            if (answer.code !in 200..299) throw IOException("HTTP ${answer.code}")
            return answer.body.decodeToString()
        }
        return null
    }

    // strips shady stream urls/headers before exoplayer or downloads ever touch them
    fun sanitizeStream(stream: SourceStream, reach: Reach = Reach.Public): SourceStream? {
        val safe = if (stream.url.startsWith("data:", ignoreCase = true)) isSafeDataPlaylist(stream.url, reach, depth = 0) else isSafeRemoteUrl(stream.url, reach = reach)
        if (!safe) {
            Timber.tag(Tag).w("rejected unsafe stream url from %s", stream.sourceLabel)
            return null
        }
        if (SecretGuard.containsSecret(stream.url)) {
            Timber.tag(Tag).w("blocked secret leak in stream url from %s", stream.sourceLabel)
            return null
        }
        return stream.copy(headers = ModuleSanitizer.sanitizeHeaders(stream.headers))
    }

    // a playlist handed over inline is only as safe as the addresses in it, so every one is checked like a stream url
    @OptIn(ExperimentalEncodingApi::class)
    private fun isSafeDataPlaylist(url: String, reach: Reach, depth: Int): Boolean {
        if (url.length > MaxDataUrlChars || depth > 2) return false
        val header = url.substringBefore(',', "")
        val type = header.removePrefix("data:").removePrefix("DATA:").substringBefore(';').trim().lowercase()
        if (type !in PlaylistTypes) return false
        val payload = url.substringAfter(',', "")
        val text = if (header.endsWith(";base64", ignoreCase = true)) {
            runCatching { Base64.decode(payload).decodeToString() }.getOrNull()
        } else {
            runCatching { java.net.URLDecoder.decode(payload, "UTF-8") }.getOrNull()
        } ?: return false
        if (SecretGuard.containsSecret(text)) return false
        return referencesIn(text).all { ref -> isSafeReference(ref, reach, depth) }
    }

    // inline data (a key, a pssh) can't reach anything; an inline playlist is opened up too; a relative path rides on a checked address
    private fun isSafeReference(ref: String, reach: Reach, depth: Int): Boolean {
        val scheme = SchemePattern.find(ref)?.groupValues?.get(1)?.lowercase() ?: return true
        return when (scheme) {
            "data" -> {
                val type = ref.substringAfter(':').substringBefore(',').substringBefore(';').trim().lowercase()
                if (type in PlaylistTypes) isSafeDataPlaylist(ref, reach, depth + 1) else true
            }
            "http", "https" -> isSafeRemoteUrl(ref, reach = reach) && !SecretGuard.containsSecret(ref)
            else -> false
        }
    }

    // hls: every line that isn't a tag, and every URI="..." in a tag; dash: base urls and the segment attributes
    private fun referencesIn(playlist: String): List<String> {
        val refs = mutableListOf<String>()
        for (raw in playlist.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (!line.startsWith("#") && !line.startsWith("<")) refs += line
            HlsUriAttribute.findAll(line).forEach { refs += it.groupValues[1] }
        }
        DashBaseUrl.findAll(playlist).forEach { refs += it.groupValues[1].trim() }
        DashUrlAttribute.findAll(playlist).forEach { refs += it.groupValues[2] }
        return refs
    }

    private val SchemePattern = Regex("""^([a-zA-Z][a-zA-Z0-9+.-]*):""")
    private val HlsUriAttribute = Regex("""URI="([^"]*)"""")
    private val DashBaseUrl = Regex("""<BaseURL[^>]*>([^<]*)</BaseURL>""", RegexOption.IGNORE_CASE)
    private val DashUrlAttribute = Regex("""\b(media|initialization|sourceURL|href)="([^"]*)"""")

    private fun readCapped(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw IOException("response too big")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    // a header sent more than once (set-cookie at sign-in) keeps every value, joined the way fetch joins them
    private fun headerMap(res: okhttp3.Response): Map<String, String> =
        res.headers.names().associate { name -> name.lowercase() to res.headers.values(name).joinToString(", ") }

    private fun allowRate(moduleId: String): Boolean {
        val now = System.currentTimeMillis()
        val queue = rateWindows.computeIfAbsent(moduleId) { ArrayDeque() }
        synchronized(queue) {
            while (queue.isNotEmpty()) {
                val oldest = queue.peekFirst() ?: break
                if (now - oldest <= RateWindowMs) break
                queue.removeFirst()
            }
            if (queue.size >= MaxRequestsPerWindow) return false
            queue.addLast(now)
            return true
        }
    }
}
