package com.example.flixora20.data

import android.content.Context
import android.util.Log
import com.example.data.model.CaptionTrack
import com.example.data.model.CategoryPurityFilter
import com.example.data.model.HomeFeed
import com.example.data.model.MainstreamRegionFilter
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import com.example.data.model.canonicalDedupeKey
import com.example.data.remote.HdHub4uDirectClient
import com.example.data.remote.MovieBoxDirectClient
import com.example.data.remote.MovieLinkBdDirectClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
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
    val releaseDate: String = "",
    val source: String = ""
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
        put("language", language)
        put("sourceSection", sourceSection)
        put("releaseDate", releaseDate)
        put("source", source)
    }
}

data class FlixoraHomeSection(
    val title: String,
    val items: List<FlixoraMediaItem>,
    val ranked: Boolean,
    val isBanner: Boolean
)

/**
 * FLIXORA source gateway backed by CineNova's direct MovieBox, MovieLinkBD and
 * HDHub4u clients. It keeps FLIXORA's existing repository JSON contract so the
 * home, search, details, player and download screens remain unchanged.
 */
object FlixoraSourceRepository {
    private const val TAG = "FlixoraSources"
    private const val HOME_PREFS = "flixora_home_cache"
    private const val HOME_KEY = "home_response"

    private const val SOURCE_MOVIEBOX = "moviebox"
    private const val SOURCE_MOVIELINKBD = "movielinkbd"
    private const val SOURCE_HDHUB4U = "hdhub4u"

    private data class CacheEntry<T>(val createdAt: Long, val value: T)

    private val movieBox = MovieBoxDirectClient()
    private val movieLinkBd = MovieLinkBdDirectClient()
    private val hdHub4u = HdHub4uDirectClient()

