package com.example.flixora20.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Android adapter for the MovieBox-Tui resolver. Results are cached briefly so
 * the details-screen prewarm can be reused immediately by the ExoPlayer screen.
 */
internal object MovieBoxTuiPlaybackRepository {
    private data class Entry<T>(val createdAt: Long, val value: T)
    private val detailsCache = ConcurrentHashMap<String, Entry<JSONObject>>()
    private val streamsCache = ConcurrentHashMap<String, Entry<JSONObject>>()
    private val prewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val DETAIL_TTL_MS = 5 * 60 * 1000L
    private const val STREAM_TTL_MS = 90 * 1000L

    private fun copy(value: JSONObject) = JSONObject(value.toString())

    suspend fun playDetail(item: FlixoraMediaItem): JSONObject = withContext(Dispatchers.IO) {
        val cached = detailsCache[item.id]
        if (cached != null && System.currentTimeMillis() - cached.createdAt < DETAIL_TTL_MS) {
            return@withContext copy(cached.value)
        }
        val envelope = JSONObject(MovieBoxTuiNative.details(item.id))
        if (!envelope.optBoolean("ok")) {
            throw IllegalStateException(envelope.optString("error", "Media details unavailable"))
        }
        val data = envelope.optJSONObject("data")
            ?: throw IllegalStateException("Media details response was empty")
        val subjectId = data.optString("subjectId").ifBlank { data.optString("id", item.id) }
        val detail = JSONObject().apply {
            put("subjectId", subjectId)
            put("id", subjectId)
            put("subjectType", data.optInt("subjectType", if (item.isSeries) 2 else 1))
            put("description", data.optString("description", item.description))
            put("data", data)
            put("item", item.toJson())
        }
        detailsCache[item.id] = Entry(System.currentTimeMillis(), detail)
        copy(detail)
    }

    suspend fun seasons(subjectId: String): JSONArray = withContext(Dispatchers.IO) {
        val envelope = JSONObject(MovieBoxTuiNative.details(subjectId))
        if (!envelope.optBoolean("ok")) {
            throw IllegalStateException(envelope.optString("error", "Season metadata unavailable"))
        }
        val data = envelope.optJSONObject("data") ?: JSONObject()
        val seasonsObject = data.optJSONObject("seasons")
        val raw = seasonsObject?.optJSONArray("seasons")
            ?: data.optJSONArray("seasons")
            ?: seasonsObject?.optJSONArray("list")
            ?: JSONArray()
        JSONArray().apply {
            for (i in 0 until raw.length()) {
                val season = raw.optJSONObject(i) ?: continue
                val number = season.optInt("se", season.optInt("season", season.optInt("seasonNumber")))
                if (number <= 0) continue
                val rawEpisodes = season.optJSONArray("episodeNumbers")
                    ?: season.optJSONArray("episodes")
                    ?: JSONArray()
                val episodes = JSONArray()
                for (j in 0 until rawEpisodes.length()) {
                    val entry = rawEpisodes.opt(j)
                    val ep = when (entry) {
                        is JSONObject -> entry.optInt("ep", entry.optInt("episode", entry.optInt("number")))
                        else -> entry.toString().toIntOrNull() ?: 0
                    }
                    if (ep > 0) episodes.put(ep)
                }
                if (episodes.length() == 0) {
                    val max = season.optInt("maxEp", season.optInt("maxEpisode")).coerceIn(0, 10000)
                    for (ep in 1..max) episodes.put(ep)
                }
                put(JSONObject().put("se", number).put("episodes", episodes))
            }
        }
    }

    suspend fun streamsFast(
        detail: JSONObject,
        season: Int,
        episode: Int,
        isSeries: Boolean,
        forceRefresh: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        val data = detail.optJSONObject("data")
        val subjectId = detail.optString("subjectId")
            .ifBlank { detail.optString("id") }
            .ifBlank { data?.optString("subjectId").orEmpty() }
            .ifBlank { data?.optString("id").orEmpty() }
        if (subjectId.isBlank()) throw IllegalStateException("MovieBox subject id is missing")
        val s = if (isSeries) season else 0
        val e = if (isSeries) episode else 0
        val key = "$subjectId:$s:$e"
        val cached = streamsCache[key]
        if (!forceRefresh && cached != null && System.currentTimeMillis() - cached.createdAt < STREAM_TTL_MS) {
            return@withContext copy(cached.value)
        }
        val envelope = JSONObject(MovieBoxTuiNative.resolveStreams(subjectId, s, e, isSeries))
        if (!envelope.optBoolean("ok")) {
            throw IllegalStateException(envelope.optString("error", "No playable source found"))
        }
        val result = envelope.optJSONObject("data")
            ?: throw IllegalStateException("Playback source response was empty")
        streamsCache[key] = Entry(System.currentTimeMillis(), result)
        copy(result)
    }

    suspend fun streams(detail: JSONObject, season: Int, episode: Int, isSeries: Boolean): JSONObject =
        streamsFast(detail, season, episode, isSeries, forceRefresh = true)

    fun prewarmPlayback(item: FlixoraMediaItem) {
        prewarmScope.launch {
            runCatching {
                val detail = playDetail(item)
                if (!item.isSeries) {
                    streamsFast(detail, 0, 0, false)
                } else {
                    val seasonsRequest = async { seasons(item.id) }
                    runCatching { streamsFast(detail, 1, 1, true) }
                    val available = seasonsRequest.await()
                    val first = available.optJSONObject(0) ?: return@runCatching
                    val season = first.optInt("se")
                    val episode = first.optJSONArray("episodes")?.optInt(0) ?: 0
                    if (season > 0 && episode > 0 && (season != 1 || episode != 1)) {
                        streamsFast(detail, season, episode, true)
                    }
                }
            }
        }
    }
}
