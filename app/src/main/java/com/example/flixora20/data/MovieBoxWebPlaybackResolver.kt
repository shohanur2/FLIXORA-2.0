package com.example.flixora20.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.net.URLEncoder
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * FLIXORA's in-app implementation of AnyFilm's public MovieBox web playback flow.
 * Uses guest access only. VIP-locked and DRM-protected streams are deliberately rejected.
 */
internal object MovieBoxWebPlaybackResolver {
    private const val API = "https://h5-api.aoneroom.com"
    private const val ORIGIN = "https://movieboxhd.net"
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val MEDIA_REFERER = "https://movieboxhd.net/"
    // Match AnyFilm: one reusable OkHttp client keeps TLS connections warm across
    // guest bootstrap, detail lookup, play and caption requests.
    private val webClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val tokenLock = Any()
    @Volatile private var guestToken: String? = null
    @Volatile private var tokenExpiresAt = 0L
    private val detailPaths = ConcurrentHashMap<String, String>()
    @Volatile private var lastSafeDiagnostics = "h5=not-requested"
    @Volatile private var homeSafeDiagnostics = "h5Home=not-requested"
    @Volatile private var detailPathSource = "unknown"

    suspend fun resolve(detail: JSONObject, season: Int, episode: Int, isSeries: Boolean, includeSubtitles: Boolean = true): JSONObject =
        withContext(Dispatchers.IO) {
            val subjectId = detail.optString("subjectId")
                .ifBlank { detail.optString("id") }
                .trim()
            require(subjectId.isNotBlank()) { "MovieBox subject ID is missing" }

            // Do not trust a previously cached detailPath while diagnosing MovieBox's
            // changing H5 playback contract. Re-resolve it from the current detail payload.
            detailPaths.remove(subjectId)
            val detailPath = resolveDetailPath(detail, subjectId)
                ?: throw IllegalStateException("MovieBox detail path could not be resolved")

            val se = if (isSeries) season.coerceAtLeast(1) else 0
            val ep = if (isSeries) episode.coerceAtLeast(1) else 0
            val playPath = "/wefeed-h5api-bff/subject/play?subjectId=${encode(subjectId)}&se=$se&ep=$ep&detailPath=${encode(detailPath)}&streamSignType=1"
            val playJson = getJson(playPath, detailPath)
                ?: throw IllegalStateException("MovieBox web playback request failed")
            val data = playJson.optJSONObject("data") ?: playJson
            if (flag(data, "limited") || flag(data, "vipLocked") ||
                (data.has("hasResource") && !data.optBoolean("hasResource", true))) {
                throw IllegalStateException("This title is not available for guest playback")
            }

            val rawStreams = data.optJSONArray("streams")
                ?: throw IllegalStateException("MovieBox returned no playable streams")
            val accepted = mutableListOf<JSONObject>()
            val rejected = linkedMapOf(
                "notObject" to 0, "vip" to 0, "drm" to 0, "codec" to 0,
                "episode" to 0, "missingOrInvalidUrl" to 0, "placeholderOrDuplicate" to 0
            )
            val sampleFields = (0 until minOf(rawStreams.length(), 3))
                .mapNotNull { rawStreams.optJSONObject(it)?.keys()?.asSequence()?.toList() }
            // Safe metadata only: never include the signed URL query, cookies or auth values.
            val sampleStreamMeta = (0 until minOf(rawStreams.length(), 3)).mapNotNull { index ->
                val item = rawStreams.optJSONObject(index) ?: return@mapNotNull null
                val rawUrl = listOf("url", "playUrl", "src")
                    .firstNotNullOfOrNull { key -> item.optString(key).takeIf { it.isNotBlank() && it != "null" } }
                val safeLocation = rawUrl?.let { value ->
                    runCatching {
                        val uri = URI(value)
                        "${uri.host.orEmpty()}${uri.path.orEmpty()}".take(220)
                    }.getOrDefault("unparseable")
                } ?: "missing"
                "urlLocation=$safeLocation,duration=${item.opt("duration")},size=${item.opt("size")}," +
                    "resolution=${item.opt("resolutions")},codec=${item.optString("codecName")}"
            }
            for (i in 0 until rawStreams.length()) {
                val stream = rawStreams.optJSONObject(i)
                if (stream == null) { rejected["notObject"] = rejected.getValue("notObject") + 1; continue }
                if (flag(stream, "vipLocked")) { rejected["vip"] = rejected.getValue("vip") + 1; continue }
                if (hasDrm(stream.opt("drm"))) { rejected["drm"] = rejected.getValue("drm") + 1; continue }
                val codec = stream.optString("codecName").trim().lowercase()
                if (codec.isNotEmpty() && codec !in setOf("h264", "avc", "h265", "hevc")) {
                    rejected["codec"] = rejected.getValue("codec") + 1; continue
                }
                if (episodeMismatch(stream, se, ep)) {
                    rejected["episode"] = rejected.getValue("episode") + 1; continue
                }
                val url = listOf("url", "playUrl", "src")
                    .firstNotNullOfOrNull { key -> stream.optString(key).trim().takeIf { isHttpsUrl(it) } }
                if (url == null) { rejected["missingOrInvalidUrl"] = rejected.getValue("missingOrInvalidUrl") + 1; continue }
                if (isPlaceholder(url) || accepted.any { it.optString("url") == url }) {
                    rejected["placeholderOrDuplicate"] = rejected.getValue("placeholderOrDuplicate") + 1; continue
                }

                val resolution = resolution(stream)
                val quality = resolution?.let { "${it}p" }
                    ?: stream.optString("quality").takeIf { it.isNotBlank() && it != "null" }
                    ?: stream.optString("label").takeIf { it.isNotBlank() && it != "null" }
                    ?: "Source"
                val headers = JSONObject()
                    .put("Referer", MEDIA_REFERER)
                    .put("Origin", ORIGIN)
                    .put("User-Agent", USER_AGENT)
                val label = "Original · $quality"
                val kind = when {
                    url.substringBefore("?").endsWith(".m3u8", true) -> "hls"
                    url.substringBefore("?").endsWith(".mpd", true) -> "dash"
                    else -> "mp4"
                }
                accepted.add(JSONObject()
                    .put("url", url)
                    .put("label", label)
                    .put("kind", kind)
                    .put("quality", quality)
                    .put("resolution", resolution ?: 0)
                    .put("language", "Original")
                    .put("streamId", (stream.opt("id") ?: stream.opt("streamId"))?.toString().orEmpty())
                    .put("headers", headers))
            }
            accepted.sortByDescending { it.optInt("resolution") }
            if (accepted.isEmpty()) {
                throw IllegalStateException(
                    "MovieBox returned no unrestricted full-length stream " +
                        "(received=${rawStreams.length()}, rejected=$rejected, sampleFields=$sampleFields, sampleMeta=$sampleStreamMeta, diagnostics=$lastSafeDiagnostics, detailPathSource=$detailPathSource)"
                )
            }

            // The first-frame path must not wait for subtitle metadata.
            // Full subtitle discovery runs in the player's background enrichment request.
            val subtitles = JSONArray()
            if (includeSubtitles) {
                val seenCaptions = HashSet<String>()
                // A title may expose separate stream resources for different audio
                // languages. Query captions for every guest-returned stream instead
                // of attaching only the first stream's subtitle list.
                val streamIds = accepted.map { it.optString("streamId") }
                    .filter { it.isNotBlank() }.distinct()
                for (streamId in streamIds) {
                    val captionJson = getJson(
                        "/wefeed-h5api-bff/subject/caption?subjectId=${encode(subjectId)}&id=${encode(streamId)}",
                        detailPath
                    )
                    val captionData = captionJson?.optJSONObject("data") ?: captionJson
                    val captions = captionData?.optJSONArray("captions")
                        ?: captionData?.optJSONArray("list") ?: JSONArray()
                    for (i in 0 until captions.length()) {
                        val caption = captions.optJSONObject(i) ?: continue
                        val url = caption.optString("url").ifBlank { caption.optString("src") }
                        if (!url.startsWith("https://") || !seenCaptions.add(url)) continue
                        val language = caption.optString("lan")
                            .ifBlank { caption.optString("lang") }
                            .ifBlank { caption.optString("language") }
                            .ifBlank { "und" }
                        val name = caption.optString("lanName")
                            .ifBlank { caption.optString("label") }
                            .ifBlank { caption.optString("name") }
                            .ifBlank { language }
                        subtitles.put(JSONObject()
                            .put("label", name)
                            .put("language", language)
                            .put("url", url))
                    }
                }
            }
            JSONObject()
                .put("links", JSONArray().apply { accepted.forEach { put(it) } })
                .put("subtitles", subtitles)
                .put("source", "moviebox-web")
        }

