package com.example.data.remote

import android.util.Base64
import com.example.data.model.ApiStatusInfo
import com.example.data.model.CaptionTrack
import com.example.data.model.CastMember
import com.example.data.model.CategoryChip
import com.example.data.model.CommentItem
import com.example.data.model.DubOption
import com.example.data.model.EpisodeInfo
import com.example.data.model.FilterOptions
import com.example.data.model.HomeFeed
import com.example.data.model.HomeSection
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.ReelItem
import com.example.data.model.SeasonInfo
import com.example.data.model.SportsMatch
import com.example.data.model.StaffDetail
import com.example.data.model.StreamOption
import org.json.JSONArray
import org.json.JSONObject

object CinePulseJsonParser {

    private val matureKeywords = listOf(
        "adult18plus", "18+", "hentai", "uncensored", "midnight", "erotic",
        "porn", "xxx", "nsfw", "ecchi", "taboo charming", "bible black", "inbo", "overflow"
    )

    fun isSafeText(text: String): Boolean {
        val lower = text.lowercase()
        return matureKeywords.none { keyword -> lower.contains(keyword) }
    }

    private fun JSONObject.firstNonBlank(vararg keys: String): String {
        for (key in keys) {
            val raw = opt(key)
            when (raw) {
                is String -> if (raw.isNotBlank() && !raw.equals("null", ignoreCase = true)) return raw.trim()
                is Number -> return raw.toString()
            }
        }
        return ""
    }

