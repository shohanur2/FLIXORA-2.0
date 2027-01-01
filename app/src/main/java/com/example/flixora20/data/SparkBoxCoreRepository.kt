package com.example.flixora20.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async
import java.util.concurrent.ConcurrentHashMap

data class FlixoraMediaItem(
    val id: String,
    val title: String,
    val isSeries: Boolean,
    val detailPath: String,
    val cover: String,
    val backdrop: String,
    val rating: String,
    val year: String,
    val genre: String,
    val country: String,
    val description: String,
    val durationMin: Int,
    val subjectType: Int,
    val language: String = "",
    val sourceSection: String = "",
    val releaseDate: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("isSeries", isSeries)
        put("detailPath", detailPath)
        put("cover", cover)
        put("backdrop", backdrop)
        put("rating", rating)
        put("year", year)
        put("genre", genre)
        put("country", country)
        put("description", description)
        put("durationMin", durationMin)
        put("subjectType", subjectType)
        put("releaseDate", releaseDate)
    }
}

data class FlixoraHomeSection(
    val title: String,
    val items: List<FlixoraMediaItem>,
    val ranked: Boolean,
    val isBanner: Boolean
)

object SparkBoxCoreRepository {
    private data class CacheEntry<T>(val createdAt: Long, val value: T)

    private val playDetailCache = ConcurrentHashMap<String, CacheEntry<JSONObject>>()
    private val playDetailInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val seasonsCache = ConcurrentHashMap<String, CacheEntry<JSONArray>>()
    private val seasonsInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONArray>>()
    private val streamsCache = ConcurrentHashMap<String, CacheEntry<JSONObject>>()
    private val streamsInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val fastStreamsCache = ConcurrentHashMap<String, CacheEntry<JSONObject>>()
    private val fastStreamsInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val playbackPrewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // The MovieBox JNI search entry point is serialized to prevent overlapping native calls.
    private val nativeSearchMutex = Mutex()

    private suspend fun <T> cachedRequest(
        cache: ConcurrentHashMap<String, CacheEntry<T>>,
        inFlight: ConcurrentHashMap<String, CompletableDeferred<T>>,
        key: String,
        ttlMillis: Long,
        copyValue: (T) -> T,
        request: suspend () -> T
    ): T = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cache[key]?.let { entry ->
            if (now - entry.createdAt < ttlMillis) return@withContext copyValue(entry.value)
        }

        val gate = CompletableDeferred<T>()
        val pending = inFlight.putIfAbsent(key, gate)
        if (pending != null) return@withContext copyValue(pending.await())