    /**
     * Keep AnyFilm's public web resolver as the primary source. If that endpoint is
     * temporarily unavailable, accept only directly playable, guest-returned mobile
     * streams; never manufacture resource URLs or request VIP-only resources.
     */
    suspend fun resolveWithPublicFallback(
        detail: JSONObject,
        season: Int,
        episode: Int,
        isSeries: Boolean,
        includeSubtitles: Boolean = true
    ): JSONObject {
        try {
            return resolve(detail, season, episode, isSeries, includeSubtitles)
        } catch (webFailure: Exception) {
            val subjectId = detail.optString("subjectId").ifBlank { detail.optString("id") }.trim()
            if (subjectId.isBlank()) throw webFailure
            val mobileRoot = try {
                AnyFilmMovieBoxClient.shared().playInfo(
                    subjectId,
                    if (isSeries) season.coerceAtLeast(1) else 0,
                    if (isSeries) episode.coerceAtLeast(1) else 0,
                    "1080p"
                )
            } catch (_: Exception) {
                throw webFailure
            }
            val data = mobileRoot.optJSONObject("data") ?: mobileRoot
            if (flag(data, "limited") || flag(data, "vipLocked") ||
                (data.has("hasResource") && !data.optBoolean("hasResource", true))) {
                throw IllegalStateException("This title is not available for guest playback", webFailure)
            }
            val rawStreams = data.optJSONArray("streamList") ?: data.optJSONArray("streams")
                ?: throw webFailure
            val links = JSONArray()
            val seen = HashSet<String>()
            for (index in 0 until rawStreams.length()) {
                val stream = rawStreams.optJSONObject(index) ?: continue
                if (flag(stream, "vipLocked") || hasDrm(stream.opt("drm"))) continue
                val codec = stream.optString("codecName").trim().lowercase()
                if (codec.isNotEmpty() && codec !in setOf("h264", "avc", "h265", "hevc")) continue
                if (episodeMismatch(stream, if (isSeries) season else 0, if (isSeries) episode else 0)) continue
                val url = listOf("url", "playUrl", "src").firstNotNullOfOrNull { key ->
                    stream.optString(key).trim().takeIf { it.startsWith("https://", true) }
                } ?: continue
                if (isPlaceholder(url) || url.contains("/preview/", true) || url.contains("/low/", true)) continue
                if (!seen.add(url)) continue
                val height = resolution(stream) ?: 0
                val quality = if (height > 0) "${height}p" else stream.optString("quality")
                    .takeIf { it.isNotBlank() && it != "null" } ?: "Source"
                val kind = when {
                    url.substringBefore("?").endsWith(".m3u8", true) -> "hls"
                    url.substringBefore("?").endsWith(".mpd", true) -> "dash"
                    else -> "mp4"
                }
                links.put(JSONObject()
                    .put("url", url)
                    .put("label", "Original · $quality")
                    .put("kind", kind)
                    .put("quality", quality)
                    .put("resolution", height)
                    .put("language", "Original")
                    .put("streamId", (stream.opt("id") ?: stream.opt("streamId"))?.toString().orEmpty())
                    .put("headers", JSONObject()
                        .put("Referer", MEDIA_REFERER)
                        .put("Origin", ORIGIN)
                        .put("User-Agent", USER_AGENT)))
            }
            if (links.length() == 0) {
                throw IllegalStateException("MovieBox returned no unrestricted guest stream", webFailure)
            }
            val subtitles = JSONArray()
            if (includeSubtitles) {
                val seenCaptions = HashSet<String>()
                val streamIds = (0 until links.length()).mapNotNull { index ->
                    links.optJSONObject(index)?.optString("streamId")?.takeIf { it.isNotBlank() }
                }.distinct()
                for (streamId in streamIds) {
                    val captionRoot = try {
                        AnyFilmMovieBoxClient.shared().get(
                            "/wefeed-mobile-bff/subject-api/get-stream-captions",
                            mapOf("subjectId" to subjectId, "streamId" to streamId)
                        )
                    } catch (_: Exception) { null }
                    val captionData = captionRoot?.optJSONObject("data") ?: captionRoot
                    val captionList = captionData?.optJSONArray("extCaptions")
                        ?: captionData?.optJSONArray("list") ?: JSONArray()
                    for (index in 0 until captionList.length()) {
                        val caption = captionList.optJSONObject(index) ?: continue
                        val captionUrl = caption.optString("url").ifBlank { caption.optString("src") }
                        if (!captionUrl.startsWith("https://", true) || !seenCaptions.add(captionUrl)) continue
                        val language = caption.optString("lan").ifBlank {
                            caption.optString("lang").ifBlank { caption.optString("language") }
                        }
                        val label = caption.optString("lanName").ifBlank {
                            caption.optString("label").ifBlank { language.ifBlank { "Subtitle" } }
                        }
                        subtitles.put(JSONObject()
                            .put("label", label)
                            .put("language", language.ifBlank { "und" })
                            .put("url", captionUrl))
                    }
                }
            }
            return JSONObject()
                .put("links", links)
                .put("subtitles", subtitles)
                .put("source", "moviebox-mobile-guest-fallback")
        }
    }