    private fun normalizeImageUrl(raw: String, workerBaseUrl: String = ""): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return ""
        return when {
            trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") && workerBaseUrl.startsWith("http") ->
                workerBaseUrl.trimEnd('/') + trimmed
            else -> ""
        }
    }

    private fun normalizeDetailPath(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            val afterDetail = trimmed.substringAfter("/detail/", "")
            if (afterDetail.isNotBlank()) return afterDetail.substringBefore('?').substringBefore('#').trim('/')
            val afterMovies = trimmed.substringAfter("/movies/", "")
            if (afterMovies.isNotBlank()) return afterMovies.substringBefore('?').substringBefore('#').trim('/')
        }
        return trimmed
    }

    private fun JSONObject.extractImageUrl(vararg keys: String): String {
        for (key in keys) {
            val raw = opt(key)
            when (raw) {
                is String -> {
                    val normalized = normalizeImageUrl(raw)
                    if (normalized.isNotEmpty()) return normalized
                }
                is JSONObject -> {
                    val nested = raw.firstNonBlank(
                        "url", "src", "image", "cover", "poster", "thumbnail", "high", "original", "path"
                    )
                    val normalized = normalizeImageUrl(nested)
                    if (normalized.isNotEmpty()) return normalized
                }
            }
        }
        return ""
    }

    private fun unwrapRoot(jsonString: String): Any? {
        val trimmed = jsonString.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val obj = JSONObject(trimmed)
            obj.opt("data") ?: obj.opt("result") ?: obj.opt("results") ?: obj
        }
    }

    fun parseMediaItem(obj: JSONObject, defaultSource: String = "moviebox"): MediaItem? {
        val title = obj.firstNonBlank("title", "name", "subjectTitle", "movieTitle", "label")
        if (title.isBlank()) return null

        val id = obj.firstNonBlank("subjectId", "id", "movieId", "slug", "detailPath", "url")
            .ifBlank { title }
        val rawDetailPath = obj.firstNonBlank("detailPath", "url", "link", "slug", "href")
        if (id == "0" && rawDetailPath.isBlank()) return null

        val poster = obj.extractImageUrl(
            "poster", "posterUrl", "poster_url", "cover", "coverUrl", "cover_url",
            "thumbnail", "thumb", "thumbUrl", "image", "img", "imgUrl", "verticalCover", "pic", "picUrl"
        )
        val backdrop = obj.extractImageUrl(
            "backdrop", "backdropUrl", "banner", "bannerUrl", "horizontalCover", "still", "cover", "image"
        ).ifBlank { poster }

        val detailPath = normalizeDetailPath(rawDetailPath.ifBlank { obj.firstNonBlank("detailUrl") })
        val rawSource = obj.firstNonBlank("source", "provider", "site")
        val lowerPath = detailPath.lowercase()
        val looksLikeMlbdPath = lowerPath.contains("movielinkbd") ||
            lowerPath.startsWith("/series/") ||
            lowerPath.startsWith("/movie/") ||
            lowerPath.startsWith("/movies/") ||
            lowerPath.startsWith("/drama/") ||
            lowerPath.startsWith("/anime/") ||
            lowerPath.startsWith("/ott/") ||
            lowerPath.contains("/series/mks_") ||
            lowerPath.contains("/movie/mks_")
        val looksLikeMlbdId = id.startsWith("mlbd", ignoreCase = true) ||
            id.startsWith("mKs_", ignoreCase = true) ||
            (id.contains("/") && !id.all(Char::isDigit)) ||
            (!id.all(Char::isDigit) && id.contains("_") && !id.contains(" "))
        val source = when {
            rawSource.contains("movielink", ignoreCase = true) ||
                rawSource.equals("mlbd", ignoreCase = true) -> "movielinkbd"
            rawSource.contains("moviebox", ignoreCase = true) ||
                rawSource.equals("mbox", ignoreCase = true) -> "moviebox"
            rawSource.isNotBlank() && !rawSource.equals("all", ignoreCase = true) -> rawSource.lowercase()
            defaultSource.equals("movielinkbd", ignoreCase = true) -> "movielinkbd"
            defaultSource.equals("moviebox", ignoreCase = true) && !poster.contains("movielinkbd", ignoreCase = true) -> "moviebox"
            looksLikeMlbdPath ||
                poster.contains("movielinkbd", ignoreCase = true) ||
                looksLikeMlbdId -> "movielinkbd"
            else -> "moviebox"
        }
        val ratingRaw = obj.firstNonBlank("imdbRatingValue", "rating", "score", "imdb", "voteAverage")
        val rating = if (ratingRaw == "0" || ratingRaw == "0.0") "" else ratingRaw.take(5)

        val releaseDate = obj.firstNonBlank("releaseDate", "release_date", "airDate", "date")
        val year = obj.firstNonBlank("year", "releaseYear")
            .ifBlank { releaseDate.take(4).takeIf { it.all(Char::isDigit) && it.length == 4 }.orEmpty() }

        val languageBadge = obj.firstNonBlank("dubs", "language", "lang", "audio", "subtitles", "badge", "corner")
            .ifBlank {
                val bracket = Regex("\\[(Hindi|Bengali|Bangla|English|Dual Audio|Sub|Dub|Tamil|Telugu|Punjabi)]", RegexOption.IGNORE_CASE)
                    .find(title)?.groupValues?.getOrNull(1).orEmpty()
                bracket
            }
            .take(28)

        val qualityBadge = obj.firstNonBlank("quality", "resolution", "hd", "tag").take(16)
        val description = obj.firstNonBlank("description", "describe", "overview", "synopsis", "plot", "intro")
        val country = obj.firstNonBlank("countryName", "country", "region")
        val booked = obj.firstNonBlank("bookedCount", "bookings", "appointments", "appointmentCnt")
            .let { if (it == "0") "" else it }
        val explicitViews = obj.firstNonBlank("viewCount", "views", "playCount", "watchCount", "mediaViewCount")
            .toLongOrNull()?.takeIf { it > 0L }
            ?.let { "${YouTubeFeedClient.formatCompactCount(it)} views" }
            ?: obj.firstNonBlank("viewCountText", "shortViewCountText")
                .takeIf { it.contains("view", ignoreCase = true) }
            ?: ""
        val imdbVotes = obj.optLong("imdbRatingCount", 0L).takeIf { it > 0L }
        val viewCountText = explicitViews
            .ifBlank { imdbVotes?.let { "${YouTubeFeedClient.formatCompactCount(it)} IMDb votes" }.orEmpty() }
            .ifBlank {
                booked.toLongOrNull()?.takeIf { it > 0L }
                    ?.let { "${YouTubeFeedClient.formatCompactCount(it)} booked" }
                    .orEmpty()
            }

        val genres = mutableListOf<String>()
        val genresRaw = obj.opt("genres") ?: obj.opt("genre") ?: obj.opt("tags")
        when (genresRaw) {
            is JSONArray -> {
                for (i in 0 until genresRaw.length()) {
                    val item = genresRaw.opt(i)
                    val g = when (item) {
                        is String -> item.trim()
                        is JSONObject -> item.firstNonBlank("name", "title", "label")
                        else -> ""
                    }
                    if (g.isNotBlank()) genres.add(g)
                }
            }
            is String -> {
                genresRaw.split(",", "/", "|").map { it.trim() }.filter { it.isNotBlank() }.forEach { genres.add(it) }
            }
        }

        val rawType = obj.firstNonBlank("subjectType", "type", "mediaType", "category", "contentType")
        val hasAnimeGenre = genres.any { it.equals("anime", ignoreCase = true) }
        val hasDramaGenre = genres.any { it.equals("drama", ignoreCase = true) || it.contains("k-drama", ignoreCase = true) }
        val isAsianCountry = country.contains("korea", ignoreCase = true) ||
            country.contains("china", ignoreCase = true) ||
            country.contains("japan", ignoreCase = true) ||
            country.contains("thailand", ignoreCase = true)
        val type = when (rawType) {
            "1" -> if (hasAnimeGenre) MediaCategoryType.ANIME else MediaCategoryType.MOVIE
            "2" -> when {
                hasAnimeGenre -> MediaCategoryType.ANIME
                hasDramaGenre && isAsianCountry -> MediaCategoryType.DRAMA
                else -> MediaCategoryType.SERIES
            }
            "6", "7" -> MediaCategoryType.SHORT
            else -> {
                val pathHint = when {
                    lowerPath.contains("/anime/") -> "anime"
                    lowerPath.contains("/drama/") -> "drama"
                    lowerPath.contains("/series/") || lowerPath.contains("/tv/") || lowerPath.contains("/show/") -> "series"
                    else -> ""
                }
                when {
                    hasAnimeGenre -> MediaCategoryType.ANIME
                    else -> MediaCategoryType.fromRaw(
                        rawType.ifBlank { pathHint }.ifBlank { obj.firstNonBlank("genre", "genres") }
                    )
                }
            }
        }

        val rankVal = obj.optInt("rank", obj.optInt("ranking", -1)).takeIf { it > 0 }
        val updateObj = obj.optJSONObject("updateInfo")
        val maxSeasonHint = updateObj?.optInt("maxSe", 0)?.takeIf { it > 0 }
            ?: obj.optInt("maxSe", 0).takeIf { it > 0 }
            ?: obj.optInt("seNum", 0).coerceAtLeast(0)
        val maxEpisodeHint = updateObj?.optInt("maxEp", 0)?.coerceAtLeast(0)
            ?: obj.optInt("maxEp", 0).coerceAtLeast(0)
        val hasResource = when {
            obj.has("hasResource") -> obj.optBoolean("hasResource", true)
            obj.has("has_resource") -> obj.optBoolean("has_resource", true)
            else -> true
        }

        return MediaItem(
            id = id,
            title = title,
            posterUrl = poster,
            backdropUrl = backdrop,
            mediaType = type,
            source = source,
            year = year,
            rating = rating,
            languageBadge = languageBadge,
            qualityBadge = qualityBadge,
            genres = genres,
            country = country,
            releaseDate = releaseDate,
            bookedCount = booked,
            viewCountText = viewCountText,
            rank = rankVal,
            detailPath = detailPath,
            description = description,
            maxSeasonHint = maxSeasonHint,
            maxEpisodeHint = maxEpisodeHint,
            hasResource = hasResource
        )
    }

    fun parseMediaList(jsonString: String, safeMode: Boolean, defaultSource: String = "moviebox"): List<MediaItem> {
        val result = mutableListOf<MediaItem>()
        val seen = mutableSetOf<String>()

        fun collectFromArray(arr: JSONArray, sourceHint: String) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val nestedSubjects = obj.optJSONArray("subjects")
                if (nestedSubjects != null && nestedSubjects.length() > 0) {
                    collectFromArray(nestedSubjects, sourceHint)
                    continue
                }
                val nested = obj.optJSONObject("subject") ?: obj.optJSONObject("item") ?: obj
                val item = parseMediaItem(nested, sourceHint) ?: continue
                if (safeMode && (!isSafeText(item.title) || !isSafeText(item.detailPath) || !isSafeText(item.genres.joinToString(" ")))) {
                    continue
                }
                val key = "${item.source}:${item.id.lowercase()}:${item.title.lowercase()}"
                if (seen.add(key)) {
                    result.add(item)
                }
            }
        }

        fun walk(node: Any?, sourceHint: String, depth: Int) {
            if (node == null || depth > 5) return
            when (node) {
                is JSONArray -> collectFromArray(node, sourceHint)
                is JSONObject -> {
                    val listKeys = listOf("subjectList", "items", "movieItems", "subjects", "results", "list", "movies", "series", "data", "records", "catalog")
                    for (k in listKeys) {
                        val arr = node.optJSONArray(k)
                        if (arr != null && arr.length() > 0) {
                            collectFromArray(arr, sourceHint)
                        }
                    }
                    // Handle MovieBox platform/play-list monthList[].subjects[] structure
                    node.optJSONArray("monthList")?.let { months ->
                        for (m in 0 until months.length()) {
                            months.optJSONObject(m)?.optJSONArray("subjects")?.let { subjArr ->
                                collectFromArray(subjArr, sourceHint)
                            }
                        }
                    }
                    // Handle dual-site separated blocks (moviebox / movielinkbd / mlbd / sites)
                    listOf(
                        "moviebox" to "moviebox",
                        "mbox" to "moviebox",
                        "movielinkbd" to "movielinkbd",
                        "mlbd" to "movielinkbd",
                        "movieLinkBd" to "movielinkbd",
                        "sources" to sourceHint,
                        "sites" to sourceHint,
                        "data" to sourceHint
                    )
                        .forEach { (key, nextSource) ->
                            val child = node.opt(key)
                            if (child is JSONObject || child is JSONArray) {
                                walk(child, nextSource, depth + 1)
                            }
                        }
                }
            }
        }

        val root = runCatching { JSONObject(jsonString) }.getOrNull()
        if (root != null) {
            walk(root, defaultSource, 0)
        } else {
            runCatching { JSONArray(jsonString) }.getOrNull()?.let { collectFromArray(it, defaultSource) }
        }
        return result
    }

    fun parseHomeFeed(
        jsonString: String,
        safeMode: Boolean,
        defaultSource: String = "moviebox"
    ): HomeFeed {
        val banners = mutableListOf<MediaItem>()
        val sections = mutableListOf<HomeSection>()
        val sports = mutableListOf<SportsMatch>()
        val seenSectionTitles = mutableSetOf<String>()

        fun addSection(title: String, rawItems: JSONArray?, sourceHint: String, categoryPath: String = "") {
            if (rawItems == null || rawItems.length() == 0) return
            if (safeMode && (!isSafeText(title) || !isSafeText(categoryPath))) return

            val parsed = mutableListOf<MediaItem>()
            for (i in 0 until rawItems.length()) {
                val obj = rawItems.optJSONObject(i) ?: continue
                val target = obj.optJSONObject("subject") ?: obj
                val item = parseMediaItem(target, sourceHint) ?: continue
                if (safeMode && (!isSafeText(item.title) || !isSafeText(item.detailPath))) continue
                parsed.add(item)
            }
            if (parsed.isEmpty()) return

            val strippedTitle = title.trimStart { ch ->
                ch.isWhitespace() ||
                    ch == '\u200D' ||
                    ch == '\uFE0F' ||
                    ch.isSurrogate() ||
                    Character.getType(ch) == Character.OTHER_SYMBOL.toInt() ||
                    Character.getType(ch) == Character.MODIFIER_SYMBOL.toInt()
            }
            val cleanTitle = com.example.data.model.BrandSanitizer.cleanText(
                strippedTitle,
                "Featured"
            )
            val dedupKey = "${sourceHint.lowercase()}:${cleanTitle.lowercase()}"
            if (seenSectionTitles.add(dedupKey)) {
                val lower = cleanTitle.lowercase()
                sections.add(
                    HomeSection(
                        id = dedupKey,
                        title = cleanTitle,
                        items = parsed,
                        categoryPath = categoryPath,
                        isRanked = "trending now" in lower || "top " in lower || "rank" in lower,
                        isUpcoming = "coming" in lower || "upcoming" in lower
                    )
                )
            }
        }

        fun extractFromBlock(block: JSONObject, sourceHint: String) {
            // Banners
            val bannerCandidates = listOf("banners", "banner", "hero", "featured", "slider", "carousel")
            for (key in bannerCandidates) {
                val node = block.opt(key)
                val arr = when (node) {
                    is JSONArray -> node
                    is JSONObject -> node.optJSONArray("items") ?: node.optJSONArray("list")
                    else -> null
                }
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val target = obj.optJSONObject("subject") ?: obj
                        val item = parseMediaItem(target, sourceHint) ?: continue
                        val bannerImg = obj.extractImageUrl("image", "banner", "backdrop", "cover", "poster")
                            .ifBlank { item.backdropUrl }
                        val merged = item.copy(backdropUrl = bannerImg, posterUrl = item.posterUrl.ifBlank { bannerImg })
                        if (!safeMode || isSafeText(merged.title)) {
                            banners.add(merged)
                        }
                    }
                }
            }

            // Sections / operatingList / rows
            val sectionArrays = listOf("operatingList", "sections", "rows", "shelves", "categories", "blocks", "lists")
            for (key in sectionArrays) {
                val arr = block.optJSONArray(key) ?: continue
                for (i in 0 until arr.length()) {
                    val sec = arr.optJSONObject(i) ?: continue
                    val secType = sec.firstNonBlank("type").uppercase()
                    val secTitle = sec.firstNonBlank("title", "name", "heading", "label")
                    val catPath = sec.firstNonBlank("path", "category", "url", "moreUrl")

                    if (secType == "BANNER") {
                        val bObj = sec.optJSONObject("banner")
                        val bItems = bObj?.optJSONArray("items") ?: sec.optJSONArray("items")
                        if (bItems != null) {
                            for (j in 0 until bItems.length()) {
                                val bo = bItems.optJSONObject(j) ?: continue
                                val subj = bo.optJSONObject("subject") ?: bo
                                val rawBannerTitle = (bo.firstNonBlank("title", "name") + " " + subj.firstNonBlank("title", "name")).lowercase()
                                val isPromoBanner = rawBannerTitle.contains("join moviebox") ||
                                    rawBannerTitle.contains("আপনার টিভিতে ইনস্টল") ||
                                    rawBannerTitle.contains("install on tv") ||
                                    rawBannerTitle.contains("get the vip") ||
                                    (subj.firstNonBlank("subjectId", "id").isBlank() &&
                                        (rawBannerTitle.contains("communit") || rawBannerTitle.contains("install") || rawBannerTitle.contains("ইনস্টল")))
                                if (isPromoBanner) continue
                                val item = parseMediaItem(subj, sourceHint) ?: continue
                                val img = bo.extractImageUrl("image", "cover", "banner").ifBlank { item.backdropUrl }
                                if (!safeMode || isSafeText(item.title)) {
                                    banners.add(item.copy(backdropUrl = img, posterUrl = item.posterUrl.ifBlank { img }))
                                }
                            }
                        }
                        continue
                    }

                    if (secType == "SPORT_LIVE" || secType == "LIVE") {
                        val liveArr = sec.optJSONArray("liveList") ?: sec.optJSONArray("matches") ?: sec.optJSONArray("items")
                        if (liveArr != null) {
                            sports.addAll(parseSportsArray(liveArr))
                        }
                        continue
                    }

                    if (secType == "FILTER") continue

                    val lowerTitle = secTitle.lowercase()
                    val isNonCinemaRow = lowerTitle.contains("join us") ||
                        lowerTitle.contains("get the vip") ||
                        lowerTitle.contains("hot tv channel") ||
                        lowerTitle.contains("indian stars") ||
                        lowerTitle.contains("install on tv") ||
                        lowerTitle.contains("viral shorts")
                    if (isNonCinemaRow) continue

                    val itemsArr = sec.optJSONArray("subjects")
                        ?: sec.optJSONArray("items")
                        ?: sec.optJSONArray("list")
                        ?: sec.optJSONArray("movies")
                        ?: sec.optJSONArray("data")
                        ?: sec.optJSONObject("customData")?.optJSONArray("items")
                    addSection(secTitle, itemsArr, sourceHint, catPath)
                }
            }

            // Direct named arrays on the block
            val directRows = listOf(
                "trending" to "Trending Now",
                "trendingMovies" to "Trending Movies",
                "trendingSeries" to "Trending Series",
                "popular" to "Popular Picks",
                "latest" to "Latest Releases",
                "recent" to "Recently Added",
                "anime" to "Top Anime",
                "dramas" to "Asian Dramas",
                "movies" to "Featured Movies",
                "series" to "TV Series",
                "items" to "Featured Picks"
            )
            for ((k, fallbackTitle) in directRows) {
                val arr = block.optJSONArray(k)
                if (arr != null && arr.length() > 0) {
                    addSection(fallbackTitle, arr, sourceHint)
                }
            }
        }

        val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: return HomeFeed()
        val dataNode = root.optJSONObject("data") ?: root

        val hasDualBlocks = dataNode.has("moviebox") || dataNode.has("movielinkbd") ||
            dataNode.has("mlbd") || root.has("moviebox") || root.has("movielinkbd") || root.has("mlbd")

        val normalizedDefault = if (defaultSource.equals("movielinkbd", ignoreCase = true)) {
            "movielinkbd"
        } else {
            "moviebox"
        }
        if (!hasDualBlocks) {
            extractFromBlock(dataNode, normalizedDefault)
        } else {
            // Still collect any top-level banners/sections/sports present alongside dual blocks
            extractFromBlock(dataNode, normalizedDefault)
        }

        listOf(
            "moviebox" to "moviebox",
            "mbox" to "moviebox",
            "movielinkbd" to "movielinkbd",
            "mlbd" to "movielinkbd",
            "movieLinkBd" to "movielinkbd"
        ).forEach { (key, src) ->
            val sub = dataNode.opt(key) ?: root.opt(key)
            when (sub) {
                is JSONObject -> extractFromBlock(sub, src)
                is JSONArray -> addSection(
                    title = if (src == "movielinkbd") "Latest Releases" else "Featured Picks",
                    rawItems = sub,
                    sourceHint = src
                )
            }
        }

        // If banners empty, promote top 5 backdrop/poster items from first section
        val finalBanners = if (banners.isNotEmpty()) {
            banners.distinctBy { "${it.source.lowercase()}:${it.id.ifBlank { it.title.lowercase() }}" }.take(10)
        } else {
            sections.firstOrNull()?.items?.take(6).orEmpty()
        }

        return HomeFeed(
            banners = finalBanners,
            sections = sections,
            sportsMatches = sports.distinctBy { it.id }
        )
    }

    fun parseSportsMatches(jsonString: String): List<SportsMatch> {
        val root = unwrapRoot(jsonString) ?: return emptyList()
        return when (root) {
            is JSONArray -> parseSportsArray(root)
            is JSONObject -> {
                val out = mutableListOf<SportsMatch>()
                root.optJSONArray("events")?.let { out.addAll(parseJaforEventsArray(it)) }
                root.optJSONArray("channels")?.let { chArr ->
                    // Top-level JAFOR category list uses channels_url; category endpoint items have link/channels_data
                    val first = chArr.optJSONObject(0)
                    if (first != null && (first.has("link") || first.has("channels_data"))) {
                        out.addAll(parseJaforSportsChannelsArray(chArr))
                    }
                }
                if (out.isNotEmpty()) return out.distinctBy { it.id }

                val arr = root.optJSONArray("matches")
                    ?: root.optJSONArray("liveList")
                    ?: root.optJSONArray("matchList")
                    ?: root.optJSONArray("items")
                    ?: root.optJSONArray("list")
                    ?: root.optJSONArray("data")
                if (arr != null) parseSportsArray(arr) else emptyList()
            }
            else -> emptyList()
        }
    }

    fun parseSportsLeagues(jsonString: String): List<String> {
        val out = mutableListOf<String>()
        val root = unwrapRoot(jsonString) ?: return emptyList()

        fun collect(arr: JSONArray) {
            for (i in 0 until arr.length()) {
                val elem = arr.opt(i)
                val name = when (elem) {
                    is String -> elem.trim()
                    is JSONObject -> elem.firstNonBlank("name", "leagueName", "title", "league", "label")
                    else -> ""
                }
                if (name.isNotBlank()) out.add(name)
            }
        }

        when (root) {
            is JSONArray -> collect(root)
            is JSONObject -> {
                listOf("leagues", "items", "list", "competitions", "tournaments", "data").forEach { k ->
                    root.optJSONArray(k)?.let { collect(it) }
                }
            }
        }
        return out.distinct()
    }

    private fun looksLikePlayableMediaUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        // Exclude obvious HTML match detail pages unless they are worker stream proxies
        if (lower.endsWith(".html") || lower.endsWith(".htm") || lower.contains("/match-detail") || lower.contains("/detail?")) {
            return false
        }
        return lower.contains(".m3u8") ||
            lower.contains(".mp4") ||
            lower.contains(".mpd") ||
            lower.contains(".flv") ||
            lower.contains(".ts") ||
            lower.contains("/hls/") ||
            lower.contains("/live/") ||
            lower.contains("stream") ||
            lower.contains("manifest") ||
            lower.contains("play") ||
            lower.contains("cdn")
    }

    private fun detectSportsStreamFormat(url: String, explicitFormat: String = ""): String {
        if (explicitFormat.isNotBlank()) return explicitFormat.uppercase()
        val lower = url.lowercase()
        return when {
            lower.contains(".m3u8") || lower.contains("/hls/") || lower.contains("hls") || lower.contains("live") -> "HLS"
            lower.contains(".mpd") -> "DASH"
            lower.contains(".mp4") -> "MP4"
            else -> "LIVE"
        }
    }

    private fun extractHeadersMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val headers = LinkedHashMap<String, String>()
        val ref = obj.firstNonBlank("referer", "Referer")
        if (ref.startsWith("http", ignoreCase = true)) headers["Referer"] = ref
        obj.optJSONObject("headers")?.let { hObj ->
            val ks = hObj.keys()
            while (ks.hasNext()) {
                val hk = ks.next()
                val hv = hObj.optString(hk).trim()
                if (hv.isNotBlank()) headers[hk] = hv
            }
        }
        return headers
    }

    private fun parseJaforChannelsData(arr: JSONArray?, fallbackLabelPrefix: String = "Live Feed"): List<StreamOption> {
        if (arr == null) return emptyList()
        val streams = mutableListOf<StreamOption>()
        val seenUrls = mutableSetOf<String>()
        for (j in 0 until arr.length()) {
            val chObj = arr.optJSONObject(j) ?: continue
            val link = chObj.firstNonBlank("link", "url", "m3u8", "hls", "streamUrl", "playUrl").trim()
            if (!link.startsWith("http://", ignoreCase = true) && !link.startsWith("https://", ignoreCase = true)) continue
            val lower = link.lowercase()
            if (lower.endsWith(".html") || lower.endsWith(".htm")) continue
            if (!seenUrls.add(link)) continue

            val label = chObj.firstNonBlank("title", "name", "label").ifBlank { "$fallbackLabelPrefix ${streams.size + 1}" }
            val headers = extractHeadersMap(chObj)
            streams.add(
                StreamOption(
                    id = "jafor_ch_${streams.size}",
                    label = label,
                    quality = "HD",
                    url = link,
                    format = detectSportsStreamFormat(link),
                    headers = headers
                )
            )
        }
        return streams
    }

    private fun parseJaforEventsArray(arr: JSONArray): List<SportsMatch> {
        val out = mutableListOf<SportsMatch>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val info = obj.optJSONObject("eventInfo")
            val rawStatus = info?.firstNonBlank("Status", "status")
                ?: obj.firstNonBlank("statusText", "status")
            val channels = parseJaforChannelsData(obj.optJSONArray("channels_data"), "Live Feed")
            if (rawStatus.equals("Finish", ignoreCase = true) && channels.isEmpty()) continue

            val isLive = rawStatus.equals("Live", ignoreCase = true) ||
                rawStatus.contains("live", ignoreCase = true) ||
                channels.isNotEmpty()
            val rawCat = obj.firstNonBlank("cat", "category").trim()
            val formattedCat = rawCat.lowercase().replaceFirstChar { it.titlecase() }
            val eventName = info?.firstNonBlank("eventName").orEmpty().ifBlank { obj.firstNonBlank("title") }
            val league = listOf(formattedCat, eventName)
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
                .joinToString(" • ")
                .ifBlank { "Live Sports" }

            val title = obj.firstNonBlank("title")
            val teamA = info?.firstNonBlank("teamA").orEmpty().ifBlank {
                title.substringBefore(" vs ", title).trim()
            }
            val teamB = info?.firstNonBlank("teamB").orEmpty().ifBlank {
                if (title.contains(" vs ", ignoreCase = true)) title.substringAfter(" vs ").trim() else eventName
            }
            val fallbackImg = obj.extractImageUrl("image")
            val logoA = info?.extractImageUrl("teamAFlag").orEmpty().ifBlank { fallbackImg }
            val logoB = info?.extractImageUrl("teamBFlag").orEmpty().ifBlank { fallbackImg }

            out.add(
                SportsMatch(
                    id = "jafor_ev_${obj.firstNonBlank("id").ifBlank { i.toString() }}",
                    league = league,
                    homeTeam = teamA.ifBlank { "Live Event" },
                    awayTeam = teamB.ifBlank { formattedCat.ifBlank { "Sports" } },
                    homeLogo = logoA,
                    awayLogo = logoB,
                    scoreText = if (isLive) "LIVE" else "VS",
                    statusText = rawStatus.ifBlank { if (isLive) "LIVE" else "Upcoming" },
                    startTime = info?.firstNonBlank("startTime").orEmpty(),
                    isLive = isLive,
                    streamUrl = channels.firstOrNull()?.url.orEmpty(),
                    streamOptions = channels
                )
            )
        }
        return out
    }

    private fun parseJaforSportsChannelsArray(arr: JSONArray): List<SportsMatch> {
        val out = mutableListOf<SportsMatch>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.firstNonBlank("name", "title").trim()
            if (name.isBlank()) continue
            val streams = buildList {
                addAll(parseJaforChannelsData(obj.optJSONArray("channels_data"), name))
                val direct = obj.firstNonBlank("link", "url").trim()
                if (direct.startsWith("http", ignoreCase = true) && none { it.url == direct }) {
                    add(
                        StreamOption(
                            id = "jafor_direct_${i}",
                            label = name,
                            quality = "HD",
                            url = direct,
                            format = detectSportsStreamFormat(direct),
                            headers = extractHeadersMap(obj)
                        )
                    )
                }
            }.distinctBy { it.url }
            if (streams.isEmpty()) continue

            val group = obj.firstNonBlank("group", "category").ifBlank { "Live Sports" }
            val cleanTitle = name.substringBefore("---").trim()
            val hasVs = cleanTitle.contains(" vs ", ignoreCase = true)
            val teamA = if (hasVs) cleanTitle.substringBefore(" vs ").trim() else cleanTitle
            val teamB = if (hasVs) cleanTitle.substringAfter(" vs ").trim() else group
            val logo = obj.extractImageUrl("logo", "image")

            out.add(
                SportsMatch(
                    id = "jafor_tv_${obj.firstNonBlank("id").ifBlank { i.toString() }}",
                    league = "Sports TV • $group",
                    homeTeam = teamA,
                    awayTeam = teamB,
                    homeLogo = logo,
                    awayLogo = logo,
                    scoreText = "TV",
                    statusText = "LIVE TV",
                    startTime = "",
                    isLive = true,
                    streamUrl = streams.first().url,
                    streamOptions = streams
                )
            )
        }
        return out
    }

    private fun parseSportsArray(arr: JSONArray): List<SportsMatch> {
        val out = mutableListOf<SportsMatch>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val team1Obj = obj.optJSONObject("team1") ?: obj.optJSONObject("homeTeam") ?: obj.optJSONObject("home")
            val team2Obj = obj.optJSONObject("team2") ?: obj.optJSONObject("awayTeam") ?: obj.optJSONObject("away")

            val homeName = team1Obj?.firstNonBlank("name", "title", "shortName")
                ?: obj.firstNonBlank("homeTeamName", "team1Name", "home", "title")
            val awayName = team2Obj?.firstNonBlank("name", "title", "shortName")
                ?: obj.firstNonBlank("awayTeamName", "team2Name", "away")

            if (homeName.isBlank() && awayName.isBlank()) continue

            val score1 = team1Obj?.firstNonBlank("score") ?: obj.firstNonBlank("homeScore", "score1")
            val score2 = team2Obj?.firstNonBlank("score") ?: obj.firstNonBlank("awayScore", "score2")
            val scoreText = obj.firstNonBlank("score").ifBlank {
                if (score1.isNotBlank() || score2.isNotBlank()) "${score1.ifBlank { "0" }} - ${score2.ifBlank { "0" }}" else "VS"
            }

            val status = obj.firstNonBlank("statusText", "status", "matchStatus", "state")
            val isLive = obj.optBoolean("isLive", false) ||
                status.contains("live", ignoreCase = true) ||
                status.contains("playing", ignoreCase = true) ||
                status.equals("1", ignoreCase = true)

            val matchStreams = mutableListOf<StreamOption>()
            val seenStreamUrls = mutableSetOf<String>()

            fun addMatchStream(rawUrl: String, label: String, explicitFmt: String = "", headers: Map<String, String> = emptyMap()) {
                val trimmed = rawUrl.trim()
                if (!looksLikePlayableMediaUrl(trimmed) || !seenStreamUrls.add(trimmed)) return
                val fmt = detectSportsStreamFormat(trimmed, explicitFmt)
                matchStreams.add(
                    StreamOption(
                        id = "sport_stream_${matchStreams.size}",
                        label = label.ifBlank { "Live Feed ${matchStreams.size + 1}" },
                        quality = "HD",
                        url = trimmed,
                        format = fmt,
                        headers = headers
                    )
                )
            }

            // Collect multi-channel / multi-source sports stream arrays if present
            listOf("streams", "channels", "liveUrls", "playUrls", "sources", "links", "signalList").forEach { key ->
                val sArr = obj.optJSONArray(key) ?: return@forEach
                for (j in 0 until sArr.length()) {
                    val elem = sArr.opt(j)
                    when (elem) {
                        is String -> addMatchStream(elem, "Channel ${j + 1}")
                        is JSONObject -> {
                            val chName = elem.firstNonBlank("name", "title", "label", "channel", "quality")
                                .ifBlank { "Channel ${j + 1}" }
                            val chHeaders = LinkedHashMap<String, String>()
                            val ref = elem.firstNonBlank("referer", "Referer")
                            if (ref.startsWith("http")) chHeaders["Referer"] = ref
                            elem.optJSONObject("headers")?.let { hObj ->
                                val ks = hObj.keys()
                                while (ks.hasNext()) {
                                    val hk = ks.next()
                                    val hv = hObj.optString(hk)
                                    if (hv.isNotBlank()) chHeaders[hk] = hv
                                }
                            }
                            val fmt = elem.firstNonBlank("format", "type")
                            val proxy = elem.firstNonBlank("proxyUrl", "workerUrl")
                            if (proxy.isNotBlank()) addMatchStream(proxy, "$chName • Proxy", fmt, chHeaders)
                            val direct = elem.firstNonBlank("m3u8", "hlsUrl", "hls", "streamUrl", "playUrl", "url", "flvUrl", "src")
                            if (direct.isNotBlank()) addMatchStream(direct, chName, fmt, chHeaders)
                        }
                    }
                }
            }

            // Collect direct scalar stream fields
            val directHeaders = LinkedHashMap<String, String>()
            val objRef = obj.firstNonBlank("referer", "Referer")
            if (objRef.startsWith("http")) directHeaders["Referer"] = objRef
            listOf("proxyUrl", "m3u8", "hlsUrl", "streamUrl", "playUrl", "liveUrl", "flvUrl", "url").forEach { key ->
                val candidate = obj.firstNonBlank(key)
                if (candidate.isNotBlank()) {
                    val lbl = if (key == "proxyUrl") "Live Proxy • HD" else "Live Stream • HD"
                    addMatchStream(candidate, lbl, headers = directHeaders)
                }
            }

            val detailUrl = obj.firstNonBlank("detailUrl", "webUrl", "matchUrl", "url")
                .takeIf { it.startsWith("http") }
                .orEmpty()

            out.add(
                SportsMatch(
                    id = obj.firstNonBlank("id", "matchId").ifBlank { "${homeName}_${awayName}_$i" },
                    league = obj.firstNonBlank("league", "leagueName", "tournament", "competition").ifBlank { "Live Sports" },
                    homeTeam = homeName.ifBlank { "Home" },
                    awayTeam = awayName.ifBlank { "Away" },
                    homeLogo = team1Obj?.extractImageUrl("logo", "avatar", "icon", "image")
                        ?.ifBlank { obj.extractImageUrl("homeLogo", "team1Logo") }.orEmpty(),
                    awayLogo = team2Obj?.extractImageUrl("logo", "avatar", "icon", "image")
                        ?.ifBlank { obj.extractImageUrl("awayLogo", "team2Logo") }.orEmpty(),
                    scoreText = scoreText,
                    statusText = status.ifBlank { if (isLive) "LIVE" else "Upcoming" },
                    startTime = obj.firstNonBlank("startTime", "time", "kickoff", "date"),
                    isLive = isLive,
                    streamUrl = matchStreams.firstOrNull()?.url.orEmpty(),
                    streamOptions = matchStreams,
                    detailUrl = detailUrl
                )
            )
        }
        return out
    }

    fun parseReels(jsonString: String, safeMode: Boolean, workerBaseUrl: String = ""): List<ReelItem> {
        val list = mutableListOf<ReelItem>()
        val root = unwrapRoot(jsonString) ?: return emptyList()

        fun resolveVideoUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
            if (trimmed.startsWith("/") && workerBaseUrl.startsWith("http")) {
                return workerBaseUrl.trimEnd('/') + trimmed
            }
            return ""
        }

        fun parseArr(arr: JSONArray, categoryHint: String = "Trailer Reel") {
            for (i in 0 until arr.length()) {
                val rawObj = arr.optJSONObject(i) ?: continue
                val obj = rawObj.optJSONObject("subject") ?: rawObj
                val title = obj.firstNonBlank("title", "name", "subjectTitle").ifBlank { "CineNova Reel" }
                val rawVideoUrl = obj.firstNonBlank(
                    "proxyUrl", "videoUrl", "playUrl", "streamUrl", "mp4", "url", "video", "trailerUrl", "mediaUrl"
                ).ifBlank {
                    obj.optJSONObject("video")?.firstNonBlank("url", "playUrl", "mp4")
                        ?: obj.optJSONObject("trailer")?.optJSONObject("videoAddress")?.firstNonBlank("url", "playUrl", "mp4")
                        ?: ""
                }
                val videoUrl = resolveVideoUrl(rawVideoUrl)
                if (videoUrl.isBlank()) continue
                if (safeMode && !isSafeText(title)) continue

                list.add(
                    ReelItem(
                        id = obj.firstNonBlank("id", "reelId", "subjectId").ifBlank { "reel_${list.size}" },
                        title = title,
                        description = obj.firstNonBlank("description", "overview", "caption", "subtitle"),
                        videoUrl = videoUrl,
                        posterUrl = obj.extractImageUrl("poster", "cover", "thumbnail", "image", "verticalCover"),
                        subjectId = obj.firstNonBlank("subjectId", "movieId", "id"),
                        source = obj.firstNonBlank("source").ifBlank { "moviebox" },
                        category = obj.firstNonBlank("type", "category", "tag").ifBlank { categoryHint },
                        durationText = obj.firstNonBlank("duration", "durationText"),
                        likesText = obj.firstNonBlank("likes", "likeCount", "views")
                    )
                )
            }
        }

        when (root) {
            is JSONArray -> parseArr(root)
            is JSONObject -> {
                val keys = listOf(
                    "items" to "Trailer Reel",
                    "reels" to "Trailer Reel",
                    "trailers" to "Trailer Reel",
                    "shorts" to "ShortTV Drama",
                    "shorttv" to "ShortTV Drama",
                    "shortTv" to "ShortTV Drama",
                    "dramas" to "ShortTV Drama",
                    "list" to "Trailer Reel",
                    "results" to "Trailer Reel",
                    "data" to "Trailer Reel"
                )
                for ((k, hint) in keys) {
                    val node = root.opt(k)
                    when (node) {
                        is JSONArray -> parseArr(node, hint)
                        is JSONObject -> {
                            listOf("items", "reels", "list", "trailers", "shorts").forEach { subKey ->
                                node.optJSONArray(subKey)?.let { parseArr(it, hint) }
                            }
                        }
                    }
                }
            }
        }
        return list.distinctBy { it.videoUrl }
    }

    /**
     * Extracts playable MP4 trailer/short reels directly from MovieBox subject lists
     * (trending / upcoming / home) when the edge worker is unavailable.
     */
    fun parseDirectReels(jsonString: String, safeMode: Boolean): List<ReelItem> {
        val list = mutableListOf<ReelItem>()
        val seenUrls = mutableSetOf<String>()
        val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: return emptyList()
        val data = root.optJSONObject("data") ?: root

        fun collectFromArray(arr: JSONArray) {
            for (i in 0 until arr.length()) {
                val raw = arr.optJSONObject(i) ?: continue
                val obj = raw.optJSONObject("subject") ?: raw
                val title = obj.firstNonBlank("title", "name", "subjectTitle")
                if (title.isBlank()) continue
                if (safeMode && !isSafeText(title)) continue

                val trailerObj = obj.optJSONObject("trailer")
                val videoAddr = trailerObj?.optJSONObject("videoAddress")
                val videoUrl = videoAddr?.firstNonBlank("url", "playUrl", "mp4")
                    ?.ifBlank { trailerObj.firstNonBlank("url", "videoUrl", "playUrl") }
                    .orEmpty()
                if (!videoUrl.startsWith("http") || !seenUrls.add(videoUrl)) continue

                val poster = obj.extractImageUrl("cover", "poster", "posterUrl", "verticalCover", "thumbnail", "image")
                val subjectId = obj.firstNonBlank("subjectId", "id")
                val durationSec = videoAddr?.optInt("duration", 0) ?: 0
                val durationText = if (durationSec > 0) "${durationSec / 60}:${(durationSec % 60).toString().padStart(2, '0')}" else ""
                val genre = obj.firstNonBlank("genre").split(",").firstOrNull()?.trim().orEmpty()

                list.add(
                    ReelItem(
                        id = subjectId.ifBlank { "mb_reel_$i" },
                        title = title,
                        description = obj.firstNonBlank("description", "overview", "intro"),
                        videoUrl = videoUrl,
                        posterUrl = poster,
                        subjectId = subjectId,
                        source = "moviebox",
                        category = genre.ifBlank { "Trailer Reel" },
                        durationText = durationText
                    )
                )
            }
        }

        listOf("subjectList", "items", "subjects", "list", "results").forEach { key ->
            data.optJSONArray(key)?.let { collectFromArray(it) }
        }
        return list
    }

    fun parseCategories(jsonString: String, safeMode: Boolean): List<CategoryChip> {
        val out = mutableListOf<CategoryChip>()
        val root = unwrapRoot(jsonString) ?: return emptyList()

        fun addChip(obj: JSONObject, group: String) {
            val name = obj.firstNonBlank("name", "title", "label")
            val path = obj.firstNonBlank("path", "slug", "category", "url", "id").ifBlank { name }
            if (name.isBlank()) return
            if (safeMode && (!isSafeText(name) || !isSafeText(path))) return
            out.add(
                CategoryChip(
                    id = "${group}_$path",
                    name = name,
                    path = path,
                    group = group,
                    imageUrl = obj.extractImageUrl("image", "icon", "logo", "cover")
                )
            )
        }

        when (root) {
            is JSONArray -> {
                for (i in 0 until root.length()) {
                    root.optJSONObject(i)?.let { addChip(it, "Categories") }
                }
            }
            is JSONObject -> {
                val groups = listOf(
                    "otts" to "OTT Platforms",
                    "ott" to "OTT Platforms",
                    "platforms" to "OTT Platforms",
                    "collections" to "Collections",
                    "genres" to "Genres",
                    "languages" to "Languages",
                    "special" to "Featured",
                    "wwe" to "WWE",
                    "adult" to "18+",
                    "categories" to "Categories",
                    "items" to "Categories"
                )
                for ((key, groupLabel) in groups) {
                    val arr = root.optJSONArray(key) ?: continue
                    for (i in 0 until arr.length()) {
                        val elem = arr.opt(i)
                        when (elem) {
                            is JSONObject -> addChip(elem, groupLabel)
                            is String -> {
                                if (!safeMode || isSafeText(elem)) {
                                    out.add(CategoryChip("${groupLabel}_$elem", elem, elem, groupLabel))
                                }
                            }
                        }
                    }
                }
            }
        }
        return out.distinctBy { "${it.group}:${it.path.lowercase()}" }
    }

    fun parseSuggestions(jsonString: String, safeMode: Boolean): List<String> {
        val out = mutableListOf<String>()
        val root = unwrapRoot(jsonString) ?: return emptyList()

        fun extract(arr: JSONArray) {
            for (i in 0 until arr.length()) {
                val elem = arr.opt(i)
                val text = when (elem) {
                    is String -> elem.trim()
                    is JSONObject -> {
                        elem.firstNonBlank("title", "keyword", "word", "name", "query", "text")
                            .ifBlank {
                                elem.optJSONObject("subject")
                                    ?.firstNonBlank("title", "name")
                                    .orEmpty()
                            }
                    }
                    else -> ""
                }
                if (text.isNotBlank() && (!safeMode || isSafeText(text))) {
                    out.add(text)
                }
            }
        }

        when (root) {
            is JSONArray -> extract(root)
            is JSONObject -> {
                listOf(
                    "everyoneSearch", "suggestions", "suggestList", "suggest", "wordList",
                    "words", "titles", "items", "list", "keywords", "hotSearch", "results",
                    "data", "moviebox", "movielinkbd"
                ).forEach { k ->
                    val node = root.opt(k)
                    when (node) {
                        is JSONArray -> extract(node)
                        is JSONObject -> {
                            listOf("items", "list", "wordList", "words", "suggestions", "suggestList").forEach { subKey ->
                                node.optJSONArray(subKey)?.let { extract(it) }
                            }
                        }
                    }
                }
            }
        }
        return out.distinctBy { it.lowercase() }.take(15)
    }

    fun parseFilterOptions(jsonString: String, safeMode: Boolean): FilterOptions {
        val defaults = FilterOptions()
        val root = unwrapRoot(jsonString) as? JSONObject ?: return defaults

        fun stringList(vararg keys: String): List<String> {
            for (k in keys) {
                val arr = root.optJSONArray(k) ?: continue
                val items = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val elem = arr.opt(i)
                    val s = when (elem) {
                        is String -> elem.trim()
                        is JSONObject -> elem.firstNonBlank("name", "label", "title", "value")
                        else -> ""
                    }
                    if (s.isNotBlank() && (!safeMode || isSafeText(s))) items.add(s)
                }
                if (items.isNotEmpty()) return items.distinct()
            }
            return emptyList()
        }

        val genres = stringList("genres", "genre").ifEmpty { defaults.genres }
        val years = stringList("years", "year").ifEmpty { defaults.years }
        return defaults.copy(genres = genres, years = years)
    }

    fun parseMediaDetail(jsonString: String, fallbackItem: MediaItem): MediaDetail {
        val rootObj = runCatching { JSONObject(jsonString) }.getOrNull()
            ?: return MediaDetail(item = fallbackItem)
        val data = rootObj.optJSONObject("data") ?: rootObj
        val subject = data.optJSONObject("subject")
            ?: data.optJSONObject("movie")
            ?: data.optJSONObject("details")
            ?: data

        val parsedItem = parseMediaItem(subject, fallbackItem.source)?.let { p ->
            val resolvedSource = if (fallbackItem.source.equals("movielinkbd", ignoreCase = true)) {
                "movielinkbd"
            } else {
                p.source.ifBlank { fallbackItem.source }
            }
            val resolvedDetailPath = p.detailPath.ifBlank { fallbackItem.detailPath }
            val resolvedType = if (
                p.mediaType == MediaCategoryType.MOVIE &&
                fallbackItem.mediaType != MediaCategoryType.MOVIE &&
                subject.firstNonBlank("subjectType", "type", "mediaType").isBlank()
            ) {
                fallbackItem.mediaType
            } else {
                p.mediaType
            }
            p.copy(
                id = p.id.ifBlank { fallbackItem.id },
                title = p.title.ifBlank { fallbackItem.title },
                posterUrl = p.posterUrl.ifBlank { fallbackItem.posterUrl },
                backdropUrl = p.backdropUrl.ifBlank { fallbackItem.backdropUrl.ifBlank { p.posterUrl } },
                mediaType = resolvedType,
                source = resolvedSource,
                detailPath = resolvedDetailPath,
                rating = p.rating.ifBlank { fallbackItem.rating },
                year = p.year.ifBlank { fallbackItem.year },
                languageBadge = p.languageBadge.ifBlank { fallbackItem.languageBadge }
            )
        } ?: fallbackItem

        val synopsis = subject.firstNonBlank("description", "overview", "synopsis", "plot", "intro")
            .ifBlank { data.firstNonBlank("description", "overview", "synopsis") }
            .ifBlank { fallbackItem.description }

        val rawDuration = subject.firstNonBlank("duration")
        val durationSeconds = subject.optInt("durationSeconds", 0).takeIf { it > 0 }
            ?: subject.optInt("duration", 0)
        val durationText = subject.firstNonBlank("durationText", "runtime").ifBlank {
            when {
                rawDuration.isNotBlank() && !rawDuration.all(Char::isDigit) -> rawDuration
                durationSeconds > 60 -> "${durationSeconds / 60} min"
                else -> ""
            }
        }

        // Parse seasons & episodes
        val seasons = mutableListOf<SeasonInfo>()
        val resourceObj = data.optJSONObject("resource") ?: subject.optJSONObject("resource")
        val seasonsArr = resourceObj?.optJSONArray("seasons")
            ?: resourceObj?.optJSONArray("seasonList")
            ?: data.optJSONArray("seasons")
            ?: data.optJSONArray("seasonList")
            ?: subject.optJSONArray("seasons")
            ?: subject.optJSONArray("seasonList")
            ?: data.optJSONArray("episodesBySeason")

        if (seasonsArr != null) {
            val mergedSeasons = linkedMapOf<Int, MutableList<EpisodeInfo>>()
            val seasonTitles = linkedMapOf<Int, String>()
            for (i in 0 until seasonsArr.length()) {
                val sObj = seasonsArr.optJSONObject(i) ?: continue
                val rawSe = sObj.optInt("se", sObj.optInt("season", sObj.optInt("seasonNumber", i + 1)))
                val maxEp = maxOf(
                    sObj.optInt("maxEp", 0),
                    sObj.optInt("episodeCount", 0),
                    sObj.optInt("totalEpisodes", 0),
                    sObj.optInt("epCount", 0),
                    sObj.optInt("epNum", 0)
                )
                val allEpStr = sObj.firstNonBlank("allEp", "epList", "episodeList")
                val epArr = sObj.optJSONArray("episodes") ?: sObj.optJSONArray("list")

                // Upstream returns a single placeholder season with se=0 & maxEp=0 & no episodes for movies; skip it so movies stay movies.
                if (rawSe == 0 && maxEp <= 0 && allEpStr.isBlank() && (epArr == null || epArr.length() == 0)) continue
                val seNum = if (rawSe == 0 && seasonsArr.length() > 1) 0 else rawSe.coerceAtLeast(1)
                val episodes = mutableListOf<EpisodeInfo>()

                if (epArr != null && epArr.length() > 0) {
                    for (j in 0 until epArr.length()) {
                        val eObj = epArr.optJSONObject(j)
                        if (eObj != null) {
                            val epNum = eObj.optInt("ep", eObj.optInt("episode", eObj.optInt("number", j + 1)))
                            episodes.add(
                                EpisodeInfo(
                                    season = seNum,
                                    episode = epNum,
                                    title = eObj.firstNonBlank("title", "name").ifBlank { "Episode $epNum" },
                                    thumbnailUrl = eObj.extractImageUrl("thumbnail", "still", "image", "cover"),
                                    durationText = eObj.firstNonBlank("duration", "runtime")
                                )
                            )
                        } else {
                            val epNum = epArr.optInt(j, j + 1)
                            episodes.add(EpisodeInfo(seNum, epNum, "Episode $epNum"))
                        }
                    }
                } else if (allEpStr.isNotBlank()) {
                    val parsedEpNums = LinkedHashSet<Int>()
                    allEpStr.split(',', ';', ' ').forEach { token ->
                        val t = token.trim()
                        if (t.contains('-')) {
                            val parts = t.split('-')
                            val start = parts.getOrNull(0)?.trim()?.toIntOrNull()
                            val end = parts.getOrNull(1)?.trim()?.toIntOrNull()
                            if (start != null && end != null && end >= start) {
                                for (n in start..end.coerceAtMost(start + 1500)) {
                                    if (n > 0) parsedEpNums.add(n)
                                }
                            }
                        } else {
                            t.toIntOrNull()?.takeIf { it > 0 }?.let { parsedEpNums.add(it) }
                        }
                    }
                    if (parsedEpNums.isNotEmpty()) {
                        parsedEpNums.sorted().take(1500).forEach { epNum ->
                            episodes.add(EpisodeInfo(seNum, epNum, "Episode $epNum"))
                        }
                    } else if (maxEp > 0) {
                        for (epNum in 1..maxEp.coerceAtMost(1500)) {
                            episodes.add(EpisodeInfo(seNum, epNum, "Episode $epNum"))
                        }
                    }
                } else if (maxEp > 0) {
                    for (epNum in 1..maxEp.coerceAtMost(1500)) {
                        episodes.add(EpisodeInfo(seNum, epNum, "Episode $epNum"))
                    }
                } else if (rawSe > 0) {
                    // Season exists in upstream metadata even if episode count isn't populated yet
                    episodes.add(EpisodeInfo(seNum, 1, "Episode 1"))
                }

                if (episodes.isNotEmpty()) {
                    val bucket = mergedSeasons.getOrPut(seNum) { mutableListOf() }
                    bucket.addAll(episodes)
                    val rawTitle = sObj.firstNonBlank("title", "name")
                    if (rawTitle.isNotBlank() && !seasonTitles.containsKey(seNum)) {
                        seasonTitles[seNum] = rawTitle
                    }
                }
            }
            mergedSeasons.entries
                .sortedBy { if (it.key == 0) Int.MAX_VALUE else it.key }
                .forEach { (seNum, eps) ->
                    val sortedUnique = eps.sortedBy { it.episode }.distinctBy { it.episode }
                    val padded = seNum.toString().padStart(2, '0')
                    val formattedTitle = seasonTitles[seNum]?.ifBlank { null }
                        ?: if (seNum == 0) "Specials / OVA" else "Season $padded"
                    seasons.add(
                        SeasonInfo(
                            seasonNumber = seNum,
                            title = formattedTitle,
                            episodes = sortedUnique
                        )
                    )
                }
        }

        // Support seasons / episodesBySeason returned as a JSONObject map (e.g. {"1": [...], "Season 2": [...]})
        if (seasons.isEmpty()) {
            val seasonsMap = data.optJSONObject("episodesBySeason")
                ?: data.optJSONObject("seasons")
                ?: subject.optJSONObject("episodesBySeason")
                ?: subject.optJSONObject("seasons")
            if (seasonsMap != null) {
                val keys = seasonsMap.keys()
                val parsedSeasons = mutableListOf<SeasonInfo>()
                var fallbackIdx = 1
                while (keys.hasNext()) {
                    val key = keys.next()
                    val seNum = Regex("(\\d+)").find(key)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        ?: fallbackIdx
                    fallbackIdx++
                    val epArr = seasonsMap.optJSONArray(key)
                    if (epArr != null && epArr.length() > 0) {
                        val episodes = mutableListOf<EpisodeInfo>()
                        for (j in 0 until epArr.length()) {
                            val eObj = epArr.optJSONObject(j)
                            if (eObj != null) {
                                val epNum = eObj.optInt("ep", eObj.optInt("episode", eObj.optInt("number", j + 1)))
                                episodes.add(
                                    EpisodeInfo(
                                        season = seNum,
                                        episode = epNum,
                                        title = eObj.firstNonBlank("title", "name").ifBlank { "Episode $epNum" },
                                        thumbnailUrl = eObj.extractImageUrl("thumbnail", "still", "image", "cover"),
                                        durationText = eObj.firstNonBlank("duration", "runtime")
                                    )
                                )
                            } else {
                                val epNum = epArr.optInt(j, j + 1)
                                episodes.add(EpisodeInfo(seNum, epNum, "Episode $epNum"))
                            }
                        }
                        if (episodes.isNotEmpty()) {
                            parsedSeasons.add(SeasonInfo(seNum, "Season ${seNum.toString().padStart(2, '0')}", episodes))
                        }
                    }
                }
                seasons.addAll(parsedSeasons.sortedBy { it.seasonNumber })
            }
        }

        // If flat episodes array exists without seasons
        if (seasons.isEmpty()) {
            val flatEps = data.optJSONArray("episodes") ?: subject.optJSONArray("episodes")
            if (flatEps != null && flatEps.length() > 0) {
                val eps = (0 until flatEps.length()).mapNotNull { idx ->
                    val eObj = flatEps.optJSONObject(idx) ?: return@mapNotNull null
                    val epNum = eObj.optInt("ep", eObj.optInt("episode", idx + 1))
                    val seNum = eObj.optInt("se", eObj.optInt("season", 1))
                    EpisodeInfo(
                        season = seNum,
                        episode = epNum,
                        title = eObj.firstNonBlank("title", "name").ifBlank { "Episode $epNum" },
                        thumbnailUrl = eObj.extractImageUrl("thumbnail", "still", "image")
                    )
                }
                if (eps.isNotEmpty()) {
                    seasons.addAll(
                        eps.groupBy { it.season }.entries.sortedBy { it.key }.map { (se, list) ->
                            SeasonInfo(se, "Season ${se.toString().padStart(2, '0')}", list)
                        }
                    )
                }
            }
        }

        // Parse cast/stars (deduplicated so duplicate staffId entries never crash LazyRow when opening Info)
        val cast = mutableListOf<CastMember>()
        val seenCastKeys = HashSet<String>()
        val castArr = data.optJSONArray("stars")
            ?: data.optJSONArray("cast")
            ?: data.optJSONArray("staffList")
            ?: subject.optJSONArray("stars")
            ?: subject.optJSONArray("cast")
            ?: subject.optJSONArray("staffList")
        if (castArr != null) {
            for (i in 0 until castArr.length()) {
                val cObj = castArr.optJSONObject(i) ?: continue
                val name = cObj.firstNonBlank("name", "title")
                if (name.isNotBlank()) {
                    val rawId = cObj.firstNonBlank("staffId", "id")
                        .takeIf { it.isNotBlank() && it != "0" && !it.equals("null", ignoreCase = true) }
                        ?: "cast_$i"
                    val dedupeKey = if (rawId.startsWith("cast_")) {
                        "name:${name.lowercase().trim()}"
                    } else {
                        "id:$rawId"
                    }
                    if (!seenCastKeys.add(dedupeKey)) continue
                    cast.add(
                        CastMember(
                            id = rawId,
                            name = name,
                            role = cObj.firstNonBlank("character", "role", "job"),
                            avatarUrl = cObj.extractImageUrl("avatarUrl", "avatar", "photo", "image")
                        )
                    )
                }
            }
        }

        // Parse full audio/dubs variants (subjectId + lanName + detailPath for instant in-app language switching)
        val audioLangs = mutableListOf<String>()
        val parsedDubs = mutableListOf<DubOption>()
        val dubsArr = data.optJSONArray("dubs")
            ?: subject.optJSONArray("dubs")
            ?: resourceObj?.optJSONArray("dubs")
            ?: data.optJSONArray("languages")
            ?: subject.optJSONArray("languages")
        if (dubsArr != null) {
            for (i in 0 until dubsArr.length()) {
                val elem = dubsArr.opt(i)
                when (elem) {
                    is String -> {
                        val lbl = elem.trim()
                        if (lbl.isNotBlank()) {
                            audioLangs.add(lbl)
                            parsedDubs.add(
                                DubOption(
                                    subjectId = "",
                                    label = lbl,
                                    isCurrent = false
                                )
                            )
                        }
                    }
                    is JSONObject -> {
                        val lbl = elem.firstNonBlank("lanName", "language", "name", "label", "title")
                        val dubId = elem.firstNonBlank("subjectId", "id")
                        val dubCode = elem.firstNonBlank("lanCode", "code", "lang")
                        val dubPath = elem.firstNonBlank("detailPath", "url", "slug")
                        if (lbl.isNotBlank()) {
                            audioLangs.add(lbl)
                            parsedDubs.add(
                                DubOption(
                                    subjectId = dubId,
                                    label = lbl,
                                    languageCode = dubCode,
                                    detailPath = dubPath,
                                    isCurrent = dubId.isNotBlank() && dubId == parsedItem.id
                                )
                            )
                        }
                    }
                }
            }
        }

        val inferredCurrentDubLabel = inferDubLabel(parsedItem.title, parsedItem.languageBadge)
        val normalizedDubs = buildList {
            val sanitized = parsedDubs.map { opt ->
                opt.copy(label = sanitizeDubLabel(opt.label))
            }
            val deduped = sanitized.distinctBy {
                if (it.subjectId.isNotBlank()) "id:${it.subjectId}" else "lbl:${it.label.lowercase()}"
            }
            if (deduped.isEmpty()) {
                add(
                    DubOption(
                        subjectId = parsedItem.id,
                        label = inferredCurrentDubLabel,
                        detailPath = parsedItem.detailPath,
                        isCurrent = true
                    )
                )
            } else {
                val hasCurrentMatch = deduped.any { it.isCurrent }
                if (!hasCurrentMatch) {
                    val labelMatchIdx = deduped.indexOfFirst {
                        it.label.equals(inferredCurrentDubLabel, ignoreCase = true) ||
                            (!inferredCurrentDubLabel.equals("Original audio", ignoreCase = true) &&
                                it.label.contains(inferredCurrentDubLabel.removeSuffix(" dub"), ignoreCase = true))
                    }
                    if (labelMatchIdx >= 0) {
                        deduped.forEachIndexed { idx, opt ->
                            add(opt.copy(isCurrent = idx == labelMatchIdx))
                        }
                    } else {
                        add(
                            DubOption(
                                subjectId = parsedItem.id,
                                label = inferredCurrentDubLabel,
                                detailPath = parsedItem.detailPath,
                                isCurrent = true
                            )
                        )
                        addAll(deduped)
                    }
                } else {
                    addAll(deduped)
                }
            }
        }

        val embeddedStreams = parseStreamsFromObject(data, "").toMutableList()
        // If no full stream is embedded, also extract the official MovieBox trailer as a playable fallback
        val trailerAddr = (subject.optJSONObject("trailer") ?: data.optJSONObject("trailer"))
            ?.optJSONObject("videoAddress")
        val trailerUrl = trailerAddr?.firstNonBlank("url", "playUrl", "mp4").orEmpty()
        if (embeddedStreams.isEmpty() && trailerUrl.startsWith("http")) {
            embeddedStreams.add(
                StreamOption(
                    id = "trailer_${parsedItem.id}",
                    label = "Official Trailer",
                    quality = "Trailer",
                    url = trailerUrl,
                    format = "MP4",
                    headers = mapOf(
                        "User-Agent" to MovieBoxDirectClient.CHROME_USER_AGENT,
                        "Referer" to MovieBoxDirectClient.DEFAULT_REFERER
                    )
                )
            )
        }
        val detectorCaptions = mutableListOf<CaptionTrack>()
        fun collectDetectorCaptions(detector: JSONObject) {
            detector.optJSONArray("extCaptions")?.let { detectorCaptions.addAll(parseCaptionArray(it)) }
            val resolutionList = detector.optJSONArray("resolutionList")
            if (resolutionList != null) {
                for (ri in 0 until resolutionList.length()) {
                    resolutionList.optJSONObject(ri)?.optJSONArray("extCaptions")?.let {
                        detectorCaptions.addAll(parseCaptionArray(it))
                    }
                }
            }
        }
        data.optJSONArray("resourceDetectors")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let(::collectDetectorCaptions)
        }
        val embeddedCaptions = (parseCaptionsFromObject(data) + detectorCaptions).distinctBy { it.url }

        val uploaderObj = data.optJSONObject("uploader")
            ?: resourceObj?.optJSONObject("uploader")
            ?: data.optJSONObject("pubParam")
            ?: subject.optJSONObject("uploader")
        val detectorObj = data.optJSONArray("resourceDetectors")?.optJSONObject(0)
            ?: subject.optJSONArray("resourceDetectors")?.optJSONObject(0)
        val rawUploader = resourceObj?.firstNonBlank("uploadBy", "uploaderName", "uploader", "author", "nickname")
            ?.ifBlank { null }
            ?: uploaderObj?.firstNonBlank("nickname", "nickName", "name", "username", "uploadBy")
                ?.ifBlank { null }
            ?: subject.firstNonBlank("uploadBy", "uploaderName", "uploader")
                .ifBlank { data.firstNonBlank("uploadBy", "uploaderName", "uploader") }
                .ifBlank { detectorObj?.firstNonBlank("uploadBy", "uploaderName", "uploader").orEmpty() }
        val uploadedBy = com.example.data.model.BrandSanitizer.cleanText(rawUploader)

        val rawResourceTitle = resourceObj?.firstNonBlank("title", "name", "resourceTitle", "postTitle", "fileName")
            ?.ifBlank { null }
            ?: subject.firstNonBlank("postTitle", "resourceTitle", "fullTitle")
                .ifBlank { data.firstNonBlank("postTitle", "resourceTitle") }
            .ifBlank { parsedItem.title }
        val resourceTitle = com.example.data.model.BrandSanitizer.cleanText(rawResourceTitle, parsedItem.title)

        val embeddedCommentCount = maxOf(
            subject.optInt("postCount", 0),
            subject.optInt("commentCount", 0),
            data.optInt("postCount", 0),
            data.optInt("commentCount", 0)
        )

        return MediaDetail(
            item = parsedItem,
            synopsis = synopsis,
            durationText = durationText,
            uploadedBy = uploadedBy,
            resourceTitle = resourceTitle,
            seasonCount = seasons.size.coerceAtLeast(subject.optInt("seasonCount", 0)),
            seasons = seasons,
            cast = cast.take(16),
            audioLanguages = audioLangs.distinct(),
            dubs = normalizedDubs,
            streams = embeddedStreams,
            captions = embeddedCaptions,
            totalCommentsCount = embeddedCommentCount
        )
    }

    private val knownDubLanguages: List<Pair<Regex, String>> = listOf(
        Regex("\\bhindi\\b", RegexOption.IGNORE_CASE) to "Hindi dub",
        Regex("\\b(bengali|bangla)\\b", RegexOption.IGNORE_CASE) to "Bengali dub",
        Regex("\\benglish\\b", RegexOption.IGNORE_CASE) to "English dub",
        Regex("\\btamil\\b", RegexOption.IGNORE_CASE) to "Tamil dub",
        Regex("\\btelugu\\b", RegexOption.IGNORE_CASE) to "Telugu dub",
        Regex("\\burdu\\b", RegexOption.IGNORE_CASE) to "Urdu dub",
        Regex("\\bpunjabi\\b", RegexOption.IGNORE_CASE) to "Punjabi dub",
        Regex("\\bmalayalam\\b", RegexOption.IGNORE_CASE) to "Malayalam dub",
        Regex("\\bkannada\\b", RegexOption.IGNORE_CASE) to "Kannada dub",
        Regex("\\bmarathi\\b", RegexOption.IGNORE_CASE) to "Marathi dub",
        Regex("\\bgujarati\\b", RegexOption.IGNORE_CASE) to "Gujarati dub",
        Regex("\\barabic\\b", RegexOption.IGNORE_CASE) to "Arabic dub",
        Regex("\\bindonesian\\b", RegexOption.IGNORE_CASE) to "Indonesian dub",
        Regex("\\bjapanese\\b", RegexOption.IGNORE_CASE) to "Japanese dub",
        Regex("\\bkorean\\b", RegexOption.IGNORE_CASE) to "Korean dub",
        Regex("\\b(chinese|mandarin)\\b", RegexOption.IGNORE_CASE) to "Chinese dub",
        Regex("\\bfrench\\b", RegexOption.IGNORE_CASE) to "French dub",
        Regex("\\bspanish\\b", RegexOption.IGNORE_CASE) to "Spanish dub",
        Regex("\\bportuguese\\b", RegexOption.IGNORE_CASE) to "Portuguese dub",
        Regex("\\bturkish\\b", RegexOption.IGNORE_CASE) to "Turkish dub",
        Regex("\\brussian\\b", RegexOption.IGNORE_CASE) to "Russian dub",
        Regex("\\bthai\\b", RegexOption.IGNORE_CASE) to "Thai dub",
        Regex("\\bvietnamese\\b", RegexOption.IGNORE_CASE) to "Vietnamese dub",
        Regex("\\bfilipino|tagalog\\b", RegexOption.IGNORE_CASE) to "Filipino dub"
    )

    private fun matchKnownDubLanguage(candidate: String): String? {
        val cleaned = candidate.trim()
        if (cleaned.isBlank()) return null
        val lower = cleaned.lowercase()
        if (lower.contains("original")) return "Original audio"
        if (lower.contains("dual")) return "Dual audio"
        if (lower.contains("multi")) return "Multi audio"
        for ((regex, label) in knownDubLanguages) {
            if (regex.containsMatchIn(cleaned)) return label
        }
        return null
    }

    fun sanitizeDubLabel(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return "Original audio"
        matchKnownDubLanguage(trimmed)?.let { return it }
        val lower = trimmed.lowercase()
        val looksLikeEpisodeOrReleaseTag =
            Regex("\\b(ep|episode|s\\d{1,2}|season|added|complete|completed|full|hd|cam|rip|web|bluray|1080p|720p|480p|360p|4k)\\b", RegexOption.IGNORE_CASE)
                .containsMatchIn(lower) ||
                Regex("\\d+\\s*[-–]\\s*\\d+").containsMatchIn(lower)
        if (looksLikeEpisodeOrReleaseTag || trimmed.length > 18) {
            return "Original audio"
        }
        return if (lower.endsWith("dub") || lower.endsWith("audio")) trimmed else "$trimmed dub"
    }

    fun inferDubLabel(title: String, languageBadge: String): String {
        val bracketMatches = Regex("""\[([^\]]+)]|\(([^)]+)\)""").findAll(title)
            .flatMap { listOf(it.groupValues[1], it.groupValues[2]) }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
        for (tag in bracketMatches) {
            matchKnownDubLanguage(tag)?.let { return it }
        }
        val inlineMatch = Regex("""(?i)\b(english|hindi|bengali|bangla|tamil|telugu|malayalam|kannada|spanish|japanese|korean|chinese|dual|multi)\s*(?:dub(?:bed)?|audio)\b""")
            .find(title)?.value.orEmpty()
        if (inlineMatch.isNotBlank()) {
            matchKnownDubLanguage(inlineMatch)?.let { return it }
        }
        matchKnownDubLanguage(languageBadge)?.let { return it }
        return "Original audio"
    }

    fun parseStreams(
        jsonString: String,
        workerBaseUrl: String = ""
    ): Pair<List<StreamOption>, List<CaptionTrack>> {
        val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: return emptyList<StreamOption>() to emptyList()
        val data = root.optJSONObject("data") ?: root
        return parseStreamsFromObject(data, workerBaseUrl) to parseCaptionsFromObject(data)
    }

    private val trapStreamHashes = listOf(
        "1c7de0bd3393702d9191801f15f88f8d",
        "9a0461bc39da389663bf3dbb17091d3f",
        "b164fbfb4347792950bdfbfb563d39d9"
    )

    private fun isMovieBoxCdnUrl(url: String): Boolean =
        url.contains("hakunaymatata.com", ignoreCase = true) ||
            url.contains("aoneroom.com", ignoreCase = true)

    private fun isTrapStreamUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("macdn.aoneroom.com/other/") ||
            lower.contains("/notice.mp4") ||
            trapStreamHashes.any { lower.contains(it) }
    }

    private fun valueAfter(source: String, key: String, delimiter: Char): String? {
        val at = source.indexOf(key)
        if (at < 0) return null
        val start = at + key.length
        val end = source.indexOf(delimiter, start)
        return if (end < 0) source.substring(start) else source.substring(start, end)
    }

    private fun sanitizeCookieHeader(raw: String): String =
        raw.replace("\r", ";")
            .replace("\n", ";")
            .split(';')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString("; ")

    private fun decodeBase64UrlSafe(encoded: String): ByteArray {
        val core = encoded.trim().trim('"').trimEnd('=')
        val padded = core + "=".repeat((4 - core.length % 4) % 4)
        return runCatching {
            Base64.decode(padded, Base64.URL_SAFE or Base64.NO_WRAP)
        }.getOrElse {
            Base64.decode(padded.replace('-', '+').replace('_', '/'), Base64.DEFAULT or Base64.NO_WRAP)
        }
    }

    private fun decodeCloudFrontPolicy(encoded: String): ByteArray {
        val normalized = encoded.trim().trim('"')
            .replace('-', '+')
            .replace('_', '=')
            .replace('~', '/')
            .trimEnd('=')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return Base64.decode(padded, Base64.DEFAULT or Base64.NO_WRAP)
    }

    private fun resolveSignedManifestUrl(rawUrl: String, rawCookie: String): String {
        if (rawCookie.isBlank()) return rawUrl
        val cookie = sanitizeCookieHeader(rawCookie)

        val policy = valueAfter(cookie, "CloudFront-Policy=", ';')
        if (!policy.isNullOrBlank()) {
            val resolved = runCatching {
                val json = String(decodeCloudFrontPolicy(policy), Charsets.UTF_8)
                val resource = JSONObject(json).optJSONArray("Statement")
                    ?.optJSONObject(0)
                    ?.optString("Resource")
                    .orEmpty()
                if (resource.startsWith("https://") && resource.endsWith("/*")) {
                    resource.dropLast(2) + "/index.mpd"
                } else {
                    null
                }
            }.getOrNull()
            if (!resolved.isNullOrBlank()) return resolved
        }

        val edgeValue = valueAfter(cookie, "Edge-Cache-Cookie=", ';')
        if (!edgeValue.isNullOrBlank()) {
            val encodedPrefix = valueAfter(edgeValue, "urlprefix=", ':')
            if (!encodedPrefix.isNullOrBlank()) {
                val resolved = runCatching {
                    val prefix = String(decodeBase64UrlSafe(encodedPrefix), Charsets.UTF_8)
                    if (prefix.startsWith("https://")) {
                        val directory = if (prefix.endsWith("/")) prefix else "$prefix/"
                        directory + "index.mpd"
                    } else {
                        null
                    }
                }.getOrNull()
                if (!resolved.isNullOrBlank()) return resolved
            }
        }
        return rawUrl
    }

    private fun parseStreamsFromObject(
        data: JSONObject,
        workerBaseUrl: String = ""
    ): List<StreamOption> {
        val out = mutableListOf<StreamOption>()
        val seenKeys = mutableSetOf<String>()

        fun normalizeUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
            if (trimmed.startsWith("/") && workerBaseUrl.startsWith("http")) {
                return workerBaseUrl.trimEnd('/') + trimmed
            }
            return ""
        }

        fun formatReadableSize(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            val bytes = trimmed.toLongOrNull() ?: return trimmed
            if (bytes <= 0L) return ""
            val gb = bytes / (1024.0 * 1024.0 * 1024.0)
            if (gb >= 1.0) return String.format(java.util.Locale.US, "%.1f GB", gb)
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) "${mb.toInt()} MB" else ""
        }

        fun normalizeQualityString(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            val maxNum = Regex("(\\d{3,4})").findAll(trimmed)
                .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
                .maxOrNull()
            return when {
                maxNum != null && maxNum >= 2160 -> "4K 2160p"
                maxNum != null && maxNum >= 1440 -> "2K 1440p"
                maxNum != null && maxNum >= 1000 -> "1080p"
                maxNum != null && maxNum >= 700 -> "720p"
                maxNum != null && maxNum >= 460 -> "480p"
                maxNum != null && maxNum >= 300 -> "360p"
                trimmed.all(Char::isDigit) -> "${trimmed}p"
                else -> trimmed
            }
        }

        fun extractHeaders(obj: JSONObject): Map<String, String> {
            val map = LinkedHashMap<String, String>()
            val rootRef = data.firstNonBlank("referer", "Referer")
            if (rootRef.startsWith("http")) map["Referer"] = rootRef
            val objRef = obj.firstNonBlank("referer", "Referer")
            if (objRef.startsWith("http")) map["Referer"] = objRef
            val signCookie = obj.firstNonBlank("signCookie")
            if (signCookie.isNotBlank()) {
                val cleaned = sanitizeCookieHeader(signCookie)
                if (cleaned.isNotBlank()) {
                    map["Cookie"] = cleaned
                }
            }
            val hObj = obj.optJSONObject("headers") ?: data.optJSONObject("headers")
            if (hObj != null) {
                val keys = hObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = hObj.optString(k)
                    if (v.isNotBlank()) map[k] = v
                }
            }
            return map
        }

        fun addStream(
            rawUrl: String,
            quality: String,
            label: String,
            id: String,
            format: String,
            audio: String,
            size: String,
            headers: Map<String, String>
        ) {
            if (rawUrl.isBlank()) return
            val cookieHeader = headers["Cookie"].orEmpty()
            val shouldResolveManifest = !format.equals("HLS", ignoreCase = true) &&
                (format.equals("DASH", ignoreCase = true) ||
                    format.isBlank() ||
                    rawUrl.contains(".mpd", ignoreCase = true) ||
                    cookieHeader.contains("Edge-Cache-Cookie=") ||
                    cookieHeader.contains("CloudFront-Policy="))
            val target = if (shouldResolveManifest) {
                resolveSignedManifestUrl(rawUrl, cookieHeader)
            } else {
                rawUrl
            }
            val url = normalizeUrl(target)
            if (url.isBlank() || isTrapStreamUrl(url)) return
            val resolvedFormat = format.ifBlank {
                when {
                    url.contains(".m3u8", ignoreCase = true) -> "HLS"
                    url.contains(".mpd", ignoreCase = true) -> "DASH"
                    else -> "MP4"
                }
            }
            val finalFormat = if (url.contains(".mpd", ignoreCase = true) &&
                (format.isBlank() || format.equals("DASH", ignoreCase = true))
            ) "DASH" else resolvedFormat
            val cleanQuality = normalizeQualityString(quality).ifBlank { "HD" }
            val dedupeKey = "$url|$cleanQuality|$audio|$finalFormat"
            if (!seenKeys.add(dedupeKey)) return
            val finalHeaders = if (headers["Referer"].isNullOrBlank() &&
                (headers.containsKey("Cookie") || isMovieBoxCdnUrl(url))
            ) {
                LinkedHashMap(headers).apply {
                    put("Referer", MovieBoxDirectClient.SIGNED_STREAM_REFERER)
                }
            } else {
                headers
            }
            val cleanLabel = com.example.data.model.BrandSanitizer.cleanStreamLabel(
                raw = label,
                quality = cleanQuality,
                format = finalFormat
            )
            out.add(
                StreamOption(
                    id = id.ifBlank { "stream_${out.size}" },
                    label = cleanLabel,
                    quality = cleanQuality,
                    url = url,
                    format = finalFormat,
                    audioLanguage = audio,
                    sizeText = formatReadableSize(size),
                    headers = finalHeaders
                )
            )
        }

        fun parseArray(arr: JSONArray, sourceTag: String = "", defaultFormat: String = "") {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("vipLocked", false) &&
                    obj.firstNonBlank("url", "streamUrl", "playUrl", "downloadUrl", "resourceLink").isBlank()
                ) {
                    continue
                }
                val rawQuality = obj.firstNonBlank("resolutions", "resolution", "quality", "label", "name")
                val qualityParts = rawQuality.split(',')
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .ifEmpty { listOf("") }
                val audio = obj.firstNonBlank("audio", "language", "lanName", "dub")
                val format = obj.firstNonBlank("format", "type").ifBlank { defaultFormat }
                val codecRaw = obj.firstNonBlank("codecName", "codec").lowercase()
                val codecTag = when {
                    "hevc" in codecRaw || "265" in codecRaw -> "HEVC"
                    "av1" in codecRaw || "av01" in codecRaw -> "AV1"
                    else -> ""
                }
                val streamId = obj.firstNonBlank("id", "streamId")
                val size = obj.firstNonBlank("size", "fileSize")
                val headers = extractHeaders(obj)
                val proxyUrl = obj.firstNonBlank("proxyUrl", "proxy", "streamProxy", "proxyStreamUrl", "workerUrl")
                val url = obj.firstNonBlank(
                    "url", "streamUrl", "playUrl", "file", "src", "hls", "mp4", "downloadUrl", "resourceLink"
                )
                if (url.isBlank() && proxyUrl.isBlank()) continue

                for (qualityPart in qualityParts) {
                    val quality = normalizeQualityString(qualityPart)
                    val adaptiveTag = when {
                        format.equals("DASH", ignoreCase = true) -> "Adaptive DASH"
                        format.equals("HLS", ignoreCase = true) -> "Adaptive HLS"
                        quality.startsWith("4K", ignoreCase = true) -> "Ultra HD"
                        else -> ""
                    }
                    val baseLabel = listOf(quality, adaptiveTag, codecTag, audio, sourceTag)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .joinToString(" • ")
                    if (proxyUrl.isNotBlank()) {
                        addStream(
                            rawUrl = proxyUrl,
                            quality = quality,
                            label = listOf(quality.ifBlank { "HD" }, "Proxy").joinToString(" • "),
                            id = streamId,
                            format = format,
                            audio = audio,
                            size = size,
                            headers = headers
                        )
                    }
                    if (url.isNotBlank()) {
                        addStream(
                            rawUrl = url,
                            quality = quality,
                            label = baseLabel,
                            id = streamId,
                            format = format,
                            audio = audio,
                            size = size,
                            headers = headers
                        )
                    }
                }
            }
        }

        listOf("streams", "processedSources", "sources", "links", "downloads", "qualities", "urls", "files", "items", "list").forEach { k ->
            data.optJSONArray(k)?.let { parseArray(it) }
        }
        // MovieBox Adaptive HEVC DASH & HLS servers (signed via signCookie)
        data.optJSONArray("dash")?.let { parseArray(it, defaultFormat = "DASH") }
        data.optJSONArray("hls")?.let { parseArray(it, defaultFormat = "HLS") }

        listOf("moviebox" to "Server 1", "movielinkbd" to "Server 2").forEach { (srcKey, tag) ->
            val sub = data.optJSONObject(srcKey)
            if (sub != null) {
                listOf("streams", "processedSources", "sources", "links", "urls").forEach { k ->
                    sub.optJSONArray(k)?.let { parseArray(it, tag) }
                }
                sub.optJSONArray("dash")?.let { parseArray(it, tag, defaultFormat = "DASH") }
                sub.optJSONArray("hls")?.let { parseArray(it, tag, defaultFormat = "HLS") }
                val proxy = sub.firstNonBlank("proxyUrl", "proxy", "streamProxy")
                if (proxy.isNotBlank()) {
                    addStream(proxy, "HD", "$tag • Fast Proxy", "${srcKey}_proxy", "", "", "", extractHeaders(sub))
                }
                val direct = sub.firstNonBlank("streamUrl", "url", "playUrl", "hls", "mp4")
                if (direct.isNotBlank()) {
                    addStream(direct, "HD", "$tag • Original", srcKey, "", "", "", extractHeaders(sub))
                }
            }
        }

        val rootProxy = data.firstNonBlank("proxyUrl", "proxy", "streamProxy", "workerUrl")
        if (rootProxy.isNotBlank()) {
            addStream(rootProxy, data.firstNonBlank("quality", "resolution").ifBlank { "HD" }, "Edge Proxy", "proxy", "", "", "", extractHeaders(data))
        }

        val directUrl = data.firstNonBlank("streamUrl", "playUrl", "url", "hls", "mp4", "videoUrl")
        if (directUrl.isNotBlank()) {
            addStream(directUrl, data.firstNonBlank("quality", "resolution").ifBlank { "HD" }, "Direct Stream", "direct", "", "", "", extractHeaders(data))
        }

        return out.sortedWith(
            compareByDescending<StreamOption> {
                if (it.quality.contains("trailer", ignoreCase = true) ||
                    it.label.contains("trailer", ignoreCase = true)
                ) {
                    0
                } else {
                    Regex("(\\d{3,4})").find(it.quality)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        ?: if (it.quality.contains("4k", ignoreCase = true)) 2160 else 720
                }
            }.thenByDescending {
                it.format.equals("MP4", ignoreCase = true) || it.format.equals("DASH", ignoreCase = true)
            }.thenByDescending {
                it.label.contains("Proxy", ignoreCase = true) ||
                    (workerBaseUrl.isNotBlank() && it.url.startsWith(workerBaseUrl))
            }
        )
    }

    fun parseCaptions(jsonString: String): List<CaptionTrack> {
        val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: return emptyList()
        val data = root.optJSONObject("data") ?: root
        return parseCaptionsFromObject(data)
    }

    private fun parseCaptionArray(arr: JSONArray): List<CaptionTrack> {
        val out = mutableListOf<CaptionTrack>()
        val seen = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val url = obj.firstNonBlank("url", "src", "file", "subtitleUrl")
            if (!url.startsWith("http") || !seen.add(url)) continue
            val lang = obj.firstNonBlank("lan", "lang", "language", "code").ifBlank { "en" }
            val label = obj.firstNonBlank("lanName", "label", "name", "language").ifBlank { lang.uppercase() }
            out.add(
                CaptionTrack(
                    id = obj.firstNonBlank("id").ifBlank { "cap_$i" },
                    language = lang,
                    label = label,
                    url = url
                )
            )
        }
        return out
    }

    private fun parseCaptionsFromObject(data: JSONObject): List<CaptionTrack> {
        val arr = data.optJSONArray("extCaptions")
            ?: data.optJSONArray("captions")
            ?: data.optJSONArray("subtitles")
            ?: data.optJSONArray("tracks")
            ?: return emptyList()
        return parseCaptionArray(arr)
    }

    fun parseComments(jsonString: String): List<CommentItem> = parseCommentsWithTotal(jsonString).first

    fun parseCommentsWithTotal(jsonString: String): Pair<List<CommentItem>, Int> {
        val out = mutableListOf<CommentItem>()
        val seen = HashSet<String>()
        val rawRoot = runCatching {
            val trimmed = jsonString.trim()
            if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
        }.getOrNull() ?: return emptyList<CommentItem>() to 0

        var reportedTotal = 0
        fun extractTotalFrom(obj: JSONObject) {
            val candidates = listOf(
                obj.optInt("totalCount", 0),
                obj.optInt("total", 0),
                obj.optInt("count", 0),
                obj.optInt("commentCount", 0),
                obj.optInt("postCount", 0),
                obj.optJSONObject("pager")?.optInt("totalCount", 0) ?: 0,
                obj.optJSONObject("pager")?.optInt("total", 0) ?: 0,
                obj.optJSONObject("pagination")?.optInt("total", 0) ?: 0
            )
            val best = candidates.maxOrNull() ?: 0
            if (best > reportedTotal) reportedTotal = best
        }

        fun formatCommentTime(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            val epochNum = trimmed.toLongOrNull()
            if (epochNum != null && epochNum > 1_000_000_000L) {
                val epochMs = if (epochNum < 10_000_000_000L) epochNum * 1000L else epochNum
                val diffSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
                return when {
                    diffSec < 60L -> "Just now"
                    diffSec < 3600L -> "${diffSec / 60L}m ago"
                    diffSec < 86400L -> "${diffSec / 3600L}h ago"
                    diffSec < 2592000L -> "${diffSec / 86400L}d ago"
                    else -> "${diffSec / 2592000L}mo ago"
                }
            }
            return trimmed.take(24)
        }

        fun parseArr(arr: JSONArray) {
            for (i in 0 until arr.length()) {
                val rawObj = arr.optJSONObject(i) ?: continue
                val obj = rawObj.optJSONObject("post") ?: rawObj
                val titlePart = obj.firstNonBlank("title")
                val bodyPart = obj.firstNonBlank("content", "text", "comment", "body", "message", "summary", "desc")
                val text = when {
                    titlePart.isNotBlank() && bodyPart.isNotBlank() && !bodyPart.contains(titlePart, ignoreCase = true) ->
                        "$titlePart\n$bodyPart"
                    bodyPart.isNotBlank() -> bodyPart
                    else -> titlePart
                }.trim()
                if (text.isBlank()) continue

                val userObj = obj.optJSONObject("user")
                    ?: obj.optJSONObject("userInfo")
                    ?: obj.optJSONObject("author")
                    ?: obj.optJSONObject("creator")
                    ?: obj.optJSONObject("member")
                val author = userObj?.firstNonBlank("nickname", "nickName", "name", "username", "userName")
                    ?.ifBlank { null }
                    ?: obj.firstNonBlank("nickname", "nickName", "author", "authorName", "username", "userName")
                        .ifBlank { "CineNova Viewer" }
                val avatar = userObj?.extractImageUrl("avatar", "avatarUrl", "headUrl", "photo", "icon")
                    ?.ifBlank { null }
                    ?: obj.extractImageUrl("avatar", "avatarUrl", "headUrl")
                val rawId = obj.firstNonBlank("postId", "id", "commentId").ifBlank { "c_${out.size}" }
                val dedupeKey = "${author.lowercase()}|${text.take(64).lowercase()}"
                if (!seen.add(dedupeKey)) continue

                val statObj = obj.optJSONObject("stat") ?: obj.optJSONObject("stats")
                val likes = maxOf(
                    obj.optInt("likeCount", 0),
                    obj.optInt("likes", 0),
                    obj.optInt("praiseCount", 0),
                    obj.optInt("upvotes", 0),
                    statObj?.optInt("likeCount", 0) ?: 0,
                    statObj?.optInt("praiseCount", 0) ?: 0
                )

                out.add(
                    CommentItem(
                        id = rawId,
                        author = author,
                        avatarUrl = avatar,
                        text = text,
                        timeText = formatCommentTime(
                            obj.firstNonBlank("createdAt", "createTime", "publishTime", "time", "date", "timeAgo")
                        ),
                        likes = likes
                    )
                )
            }
        }

        fun scanObject(obj: JSONObject, depth: Int = 0) {
            if (depth > 3) return
            extractTotalFrom(obj)
            listOf("postList", "comments", "commentList", "posts", "items", "list", "results", "data").forEach { k ->
                val child = obj.opt(k)
                when (child) {
                    is JSONArray -> parseArr(child)
                    is JSONObject -> scanObject(child, depth + 1)
                }
            }
            listOf("group", "subject", "result", "payload").forEach { k ->
                obj.optJSONObject(k)?.let { scanObject(it, depth + 1) }
            }
        }

        when (rawRoot) {
            is JSONArray -> parseArr(rawRoot)
            is JSONObject -> scanObject(rawRoot, 0)
        }

        val finalTotal = maxOf(reportedTotal, out.size)
        return out to finalTotal
    }

    fun parseStaffDetail(
        jsonString: String,
        fallbackMember: CastMember,
        safeMode: Boolean
    ): StaffDetail {
        val root = runCatching { JSONObject(jsonString) }.getOrNull()
            ?: return StaffDetail(member = fallbackMember)
        val data = root.optJSONObject("data") ?: root
        val staffObj = data.optJSONObject("staff") ?: data.optJSONObject("person") ?: data

        val name = staffObj.firstNonBlank("name", "title").ifBlank { fallbackMember.name }
        val role = staffObj.firstNonBlank("job", "role", "profession", "character").ifBlank { fallbackMember.role }
        val avatar = staffObj.extractImageUrl("avatarUrl", "avatar", "photo", "image").ifBlank { fallbackMember.avatarUrl }
        val bio = staffObj.firstNonBlank("description", "biography", "bio", "intro", "overview")

        val works = parseMediaList(jsonString, safeMode, "moviebox")
        return StaffDetail(
            member = fallbackMember.copy(name = name, role = role, avatarUrl = avatar),
            bio = bio,
            works = works
        )
    }

    fun parseStatus(jsonString: String, latencyMs: Long): ApiStatusInfo {
        val obj = runCatching { JSONObject(jsonString) }.getOrNull()
        val statusText = obj?.firstNonBlank("status", "message", "state")?.ifBlank { "Operational" } ?: "Operational"
        val version = obj?.firstNonBlank("version", "apiVersion").orEmpty()
        return ApiStatusInfo(
            isOnline = true,
            statusText = statusText,
            version = version,
            latencyMs = latencyMs
        )
    }
}
