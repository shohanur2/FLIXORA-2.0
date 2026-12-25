package com.example.data.remote

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionSpec
import okhttp3.CipherSuite
import okhttp3.TlsVersion
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Persistent Server/CDN Health-Scoring + Parallel Stream Probing Engine:
 * - Tracks per-host success ratio, EMA latency, and HTTP 429/403 cooldowns in SharedPreferences.
 * - Probes multiple candidate streams concurrently using coroutine async + select so the first
 *   healthy, fast-responding high-quality stream wins immediately while slower probes are cancelled.
 */
/**
 * Chrome-like TLS 1.2 cipher suite specification that avoids Android Conscrypt's default
 * TLS 1.3 + OkHttp JA3/HTTP2 fingerprint rejected with HTTP 426 on EdgeNext (enacdn.net) POPs.
 */
internal val chromeTls12Spec: ConnectionSpec by lazy {
    ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
        .tlsVersions(TlsVersion.TLS_1_2)
        .cipherSuites(
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256,
            CipherSuite.TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256
        )
        .build()
}

object ServerHealthScorer {
    private const val TAG = "ServerHealthScorer"
    private const val PREFS_NAME = "cinedor_server_health_v1"
    private const val KEY_METRICS_JSON = "host_metrics_json"
    private const val MAX_TRACKED_HOSTS = 80
    private const val BASE_SCORE = 72.0

    data class HostHealthMetric(
        val host: String,
        val successCount: Int = 0,
        val failCount: Int = 0,
        val emaLatencyMs: Long = 380L,
        val lastSuccessMs: Long = 0L,
        val lastFailMs: Long = 0L,
        val rateLimitUntilMs: Long = 0L
    )

    data class ProbeOutcome(
        val stream: StreamOption,
        val ok: Boolean,
        val httpCode: Int,
        val latencyMs: Long,
        val rankIndex: Int = 0,
        val bandwidthBps: Long = 0L
    )

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var lastPersistMs: Long = 0L

    private val metrics = ConcurrentHashMap<String, HostHealthMetric>()

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(CineNovaNetworkEngine.sharedConnectionPool)
            .dns(CineNovaNetworkEngine.dohDns)
            .connectionSpecs(listOf(chromeTls12Spec, ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(1200, TimeUnit.MILLISECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(false)
            .build()
    }

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        loadFromPrefs(sp)
    }

    private fun loadFromPrefs(sp: SharedPreferences) {
        val raw = sp.getString(KEY_METRICS_JSON, null) ?: return
        runCatching {
            val root = JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val host = keys.next()
                val obj = root.optJSONObject(host) ?: continue
                metrics[host] = HostHealthMetric(
                    host = host,
                    successCount = obj.optInt("s", 0),
                    failCount = obj.optInt("f", 0),
                    emaLatencyMs = obj.optLong("l", 380L).coerceIn(40L, 12_000L),
                    lastSuccessMs = obj.optLong("ls", 0L),
                    lastFailMs = obj.optLong("lf", 0L),
                    rateLimitUntilMs = obj.optLong("rl", 0L)
                )
            }
        }
    }