    private fun resolveDetailPath(detail: JSONObject, subjectId: String): String? {
        detailPaths[subjectId]?.let { detailPathSource = "cache"; return it }
        val direct = listOf("detailPath", "detailUrl")
            .firstNotNullOfOrNull { key -> detail.optString(key).takeIf { it.isNotBlank() && it != "null" } }
        var path = extractDetailPath(direct)
        detailPathSource = if (path != null) "detail-direct" else "detail-search"
        if (path == null) {
            val nested = detail.optJSONObject("item") ?: detail.optJSONObject("subject")
            path = extractDetailPath(nested?.optString("detailUrl"))
                ?: extractDetailPath(nested?.optString("detailPath"))
        }
        if (path == null) {
            val title = listOf("title", "name")
                .firstNotNullOfOrNull { key -> detail.optString(key).takeIf { it.isNotBlank() && it != "null" } }
                ?: detail.optJSONObject("item")?.optString("title").orEmpty()
            if (title.isNotBlank()) {
                val search = JSONObject()
                    .put("keyword", title)
                    .put("page", 1)
                    .put("perPage", 24)
                    .put("subjectType", 0)
                val response = postJson("/wefeed-h5api-bff/subject/search", search.toString(), null)
                val items = response?.optJSONObject("data")?.optJSONArray("items")
                    ?: response?.optJSONObject("data")?.optJSONArray("list")
                for (i in 0 until (items?.length() ?: 0)) {
                    val item = items?.optJSONObject(i) ?: continue
                    val id = item.opt("subjectId")?.toString()
                        ?: item.opt("id")?.toString().orEmpty()
                    if (id == subjectId) {
                        path = extractDetailPath(item.optString("detailPath"))
                            ?: extractDetailPath(item.optString("detailUrl"))
                        if (path != null) break
                    }
                }
            }
        }
        if (path != null) detailPaths[subjectId] = path
        return path
    }

