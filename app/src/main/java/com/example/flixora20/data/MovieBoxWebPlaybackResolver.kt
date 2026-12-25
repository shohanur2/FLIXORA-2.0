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
    @Volatile private var homeBootstrapJson: JSONObject? = null
    private val detailPaths = ConcurrentHashMap<String, String>()

    suspend fun homeBootstrap(): JSONObject? = withContext(Dispatchers.IO) {
        getGuestToken()
        homeBootstrapJson?.let { JSONObject(it.toString()) }
    }

    suspend fun searchSubjects(query: String, page: Int = 1, perPage: Int = 30): JSONArray =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.length < 2) return@withContext JSONArray()
            val body = JSONObject()
                .put("keyword", clean)
                .put("page", page.coerceAtLeast(1))
                .put("perPage", perPage.coerceIn(1, 50))
                .put("subjectType", 0)
            val response = postJson("/wefeed-h5api-bff/subject/search", body.toString(), null)
            val primaryData = response?.optJSONObject("data") ?: response
            val primaryItems = primaryData?.optJSONArray("items") ?: primaryData?.optJSONArray("list")
                ?: primaryData?.optJSONArray("subjects")
            if (primaryItems != null && primaryItems.length() > 0) return@withContext primaryItems

            // Some catalog responses ignore subjectType=0 or return the list under a
            // different envelope. Retry once without that filter before treating it as empty.
            val fallbackBodyObject = JSONObject(body.toString())
            fallbackBodyObject.remove("subjectType")
            val fallbackBody = fallbackBodyObject.toString()
            val fallback = postJson("/wefeed-h5api-bff/subject/search", fallbackBody, null)
                ?: throw IllegalStateException("Search service is temporarily unavailable")
            val fallbackData = fallback.optJSONObject("data") ?: fallback
            fallbackData.optJSONArray("items") ?: fallbackData.optJSONArray("list")
                ?: fallbackData.optJSONArray("subjects") ?: JSONArray()
        }

    suspend fun resolve(detail: JSONObject, season: Int, episode: Int, isSeries: Boolean, includeSubtitles: Boolean = true): JSONObject =
        withContext(Dispatchers.IO) {
            val subjectId = detail.optString("subjectId")
                .ifBlank { detail.optString("id") }
                .trim()
            require(subjectId.isNotBlank()) { "MovieBox subject ID is missing" }

            val detailPath = resolveDetailPath(detail, subjectId)
                ?: throw IllegalStateException("MovieBox detail path could not be resolved")

            val se = if (isSeries) season.coerceAtLeast(1) else 0
            val ep = if (isSeries) episode.coerceAtLeast(1) else 0
            val playPath = "/wefeed-h5api-bff/subject/play?subjectId=${encode(subjectId)}&se=$se&ep=$ep&detailPath=${encode(detailPath)}&streamSignType=1"
            var activeDetailPath = detailPath
            var playJson = getJson(playPath, activeDetailPath)
            var playData = playJson?.optJSONObject("data") ?: playJson
            var rawStreams = playData?.optJSONArray("streams")

            // If a cached/stale detail path returns no play data, refresh the public
            // guest search match by exact subject ID and retry once with its fresh path.
            if (playJson == null || !hasPotentialPlayableStream(rawStreams, se, ep)) {
                val refreshedPath = refreshDetailPath(detail, subjectId)
                if (!refreshedPath.isNullOrBlank() && refreshedPath != activeDetailPath) {
                    activeDetailPath = refreshedPath
                    val retryPath = "/wefeed-h5api-bff/subject/play?subjectId=${encode(subjectId)}&se=$se&ep=$ep&detailPath=${encode(activeDetailPath)}&streamSignType=1"
                    playJson = getJson(retryPath, activeDetailPath)
                    playData = playJson?.optJSONObject("data") ?: playJson
                    rawStreams = playData?.optJSONArray("streams")
                }
            }
            val resolvedPlayJson = playJson
                ?: throw IllegalStateException("MovieBox web playback request failed")
            val data = playData ?: resolvedPlayJson
            if (flag(data, "limited") || flag(data, "vipLocked") ||
                (data.has("hasResource") && !data.optBoolean("hasResource", true))) {
                throw IllegalStateException("This title is not available for guest playback")
            }

            val finalStreams = rawStreams ?: data.optJSONArray("streams")
                ?: throw IllegalStateException("MovieBox returned no playable streams")
            val accepted = mutableListOf<JSONObject>()
            for (i in 0 until finalStreams.length()) {
                val stream = finalStreams.optJSONObject(i) ?: continue
                if (flag(stream, "vipLocked") || hasDrm(stream.opt("drm"))) continue
                val codec = stream.optString("codecName").trim().lowercase()
                if (codec.isNotEmpty() && codec !in setOf("h264", "avc", "h265", "hevc")) continue
                if (episodeMismatch(stream, se, ep)) continue
                val url = listOf("url", "playUrl", "src")
                    .firstNotNullOfOrNull { key -> stream.optString(key).takeIf { it.startsWith("https://") } }
                    ?: continue
                if (isPlaceholder(url) || accepted.any { it.optString("url") == url }) continue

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
                throw IllegalStateException("MovieBox returned no unrestricted full-length stream")
            }

            // The first-frame path must not wait for subtitle metadata.
            // Full subtitle discovery runs in the player's background enrichment request.
            val subtitles = JSONArray()
            if (includeSubtitles) {
                val streamId = accepted.firstOrNull()?.optString("streamId").orEmpty()
                if (streamId.isNotBlank()) {
                    val captionJson = getJson(
                        "/wefeed-h5api-bff/subject/caption?subjectId=${encode(subjectId)}&id=${encode(streamId)}",
                        detailPath
                    )
                    val captionData = captionJson?.optJSONObject("data") ?: captionJson
                    val captions = captionData?.optJSONArray("captions") ?: JSONArray()
                    for (i in 0 until captions.length()) {
                        val caption = captions.optJSONObject(i) ?: continue
                        val url = caption.optString("url").ifBlank { caption.optString("src") }
                        if (!url.startsWith("https://")) continue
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

    private fun resolveDetailPath(detail: JSONObject, subjectId: String): String? {
        detailPaths[subjectId]?.let { return it }
        val direct = listOf("detailPath", "detailUrl")
            .firstNotNullOfOrNull { key -> detail.optString(key).takeIf { it.isNotBlank() && it != "null" } }
        var path = extractDetailPath(direct)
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

    private fun refreshDetailPath(detail: JSONObject, subjectId: String): String? {
        val title = listOf("title", "name")
            .firstNotNullOfOrNull { key -> detail.optString(key).takeIf { it.isNotBlank() && it != "null" } }
            ?: detail.optJSONObject("item")?.optString("title").orEmpty()
        if (title.isBlank()) return null
        fun findExactPath(response: JSONObject?): String? {
            val data = response?.optJSONObject("data") ?: response ?: return null
            val items = data.optJSONArray("items") ?: data.optJSONArray("list")
                ?: data.optJSONArray("subjects") ?: return null
            for (i in 0 until items.length()) {
                val raw = items.optJSONObject(i) ?: continue
                val candidate = raw.optJSONObject("subject") ?: raw.optJSONObject("info") ?: raw
                val id = candidate.opt("subjectId")?.toString()
                    ?: candidate.opt("id")?.toString().orEmpty()
                if (id != subjectId) continue
                val path = extractDetailPath(candidate.optString("detailPath"))
                    ?: extractDetailPath(candidate.optString("detailUrl"))
                if (path != null) return path
            }
            return null
        }

        val search = JSONObject()
            .put("keyword", title)
            .put("page", 1)
            .put("perPage", 30)
            .put("subjectType", 0)
        var path = findExactPath(
            postJson("/wefeed-h5api-bff/subject/search", search.toString(), null)
        )
        // Retry exact-ID lookup without the subject-type filter when the catalog
        // omits a series/movie from its filtered response.
        if (path == null) {
            search.remove("subjectType")
            path = findExactPath(
                postJson("/wefeed-h5api-bff/subject/search", search.toString(), null)
            )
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
            homeBootstrapJson = runCatching { JSONObject(response.third) }.getOrNull()
            val token = runCatching { JSONObject(xUser).optString("token") }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: return null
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
            )
            if (response == null) {
                // One short retry covers transient socket resets/timeouts without
                // delaying the first-frame path with a long retry chain.
                if (attempt == 0) {
                    Thread.sleep(250L)
                    return@repeat
                }
                return null
            }
            val status = response.first
            val payload = response.third
            val unauthorized = status == 401 || status == 441 ||
                payload.contains("\\\"code\\\":401") || payload.contains("\\\"code\\\": 401") ||
                payload.contains("\\\"code\\\":441") || payload.contains("\\\"code\\\": 441") ||
                payload.contains("JWT token has expired")
            if (unauthorized && attempt == 0) {
                token = getGuestToken(forceRefresh = true) ?: return null
            } else if ((status == 429 || status in 500..599) && attempt == 0) {
                Thread.sleep(350L)
            } else {
                if (status !in 200..299) return null
                return runCatching { JSONObject(payload) }.getOrNull()
            }
        }
        return null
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

    private fun hasDrm(value: Any?): Boolean = when (value) {
        null, JSONObject.NULL -> false
        is Boolean -> value
        is String -> value.isNotBlank()
        else -> true
    }

    private fun hasPotentialPlayableStream(streams: JSONArray?, season: Int, episode: Int): Boolean {
        if (streams == null) return false
        for (i in 0 until streams.length()) {
            val stream = streams.optJSONObject(i) ?: continue
            if (flag(stream, "vipLocked") || hasDrm(stream.opt("drm"))) continue
            if (episodeMismatch(stream, season, episode)) continue
            val url = listOf("url", "playUrl", "src")
                .firstNotNullOfOrNull { key -> stream.optString(key).takeIf { it.startsWith("https://") } }
                ?: continue
            if (!isPlaceholder(url)) return true
        }
        return false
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
