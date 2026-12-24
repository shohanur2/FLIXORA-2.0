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

object FlixoraCatalogRepository {
    private data class CacheEntry<T>(val createdAt: Long, val value: T)

    private val playDetailCache = ConcurrentHashMap<String, CacheEntry<JSONObject>>()
    private val playDetailInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val seasonsCache = ConcurrentHashMap<String, CacheEntry<JSONArray>>()
    private val seasonsInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONArray>>()
    private val streamsCache = ConcurrentHashMap<String, CacheEntry<JSONObject>>()
    private val streamsInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val fastStreamsCache = ConcurrentHashMap<String, CacheEntry<JSONObject>>()
    private val fastStreamsInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val seasonMetadataCache = ConcurrentHashMap<String, JSONArray>()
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
        JSONObject().put("catalog", "guest-web")
    }

    suspend fun suggest(query: String): List<String> = withContext(Dispatchers.IO) {
        MovieBoxWebPlaybackResolver.searchSubjects(query, 1, 12).let { rows ->
            buildList {
                for (i in 0 until rows.length()) {
                    val row = rows.optJSONObject(i) ?: continue
                    val subject = row.optJSONObject("subject") ?: row
                    val title = subject.optString("title").ifBlank { subject.optString("name") }
                    if (title.isNotBlank() && title != "null") add(title)
                }
            }.distinct().take(3)
        }
    }

    suspend fun typeLabel(subjectType: Int): String = withContext(Dispatchers.IO) {
        when (subjectType) {
            1 -> "Movie"
            2 -> "Web Series"
            3 -> "Drama"
            4 -> "Anime"
            6 -> "TV Show"
            else -> "Series"
        }
    }

    suspend fun streamKinds(): List<String> = withContext(Dispatchers.IO) {
        listOf("hls", "dash", "mp4")
    }

    suspend fun setSafeContentFilter() = withContext(Dispatchers.IO) {
        // Guest H5 catalog does not expose the native core's adult-filter toggle.
        // Keep the call site API-compatible while the H5 feed is parsed conservatively.
        Unit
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

    private fun parseBootstrapHome(root: JSONObject): List<FlixoraHomeSection> {
        val found = linkedMapOf<String, FlixoraHomeSection>()
        val visited = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<JSONObject, Boolean>())

        fun visit(value: Any?, inheritedTitle: String, depth: Int) {
            if (depth > 7) return
            when (value) {
                is JSONArray -> {
                    for (i in 0 until value.length()) visit(value.opt(i), inheritedTitle, depth + 1)
                }
                is JSONObject -> {
                    if (!visited.add(value)) return
                    val title = listOf("title", "name", "moduleName", "sectionName", "tabName")
                        .firstNotNullOfOrNull { key -> value.optString(key).takeIf { it.isNotBlank() && it != "null" } }
                        ?: inheritedTitle
                    val candidateArrays = listOf("items", "list", "subjects", "subjectList", "contents", "recommendList")
                    for (key in candidateArrays) {
                        val rows = value.optJSONArray(key) ?: continue
                        val mapped = buildList {
                            for (i in 0 until rows.length()) {
                                val raw = rows.optJSONObject(i) ?: continue
                                mapH5Subject(raw)?.let { if (it.cover.isNotBlank() || it.backdrop.isNotBlank()) add(it.copy(sourceSection = title)) }
                            }
                        }.distinctBy { it.id }
                        if (mapped.isNotEmpty()) {
                            val sectionTitle = title.ifBlank { "For You" }
                            found.putIfAbsent(sectionTitle + ":" + found.size, FlixoraHomeSection(
                                title = sectionTitle,
                                items = mapped,
                                ranked = value.optBoolean("ranked"),
                                isBanner = value.optBoolean("isBanner") || sectionTitle.contains("banner", true) || sectionTitle.contains("hero", true)
                            ))
                        }
                    }
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (key !in candidateArrays) visit(value.opt(key), title, depth + 1)
                    }
                }
            }
        }
        visit(root.opt("data") ?: root, "", 0)
        return found.values.toList()
    }

    suspend fun loadCachedHome(context: Context): List<FlixoraHomeSection> =
        withContext(Dispatchers.IO) {
            val raw = context.getSharedPreferences("flixora_home_cache", Context.MODE_PRIVATE)
                .getString("home_response", null) ?: return@withContext emptyList()
            runCatching { parseHome(raw) }.getOrDefault(emptyList())
        }

    suspend fun refreshHome(context: Context): List<FlixoraHomeSection> =
        withContext(Dispatchers.IO) {
            val root = MovieBoxWebPlaybackResolver.homeBootstrap()
                ?: throw IllegalStateException("Home feed is temporarily unavailable")
            val sections = parseBootstrapHome(root)
            if (sections.isEmpty()) throw IllegalStateException("Home feed returned no catalog sections")
            val raw = root.toString()
            context.getSharedPreferences("flixora_home_cache", Context.MODE_PRIVATE)
                .edit()
                .putString("home_response", raw)
                .apply()
            sections
        }

    suspend fun loadHome(): List<FlixoraHomeSection> = withContext(Dispatchers.IO) {
        val root = MovieBoxWebPlaybackResolver.homeBootstrap()
            ?: throw IllegalStateException("Home feed is temporarily unavailable")
        parseBootstrapHome(root).takeIf { it.isNotEmpty() }
            ?: throw IllegalStateException("Home feed returned no catalog sections")
    }

    suspend fun search(query: String, page: Int = 1, perPage: Int = 20): JSONObject =
        withContext(Dispatchers.IO) {
            val rows = MovieBoxWebPlaybackResolver.searchSubjects(query, page, perPage)
            JSONObject().put("items", rows).put("hasMore", rows.length() >= perPage)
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

    private fun jsonImage(item: JSONObject, vararg keys: String): String {
        for (key in keys) {
            when (val value = item.opt(key)) {
                is JSONObject -> value.optString("url").takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { return it }
                is String -> value.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { return it }
            }
        }
        return ""
    }

    private fun mapH5Subject(raw: JSONObject): FlixoraMediaItem? {
        val item = raw.optJSONObject("subject") ?: raw.optJSONObject("info") ?: raw
        val id = item.opt("subjectId")?.toString()?.takeIf { it.isNotBlank() }
            ?: item.opt("id")?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val title = item.optString("title").ifBlank {
            item.optString("name").ifBlank { item.optString("subjectName") }
        }.takeIf { it.isNotBlank() && it != "null" } ?: return null
        val poster = jsonImage(item, "cover", "poster", "image", "img", "horizontalPoster")
        val backdrop = jsonImage(item, "backdrop", "horizontalPoster", "horizontalCover", "banner").ifBlank { poster }
        val type = item.optInt("subjectType", item.optInt("type", 1))
        val rawSeasons = item.optJSONArray("seasons") ?: item.optJSONArray("seasonList")
        if (rawSeasons != null) {
            val normalized = JSONArray()
            for (i in 0 until rawSeasons.length()) {
                val season = rawSeasons.optJSONObject(i) ?: continue
                val seasonNumber = season.optInt("se", season.optInt("seasonNumber", i + 1))
                val rawEpisodes = season.optJSONArray("episodes") ?: season.optJSONArray("epList")
                    ?: season.optJSONArray("episodeList")
                val episodes = JSONArray()
                if (rawEpisodes != null) for (j in 0 until rawEpisodes.length()) {
                    val rawEpisode = rawEpisodes.opt(j)
                    val episodeNumber = if (rawEpisode is JSONObject) {
                        rawEpisode.optInt("ep", rawEpisode.optInt("episodeNumber", j + 1))
                    } else rawEpisode.toString().toIntOrNull() ?: j + 1
                    if (episodeNumber > 0) episodes.put(episodeNumber)
                }
                if (seasonNumber > 0 && episodes.length() > 0) {
                    normalized.put(JSONObject().put("se", seasonNumber).put("episodes", episodes))
                }
            }
            if (normalized.length() > 0) seasonMetadataCache[id] = normalized
        }
        val release = item.optString("releaseDate").ifBlank {
            item.optString("releaseTime").ifBlank { item.optString("year") }
        }
        val genres = item.optJSONArray("genres") ?: item.optJSONArray("genreList")
        val genre = when (val rawGenre = item.opt("genre") ?: item.opt("genres")) {
            is String -> rawGenre
            is JSONArray -> buildList {
                for (i in 0 until rawGenre.length()) {
                    val g = rawGenre.opt(i)
                    val name = if (g is JSONObject) g.optString("name") else g?.toString().orEmpty()
                    if (name.isNotBlank()) add(name)
                }
            }.joinToString(", ")
            else -> if (genres != null) buildList {
                for (i in 0 until genres.length()) add(genres.optJSONObject(i)?.optString("name") ?: genres.optString(i))
            }.filter { it.isNotBlank() }.joinToString(", ") else ""
        }
        return FlixoraMediaItem(
            id = id,
            title = title,
            isSeries = type in listOf(2, 3, 6) || item.optBoolean("isSeries"),
            detailPath = item.optString("detailPath").ifBlank { item.optString("detailUrl") },
            cover = poster,
            backdrop = backdrop,
            rating = item.optString("imdbRatingValue").ifBlank {
                item.optString("imdbRate").ifBlank { item.optString("score", item.optString("rating")) }
            },
            year = release.take(4),
            genre = genre,
            country = item.optString("country"),
            description = item.optString("description"),
            durationMin = item.optInt("duration").takeIf { it > 0 } ?: item.optInt("runtime"),
            subjectType = type,
            language = readLanguage(item),
            sourceSection = item.optString("sourceSection"),
            releaseDate = release
        )
    }

    suspend fun searchItems(query: String, page: Int = 1, perPage: Int = 20): List<FlixoraMediaItem> {
        val rows = MovieBoxWebPlaybackResolver.searchSubjects(query, page, perPage)
        return buildList {
            for (i in 0 until rows.length()) {
                val mapped = mapH5Subject(rows.optJSONObject(i) ?: continue) ?: continue
                if (mapped.cover.isNotBlank() || mapped.backdrop.isNotBlank()) add(mapped)
            }
        }.distinctBy { it.id }
    }

    suspend fun detailRich(item: FlixoraMediaItem): JSONObject =
        withContext(Dispatchers.IO) {
            // The feed already carries the public detail fields needed by the
            // details screen. Keep the screen available without a native-core call.
            JSONObject().put("item", item.toJson()).put("dubs", JSONArray())
        }

    suspend fun playDetail(item: FlixoraMediaItem): JSONObject =
        cachedRequest(
            cache = playDetailCache,
            inFlight = playDetailInFlight,
            key = item.id,
            ttlMillis = 120_000L,
            copyValue = { JSONObject(it.toString()) }
        ) {
            // Playback detail is now resolved by the guest H5 resolver, not
            // the removed native core. Its title/subject ID/detail path are enough for
            // the resolver to recover a missing detail path via public search.
            item.toJson().put("subjectId", item.id)
        }

    suspend fun seasons(subjectId: String): JSONArray = withContext(Dispatchers.IO) {
        val cached = seasonMetadataCache[subjectId] ?: return@withContext JSONArray()
        JSONArray(cached.toString())
    }

    suspend fun streams(
        detail: JSONObject,
        season: Int = 0,
        episode: Int = 0,
        isSeries: Boolean,
        forceRefresh: Boolean = false
    ): JSONObject {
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
            val result = MovieBoxWebPlaybackResolver.resolve(detail, season, episode, isSeries)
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
            val result = MovieBoxWebPlaybackResolver.resolve(detail, season, episode, isSeries, includeSubtitles = false)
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
                    // Start the same default first-episode request used by the
                    // original player while season metadata continues loading.
                    runCatching { streamsFast(detail, 1, 1, isSeries = true) }
                    val availableSeasons = seasonsRequest.await()
                    val firstSeason = availableSeasons.optJSONObject(0)
                        ?: return@runCatching
                    val season = firstSeason.optInt("se")
                    val episodes = firstSeason.optJSONArray("episodes")
                        ?: return@runCatching
                    val episode = episodes.optInt(0)
                    if (season <= 0 || episode <= 0) return@runCatching
                    if (season != 1 || episode != 1) {
                        streamsFast(detail, season, episode, isSeries = true)
                    }
                }
            }
        }
    }
}