    private fun extractDetailPath(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        val segment = when {
            value.contains("/detail/") -> value.substringAfter("/detail/")
            !value.contains("://") && !value.contains('/') -> value
            else -> value.substringAfterLast('/')
        }.substringBefore('?').substringBefore('#').trim('/')
        if (segment.isEmpty() || segment.length > 240) return null
        return segment.takeIf { it.all { ch ->
            ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '_'
        } }
    }

    private fun getGuestToken(forceRefresh: Boolean = false): String? {
        synchronized(tokenLock) {
            if (!forceRefresh && !guestToken.isNullOrBlank() && System.currentTimeMillis() < tokenExpiresAt) {
                return guestToken
            }
            val seconds = (System.currentTimeMillis() / 1000L).toString()
            val tokenSeed = "$seconds,${md5(seconds.reversed())}"
            val response = request(
                url = "$API/wefeed-h5api-bff/home",
                method = "GET",
                headers = baseHeaders("$ORIGIN/")
                    .apply {
                        put("X-Client-Info", "{\"timezone\":\"Asia/Dhaka\"}")
                        put("X-Request-Lang", "en")
                        put("x-site-domain", "")
                        put("X-Client-Token", tokenSeed)
                    }
            ) ?: return null
            val xUser = response.second
            val token = runCatching { JSONObject(xUser).optString("token") }.getOrNull()
                ?.takeIf { it.isNotBlank() }
            homeSafeDiagnostics = "h5HomeHttp=" + response.first + ",guestToken=" + (token != null)
            token ?: return null
            guestToken = token
            tokenExpiresAt = System.currentTimeMillis() + 25 * 60 * 1000L
            return token
        }
    }