    private fun persistIfDue(force: Boolean = false) {
        val sp = prefs ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastPersistMs < 2_500L) return
        lastPersistMs = now
        runCatching {
            val root = JSONObject()
            val trimmed = metrics.values
                .sortedByDescending { maxOf(it.lastSuccessMs, it.lastFailMs) }
                .take(MAX_TRACKED_HOSTS)
            trimmed.forEach { m ->
                root.put(
                    m.host,
                    JSONObject().apply {
                        put("s", m.successCount)
                        put("f", m.failCount)
                        put("l", m.emaLatencyMs)
                        put("ls", m.lastSuccessMs)
                        put("lf", m.lastFailMs)
                        put("rl", m.rateLimitUntilMs)
                    }
                )
            }
            sp.edit().putString(KEY_METRICS_JSON, root.toString()).apply()
        }
    }

    fun recordSuccess(urlOrHost: String, latencyMs: Long = 280L) {
        val host = CineNovaNetworkEngine.extractHost(urlOrHost)
        if (host.isBlank()) return
        val now = System.currentTimeMillis()
        val safeLatency = latencyMs.coerceIn(30L, 8_000L)
        metrics.compute(host) { _, old ->
            if (old == null) {
                HostHealthMetric(
                    host = host,
                    successCount = 1,
                    failCount = 0,
                    emaLatencyMs = safeLatency,
                    lastSuccessMs = now
                )
            } else {
                val nextEma = ((old.emaLatencyMs * 0.65) + (safeLatency * 0.35)).toLong()
                old.copy(
                    successCount = (old.successCount + 1).coerceAtMost(500),
                    failCount = (old.failCount - 1).coerceAtLeast(0),
                    emaLatencyMs = nextEma,
                    lastSuccessMs = now,
                    rateLimitUntilMs = 0L
                )
            }
        }
        persistIfDue()
    }

    fun recordFailure(urlOrHost: String, httpCode: Int? = null) {
        val host = CineNovaNetworkEngine.extractHost(urlOrHost)
        if (host.isBlank()) return
        val now = System.currentTimeMillis()
        val cooldownMs = when (httpCode) {
            429 -> 180_000L
            403, 426, 451 -> 90_000L
            502, 503, 504 -> 45_000L
            else -> 25_000L
        }
        metrics.compute(host) { _, old ->
            if (old == null) {
                HostHealthMetric(
                    host = host,
                    successCount = 0,
                    failCount = 1,
                    emaLatencyMs = 2_400L,
                    lastFailMs = now,
                    rateLimitUntilMs = now + cooldownMs
                )
            } else {
                old.copy(
                    failCount = (old.failCount + 1).coerceAtMost(200),
                    emaLatencyMs = (old.emaLatencyMs + 500L).coerceAtMost(10_000L),
                    lastFailMs = now,
                    rateLimitUntilMs = maxOf(old.rateLimitUntilMs, now + cooldownMs)
                )
            }
        }
        persistIfDue(force = httpCode == 429 || httpCode == 403)
    }

    /** Returns a normalized 0..100 health score for any URL or host. */
    fun getScore(urlOrHost: String): Int {
        val host = CineNovaNetworkEngine.extractHost(urlOrHost)
        if (host.isBlank()) return BASE_SCORE.roundToInt()
        val m = metrics[host] ?: return BASE_SCORE.roundToInt()
        val now = System.currentTimeMillis()
        var score = BASE_SCORE

        val total = (m.successCount + m.failCount).coerceAtLeast(1)
        val successRatio = m.successCount.toDouble() / total.toDouble()
        score += (successRatio - 0.5) * 36.0

        // Reward low latency (<250ms), gently penalize slow hosts (>1200ms)
        score += when {
            m.emaLatencyMs <= 220L -> 14.0
            m.emaLatencyMs <= 450L -> 8.0
            m.emaLatencyMs <= 900L -> 2.0
            m.emaLatencyMs <= 1_800L -> -8.0
            else -> -18.0
        }

        // Active cooldown penalty for recent 429/403/5xx failures
        if (now < m.rateLimitUntilMs) {
            score -= 42.0
        } else if (m.lastFailMs > m.lastSuccessMs && (now - m.lastFailMs) < 300_000L) {
            score -= 16.0
        }

        return score.roundToInt().coerceIn(5, 100)
    }

    fun rankHostsByHealth(hosts: List<String>): List<String> {
        if (hosts.size <= 1) return hosts
        return hosts.sortedByDescending { getScore(it) }
    }

    private const val MANIFEST_PEEK_BYTES = 96L * 1024L
    private val HLS_BANDWIDTH_REGEX = Regex("""(?:AVERAGE-)?BANDWIDTH=(\d+)""")

    /**
     * Legacy helper kept for callers that just need the first healthy stream.
     */
    suspend fun probeFirstHealthyStream(
        candidates: List<StreamOption>,
        maxProbes: Int = 3,
        timeoutMs: Long = 2_100L
    ): StreamOption? = probeBestStream(
        candidates = candidates,
        preferredUrl = null,
        maxProbes = maxProbes,
        timeoutMs = timeoutMs,
        qualityHoldMs = 0L
    )

    /**
     * ClipBox-style FastLoad parallel probe:
     * - Probes every candidate concurrently (coroutine async + select).
     * - Candidate order is the already-ranked best-quality/health order from HardwareCodecCapabilities.
     * - Returns immediately when the top-ranked candidate is healthy.
     * - If a lower-ranked server answers first, holds only a short quality window for a
     *   higher-ranked probe that is still pending; if none is left, starts immediately.
     */
    suspend fun probeBestStream(
        candidates: List<StreamOption>,
        preferredUrl: String? = null,
        maxProbes: Int = 5,
        timeoutMs: Long = 2_300L,
        qualityHoldMs: Long = 650L
    ): StreamOption? = withContext(Dispatchers.IO) {
        val preferred = preferredUrl?.trim().orEmpty()
        val base = candidates.filter { opt ->
            val u = opt.url.trim()
            u.startsWith("http", ignoreCase = true) &&
                !opt.format.equals("YOUTUBE", ignoreCase = true) &&
                !u.contains("youtube.com", ignoreCase = true)
        }
        val ordered = if (preferred.isBlank()) {
            base
        } else {
            base.sortedBy { if (it.url.trim().equals(preferred, ignoreCase = true)) 0 else 1 }
        }
        val probeable = ordered
            .distinctBy { it.url.trim() }
            .take(maxProbes.coerceAtLeast(1))

        if (probeable.size <= 1) return@withContext probeable.firstOrNull()

        var best: ProbeOutcome? = null
        val startedAt = SystemClock.elapsedRealtime()
        withTimeoutOrNull(timeoutMs.coerceAtLeast(200L)) {
            supervisorScope {
                val pending = probeable.mapIndexed { index, candidate ->
                    index to async(Dispatchers.IO) {
                        probeSingleStream(candidate, index)
                    }
                }.toMutableList()
                var holdDeadline = Long.MAX_VALUE
                try {
                    while (pending.isNotEmpty()) {
                        val current = best
                        if (current != null) {
                            val higherPending = pending.any { it.first < current.rankIndex }
                            if (current.rankIndex == 0 || !higherPending) break
                            if (holdDeadline == Long.MAX_VALUE) {
                                holdDeadline = SystemClock.elapsedRealtime() + qualityHoldMs.coerceAtLeast(0L)
                            }
                            if (SystemClock.elapsedRealtime() >= holdDeadline) break
                        }

                        val waitMs = if (holdDeadline == Long.MAX_VALUE) {
                            Long.MAX_VALUE
                        } else {
                            (holdDeadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
                        }
                        val outcome = if (waitMs == Long.MAX_VALUE) {
                            select<ProbeOutcome> {
                                pending.forEach { entry -> entry.second.onAwait { it } }
                            }
                        } else {
                            withTimeoutOrNull(waitMs) {
                                select<ProbeOutcome> {
                                    pending.forEach { entry -> entry.second.onAwait { it } }
                                }
                            } ?: break
                        }
                        pending.removeAll { it.second.isCompleted }
                        if (outcome.ok) {
                            val existing = best
                            if (existing == null ||
                                outcome.rankIndex < existing.rankIndex ||
                                (outcome.rankIndex == existing.rankIndex && outcome.latencyMs < existing.latencyMs)
                            ) {
                                best = outcome
                            }
                            if (best?.rankIndex == 0) break
                        }
                    }
                } finally {
                    pending.forEach { it.second.cancel() }
                }
            }
        }

        val winner = best
        if (winner != null) {
            Log.d(
                TAG,
                "FastLoad winner: ${winner.stream.label} [${winner.stream.quality}] rank #${winner.rankIndex} " +
                    "(${winner.latencyMs}ms, HTTP ${winner.httpCode}, bw=${winner.bandwidthBps})"
            )
        } else {
            Log.d(
                TAG,
                "FastLoad: no healthy candidate among ${probeable.size} probes " +
                    "(${SystemClock.elapsedRealtime() - startedAt}ms)"
            )
        }
        winner?.stream
    }

    private suspend fun probeSingleStream(stream: StreamOption, rankIndex: Int = 0): ProbeOutcome {
        val start = SystemClock.elapsedRealtime()
        val url = stream.url.trim()
        val lowerUrl = url.lowercase()
        val isHls = stream.format.equals("HLS", ignoreCase = true) ||
            lowerUrl.contains(".m3u8") ||
            lowerUrl.contains("/hls/")
        val isDash = stream.format.equals("DASH", ignoreCase = true) ||
            lowerUrl.contains(".mpd")
        val isAdaptive = isHls || isDash
        val isHakuna = url.contains(".hakunaymatata.com", ignoreCase = true) ||
            url.contains(".aoneroom.com", ignoreCase = true)

        val request = try {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", stream.headers["User-Agent"] ?: MovieBoxDirectClient.CHROME_USER_AGENT)
                .header("Accept-Encoding", "identity;q=1, *;q=0")

            if (isHakuna) {
                MovieBoxDirectClient.CHROME_VIDEO_HEADERS.forEach { (k, v) ->
                    reqBuilder.header(k, v)
                }
            }
            if (!isAdaptive) {
                // Tiny 1-byte Range probe confirms CDN accepts our headers/TLS without wasting data
                reqBuilder.header("Range", "bytes=0-1")
            }
            val ref = stream.headers["Referer"]
                ?.takeIf { it.isNotBlank() }
                ?: if (isHakuna) MovieBoxDirectClient.DEFAULT_REFERER else null
            if (!ref.isNullOrBlank()) {
                reqBuilder.header("Referer", ref)
            }
            stream.headers.forEach { (k, v) ->
                if (!k.equals("User-Agent", ignoreCase = true) &&
                    !k.equals("Referer", ignoreCase = true) &&
                    !k.equals("Origin", ignoreCase = true) &&
                    v.isNotBlank()
                ) {
                    reqBuilder.header(k, v)
                }
            }
            reqBuilder.get().build()
        } catch (_: Exception) {
            val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
            recordFailure(url, null)
            return ProbeOutcome(stream, ok = false, httpCode = 0, latencyMs = elapsed, rankIndex = rankIndex)
        }

        return suspendCancellableCoroutine { cont ->
            val call = probeClient.newCall(request)
            // Real cancellation: abort the in-flight socket as soon as a winner is chosen or the
            // coroutine is cancelled, so losing probes stop immediately and never poison health
            // stats / forget a verified winner URL after the race has already ended.
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (call.isCanceled() || !cont.isActive) return
                    val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
                    recordFailure(url, null)
                    if (cont.isActive) {
                        cont.resume(
                            ProbeOutcome(
                                stream = stream,
                                ok = false,
                                httpCode = 0,
                                latencyMs = elapsed,
                                rankIndex = rankIndex
                            )
                        )
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    val outcome = try {
                        response.use { res ->
                            val code = res.code
                            val contentType = res.header("Content-Type")
                            var ok = code in 200..299
                            var bandwidthBps = 0L
                            if (ok && isAdaptive) {
                                // Validate the real manifest so HTTP 200 HTML error pages / empty playlists are skipped.
                                val body = runCatching { res.peekBody(MANIFEST_PEEK_BYTES).string() }.getOrDefault("")
                                val check = validateManifest(isHls, body, contentType)
                                ok = check.first
                                bandwidthBps = check.second
                            } else if (ok) {
                                if (contentType?.contains("text/html", ignoreCase = true) == true) {
                                    ok = false
                                }
                            }
                            val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
                            if (cont.isActive) {
                                if (ok) {
                                    recordSuccess(url, elapsed)
                                } else {
                                    recordFailure(url, code)
                                    // Only evict from FastLoadCache on definitive dead/expired/blocked status codes
                                    if (code in setOf(401, 403, 404, 410, 426, 428, 429)) {
                                        FastLoadCache.forgetUrl(url)
                                    }
                                }
                            }
                            ProbeOutcome(stream, ok, code, elapsed, rankIndex, bandwidthBps)
                        }
                    } catch (_: Exception) {
                        val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
                        if (cont.isActive) {
                            recordFailure(url, null)
                        }
                        ProbeOutcome(stream, ok = false, httpCode = 0, latencyMs = elapsed, rankIndex = rankIndex)
                    }
                    if (cont.isActive) {
                        cont.resume(outcome)
                    }
                }
            })
        }
    }

    private fun validateManifest(isHls: Boolean, body: String, contentType: String?): Pair<Boolean, Long> {
        if (contentType?.contains("text/html", ignoreCase = true) == true) return false to 0L
        val trimmed = body.trimStart('\uFEFF', ' ', '\r', '\n', '\t')
        if (trimmed.isEmpty()) return false to 0L
        if (isHls) {
            if (trimmed.startsWith("<")) return false to 0L
            if (!trimmed.contains("#EXTM3U")) return false to 0L
            val lower = trimmed.lowercase()
            if (lower.contains("<html") || lower.contains("<!doctype html")) return false to 0L
            val hasStreamInf = trimmed.contains("#EXT-X-STREAM-INF")
            val hasMediaTag = trimmed.contains("#EXTINF") ||
                trimmed.contains("#EXT-X-TARGETDURATION") ||
                trimmed.contains("#EXT-X-MEDIA-SEQUENCE") ||
                trimmed.contains("#EXT-X-PLAYLIST-TYPE") ||
                trimmed.contains("#EXT-X-ENDLIST") ||
                trimmed.contains("#EXT-X-MAP") ||
                trimmed.contains("#EXT-X-KEY")
            if (!hasStreamInf && !hasMediaTag) return false to 0L
            if (hasStreamInf) {
                val hasVariantUri = trimmed.lineSequence().any { line ->
                    val t = line.trim()
                    t.isNotEmpty() && !t.startsWith("#")
                }
                if (!hasVariantUri) return false to 0L
            }
            val bandwidth = if (hasStreamInf) {
                HLS_BANDWIDTH_REGEX.findAll(trimmed)
                    .mapNotNull { it.groupValues.getOrNull(1)?.toLongOrNull() }
                    .maxOrNull() ?: 0L
            } else {
                0L
            }
            return true to bandwidth
        }
        // DASH / other adaptive XML manifest
        if (trimmed.startsWith("<")) {
            val lower = trimmed.lowercase()
            val validDash = lower.contains("<mpd") && !lower.contains("<html")
            return validDash to 0L
        }
        return false to 0L
    }
}