    private val detailCache = ConcurrentHashMap<String, CacheEntry<MediaDetail>>()
    private val seasonsCache = ConcurrentHashMap<String, CacheEntry<JSONArray>>()
    private val seasonsInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONArray>>()
    private val streamsCache = ConcurrentHashMap<String, CacheEntry<JSONObject>>()
    private val streamsInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val fastStreamsCache = ConcurrentHashMap<String, CacheEntry<JSONObject>>()
    private val fastStreamsInFlight = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val itemRegistry = ConcurrentHashMap<String, FlixoraMediaItem>()
    private val playbackPrewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private inline fun <T> attempt(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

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

    // -------------------------------------------------------------------------
    // Source routing / item conversion helpers
    // -------------------------------------------------------------------------

    private fun resolveSource(item: FlixoraMediaItem): String {
        val raw = item.source.trim().lowercase()
        if (raw.contains("hdhub") || raw.contains("hd4u")) return SOURCE_HDHUB4U
        if (raw.contains("movielink") || raw == "mlbd") return SOURCE_MOVIELINKBD
        if (raw.contains("moviebox") || raw == "mbox") return SOURCE_MOVIEBOX

        val id = item.id.trim().lowercase()
        val path = item.detailPath.trim().lowercase()
        return when {
            id.startsWith("hd4u_") || path.contains("hdhub4u") || path.contains("hdhub") ->
                SOURCE_HDHUB4U
            id.startsWith("mks_") || id.startsWith("movielinkbd:") || id.startsWith("mlbd:") ||
                path.contains("movielinkbd") || path.startsWith("/series/") ||
                path.startsWith("/movie/") || path.startsWith("/movies/") ||
                path.startsWith("/drama/") || path.startsWith("/anime/") ||
                path.startsWith("/ott/") -> SOURCE_MOVIELINKBD
            else -> SOURCE_MOVIEBOX
        }
    }

    private fun normalizeItem(item: FlixoraMediaItem): FlixoraMediaItem {
        val source = resolveSource(item)
        return if (item.source == source) item else item.copy(source = source)
    }

    private fun registerItem(item: FlixoraMediaItem): FlixoraMediaItem {
        val normalized = normalizeItem(item)
        if (normalized.id.isNotBlank()) itemRegistry[normalized.id] = normalized
        return normalized
    }

    private fun MediaItem.toFlixora(source: String, sectionTitle: String = ""): FlixoraMediaItem {
        val category = mediaType
        val subject = when (category) {
            MediaCategoryType.ANIME -> 4
            MediaCategoryType.SERIES, MediaCategoryType.DRAMA -> 2
            MediaCategoryType.MOVIE, MediaCategoryType.SHORT -> 1
        }
        val isSeries = category == MediaCategoryType.SERIES ||
            category == MediaCategoryType.DRAMA ||
            category == MediaCategoryType.ANIME
        val release = releaseDate.trim()
        val yearValue = year.trim().ifBlank {
            release.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
        }
        val mapped = FlixoraMediaItem(
            id = id.trim(),
            title = title.trim(),
            isSeries = isSeries,
            detailPath = detailPath.trim(),
            cover = posterUrl.trim(),
            backdrop = backdropUrl.trim().ifBlank { posterUrl.trim() },
            rating = rating.trim(),
            year = yearValue,
            genre = genres.joinToString(", "),
            country = country.trim(),
            description = description.trim(),
            durationMin = 0,
            subjectType = subject,
            language = languageBadge.trim(),
            sourceSection = sectionTitle,
            releaseDate = release,
            source = source
        )
        return registerItem(mapped)
    }

    private fun FlixoraMediaItem.toRemoteMediaItem(): MediaItem {
        val resolved = resolveSource(this)
        val type = when (subjectType) {
            4 -> MediaCategoryType.ANIME
            3 -> MediaCategoryType.DRAMA
            2 -> if (isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE
            else -> if (isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE
        }
        return MediaItem(
            id = id.trim(),
            title = title.trim(),
            posterUrl = cover.trim(),
            backdropUrl = backdrop.trim(),
            mediaType = type,
            source = resolved,
            year = year.trim(),
            rating = rating.trim(),
            languageBadge = language.trim(),
            genres = genre.split(",", "/", "|", ";")
                .map { it.trim() }
                .filter { it.isNotBlank() },
            country = country.trim(),
            releaseDate = releaseDate.trim(),
            detailPath = detailPath.trim(),
            description = description.trim()
        )
    }

    private fun MediaItem.isSafeForDisplay(): Boolean =
        !CategoryPurityFilter.isAdultLeak(this) && !MainstreamRegionFilter.isForeignOrNicheSpam(this)

    private fun cleanString(obj: JSONObject, key: String, fallback: String = ""): String {
        val value = obj.opt(key) ?: return fallback
        if (value == JSONObject.NULL) return fallback
        val text = value.toString().trim()
        return if (text.isBlank() || text.equals("null", ignoreCase = true)) fallback else text
    }

    private fun parseFlixoraItem(json: JSONObject, defaultSection: String = ""): FlixoraMediaItem? {
        val id = cleanString(json, "id")
        val title = cleanString(json, "title")
        if (id.isBlank() || title.isBlank()) return null
        val section = cleanString(json, "sourceSection").ifBlank { defaultSection }
        val release = listOf("releaseDate", "release_date", "premiereDate", "premiere_date", "releaseDateText")
            .firstNotNullOfOrNull { key -> cleanString(json, key).takeIf { it.isNotBlank() } }
            .orEmpty()
        val item = FlixoraMediaItem(
            id = id,
            title = title,
            isSeries = json.optBoolean("isSeries", false),
            detailPath = cleanString(json, "detailPath"),
            cover = cleanString(json, "cover"),
            backdrop = cleanString(json, "backdrop").ifBlank { cleanString(json, "cover") },
            rating = cleanString(json, "rating"),
            year = cleanString(json, "year"),
            genre = cleanString(json, "genre"),
            country = cleanString(json, "country"),
            description = cleanString(json, "description"),
            durationMin = json.optInt("durationMin", 0),
            subjectType = json.optInt("subjectType", 0),
            language = cleanString(json, "language"),
            sourceSection = section,
            releaseDate = release,
            source = cleanString(json, "source")
        )
        return registerItem(normalizeItem(item))
    }

    private fun parseItemFromDetail(detail: JSONObject): FlixoraMediaItem {
        val nested = detail.optJSONObject("item") ?: detail
        val id = cleanString(nested, "id").ifBlank { cleanString(detail, "subjectId") }
        val title = cleanString(nested, "title").ifBlank { cleanString(detail, "title") }
        val isSeries = nested.optBoolean("isSeries", detail.optBoolean("isSeries", false))
        val detailPath = cleanString(nested, "detailPath").ifBlank { cleanString(detail, "detailPath") }
        val section = cleanString(nested, "sourceSection").ifBlank { cleanString(detail, "sourceSection") }
        val release = cleanString(nested, "releaseDate").ifBlank { cleanString(detail, "releaseDate") }
        val item = FlixoraMediaItem(
            id = id,
            title = title,
            isSeries = isSeries,
            detailPath = detailPath,
            cover = cleanString(nested, "cover").ifBlank { cleanString(detail, "cover") },
            backdrop = cleanString(nested, "backdrop").ifBlank { cleanString(detail, "backdrop") },
            rating = cleanString(nested, "rating").ifBlank { cleanString(detail, "rating") },
            year = cleanString(nested, "year").ifBlank { cleanString(detail, "year") },
            genre = cleanString(nested, "genre").ifBlank { cleanString(detail, "genre") },
            country = cleanString(nested, "country").ifBlank { cleanString(detail, "country") },
            description = cleanString(nested, "description").ifBlank { cleanString(detail, "description") },
            durationMin = nested.optInt("durationMin", detail.optInt("durationMin", 0)),
            subjectType = nested.optInt("subjectType", detail.optInt("subjectType", 0)),
            language = cleanString(nested, "language").ifBlank { cleanString(detail, "language") },
            sourceSection = section,
            releaseDate = release,
            source = cleanString(nested, "source").ifBlank { cleanString(detail, "source") }
        )
        return registerItem(item)
    }

    private fun normalizeTitle(raw: String): String =
        raw.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun pickBestMatch(target: MediaItem, candidates: List<MediaItem>): MediaItem? {
        if (candidates.isEmpty()) return null
        val targetNorm = normalizeTitle(target.title)
        val targetKey = target.canonicalDedupeKey()
        val targetYear = target.year.trim()
        return candidates.firstOrNull { candidate ->
            candidate.title.trim().equals(target.title.trim(), ignoreCase = true) &&
                (targetYear.isBlank() || candidate.year.isBlank() || candidate.year.trim() == targetYear)
        } ?: candidates.firstOrNull { it.canonicalDedupeKey() == targetKey }
            ?: candidates.firstOrNull { candidate ->
                val norm = normalizeTitle(candidate.title)
                norm.isNotBlank() && targetNorm.isNotBlank() &&
                    (norm == targetNorm || norm.contains(targetNorm) || targetNorm.contains(norm))
            }
    }

    private suspend fun resolveMovieBoxRemoteItem(remote: MediaItem): MediaItem? {
        if (remote.id.isNotBlank() && remote.id.all(Char::isDigit)) {
            return remote.copy(source = SOURCE_MOVIEBOX)
        }
        val query = MovieBoxDirectClient.cleanSearchTitle(remote.title).ifBlank { remote.title }
        val hits = withTimeoutOrNull(6_000L) {
            attempt { movieBox.search(query, 1, "en", true) }.getOrNull()
        }.orEmpty()
        return pickBestMatch(remote, hits.map { it.copy(source = SOURCE_MOVIEBOX) })
    }

    // -------------------------------------------------------------------------
    // Home / Search / Details
    // -------------------------------------------------------------------------

    private suspend fun fetchHomeFeed(source: String): HomeFeed? = withTimeoutOrNull(12_000L) {
        when (source) {
            SOURCE_MOVIELINKBD -> attempt { movieLinkBd.getHome(true) }.getOrNull()
            SOURCE_HDHUB4U -> attempt { hdHub4u.getHome(true) }.getOrNull()
            else -> attempt { movieBox.getHome("en", true) }.getOrNull()
        }
    }

    private fun encodeSections(sections: List<FlixoraHomeSection>): String {
        val data = JSONArray()
        sections.forEach { section ->
            val items = JSONArray()
            section.items.forEach { item -> items.put(item.toJson()) }
            data.put(
                JSONObject()
                    .put("title", section.title)
                    .put("ranked", section.ranked)
                    .put("isBanner", section.isBanner)
                    .put("items", items)
            )
        }
        return JSONObject().put("ok", true).put("data", data).toString()
    }

    private fun decodeSections(raw: String): List<FlixoraHomeSection> {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val data = root.optJSONArray("data") ?: return emptyList()
        val sections = mutableListOf<FlixoraHomeSection>()
        for (index in 0 until data.length()) {
            val section = data.optJSONObject(index) ?: continue
            val title = cleanString(section, "title").ifBlank { "Featured" }
            val rawItems = section.optJSONArray("items")
            val items = buildList {
                if (rawItems != null) {
                    for (i in 0 until rawItems.length()) {
                        val obj = rawItems.optJSONObject(i) ?: continue
                        parseFlixoraItem(obj, title)?.let { add(it) }
                    }
                }
            }.distinctBy { it.id }
            if (items.isNotEmpty()) {
                sections.add(
                    FlixoraHomeSection(
                        title = title,
                        items = items,
                        ranked = section.optBoolean("ranked", false),
                        isBanner = section.optBoolean("isBanner", false)
                    )
                )
            }
        }
        return sections
    }

    suspend fun loadCachedHome(context: Context): List<FlixoraHomeSection> =
        withContext(Dispatchers.IO) {
            val raw = context.applicationContext
                .getSharedPreferences(HOME_PREFS, Context.MODE_PRIVATE)
                .getString(HOME_KEY, null) ?: return@withContext emptyList()
            runCatching { decodeSections(raw) }.getOrDefault(emptyList())
        }

    suspend fun setSafeContentFilter() {
        // Safe mode is enforced on every direct client request.
    }

    suspend fun refreshHome(context: Context): List<FlixoraHomeSection> =
        withContext(Dispatchers.IO) {
            val feeds = supervisorScope {
                val mbDeferred = async { fetchHomeFeed(SOURCE_MOVIEBOX) }
                val mlbdDeferred = async { fetchHomeFeed(SOURCE_MOVIELINKBD) }
                val hdDeferred = async { fetchHomeFeed(SOURCE_HDHUB4U) }
                listOf(
                    SOURCE_MOVIEBOX to mbDeferred.await(),
                    SOURCE_MOVIELINKBD to mlbdDeferred.await(),
                    SOURCE_HDHUB4U to hdDeferred.await()
                )
            }

            val sections = mutableListOf<FlixoraHomeSection>()
            val bannerCandidates = mutableListOf<FlixoraMediaItem>()
            feeds.forEach { (source, feed) ->
                feed?.banners.orEmpty().forEach { item ->
                    if (!item.isSafeForDisplay()) return@forEach
                    val mapped = item.toFlixora(source)
                    if (mapped.id.isBlank() || mapped.title.isBlank()) return@forEach
                    bannerCandidates.add(mapped)
                }
            }
            val banners = bannerCandidates.dedupeCanonical().take(16)
            if (banners.isNotEmpty()) {
                sections.add(
                    FlixoraHomeSection(
                        title = "Featured",
                        items = banners.toList(),
                        ranked = false,
                        isBanner = true
                    )
                )
            }
            feeds.forEach { (source, feed) ->
                feed?.sections.orEmpty().forEach { section ->
                    val title = section.title.trim().ifBlank { "Featured" }
                    val items = section.items
                        .filter { it.isSafeForDisplay() }
                        .map { it.toFlixora(source, title) }
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                        .distinctBy { it.id }
                    if (items.isNotEmpty()) {
                        sections.add(
                            FlixoraHomeSection(
                                title = title,
                                items = items,
                                ranked = section.isRanked,
                                isBanner = false
                            )
                        )
                    }
                }
            }

            if (sections.none { it.items.isNotEmpty() }) {
                throw IllegalStateException("Unable to load home feed from all sources")
            }
            val cached = encodeSections(sections)
            context.applicationContext
                .getSharedPreferences(HOME_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(HOME_KEY, cached)
                .apply()
            sections
        }

    suspend fun suggest(query: String): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val direct = withTimeoutOrNull(7_000L) {
            attempt { movieBox.suggest(clean, "en", true) }.getOrNull()
        }.orEmpty()
        direct.map { it.trim() }
            .filter { it.length >= 2 && !it.contains("<") && !it.contains(">") }
            .distinctBy { it.lowercase() }
            .take(8)
    }

    private fun interleaveSources(buckets: List<List<FlixoraMediaItem>>): List<FlixoraMediaItem> {
        val maxSize = buckets.maxOfOrNull { it.size } ?: 0
        return buildList {
            for (index in 0 until maxSize) {
                buckets.forEach { bucket ->
                    if (index < bucket.size) add(bucket[index])
                }
            }
        }
    }

    private fun List<FlixoraMediaItem>.dedupeCanonical(): List<FlixoraMediaItem> {
        val seen = mutableSetOf<String>()
        return filter { item ->
            seen.add(item.toRemoteMediaItem().canonicalDedupeKey())
        }
    }

    suspend fun searchItems(query: String, page: Int = 1, perPage: Int = 20): List<FlixoraMediaItem> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isBlank()) return@withContext emptyList()
            val effectivePage = page.coerceAtLeast(1)
            val limit = perPage.coerceAtLeast(10)
            val results = supervisorScope {
                val mbDeferred = async {
                    withTimeoutOrNull(12_000L) {
                        attempt { movieBox.search(clean, effectivePage, "en", true) }.getOrNull().orEmpty()
                    }.orEmpty().filter { it.isSafeForDisplay() }
                        .map { it.toFlixora(SOURCE_MOVIEBOX) }
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                        .distinctBy { it.id }
                }
                val mlbdDeferred = async {
                    withTimeoutOrNull(12_000L) {
                        attempt { movieLinkBd.search(clean, effectivePage, true) }.getOrNull().orEmpty()
                    }.orEmpty().filter { it.isSafeForDisplay() }
                        .map { it.toFlixora(SOURCE_MOVIELINKBD) }
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                        .distinctBy { it.id }
                }
                val hdDeferred = async {
                    withTimeoutOrNull(12_000L) {
                        attempt { hdHub4u.search(clean, effectivePage, true) }.getOrNull().orEmpty()
                    }.orEmpty().filter { it.isSafeForDisplay() }
                        .map { it.toFlixora(SOURCE_HDHUB4U) }
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                        .distinctBy { it.id }
                }
                listOf(mbDeferred.await(), mlbdDeferred.await(), hdDeferred.await())
            }
            val merged = interleaveSources(results)
                .dedupeCanonical()
                .distinctBy { "${it.source}:${it.id}" }
            registerAll(merged)
            merged.take(limit)
        }

    private fun registerAll(items: List<FlixoraMediaItem>) {
        items.forEach { registerItem(it) }
    }

    private suspend fun fetchDetail(item: FlixoraMediaItem): MediaDetail? {
        val normalized = normalizeItem(item)
        val remote = normalized.toRemoteMediaItem()
        val key = "${normalized.source}:${normalized.id}:${normalized.detailPath}"
        val now = System.currentTimeMillis()
        detailCache[key]?.takeIf { now - it.createdAt < 240_000L }?.let { return it.value }

        val detail = withTimeoutOrNull(18_000L) {
            when (normalized.source) {
                SOURCE_MOVIELINKBD -> attempt { movieLinkBd.getDetails(remote, true) }.getOrNull()
                SOURCE_HDHUB4U -> attempt { hdHub4u.getDetails(remote, true) }.getOrNull()
                else -> resolveMovieBoxRemoteItem(remote)?.let { candidate ->
                    attempt { movieBox.getDetails(candidate, "en", true) }.getOrNull()
                }
            }
        }
        if (detail != null) {
            registerItem(normalized)
            detailCache[key] = CacheEntry(System.currentTimeMillis(), detail)
        }
        return detail
    }

    suspend fun detailRich(item: FlixoraMediaItem): JSONObject {
        val baseItem = registerItem(item)
        return withContext(Dispatchers.IO) {
            val detail = attempt { fetchDetail(baseItem) }.getOrNull()
            val detailItem = detail?.item
            val description = detail?.synopsis?.trim().orEmpty()
                .ifBlank { detailItem?.description?.trim().orEmpty() }
                .ifBlank { baseItem.description }
            val richItem = baseItem.copy(
                title = detailItem?.title?.takeIf { it.isNotBlank() } ?: baseItem.title,
                cover = baseItem.cover.ifBlank { detailItem?.posterUrl.orEmpty() },
                backdrop = baseItem.backdrop.ifBlank {
                    detailItem?.backdropUrl.orEmpty().ifBlank { detailItem?.posterUrl.orEmpty() }
                },
                rating = baseItem.rating.ifBlank { detailItem?.rating.orEmpty() },
                year = baseItem.year.ifBlank { detailItem?.year.orEmpty() },
                genre = baseItem.genre.ifBlank { detailItem?.genres?.joinToString(", ").orEmpty() },
                country = baseItem.country.ifBlank { detailItem?.country.orEmpty() },
                description = description,
                language = baseItem.language.ifBlank { detailItem?.languageBadge.orEmpty() },
                releaseDate = baseItem.releaseDate.ifBlank { detailItem?.releaseDate.orEmpty() },
                source = baseItem.source
            )
            if (description.isNotBlank() && description != baseItem.description) {
                itemRegistry[baseItem.id] = richItem
            }
            val richJson = richItem.toJson().apply {
                put("description", description)
                put("source", baseItem.source)
            }
            val dubs = JSONArray()
            val seenDubs = mutableSetOf<String>()
            fun addDub(label: String) {
                val clean = label.trim()
                val key = clean.lowercase()
                if (clean.isBlank() || clean.equals("null", true) || clean.equals("original audio", true)) return
                if (seenDubs.add(key)) dubs.put(JSONObject().put("name", clean))
            }
            detail?.dubs.orEmpty().forEach { addDub(it.label) }
            if (dubs.length() == 0) detail?.audioLanguages.orEmpty().forEach { addDub(it) }
            JSONObject()
                .put("subjectId", baseItem.id)
                .put("id", baseItem.id)
                .put("title", richItem.title)
                .put("description", description)
                .put("source", baseItem.source)
                .put("item", richJson)
                .put("dubs", dubs)
        }
    }

    suspend fun playDetail(item: FlixoraMediaItem): JSONObject {
        val normalized = registerItem(item)
        return withContext(Dispatchers.IO) {
            val itemJson = normalized.toJson().apply {
                put("source", normalized.source)
            }
            JSONObject()
                .put("id", normalized.id)
                .put("subjectId", normalized.id)
                .put("title", normalized.title)
                .put("description", normalized.description)
                .put("detailPath", normalized.detailPath)
                .put("isSeries", normalized.isSeries)
                .put("source", normalized.source)
                .put("item", itemJson)
        }
    }

    // -------------------------------------------------------------------------
    // Seasons / Streams
    // -------------------------------------------------------------------------

    private fun buildSeasonsJson(detail: MediaDetail?, isSeries: Boolean): JSONArray {
        val result = JSONArray()
        detail?.seasons.orEmpty().forEach { season ->
            val seasonNumber = season.seasonNumber.coerceAtLeast(1)
            val episodes = season.episodes
                .mapNotNull { episode -> episode.episode.takeIf { it > 0 } }
                .distinct()
                .sorted()
            if (episodes.isNotEmpty()) {
                result.put(
                    JSONObject()
                        .put("se", seasonNumber)
                        .put("episodes", JSONArray(episodes))
                )
            }
        }
        if (result.length() == 0 && isSeries) {
            result.put(
                JSONObject()
                    .put("se", 1)
                    .put("episodes", JSONArray().put(1))
            )
        }
        return result
    }

    suspend fun seasons(subjectId: String): JSONArray {
        val id = subjectId.trim()
        if (id.isBlank()) return JSONArray()
        val item = itemRegistry[id]
        return cachedRequest(
            cache = seasonsCache,
            inFlight = seasonsInFlight,
            key = id,
            ttlMillis = 300_000L,
            copyValue = { JSONArray(it.toString()) }
        ) {
            if (item == null) {
                // Detail may already be cached by detailRich/playDetail before the
                // explicit item registration lands in the registry.
                val cachedDetail = detailCache.values
                    .firstOrNull { it.value.item.id == id }
                    ?.value
                if (cachedDetail != null) {
                    buildSeasonsJson(cachedDetail, isSeries = true)
                } else {
                    JSONArray()
                }
            } else {
                val detail = attempt { fetchDetail(item) }.getOrNull()
                buildSeasonsJson(detail, item.isSeries)
            }
        }
    }

    private suspend fun fetchMovieBoxStreams(
        item: MediaItem,
        season: Int,
        episode: Int
    ): Pair<List<StreamOption>, List<CaptionTrack>> {
        val primary = attempt {
            movieBox.getStreams(item.id, item.detailPath, season, episode, "en")
        }.getOrNull()
        if (primary != null && primary.first.isNotEmpty()) return primary
        val altSeason = if (season == 0) 1 else 0
        val altEpisode = if (episode == 0) 1 else 0
        val alternate = attempt {
            movieBox.getStreams(item.id, item.detailPath, altSeason, altEpisode, "en")
        }.getOrNull()
        return when {
            alternate != null && alternate.first.isNotEmpty() -> alternate
            primary != null -> primary
            alternate != null -> alternate
            else -> emptyList<StreamOption>() to emptyList()
        }
    }

    private suspend fun fetchStreamsForSource(
        source: String,
        item: MediaItem,
        isMovie: Boolean,
        season: Int,
        episode: Int,
        timeoutMs: Long
    ): Pair<List<StreamOption>, List<CaptionTrack>> {
        val effectiveSeason = if (isMovie) 0 else season.coerceAtLeast(1)
        val effectiveEpisode = if (isMovie) 0 else episode.coerceAtLeast(1)
        return withTimeoutOrNull(timeoutMs) {
            when (source) {
                SOURCE_MOVIELINKBD -> attempt {
                    movieLinkBd.getStreams(
                        item.copy(source = SOURCE_MOVIELINKBD),
                        isMovie,
                        effectiveSeason,
                        effectiveEpisode
                    )
                }.getOrNull()
                SOURCE_HDHUB4U -> attempt {
                    hdHub4u.getStreams(
                        item.copy(source = SOURCE_HDHUB4U),
                        isMovie,
                        effectiveSeason,
                        effectiveEpisode
                    )
                }.getOrNull()
                else -> {
                    val candidate = resolveMovieBoxRemoteItem(item.copy(source = SOURCE_MOVIEBOX))
                    if (candidate == null) null else fetchMovieBoxStreams(
                        candidate,
                        effectiveSeason,
                        effectiveEpisode
                    )
                }
            }
        } ?: (emptyList<StreamOption>() to emptyList())
    }

    private suspend fun findOnSource(item: FlixoraMediaItem, source: String): MediaItem? {
        val query = MovieBoxDirectClient.cleanSearchTitle(item.title).ifBlank { item.title }
        val hits = withTimeoutOrNull(6_000L) {
            when (source) {
                SOURCE_MOVIELINKBD -> attempt {
                    movieLinkBd.search(query, 1, true)
                }.getOrNull().orEmpty().map { it.copy(source = SOURCE_MOVIELINKBD) }
                SOURCE_HDHUB4U -> attempt {
                    hdHub4u.search(query, 1, true)
                }.getOrNull().orEmpty().map { it.copy(source = SOURCE_HDHUB4U) }
                else -> attempt {
                    movieBox.search(query, 1, "en", true)
                }.getOrNull().orEmpty().map { it.copy(source = SOURCE_MOVIEBOX) }
            }
        }.orEmpty()
        return pickBestMatch(item.toRemoteMediaItem(), hits)
    }

    private fun detectStreamKind(url: String, format: String): String {
        val path = url.substringBefore("?").substringBefore("#").lowercase()
        val fmt = format.trim().uppercase()
        return when {
            fmt.contains("HLS") || path.endsWith(".m3u8") -> "hls"
            fmt.contains("DASH") || fmt.contains("MPD") || path.endsWith(".mpd") -> "dash"
            else -> "mp4"
        }
    }

    private fun streamToJson(option: StreamOption): JSONObject {
        val url = option.url.trim()
        val format = option.format.trim()
        val kind = detectStreamKind(url, format)
        val quality = option.quality.trim().ifBlank {
            Regex("""(\d{3,4}p)""", RegexOption.IGNORE_CASE).find(option.label)?.groupValues?.getOrNull(1)
                ?: if (option.label.contains("4k", true)) "2160p" else "HD"
        }
        val label = option.label.trim().ifBlank {
            listOf(quality, format.ifBlank { kind.uppercase() }).joinToString(" • ")
        }
        val mergedHeaders = LinkedHashMap<String, String>()
        mergedHeaders["User-Agent"] = MovieBoxDirectClient.CHROME_USER_AGENT
        option.headers.forEach { (key, value) ->
            if (key.isNotBlank() && value.isNotBlank()) mergedHeaders[key] = value
        }
        val headers = JSONObject()
        mergedHeaders.forEach { (key, value) -> headers.put(key, value) }
        return JSONObject()
            .put("url", url)
            .put("label", label)
            .put("kind", kind)
            .put("quality", quality)
            .put("headers", headers)
            .apply {
                if (option.audioLanguage.isNotBlank()) put("language", option.audioLanguage.trim())
                if (format.isNotBlank()) put("format", format)
                if (option.sizeText.isNotBlank()) put("sizeText", option.sizeText.trim())
            }
    }

    private fun captionToJson(track: CaptionTrack): JSONObject {
        val label = track.label.trim().ifBlank { track.language.trim() }.ifBlank { track.url.trim() }
        return JSONObject()
            .put("label", label)
            .put("language", track.language.trim())
            .put("url", track.url.trim())
    }

    private suspend fun resolveStreamsJson(
        item: FlixoraMediaItem,
        season: Int,
        episode: Int,
        isSeries: Boolean,
        includeSubtitles: Boolean,
        timeoutMs: Long
    ): JSONObject {
        val normalized = registerItem(item)
        val source = normalized.source
        val isMovie = !isSeries
        val remote = normalized.toRemoteMediaItem()

        var usedSource = source
        var result = fetchStreamsForSource(source, remote, isMovie, season, episode, timeoutMs)

        // If the item's own source has no playable stream, try matching title on
        // the other two direct sources before giving up.
        if (result.first.isEmpty()) {
            for (alternativeSource in listOf(SOURCE_MOVIEBOX, SOURCE_MOVIELINKBD, SOURCE_HDHUB4U)) {
                if (alternativeSource == source) continue
                val candidate = findOnSource(normalized, alternativeSource) ?: continue
                val alternative = fetchStreamsForSource(
                    alternativeSource,
                    candidate,
                    isMovie,
                    season,
                    episode,
                    timeoutMs.coerceAtMost(10_000L)
                )
                if (alternative.first.isNotEmpty()) {
                    result = alternative
                    usedSource = alternativeSource
                    break
                }
            }
        }

        val links = JSONArray()
        val seenUrls = mutableSetOf<String>()
        result.first.forEach { option ->
            val url = option.url.trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) return@forEach
            if (seenUrls.add(url)) links.put(streamToJson(option))
        }
        if (links.length() == 0) {
            throw IllegalStateException("No playable stream found for ${normalized.title}")
        }

        val subtitles = JSONArray()
        if (includeSubtitles) {
            val seenSubtitleUrls = mutableSetOf<String>()
            result.second.forEach { track ->
                val url = track.url.trim()
                if (!url.startsWith("http://") && !url.startsWith("https://")) return@forEach
                if (seenSubtitleUrls.add(url)) subtitles.put(captionToJson(track))
            }
        }
        return JSONObject()
            .put("links", links)
            .put("subtitles", subtitles)
            .put("source", usedSource)
    }