        try {
            val value = request()
            cache[key] = CacheEntry(System.currentTimeMillis(), value)
            gate.complete(value)
            copyValue(value)
        } catch (failure: Throwable) {
            gate.completeExceptionally(failure)
            throw failure
        } finally {
            inFlight.remove(key, gate)
        }
    }

    private suspend fun <T> retry(attempts: Int, request: suspend () -> T): T {
        var lastError: Exception? = null
        for (attempt in 0 until attempts) {
            try {
                return request()
            } catch (error: Exception) {
                lastError = error
            }
            if (attempt + 1 < attempts) delay(350)
        }
        throw lastError ?: IllegalStateException("MovieBox request failed")
    }

    private fun requireSuccess(raw: String): JSONObject {
        val envelope = JSONObject(raw)
        if (!envelope.optBoolean("ok")) {
            throw IllegalStateException(
                envelope.optString("error", "MovieBox request failed")
            )
        }
        return envelope
    }

    suspend fun version(): JSONObject = withContext(Dispatchers.IO) {
        retry(2) { requireSuccess(SparkBoxNative.version()) }.optJSONObject("data")
            ?: throw IllegalStateException("MovieBox returned invalid version data")
    }

    suspend fun suggest(query: String): List<String> = withContext(Dispatchers.IO) {
        val data = retry(2) { requireSuccess(SparkBoxNative.suggest(query.trim())) }.optJSONArray("data")
            ?: throw IllegalStateException("MovieBox returned invalid suggestions")
        buildList<String> { for (i in 0 until data.length()) { val value = data.optString(i); if (value.isNotBlank()) add(value) } }
    }

    suspend fun typeLabel(subjectType: Int): String = withContext(Dispatchers.IO) {
        retry(2) { requireSuccess(SparkBoxNative.typeLabel(subjectType)) }.optJSONObject("data")
            ?.optString("label").orEmpty()
    }

    suspend fun streamKinds(): List<String> = withContext(Dispatchers.IO) {
        val data = retry(2) { requireSuccess(SparkBoxNative.streamKinds()) }.optJSONArray("data")
            ?: throw IllegalStateException("MovieBox returned invalid stream kinds")
        buildList<String> { for (i in 0 until data.length()) { val value = data.optString(i); if (value.isNotBlank()) add(value) } }
    }

    suspend fun setSafeContentFilter() = withContext(Dispatchers.IO) {
        retry(2) { requireSuccess(SparkBoxNative.setBlockAdult(true)) }
    }

    private fun readLanguage(item: JSONObject): String {
        val raw = item.opt("language") ?: item.opt("languages") ?:
            item.opt("audioLanguage") ?: item.opt("audio_language") ?: item.opt("lang")
        return when (raw) {
            is JSONArray -> buildList {
                for (i in 0 until raw.length()) {
                    val value = raw.optString(i).trim()
                    if (value.isNotBlank()) add(value)
                }
            }.distinct().joinToString(", ")
            is JSONObject -> raw.optString("name", raw.optString("label"))
            null -> ""
            else -> raw.toString().trim().takeUnless { it == "null" }.orEmpty()
        }
    }

    private fun parseHome(raw: String): List<FlixoraHomeSection> {
        val data = requireSuccess(raw).optJSONArray("data")
            ?: throw IllegalStateException("MovieBox returned an invalid home feed")
        return buildList {
            for (sectionIndex in 0 until data.length()) {
                val section = data.optJSONObject(sectionIndex) ?: continue
                val rawItems = section.optJSONArray("items")
                val items = buildList {
                    if (rawItems != null) {
                        for (itemIndex in 0 until rawItems.length()) {
                            val item = rawItems.optJSONObject(itemIndex) ?: continue
                            val id = item.optString("id")
                            val title = item.optString("title")
                            if (id.isBlank() || title.isBlank()) continue
                            add(
                                FlixoraMediaItem(
                                    id = id,
                                    title = title,
                                    isSeries = item.optBoolean("isSeries"),
                                    detailPath = item.optString("detailPath"),
                                    cover = item.optString("cover"),
                                    backdrop = item.optString("backdrop"),
                                    rating = item.optString("rating"),
                                    year = item.optString("year"),
                                    genre = item.optString("genre"),
                                    country = item.optString("country"),
                                    description = item.optString("description"),
                                    durationMin = item.optInt("durationMin"),
                                    subjectType = item.optInt("subjectType"),
                                    language = readLanguage(item),
                                    sourceSection = section.optString("title"),
                                    releaseDate = listOf("releaseDate", "release_date", "premiereDate", "premiere_date", "releaseDateText")
                                        .firstNotNullOfOrNull { key -> item.optString(key).takeIf { it.isNotBlank() && it != "null" } }.orEmpty()
                                )
                            )
                        }
                    }
                }
                add(
                    FlixoraHomeSection(
                        title = section.optString("title"),
                        items = items,
                        ranked = section.optBoolean("ranked"),
                        isBanner = section.optBoolean("isBanner")
                    )
                )
            }
        }
    }

    suspend fun loadCachedHome(context: Context): List<FlixoraHomeSection> =
        withContext(Dispatchers.IO) {
            val raw = context.getSharedPreferences("flixora_home_cache", Context.MODE_PRIVATE)
                .getString("home_response", null) ?: return@withContext emptyList()
            runCatching { parseHome(raw) }.getOrDefault(emptyList())
        }

    suspend fun refreshHome(context: Context): List<FlixoraHomeSection> =
        withContext(Dispatchers.IO) {
            val raw = retry(3) { SparkBoxNative.home() }
            val sections = parseHome(raw)
            context.getSharedPreferences("flixora_home_cache", Context.MODE_PRIVATE)
                .edit()
                .putString("home_response", raw)
                .apply()
            sections
        }

    suspend fun loadHome(): List<FlixoraHomeSection> = withContext(Dispatchers.IO) {
        parseHome(retry(3) { SparkBoxNative.home() })
    }

    suspend fun search(query: String, page: Int = 1, perPage: Int = 20): JSONObject =
        withContext(Dispatchers.IO) {
            nativeSearchMutex.withLock {
                val response = AnyFilmMovieBoxClient.shared().search(query.trim(), page, perPage)
                response.optJSONObject("data")
                    ?: throw IllegalStateException("MovieBox returned invalid search data")
            }
        }

    suspend fun categoryPage(page: Int = 1, perPage: Int = 30): Pair<List<FlixoraMediaItem>, Boolean> =
        withContext(Dispatchers.IO) {
            val data = search("", page, perPage)
            val rawItems = data.optJSONArray("items") ?: JSONArray()
            val items = buildList {
                for (i in 0 until rawItems.length()) {
                    val item = rawItems.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val title = item.optString("title")
                    if (id.isBlank() || title.isBlank()) continue
                    add(
                        FlixoraMediaItem(
                            id = id,
                            title = title,
                            isSeries = item.optBoolean("isSeries"),
                            detailPath = item.optString("detailPath"),
                            cover = item.optString("cover"),
                            backdrop = item.optString("backdrop"),
                            rating = item.optString("rating"),
                            year = item.optString("year"),
                            genre = item.optString("genre"),
                            country = item.optString("country"),
                            description = item.optString("description"),
                            durationMin = item.optInt("durationMin"),
                            subjectType = item.optInt("subjectType"),
                            language = readLanguage(item),
                            sourceSection = item.optString("sourceSection")
                        )
                    )
                }
            }
            items to data.optBoolean("hasMore")
        }

    suspend fun searchItems(query: String, page: Int = 1, perPage: Int = 20): List<FlixoraMediaItem> {
        val data = search(query, page, perPage)
        val rawItems = data.optJSONArray("items") ?: JSONArray()
        return buildList {
            for (i in 0 until rawItems.length()) {
                val item = rawItems.optJSONObject(i) ?: continue
                add(
                    FlixoraMediaItem(
                        id = item.optString("id"),
                        title = item.optString("title"),
                        isSeries = item.optBoolean("isSeries"),
                        detailPath = item.optString("detailPath"),
                        cover = item.optString("cover"),
                        backdrop = item.optString("backdrop"),
                        rating = item.optString("rating"),
                        year = item.optString("year"),
                        genre = item.optString("genre"),
                        country = item.optString("country"),
                        description = item.optString("description"),
                        durationMin = item.optInt("durationMin"),
                        subjectType = item.optInt("subjectType"),
                        language = readLanguage(item),
                        sourceSection = item.optString("sourceSection"),
                        releaseDate = listOf("releaseDate", "release_date", "premiereDate", "premiere_date", "releaseDateText")
                            .firstNotNullOfOrNull { key -> item.optString(key).takeIf { it.isNotBlank() && it != "null" } }.orEmpty()
                    )
                )
            }
        }
    }

    suspend fun detailRich(item: FlixoraMediaItem): JSONObject =
        withContext(Dispatchers.IO) {
            AnyFilmMovieBoxClient.shared().detail(item.id).optJSONObject("data")
                ?: throw IllegalStateException("MovieBox returned invalid details")
        }

    suspend fun playDetail(item: FlixoraMediaItem): JSONObject =
        cachedRequest(
            cache = playDetailCache,
            inFlight = playDetailInFlight,
            key = item.id,
            ttlMillis = 120_000L,
            copyValue = { JSONObject(it.toString()) }
        ) {
            AnyFilmMovieBoxClient.shared().detail(item.id).optJSONObject("data")
                ?: throw IllegalStateException("MovieBox returned invalid playback details")
        }

    suspend fun seasons(subjectId: String): JSONArray =
        cachedRequest(
            cache = seasonsCache,
            inFlight = seasonsInFlight,
            key = subjectId,
            ttlMillis = 300_000L,
            copyValue = { JSONArray(it.toString()) }
        ) {
            val response = AnyFilmMovieBoxClient.shared().seasons(subjectId)
            val data = response.opt("data")
            val rawSeasons = when (data) {
                is JSONArray -> data
                is JSONObject -> data.optJSONArray("seasons")
                    ?: data.optJSONArray("seasonList")
                    ?: data.optJSONArray("list")
                    ?: data.optJSONArray("items")
                    ?: throw IllegalStateException("MovieBox returned invalid seasons")
                else -> throw IllegalStateException("MovieBox returned invalid seasons")
            }
            JSONArray().apply {
                for (index in 0 until rawSeasons.length()) {
                    val rawSeason = rawSeasons.optJSONObject(index) ?: continue
                    val seasonNumber = rawSeason.optInt("se",
                        rawSeason.optInt("seasonNumber", index + 1))
                    val rawEpisodes = rawSeason.optJSONArray("allEp")
                        ?: rawSeason.optJSONArray("epList")
                        ?: rawSeason.optJSONArray("episodeList")
                        ?: rawSeason.optJSONArray("episodes")
                        ?: rawSeason.optJSONArray("list")
                        ?: rawSeason.optJSONArray("items")
                    val episodes = JSONArray()
                    if (rawEpisodes != null) {
                        for (episodeIndex in 0 until rawEpisodes.length()) {
                            val rawEpisode = rawEpisodes.opt(episodeIndex)
                            val episodeNumber = when (rawEpisode) {
                                is JSONObject -> rawEpisode.optInt("ep",
                                    rawEpisode.optInt("episodeNumber",
                                        rawEpisode.optInt("episode_number", 0)))
                                is Number -> rawEpisode.toInt()
                                else -> rawEpisode?.toString()?.toIntOrNull() ?: 0
                            }
                            if (episodeNumber > 0) episodes.put(episodeNumber)
                        }
                    }
                    if (episodes.length() == 0) {
                        val maxEpisode = rawSeason.optInt("maxEp", rawSeason.optInt("max_ep", 0))
                        for (episodeNumber in 1..maxEpisode.coerceAtMost(500)) episodes.put(episodeNumber)
                    }
                    if (seasonNumber > 0 && episodes.length() > 0) {
                        put(JSONObject(rawSeason.toString())
                            .put("se", seasonNumber)
                            .put("episodes", episodes))
                    }
                }
            }
        }

    /**
     * Validate the requested episode against the exact season metadata before
     * resolving a stream. This prevents a missing season/episode from silently
     * falling through to a provider's default episode.
     */
    private suspend fun validateEpisodeSelection(
        detail: JSONObject,
        season: Int,
        episode: Int,
        isSeries: Boolean
    ) {
        if (!isSeries) return
        require(season > 0 && episode > 0) {
            "A valid season and episode are required for series playback"
        }
        val subjectId = detail.optString("subjectId")
            .ifBlank { detail.optString("id") }
        require(subjectId.isNotBlank()) { "MovieBox subject ID is missing" }

        val availableSeasons = seasons(subjectId)
        if (availableSeasons.length() == 0) return
        val selectedSeason = (0 until availableSeasons.length())
            .mapNotNull { availableSeasons.optJSONObject(it) }
            .firstOrNull { it.optInt("se") == season }
            ?: throw IllegalArgumentException("Season $season is not available")
        val availableEpisodes = selectedSeason.optJSONArray("episodes") ?: JSONArray()
        val episodeExists = (0 until availableEpisodes.length())
            .any { availableEpisodes.optInt(it) == episode }
        if (!episodeExists) {
            throw IllegalArgumentException("Episode $episode is not available in Season $season")
        }
    }

    suspend fun streams(
        detail: JSONObject,
        season: Int = 0,
        episode: Int = 0,
        isSeries: Boolean,
        forceRefresh: Boolean = false
    ): JSONObject {
        validateEpisodeSelection(detail, season, episode, isSeries)
        val subject = detail.optString("subjectId")
            .ifBlank { detail.optString("id").ifBlank { detail.optString("detailPath", detail.toString()) } }
        val key = "$subject:$season:$episode:$isSeries"
        if (forceRefresh) streamsCache.remove(key)
        return cachedRequest(
            cache = streamsCache,
            inFlight = streamsInFlight,
            key = key,
            ttlMillis = 30_000L,
            copyValue = { JSONObject(it.toString()) }
        ) {
            val result = MovieBoxWebPlaybackResolver.resolveWithPublicFallback(detail, season, episode, isSeries)
            if (result.optJSONArray("links")?.length() == 0) {
                throw IllegalStateException("MovieBox returned no usable web playback links")
            }
            result
        }
    }

    suspend fun streamsFast(
        detail: JSONObject,
        season: Int = 0,
        episode: Int = 0,
        isSeries: Boolean,
        forceRefresh: Boolean = false
    ): JSONObject {
        validateEpisodeSelection(detail, season, episode, isSeries)
        val subject = detail.optString("subjectId")
            .ifBlank { detail.optString("id").ifBlank { detail.optString("detailPath", detail.toString()) } }
        val key = "$subject:$season:$episode:$isSeries"
        if (forceRefresh) fastStreamsCache.remove(key)
        return cachedRequest(
            cache = fastStreamsCache,
            inFlight = fastStreamsInFlight,
            key = key,
            ttlMillis = 300_000L,
            copyValue = { JSONObject(it.toString()) }
        ) {
            val result = MovieBoxWebPlaybackResolver.resolveWithPublicFallback(detail, season, episode, isSeries, includeSubtitles = false)
            if (result.optJSONArray("links")?.length() == 0) {
                throw IllegalStateException("MovieBox returned no usable Original playback link")
            }
            result
        }
    }

    /**
     * Match FLIXORA's original details-page prewarm flow: resolve playback
     * detail, first playable season/episode when applicable, and stream links
     * before the user presses Watch Now. The player reuses these cached results.
     */
    fun prewarmPlayback(item: FlixoraMediaItem) {
        // This scope outlives the details screen so navigating to Watch Now
        // cannot cancel the request that the Player is about to reuse.
        playbackPrewarmScope.launch {
            runCatching {
                // FLIXORA resolves playback detail and seasons in parallel.
                val detailRequest = async { playDetail(item) }
                val seasonsRequest = if (item.isSeries) async { seasons(item.id) } else null
                val detail = detailRequest.await()
                if (seasonsRequest == null) {
                    streamsFast(detail, 0, 0, isSeries = false)
                } else {
                    // Wait for the provider's actual season/episode index first.
                    // Never prewarm a guessed S1E1 stream for a title whose
                    // available episode numbering may begin elsewhere.
                    val availableSeasons = seasonsRequest.await()
                    val firstSeason = availableSeasons.optJSONObject(0)
                        ?: return@runCatching
                    val season = firstSeason.optInt("se")
                    val episodes = firstSeason.optJSONArray("episodes")
                        ?: return@runCatching
                    val episode = episodes.optInt(0)
                    if (season <= 0 || episode <= 0) return@runCatching
                    streamsFast(detail, season, episode, isSeries = true)
                }
            }
        }
    }
}
