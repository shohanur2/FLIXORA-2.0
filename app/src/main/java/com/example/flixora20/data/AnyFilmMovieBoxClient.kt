package com.example.flixora20.data

import android.content.Context
import android.os.Build
import android.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Guest-only MovieBox mobile API transport aligned with AnyFilm's MovieBox
 * client protocol: client identity, X-Client-Token, HMAC request signature,
 * regional visitor token and ordered host failover.
 *
 * It deliberately does not impersonate another physical device or fabricate
 * forwarded-IP headers. The client identity/version values mirror the
 * inspected AnyFilm implementation.
 */
internal class AnyFilmMovieBoxClient(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("flixora_anyfilm_moviebox", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile private var guestToken: String? = null
    @Volatile private var guestTokenRegion: String = ""
    @Volatile private var activeHostIndex = 0

    companion object {
        @Volatile private var instance: AnyFilmMovieBoxClient? = null

        fun initialize(context: Context) {
            if (instance == null) {
                synchronized(this) {
                    if (instance == null) instance = AnyFilmMovieBoxClient(context.applicationContext)
                }
            }
        }

        fun shared(): AnyFilmMovieBoxClient =
            instance ?: throw IllegalStateException("AnyFilm MovieBox client has not been initialized")

        private const val CLIENT_VERSION = "4.0.03.0930.03"
        private const val CLIENT_VERSION_CODE = 50020132
        private const val APP_ID = "4U01pxRu278GqCZKY9"
        private const val BUILD_TAG_SALT = "oneroom"
        private const val STOCK_CERT_SHA256 = "03d4b741632d136bc23e2de4c6adcdb7712f1980b619c183221801730bbd0410"
        private const val SIGN_KEY = "76iRl07s0xSN9jqmEWAt79EBJZulIQIsV64FZr2O"
        private val HOSTS = listOf(
            "https://apig.inmoviebox.com",
            "https://api6.aoneroom.com",
            "https://api5.aoneroom.com",
            "https://api4.aoneroom.com",
            "https://api4sg.aoneroom.com",
            "https://api3.aoneroom.com",
            "https://api6sg.aoneroom.com",
            "https://api.inmoviebox.com"
        )
        private val RETRY_CODES = setOf(403, 406, 407, 429, 500, 502, 503, 504)
    }

    private fun region(): String = "BD"
    private fun timezone(): String = "Asia/Dhaka"
    private fun language(): String = "bn"

    private fun deviceId(): String {
        val existing = prefs.getString("device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString().replace("-", "")
        prefs.edit().putString("device_id", created).apply()
        return created
    }

    private fun md5(value: String): String = md5(value.toByteArray(Charsets.UTF_8))
    private fun md5(bytes: ByteArray): String = MessageDigest.getInstance("MD5")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    private fun clientBuild(now: Long): String {
        val random = (0..999).random()
        val stamp = "${now / 1000L}${(now % 1000L).toString().padStart(3, '0')}000$random"
        return "$stamp.${md5("$STOCK_CERT_SHA256$BUILD_TAG_SALT$stamp")}"
    }

    private fun signature(method: String, contentLength: String, timestamp: String, bodyHash: String, pathQuery: String): String {
        val canonical = "$method\napplication/json\napplication/json;charset=UTF-8\n$contentLength\n$timestamp\n$bodyHash\n$pathQuery"
        val key = try { Base64.decode(SIGN_KEY, Base64.DEFAULT) } catch (_: Exception) { SIGN_KEY.toByteArray() }
        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(key, "HmacMD5"))
        val encoded = Base64.encodeToString(mac.doFinal(canonical.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        return "$timestamp|2|$encoded"
    }

    @Synchronized
    private fun ensureGuestToken(force: Boolean = false): String? {
        val currentRegion = region()
        val saved = prefs.getString("guest_token_$currentRegion", null)
        if (!force && guestTokenRegion == currentRegion && !guestToken.isNullOrBlank()) return guestToken
        if (!force && !saved.isNullOrBlank() && !isExpired(saved)) {
            guestToken = saved
            guestTokenRegion = currentRegion
            return saved
        }
        val id = deviceId()
        val body = JSONObject().put("device_id", id).put("deviceId", id).toString()
        val response = requestInternal(
            method = "POST",
            endpoint = "/wefeed-mobile-bff/user-api/visitor-login",
            body = body,
            token = null,
            allowTokenRefresh = false
        ) ?: return null
        val root = runCatching { JSONObject(response) }.getOrNull() ?: return null
        val token = root.optJSONObject("data")?.optString("token").orEmpty()
        if (token.isBlank()) return null
        guestToken = token
        guestTokenRegion = currentRegion
        prefs.edit().putString("guest_token_$currentRegion", token).apply()
        return token
    }

    private fun isExpired(jwt: String): Boolean = try {
        val parts = jwt.split(".")
        if (parts.size < 2) true else {
            val payload = String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP), Charsets.UTF_8)
            val exp = Regex("\"exp\"\\s*:\\s*(\\d+)").find(payload)?.groupValues?.get(1)?.toLongOrNull()
            exp != null && exp * 1000L <= System.currentTimeMillis() + 60_000L
        }
    } catch (_: Exception) { true }

    fun get(endpoint: String, query: Map<String, String> = emptyMap()): JSONObject {
        val token = ensureGuestToken() ?: throw IllegalStateException("MovieBox guest session could not be created")
        val raw = requestInternal("GET", endpoint, query, "", token, true)
            ?: throw IllegalStateException("MovieBox hosts are unavailable")
        return JSONObject(raw)
    }

    fun post(endpoint: String, body: JSONObject, query: Map<String, String> = emptyMap()): JSONObject {
        val token = ensureGuestToken() ?: throw IllegalStateException("MovieBox guest session could not be created")
        val raw = requestInternal("POST", endpoint, query, body.toString(), token, true)
            ?: throw IllegalStateException("MovieBox hosts are unavailable")
        return JSONObject(raw)
    }

    fun search(keyword: String, page: Int = 1, pageSize: Int = 20): JSONObject {
        val root = post("/wefeed-mobile-bff/subject-api/search", JSONObject()
            .put("keyword", keyword)
            .put("page", page)
            .put("pageSize", pageSize))
        val data = root.optJSONObject("data") ?: root
        val rawItems = data.optJSONArray("items") ?: data.optJSONArray("list")
            ?: data.optJSONArray("subjects") ?: return root
        val normalized = org.json.JSONArray()
        for (index in 0 until rawItems.length()) {
            val item = rawItems.optJSONObject(index) ?: continue
            val subjectId = item.optString("subjectId").ifBlank { item.optString("id") }
            val title = item.optString("title").ifBlank { item.optString("name") }
            if (subjectId.isBlank() || title.isBlank()) continue
            val coverObject = item.optJSONObject("cover")
            val backdropObject = item.optJSONObject("backdrop")
            val subjectType = item.optInt("subjectType", 1)
            normalized.put(JSONObject(item.toString())
                .put("id", subjectId)
                .put("title", title)
                .put("isSeries", subjectType == 2)
                .put("detailPath", item.optString("detailPath").ifBlank { item.optString("detailUrl") })
                .put("cover", coverObject?.optString("url").takeUnless { it.isNullOrBlank() }
                    ?: item.optString("poster").ifBlank { item.optString("cover") })
                .put("backdrop", backdropObject?.optString("url").takeUnless { it.isNullOrBlank() }
                    ?: item.optString("backdropUrl").ifBlank { item.optString("backdrop") })
                .put("rating", item.optString("imdbRatingValue").ifBlank { item.optString("rating") })
                .put("year", item.optString("releaseDate").take(4).ifBlank { item.optString("year") }))
        }
        data.put("items", normalized)
        if (data !== root) root.put("data", data)
        return root
    }

    fun detail(subjectId: String): JSONObject =
        get("/wefeed-mobile-bff/subject-api/get", mapOf("subjectId" to subjectId))

    fun seasons(subjectId: String): JSONObject =
        get("/wefeed-mobile-bff/subject-api/season-info/v2", mapOf("subjectId" to subjectId))

    fun playInfo(subjectId: String, season: Int, episode: Int, quality: String = "1080p"): JSONObject =
        get("/wefeed-mobile-bff/subject-api/play-info/v2", mapOf(
            "subjectId" to subjectId, "se" to season.toString(),
            "ep" to episode.toString(), "quality" to quality
        ))

    fun trending(page: Int = 1, pageSize: Int = 30): JSONObject =
        get("/wefeed-mobile-bff/subject-api/trending/v2", mapOf(
            "page" to page.toString(), "pageSize" to pageSize.toString()
        ))

    private fun requestInternal(
        method: String,
        endpoint: String,
        query: Map<String, String> = emptyMap(),
        body: String = "",
        token: String?,
        allowTokenRefresh: Boolean
    ): String? {
        val now = System.currentTimeMillis()
        val timestamp = now.toString()
        val clientToken = "$timestamp,${md5(timestamp.reversed())}"
        val build = clientBuild(now)
        val bytes = body.toByteArray(Charsets.UTF_8)
        val contentLength = if (body.isEmpty()) "" else bytes.size.toString()
        val bodyHash = if (body.isEmpty()) "" else md5(bytes.copyOfRange(0, minOf(bytes.size, 102400)))
        var lastBody: String? = null
        var lastCode = 0
        val start = activeHostIndex

        for (offset in HOSTS.indices) {
            val hostIndex = (start + offset) % HOSTS.size
            val base = HOSTS[hostIndex]
            val hostName = base.removePrefix("https://")
            val urlBuilder = "$base$endpoint".toHttpUrl().newBuilder()
            if (!query.containsKey("host")) urlBuilder.addQueryParameter("host", hostName)
            query.forEach { (key, value) -> urlBuilder.addQueryParameter(key, value) }
            val url = urlBuilder.build()
            val canonicalQuery = url.queryParameterNames.sorted().joinToString("&") { name ->
                "$name=${url.queryParameter(name).orEmpty()}"
            }
            val pathQuery = url.encodedPath + if (canonicalQuery.isNotEmpty()) "?$canonicalQuery" else ""
            val signature = signature(method, contentLength, timestamp, bodyHash, pathQuery)
            val clientInfo = JSONObject()
                .put("package_name", "com.community.oneroom")
                .put("version_name", CLIENT_VERSION)
                .put("version_code", CLIENT_VERSION_CODE)
                .put("os", "android")
                .put("os_version", Build.VERSION.RELEASE)
                .put("install_ch", "ps")
                .put("device_id", deviceId())
                .put("install_store", "ps")
                .put("brand", Build.BRAND)
                .put("model", Build.MODEL)
                .put("system_language", language())
                .put("net", "NETWORK_WIFI")
                .put("region", region())
                .put("timezone", timezone())
                .put("X-Play-Mode", "2")
                .put("X-Client-Build", build)
                .toString()

            val requestBuilder = Request.Builder().url(url)
                .header("User-Agent", "com.community.oneroom/$CLIENT_VERSION_CODE (Linux; U; Android ${Build.VERSION.RELEASE}; bn_BD; ${Build.MODEL}; Build/${Build.ID})")
                .header("Accept", "application/json")
                .header("Accept-Language", "bn-BD,en-BD;q=0.9,en;q=0.8")
                .header("Content-Type", "application/json;charset=UTF-8")
                .header("X-M-Version", CLIENT_VERSION)
                .header("X-Sign-Version", "2.0")
                .header("appid", APP_ID)
                .header("region", region())
                .header("lang", language())
                .header("os", "android")
                .header("X-Timestamp", timestamp)
                .header("Referer", "$base/")
                .header("X-Client-Token", clientToken)
                .header("X-Client-Build", build)
                .header("x-tr-signature", signature)
                .header("X-Play-Mode", "2")
                .header("X-Family-Mode", "0")
                .header("X-Idle-Data", "1")
                .header("X-Client-Info", clientInfo)
            if (!token.isNullOrBlank()) requestBuilder.header("Authorization", "Bearer $token").header("X-Client-Status", "0")
            else requestBuilder.header("X-Client-Status", "1")
            if (method == "POST") requestBuilder.post(body.toRequestBody("application/json;charset=UTF-8".toMediaType()))
            else requestBuilder.get()

            try {
                client.newCall(requestBuilder.build()).execute().use { response ->
                    lastCode = response.code
                    lastBody = response.body?.string().orEmpty()
                    val xUser = response.header("x-user")
                    val rotated = runCatching { JSONObject(xUser.orEmpty()).optString("token") }.getOrNull()
                    if (!rotated.isNullOrBlank()) {
                        guestToken = rotated
                        guestTokenRegion = region()
                        prefs.edit().putString("guest_token_${region()}", rotated).apply()
                    }
                    if (lastCode !in RETRY_CODES) {
                        activeHostIndex = hostIndex
                        if (allowTokenRefresh && (lastCode == 401 || lastCode == 403 || lastBody.orEmpty().contains("JWT token has expired"))) {
                            val fresh = ensureGuestToken(force = true)
                            if (!fresh.isNullOrBlank() && fresh != token) {
                                return requestInternal(method, endpoint, query, body, fresh, false)
                            }
                        }
                        return lastBody
                    }
                }
            } catch (_: Exception) {
                // Try the next upstream host.
            }
        }
        if (allowTokenRefresh && (lastCode == 401 || lastCode == 403)) {
            val fresh = ensureGuestToken(force = true)
            if (!fresh.isNullOrBlank() && fresh != token) return requestInternal(method, endpoint, query, body, fresh, false)
        }
        return lastBody
    }
}