    suspend fun streams(
        detail: JSONObject,
        season: Int = 0,
        episode: Int = 0,
        isSeries: Boolean,
        forceRefresh: Boolean = false
    ): JSONObject {
        val item = parseItemFromDetail(detail)
        val key = "${item.source}:${item.id}:$season:$episode:$isSeries"
        if (forceRefresh) streamsCache.remove(key)
        return cachedRequest(
            cache = streamsCache,
            inFlight = streamsInFlight,
            key = key,
            ttlMillis = 120_000L,
            copyValue = { JSONObject(it.toString()) }
        ) {
            withTimeoutOrNull(32_000L) {
                resolveStreamsJson(
                    item = item,
                    season = season,
                    episode = episode,
                    isSeries = isSeries,
                    includeSubtitles = true,
                    timeoutMs = 16_000L
                )
            } ?: throw IllegalStateException("Timed out while loading streams")
        }
    }

    suspend fun streamsFast(
        detail: JSONObject,
        season: Int = 0,
        episode: Int = 0,
        isSeries: Boolean,
        forceRefresh: Boolean = false
    ): JSONObject {
        val item = parseItemFromDetail(detail)
        val key = "${item.source}:${item.id}:$season:$episode:$isSeries"
        if (forceRefresh) {
            fastStreamsCache.remove(key)
            streamsCache.remove(key)
        }
        return cachedRequest(
            cache = fastStreamsCache,
            inFlight = fastStreamsInFlight,
            key = key,
            ttlMillis = 120_000L,
            copyValue = { JSONObject(it.toString()) }
        ) {
            withTimeoutOrNull(22_000L) {
                resolveStreamsJson(
                    item = item,
                    season = season,
                    episode = episode,
                    isSeries = isSeries,
                    includeSubtitles = false,
                    timeoutMs = 12_000L
                )
            } ?: throw IllegalStateException("Timed out while loading streams")
        }
    }