    private fun getJson(path: String, detailPath: String): JSONObject? =
        authorizedJson(path, detailPath, null)

    private fun postJson(path: String, body: String, detailPath: String?): JSONObject? =
        authorizedJson(path, detailPath, body)

    private fun authorizedJson(path: String, detailPath: String?, body: String?): JSONObject? {
        var token = getGuestToken() ?: return null
        repeat(2) { attempt ->
            val referer = detailPath?.let { "$ORIGIN/detail/$it" } ?: "$ORIGIN/"
            val headers = baseHeaders(referer).apply {
                put("Authorization", "Bearer $token")
                put("X-Client-Info", "{\"timezone\":\"Asia/Dhaka\"}")
                put("X-Request-Lang", "en")
                put("x-site-domain", "")
            }
            val response = request(
                url = API + path,
                method = if (body == null) "GET" else "POST",
                headers = headers,
                body = body
            ) ?: return null
            val status = response.first
            val payload = response.third
            val root = runCatching { JSONObject(payload) }.getOrNull()
            val data = root?.optJSONObject("data") ?: root
            val streamArray = data?.optJSONArray("streams")
            val limited = data?.let { flag(it, "limited") } ?: false
            val vipLocked = data?.let { flag(it, "vipLocked") } ?: false
            val hasResource = data?.opt("hasResource")?.toString() ?: "missing"
            fun safeShape(value: Any?): String = when (value) {
                null, JSONObject.NULL -> "null"
                is JSONArray -> "array(" + value.length() + ")"
                is JSONObject -> "object(" + value.length() + ")"
                is String -> "string"
                is Number -> "number"
                is Boolean -> "boolean"
                else -> "other"
            }
            val responseCode = root?.opt("code")?.toString()?.take(24) ?: "missing"
            val responseMessage = root?.optString("message").orEmpty()
                .replace(Regex("https?://\\S+"), "[url]")
                .replace(Regex("[\\r\\n]"), " ")
                .take(100)
            lastSafeDiagnostics = homeSafeDiagnostics + ",h5Http=" + status +
                ",playCode=" + responseCode + ",playMessage=" + responseMessage +
                ",rootKeys=" + (root?.keys()?.asSequence()?.toList() ?: emptyList<String>()) +
                ",dataKeys=" + (data?.keys()?.asSequence()?.toList() ?: emptyList<String>()) +
                ",streams=" + (streamArray?.length() ?: -1) +
                ",limited=" + limited + ",vipLocked=" + vipLocked + ",hasResource=" + hasResource +
                ",freeNum=" + data?.opt("freeNum") +
                ",limitedCode=" + data?.opt("limitedCode") +
                ",shareUnlocked=" + data?.opt("shareUnlocked") +
                ",dashShape=" + safeShape(data?.opt("dash")) +
                ",hlsShape=" + safeShape(data?.opt("hls")) +
                ",playConfigShape=" + safeShape(data?.opt("playConfig")) +
                ",playConfigFields=" + safeObjectFieldShapes(data?.optJSONObject("playConfig"))
            val unauthorized = status == 401 || payload.contains("\"code\":401") ||
                payload.contains("\"code\": 401") || payload.contains("JWT token has expired")
            if (unauthorized && attempt == 0) {
                token = getGuestToken(forceRefresh = true) ?: return null
            } else {
                if (status !in 200..299) return null
                return runCatching { JSONObject(payload) }.getOrNull()
            }
        }
        return null
    }


