package com.example.data.remote

import android.util.Base64
import android.util.Log
import com.example.data.model.AdultContentFilter
import com.example.data.model.ApiStatusInfo
import com.example.data.model.CaptionTrack
import com.example.data.model.CategoryPurityFilter
import com.example.data.model.CommentItem
import com.example.data.model.DubOption
import com.example.data.model.EpisodeInfo
import com.example.data.model.FilterOptions
import com.example.data.model.HomeFeed
import com.example.data.model.HomeSection
import com.example.data.model.MainstreamRegionFilter
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.ReelItem
import com.example.data.model.SeasonInfo
import com.example.data.model.SportsMatch
import com.example.data.model.StreamOption
import com.example.data.model.deduplicateByCanonicalTitle
import com.example.data.model.isUnreleasedOrUpcoming
import com.example.data.model.releaseDateSortKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Direct MovieBox + Sports API engine with sticky fastest-host selection, 4-host failover,
 * warm HTTP/2 connection pooling, MD5 X-Client-Token signing, and Bangladesh geo headers.
 */
class MovieBoxDirectClient {

    companion object {
        private const val TAG = "MovieBoxDirect"

        val PRIMARY_HOSTS = listOf(
            "https://movieboxhd.net",
            "https://moviebox01.com",
            "https://themoviebox.xyz",
            "https://h5-api.aoneroom.com",
            "https://movie-box.co"
        )

        // Signed Mobile BFF hosts (replacement for legacy H5 Web API)
        val MOBILE_HOSTS = listOf(
            "https://api6.aoneroom.com",
            "https://api5.aoneroom.com",
            "https://api4.aoneroom.com",
            "https://api4sg.aoneroom.com",
            "https://api3.aoneroom.com",
            "https://api.inmoviebox.com"
        )

        const val SPORTS_HOST = "https://h5-sport-api.aoneroom.com"

        const val CHROME_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        const val MOBILE_USER_AGENT =
            "com.community.oneroom/50020117 (Linux; U; Android 12; en_US; 2201117TG; Build/S1B.220414.015; Cronet/135.0.7012.3)"

        const val SIGNED_STREAM_REFERER = "https://sportslive.wine/"

        private const val MOBILE_SIGNING_KEY_B64 = "76iRl07s0xSN9jqmEWAt79EBJZulIQIsV64FZr2O"
        private const val MOBILE_CLIENT_CERT = "03d4b741632d136bc23e2de4c6adcdb7712f1980b619c183221801730bbd0410"
        private const val MOBILE_VERSION_NAME = "4.0.01.0813.03"
        private const val MOBILE_VERSION_CODE = 50020117
        private const val MOBILE_PACKAGE_NAME = "com.community.oneroom"

        // Verified primary playback Referer (movie-box.co triggers CDN HTTP 429; movieboxhd/moviebox01/themoviebox return HTTP 206)
        const val DEFAULT_REFERER = "https://movieboxhd.net/"

        // Verified whitelisted Referers accepted by hakunaymatata.com / Tengine video CDN (returns HTTP 206)
        val WHITELISTED_STREAM_REFERERS = listOf(
            "https://movieboxhd.net/",
            "https://moviebox01.com/",
            "https://themoviebox.xyz/",
            "https://123movienow.cc/"
        )

        // Verified global EdgeNext POP IPs for *.hakunaymatata.com (all serve valid TLS + HTTP 206 video/mp4)
        val EDGENEXT_FALLBACK_POPS = listOf(
            "103.137.168.117", // Singapore
            "154.85.94.28",    // US
            "103.120.202.253", // Bangladesh / South Asia
            "148.222.161.58",  // Japan
            "156.238.128.62"   // Taiwan / APAC
        )

        // Full browser <video> request headers matching real Chrome playback requests
        val CHROME_VIDEO_HEADERS = linkedMapOf(
            "Accept" to "*/*",
            "Accept-Language" to "en-US,en;q=0.9",
            "Sec-Fetch-Dest" to "video",
            "Sec-Fetch-Mode" to "no-cors",
            "Sec-Fetch-Site" to "cross-site",
            "sec-ch-ua" to "\"Google Chrome\";v=\"131\", \"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\"",
            "sec-ch-ua-mobile" to "?0",
            "sec-ch-ua-platform" to "\"Windows\""
        )

        /**
         * Primary CDN DNS: uses fast system resolution without wasting time on NXDOMAIN .w.cdngslb.com
         * lookups for bcdnxw/bcdnw, while still preferring Alibaba Cloud GSLB for valiw when needed.
         */
        val TENGINE_CDN_DNS: Dns = CineNovaNetworkEngine.dohDns

        /**
         * Alternate global EdgeNext POP DNS: routes *.hakunaymatata.com through verified SG/US/BD/JP
         * EdgeNext POPs (preserving exact TLS SNI, Host header, and signed URL) when the local POP
         * returns HTTP 426/429.
         */
        val EDGE_POP_FALLBACK_DNS: Dns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                if (hostname.endsWith(".hakunaymatata.com", ignoreCase = true) &&
                    !hostname.startsWith("valiw.", ignoreCase = true) &&
                    !hostname.startsWith("cacdn.", ignoreCase = true) &&
                    !hostname.startsWith("sbcdnw.", ignoreCase = true)
                ) {
                    val popAddrs = EDGENEXT_FALLBACK_POPS.mapNotNull { ip ->
                        runCatching { InetAddress.getByName(ip) }.getOrNull()
                    }
                    if (popAddrs.isNotEmpty()) return popAddrs
                }
                return CineNovaNetworkEngine.dohDns.lookup(hostname)
            }
        }

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun buildDetailReferer(subjectId: String, detailPath: String): String {
            val cleanPath = detailPath.trim().trimStart('/').ifBlank { "movie" }
            return if (subjectId.isNotBlank()) {
                "https://movieboxhd.net/movies/$cleanPath?id=$subjectId"
            } else {
                DEFAULT_REFERER
            }
        }

        fun attachPlaybackHeaders(
            streams: List<StreamOption>,
            subjectId: String,
            detailPath: String,
            preferredReferer: String = DEFAULT_REFERER
        ): List<StreamOption> {
            return streams.map { option ->
                val merged = LinkedHashMap<String, String>()
                merged["User-Agent"] = CHROME_USER_AGENT
                if (preferredReferer.isNotBlank()) {
                    merged["Referer"] = preferredReferer
                }
                merged.putAll(CHROME_VIDEO_HEADERS)
                option.headers.forEach { (k, v) ->
                    // Never send unsolicited Origin or blocked referers on <video> GET requests (triggers CDN 429/426/403)
                    val isBlockedRef = k.equals("Referer", ignoreCase = true) && (
                        v.contains("fmoviesunblocked", ignoreCase = true) ||
                            v.contains("aoneroom.com", ignoreCase = true) ||
                            v.contains("moviebox.ph", ignoreCase = true) ||
                            v.contains("movie-box.co", ignoreCase = true)
                        )
                    if (!k.equals("Origin", ignoreCase = true) && !isBlockedRef && v.isNotBlank()) {
                        merged[k] = v
                    }
                }
                option.copy(headers = merged)
            }
        }

        fun cleanSearchTitle(rawTitle: String): String {
            return rawTitle
                .replace(Regex("\\[[^\\]]*]"), " ")
                .replace(Regex("\\(\\d{4}\\)"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun cleanDubBaseTitle(rawTitle: String): String {
            return rawTitle
                .replace(Regex("""\[[^\]]*]"""), " ")
                .replace(Regex("""\([^)]*\)"""), " ")
                .replace(Regex("""(?i)\b(?:season|s)\s*\d+(?:\s*[-–to]+\s*(?:season|s)?\s*\d+)?\b"""), " ")
                .replace(Regex("""(?i)\b(?:english|hindi|bengali|bangla|tamil|telugu|japanese|korean|dual|multi)\s*(?:dub(?:bed)?|sub(?:bed)?|audio)?\s*$"""), " ")
                .replace(Regex("""(?i)\b(?:dubbed|subbed|dub|sub|tv)\s*$"""), " ")
                .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .lowercase()
        }
    }

    @Volatile
    private var preferredHostIndex: Int = 0

    @Volatile
    private var sessionBearerToken: String = ""

    @Volatile
    private var mobileBearerToken: String = ""

    @Volatile
    private var preferredMobileHostIndex: Int = 0

    private val mobileTokenMutex = Mutex()

    @Volatile
    private var playV2Required: Boolean = false

    private fun randomBdIp(): String {
        // 100% verified Bangladesh ISP /24 subnets (Carnival, AmberIT, Link3, DhakaCom, BTCL, Teletalk, Race, XeonBD)
        val subnets = listOf(
            "103.106.238", "103.106.239",
            "118.179.100", "118.179.200",
            "27.147.140", "27.147.200",
            "202.4.96", "202.4.112",
            "114.130.144", "114.130.156",
            "103.230.104", "103.230.106",
            "45.114.84", "45.114.85",
            "103.108.140"
        )
        val sub = subnets.random()
        val d = kotlin.random.Random.nextInt(2, 254)
        return "$sub.$d"
    }

    private fun randomInIp(): String {
        val prefixes = listOf("103.21", "106.51", "49.36", "117.200", "122.161")
        val p = prefixes.random()
        val c = kotlin.random.Random.nextInt(1, 254)
        val d = kotlin.random.Random.nextInt(2, 254)
        return "$p.$c.$d"
    }

    /**
     * BD-Safe region resolver:
     *  - Bangladesh (Asia/Dhaka or locale BD) or unknown -> locked "BD" with rotating BD IP (avoids shared LIMIT_EXCEED!)
     *  - India (Asia/Kolkata/Calcutta or locale IN) -> "IN" with rotating IN IP
     *  - All other countries (SG, US, UK, UAE, MY, etc.) -> "GLOBAL" using real IP + device timezone
     */
    private fun resolveClientGeo(): Pair<String, String?> {
        val tz = runCatching { java.util.TimeZone.getDefault().id }.getOrDefault("Asia/Dhaka")
        val country = runCatching { java.util.Locale.getDefault().country.uppercase() }.getOrDefault("BD")
        return when {
            tz.equals("Asia/Dhaka", ignoreCase = true) || country == "BD" -> "Asia/Dhaka" to randomBdIp()
            tz.equals("Asia/Kolkata", ignoreCase = true) || tz.equals("Asia/Calcutta", ignoreCase = true) || country == "IN" -> "Asia/Kolkata" to randomInIp()
            else -> tz.ifBlank { "UTC" } to null
        }
    }

    private val probedSeasonsCache = ConcurrentHashMap<String, List<SeasonInfo>>()
    private val dubsCache = ConcurrentHashMap<String, List<DubOption>>()

    private val memberRightsMutex = Mutex()

    @Volatile
    private var memberRightsCache: JSONObject? = null

    fun rotatePreferredHost() {
        preferredHostIndex = (preferredHostIndex + 1) % PRIMARY_HOSTS.size
    }

    private fun captureSessionToken(res: okhttp3.Response) {
        val xUser = res.header("x-user").orEmpty()
        if (xUser.isNotBlank()) {
            val tok = runCatching { JSONObject(xUser).optString("token") }.getOrDefault("")
            if (tok.isNotBlank()) {
                sessionBearerToken = tok
                return
            }
        }
        val cookies = res.headers("Set-Cookie")
        for (c in cookies) {
            val match = Regex("""(?:^|;\s*)token=([^;]+)""").find(c)
            val tok = match?.groupValues?.getOrNull(1).orEmpty()
            if (tok.isNotBlank()) {
                sessionBearerToken = tok
                return
            }
        }
    }

    private suspend fun bootstrapSessionToken(lang: String = "en") = withContext(Dispatchers.IO) {
        val hostList = orderedHosts()
        val won = CompletableDeferred<Boolean>()
        supervisorScope {
            val jobs = hostList.take(3).map { (hostIdx, host) ->
                launch(Dispatchers.IO) {
                    try {
                        val req = Request.Builder()
                            .url("$host/wefeed-h5api-bff/subject/everyone-search")
                            .header("User-Agent", CHROME_USER_AGENT)
                            .header("Accept", "application/json")
                            .header("Referer", "$host/")
                            .header("Origin", host)
                            .header("X-Client-Info", """{"timezone":"Asia/Dhaka"}""")
                            .header("X-Vip-Restrict", "0")
                            .header("X-No-High-Risk-Restrict", "1")
                            .header("X-Request-Lang", lang.ifBlank { "en" })
                            .header("X-Client-Token", generateClientToken())
                            .header("X-Forwarded-For", randomBdIp())
                            .header("X-Real-IP", randomBdIp())
                            .get()
                            .build()
                        httpClient.newCall(req).execute().use { res ->
                            captureSessionToken(res)
                            if (sessionBearerToken.isNotBlank()) {
                                preferredHostIndex = hostIdx
                                won.complete(true)
                            }
                        }
                    } catch (e: Exception) {
                        Log.d(TAG, "Session bootstrap failed on $host: ${e.message}")
                    }
                }
            }
            launch {
                jobs.forEach { it.join() }
                if (!won.isCompleted) won.complete(false)
            }
            won.await()
            jobs.forEach { it.cancel() }
        }
    }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(CineNovaNetworkEngine.sharedConnectionPool)
        .dns(CineNovaNetworkEngine.dohDns)
        .connectTimeout(4500, TimeUnit.MILLISECONDS)
        .readTimeout(9000, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    fun generateClientToken(clockOffsetSec: Long = 0L): String {
        val ts = (System.currentTimeMillis() / 1000L) + clockOffsetSec
        val reversed = ts.toString().reversed()
        val digest = MessageDigest.getInstance("MD5")
            .digest(reversed.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$ts,$digest"
    }

    private fun orderedHosts(): List<Pair<Int, String>> {
        val start = preferredHostIndex.coerceIn(0, PRIMARY_HOSTS.lastIndex)
        val rotated = buildList {
            for (offset in PRIMARY_HOSTS.indices) {
                val idx = (start + offset) % PRIMARY_HOSTS.size
                add(idx to PRIMARY_HOSTS[idx])
            }
        }
        return rotated.sortedByDescending { (_, host) -> ServerHealthScorer.getScore(host) }
    }

    private fun orderedMobileHosts(): List<Pair<Int, String>> {
        val start = preferredMobileHostIndex.coerceIn(0, MOBILE_HOSTS.lastIndex)
        return buildList {
            for (offset in MOBILE_HOSTS.indices) {
                val idx = (start + offset) % MOBILE_HOSTS.size
                add(idx to MOBILE_HOSTS[idx])
            }
        }
    }

    private fun md5Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun valueAfter(source: String, key: String, delimiter: Char): String? {
        val at = source.indexOf(key)
        if (at < 0) return null
        val start = at + key.length
        val end = source.indexOf(delimiter, start)
        return if (end < 0) source.substring(start) else source.substring(start, end)
    }

    /**
     * Matches the live-verified mobile gateway canonical URL:
     * path + "?" + sorted(decoded query key/value pairs).
     */
    private fun canonicalPathAndQuery(url: okhttp3.HttpUrl): String {
        val path = url.encodedPath.ifBlank { "/" }
        val rawQuery = url.encodedQuery ?: return path
        val pairs = rawQuery.split('&').filter { it.isNotEmpty() }.map { part ->
            val idx = part.indexOf('=')
            val rawKey = if (idx >= 0) part.substring(0, idx) else part
            val rawValue = if (idx >= 0) part.substring(idx + 1) else ""
            val key = runCatching { URLDecoder.decode(rawKey, "UTF-8") }.getOrDefault(rawKey)
            val value = runCatching { URLDecoder.decode(rawValue, "UTF-8") }.getOrDefault(rawValue)
            key to value
        }.sortedBy { it.first }
        if (pairs.isEmpty()) return path
        return path + "?" + pairs.joinToString("&") { "${it.first}=${it.second}" }
    }

    private fun mobileSignature(method: String, url: okhttp3.HttpUrl, body: String?, ts: Long): String {
        val bodyBytes = body?.toByteArray(Charsets.UTF_8)
        val bodyLen = bodyBytes?.size?.toString().orEmpty()
        val bodyHash = if (bodyBytes != null) {
            md5Hex(bodyBytes.copyOfRange(0, minOf(bodyBytes.size, 102400)))
        } else {
            ""
        }
        val canonical = buildString {
            append(method.uppercase()).append('\n')
            append("application/json").append('\n')
            append("application/json").append('\n')
            append(bodyLen).append('\n')
            append(ts).append('\n')
            append(bodyHash).append('\n')
            append(canonicalPathAndQuery(url))
        }
        val key = Base64.decode(MOBILE_SIGNING_KEY_B64, Base64.DEFAULT)
        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(key, "HmacMD5"))
        val digest = Base64.encodeToString(mac.doFinal(canonical.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        return "$ts|2|$digest"
    }

    private fun buildMobileRequest(
        url: okhttp3.HttpUrl,
        method: String,
        body: String?,
        token: String
    ): Request {
        val ts = System.currentTimeMillis()
        val reversedTs = ts.toString().reversed()
        val clientToken = "$ts,${md5Hex(reversedTs.toByteArray(Charsets.UTF_8))}"
        val rand = kotlin.random.Random.nextInt(0, 1000)
        val stamp = "${ts / 1000}${(ts % 1000).toString().padStart(3, '0')}000$rand"
        val buildTag = "$stamp.${md5Hex((MOBILE_CLIENT_CERT + "oneroom" + stamp).toByteArray(Charsets.UTF_8))}"
        val info = JSONObject().apply {
            put("package_name", MOBILE_PACKAGE_NAME)
            put("version_name", MOBILE_VERSION_NAME)
            put("version_code", MOBILE_VERSION_CODE)
            put("os", "android")
            put("os_version", "12")
            put("install_ch", "ps")
            put("device_id", java.util.UUID.randomUUID().toString().replace("-", ""))
            put("install_store", "ps")
            put("gaid", "12345678-1234-1234-1234-123456789012")
            put("brand", "Redmi")
            put("model", "2201117TG")
            put("system_language", "en")
            put("net", "NETWORK_WIFI")
            put("region", "US")
            put("timezone", "Asia/Dhaka")
            put("sp_code", "40401")
            put("X-Play-Mode", "2")
            put("X-Client-Build", buildTag)
        }
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", MOBILE_USER_AGENT)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("Connection", "keep-alive")
            .header("x-client-token", clientToken)
            .header("x-tr-signature", mobileSignature(method, url, body, ts))
            .header("x-client-build", buildTag)
            .header("x-client-info", info.toString())
            .header("x-client-status", "0")
            .header("x-forwarded-for", "103.108.140.23")
        if (token.isNotBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        if (method.equals("POST", ignoreCase = true)) {
            builder.post((body ?: "{}").toRequestBody(JSON_MEDIA_TYPE))
        } else {
            builder.get()
        }
        return builder.build()
    }

    private suspend fun fetchMobileToken(): String {
        for ((idx, host) in orderedMobileHosts()) {
            try {
                val url = "$host/wefeed-mobile-bff/user-api/visitor-login".toHttpUrl()
                val req = buildMobileRequest(url, "POST", "{}", "")
                httpClient.newCall(req).execute().use { res ->
                    val body = res.body?.string().orEmpty()
                    if (res.isSuccessful) {
                        val token = runCatching {
                            JSONObject(body).optJSONObject("data")?.optString("token").orEmpty()
                        }.getOrDefault("")
                        if (token.isNotBlank()) {
                            preferredMobileHostIndex = idx
                            return token
                        }
                    }
                    Log.d(TAG, "Mobile visitor-login failed on $host: HTTP ${res.code}")
                }
            } catch (e: Exception) {
                Log.d(TAG, "Mobile visitor-login failed on $host: ${e.message}")
            }
        }
        return ""
    }

    private suspend fun ensureMobileToken(force: Boolean = false) {
        if (!force && mobileBearerToken.isNotBlank()) return
        mobileTokenMutex.withLock {
            if (!force && mobileBearerToken.isNotBlank()) return@withLock
            val token = fetchMobileToken()
            if (token.isNotBlank()) {
                mobileBearerToken = token
            } else if (force) {
                mobileBearerToken = ""
            }
        }
    }

    private suspend fun mobileRequest(
        path: String,
        queryParams: Map<String, String> = emptyMap(),
        method: String = "GET",
        jsonBody: JSONObject? = null
    ): Pair<String, Long> = withContext(Dispatchers.IO) {
        if (mobileBearerToken.isBlank()) {
            runCatching { ensureMobileToken() }
        }
        val methodUpper = method.uppercase()
        val bodyStr = if (methodUpper == "POST") (jsonBody ?: JSONObject()).toString() else null
        var lastError: Exception? = null
        var refreshedToken = false

        for ((hostIdx, host) in orderedMobileHosts()) {
            val url = try {
                val builder = (host + path).toHttpUrl().newBuilder()
                queryParams.forEach { (k, v) ->
                    if (v.isNotBlank()) builder.addQueryParameter(k, v)
                }
                builder.build()
            } catch (e: Exception) {
                lastError = e
                continue
            }

            var attempt = 0
            while (attempt < 2) {
                attempt++
                val started = System.currentTimeMillis()
                try {
                    val req = buildMobileRequest(url, methodUpper, bodyStr, mobileBearerToken)
                    var hit: Pair<String, Long>? = null
                    var retryForToken = false
                    httpClient.newCall(req).execute().use { res ->
                        val latency = System.currentTimeMillis() - started
                        val body = res.body?.string().orEmpty()
                        val parsed = runCatching { JSONObject(body) }.getOrNull()
                        if (res.isSuccessful && body.isNotBlank() && parsed != null &&
                            (parsed.optInt("code", -1) == 0 || parsed.has("data"))
                        ) {
                            if (hostIdx in MOBILE_HOSTS.indices) preferredMobileHostIndex = hostIdx
                            hit = body to latency
                            return@use
                        }
                        val tokenIssue = res.code == 401 ||
                            body.contains("invalid token", ignoreCase = true) ||
                            body.contains("token expired", ignoreCase = true) ||
                            body.contains("TOKEN_INVALID", ignoreCase = true) ||
                            body.contains("UNAUTHORIZED", ignoreCase = true)
                        if (tokenIssue) {
                            retryForToken = true
                        } else {
                            if (res.code == 403 && body.contains("PLAY_V2_REQUIRED", ignoreCase = true)) {
                                playV2Required = true
                            }
                            lastError = IOException("Mobile host $host returned HTTP ${res.code}")
                        }
                    }
                    val result = hit
                    if (result != null) return@withContext result
                    if (retryForToken) {
                        if (!refreshedToken) {
                            refreshedToken = true
                            ensureMobileToken(force = true)
                            if (mobileBearerToken.isNotBlank()) continue
                        }
                        lastError = IOException("Mobile token rejected by $host")
                        break
                    }
                    break
                } catch (e: Exception) {
                    lastError = e
                    Log.d(TAG, "Mobile host $host failed for $path: ${e.message}")
                    break
                }
            }
        }
        throw lastError ?: IOException("All MovieBox mobile hosts failed for $path")
    }

    private fun currentMobileHostParam(): String =
        MOBILE_HOSTS[preferredMobileHostIndex.coerceIn(0, MOBILE_HOSTS.lastIndex)]
            .removePrefix("https://")
            .removePrefix("http://")

    private suspend fun mobileDataOrNull(
        path: String,
        queryParams: Map<String, String> = emptyMap(),
        method: String = "GET",
        jsonBody: JSONObject? = null
    ): JSONObject? = runCatching {
        val (body, _) = mobileRequest(
            path = path,
            queryParams = queryParams,
            method = method,
            jsonBody = jsonBody
        )
        JSONObject(body).optJSONObject("data")
    }.getOrNull()

    /**
     * Fetches the MovieBox VIP feature/rights map (basic, pro, features) from the signed mobile API.
     */
    suspend fun getAllMemberRights(forceRefresh: Boolean = false): JSONObject? {
        if (!forceRefresh) memberRightsCache?.let { return it }
        return memberRightsMutex.withLock {
            if (!forceRefresh) memberRightsCache?.let { return@withLock it }
            val rights = mobileDataOrNull(
                path = "/wefeed-mobile-bff/vip/all-member-rights",
                queryParams = mapOf("host" to currentMobileHostParam())
            )?.optJSONObject("rightsMap")
            if (rights != null) memberRightsCache = rights
            rights
        }
    }

    /**
     * Non-destructive VIP entitlement check. Returns null if the endpoint fails.
     * Watch gating uses key=subject_watch / property=free_watch_count.
     * Download gating uses key=subject_download / property=free_download_count and resolution.
     */
    suspend fun checkVipAccess(
        subjectId: String,
        entitlementKey: String = "subject_watch",
        entitlementProperty: String = "free_watch_count",
        se: Int? = null,
        ep: Int? = null,
        eps: List<Int>? = null,
        resolution: Int? = null,
        verifyValue: String? = null
    ): Boolean? {
        if (subjectId.isBlank()) return null
        val payload = JSONObject().apply {
            put("subjectId", subjectId)
            put("entitlementKey", entitlementKey)
            put("entitlementProperty", entitlementProperty)
            if (!verifyValue.isNullOrBlank()) put("verifyValue", verifyValue)
            se?.let { put("se", it) }
            ep?.let { put("ep", it) }
            if (!eps.isNullOrEmpty()) {
                put("eps", org.json.JSONArray().apply { eps.forEach { put(it) } })
            }
            resolution?.let { put("resolution", it) }
        }
        val data = mobileDataOrNull(
            path = "/wefeed-mobile-bff/vip/check-access",
            queryParams = mapOf("host" to currentMobileHostParam()),
            method = "POST",
            jsonBody = payload
        ) ?: return null
        return data.optBoolean("hasAccess", false)
    }

    /**
     * Consumes one VIP/free entitlement unit. Callers should only invoke this after a download
     * succeeds, since this mutates the account's remaining free download count.
     */
    suspend fun consumeVipEntitlement(
        subjectId: String,
        entitlementKey: String = "subject_download",
        entitlementProperty: String = "free_download_count",
        count: Int? = 1
    ): Pair<Boolean, Int?>? {
        if (subjectId.isBlank()) return null
        val payload = JSONObject().apply {
            put("subjectId", subjectId)
            put("entitlementKey", entitlementKey)
            put("entitlementProperty", entitlementProperty)
            count?.let { put("count", it) }
        }
        val data = mobileDataOrNull(
            path = "/wefeed-mobile-bff/vip/entitlement-consume",
            queryParams = mapOf("host" to currentMobileHostParam()),
            method = "POST",
            jsonBody = payload
        ) ?: return null
        val success = data.optBoolean("success", false)
        val remaining = if (data.has("remaining")) data.optInt("remaining") else null
        return success to remaining
    }

    private suspend fun fetchMobileResourceStreams(
        subjectId: String,
        detailPath: String,
        se: Int,
        ep: Int,
        resolution: Int
    ): Pair<List<StreamOption>, List<CaptionTrack>>? {
        if (subjectId.isBlank()) return null
        val query = LinkedHashMap<String, String>().apply {
            put("host", currentMobileHostParam())
            put("subjectId", subjectId)
            put("page", "1")
            put("perPage", "20")
            put("all", "1")
            put("startPosition", "1")
            put("endPosition", "1")
            put("pagerMode", "2")
            put("resolution", resolution.toString())
            if (se > 0 || ep > 0) {
                val epNum = ep.coerceAtLeast(1)
                put("se", se.coerceAtLeast(0).toString())
                put("epFrom", epNum.toString())
                put("epTo", epNum.toString())
            }
            put("isVip", "true")
        }
        return runCatching {
            val (body, _) = mobileRequest(
                path = "/wefeed-mobile-bff/subject-api/resource/v2",
                queryParams = query
            )
            val (raw, caps) = CinePulseJsonParser.parseStreams(body)
            attachPlaybackHeaders(raw, subjectId, detailPath) to caps
        }.getOrNull()
    }

    /**
     * Lists direct download/stream resources from signed mobile resource/v2.
     * Locked HD rows are omitted by the upstream as empty links for guest tokens.
     */
    suspend fun getMobileResourceStreams(
        subjectId: String,
        detailPath: String = "movie",
        se: Int = 0,
        ep: Int = 0,
        resolution: Int = 480
    ): Pair<List<StreamOption>, List<CaptionTrack>> {
        val cleanPath = detailPath.trim().trimStart('/').ifBlank { "movie" }
        return fetchMobileResourceStreams(subjectId, cleanPath, se, ep, resolution)
            ?: (emptyList<StreamOption>() to emptyList())
    }

    /**
     * Resolves mobile resources through VIP check-access. If HD is not permitted it falls back
     * to the free 480p tier. Set consumeOnSuccess only when the caller actually downloads a file.
     */
    suspend fun getVipGatedDownloadStreams(
        subjectId: String,
        detailPath: String = "movie",
        se: Int = 0,
        ep: Int = 0,
        preferredResolution: Int = 1080,
        consumeOnSuccess: Boolean = false
    ): Pair<List<StreamOption>, List<CaptionTrack>> {
        val cleanPath = detailPath.trim().trimStart('/').ifBlank { "movie" }
        val seArg = se.takeIf { it > 0 }
        val epArg = ep.takeIf { it > 0 }
        val canUsePreferred = checkVipAccess(
            subjectId = subjectId,
            entitlementKey = "subject_download",
            entitlementProperty = "free_download_count",
            se = seArg,
            ep = epArg,
            resolution = preferredResolution
        ) == true
        val resolution = if (canUsePreferred || preferredResolution <= 480) {
            preferredResolution
        } else {
            480
        }
        val result = fetchMobileResourceStreams(subjectId, cleanPath, se, ep, resolution)
            ?: return emptyList<StreamOption>() to emptyList()
        if (consumeOnSuccess && result.first.isNotEmpty()) {
            consumeVipEntitlement(subjectId = subjectId, count = 1)
        }
        return result
    }

    private suspend fun mbRequest(
        path: String,
        queryParams: Map<String, String> = emptyMap(),
        method: String = "GET",
        jsonBody: JSONObject? = null,
        lang: String = "en",
        referer: String = DEFAULT_REFERER,
        sports: Boolean = false,
        useRealIp: Boolean = false,
        requireBearer: Boolean = false,
        customHosts: List<String>? = null,
        forceBdGeo: Boolean = false,
        acceptPayload: ((JSONObject) -> Boolean)? = null
    ): Pair<String, Long> = withContext(Dispatchers.IO) {
        if (requireBearer && !sports && sessionBearerToken.isBlank()) {
            bootstrapSessionToken(lang)
        }

        val hosts = when {
            customHosts != null -> customHosts.mapIndexed { idx, h -> idx to h }
            sports -> listOf(0 to SPORTS_HOST)
            else -> orderedHosts()
        }
        var lastError: Exception? = null
        var retriedTokenRefresh = false
        val terminalNotFound = AtomicBoolean(false)

        fun buildReq(host: String): Request {
            val urlBuilder = (host + path).toHttpUrl().newBuilder()
            queryParams.forEach { (k, v) ->
                if (v.isNotBlank()) urlBuilder.addQueryParameter(k, v)
            }

            val (clientTz, clientGeoIp) = if (forceBdGeo) {
                "Asia/Dhaka" to randomBdIp()
            } else {
                resolveClientGeo()
            }
            val hostMatchedReferer = if (referer.startsWith("https://")) {
                runCatching {
                    val u = referer.toHttpUrl()
                    val base = host.toHttpUrl()
                    u.newBuilder().scheme(base.scheme).host(base.host).build().toString()
                }.getOrDefault("$host/")
            } else "$host/"
            val reqBuilder = Request.Builder()
                .url(urlBuilder.build())
                .header("User-Agent", CHROME_USER_AGENT)
                .header("Accept", "application/json")
                .header("Referer", hostMatchedReferer)
                .header("Origin", host)
                .header("X-Client-Info", """{"timezone":"$clientTz"}""")
                .header("X-Vip-Restrict", "0")
                .header("X-No-High-Risk-Restrict", "1")
                .header("X-Request-Lang", lang.ifBlank { "en" })

            val bearer = sessionBearerToken
            if (!sports && bearer.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $bearer")
            } else {
                reqBuilder.header("X-Client-Token", generateClientToken())
            }

            if (!useRealIp && clientGeoIp != null) {
                reqBuilder
                    .header("X-Forwarded-For", clientGeoIp)
                    .header("X-Real-IP", clientGeoIp)
            }

            if (method.equals("POST", ignoreCase = true)) {
                val payload = (jsonBody ?: JSONObject()).toString()
                reqBuilder.post(payload.toRequestBody(JSON_MEDIA_TYPE))
            } else {
                reqBuilder.get()
            }
            return reqBuilder.build()
        }

        suspend fun tryHost(hostIdx: Int, host: String): Pair<String, Long>? {
            try {
                var attempt = 0
                while (attempt < 2) {
                    attempt++
                    val start = System.currentTimeMillis()
                    var shouldRetryWithFreshToken = false
                    var hit: Pair<String, Long>? = null
                    httpClient.newCall(buildReq(host)).execute().use { res ->
                        val latency = System.currentTimeMillis() - start
                        captureSessionToken(res)
                        val body = res.body?.string().orEmpty()
                        if (!res.isSuccessful || body.isBlank()) {
                            val tokenRejected = !sports &&
                                res.code in setOf(400, 401) &&
                                body.contains("invalid token", ignoreCase = true)
                            val limitExceeded = !sports &&
                                res.code == 400 &&
                                body.contains("LIMIT_EXCEED", ignoreCase = true)
                            if (tokenRejected && !retriedTokenRefresh) {
                                retriedTokenRefresh = true
                                sessionBearerToken = ""
                                shouldRetryWithFreshToken = true
                            } else if (limitExceeded && attempt < 2) {
                                // Shared/NAT IP hit daily download quota — rotate immediately on retry
                                lastError = IOException("Host $host hit LIMIT_EXCEED (rotating IP)")
                            } else {
                                // Do NOT abort failover on a single mirror's 403 PLAY_V2_REQUIRED or 404 TARGET_NOT_FOUND —
                                // movieboxhd.net / moviebox01.com / themoviebox.xyz still serve HTTP 200 with 1080p & full seasons!
                                lastError = IOException("Host $host returned HTTP ${res.code}")
                                if (path.contains("/subject/play")) {
                                    Log.w(TAG, "PLAY fail on $host HTTP=${res.code} body=${body.take(180)}")
                                }
                            }
                            return@use
                        }
                        val parsed = runCatching { JSONObject(body) }.getOrNull()
                        val validPayload = parsed != null && (parsed.optInt("code", -1) == 0 || parsed.has("data"))
                        val accepted = validPayload && (acceptPayload == null || acceptPayload(parsed!!))
                        if (accepted) {
                            if (!sports && customHosts == null) preferredHostIndex = hostIdx
                            hit = body to latency
                        } else if (validPayload) {
                            if (path.contains("/subject/play")) {
                                val d = parsed?.optJSONObject("data")
                                Log.w(
                                    TAG,
                                    "PLAY empty on $host code=${parsed?.optInt("code", -1)} " +
                                        "msg=${parsed?.optString("message").orEmpty().take(80)} " +
                                        "hasRes=${d?.optBoolean("hasResource", false)} " +
                                        "keys=${d?.keys()?.asSequence()?.toList()?.take(10)}"
                                )
                            }
                            lastError = IOException("Host $host returned empty payload for $path")
                        } else {
                            if (path.contains("/subject/play")) {
                                Log.w(TAG, "PLAY unexpected on $host body=${body.take(180)}")
                            }
                            lastError = IOException("Host $host returned unexpected payload")
                        }
                    }
                    if (hit != null) return hit
                    if (shouldRetryWithFreshToken) {
                        bootstrapSessionToken(lang)
                        if (sessionBearerToken.isBlank()) break
                    } else {
                        break
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "MovieBox host $host failed for $path: ${e.message}")
                lastError = e
            }
            return null
        }

        // Hedged fastest-mirror race: tries primary host immediately; wakes backup mirror right away
        // if primary fails/returns empty, or after 1200ms if primary is slow.
        if (hosts.size >= 2) {
            val winner = CompletableDeferred<Pair<String, Long>?>()
            val primaryDone = CompletableDeferred<Unit>()
            val racedWinner = supervisorScope {
                val primaryJob = launch(Dispatchers.IO) {
                    val res = tryHost(hosts[0].first, hosts[0].second)
                    if (res != null) winner.complete(res)
                    primaryDone.complete(Unit)
                }
                val hedgeJob = launch(Dispatchers.IO) {
                    withTimeoutOrNull(1200L) { primaryDone.await() }
                    if (!winner.isCompleted) {
                        val res = tryHost(hosts[1].first, hosts[1].second)
                        if (res != null) winner.complete(res)
                    }
                }
                val watcher = launch {
                    primaryJob.join()
                    hedgeJob.join()
                    if (!winner.isCompleted) winner.complete(null)
                }
                val firstWin = winner.await()
                primaryJob.cancel()
                hedgeJob.cancel()
                watcher.cancel()
                firstWin
            }
            if (racedWinner != null) return@withContext racedWinner
            if (!terminalNotFound.get()) {
                for ((hostIdx, host) in hosts.drop(2)) {
                    val res = tryHost(hostIdx, host)
                    if (res != null) return@withContext res
                    if (terminalNotFound.get()) break
                }
            }
        } else {
            for ((hostIdx, host) in hosts) {
                val res = tryHost(hostIdx, host)
                if (res != null) return@withContext res
            }
        }

        throw lastError ?: IOException("All MovieBox hosts failed for $path")
    }

    private val tabOperatingCache = ConcurrentHashMap<String, Pair<List<HomeSection>, Long>>()

    suspend fun getTabOperatingSections(
        tabId: Int,
        page: Int = 1,
        lang: String = "en",
        safeMode: Boolean = true
    ): List<HomeSection> {
        val cacheKey = "$tabId:$page:$lang:$safeMode"
        val now = System.currentTimeMillis()
        tabOperatingCache[cacheKey]?.takeIf { now < it.second }?.let { return it.first }
        return runCatching {
            val (body, _) = mbRequest(
                path = "/wefeed-h5api-bff/tab-operating",
                queryParams = mapOf(
                    "tabId" to tabId.toString(),
                    "page" to page.toString()
                ),
                lang = lang,
                useRealIp = false,
                forceBdGeo = true
            )
            CinePulseJsonParser.parseHomeFeed(body, safeMode = safeMode, defaultSource = "moviebox").sections
        }.getOrDefault(emptyList()).also { sections ->
            if (sections.isNotEmpty()) {
                tabOperatingCache[cacheKey] = sections to (now + 300_000L)
            }
        }
    }

    suspend fun getHome(lang: String, safeMode: Boolean): HomeFeed = supervisorScope {
        val homeDeferred = async {
            val bdTry = runCatching {
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/home",
                    queryParams = mapOf("host" to "movieboxhd.net"),
                    lang = lang,
                    useRealIp = false,
                    forceBdGeo = true
                )
                CinePulseJsonParser.parseHomeFeed(body, safeMode, defaultSource = "moviebox")
            }.onFailure { err ->
                Log.w(TAG, "MovieBox direct /home (BD geo) failed: ${err.message}")
            }.getOrNull()
            if (bdTry != null && (bdTry.banners.isNotEmpty() || bdTry.sections.isNotEmpty())) {
                bdTry
            } else {
                // Retry once without spoofed X-Forwarded-For in case an ISP/WAF rejects it
                runCatching {
                    val (body, _) = mbRequest(
                        path = "/wefeed-h5api-bff/home",
                        queryParams = mapOf("host" to "movieboxhd.net"),
                        lang = lang,
                        useRealIp = true,
                        forceBdGeo = false
                    )
                    CinePulseJsonParser.parseHomeFeed(body, safeMode, defaultSource = "moviebox")
                }.onFailure { err ->
                    Log.w(TAG, "MovieBox direct /home (real IP fallback) failed: ${err.message}")
                }.getOrNull()
            }
        }
        // Pull MovieBox Movies tab (tabId=2) curated collections (IMDb TOP250, Box Office, Marvel, DC, Disaster, Zombies, etc.)
        val moviesTabDeferred = async {
            runCatching { getTabOperatingSections(tabId = 2, page = 1, lang = lang, safeMode = true) }
                .getOrDefault(emptyList())
        }
        val upcomingDeferred = async { runCatching { getUpcoming(1, lang, safeMode) }.getOrDefault(emptyList()) }
        val trendingDeferred = async { runCatching { getTrending(1, lang, safeMode) }.getOrDefault(emptyList()) }

        val parsed = homeDeferred.await()
        val hasPrimaryHome = parsed != null && (parsed.banners.isNotEmpty() || parsed.sections.isNotEmpty())
        val sharedDeadlineAt = System.currentTimeMillis() + if (hasPrimaryHome) 950L else 2800L
        fun remainingMs(minMs: Long = 100L): Long =
            (sharedDeadlineAt - System.currentTimeMillis()).coerceAtLeast(minMs)

        val extraMovieSections = withTimeoutOrNull(remainingMs(450L)) { moviesTabDeferred.await() }.orEmpty()
        val trending = withTimeoutOrNull(remainingMs(if (hasPrimaryHome) 350L else 1200L)) { trendingDeferred.await() }.orEmpty()
            .ifEmpty {
                runCatching { withTimeoutOrNull(1400L) { getRanking(1, lang, safeMode) }.orEmpty() }.getOrDefault(emptyList())
            }
        val upcoming = parsed?.upcomingItems.orEmpty().ifEmpty {
            withTimeoutOrNull(remainingMs(120L)) { upcomingDeferred.await() }.orEmpty()
        }

        if (parsed != null && (parsed.banners.isNotEmpty() || parsed.sections.isNotEmpty())) {
            val existingTitles = parsed.sections.map { it.title.lowercase().trim() }.toMutableSet()
            val mergedExtra = extraMovieSections.filter { sec ->
                sec.items.size >= 3 &&
                    !sec.title.equals("Trending Movie", ignoreCase = true) &&
                    existingTitles.add(sec.title.lowercase().trim())
            }
            parsed.copy(
                sections = parsed.sections + mergedExtra,
                sportsMatches = emptyList(),
                upcomingItems = upcoming,
                trendingItems = trending
            )
        } else if (trending.isNotEmpty()) {
            HomeFeed(
                banners = trending.take(6),
                sections = extraMovieSections.filter { it.items.size >= 3 },
                sportsMatches = emptyList(),
                upcomingItems = upcoming,
                trendingItems = trending
            )
        } else {
            throw IOException("Direct MovieBox hosts returned empty feed")
        }
    }

    suspend fun getTrending(page: Int = 1, lang: String = "en", safeMode: Boolean = true): List<MediaItem> {
        val (body, _) = mbRequest(
            path = "/wefeed-h5api-bff/subject/trending",
            queryParams = mapOf("page" to page.toString(), "perPage" to "28"),
            lang = lang,
            forceBdGeo = true
        )
        return CinePulseJsonParser.parseMediaList(body, safeMode = true, "moviebox")
            .filterNot { CategoryPurityFilter.isAdultLeak(it) || MainstreamRegionFilter.isForeignOrNicheSpam(it) }
            .deduplicateByCanonicalTitle()
    }

    suspend fun getRanking(page: Int = 1, lang: String = "en", safeMode: Boolean = true): List<MediaItem> {
        val (body, _) = mbRequest(
            path = "/wefeed-h5api-bff/ranking-list/content",
            queryParams = mapOf("id" to "872031290915189720", "page" to page.toString(), "perPage" to "20"),
            lang = lang,
            forceBdGeo = true
        )
        return CinePulseJsonParser.parseMediaList(body, safeMode = true, "moviebox")
            .filterNot { CategoryPurityFilter.isAdultLeak(it) || MainstreamRegionFilter.isForeignOrNicheSpam(it) }
            .deduplicateByCanonicalTitle()
    }

    suspend fun getUpcoming(page: Int = 1, lang: String = "en", safeMode: Boolean = true): List<MediaItem> {
        val (body, _) = mbRequest(
            path = "/wefeed-h5api-bff/upcoming-subject-list",
            queryParams = mapOf("page" to page.toString(), "perPage" to "24"),
            lang = lang
        )
        return CinePulseJsonParser.parseMediaList(body, safeMode = true, "moviebox")
            .filterNot { CategoryPurityFilter.isAdultLeak(it) || MainstreamRegionFilter.isForeignOrNicheSpam(it) }
            .deduplicateByCanonicalTitle()
    }

    suspend fun getReels(page: Int = 1, lang: String = "en", safeMode: Boolean = true): List<ReelItem> = supervisorScope {
        val trendingDeferred = async {
            runCatching {
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/subject/trending",
                    queryParams = mapOf("page" to page.toString(), "perPage" to "24"),
                    lang = lang
                )
                CinePulseJsonParser.parseDirectReels(body, safeMode)
            }.getOrDefault(emptyList())
        }
        val upcomingDeferred = async {
            runCatching {
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/upcoming-subject-list",
                    queryParams = mapOf("page" to page.toString(), "perPage" to "20"),
                    lang = lang
                )
                CinePulseJsonParser.parseDirectReels(body, safeMode)
            }.getOrDefault(emptyList())
        }
        (trendingDeferred.await() + upcomingDeferred.await()).distinctBy { it.videoUrl }
    }

    suspend fun getSportsMatches(): List<SportsMatch> {
        val (body, _) = mbRequest(
            path = "/wefeed-h5api-bff/live/match-list-v5",
            sports = true
        )
        return CinePulseJsonParser.parseSportsMatches(body)
    }

    suspend fun getHotSearch(lang: String = "en", safeMode: Boolean = true): List<String> {
        val (body, _) = mbRequest(
            path = "/wefeed-h5api-bff/subject/everyone-search",
            lang = lang
        )
        return CinePulseJsonParser.parseSuggestions(body, safeMode)
    }

    suspend fun search(keyword: String, page: Int = 1, lang: String = "en", safeMode: Boolean = true): List<MediaItem> {
        val payload = JSONObject().apply {
            put("keyword", keyword)
            put("page", page)
            put("perPage", 50)
            put("subjectType", 0)
        }
        val response = runCatching {
            mobileRequest(
                path = "/wefeed-mobile-bff/subject-api/search/v2",
                method = "POST",
                jsonBody = payload
            )
        }.getOrNull()
        if (response != null) {
            return CinePulseJsonParser.parseMediaList(response.first, safeMode, "moviebox")
        }
        // Legacy H5 fallback while old hosts remain available
        val (body, _) = mbRequest(
            path = "/wefeed-h5api-bff/subject/search",
            method = "POST",
            jsonBody = payload,
            lang = lang,
            requireBearer = true
        )
        return CinePulseJsonParser.parseMediaList(body, safeMode, "moviebox")
    }

    suspend fun suggest(keyword: String, lang: String = "en", safeMode: Boolean = true): List<String> {
        val payload = JSONObject().apply {
            put("keyword", keyword)
            put("perPage", 10)
        }
        val (body, _) = mbRequest(
            path = "/wefeed-h5api-bff/subject/search-suggest",
            method = "POST",
            jsonBody = payload,
            lang = lang,
            requireBearer = true
        )
        return CinePulseJsonParser.parseSuggestions(body, safeMode)
    }

    suspend fun getLatestReleases(page: Int = 1, lang: String = "en", safeMode: Boolean = true): List<MediaItem> =
        supervisorScope {
            val todayIso = com.example.data.model.currentDeviceDateIso()
            // Query ONLY mainstream relevant regions (India, US/Hollywood, Bangladesh, Korea) so MovieBox's
            // raw global "Latest" feed never floods Home with Nollywood / African YouTube / foreign-dubbed spam.
            val inMoviesDef = async {
                runCatching { filter("movies", "", "2026", page, lang, safeMode, country = "India", sort = "Latest") }
                    .getOrDefault(emptyList())
            }
            val usMoviesDef = async {
                runCatching { filter("movies", "", "2026", page, lang, safeMode, country = "United States", sort = "Latest") }
                    .getOrDefault(emptyList())
            }
            val inSeriesDef = async {
                runCatching { filter("tv", "", "2026", page, lang, safeMode, country = "India", sort = "Latest") }
                    .getOrDefault(emptyList())
            }
            val usSeriesDef = async {
                runCatching { filter("tv", "", "2026", page, lang, safeMode, country = "United States", sort = "Latest") }
                    .getOrDefault(emptyList())
            }
            val bdMoviesDef = async {
                runCatching { filter("movies", "", "2026", page, lang, safeMode, country = "Bangladesh", sort = "Latest") }
                    .getOrDefault(emptyList())
            }
            val krSeriesDef = async {
                runCatching { filter("tv", "", "2026", page, lang, safeMode, country = "Korea", sort = "Latest") }
                    .getOrDefault(emptyList())
            }

            fun List<MediaItem>.cleanMainstream(): List<MediaItem> =
                this.filterNot {
                    it.isUnreleasedOrUpcoming(todayIso = todayIso) ||
                        CategoryPurityFilter.isAdultLeak(it) ||
                        MainstreamRegionFilter.isForeignOrNicheSpam(it)
                }
                    .sortedWith(
                        compareByDescending<MediaItem> { it.releaseDateSortKey() }
                            .thenByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
                    )

            val inMovies = inMoviesDef.await().cleanMainstream()
            val usMovies = usMoviesDef.await().cleanMainstream()
            val inSeries = inSeriesDef.await().cleanMainstream()
            val usSeries = usSeriesDef.await().cleanMainstream()
            val bdMovies = bdMoviesDef.await().cleanMainstream()
            val krSeries = krSeriesDef.await().cleanMainstream()

            val buckets = listOf(inMovies, usMovies, inSeries, usSeries, bdMovies, krSeries)
            val maxLen = buckets.maxOfOrNull { it.size } ?: 0
            val interleaved = buildList {
                for (i in 0 until maxLen) {
                    buckets.forEach { list ->
                        if (i < list.size) add(list[i])
                    }
                }
            }
            interleaved
                .deduplicateByCanonicalTitle()
                .sortedWith(
                    compareByDescending<MediaItem> { it.releaseDateSortKey() }
                        .thenByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
                )
        }

    private val adultCatalogCache = ConcurrentHashMap<String, Pair<List<MediaItem>, Long>>()
    private val adultFetchSemaphore = Semaphore(3)

    suspend fun getAdultCatalog(page: Int = 1, lang: String = "en", safeMode: Boolean = false): List<MediaItem> =
        supervisorScope {
            if (safeMode) return@supervisorScope emptyList()
            val cacheKey = "$lang:$page"
            val now = System.currentTimeMillis()
            adultCatalogCache[cacheKey]?.takeIf { now < it.second }?.let {
                return@supervisorScope it.first
            }

            // 0. MovieBox Midnight / 18+ curated tab (tabId=9: Vivamax, UllU, Late-night Shorts, Hentai, Indian/JP/KR/CN 18+, Cinepop, Tbonx)
            val midnightTabDef = async {
                adultFetchSemaphore.withPermit {
                    runCatching {
                        val sections = getTabOperatingSections(tabId = 9, page = 1, lang = lang, safeMode = false)
                        if (sections.isEmpty()) {
                            emptyList()
                        } else {
                            // Spread curated rows across scroll pages so page 1 loads fast and every row arrives
                            val chunkSize = 5
                            val startIdx = ((page - 1) * chunkSize) % sections.size
                            val slice = (0 until minOf(chunkSize, sections.size)).map { off ->
                                sections[(startIdx + off) % sections.size]
                            }
                            slice.flatMap { it.items }
                                .filter { !AdultContentFilter.isBlockedKidsOrFamily(it) }
                        }
                    }.getOrDefault(emptyList())
                }
            }

            // 1. Trusted 100% 18+ platform: Vivamax (2 pages per scroll page, throttled)
            val vmxBasePage = ((page - 1) * 2) + 1
            val vmxJobs = (0..1).map { offset ->
                async {
                    adultFetchSemaphore.withPermit {
                        runCatching { getPlatformCatalog("Vivamax", vmxBasePage + offset, lang, safeMode = false) }
                            .getOrDefault(emptyList())
                            .filter { AdultContentFilter.isStrictlyAdultItem(it, trustedAdultSource = true) }
                    }
                }
            }

            // 2. MovieBox Erotic filter — strictly verified so fallback non-18+ movies can never slip through
            val movieFilterDef = async {
                adultFetchSemaphore.withPermit {
                    runCatching {
                        val payload = JSONObject().apply {
                            put("channelId", 1)
                            put("page", page)
                            put("perPage", 24)
                            put("sort", "Latest")
                            put("genre", "Erotic")
                        }
                        val (body, _) = mbRequest(
                            path = "/wefeed-h5api-bff/subject/filter",
                            method = "POST",
                            jsonBody = payload,
                            lang = lang
                        )
                        CinePulseJsonParser.parseMediaList(body, safeMode = false, defaultSource = "moviebox")
                            .filter { AdultContentFilter.isStrictlyAdultItem(it, trustedAdultSource = false) }
                    }.getOrDefault(emptyList())
                }
            }
            val seriesFilterDef = async {
                adultFetchSemaphore.withPermit {
                    runCatching {
                        val payload = JSONObject().apply {
                            put("channelId", 2)
                            put("page", page)
                            put("perPage", 24)
                            put("sort", "Latest")
                            put("genre", "Erotic")
                        }
                        val (body, _) = mbRequest(
                            path = "/wefeed-h5api-bff/subject/filter",
                            method = "POST",
                            jsonBody = payload,
                            lang = lang
                        )
                        CinePulseJsonParser.parseMediaList(body, safeMode = false, defaultSource = "moviebox")
                            .filter { AdultContentFilter.isStrictlyAdultItem(it, trustedAdultSource = false) }
                    }.getOrDefault(emptyList())
                }
            }

            // 3. Rotating unambiguous 18+ searches (2 per page instead of 4), verified per-item
            val bucket = (page - 1).coerceAtLeast(0)
            val searchBatch = when (bucket % 4) {
                0 -> listOf("Vivamax", "18+")
                1 -> listOf("Ullu", "Erotic")
                2 -> listOf("Uncensored", "AltBalaji")
                else -> listOf("Kooku", "Uncut")
            }
            val searchPage = (bucket / 4) + 1
            val searchJobs = searchBatch.map { q ->
                async {
                    adultFetchSemaphore.withPermit {
                        runCatching { search(q, searchPage, lang, safeMode = false) }
                            .getOrDefault(emptyList())
                            .filter { AdultContentFilter.isStrictlyAdultItem(it, trustedAdultSource = false) }
                    }
                }
            }

            val merged = mutableListOf<MediaItem>()
            merged.addAll(midnightTabDef.await())
            vmxJobs.forEach { merged.addAll(it.await()) }
            merged.addAll(movieFilterDef.await())
            merged.addAll(seriesFilterDef.await())
            searchJobs.forEach { merged.addAll(it.await()) }

            val result = merged
                .filter { it.title.isNotBlank() && it.posterUrl.isNotBlank() && !AdultContentFilter.isBlockedKidsOrFamily(it) }
                .deduplicateByCanonicalTitle()
                .sortedByDescending { it.releaseDateSortKey() }
            if (result.isNotEmpty()) {
                adultCatalogCache[cacheKey] = result to (System.currentTimeMillis() + 180_000L)
            }
            result
        }

    suspend fun filter(
        category: String,
        genre: String,
        year: String,
        page: Int = 1,
        lang: String = "en",
        safeMode: Boolean = true,
        country: String = "",
        sort: String = "Hottest"
    ): List<MediaItem> {
        val catLower = category.trim().lowercase()
        if (catLower in setOf("adult", "18+", "adult18plus")) {
            if (safeMode) return emptyList()
            return getAdultCatalog(page = page, lang = lang, safeMode = false)
        }
        val rawGenre = genre.trim().takeUnless { it.equals("All", ignoreCase = true) }.orEmpty()
        var effectiveCountry = country.trim().takeUnless { it.equals("All", ignoreCase = true) }.orEmpty()
        var effectiveGenre = rawGenre

        var channelId = when (catLower) {
            "tv", "series", "drama", "dramas", "kdrama", "k-drama", "anime" -> 2
            "music", "song", "songs" -> 6
            "short", "shorts" -> 7
            else -> 1
        }

        when (catLower) {
            "anime" -> {
                if (effectiveGenre.isBlank()) effectiveGenre = "Anime"
            }
            "kdrama", "k-drama" -> {
                if (effectiveCountry.isBlank()) effectiveCountry = "Korea"
                if (effectiveGenre.isBlank()) effectiveGenre = "Drama"
            }
            "drama", "dramas" -> {
                if (effectiveGenre.isBlank()) effectiveGenre = "Drama"
            }
        }

        // MovieBox uses country filters for Bollywood/Bengali and channelId=2 for Anime; Fantasy maps to Adventure
        when (effectiveGenre.lowercase()) {
            "bollywood", "hindi" -> {
                effectiveGenre = if (catLower in setOf("drama", "dramas")) "Drama" else ""
                if (effectiveCountry.isBlank()) effectiveCountry = "India"
            }
            "bengali", "bangla" -> {
                effectiveGenre = ""
                if (effectiveCountry.isBlank()) effectiveCountry = "Bangladesh"
            }
            "anime" -> {
                channelId = 2
                effectiveGenre = "Anime"
            }
            "fantasy" -> {
                effectiveGenre = "Adventure"
            }
        }

        val payload = JSONObject().apply {
            put("channelId", channelId)
            put("page", page)
            put("perPage", 24)
            put("sort", sort.ifBlank { "Hottest" })
            if (effectiveGenre.isNotBlank()) {
                put("genre", effectiveGenre)
            }
            if (effectiveCountry.isNotBlank()) {
                put("country", effectiveCountry)
            }
            if (year.isNotBlank() && !year.equals("All", ignoreCase = true)) {
                put("year", year)
            }
        }
        val (body, _) = mbRequest(
            path = "/wefeed-h5api-bff/subject/filter",
            method = "POST",
            jsonBody = payload,
            lang = lang
        )
        // Standard MovieBox filter categories strictly exclude 18+ and enforce category purity + dedupe
        val parsed = CinePulseJsonParser.parseMediaList(body, safeMode = true, "moviebox")
        return CategoryPurityFilter.filterForCategory(parsed, category).deduplicateByCanonicalTitle()
    }

    suspend fun getFilterOptions(lang: String = "en", safeMode: Boolean = true): FilterOptions {
        val (body, _) = mbRequest(
            path = "/wefeed-h5api-bff/filter",
            lang = lang
        )
        return CinePulseJsonParser.parseFilterOptions(body, safeMode)
    }

    suspend fun getPlatformCatalog(platform: String, page: Int = 1, lang: String = "en", safeMode: Boolean = true): List<MediaItem> {
        val displayPlatform = when (platform.lowercase().replace(" ", "").replace("+", "")) {
            "netflix" -> "Netflix"
            "prime", "primevideo" -> "PrimeVideo"
            "disney" -> "Disney"
            "apple", "appletv" -> "AppleTV"
            "viu" -> "Viu"
            "hulu" -> "Hulu"
            "zee5" -> "Zee5"
            "vivamax" -> "Vivamax"
            "hoichoi" -> "Hoichoi"
            "showmax" -> "Showmax"
            else -> platform
        }
        val (body, _) = mbRequest(
            path = "/wefeed-h5api-bff/platform/play-list",
            queryParams = mapOf(
                "page" to page.toString(),
                "perPage" to "6", // Upstream strict max: perPage > 6 returns HTTP 400
                "platform" to displayPlatform
            ),
            lang = lang
        )
        return CinePulseJsonParser.parseMediaList(body, safeMode, "moviebox")
    }

    private suspend fun probeEpisodeExists(
        subjectId: String,
        cleanPath: String,
        se: Int,
        ep: Int,
        lang: String,
        hostIndex: Int
    ): Boolean = withContext(Dispatchers.IO) {
        // 1) Signed mobile play-info/v2 probe (works where legacy /play is blocked)
        val mobileOk = runCatching {
            val response = mobileRequest(
                path = "/wefeed-mobile-bff/subject-api/play-info/v2",
                queryParams = mapOf(
                    "subjectId" to subjectId,
                    "se" to se.toString(),
                    "ep" to ep.toString(),
                    "isVip" to "true"
                )
            )
            val data = JSONObject(response.first).optJSONObject("data")
            (data?.optJSONArray("streams")?.length() ?: 0) > 0
        }.getOrDefault(false)
        if (mobileOk) return@withContext true
        // 2) Legacy /subject/download probe (real IP first, rotating BD IP on LIMIT_EXCEED)

        val host = PRIMARY_HOSTS.getOrElse(hostIndex) { PRIMARY_HOSTS[0] }
        val hostReferer = "$host/movies/$cleanPath?id=$subjectId"
        val endpoints = if (playV2Required) {
            listOf("/wefeed-h5api-bff/subject/download")
        } else {
            listOf("/wefeed-h5api-bff/subject/play", "/wefeed-h5api-bff/subject/download")
        }
        for (path in endpoints) {
            val url = (host + path).toHttpUrl().newBuilder()
                .addQueryParameter("subjectId", subjectId)
                .addQueryParameter("se", se.toString())
                .addQueryParameter("ep", ep.toString())
                .addQueryParameter("detailPath", cleanPath)
                .addQueryParameter("streamSignType", "1")
                .build()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", CHROME_USER_AGENT)
                .header("Accept", "application/json")
                .header("Referer", hostReferer)
                .header("Origin", host)
                .header("X-Client-Info", """{"timezone":"Asia/Dhaka"}""")
                .header("X-Vip-Restrict", "0")
                .header("X-No-High-Risk-Restrict", "1")
                .header("X-Request-Lang", lang.ifBlank { "en" })
                .apply {
                    val bearer = sessionBearerToken
                    if (bearer.isNotBlank()) header("Authorization", "Bearer $bearer")
                    else header("X-Client-Token", generateClientToken())
                }
                .header("X-Forwarded-For", randomBdIp())
                .header("X-Real-IP", randomBdIp())
                .get()
                .build()
            val probeResult: Boolean? = runCatching {
                httpClient.newCall(req).execute().use { res ->
                    val body = res.body?.string().orEmpty()
                    if (res.code == 403 && body.contains("PLAY_V2_REQUIRED", ignoreCase = true)) {
                        return@use null // try /subject/download on this host without disabling /play on healthy mirrors
                    }
                    if (!res.isSuccessful) return@use null
                    val data = JSONObject(body).optJSONObject("data") ?: return@use false
                    data.optBoolean("hasResource", false) ||
                        (data.optJSONArray("downloads")?.length() ?: 0) > 0 ||
                        (data.optJSONArray("streams")?.length() ?: 0) > 0
                }
            }.getOrNull()
            if (probeResult != null) return@withContext probeResult
        }
        false
    }

    private fun parseSeasonRangeHint(title: String): IntRange? {
        val rangeMatch = Regex("""(?i)\b(?:season|s)\s*(\d{1,2})\s*[-–to]+\s*(?:season|s)?\s*(\d{1,2})\b""").find(title)
        if (rangeMatch != null) {
            val start = rangeMatch.groupValues[1].toIntOrNull() ?: return null
            val end = rangeMatch.groupValues[2].toIntOrNull() ?: return null
            if (start in 1..40 && end in start..40) return start..end
        }
        val singleMatch = Regex("""(?i)\b(?:season|s)\s*(\d{1,2})\b""").find(title)
        val sNum = singleMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (sNum != null && sNum in 2..40) return sNum..sNum
        return null
    }

    private suspend fun expandRangeFromHit(
        subjectId: String,
        cleanPath: String,
        se: Int,
        firstHit: Int,
        lastHit: Int,
        lang: String,
        hostIdx: Int
    ): IntRange = coroutineScope {
        var loBound = (firstHit - 60).coerceAtLeast(1)
        var minEp = firstHit
        while (loBound >= 1) {
            var lo = loBound
            var hi = minEp - 1
            var foundLower = minEp
            while (lo <= hi) {
                val mid = (lo + hi) / 2
                if (probeEpisodeExists(subjectId, cleanPath, se, mid, lang, hostIdx)) {
                    foundLower = mid
                    hi = mid - 1
                } else {
                    lo = mid + 1
                }
            }
            minEp = foundLower
            if (minEp == loBound && loBound > 1 && probeEpisodeExists(subjectId, cleanPath, se, loBound - 1, lang, hostIdx)) {
                loBound = (loBound - 60).coerceAtLeast(1)
            } else {
                break
            }
        }

        var hiBound = (lastHit + 65).coerceAtMost(1500)
        var maxEp = lastHit
        while (hiBound <= 1500) {
            var lo = maxEp + 1
            var hi = hiBound
            var foundHigher = maxEp
            while (lo <= hi) {
                val mid = (lo + hi) / 2
                if (probeEpisodeExists(subjectId, cleanPath, se, mid, lang, hostIdx)) {
                    foundHigher = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            maxEp = foundHigher
            if (maxEp == hiBound && hiBound < 1500 && probeEpisodeExists(subjectId, cleanPath, se, hiBound + 1, lang, hostIdx)) {
                hiBound = (hiBound + 65).coerceAtMost(1500)
            } else {
                break
            }
        }
        minEp..maxEp
    }

    /**
     * Reconstructs Season/Episode lists via `/wefeed-h5api-bff/subject/play` when MovieBox's
     * `/detail` endpoint returns HTTP 404 ("high risk" / "subject not found") even though streams are live.
     * Handles BOTH standard per-season numbering (ep 1..N) AND cumulative/offset seasons (e.g. S10-S16 Ep 197..360).
     */
    suspend fun probePlaySeasons(
        subjectId: String,
        detailPath: String,
        lang: String = "en",
        titleHint: String = "",
        maxSeHint: Int = 0,
        maxEpHint: Int = 0
    ): List<SeasonInfo> = coroutineScope {
        if (subjectId.isBlank()) return@coroutineScope emptyList()
        val cleanPath = detailPath.trim().trimStart('/').ifBlank { "movie" }
        val cacheKey = "$subjectId|$cleanPath"
        probedSeasonsCache[cacheKey]?.let { return@coroutineScope it }

        if (sessionBearerToken.isBlank()) {
            bootstrapSessionToken(lang)
        }
        val hostIdx = preferredHostIndex.coerceIn(0, PRIMARY_HOSTS.lastIndex)

        val rangeHint = parseSeasonRangeHint(titleHint)
        val expectedStartSe = rangeHint?.first ?: 1
        val expectedEndSe = maxOf(rangeHint?.last ?: 0, maxSeHint).coerceAtMost(35)

        val ep1Candidates = buildList {
            if (expectedStartSe > 1 && expectedEndSe >= expectedStartSe) {
                addAll(expectedStartSe..expectedEndSe)
            } else {
                addAll(1..5)
            }
        }
        val ep1Hits = ep1Candidates.map { se ->
            async { se to probeEpisodeExists(subjectId, cleanPath, se, 1, lang, hostIdx) }
        }.awaitAll().filter { it.second }.map { it.first }.toMutableList()

        if (expectedStartSe == 1 && ep1Hits.contains(5)) {
            val moreSeasons = (6..15).map { se ->
                async { se to probeEpisodeExists(subjectId, cleanPath, se, 1, lang, hostIdx) }
            }.awaitAll().filter { it.second }.map { it.first }
            ep1Hits.addAll(moreSeasons)
        }
        if (expectedStartSe == 1 && ep1Hits.contains(15)) {
            val extraSeasons = (16..25).map { se ->
                async { se to probeEpisodeExists(subjectId, cleanPath, se, 1, lang, hostIdx) }
            }.awaitAll().filter { it.second }.map { it.first }
            ep1Hits.addAll(extraSeasons)
        }
        val activeEp1Seasons = ep1Hits.distinct().sorted()

        val baseAnchors = listOf(12, 24, 52, 100)
        val longAnchors = listOf(220, 400, 700, 1000, 1200, 1500)
        val resultMap = java.util.TreeMap<Int, SeasonInfo>()

        val ep1SeasonInfos = activeEp1Seasons.map { se ->
            async {
                val baseHits = baseAnchors.map { ep ->
                    async { ep to probeEpisodeExists(subjectId, cleanPath, se, ep, lang, hostIdx) }
                }.awaitAll()
                var lo = 1
                var hi = 1500
                var allBaseHit = true
                for ((ep, ok) in baseHits) {
                    if (ok) {
                        lo = ep
                    } else {
                        hi = ep - 1
                        allBaseHit = false
                        break
                    }
                }
                if (allBaseHit) {
                    val longHits = longAnchors.map { ep ->
                        async { ep to probeEpisodeExists(subjectId, cleanPath, se, ep, lang, hostIdx) }
                    }.awaitAll()
                    for ((ep, ok) in longHits) {
                        if (ok) lo = ep else {
                            hi = ep - 1
                            break
                        }
                    }
                }
                while (lo < hi) {
                    val span = hi - lo
                    if (span <= 4) {
                        val probes = ((lo + 1)..hi).map { ep ->
                            async { ep to probeEpisodeExists(subjectId, cleanPath, se, ep, lang, hostIdx) }
                        }.awaitAll()
                        lo = probes.filter { it.second }.maxOfOrNull { it.first } ?: lo
                        break
                    } else {
                        val mids = listOf(
                            lo + span / 4,
                            lo + (span * 2) / 4,
                            lo + (span * 3) / 4
                        ).distinct().filter { it in (lo + 1)..hi }
                        val res = mids.map { ep ->
                            async { ep to probeEpisodeExists(subjectId, cleanPath, se, ep, lang, hostIdx) }
                        }.awaitAll()
                        var nextLo = lo
                        var nextHi = hi
                        for ((ep, ok) in res) {
                            if (ok) nextLo = ep else {
                                nextHi = ep - 1
                                break
                            }
                        }
                        lo = nextLo
                        hi = nextHi
                    }
                }
                SeasonInfo(
                    seasonNumber = se,
                    title = "Season ${se.toString().padStart(2, '0')}",
                    episodes = (1..lo).map { ep ->
                        EpisodeInfo(season = se, episode = ep, title = "Episode $ep")
                    }
                )
            }
        }.awaitAll()
        ep1SeasonInfos.forEach { resultMap[it.seasonNumber] = it }

        // Stage 2: Cumulative / offset-numbered seasons (e.g. S10-S16 Ep 197..360, or Tamil S21 Ep 892..943)
        val missingSeasons = if (expectedEndSe >= expectedStartSe) {
            (expectedStartSe..expectedEndSe).filter { it !in resultMap.keys }
        } else {
            emptyList()
        }
        if (missingSeasons.isNotEmpty() && (maxEpHint > 0 || rangeHint != null)) {
            val totalSe = expectedEndSe.coerceAtLeast(1)
            val totalEp = maxOf(maxEpHint, totalSe * 24, 360)
            val initialProbes = missingSeasons.map { se ->
                async {
                    val est = (((se - 0.5) * totalEp) / totalSe).toInt().coerceAtLeast(1)
                    val pts = buildList {
                        for (d in listOf(-28, -12, 0, 12, 28)) {
                            add((est + d).coerceAtLeast(1))
                        }
                        if (se == totalSe && maxEpHint > 0) add(maxEpHint)
                    }.distinct()
                    val hits = pts.map { ep ->
                        async { ep to probeEpisodeExists(subjectId, cleanPath, se, ep, lang, hostIdx) }
                    }.awaitAll().filter { it.second }.map { it.first }
                    se to hits
                }
            }.awaitAll().toMap()

            val expanded = missingSeasons.reversed().map { se ->
                se to initialProbes[se].orEmpty()
            }
            val foundRanges = mutableMapOf<Int, IntRange>()
            // Expand all initial hits in parallel first
            val parallelRanges = expanded.filter { it.second.isNotEmpty() }.map { (se, hits) ->
                async {
                    se to expandRangeFromHit(subjectId, cleanPath, se, hits.min(), hits.max(), lang, hostIdx)
                }
            }.awaitAll().toMap()
            foundRanges.putAll(parallelRanges)

            // Neighbor fallback for any missed boundary season (e.g. S10 right below S11)
            for (se in missingSeasons.reversed()) {
                if (se in foundRanges) continue
                val nextMin = foundRanges[se + 1]?.first ?: resultMap[se + 1]?.episodes?.firstOrNull()?.episode
                if (nextMin != null && nextMin > 1) {
                    val backPts = listOf(nextMin - 1, nextMin - 2, nextMin - 4, nextMin - 8, nextMin - 16)
                        .filter { it >= 1 }
                    val backHits = backPts.map { ep ->
                        async { ep to probeEpisodeExists(subjectId, cleanPath, se, ep, lang, hostIdx) }
                    }.awaitAll().filter { it.second }.map { it.first }
                    if (backHits.isNotEmpty()) {
                        foundRanges[se] = expandRangeFromHit(subjectId, cleanPath, se, backHits.min(), backHits.max(), lang, hostIdx)
                    }
                }
            }

            foundRanges.forEach { (se, epRange) ->
                resultMap[se] = SeasonInfo(
                    seasonNumber = se,
                    title = "Season ${se.toString().padStart(2, '0')}",
                    episodes = epRange.map { ep ->
                        EpisodeInfo(season = se, episode = ep, title = "Episode $ep")
                    }
                )
            }
        }

        val seasons = resultMap.values.sortedBy { it.seasonNumber }
        if (seasons.isNotEmpty()) {
            probedSeasonsCache[cacheKey] = seasons
        }
        seasons
    }

    /**
     * Discovers all language/dub sibling subjects (Original, English, Hindi, Bengali, Tamil, Telugu,
     * Malayalam, Kannada, Spanish) via fast parallel search when MovieBox's `/detail` returns 404 or omits `dubs`.
     */
    suspend fun discoverSiblingDubs(
        item: MediaItem,
        lang: String = "en",
        safeMode: Boolean = true
    ): List<DubOption> = supervisorScope {
        val baseTitle = cleanDubBaseTitle(item.title)
        if (baseTitle.length < 2) return@supervisorScope emptyList()

        val itemIsMovie = item.mediaType == MediaCategoryType.MOVIE
        val itemIsNetflix = item.title.contains("netflix", ignoreCase = true)
        val itemIsAnimeKnown = item.mediaType == MediaCategoryType.ANIME ||
            item.genres.any { it.equals("anime", ignoreCase = true) }

        val cacheKey = "$baseTitle|$itemIsMovie|$itemIsNetflix|$itemIsAnimeKnown"
        dubsCache[cacheKey]?.let { cached ->
            if (cached.size > 1) {
                return@supervisorScope cached.map { it.copy(isCurrent = it.subjectId == item.id) }
            }
        }

        if (sessionBearerToken.isBlank()) {
            runCatching { withTimeoutOrNull(2500L) { bootstrapSessionToken(lang) } }
        }
        val queries = listOf(
            baseTitle,
            "$baseTitle English",
            "$baseTitle Dub",
            "$baseTitle Hindi",
            "$baseTitle Bengali",
            "$baseTitle Tamil",
            "$baseTitle Telugu",
            "$baseTitle Malayalam",
            "$baseTitle Kannada",
            "$baseTitle Spanish"
        )
        val allCandidates = queries.map { q ->
            async {
                withTimeoutOrNull(4200L) {
                    runCatching { search(q, 1, lang, safeMode) }.getOrDefault(emptyList())
                }.orEmpty()
            }
        }.awaitAll()
            .flatten()
            .distinctBy { it.id }

        val matched = allCandidates.filter { cand ->
            val candBase = cleanDubBaseTitle(cand.title)
            val candIsMovie = cand.mediaType == MediaCategoryType.MOVIE
            val candIsNetflix = cand.title.contains("netflix", ignoreCase = true)
            // Do not reject sibling dubs when MovieBox omits the "anime" genre tag on the English/Hindi dub entry.
            candBase == baseTitle &&
                candIsMovie == itemIsMovie &&
                candIsNetflix == itemIsNetflix
        }

        val byLabel = LinkedHashMap<String, DubOption>()
        fun register(cand: MediaItem) {
            val label = CinePulseJsonParser.inferDubLabel(cand.title, cand.languageBadge)
            val existing = byLabel[label]
            if (existing == null || cand.id == item.id) {
                byLabel[label] = DubOption(
                    subjectId = cand.id,
                    label = label,
                    languageCode = label.substringBefore(' ').lowercase(),
                    detailPath = cand.detailPath,
                    isCurrent = cand.id == item.id
                )
            }
        }
        register(item)
        matched.forEach(::register)

        val order = listOf(
            "Original audio", "English dub", "Hindi dub", "Bengali dub",
            "Tamil dub", "Telugu dub", "Malayalam dub", "Kannada dub", "Spanish dub"
        )
        val sorted = byLabel.values.sortedWith(
            compareBy<DubOption> { opt ->
                val idx = order.indexOfFirst { it.equals(opt.label, ignoreCase = true) }
                if (idx >= 0) idx else Int.MAX_VALUE
            }.thenBy { it.label.lowercase() }
        )

        if (sorted.size > 1) {
            dubsCache[cacheKey] = sorted
            sorted
        } else {
            emptyList()
        }
    }

    suspend fun getDetails(item: MediaItem, lang: String = "en", safeMode: Boolean = true): MediaDetail = supervisorScope {
        val cleanPath = item.detailPath.trim().trimStart('/').ifBlank { "movie" }
        val detailDeferred = async {
            val mobileDetail = if (item.id.isNotBlank()) {
                runCatching {
                    coroutineScope {
                        val detailDef = async {
                            runCatching {
                                mobileRequest(
                                    path = "/wefeed-mobile-bff/subject-api/get",
                                    queryParams = mapOf("subjectId" to item.id)
                                ).first
                            }.getOrNull()
                        }
                        val seasonDef = async {
                            runCatching {
                                mobileRequest(
                                    path = "/wefeed-mobile-bff/subject-api/season-info/v2",
                                    queryParams = mapOf(
                                        "subjectId" to item.id,
                                        "isVip" to "true"
                                    )
                                ).first
                            }.getOrNull()
                        }
                        detailDef.await() to seasonDef.await()
                    }
                }.getOrNull()
            } else {
                null
            }
            if (mobileDetail != null) {
                val (detailBody, seasonBody) = mobileDetail
                if (detailBody != null) {
                    val parsed = CinePulseJsonParser.parseMediaDetail(detailBody, item)
                    val mobileSeasons = seasonBody?.let { body ->
                        runCatching { CinePulseJsonParser.parseMediaDetail(body, item).seasons }.getOrDefault(emptyList())
                    }.orEmpty()
                    if (mobileSeasons.isNotEmpty()) {
                        parsed.copy(
                            seasons = mobileSeasons,
                            seasonCount = maxOf(parsed.seasonCount, mobileSeasons.size)
                        )
                    } else {
                        parsed
                    }
                } else {
                    null
                }
            } else {
                null
            } ?: runCatching {
                // Legacy H5 fallback while old hosts remain available
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/detail",
                    queryParams = mapOf(
                        "detailPath" to cleanPath,
                        "subjectId" to item.id
                    ),
                    lang = lang,
                    referer = buildDetailReferer(item.id, cleanPath)
                )
                CinePulseJsonParser.parseMediaDetail(body, item)
            }.getOrNull()
        }
        val relatedDeferred = async {
            if (item.id.isNotBlank()) runCatching { getRelated(item.id, safeMode) }.getOrDefault(emptyList())
            else emptyList()
        }
        val commentsDeferred = async {
            if (item.id.isNotBlank()) runCatching { getCommentsWithTotal(item.id, cleanPath) }.getOrDefault(emptyList<CommentItem>() to 0)
            else emptyList<CommentItem>() to 0
        }
        val dubsDeferred = async {
            if (item.title.isNotBlank()) runCatching { discoverSiblingDubs(item, lang, safeMode) }.getOrDefault(emptyList())
            else emptyList()
        }

        val parsedDetail = detailDeferred.await()
        val baseDetail = parsedDetail ?: MediaDetail(item = item, synopsis = item.description)
        val likelySeriesOrAnime = item.mediaType != MediaCategoryType.MOVIE ||
            baseDetail.item.mediaType != MediaCategoryType.MOVIE ||
            parseSeasonRangeHint(item.title) != null ||
            item.genres.any { it.equals("anime", true) || it.equals("series", true) || it.equals("tv series", true) } ||
            baseDetail.item.genres.any { it.equals("anime", true) || it.equals("series", true) || it.equals("tv series", true) }
        val withSeasons = if (
            item.id.isNotBlank() &&
            likelySeriesOrAnime &&
            baseDetail.seasons.isEmpty()
        ) {
            val probed = runCatching {
                probePlaySeasons(
                    subjectId = item.id,
                    detailPath = cleanPath,
                    lang = lang,
                    titleHint = item.title,
                    maxSeHint = item.maxSeasonHint,
                    maxEpHint = item.maxEpisodeHint
                )
            }.getOrDefault(emptyList())
            if (probed.isNotEmpty()) {
                baseDetail.copy(seasons = probed, seasonCount = probed.size)
            } else {
                baseDetail
            }
        } else {
            baseDetail
        }
        val finalDubs = if (withSeasons.dubs.size > 1) {
            withSeasons.dubs
        } else {
            val fastDubs = withTimeoutOrNull(2_200L) { dubsDeferred.await() }.orEmpty()
            if (fastDubs.isEmpty()) dubsDeferred.cancel()
            fastDubs.ifEmpty { withSeasons.dubs }
        }
        val (commentsList, commentsTotal) = withTimeoutOrNull(1_100L) { commentsDeferred.await() }
            ?: run {
                commentsDeferred.cancel()
                emptyList<CommentItem>() to 0
            }
        val finalRelated = if (withSeasons.related.isNotEmpty()) {
            relatedDeferred.cancel()
            withSeasons.related
        } else {
            val fastRel = withTimeoutOrNull(900L) { relatedDeferred.await() }.orEmpty()
            if (fastRel.isEmpty()) relatedDeferred.cancel()
            fastRel
        }
        withSeasons.copy(
            dubs = finalDubs,
            related = finalRelated,
            comments = commentsList,
            totalCommentsCount = maxOf(withSeasons.totalCommentsCount, commentsTotal, commentsList.size)
        )
    }

    /**
     * Fetches `/wefeed-h5api-bff/subject/play` over raw HTTP/1.1 TLS so we can emit the exact
     * non-ASCII Latin-1 byte `0xA0` in `x-fetc-url: h5sec\xA0`. OkHttp encodes non-ASCII header
     * values as UTF-8 (`0xC2 0xA0`), which MovieBox rejects with HTTP 403 `invalid request`.
     */
    private suspend fun fetchPlayWithH5Sec(
        subjectId: String,
        detailPath: String,
        se: Int,
        ep: Int,
        lang: String,
        includeStreamSignType: Boolean,
        forceBdGeo: Boolean,
        acceptPayload: (JSONObject) -> Boolean
    ): String? = withContext(Dispatchers.IO) {
        fetchPlayWithH5SecBlock(
            subjectId,
            detailPath,
            se,
            ep,
            lang,
            includeStreamSignType,
            forceBdGeo,
            acceptPayload
        )
    }

    private suspend fun fetchPlayWithH5SecBlock(
        subjectId: String,
        detailPath: String,
        se: Int,
        ep: Int,
        lang: String,
        includeStreamSignType: Boolean,
        forceBdGeo: Boolean,
        acceptPayload: (JSONObject) -> Boolean
    ): String? {
        val encodedPath = runCatching { URLEncoder.encode(detailPath, "UTF-8") }.getOrDefault(detailPath)
        val query = buildString {
            append("subjectId=").append(URLEncoder.encode(subjectId, "UTF-8"))
            append("&se=").append(se)
            append("&ep=").append(ep)
            append("&detailPath=").append(encodedPath)
            if (includeStreamSignType) append("&streamSignType=1")
        }
        val pathWithQuery = "/wefeed-h5api-bff/subject/play?$query"
        // Verified live: movieboxhd.net / moviebox01.com / themoviebox.xyz return HTTP 200 with 1080p + DASH;
        // h5-api.aoneroom.com and movie-box.co currently return 403 PLAY_V2_REQUIRED on /subject/play.
        val playHosts = listOf(
            "movieboxhd.net",
            "moviebox01.com",
            "themoviebox.xyz",
            "h5-api.aoneroom.com",
            "movie-box.co"
        )
        val (clientTz, clientGeoIp) = if (forceBdGeo) {
            "Asia/Dhaka" to randomBdIp()
        } else {
            resolveClientGeo()
        }
        val bearer = sessionBearerToken
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val hostnameVerifier = HttpsURLConnection.getDefaultHostnameVerifier()

        for (host in playHosts) {
            try {
                val body = attemptPlayHost(
                    host,
                    pathWithQuery,
                    detailPath,
                    subjectId,
                    lang,
                    forceBdGeo,
                    clientTz,
                    clientGeoIp,
                    bearer,
                    factory,
                    hostnameVerifier,
                    acceptPayload
                )
                if (body != null) return body
            } catch (e: Exception) {
                Log.w(TAG, "PLAY h5sec error on $host: ${e.message}")
            }
        }
        return null
    }

    private fun attemptPlayHost(
        host: String,
        pathWithQuery: String,
        detailPath: String,
        subjectId: String,
        lang: String,
        forceBdGeo: Boolean,
        clientTz: String,
        clientGeoIp: String?,
        bearer: String,
        factory: SSLSocketFactory,
        hostnameVerifier: HostnameVerifier,
        acceptPayload: (JSONObject) -> Boolean
    ): String? {
        val addr = runCatching { CineNovaNetworkEngine.dohDns.lookup(host).firstOrNull() }.getOrNull()
            ?: InetAddress.getByName(host)
        Socket().use { raw ->
            raw.connect(InetSocketAddress(addr, 443), 4_500)
            raw.soTimeout = 7_000
            (factory.createSocket(raw, host, 443, true) as SSLSocket).use { ssl ->
                val params = ssl.sslParameters
                params.serverNames = listOf(SNIHostName(host))
                ssl.sslParameters = params
                ssl.startHandshake()
                if (!hostnameVerifier.verify(host, ssl.session)) {
                    throw IOException("TLS hostname mismatch for $host")
                }
                val headerText = buildString {
                    append("GET ").append(pathWithQuery).append(" HTTP/1.1\r\n")
                    append("Host: ").append(host).append("\r\n")
                    append("User-Agent: ").append(CHROME_USER_AGENT).append("\r\n")
                    append("Accept: application/json\r\n")
                    append("Accept-Encoding: identity\r\n")
                    append("Referer: https://").append(host).append("/movies/").append(detailPath).append("?id=").append(subjectId).append("\r\n")
                    append("Origin: https://").append(host).append("\r\n")
                    append("X-Client-Info: {\"timezone\":\"").append(clientTz).append("\"}\r\n")
                    append("X-Vip-Restrict: 0\r\n")
                    append("X-No-High-Risk-Restrict: 1\r\n")
                    append("X-Request-Lang: ").append(lang.ifBlank { "en" }).append("\r\n")
                    if (bearer.isNotBlank()) {
                        append("Authorization: Bearer ").append(bearer).append("\r\n")
                    } else {
                        append("X-Client-Token: ").append(generateClientToken()).append("\r\n")
                    }
                    if (forceBdGeo && clientGeoIp != null) {
                        append("X-Forwarded-For: ").append(clientGeoIp).append("\r\n")
                        append("X-Real-IP: ").append(clientGeoIp).append("\r\n")
                    }
                    append("Connection: close\r\n")
                }
                val out = ssl.outputStream
                out.write(headerText.toByteArray(Charsets.ISO_8859_1))
                out.write("x-fetc-url: h5sec".toByteArray(Charsets.ISO_8859_1))
                out.write(byteArrayOf(0xA0.toByte()))
                out.write("\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                out.flush()

                val responseBytes = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                val input = ssl.inputStream
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    responseBytes.write(buf, 0, n)
                    if (responseBytes.size() > 2 * 1024 * 1024) break
                }
                val all = responseBytes.toByteArray()
                val sepIdx = findHeaderBodySeparator(all)
                if (sepIdx < 0) return null
                val headStr = String(all, 0, sepIdx, Charsets.ISO_8859_1)
                val statusLine = headStr.substringBefore("\r\n")
                val statusCode = Regex("""HTTP/\d\.\d\s+(\d{3})""").find(statusLine)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                var bodyBytes = all.copyOfRange(sepIdx + 4, all.size)
                val headLower = headStr.lowercase()
                if (headLower.contains("transfer-encoding: chunked")) {
                    bodyBytes = decodeChunkedHttpBody(bodyBytes)
                }
                if (headLower.contains("content-encoding: gzip") && bodyBytes.isNotEmpty()) {
                    bodyBytes = runCatching {
                        GZIPInputStream(ByteArrayInputStream(bodyBytes)).use { it.readBytes() }
                    }.getOrDefault(bodyBytes)
                }
                val body = String(bodyBytes, Charsets.UTF_8)
                if (statusCode != 200 || body.isBlank()) {
                    Log.w(TAG, "PLAY h5sec fail on $host HTTP=$statusCode body=${body.take(160)}")
                    return null
                }
                val parsed = runCatching { JSONObject(body) }.getOrNull() ?: return null
                val validPayload = parsed.optInt("code", -1) == 0 || parsed.has("data")
                if (validPayload && acceptPayload(parsed)) {
                    return body
                }
                Log.w(TAG, "PLAY h5sec empty on $host code=${parsed.optInt("code", -1)} msg=${parsed.optString("message").take(80)}")
            }
        }
        return null
    }

    private fun findHeaderBodySeparator(bytes: ByteArray): Int {
        for (i in 0..bytes.size - 4) {
            if (bytes[i] == 13.toByte() &&
                bytes[i + 1] == 10.toByte() &&
                bytes[i + 2] == 13.toByte() &&
                bytes[i + 3] == 10.toByte()
            ) return i
        }
        return -1
    }

    private fun decodeChunkedHttpBody(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < data.size) {
            var lineEnd = -1
            for (k in i..data.size - 2) {
                if (data[k] == 13.toByte() && data[k + 1] == 10.toByte()) {
                    lineEnd = k
                    break
                }
            }
            if (lineEnd < 0) break
            val sizeToken = String(data, i, lineEnd - i, Charsets.ISO_8859_1)
                .substringBefore(';')
                .trim()
            val chunkSize = sizeToken.toIntOrNull(16) ?: break
            if (chunkSize <= 0) break
            val start = lineEnd + 2
            val end = (start + chunkSize).coerceAtMost(data.size)
            out.write(data, start, end - start)
            i = end + 2
        }
        return out.toByteArray()
    }

    suspend fun getStreams(
        subjectId: String,
        detailPath: String,
        se: Int,
        ep: Int,
        lang: String = "en"
    ): Pair<List<StreamOption>, List<CaptionTrack>> = supervisorScope {
        val cleanPath = detailPath.trim().trimStart('/').ifBlank { "movie" }
        val detailReferer = buildDetailReferer(subjectId, cleanPath)
        val queryParams = mapOf(
            "subjectId" to subjectId,
            "se" to se.toString(),
            "ep" to ep.toString(),
            "detailPath" to cleanPath,
            "streamSignType" to "1"
        )

        val hasAnyStreamPayload: (JSONObject) -> Boolean = { root ->
            val d = root.optJSONObject("data") ?: root
            listOf("streams", "downloads", "dash", "hls", "processedSources", "sources", "links", "urls", "files", "items").any { key ->
                (d.optJSONArray(key)?.length() ?: 0) > 0
            }
        }

        // Verified live: /wefeed-h5api-bff/subject/play now requires header `x-fetc-url: h5sec` + exact raw
        // Latin-1 byte 0xA0 (NOT trimmed, NOT 0x20, NOT UTF-8 0xC2 0xA0) to return 1080p + DASH streams.
        // Query /subject/play (skipped automatically once PLAY_V2_REQUIRED is detected) in parallel
        val playDeferred = if (!playV2Required) {
            async {
                runCatching {
                    val body = fetchPlayWithH5Sec(
                        subjectId = subjectId,
                        detailPath = cleanPath,
                        se = se,
                        ep = ep,
                        lang = lang,
                        includeStreamSignType = true,
                        forceBdGeo = false,
                        acceptPayload = hasAnyStreamPayload
                    ) ?: return@runCatching null
                    val (raw, caps) = CinePulseJsonParser.parseStreams(body)
                    attachPlaybackHeaders(raw, subjectId, cleanPath, DEFAULT_REFERER) to caps
                }.getOrNull()
            }
        } else null

        // Signed mobile play-info/v2 returns adaptive DASH/HLS manifests (HD where available).
        val mobilePlayDeferred = async {
            runCatching {
                val (body, _) = mobileRequest(
                    path = "/wefeed-mobile-bff/subject-api/play-info/v2",
                    queryParams = mapOf(
                        "subjectId" to subjectId,
                        "se" to se.toString(),
                        "ep" to ep.toString(),
                        "isVip" to "true"
                    )
                )
                val (raw, caps) = CinePulseJsonParser.parseStreams(body)
                attachPlaybackHeaders(raw, subjectId, cleanPath) to caps
            }.getOrNull()
        }

        // Signed mobile resource/v2 direct MP4 fallback (free 480p tier; VIP HD when entitlement allows).
        val mobileResourceDeferred = async {
            runCatching {
                fetchMobileResourceStreams(
                    subjectId = subjectId,
                    detailPath = cleanPath,
                    se = se,
                    ep = ep,
                    resolution = 480
                )
            }.getOrNull()
        }

        // Direct MP4 download fallback (legacy H5 endpoint still returns some unlocked files).
        val downloadDeferred = async {
            runCatching {
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/subject/download",
                    queryParams = queryParams,
                    lang = lang,
                    referer = detailReferer,
                    useRealIp = true,
                    acceptPayload = hasAnyStreamPayload
                )
                val (raw, caps) = CinePulseJsonParser.parseStreams(body)
                attachPlaybackHeaders(
                    raw.map { it.copy(label = "${it.quality} • Fast CDN") },
                    subjectId,
                    cleanPath,
                    DEFAULT_REFERER
                ) to caps
            }.getOrNull()
        }

        val allStreams = mutableListOf<StreamOption>()
        val allCaptions = mutableListOf<CaptionTrack>()

        val playRes = playDeferred?.await()
        if (playRes != null) {
            allStreams.addAll(playRes.first)
            allCaptions.addAll(playRes.second)
        }
        // Retry /subject/play with rotating BD IP if real IP was rate-limited or empty
        if (allStreams.isEmpty()) {
            val playRetryRotated = withTimeoutOrNull(5_000L) {
                runCatching {
                    val body = fetchPlayWithH5Sec(
                        subjectId = subjectId,
                        detailPath = cleanPath,
                        se = se,
                        ep = ep,
                        lang = lang,
                        includeStreamSignType = true,
                        forceBdGeo = true,
                        acceptPayload = hasAnyStreamPayload
                    ) ?: return@runCatching null
                    val (raw, caps) = CinePulseJsonParser.parseStreams(body)
                    attachPlaybackHeaders(raw, subjectId, cleanPath, DEFAULT_REFERER) to caps
                }.getOrNull()
            }
            if (playRetryRotated != null) {
                allStreams.addAll(playRetryRotated.first)
                allCaptions.addAll(playRetryRotated.second)
            }
        }
        if (allStreams.isEmpty()) {
            val playRetryNoSignType = withTimeoutOrNull(4_000L) {
                runCatching {
                    val body = fetchPlayWithH5Sec(
                        subjectId = subjectId,
                        detailPath = cleanPath,
                        se = se,
                        ep = ep,
                        lang = lang,
                        includeStreamSignType = false,
                        forceBdGeo = true,
                        acceptPayload = hasAnyStreamPayload
                    ) ?: return@runCatching null
                    val (raw, caps) = CinePulseJsonParser.parseStreams(body)
                    attachPlaybackHeaders(raw, subjectId, cleanPath, DEFAULT_REFERER) to caps
                }.getOrNull()
            }
            if (playRetryNoSignType != null) {
                allStreams.addAll(playRetryNoSignType.first)
                allCaptions.addAll(playRetryNoSignType.second)
            }
        }
        // Signed mobile play-info/v2 fallback (adaptive DASH/HLS manifests when H5 path is limited).
        val mobilePlayRes = if (allStreams.isNotEmpty()) {
            withTimeoutOrNull(600L) { mobilePlayDeferred.await() }
        } else {
            mobilePlayDeferred.await()
        }
        if (mobilePlayRes != null) {
            allStreams.addAll(mobilePlayRes.first)
            allCaptions.addAll(mobilePlayRes.second)
        }
        val resourceRes = if (allStreams.isNotEmpty()) {
            withTimeoutOrNull(260L) { mobileResourceDeferred.await() }
        } else {
            mobileResourceDeferred.await()
        }
        if (resourceRes != null) {
            allStreams.addAll(resourceRes.first)
            allCaptions.addAll(resourceRes.second)
        }

        val bestPlayHeight = allStreams.maxOfOrNull { opt ->
            Regex("(\\d{3,4})").find(opt.quality)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        } ?: 0
        val downloadRes = when {
            allStreams.isEmpty() -> downloadDeferred.await()
            bestPlayHeight < 1000 -> withTimeoutOrNull(2_400L) { downloadDeferred.await() }
            else -> withTimeoutOrNull(550L) { downloadDeferred.await() }
        }
        if (downloadRes != null) {
            allStreams.addAll(downloadRes.first)
            allCaptions.addAll(downloadRes.second)
        }

        // If real IP was rate-limited / empty, retry /subject/download with a fresh rotating BD IP!
        if (allStreams.isEmpty()) {
            val rotatedRes = runCatching {
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/subject/download",
                    queryParams = queryParams,
                    lang = lang,
                    referer = detailReferer,
                    useRealIp = false,
                    forceBdGeo = true,
                    acceptPayload = hasAnyStreamPayload
                )
                val (raw, caps) = CinePulseJsonParser.parseStreams(body)
                attachPlaybackHeaders(
                    raw.map { it.copy(label = "${it.quality} • Fast CDN") },
                    subjectId,
                    cleanPath,
                    DEFAULT_REFERER
                ) to caps
            }.getOrNull()
            if (rotatedRes != null) {
                allStreams.addAll(rotatedRes.first)
                allCaptions.addAll(rotatedRes.second)
            }
        }

        val seenUrls = HashSet<String>()
        val seenFileSignatures = HashSet<String>()
        val streams = buildList {
            for (opt in allStreams) {
                if (!seenUrls.add(opt.url)) continue
                val normSize = opt.sizeText.trim().lowercase()
                val fileSig = if (normSize.isNotBlank()) {
                    listOf(
                        opt.quality.trim().lowercase(),
                        opt.format.trim().uppercase(),
                        opt.audioLanguage.trim().lowercase(),
                        normSize
                    ).joinToString("|")
                } else {
                    ""
                }
                if (fileSig.isNotBlank() && !seenFileSignatures.add(fileSig)) continue
                add(opt)
            }
        }
        val captions = allCaptions.distinctBy { it.url }
        streams to captions
    }

    suspend fun getCaptions(subjectId: String, streamId: String, detailPath: String = "movie"): List<CaptionTrack> {
        val cleanPath = detailPath.trim().trimStart('/').ifBlank { "movie" }
        val mobileCaptions = runCatching {
            val (body, _) = mobileRequest(
                path = "/wefeed-mobile-bff/subject-api/get-stream-captions",
                queryParams = mapOf(
                    "host" to "api6.aoneroom.com",
                    "subjectId" to subjectId,
                    "streamId" to streamId
                )
            )
            CinePulseJsonParser.parseCaptions(body)
        }.getOrDefault(emptyList())
        if (mobileCaptions.isNotEmpty()) return mobileCaptions

        // Legacy H5 caption fallback while old hosts remain available
        return runCatching {
            val (body, _) = mbRequest(
                path = "/wefeed-h5api-bff/subject/caption",
                queryParams = mapOf(
                    "format" to "MP4",
                    "id" to streamId,
                    "subjectId" to subjectId,
                    "detailPath" to cleanPath
                ),
                referer = buildDetailReferer(subjectId, cleanPath)
            )
            CinePulseJsonParser.parseCaptions(body)
        }.getOrDefault(emptyList())
    }

    suspend fun getRelated(subjectId: String, safeMode: Boolean = true): List<MediaItem> = supervisorScope {
        val detailRecDef = async {
            runCatching {
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/subject/detail-rec",
                    queryParams = mapOf(
                        "subjectId" to subjectId,
                        "page" to "1",
                        "perPage" to "24"
                    )
                )
                CinePulseJsonParser.parseMediaList(body, safeMode, "moviebox")
            }.getOrDefault(emptyList())
        }
        val forYouDef = async {
            runCatching {
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/subject/recommend",
                    queryParams = mapOf(
                        "subjectId" to subjectId,
                        "page" to "1",
                        "perPage" to "12"
                    )
                )
                CinePulseJsonParser.parseMediaList(body, safeMode, "moviebox")
            }.getOrDefault(emptyList())
        }
        val detailRec = detailRecDef.await()
        val forYou = forYouDef.await()
        (detailRec + forYou).deduplicateByCanonicalTitle()
    }

    suspend fun getStaffDetail(
        member: com.example.data.model.CastMember,
        safeMode: Boolean = true
    ): com.example.data.model.StaffDetail = supervisorScope {
        val worksDeferred = async {
            runCatching {
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/staff/subject-list",
                    queryParams = mapOf(
                        "perPage" to "24",
                        "page" to "1",
                        "staffId" to member.id
                    )
                )
                CinePulseJsonParser.parseMediaList(body, safeMode, "moviebox")
            }.getOrDefault(emptyList())
        }
        val infoDeferred = async {
            runCatching {
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/staff/staff-related",
                    queryParams = mapOf("staffId" to member.id)
                )
                CinePulseJsonParser.parseStaffDetail(body, member, safeMode)
            }.getOrNull()
        }
        val works = worksDeferred.await()
        val info = infoDeferred.await()
        if (info != null) {
            info.copy(works = works.ifEmpty { info.works })
        } else {
            com.example.data.model.StaffDetail(member = member, works = works)
        }
    }

    suspend fun getComments(subjectId: String): List<CommentItem> =
        getCommentsWithTotal(subjectId).first

    suspend fun getCommentsWithTotal(
        subjectId: String,
        detailPath: String = "movie"
    ): Pair<List<CommentItem>, Int> {
        val referer = buildDetailReferer(subjectId, detailPath)
        val collected = mutableListOf<CommentItem>()
        var total = 0
        var hasMoreBeyondPages = false

        // MovieBox /post/list/subject uses cursor pagination starting at page="0" -> pager.nextPage
        var cursor = "0"
        val visitedCursors = HashSet<String>()
        for (step in 0 until 4) {
            if (!visitedCursors.add(cursor)) break
            val rawPair = runCatching {
                val (body, _) = mbRequest(
                    path = "/wefeed-h5api-bff/post/list/subject",
                    queryParams = mapOf(
                        "id" to subjectId,
                        "subjectId" to subjectId,
                        "page" to cursor,
                        "perPage" to "30"
                    ),
                    referer = referer
                )
                val rootData = runCatching { JSONObject(body).optJSONObject("data") }.getOrNull()
                val pager = rootData?.optJSONObject("pager")
                val hasMore = pager?.optBoolean("hasMore", false) == true
                val nextPage = pager?.optString("nextPage", "").orEmpty().trim()
                Triple(CinePulseJsonParser.parseCommentsWithTotal(body), hasMore, nextPage)
            }.getOrNull()

            if (rawPair == null) {
                if (step == 0 && cursor == "0") {
                    cursor = "1"
                    continue
                }
                break
            }

            val (parsed, hasMore, nextPage) = rawPair
            if (parsed.second > total) total = parsed.second
            if (parsed.first.isNotEmpty()) {
                collected.addAll(parsed.first)
            } else if (step == 0 && cursor == "0") {
                cursor = "1"
                continue
            }

            if (hasMore && nextPage.isNotBlank() && nextPage != "0") {
                hasMoreBeyondPages = true
                cursor = nextPage
            } else {
                hasMoreBeyondPages = false
                break
            }
        }

        val deduped = collected.distinctBy { "${it.author.lowercase()}|${it.text.take(64).lowercase()}" }
        val finalTotal = maxOf(
            total,
            deduped.size,
            if (hasMoreBeyondPages && deduped.size >= 60) 100 else 0
        )
        return deduped to finalTotal
    }

    /** Dedicated MovieBox Bangladesh / Bengali catalog via server-side subject/filter. */
    suspend fun fetchBanglaCatalog(page: Int = 1, perPage: Int = 24): List<MediaItem> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("page", page.coerceAtLeast(1))
                put("perPage", perPage.coerceIn(1, 40))
                put("channelId", 1)
                put("country", "Bangladesh")
                put("sort", "Hottest")
            }
            val (body, _) = mbRequest(
                path = "/wefeed-h5api-bff/subject/filter",
                method = "POST",
                jsonBody = payload,
                requireBearer = true
            )
            CinePulseJsonParser.parseMediaList(body, safeMode = true, defaultSource = "moviebox")
                .filterNot { m ->
                    val t = m.title.lowercase()
                    "[hindi]" in t || "[tamil]" in t || "[malayalam]" in t
                }
        }.getOrDefault(emptyList())
    }

    suspend fun ping(): ApiStatusInfo {
        val (_, latency) = mbRequest(
            path = "/wefeed-h5api-bff/subject/everyone-search"
        )
        return ApiStatusInfo(
            isOnline = true,
            statusText = "CineNova Direct Active",
            version = "19-API Upstream",
            latencyMs = latency
        )
    }
}