    /**
     * Match FLIXORA's original details-page prewarm flow: resolve playback
     * detail, first playable season/episode when applicable, and stream links
     * before the user presses Watch Now. The player reuses these cached results.
     */
    fun prewarmPlayback(item: FlixoraMediaItem) {
        val normalized = registerItem(item)
        playbackPrewarmScope.launch {
            try {
                val detail = playDetail(normalized)
                if (!normalized.isSeries) {
                    attempt { streamsFast(detail, 0, 0, isSeries = false) }
                } else {
                    coroutineScope {
                        val seasonsDeferred = async {
                            attempt { seasons(normalized.id) }.getOrNull() ?: JSONArray()
                        }
                        attempt { streamsFast(detail, 1, 1, isSeries = true) }
                        val available = seasonsDeferred.await()
                        val firstSeason = available.optJSONObject(0) ?: return@coroutineScope
                        val season = firstSeason.optInt("se", 1).coerceAtLeast(1)
                        val episodes = firstSeason.optJSONArray("episodes")
                        val episode = (if (episodes != null && episodes.length() > 0) {
                            episodes.optInt(0, 1)
                        } else {
                            1
                        }).coerceAtLeast(1)
                        if (season != 1 || episode != 1) {
                            attempt { streamsFast(detail, season, episode, isSeries = true) }
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Playback prewarm failed for ${normalized.id}: ${error.message}")
            }
        }
    }
}