    // Log only playConfig field names and value shapes; never expose URLs, tokens,
    // cookies, signatures or other field values in user-provided diagnostics.
    private fun safeObjectFieldShapes(obj: JSONObject?): String {
        if (obj == null) return "none"
        return obj.keys().asSequence().take(20).map { key ->
            val value = obj.opt(key)
            val shape = when (value) {
                null, JSONObject.NULL -> "null"
                is JSONObject -> "object(${value.length()})"
                is JSONArray -> "array(${value.length()})"
                is String -> "string"
                is Number -> "number"
                is Boolean -> "boolean"
                else -> "other"
            }
            "$key:$shape"
        }.toList().toString()
    }

    private fun baseHeaders(referer: String): MutableMap<String, String> = mutableMapOf(
        "Accept" to "application/json",
        "Content-Type" to "application/json",
        "Referer" to referer,
        "Origin" to ORIGIN,
        "User-Agent" to USER_AGENT
    )

    private fun request(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String? = null
    ): Triple<Int, String, String>? {
        return try {
            val builder = Request.Builder().url(url)
            headers.forEach { (key, value) -> builder.header(key, value) }
            if (body != null) {
                builder.method(method, body.toRequestBody("application/json;charset=UTF-8".toMediaType()))
            } else {
                builder.method(method, if (method.equals("GET", true)) null else ByteArray(0).toRequestBody(null))
            }
            webClient.newCall(builder.build()).execute().use { response ->
                val payload = response.body?.string().orEmpty()
                Triple(response.code, response.header("x-user").orEmpty(), payload)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun md5(value: String): String = MessageDigest.getInstance("MD5")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private fun flag(obj: JSONObject, key: String): Boolean {
        val value = obj.opt(key) ?: return false
        return when (value) {
            is Boolean -> value
            is Number -> value.toInt() == 1
            else -> value.toString().equals("true", true)
        }
    }

    /**
     * MovieBox may return drm as false, an empty object, or a metadata object.
     * Treating every non-null object/string as DRM incorrectly rejects all
     * guest streams when the API sends an empty/disabled DRM descriptor.
     * Positive license/protection metadata remains blocked.
     */
    private fun hasDrm(value: Any?): Boolean = when (value) {
        null, JSONObject.NULL -> false
        is Boolean -> value
        is Number -> value.toDouble() != 0.0
        is String -> {
            val normalized = value.trim().lowercase()
            normalized.isNotEmpty() && normalized !in setOf("false", "0", "none", "null", "off", "disabled", "no")
        }
        is JSONObject -> value.keys().asSequence().any { key ->
            hasDrm(value.opt(key))
        }
        is JSONArray -> (0 until value.length()).any { index ->
            hasDrm(value.opt(index))
        }
        else -> true
    }

    private fun isHttpsUrl(raw: String): Boolean {
        if (raw.isBlank() || raw.length > 4096) return false
        return runCatching {
            val uri = URI(raw)
            uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() && uri.userInfo.isNullOrEmpty()
        }.getOrDefault(false)
    }

    private fun isPlaceholder(url: String): Boolean {
        val lower = url.lowercase()
        return listOf("macdn.aoneroom.com", "b164fbfb4347792950bdfbfb563d39d9", "please_update", "update_app")
            .any { lower.contains(it) }
    }

    private fun episodeMismatch(stream: JSONObject, season: Int, episode: Int): Boolean {
        val streamSeason = listOf("season", "seasonNumber", "se")
            .firstNotNullOfOrNull { stream.optIntOrNull(it) }
        val streamEpisode = listOf("episode", "episodeNumber", "ep")
            .firstNotNullOfOrNull { stream.optIntOrNull(it) }
        return (season > 0 && streamSeason != null && streamSeason != season) ||
            (episode > 0 && streamEpisode != null && streamEpisode != episode)
    }

    private fun JSONObject.optIntOrNull(key: String): Int? {
        val value = opt(key) ?: return null
        return when (value) {
            is Number -> value.toInt()
            else -> value.toString().toIntOrNull()
        }
    }

    private fun resolution(stream: JSONObject): Int? {
        listOf("resolution", "height").forEach { key ->
            val value = stream.optIntOrNull(key)
            if (value != null && value in 1..4320) return value
        }
        val raw = stream.optString("resolutions").ifBlank { stream.optString("quality") }
        return Regex("(2160|1440|1080|720|540|480|360)")
            .find(raw)?.groupValues?.get(1)?.toIntOrNull()
    }
}
