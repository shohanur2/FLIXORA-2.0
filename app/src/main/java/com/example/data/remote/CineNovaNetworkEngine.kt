package com.example.data.remote

import android.util.Log
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Unified networking backbone for CineNova:
 * - Built-in Cloudflare (1.1.1.1) + Google (8.8.8.8) DNS-over-HTTPS (DoH) resolver with TTL caching
 *   to bypass ISP DNS throttling/blocks without needing a system VPN.
 * - Shared warm OkHttp ConnectionPool across API, image loader, stream probing, and Media3 ExoPlayer.
 */
object CineNovaNetworkEngine {
    private const val TAG = "CineNovaDoH"
    private const val MIN_TTL_MS = 90_000L
    private const val MAX_TTL_MS = 600_000L
    private const val MAX_CACHE_SIZE = 512

    private data class CachedDnsEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long
    )

    private val dnsCache = ConcurrentHashMap<String, CachedDnsEntry>()
    private val ipv4LiteralRegex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val dohRaceExecutor = Executors.newFixedThreadPool(6) { runnable ->
        Thread(runnable, "CineNova-DoH").apply { isDaemon = true }
    }

    /** Shared warm HTTP/2 + HTTP/1.1 connection pool reused across clients to minimize TCP/TLS handshakes. */
    val sharedConnectionPool: ConnectionPool by lazy {
        ConnectionPool(20, 5, TimeUnit.MINUTES)
    }

    /** Direct-IP bootstrap client used solely for DoH queries so ISP DNS cannot hijack or loop DoH lookups. */
    private val dohBootstrapClient: OkHttpClient by lazy {
        val directBootstrapDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = when (hostname.lowercase()) {
                "cloudflare-dns.com", "1.1.1.1" -> listOf(
                    InetAddress.getByName("1.1.1.1"),
                    InetAddress.getByName("1.0.0.1")
                )
                "dns.google", "8.8.8.8" -> listOf(
                    InetAddress.getByName("8.8.8.8"),
                    InetAddress.getByName("8.8.4.4")
                )
                else -> Dns.SYSTEM.lookup(hostname)
            }
        }
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
            .dns(directBootstrapDns)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(1100, TimeUnit.MILLISECONDS)
            .readTimeout(1200, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    /**
     * Cloudflare + Google DNS-over-HTTPS resolver with automatic system DNS fallback.
     * Preserves Alibaba GSLB optimization for valiw.hakunaymatata.com.
     */
    val dohDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val host = hostname.trim().lowercase()
            if (host.isBlank()) throw UnknownHostException("Empty hostname")
            if (host == "localhost" || ipv4LiteralRegex.matches(host) || host.contains(':')) {
                return Dns.SYSTEM.lookup(hostname)
            }

            val now = System.currentTimeMillis()
            dnsCache[host]?.let { cached ->
                if (now < cached.expiresAtMs && cached.addresses.isNotEmpty()) {
                    return cached.addresses
                }
            }

            // Preserve Alibaba GSLB optimization for valiw video CDN
            if (host == "valiw.hakunaymatata.com") {
                val gslbHost = "$host.w.cdngslb.com"
                val aliIps = queryDohAddresses(gslbHost)
                    ?: runCatching { InetAddress.getAllByName(gslbHost).toList() }.getOrNull()
                if (!aliIps.isNullOrEmpty()) {
                    putCache(host, aliIps, now + 180_000L)
                    return aliIps
                }
            }

            // Try Cloudflare DoH first, then Google DoH
            val dohIps = queryDohAddresses(host)
            if (!dohIps.isNullOrEmpty()) {
                return dohIps
            }

            // Graceful fallback to system DNS if DoH is unreachable or device uses local DNS
            val systemIps = Dns.SYSTEM.lookup(hostname)
            if (systemIps.isNotEmpty()) {
                putCache(host, systemIps, now + MIN_TTL_MS)
            }
            return systemIps
        }
    }

    /** Pre-warms DNS resolution for a stream host off the main thread so playback starts with zero DNS wait. */
    fun prewarmHost(urlOrHost: String) {
        val host = extractHost(urlOrHost)
        if (host.isBlank()) return
        runCatching { dohDns.lookup(host) }
    }

    fun extractHost(urlOrHost: String): String {
        val trimmed = urlOrHost.trim()
        if (trimmed.isBlank()) return ""
        return runCatching {
            if (trimmed.contains("://")) {
                java.net.URI(trimmed).host?.lowercase().orEmpty()
            } else {
                trimmed.substringBefore('/').substringBefore(':').lowercase()
            }
        }.getOrDefault("")
    }

    private fun queryDohAddresses(hostname: String): List<InetAddress>? {
        val encoded = runCatching { URLEncoder.encode(hostname, "UTF-8") }.getOrDefault(hostname)
        val endpoints = listOf(
            "https://cloudflare-dns.com/dns-query?name=$encoded&type=A",
            "https://dns.google/resolve?name=$encoded&type=A"
        )
        val now = System.currentTimeMillis()
        val resultsQueue = LinkedBlockingQueue<Pair<List<InetAddress>, Long>>(endpoints.size)
        val calls = java.util.concurrent.CopyOnWriteArrayList<okhttp3.Call>()
        val completed = java.util.concurrent.atomic.AtomicInteger(0)

        for (endpoint in endpoints) {
            dohRaceExecutor.execute {
                val resolved = runCatching {
                    val req = Request.Builder()
                        .url(endpoint)
                        .header("Accept", "application/dns-json")
                        .get()
                        .build()
                    val call = dohBootstrapClient.newCall(req)
                    calls.add(call)
                    call.execute().use { res ->
                        if (!res.isSuccessful) return@use null
                        val body = res.body?.string().orEmpty()
                        if (body.isBlank()) return@use null
                        val json = JSONObject(body)
                        if (json.optInt("Status", -1) != 0) return@use null
                        val answers = json.optJSONArray("Answer") ?: return@use null
                        val addrs = ArrayList<InetAddress>(answers.length())
                        var minTtlSec = 300L
                        for (i in 0 until answers.length()) {
                            val ans = answers.optJSONObject(i) ?: continue
                            val type = ans.optInt("type", 0)
                            val data = ans.optString("data").trim()
                            if (type == 1 && data.isNotBlank()) {
                                runCatching { InetAddress.getByName(data) }.getOrNull()?.let { addr ->
                                    addrs.add(addr)
                                }
                                val ttl = ans.optLong("TTL", 300L)
                                if (ttl in 30L..minTtlSec) minTtlSec = ttl
                            }
                        }
                        if (addrs.isEmpty()) null else (addrs to minTtlSec)
                    }
                }.getOrNull()

                if (resolved != null && resolved.first.isNotEmpty()) {
                    resultsQueue.offer(resolved)
                } else if (completed.incrementAndGet() >= endpoints.size) {
                    resultsQueue.offer(emptyList<InetAddress>() to 0L)
                }
            }
        }

        val winner = runCatching { resultsQueue.poll(1_350L, TimeUnit.MILLISECONDS) }.getOrNull()
        calls.forEach { call -> runCatching { call.cancel() } }
        if (winner != null && winner.first.isNotEmpty()) {
            val ttlMs = (winner.second * 1000L).coerceIn(MIN_TTL_MS, MAX_TTL_MS)
            putCache(hostname, winner.first, now + ttlMs)
            return winner.first
        }
        Log.d(TAG, "DoH race fell back to system DNS for $hostname")
        return null
    }

    private fun putCache(host: String, addresses: List<InetAddress>, expiresAtMs: Long) {
        if (dnsCache.size >= MAX_CACHE_SIZE) {
            val now = System.currentTimeMillis()
            dnsCache.entries.removeIf { it.value.expiresAtMs <= now }
            if (dnsCache.size >= MAX_CACHE_SIZE) {
                dnsCache.clear()
            }
        }
        dnsCache[host] = CachedDnsEntry(addresses, expiresAtMs)
    }
}
