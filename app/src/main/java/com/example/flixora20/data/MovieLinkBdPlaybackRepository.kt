package com.example.flixora20.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Public MovieLinkBD playback fallback.
 * Reads only the site's publicly delivered catalog/player metadata; no API key,
 * credential, proxy, IP spoofing, or DRM handling is used.
 */
object MovieLinkBdPlaybackRepository {
    private const val BASE = "https://movielinkbd.tv"
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36"

    private fun get(url: String, referer: String = "$BASE/"): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 12000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
            setRequestProperty("Referer", referer)
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("MovieLinkBD HTTP $code")
            body
        } finally {
            connection.disconnect()
        }
    }

    private fun clean(value: String): String = value
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&").replace("&#039;", "'").replace("&quot;", "\"")
        .replace(Regex("\\s+"), " ").trim()

    private fun normalized(value: String): String = clean(value)
        .lowercase()
        .replace(Regex("\\(\\d{4}\\)|\\b\\d{4}\\b"), " ")
        .replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun balancedJson(source: String, marker: String): String {
        val markerAt = source.indexOf(marker)
        if (markerAt < 0) return ""
        val start = source.indexOf('{', markerAt + marker.length)
        if (start < 0) return ""
        var depth = 0
        var quoted = false
        var escaped = false
        for (i in start until source.length) {
            val c = source[i]
            if (quoted) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') quoted = false
            } else {
                when (c) {
                    '"' -> quoted = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return source.substring(start, i + 1)
                    }
                }
            }
        }
        return ""
    }

    private fun absolute(raw: String): String = when {
        raw.startsWith("https://", true) || raw.startsWith("http://", true) -> raw
        raw.startsWith("//") -> "https:$raw"
        raw.startsWith("/") -> BASE + raw
        raw.isNotBlank() -> "$BASE/${raw.trimStart('/')}"
        else -> ""
    }

    private suspend fun findDetailUrl(title: String): String = withContext(Dispatchers.IO) {
        val query = URLEncoder.encode(title, "UTF-8")
        val html = get("$BASE/search?q=$query")
        val cards = Regex("<div\\s+class=[\"']movie-card[\"'][^>]*>.*?(?=<div\\s+class=[\"']movie-card[\"']|$)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val target = normalized(title)
        var bestUrl = ""
        var bestScore = 0
        for (match in cards.findAll(html)) {
            val block = match.value.take(2600)
            if (Regex("data-18=[\"']1[\"']", RegexOption.IGNORE_CASE).containsMatchIn(block)) continue
            val href = Regex("href=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(block)?.groupValues?.getOrNull(1).orEmpty()
            val rawName = Regex("(?:title|alt)=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(block)?.groupValues?.getOrNull(1).orEmpty()
            val name = normalized(rawName)
            if (href.isBlank() || name.isBlank()) continue
            val score = when {
                name == target -> 100
                name.startsWith(target) || target.startsWith(name) -> 75
                name.contains(target) || target.contains(name) -> 55
                else -> 0
            }
            if (score > bestScore) {
                bestScore = score
                bestUrl = absolute(href).ifBlank { "$BASE/$href".replace("$BASE//", "$BASE/") }
            }
        }
        if (bestScore < 55 || bestUrl.isBlank()) throw IllegalStateException("No matching MovieLinkBD title")
        bestUrl
    }

    suspend fun resolve(title: String, isSeries: Boolean, season: Int, episode: Int): JSONObject =
        withContext(Dispatchers.IO) {
            val detailUrl = findDetailUrl(title)
            val detailPageUrl = URL(detailUrl)
            val detailHtml = get(detailUrl, "${detailPageUrl.protocol}://${detailPageUrl.host}/")
            val iframeRaw = Regex("<iframe[^>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                .find(detailHtml)?.groupValues?.getOrNull(1).orEmpty()
            val iframeUrl = absolute(iframeRaw)
            if (iframeUrl.isBlank()) throw IllegalStateException("MovieLinkBD player unavailable")
            val playerHtml = get(iframeUrl, detailUrl)
            val rawJson = balancedJson(playerHtml, "window.__PD2")
            if (rawJson.isBlank()) throw IllegalStateException("MovieLinkBD stream data unavailable")
            val payload = JSONObject(rawJson)
            val chosen = if (isSeries) {
                val eps = payload.optJSONArray("episodes") ?: JSONArray()
                (0 until eps.length()).mapNotNull { eps.optJSONObject(it) }
                    .firstOrNull { it.optInt("season", 1) == season && it.optInt("number", -1) == episode }
                    ?: (0 until eps.length()).mapNotNull { eps.optJSONObject(it) }
                        .firstOrNull { it.optInt("number", -1) == episode }
                    ?: throw IllegalStateException("Requested episode unavailable on MovieLinkBD")
            } else payload
            val links = JSONArray()
            val parsedPlayerUrl = URL(iframeUrl)
            val referer = "${parsedPlayerUrl.protocol}://${parsedPlayerUrl.host}/"
            val mp4 = chosen.optString("mp4").trim()
            val hls = chosen.optString("master").trim()
            fun add(url: String, label: String, quality: String, kind: String) {
                if (!url.startsWith("https://") && !url.startsWith("http://")) return
                links.put(JSONObject().apply {
                    put("label", label)
                    put("url", url)
                    put("kind", kind)
                    put("quality", quality)
                    put("language", payload.optString("langs").ifBlank { "Original" })
                    put("headers", JSONObject().put("User-Agent", UA).put("Referer", referer))
                })
            }
            add(mp4, "MovieLinkBD · MP4 · Original", "720p", "mp4")
            add(hls, "MovieLinkBD · HLS · Adaptive", "1080p", "hls")
            if (links.length() == 0) throw IllegalStateException("No playable MovieLinkBD stream")
            val subs = chosen.optJSONArray("subs") ?: chosen.optJSONArray("subtitles")
                ?: payload.optJSONArray("subs") ?: payload.optJSONArray("subtitles") ?: JSONArray()
            JSONObject().put("links", links).put("subtitles", subs)
        }
}
