package com.example.flixora20.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Play4U's public catalog/player route adapter.
 *
 * Play4U exposes title pages using IMDb IDs. This adapter searches the public
 * catalog by title, validates the returned title, then builds the site's
 * documented movie or exact season/episode route. Playback remains inside
 * Play4U's own WebView player; no stream extraction or DRM circumvention.
 */
object Play4uPlaybackRepository {
    private const val BASE = "https://play4u.org"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36"

    private data class Candidate(val imdbId: String, val title: String, val href: String, val score: Int)

    private fun get(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 9000
            readTimeout = 12000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
            setRequestProperty("Referer", "$BASE/")
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("Play4U catalog HTTP $code")
            body
        } finally {
            connection.disconnect()
        }
    }

    private fun clean(value: String): String = value
        .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&").replace("&#039;", "'").replace("&quot;", "\"")
        .replace("&#8217;", "'").replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ").trim()

    private fun normalized(value: String): String = clean(value)
        .lowercase()
        .replace(Regex("\\b(19|20)\\d{2}\\b"), " ")
        .replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun findTitle(title: String, year: String, isSeries: Boolean): Candidate =
        run {
            val query = URLEncoder.encode(title.trim(), "UTF-8")
            val html = get("$BASE/?q=$query")
            val target = normalized(title)
            if (target.isBlank()) throw IllegalStateException("Play4U title is empty")
            val pattern = Regex(
                "(?is)<a\\b([^>]*href=[\"']([^\"']*(?:/watch/tt|/series/tt)\\d+[^\"']*)[\"'][^>]*)>(.*?)</a>"
            )
            val candidates = pattern.findAll(html).mapNotNull { match ->
                val href = match.groupValues[2]
                val path = runCatching { URL(URL(BASE), href).path }.getOrDefault(href)
                val isSeriesPath = path.contains("/series/")
                if (isSeriesPath != isSeries) return@mapNotNull null
                val imdb = Regex("tt\\d+").find(path)?.value ?: return@mapNotNull null
                val attributes = match.groupValues[1]
                val inner = match.groupValues[3]
                val titleAttribute = Regex(
                    "(?i)(?:title|alt|aria-label)=[\"']([^\"']+)[\"']"
                ).find(attributes)?.groupValues?.getOrNull(1).orEmpty()
                val rawName = clean("$titleAttribute $inner")
                val name = normalized(rawName)
                if (name.isBlank()) return@mapNotNull null
                var score = when {
                    name == target -> 100
                    name.startsWith(target) || target.startsWith(name) -> 82
                    name.contains(target) || target.contains(name) -> 68
                    else -> {
                        val wanted = target.split(' ').filter { it.length > 2 }.toSet()
                        val found = name.split(' ').toSet()
                        if (wanted.isEmpty()) 0 else ((wanted intersect found).size * 60 / wanted.size)
                    }
                }
                if (year.isNotBlank() && year in match.value) score += 8
                Candidate(imdb, rawName, href, score)
            }.toList()
            val best = candidates.maxByOrNull { it.score }
                ?: throw IllegalStateException("Play4U title not found")
            if (best.score < 60) throw IllegalStateException("Play4U title match was not confident")
            best
        }

    suspend fun resolve(
        title: String,
        year: String,
        isSeries: Boolean,
        season: Int,
        episode: Int
    ): JSONObject = withContext(Dispatchers.IO) {
        val candidate = findTitle(title, year, isSeries)
        val url = if (isSeries) {
            val s = season.coerceAtLeast(1).toString().padStart(2, '0')
            val e = episode.coerceAtLeast(1).toString().padStart(2, '0')
            "$BASE/series/${candidate.imdbId}/s-$s/ep-$e?cont=1"
        } else {
            "$BASE/watch/${candidate.imdbId}?embed=1"
        }
        val links = JSONArray().put(
            JSONObject()
                .put("label", "Play4U · Web Player")
                .put("url", url)
                .put("kind", "webview")
                .put("quality", "Adaptive")
                .put("language", "Original")
                .put("headers", JSONObject().put("User-Agent", USER_AGENT).put("Referer", "$BASE/"))
        )
        JSONObject().put("links", links).put("subtitles", JSONArray())
    }
}
