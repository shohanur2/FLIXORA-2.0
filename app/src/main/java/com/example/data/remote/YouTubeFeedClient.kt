package com.example.data.remote

import android.util.Log
import com.example.data.model.CommentItem
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Full-coverage YouTube client without requiring any API key:
 * - Primary engine: YouTube InnerTube JSON API (`youtubei/v1/search`, region `gl=BD`) with real
 *   multi-page `continuation` tokens for unlimited scrolling across ALL YouTube videos & new natoks.
 * - Fallback engine: Desktop YouTube HTML (`ytInitialData` `videoRenderer` & `videoWithContextRenderer`).
 * - Live Autocomplete: Google/YouTube `suggestqueries` endpoint for instant Bangla & English suggestions.
 * - Channel RSS warm supplement: Verified top Bangla Natok & Music channels for instant latest uploads.
 * - Direct URL resolver: Official YouTube oEmbed for pasted links.
 */
class YouTubeFeedClient {

    companion object {
        private const val TAG = "YouTubeFeedClient"
        private const val FEED_CACHE_TTL_MS = 4 * 60 * 1000L
        private const val SEARCH_CACHE_TTL_MS = 3 * 60 * 1000L
        private const val SUGGEST_CACHE_TTL_MS = 5 * 60 * 1000L

        private const val INNERTUBE_SEARCH_URL = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false"
        private const val INNERTUBE_NEXT_URL = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        // YouTube search `sp` filter params:
        // Videos only (by relevance)
        private const val PARAMS_VIDEOS_RELEVANCE = "EgIQAQ%3D%3D"
        // Videos only (sorted by upload date — surfaces brand-new uploads from minutes/hours ago)
        private const val PARAMS_VIDEOS_UPLOAD_DATE = "CAISAhAB"

        private data class ChannelSpec(
            val id: String,
            val name: String,
            val isMusic: Boolean
        )

        // Live-verified Bangla Natok official YouTube channels (RSS supplement)
        private val NATOK_CHANNELS = listOf(
            ChannelSpec("UCIjLRyywnG8olYXAEVYGYgQ", "CMV", isMusic = false),
            ChannelSpec("UCdDFNL70nlMisJUYHjJF-YA", "Cinema Wala", isMusic = false),
            ChannelSpec("UCsjSRfeVFmJcps2Bki1dRCw", "NTV Natok", isMusic = false),
            ChannelSpec("UC3wfNI_ZipV1Nihswf540oA", "Capital Drama", isMusic = false),
            ChannelSpec("UCKRdwLxk_hBeiziMdNxDuoA", "Eagle Bangla Natok", isMusic = false),
            ChannelSpec("UCsr6QVeLlkitleHoS0T4IxQ", "Banglavision DRAMA", isMusic = false),
            ChannelSpec("UC9FHe3sU-2xmFyEOOHWGbxA", "CMV Entertainment", isMusic = false)
        )

        private val MUSIC_CHANNELS = listOf(
            ChannelSpec("UCEm3_CDVtH0uMtT5lrM5nTQ", "G Series Music", isMusic = true),
            ChannelSpec("UCSPE4hCJb9_V5aiTfdL2bRQ", "Sangeeta Music", isMusic = true),
            ChannelSpec("UC2GXNqco-k7fwg2SMM6SAzQ", "SVF Music", isMusic = true),
            ChannelSpec("UChz5aEi3dfrDVC8-YJsMUDA", "T-Series", isMusic = true)
        )

        fun extractVideoId(rawInput: String): String? {
            val trimmed = rawInput.trim()
            if (trimmed.isBlank()) return null
            val patterns = listOf(
                Regex("""(?:youtu\.be/|youtube\.com/(?:watch\?.*?v=|embed/|shorts/|live/))([A-Za-z0-9_-]{11})"""),
                Regex("""^([A-Za-z0-9_-]{11})$""")
            )
            for (pat in patterns) {
                val m = pat.find(trimmed)
                if (m != null) return m.groupValues[1]
            }
            return null
        }

        fun extractRawVideoIdFromMedia(item: MediaItem): String {
            return extractVideoId(item.detailPath)
                ?: extractVideoId(item.id.removePrefix("yt_"))
                ?: item.id.removePrefix("yt_")
        }

        fun formatCompactCount(count: Long): String = when {
            count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0).removeSuffix(".0")
            count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0).removeSuffix(".0")
            count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0).removeSuffix(".0")
            else -> count.toString()
        }

        fun parseCompactCount(raw: String): Int {
            val clean = raw.trim().uppercase().replace(",", "")
            val m = Regex("""(\d+(?:\.\d+)?)\s*([KMB])?""").find(clean) ?: return 0
            val num = m.groupValues[1].toDoubleOrNull() ?: return 0
            val mult = when (m.groupValues[2]) {
                "B" -> 1_000_000_000.0
                "M" -> 1_000_000.0
                "K" -> 1_000.0
                else -> 1.0
            }
            return (num * mult).coerceAtMost(Int.MAX_VALUE.toDouble()).toInt()
        }
    }

    data class YouTubeVideoExtras(
        val viewCountText: String = "",
        val comments: List<CommentItem> = emptyList(),
        val totalCommentsCount: Int = 0
    )

    private data class CachedVideoExtras(val data: YouTubeVideoExtras, val expiresAtMs: Long)

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private data class InnerTubePage(
        val items: List<MediaItem>,
        val nextContinuation: String?
    )

    private data class CachedSearch(val items: List<MediaItem>, val expiresAtMs: Long)
    private data class CachedSuggest(val items: List<String>, val expiresAtMs: Long)

    private val searchCache = ConcurrentHashMap<String, CachedSearch>()
    private val suggestCache = ConcurrentHashMap<String, CachedSuggest>()
    private val videoExtrasCache = ConcurrentHashMap<String, CachedVideoExtras>()
    // Maps "<cacheKey>|p<page>" -> continuation token to fetch page+1
    private val continuationTokens = ConcurrentHashMap<String, String>()

    @Volatile
    private var cachedNatoks: List<MediaItem> = emptyList()

    @Volatile
    private var cachedMusic: List<MediaItem> = emptyList()

    @Volatile
    private var cacheExpiresAtMs: Long = 0L

    private fun currentYearString(): String =
        runCatching { Calendar.getInstance().get(Calendar.YEAR).toString() }.getOrDefault("2026")

    /**
     * Fetches comprehensive Bangla Natok & Music catalogs across ALL YouTube channels/creators
     * (live InnerTube latest + trending searches + verified channel RSS feeds).
     */
    suspend fun fetchFeeds(forceRefresh: Boolean = false): Pair<List<MediaItem>, List<MediaItem>> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!forceRefresh && now < cacheExpiresAtMs && (cachedNatoks.isNotEmpty() || cachedMusic.isNotEmpty())) {
                return@withContext cachedNatoks to cachedMusic
            }

            val year = currentYearString()
            coroutineScope {
                val natokLatestDef = async {
                    fetchInnerTubePage(
                        query = "bangla new natok full drama",
                        params = PARAMS_VIDEOS_UPLOAD_DATE,
                        continuation = null,
                        isMusicHint = false,
                        badgeOverride = "Natok",
                        skipShorts = true
                    )
                }
                val natokTrendingDef = async {
                    fetchInnerTubePage(
                        query = "bangla new natok $year full",
                        params = PARAMS_VIDEOS_RELEVANCE,
                        continuation = null,
                        isMusicHint = false,
                        badgeOverride = "Natok",
                        skipShorts = true
                    )
                }
                val natokHitDef = async {
                    fetchInnerTubePage(
                        query = "new bangla drama telefilm full",
                        params = PARAMS_VIDEOS_RELEVANCE,
                        continuation = null,
                        isMusicHint = false,
                        badgeOverride = "Natok",
                        skipShorts = true
                    )
                }
                val musicBanglaDef = async {
                    fetchInnerTubePage(
                        query = "bangla new song $year official",
                        params = PARAMS_VIDEOS_RELEVANCE,
                        continuation = null,
                        isMusicHint = true,
                        badgeOverride = "Song",
                        skipShorts = true
                    )
                }
                val musicHindiDef = async {
                    fetchInnerTubePage(
                        query = "hindi new hit song $year official",
                        params = PARAMS_VIDEOS_RELEVANCE,
                        continuation = null,
                        isMusicHint = true,
                        badgeOverride = "Song",
                        skipShorts = true
                    )
                }
                val rssNatokJobs = NATOK_CHANNELS.map { ch -> async { fetchChannelEntries(ch) } }
                val rssMusicJobs = MUSIC_CHANNELS.map { ch -> async { fetchChannelEntries(ch) } }

                val natokLatestPage = natokLatestDef.await()
                val natokTrendingPage = natokTrendingDef.await()
                val natokHitPage = natokHitDef.await()
                val rssNatoks = interleaveLists(rssNatokJobs.awaitAll())

                val musicBanglaPage = musicBanglaDef.await()
                val musicHindiPage = musicHindiDef.await()
                val rssMusic = interleaveLists(rssMusicJobs.awaitAll())

                // Save continuation tokens so Natok & Music tabs support unlimited Page 2, 3, 4... scrolling!
                natokLatestPage.nextContinuation?.let { continuationTokens["feed_natok_latest|p1"] = it }
                natokTrendingPage.nextContinuation?.let { continuationTokens["feed_natok_trending|p1"] = it }
                musicBanglaPage.nextContinuation?.let { continuationTokens["feed_music_bangla|p1"] = it }
                musicHindiPage.nextContinuation?.let { continuationTokens["feed_music_hindi|p1"] = it }

                val natoks = interleaveLists(
                    listOf(natokLatestPage.items, natokTrendingPage.items, rssNatoks, natokHitPage.items)
                ).distinctBy { it.id }

                val music = interleaveLists(
                    listOf(musicBanglaPage.items, musicHindiPage.items, rssMusic)
                ).distinctBy { it.id }

                if (natoks.isNotEmpty() || music.isNotEmpty()) {
                    cachedNatoks = natoks
                    cachedMusic = music
                    cacheExpiresAtMs = System.currentTimeMillis() + FEED_CACHE_TTL_MS
                }
                natoks to music
            }
        }

    /**
     * Paginated Bangla Natok catalog (Page 1 = fresh latest + trending + RSS; Page 2+ = infinite YouTube continuation).
     */
    suspend fun fetchNatokCatalog(page: Int = 1, forceRefresh: Boolean = false): List<MediaItem> =
        withContext(Dispatchers.IO) {
            if (page <= 1) {
                return@withContext fetchFeeds(forceRefresh).first
            }
            val prevKeyLatest = "feed_natok_latest|p${page - 1}"
            val prevKeyTrending = "feed_natok_trending|p${page - 1}"
            val tokLatest = continuationTokens[prevKeyLatest]
            val tokTrending = continuationTokens[prevKeyTrending]

            coroutineScope {
                val latestNextDef = async {
                    if (!tokLatest.isNullOrBlank()) {
                        fetchInnerTubePage(
                            query = null,
                            params = null,
                            continuation = tokLatest,
                            isMusicHint = false,
                            badgeOverride = "Natok",
                            skipShorts = true
                        )
                    } else {
                        // Fallback varied fresh Bangla Natok queries if user jumped pages
                        val extraQueries = listOf(
                            "bangla romantic natok full",
                            "bangla comedy natok full",
                            "eid bangla natok full",
                            "bangla new natok apurbo jovan tawsif",
                            "bangla new natok niloy alamgir"
                        )
                        val q = extraQueries[(page - 2) % extraQueries.size]
                        fetchInnerTubePage(q, PARAMS_VIDEOS_RELEVANCE, null, false, "Natok", skipShorts = true)
                    }
                }
                val trendingNextDef = async {
                    if (!tokTrending.isNullOrBlank()) {
                        fetchInnerTubePage(
                            query = null,
                            params = null,
                            continuation = tokTrending,
                            isMusicHint = false,
                            badgeOverride = "Natok",
                            skipShorts = true
                        )
                    } else {
                        InnerTubePage(emptyList(), null)
                    }
                }
                val pLatest = latestNextDef.await()
                val pTrending = trendingNextDef.await()
                pLatest.nextContinuation?.let { continuationTokens["feed_natok_latest|p$page"] = it }
                pTrending.nextContinuation?.let { continuationTokens["feed_natok_trending|p$page"] = it }
                interleaveLists(listOf(pLatest.items, pTrending.items)).distinctBy { it.id }
            }
        }

    /**
     * Paginated Bangla & Hindi Music catalog (Page 1 = fresh latest + RSS; Page 2+ = infinite YouTube continuation).
     */
    suspend fun fetchMusicCatalog(page: Int = 1, forceRefresh: Boolean = false): List<MediaItem> =
        withContext(Dispatchers.IO) {
            if (page <= 1) {
                return@withContext fetchFeeds(forceRefresh).second
            }
            val tokBangla = continuationTokens["feed_music_bangla|p${page - 1}"]
            val tokHindi = continuationTokens["feed_music_hindi|p${page - 1}"]

            coroutineScope {
                val banglaNextDef = async {
                    if (!tokBangla.isNullOrBlank()) {
                        fetchInnerTubePage(null, null, tokBangla, true, "Song", skipShorts = true)
                    } else {
                        val extra = listOf("bangla romantic song official", "bangla movie song hit", "bangla folk song official")
                        fetchInnerTubePage(extra[(page - 2) % extra.size], PARAMS_VIDEOS_RELEVANCE, null, true, "Song", skipShorts = true)
                    }
                }
                val hindiNextDef = async {
                    if (!tokHindi.isNullOrBlank()) {
                        fetchInnerTubePage(null, null, tokHindi, true, "Song", skipShorts = true)
                    } else {
                        InnerTubePage(emptyList(), null)
                    }
                }
                val pBangla = banglaNextDef.await()
                val pHindi = hindiNextDef.await()
                pBangla.nextContinuation?.let { continuationTokens["feed_music_bangla|p$page"] = it }
                pHindi.nextContinuation?.let { continuationTokens["feed_music_hindi|p$page"] = it }
                interleaveLists(listOf(pBangla.items, pHindi.items)).distinctBy { it.id }
            }
        }

    /**
     * Live full-YouTube search for ANY keyword (Bangla Natok, actors, songs, full movies, vlogs,
     * tutorials, newly uploaded videos, etc.) with multi-page continuation support.
     */
    suspend fun searchYouTube(
        query: String,
        maxResults: Int = 24,
        page: Int = 1,
        sortByLatest: Boolean = false
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()

        val safePage = page.coerceAtLeast(1)
        val baseKey = "${clean.lowercase()}|${if (sortByLatest) "new" else "rel"}"
        val cacheKey = "$baseKey|p$safePage"
        val cached = searchCache[cacheKey]
        if (cached != null && System.currentTimeMillis() < cached.expiresAtMs) {
            return@withContext cached.items.take(maxResults)
        }

        val lower = clean.lowercase()
        val isMusicQuery = "song" in lower || "music" in lower || "gan" in lower || "gaan" in lower ||
            "audio" in lower || "গান" in clean
        val isNatokQuery = "natok" in lower || "drama" in lower || "telefilm" in lower || "নাটক" in clean
        val badge = when {
            isNatokQuery -> "Natok"
            isMusicQuery -> "Song"
            else -> "YouTube"
        }

        val pageResult = if (safePage == 1) {
            val sp = if (sortByLatest) PARAMS_VIDEOS_UPLOAD_DATE else PARAMS_VIDEOS_RELEVANCE
            val primary = fetchInnerTubePage(
                query = clean,
                params = sp,
                continuation = null,
                isMusicHint = isMusicQuery,
                badgeOverride = badge,
                skipShorts = false
            )
            if (primary.items.isNotEmpty()) {
                primary
            } else {
                // Fallback to Desktop YouTube HTML search
                val htmlItems = searchYouTubeHtmlFallback(clean, isMusicQuery, badge)
                InnerTubePage(htmlItems, null)
            }
        } else {
            val prevToken = continuationTokens["$baseKey|p${safePage - 1}"]
            if (!prevToken.isNullOrBlank()) {
                fetchInnerTubePage(
                    query = null,
                    params = null,
                    continuation = prevToken,
                    isMusicHint = isMusicQuery,
                    badgeOverride = badge,
                    skipShorts = false
                )
            } else {
                // If no continuation token cached for previous page, fetch page 1 then step forward
                val sp = if (sortByLatest) PARAMS_VIDEOS_UPLOAD_DATE else PARAMS_VIDEOS_RELEVANCE
                var cur = fetchInnerTubePage(clean, sp, null, isMusicQuery, badge, skipShorts = false)
                cur.nextContinuation?.let { continuationTokens["$baseKey|p1"] = it }
                var step = 1
                while (step < safePage && !cur.nextContinuation.isNullOrBlank()) {
                    cur = fetchInnerTubePage(null, null, cur.nextContinuation, isMusicQuery, badge, skipShorts = false)
                    step++
                    cur.nextContinuation?.let { continuationTokens["$baseKey|p$step"] = it }
                }
                if (step == safePage) cur else InnerTubePage(emptyList(), null)
            }
        }

        pageResult.nextContinuation?.let { continuationTokens[cacheKey] = it }

        val finalList = if (pageResult.items.isNotEmpty()) {
            pageResult.items
        } else if (safePage == 1) {
            searchLoadedFeedsLocal(clean)
        } else {
            emptyList()
        }

        if (finalList.isNotEmpty()) {
            searchCache[cacheKey] = CachedSearch(finalList, System.currentTimeMillis() + SEARCH_CACHE_TTL_MS)
        }
        finalList.take(maxResults)
    }

    /**
     * Real-time YouTube search autocomplete suggestions (Bangla + English, ~150ms, zero API key).
     */
    suspend fun suggestYouTube(query: String, maxSuggestions: Int = 8): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        val key = clean.lowercase()
        val cached = suggestCache[key]
        if (cached != null && System.currentTimeMillis() < cached.expiresAtMs) {
            return@withContext cached.items.take(maxSuggestions)
        }
        val encoded = runCatching { URLEncoder.encode(clean, "UTF-8") }.getOrNull() ?: return@withContext emptyList()
        val url = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=en&gl=BD&q=$encoded"
        val out = runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9,bn;q=0.8")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList<String>()
                val body = res.body?.string().orEmpty()
                val arr = JSONArray(body)
                val listArr = arr.optJSONArray(1) ?: return@use emptyList<String>()
                buildList {
                    for (i in 0 until listArr.length()) {
                        val s = listArr.optString(i).trim()
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
        }.getOrDefault(emptyList())

        if (out.isNotEmpty()) {
            suggestCache[key] = CachedSuggest(out, System.currentTimeMillis() + SUGGEST_CACHE_TTL_MS)
        }
        out.take(maxSuggestions)
    }

    private fun searchLoadedFeedsLocal(query: String): List<MediaItem> {
        val clean = query.trim().lowercase()
        val tokens = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        return (cachedNatoks + cachedMusic)
            .filter { item ->
                val haystack = "${item.title} ${item.country} ${item.languageBadge}".lowercase()
                haystack.contains(clean) || (tokens.size > 1 && tokens.all { haystack.contains(it) })
            }
            .distinctBy { it.id }
    }

    suspend fun resolveDirectYouTubeUrl(rawUrl: String): MediaItem? = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(rawUrl) ?: return@withContext null
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val oembedUrl = "https://www.youtube.com/oembed?url=${URLEncoder.encode(watchUrl, "UTF-8")}&format=json"

        var title = "YouTube Video ($videoId)"
        var author = "YouTube"

        runCatching {
            val req = Request.Builder()
                .url(oembedUrl)
                .header("User-Agent", DESKTOP_USER_AGENT)
                .build()
            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) {
                    val obj = JSONObject(res.body?.string().orEmpty())
                    title = obj.optString("title").ifBlank { title }
                    author = obj.optString("author_name").ifBlank { author }
                }
            }
        }

        MediaItem(
            id = "yt_$videoId",
            title = title,
            posterUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
            backdropUrl = "https://i.ytimg.com/vi/$videoId/sddefault.jpg",
            mediaType = MediaCategoryType.MOVIE,
            source = "youtube",
            languageBadge = "YouTube",
            qualityBadge = "YT",
            genres = listOf("YouTube"),
            country = author,
            detailPath = "https://www.youtube.com/embed/$videoId"
        )
    }

    fun buildDetail(item: MediaItem): MediaDetail {
        val videoId = extractRawVideoIdFromMedia(item)
        val normalizedItem = item.copy(
            source = "youtube",
            detailPath = item.detailPath.ifBlank { "https://www.youtube.com/embed/$videoId" }
        )
        val streams = buildStreams(normalizedItem)
        val synopsisText = item.description.ifBlank {
            buildString {
                if (item.country.isNotBlank()) append("Channel: ${item.country} • ")
                append("Official YouTube online stream on CineNova.")
            }
        }
        return MediaDetail(
            item = normalizedItem,
            synopsis = synopsisText,
            streams = streams,
            resourceTitle = if (item.country.isNotBlank()) "${item.title} • ${item.country}" else item.title
        )
    }

    /**
     * Fetches related YouTube videos for the "More Like This" shelf under a YouTube video.
     */
    suspend fun fetchRelated(item: MediaItem, maxResults: Int = 12): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val isMusic = item.languageBadge.equals("Song", ignoreCase = true) ||
                item.genres.any { it.equals("Music", ignoreCase = true) }
            val querySeed = buildString {
                val cleanChannel = item.country.trim()
                if (cleanChannel.isNotBlank() && !cleanChannel.equals("YouTube", ignoreCase = true)) {
                    append(cleanChannel)
                    append(if (isMusic) " song" else " bangla natok")
                } else {
                    append(item.title.split("|", "-", "•").firstOrNull()?.trim().orEmpty().take(36))
                    if (!isMusic) append(" bangla natok")
                }
            }.trim()

            val searched = if (querySeed.length >= 3) {
                runCatching { searchYouTube(querySeed, maxResults = maxResults + 4, page = 1) }
                    .getOrDefault(emptyList())
                    .filterNot { it.id == item.id }
            } else {
                emptyList()
            }
            if (searched.size >= 4) {
                return@withContext searched.take(maxResults)
            }
            val (natoks, music) = runCatching { fetchFeeds() }.getOrDefault(emptyList<MediaItem>() to emptyList())
            val pool = if (isMusic) music else natoks
            (searched + pool).distinctBy { it.id }.filterNot { it.id == item.id }.take(maxResults)
        }

    fun buildStreams(item: MediaItem): List<StreamOption> {
        val videoId = extractRawVideoIdFromMedia(item)
        if (videoId.isBlank()) return emptyList()
        val embedUrl = "https://www.youtube.com/embed/$videoId?autoplay=1&playsinline=1&controls=0&rel=0&modestbranding=1&iv_load_policy=3&fs=0&disablekb=1"
        return listOf(
            StreamOption(
                id = "yt_stream_$videoId",
                label = "YouTube Player • HD",
                quality = "HD",
                url = embedUrl,
                format = "YOUTUBE",
                headers = mapOf(
                    "Referer" to "https://com.aistudio.cinepulse.kxmrvq/",
                    "User-Agent" to MovieBoxDirectClient.CHROME_USER_AGENT
                )
            )
        )
    }

    private fun postInnerTubeJson(url: String, extraFields: JSONObject.() -> Unit): String {
        val payload = JSONObject().apply {
            put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB")
                        .put("clientVersion", "2.20250301.00.00")
                        .put("hl", "en")
                        .put("gl", "BD")
                )
            )
            extraFields()
        }
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
                .header("Accept-Language", "en-US,en;q=0.9,bn;q=0.8")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) "" else res.body?.string().orEmpty()
            }
        }.onFailure {
            Log.w(TAG, "InnerTube request failed ($url): ${it.message}")
        }.getOrNull().orEmpty()
    }

    /**
     * Fetches live YouTube public view count and top viewer comments via InnerTube /next API.
     */
    suspend fun fetchVideoExtras(videoId: String, maxComments: Int = 25): YouTubeVideoExtras =
        withContext(Dispatchers.IO) {
            val cleanId = videoId.trim()
            if (cleanId.length != 11) return@withContext YouTubeVideoExtras()
            val now = System.currentTimeMillis()
            videoExtrasCache[cleanId]?.let { if (now < it.expiresAtMs) return@withContext it.data }

            val nextRaw = postInnerTubeJson(INNERTUBE_NEXT_URL) { put("videoId", cleanId) }
            if (nextRaw.isBlank()) return@withContext YouTubeVideoExtras()

            val nextRoot = runCatching { JSONObject(nextRaw) }.getOrNull() ?: return@withContext YouTubeVideoExtras()
            val viewCountText = extractViewCountFromNext(nextRoot)
            val (commentsHeaderCount, commentsToken) = extractCommentsPanelHeaderAndToken(nextRoot)

            val comments = if (!commentsToken.isNullOrBlank()) {
                val cmRaw = postInnerTubeJson(INNERTUBE_NEXT_URL) { put("continuation", commentsToken) }
                if (cmRaw.isNotBlank()) {
                    runCatching { parseCommentsFromNext(JSONObject(cmRaw), maxComments) }
                        .onFailure { Log.w(TAG, "YouTube comments parse failed for $cleanId: ${it.message}") }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }

            val extras = YouTubeVideoExtras(
                viewCountText = viewCountText,
                comments = comments,
                totalCommentsCount = maxOf(commentsHeaderCount, comments.size)
            )
            if (extras.viewCountText.isNotBlank() || extras.comments.isNotEmpty()) {
                videoExtrasCache[cleanId] = CachedVideoExtras(extras, now + 5 * 60 * 1000L)
            }
            extras
        }

    private fun extractRunsTextStatic(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText").trim()
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun extractViewCountFromNext(root: JSONObject): String {
        var shortView = ""
        var fullView = ""
        fun walk(node: Any?, depth: Int) {
            if (node == null || depth > 14 || shortView.isNotBlank()) return
            when (node) {
                is JSONObject -> {
                    val vvc = node.optJSONObject("videoViewCountRenderer")
                    if (vvc != null) {
                        shortView = extractRunsTextStatic(vvc.optJSONObject("shortViewCount")).trim()
                        fullView = extractRunsTextStatic(vvc.optJSONObject("viewCount")).trim()
                        if (shortView.isNotBlank() || fullView.isNotBlank()) return
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k == "frameworkUpdates" || k == "secondaryResults") continue
                        val child = node.opt(k)
                        if (child is JSONObject || child is JSONArray) walk(child, depth + 1)
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i), depth + 1)
                }
            }
        }
        walk(root, 0)
        return shortView.ifBlank { fullView }
    }

    private fun extractCommentsPanelHeaderAndToken(root: JSONObject): Pair<Int, String?> {
        val panels = root.optJSONArray("engagementPanels") ?: return 0 to null
        for (i in 0 until panels.length()) {
            val ep = panels.optJSONObject(i)?.optJSONObject("engagementPanelSectionListRenderer") ?: continue
            val panelId = ep.optString("panelIdentifier") + " " + ep.optString("targetId")
            if (!panelId.contains("comments", ignoreCase = true)) continue

            val headerCountText = extractRunsTextStatic(
                ep.optJSONObject("header")
                    ?.optJSONObject("engagementPanelTitleHeaderRenderer")
                    ?.optJSONObject("contextualInfo")
            )
            val totalCount = parseCompactCount(headerCountText)

            var token: String? = null
            fun findToken(node: Any?, depth: Int) {
                if (node == null || depth > 12 || !token.isNullOrBlank()) return
                when (node) {
                    is JSONObject -> {
                        val contTok = node.optJSONObject("continuationCommand")?.optString("token")?.trim()
                        if (!contTok.isNullOrBlank() && contTok.length >= 24) {
                            token = contTok
                            return
                        }
                        val keys = node.keys()
                        while (keys.hasNext()) {
                            val child = node.opt(keys.next())
                            if (child is JSONObject || child is JSONArray) findToken(child, depth + 1)
                        }
                    }
                    is JSONArray -> {
                        for (j in 0 until node.length()) findToken(node.opt(j), depth + 1)
                    }
                }
            }
            // Prefer sectionListRenderer continuation (Top comments), fallback to menu sort subMenuItems
            findToken(ep.optJSONObject("content"), 0)
            if (token.isNullOrBlank()) findToken(ep.optJSONObject("header"), 0)
            return totalCount to token
        }
        return 0 to null
    }

    private fun parseCommentsFromNext(root: JSONObject, maxComments: Int): List<CommentItem> {
        val out = mutableListOf<CommentItem>()
        val seenIds = mutableSetOf<String>()

        // Modern YouTube format: frameworkUpdates.entityBatchUpdate.mutations[*].payload.commentEntityPayload
        val mutations = root.optJSONObject("frameworkUpdates")
            ?.optJSONObject("entityBatchUpdate")
            ?.optJSONArray("mutations")
        if (mutations != null) {
            for (i in 0 until mutations.length()) {
                if (out.size >= maxComments) break
                val payload = mutations.optJSONObject(i)
                    ?.optJSONObject("payload")
                    ?.optJSONObject("commentEntityPayload")
                    ?: continue
                val props = payload.optJSONObject("properties") ?: continue
                val text = props.optJSONObject("content")?.optString("content")?.trim().orEmpty()
                if (text.isBlank()) continue
                val cid = props.optString("commentId").trim().ifBlank { "yt_c_$i" }
                if (!seenIds.add(cid)) continue

                val authorObj = payload.optJSONObject("author")
                val authorName = authorObj?.optString("displayName")?.trim().orEmpty()
                    .ifBlank { "YouTube Viewer" }
                val avatarUrl = authorObj?.optString("avatarThumbnailUrl")?.trim().orEmpty()
                val published = props.optString("publishedTime").trim()
                val toolbar = payload.optJSONObject("toolbar")
                val likesLabel = toolbar?.optString("likeCountNotliked")?.trim().orEmpty()
                    .ifBlank { toolbar?.optString("likeCountLiked")?.trim().orEmpty() }
                    .let { if (it == "0") "" else it }
                val likesInt = parseCompactCount(likesLabel)

                out.add(
                    CommentItem(
                        id = cid,
                        author = authorName,
                        avatarUrl = avatarUrl,
                        text = text,
                        timeText = published,
                        likes = likesInt,
                        likesText = likesLabel
                    )
                )
            }
        }
        if (out.isNotEmpty()) return out

        // Legacy fallback: commentRenderer inside onResponseReceivedEndpoints
        fun walkLegacy(node: Any?, depth: Int) {
            if (node == null || depth > 14 || out.size >= maxComments) return
            when (node) {
                is JSONObject -> {
                    val cr = node.optJSONObject("commentRenderer")
                    if (cr != null) {
                        val text = extractRunsTextStatic(cr.optJSONObject("contentText"))
                        if (text.isNotBlank()) {
                            val cid = cr.optString("commentId").trim().ifBlank { "yt_lc_${out.size}" }
                            if (seenIds.add(cid)) {
                                val author = extractRunsTextStatic(cr.optJSONObject("authorText")).ifBlank { "YouTube Viewer" }
                                val avatar = cr.optJSONObject("authorThumbnail")
                                    ?.optJSONArray("thumbnails")
                                    ?.optJSONObject(0)
                                    ?.optString("url")
                                    ?.trim().orEmpty()
                                val time = extractRunsTextStatic(cr.optJSONObject("publishedTimeText"))
                                val likesLabel = extractRunsTextStatic(cr.optJSONObject("voteCount"))
                                out.add(
                                    CommentItem(
                                        id = cid,
                                        author = author,
                                        avatarUrl = avatar,
                                        text = text,
                                        timeText = time,
                                        likes = parseCompactCount(likesLabel),
                                        likesText = likesLabel
                                    )
                                )
                            }
                        }
                        return
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val child = node.opt(keys.next())
                        if (child is JSONObject || child is JSONArray) walkLegacy(child, depth + 1)
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walkLegacy(node.opt(i), depth + 1)
                }
            }
        }
        walkLegacy(root, 0)
        return out
    }

    private fun fetchInnerTubePage(
        query: String?,
        params: String?,
        continuation: String?,
        isMusicHint: Boolean,
        badgeOverride: String,
        skipShorts: Boolean
    ): InnerTubePage {
        val jsonStr = postInnerTubeJson(INNERTUBE_SEARCH_URL) {
            if (!continuation.isNullOrBlank()) {
                put("continuation", continuation)
            } else {
                put("query", query.orEmpty())
                if (!params.isNullOrBlank()) {
                    put("params", params)
                }
            }
        }

        if (jsonStr.isBlank()) return InnerTubePage(emptyList(), null)
        return runCatching {
            parseYtJsonPage(jsonStr, isMusicHint, badgeOverride, skipShorts)
        }.onFailure {
            Log.w(TAG, "InnerTube JSON parse failed for '$query': ${it.message}")
        }.getOrDefault(InnerTubePage(emptyList(), null))
    }

    private fun searchYouTubeHtmlFallback(
        query: String,
        isMusicHint: Boolean,
        badgeOverride: String
    ): List<MediaItem> {
        val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrNull() ?: return emptyList()
        val url = "https://www.youtube.com/results?search_query=$encoded&sp=$PARAMS_VIDEOS_RELEVANCE"
        val html = runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9,bn;q=0.8")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) "" else res.body?.string().orEmpty()
            }
        }.getOrNull().orEmpty()

        if (html.isBlank()) return emptyList()
        val initialJson = extractYtInitialDataJson(html) ?: return emptyList()
        return runCatching {
            parseYtJsonPage(initialJson, isMusicHint, badgeOverride, skipShorts = false).items
        }.onFailure {
            Log.w(TAG, "Failed parsing desktop ytInitialData for '$query': ${it.message}")
        }.getOrDefault(emptyList())
    }

    /**
     * Linear balanced-brace JSON extraction from YouTube desktop search HTML (~2ms, zero regex backtracking risk).
     */
    private fun extractYtInitialDataJson(html: String): String? {
        val markers = listOf("var ytInitialData = ", "window[\"ytInitialData\"] = ", "ytInitialData\"] = ")
        var braceStart = -1
        for (marker in markers) {
            val idx = html.indexOf(marker)
            if (idx >= 0) {
                val after = idx + marker.length
                if (after < html.length && html[after] == '{') {
                    braceStart = after
                    break
                }
                val openIdx = html.indexOf('{', after)
                if (openIdx >= 0 && openIdx - after < 24) {
                    braceStart = openIdx
                    break
                }
            }
        }
        if (braceStart < 0) return null

        var depth = 0
        var inString = false
        var escaped = false
        val len = html.length
        for (i in braceStart until len) {
            val ch = html[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return html.substring(braceStart, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    private fun parseYtJsonPage(
        jsonStr: String,
        isMusicHint: Boolean,
        badgeOverride: String,
        skipShorts: Boolean
    ): InnerTubePage {
        val root = JSONObject(jsonStr)
        val out = mutableListOf<MediaItem>()
        val seenIds = mutableSetOf<String>()
        var nextContToken: String? = null

        fun extractRunsText(obj: JSONObject?): String = extractRunsTextStatic(obj)

        fun isShortDuration(durationText: String): Boolean {
            val parts = durationText.trim().split(":").mapNotNull { it.toIntOrNull() }
            if (parts.size == 2) {
                val totalSec = parts[0] * 60 + parts[1]
                return totalSec in 1..75
            }
            return false
        }

        fun addVideoRenderer(vr: JSONObject) {
            val videoId = vr.optString("videoId").trim()
            val title = extractRunsText(vr.optJSONObject("title"))
                .ifBlank { extractRunsText(vr.optJSONObject("headline")) }
            if (videoId.length != 11 || title.isBlank()) return
            if (skipShorts && (title.contains("#shorts", ignoreCase = true) || title.contains("#short", ignoreCase = true))) {
                return
            }
            val durationText = extractRunsText(vr.optJSONObject("lengthText"))
            if (skipShorts && isShortDuration(durationText)) return
            if (!seenIds.add(videoId)) return

            val channel = extractRunsText(vr.optJSONObject("ownerText"))
                .ifBlank { extractRunsText(vr.optJSONObject("longBylineText")) }
                .ifBlank { extractRunsText(vr.optJSONObject("shortBylineText")) }
                .ifBlank { "YouTube" }
            val publishedText = extractRunsText(vr.optJSONObject("publishedTimeText"))
            val rawViewText = extractRunsText(vr.optJSONObject("shortViewCountText"))
                .ifBlank { extractRunsText(vr.optJSONObject("viewCountText")) }
                .takeIf { it.contains("view", ignoreCase = true) || it.any(Char::isDigit) }
                .orEmpty()
            val lowerTitle = title.lowercase()
            val isNatok = !isMusicHint && ("natok" in lowerTitle || "drama" in lowerTitle || "telefilm" in lowerTitle || "নাটক" in title)
            val inferredBadge = when {
                isNatok -> "Natok"
                isMusicHint || "song" in lowerTitle || "music" in lowerTitle || "গান" in title -> "Song"
                durationText.isNotBlank() -> durationText
                else -> badgeOverride
            }
            out.add(
                MediaItem(
                    id = "yt_$videoId",
                    title = title,
                    posterUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                    backdropUrl = "https://i.ytimg.com/vi/$videoId/sddefault.jpg",
                    mediaType = if (isMusicHint && !isNatok) MediaCategoryType.MOVIE else MediaCategoryType.DRAMA,
                    source = "youtube",
                    year = Regex("(20\\d{2})").find(title)?.groupValues?.getOrNull(1).orEmpty(),
                    languageBadge = inferredBadge,
                    qualityBadge = durationText.ifBlank { "YT" },
                    genres = listOf(if (isMusicHint) "Music" else if (isNatok) "Bangla Natok" else "YouTube", channel),
                    country = channel,
                    releaseDate = publishedText,
                    viewCountText = rawViewText,
                    detailPath = "https://www.youtube.com/embed/$videoId",
                    description = buildString {
                        append(channel)
                        if (rawViewText.isNotBlank()) append(" • $rawViewText")
                        if (durationText.isNotBlank()) append(" • $durationText")
                        if (publishedText.isNotBlank()) append(" • $publishedText")
                    }
                )
            )
        }

        fun walk(node: Any?, depth: Int) {
            if (node == null || depth > 18) return
            when (node) {
                is JSONObject -> {
                    val vr = node.optJSONObject("videoRenderer")
                        ?: node.optJSONObject("videoWithContextRenderer")
                    if (vr != null) {
                        addVideoRenderer(vr)
                        return
                    }
                    // Capture pagination continuation token from continuationItemRenderer
                    val contItem = node.optJSONObject("continuationItemRenderer")
                    if (contItem != null && nextContToken == null) {
                        val tok = contItem
                            .optJSONObject("continuationEndpoint")
                            ?.optJSONObject("continuationCommand")
                            ?.optString("token")
                            ?.trim()
                        if (!tok.isNullOrBlank()) {
                            nextContToken = tok
                        }
                        return
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k == "promotedVideoRenderer" || k == "channelRenderer" || k == "shelfRenderer" || k == "reelShelfRenderer") continue
                        val child = node.opt(k)
                        if (child is JSONObject || child is JSONArray) {
                            walk(child, depth + 1)
                        }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walk(node.opt(i), depth + 1)
                    }
                }
            }
        }

        walk(root, 0)
        return InnerTubePage(out, nextContToken)
    }

    private fun fetchChannelEntries(channel: ChannelSpec): List<MediaItem> {
        val url = "https://www.youtube.com/feeds/videos.xml?channel_id=${channel.id}"
        val xml = runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_USER_AGENT)
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) "" else res.body?.string().orEmpty()
            }
        }.getOrNull().orEmpty()

        if (xml.isBlank()) return emptyList()
        return runCatching { parseAtomFeed(xml, channel) }
            .onFailure { Log.w(TAG, "Failed parsing RSS for ${channel.name}: ${it.message}") }
            .getOrDefault(emptyList())
    }

    private fun parseAtomFeed(xml: String, channel: ChannelSpec): List<MediaItem> {
        val out = mutableListOf<MediaItem>()
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var inEntry = false
        var videoId = ""
        var title = ""
        var thumb = ""
        var published = ""
        var description = ""
        var atomViews = ""
        var currentTag = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name.orEmpty()
                    if (currentTag == "entry") {
                        inEntry = true
                        videoId = ""
                        title = ""
                        thumb = ""
                        published = ""
                        description = ""
                        atomViews = ""
                    } else if (inEntry && currentTag == "media:thumbnail") {
                        val attrUrl = parser.getAttributeValue(null, "url").orEmpty()
                        if (attrUrl.isNotBlank()) thumb = attrUrl
                    } else if (inEntry && currentTag == "media:statistics") {
                        val v = parser.getAttributeValue(null, "views")?.trim()?.toLongOrNull() ?: 0L
                        if (v > 0L) atomViews = "${formatCompactCount(v)} views"
                    }
                }

                XmlPullParser.TEXT -> {
                    if (inEntry) {
                        val txt = parser.text.orEmpty()
                        when (currentTag) {
                            "yt:videoId" -> if (txt.isNotBlank()) videoId = txt.trim()
                            "title" -> if (txt.isNotBlank()) title += txt
                            "published" -> if (txt.isNotBlank()) published = txt.trim()
                            "media:description" -> if (description.length < 320) description += txt
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = parser.name.orEmpty()
                    if (tag == "entry" && inEntry) {
                        inEntry = false
                        val cleanTitle = title.trim()
                        val cleanId = videoId.trim()
                        if (cleanId.isNotBlank() && cleanTitle.isNotBlank() && !cleanTitle.contains("#shorts", ignoreCase = true)) {
                            val cleanThumb = "https://i.ytimg.com/vi/$cleanId/hqdefault.jpg"
                            val hqFallback = thumb.ifBlank { "https://i.ytimg.com/vi/$cleanId/sddefault.jpg" }
                            out.add(
                                MediaItem(
                                    id = "yt_$cleanId",
                                    title = cleanTitle,
                                    posterUrl = cleanThumb,
                                    backdropUrl = hqFallback,
                                    mediaType = if (channel.isMusic) MediaCategoryType.MOVIE else MediaCategoryType.DRAMA,
                                    source = "youtube",
                                    year = published.take(4).takeIf { it.all(Char::isDigit) && it.length == 4 }.orEmpty(),
                                    languageBadge = if (channel.isMusic) "Song" else "Natok",
                                    qualityBadge = "YT",
                                    genres = listOf(if (channel.isMusic) "Music" else "Bangla Natok", channel.name),
                                    country = channel.name,
                                    releaseDate = published.take(10),
                                    viewCountText = atomViews,
                                    detailPath = "https://www.youtube.com/embed/$cleanId",
                                    description = description.trim().take(280)
                                )
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return out
    }

    private fun interleaveLists(lists: List<List<MediaItem>>): List<MediaItem> {
        val maxLen = lists.maxOfOrNull { it.size } ?: 0
        val merged = mutableListOf<MediaItem>()
        for (i in 0 until maxLen) {
            for (list in lists) {
                if (i < list.size) merged.add(list[i])
            }
        }
        return merged
    }
}
