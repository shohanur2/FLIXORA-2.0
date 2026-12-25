package com.example.data.model

import androidx.compose.runtime.Immutable

enum class ContentSource(val apiValue: String, val label: String) {
    ALL("all", "All Servers"),
    MOVIEBOX("moviebox", "Server 1"),
    MOVIELINKBD("movielinkbd", "Server 2"),
    HDHUB4U("hdhub4u", "4K Server");

    companion object {
        fun fromApi(value: String?): ContentSource =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: ALL
    }
}

object BrandSanitizer {
    private val thirdPartyBrandRegex = Regex(
        """(?i)(?:\s*[•|·\-–—]\s*)?(?:movielink\s*bd|movielinkbd|movie\s*box|moviebox|hdhub4u|hdhub|mlbd|mbox)(?:\s*[•|·\-–—]\s*)?"""
    )
    private val extraSeparatorsRegex = Regex("""(?:\s*[•|·]\s*){2,}""")
    private val whitespaceRegex = Regex("""\s+""")

    fun cleanText(raw: String, fallback: String = ""): String {
        val cleaned = raw
            .replace(thirdPartyBrandRegex, " ")
            .replace(extraSeparatorsRegex, " • ")
            .replace(whitespaceRegex, " ")
            .trim(' ', '•', '|', '-', '–', '—', '·')
        return cleaned.ifBlank { fallback }
    }

    fun cleanStreamLabel(raw: String, quality: String = "HD", format: String = ""): String {
        val base = cleanText(raw)
        if (base.isNotBlank()) return base
        val q = quality.ifBlank { "HD" }
        return if (format.isNotBlank()) "$q • $format" else "$q • Original"
    }
}

enum class ContentLanguage(val code: String, val label: String) {
    EN("en", "English"),
    HI("hi", "Hindi"),
    BN("bn", "Bengali"),
    AR("ar", "Arabic"),
    FR("fr", "French"),
    ID("id", "Indonesian"),
    UR("ur", "Urdu");

    companion object {
        fun fromCode(code: String?): ContentLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: EN
    }
}

enum class MediaCategoryType(val wireValue: String, val label: String) {
    MOVIE("MOVIE", "Movie"),
    SERIES("SERIES", "Series"),
    ANIME("ANIME", "Anime"),
    DRAMA("DRAMA", "Drama"),
    SHORT("SHORT", "Short");

    companion object {
        fun fromRaw(raw: String?): MediaCategoryType {
            val lower = raw?.lowercase().orEmpty()
            return when {
                "anime" in lower -> ANIME
                "drama" in lower || "kdrama" in lower || "cdrama" in lower -> DRAMA
                "short" in lower || "reel" in lower -> SHORT
                "tv" in lower || "series" in lower || "season" in lower || "show" in lower -> SERIES
                else -> MOVIE
            }
        }
    }
}

@Immutable
data class MediaItem(
    val id: String,
    val title: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val mediaType: MediaCategoryType = MediaCategoryType.MOVIE,
    val source: String = "moviebox",
    val year: String = "",
    val rating: String = "",
    val languageBadge: String = "",
    val qualityBadge: String = "",
    val genres: List<String> = emptyList(),
    val country: String = "",
    val releaseDate: String = "",
    val bookedCount: String = "",
    val viewCountText: String = "",
    val rank: Int? = null,
    val detailPath: String = "",
    val description: String = "",
    val maxSeasonHint: Int = 0,
    val maxEpisodeHint: Int = 0,
    val hasResource: Boolean = true
)

private val mediaYearExtractRegex = Regex("""(19\d{2}|20\d{2})""")

/**
 * Extracts a 4-digit release year from [MediaItem.year], [MediaItem.releaseDate], or [MediaItem.title].
 */
fun MediaItem.extractReleaseYear(): Int {
    val fromYear = mediaYearExtractRegex.find(year)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (fromYear != null) return fromYear
    val fromDate = mediaYearExtractRegex.find(releaseDate)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (fromDate != null) return fromDate
    return mediaYearExtractRegex.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
}

/**
 * Returns today's local date as YYYY-MM-DD for filtering out future/unreleased catalog titles.
 */
fun currentDeviceDateIso(): String =
    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

private val isoDateRegex = Regex("""(\d{4})-(\d{2})-(\d{2})""")
private val dmyMonthRegex = Regex("""(\d{1,2})\s+([A-Za-z]{3,9})\s+(\d{2,4})""")
private val mdyMonthRegex = Regex("""([A-Za-z]{3,9})\s+(\d{1,2}),?\s+(\d{2,4})""")

private fun monthNameToNumber(name: String): Int = when (name.take(3).lowercase(java.util.Locale.US)) {
    "jan" -> 1
    "feb" -> 2
    "mar" -> 3
    "apr" -> 4
    "may" -> 5
    "jun" -> 6
    "jul" -> 7
    "aug" -> 8
    "sep" -> 9
    "oct" -> 10
    "nov" -> 11
    "dec" -> 12
    else -> 0
}

private fun parseReleaseDateToIso(raw: String): String? {
    val cleaned = raw.trim()
    if (cleaned.isBlank()) return null
    isoDateRegex.find(cleaned)?.let { m ->
        return "${m.groupValues[1]}-${m.groupValues[2]}-${m.groupValues[3]}"
    }
    dmyMonthRegex.find(cleaned)?.let { m ->
        val day = m.groupValues[1].toIntOrNull() ?: return null
        val month = monthNameToNumber(m.groupValues[2])
        val rawYear = m.groupValues[3].toIntOrNull() ?: return null
        val year = if (rawYear < 100) 2000 + rawYear else rawYear
        if (month in 1..12 && day in 1..31) {
            return String.format(java.util.Locale.US, "%04d-%02d-%02d", year, month, day)
        }
    }
    mdyMonthRegex.find(cleaned)?.let { m ->
        val month = monthNameToNumber(m.groupValues[1])
        val day = m.groupValues[2].toIntOrNull() ?: return null
        val rawYear = m.groupValues[3].toIntOrNull() ?: return null
        val year = if (rawYear < 100) 2000 + rawYear else rawYear
        if (month in 1..12 && day in 1..31) {
            return String.format(java.util.Locale.US, "%04d-%02d-%02d", year, month, day)
        }
    }
    return null
}

/**
 * Detects future/unreleased "Coming Soon" catalog entries (e.g. MovieBox items with
 * hasResource == false, scheduled theatrical releases with future dates, or pre-book
 * counters without streams) so "New Releases" only shows genuinely watchable recent titles.
 */
fun MediaItem.isUnreleasedOrUpcoming(
    upcomingKeys: Set<String> = emptySet(),
    todayIso: String = currentDeviceDateIso()
): Boolean {
    if (!hasResource) {
        return true
    }
    val normTitle = title.lowercase(java.util.Locale.US).trim()
    if (upcomingKeys.isNotEmpty() && (normTitle in upcomingKeys || id in upcomingKeys)) {
        return true
    }
    // MovieBox marks unreleased coming-soon items with pre-booking counts and no watch rating
    if (bookedCount.isNotBlank() && rating.isBlank()) {
        return true
    }
    val parsedReleaseIso = parseReleaseDateToIso(releaseDate)
    if (parsedReleaseIso != null && parsedReleaseIso > todayIso) {
        return true
    }
    val yearInt = year.trim().take(4).toIntOrNull()
    val todayYear = todayIso.take(4).toIntOrNull()
    if (yearInt != null && todayYear != null && yearInt > todayYear) {
        return true
    }
    return false
}

/**
 * Full sortable release-date key ("YYYY-MM-DD") so genuinely newest OTT & movie releases
 * always sort ahead of older releases from earlier in the same year.
 */
fun MediaItem.releaseDateSortKey(): String {
    parseReleaseDateToIso(releaseDate)?.let { return it }
    val yr = extractReleaseYear()
    return if (yr in 1900..2100) {
        String.format(java.util.Locale.US, "%04d-00-00", yr)
    } else {
        "0000-00-00"
    }
}

/**
 * Strict 18+ content verifier shared across MovieLinkBD, MovieBox, and Edge Worker sources.
 * Guarantees kids/family/normal titles (e.g. Gopal Bhar, cartoons, regular dramas) can NEVER
 * leak into the 18+ tab even if an upstream category URL redirects to a generic homepage.
 */
object AdultContentFilter {
    private val kidsAndFamilyBlockTerms = listOf(
        "gopal bhar", "gopal var", "gopalbhar", "গোপাল",
        "motu patlu", "chhota bheem", "doraemon", "shinchan", "shin chan",
        "pokemon", "ben 10", "tom and jerry", "oggy", "cocomelon", "peppa pig",
        "masha and the bear", "balveer", "baalveer", "rudra", "little singham",
        "vir the robot", "thakumar jhuli", "roll no 21", "mr bean", "nursery",
        "paw patrol", "spongebob", "bluey", "barbie", "cartoon", "kids show",
        "disney junior", "nickelodeon", "sultan salahuddin", "kurulus", "ertugrul",
        "natok", "eid natok", "bangla natok", "islamic", "waz"
    )

    private val blockedGenres = setOf(
        "kids", "family", "children", "documentary", "news", "talk", "reality"
    )

    private val strictAdultTokens = listOf(
        "18+", "18 plus", "18plus", "adult18plus", "adults only", "adult only",
        "nc-17", "nc17", "xxx", "erotic", "erotica", "softcore", "uncensored",
        "uncut", "nsfw", "hentai", "ecchi", "b-grade", "b grade",
        "ullu", "kooku", "altbalaji", "alt balaji", "altt", "vivamax",
        "primeshots", "prime shots", "primeplay", "prime play", "atrangii",
        "hotshots", "hot shots", "moodx", "mood x", "fliz", "nuefliks",
        "rabbit movies", "hunters", "besharams", "voovi", "hitprime", "xprime",
        "cineprime", "wow originals", "boom movies", "cheekuflix", "desiflix",
        "hotmasti", "kangan", "bindastimes", "digimovieplex", "feneo", "fugi",
        "pinoy bold", "hot web series", "bold web series", "desi uncut",
        "korean 18+", "japanese 18+", "hollywood 18+", "hindi 18+", "bengali 18+",
        "bangla 18+", "18+ web", "18+ movie", "18+ series"
    )

    private val wordAdultRegex = Regex("""(?i)\b(adult|erotic|erotica|uncut|uncensored|hentai|ecchi|softcore|xxx|ullu|kooku|vivamax|altbalaji|primeshots|primeplay|atrangii|hotshots|moodx|voovi|besharams|nuefliks|fliz|hunters)\b""")
    private val kidsAndFamilyBlockRegex = Regex(
        kidsAndFamilyBlockTerms.joinToString("|") { Regex.escape(it) }
    )
    private val strictAdultTokenRegex = Regex(
        strictAdultTokens.joinToString("|") { Regex.escape(it) }
    )

    fun isBlockedKidsOrFamily(item: MediaItem): Boolean {
        val haystack = buildString {
            append(item.title).append(' ')
            append(item.detailPath).append(' ')
            append(item.description).append(' ')
            append(item.genres.joinToString(" "))
        }.lowercase(java.util.Locale.US)

        if (kidsAndFamilyBlockRegex.containsMatchIn(haystack)) return true

        val lowerGenres = item.genres.map { it.trim().lowercase(java.util.Locale.US) }.toSet()
        if (lowerGenres.any { it in blockedGenres }) return true

        // Block general Animation/Anime unless explicitly tagged Hentai / Ecchi / 18+
        if ("animation" in lowerGenres) {
            val isAdultAnime = haystack.contains("hentai") || haystack.contains("ecchi") || haystack.contains("18+")
            if (!isAdultAnime) return true
        }
        return false
    }

    fun isStrictlyAdultItem(item: MediaItem, trustedAdultSource: Boolean = false): Boolean {
        if (isBlockedKidsOrFamily(item)) return false
        if (trustedAdultSource) return true

        val haystack = buildString {
            append(item.title).append(' ')
            append(item.detailPath).append(' ')
            append(item.qualityBadge).append(' ')
            append(item.languageBadge).append(' ')
            append(item.genres.joinToString(" ")).append(' ')
            append(item.description)
        }.lowercase(java.util.Locale.US)

        if (strictAdultTokenRegex.containsMatchIn(haystack)) return true
        if (wordAdultRegex.containsMatchIn(haystack)) return true
        return false
    }
}

/**
 * Keeps Home Hero & New Releases focused on mainstream South Asian & Global cinema/OTT
 * (Bangladesh, India/Bollywood/South, Hollywood US/UK, K-Drama, Anime) and blocks
 * Nollywood/African YouTube uploads and unrelated foreign-dubbed spam from MovieBox's raw feed.
 */
object MainstreamRegionFilter {
    private val blockedCountryTerms = listOf(
        "nollywood", "nigeria", "nigerian", "yoruba", "hausa", "igbo",
        "ghana", "ghanaian", "ghallywood", "kumawood",
        "kenya", "kenyan", "tanzania", "uganda", "swahili", "bongo movie",
        "zimbabwe", "cameroon", "senegal", "ivory coast", "cote d'ivoire",
        "ethiopia", "amharic", "somalia", "congo", "angola", "rwanda",
        "south africa", "zulu", "xhosa", "afrikaans",
        "sudan", "libya", "mali", "niger", "benin", "togo", "malawi",
        "zambia", "mozambique", "namibia", "botswana", "madagascar",
        "morocco", "algeria", "tunisia", "egypt", "saudi", "iraq", "iran",
        "syria", "jordan", "lebanon", "kuwait", "qatar", "bahrain", "oman", "yemen",
        "israel", "hebrew", "turkey", "turkish", "turkiye",
        "russia", "russian", "ukraine", "ukrainian", "belarus", "poland", "polish",
        "czech", "slovakia", "slovenia", "romania", "bulgaria", "serbia",
        "croatia", "bosnia", "albania", "hungary", "greece", "greek",
        "georgia", "armenia", "kazakh", "uzbek", "azerbaijan",
        "lithuania", "latvia", "estonia",
        "france", "french", "germany", "german", "italy", "italian",
        "spain", "spanish", "portugal", "portuguese", "netherlands", "dutch",
        "belgium", "switzerland", "austria", "sweden", "swedish",
        "norway", "norwegian", "denmark", "danish", "finland", "finnish",
        "brazil", "brazilian", "mexico", "mexican", "colombia", "argentina",
        "peru", "chile", "venezuela", "ecuador", "bolivia", "uruguay", "paraguay",
        "cuba", "dominican", "guatemala", "honduras", "nicaragua", "costa rica", "panama",
        "vietnam", "vietnamese", "cambodia", "khmer", "myanmar", "burmese",
        "indonesia", "indonesian", "malaysia", "malay",
        "philippines", "filipino", "tagalog", "pinoy", "thailand", "thai"
    )

    private val blockedTitleOrGenreTerms = listOf(
        "nollywood", "nigeria", "nigerian", "yoruba", "hausa", "igbo",
        "ghallywood", "kumawood", "swahili", "bongo movie",
        "afrikaans", "amharic", "tagalog", "pinoy", "telenovela",
        "turkish drama", "thai drama", "thai lakorn", "filipino movie",
        "indonesian movie", "vietnamese movie", "russian movie", "arabic movie"
    )

    private val blockedSpamChannelMarkers = listOf(
        "faaji tv", "faajitv", "apatatv", "apata tv", "yorubaplus", "yoruba plus",
        "ibakatv", "ibaka tv", "irokotv", "iroko tv", "nollywoodtv", "africamagic",
        "africa magic", "libra tv", "sceneone", "mount zion", "oyinbo",
        "vostfr", "[french]", "(french)", "french dub", "vf hd",
        "[arabic]", "(arabic)", "arabic dub",
        "[swahili]", "(swahili)", "[yoruba]", "(yoruba)", "[hausa]", "(hausa)",
        "[spanish]", "(spanish)", "spanish dub", "[portuguese]", "(portuguese)", "portuguese dub",
        "[russian]", "(russian)", "russian dub", "[german]", "(german)", "german dub",
        "[italian]", "(italian)", "italian dub", "[turkish]", "(turkish)", "turkish dub",
        "[thai]", "(thai)", "thai dub", "[persian]", "(persian)", "[farsi]", "(farsi)",
        "[vietnamese]", "(vietnamese)", "[indonesian]", "(indonesian)",
        "[malay]", "(malay)", "[tagalog]", "(tagalog)", "[filipino]", "(filipino)"
    )

    private val frenchTitlePrefixRegex = Regex(
        """(?i)^(d'un|d'une|l'histoire|l'amour|la femme|le fils|les |un homme|une femme|le secret|la revanche|mon mari|ma femme)\b"""
    )
    private val blockedCountryRegex = Regex(
        blockedCountryTerms.joinToString("|") { Regex.escape(it) }
    )
    private val blockedTitleOrGenreRegex = Regex(
        blockedTitleOrGenreTerms.joinToString("|") { Regex.escape(it) }
    )
    private val blockedSpamMarkersRegex = Regex(
        blockedSpamChannelMarkers.joinToString("|") { Regex.escape(it) }
    )

    private fun hasBlockedScript(text: String): Boolean {
        // Block non-South-Asian / non-English scripts that leak in raw regional feeds:
        // Cyrillic, Arabic, Hebrew, Greek, Ethiopic, Thai, Myanmar, Khmer, Georgian, Armenian
        return text.any { ch ->
            ch in '\u0400'..'\u04FF' ||
                ch in '\u0600'..'\u06FF' ||
                ch in '\u0590'..'\u05FF' ||
                ch in '\u0370'..'\u03FF' ||
                ch in '\u0530'..'\u058F' ||
                ch in '\u0E00'..'\u0E7F' ||
                ch in '\u1000'..'\u10FF' ||
                ch in '\u1200'..'\u137F' ||
                ch in '\u1780'..'\u17FF'
        }
    }

    fun isForeignOrNicheSpam(item: MediaItem): Boolean {
        // MovieLinkBD is curated specifically for Bangladesh & South Asian cinema/OTT audiences
        if (item.source.equals("movielinkbd", ignoreCase = true)) {
            val lowerTitle = item.title.lowercase(java.util.Locale.US)
            return blockedSpamMarkersRegex.containsMatchIn(lowerTitle) || hasBlockedScript(item.title)
        }

        val countryLower = item.country.trim().lowercase(java.util.Locale.US)
        val genresLower = item.genres.joinToString(" ").lowercase(java.util.Locale.US)
        val titleLower = item.title.trim().lowercase(java.util.Locale.US)
        val badgeLower = "${item.languageBadge} ${item.qualityBadge}".lowercase(java.util.Locale.US)

        if (blockedSpamMarkersRegex.containsMatchIn(titleLower) || blockedSpamMarkersRegex.containsMatchIn(badgeLower)) {
            return true
        }
        if (frenchTitlePrefixRegex.containsMatchIn(titleLower) || hasBlockedScript(item.title)) {
            return true
        }
        // Keep dual/multi-audio or titles explicitly carrying Bangla/Hindi/English/Tamil/Telugu/Korean/Japanese
        val hasMainstreamAudioMarker = badgeLower.contains("hindi") || badgeLower.contains("bangla") ||
            badgeLower.contains("bengali") || badgeLower.contains("english") ||
            badgeLower.contains("tamil") || badgeLower.contains("telugu") ||
            badgeLower.contains("dual") || badgeLower.contains("multi") ||
            badgeLower.contains("korean") || badgeLower.contains("japanese") ||
            titleLower.contains("hindi") || titleLower.contains("bangla") ||
            titleLower.contains("bengali") || titleLower.contains("english dub")

        if (countryLower.isNotBlank() && !hasMainstreamAudioMarker) {
            val isMainstreamCountry = countryLower.contains("india") ||
                countryLower.contains("bangladesh") ||
                countryLower.contains("united states") || countryLower.contains("usa") ||
                countryLower.contains("united kingdom") || countryLower.contains("uk") ||
                countryLower.contains("canada") || countryLower.contains("australia") ||
                countryLower.contains("korea") || countryLower.contains("japan") ||
                countryLower.contains("china") || countryLower.contains("hong kong") ||
                countryLower.contains("taiwan") || countryLower.contains("pakistan") ||
                countryLower.contains("nepal") || countryLower.contains("sri lanka") ||
                countryLower.contains("new zealand") || countryLower.contains("ireland")
            if (!isMainstreamCountry && blockedCountryRegex.containsMatchIn(countryLower)) {
                return true
            }
        }
        if (blockedTitleOrGenreRegex.containsMatchIn(genresLower) ||
            blockedTitleOrGenreRegex.containsMatchIn(titleLower) ||
            blockedTitleOrGenreRegex.containsMatchIn(badgeLower)
        ) {
            return true
        }
        return false
    }
}

/**
 * Enforces strict category isolation across Home, Movies, Series, Anime, Dramas, and 18+:
 * - 18+ content is strictly quarantined to the 18+ tab and NEVER leaks into Movies/Series/Home/Anime/Dramas.
 * - Movies excludes web series / episodic shows / shorts.
 * - Series excludes standalone movies.
 * - Anime excludes non-anime & 18+ hentai/ecchi (which stay in 18+).
 */
object CategoryPurityFilter {
    private val seriesTitleRegex = Regex(
        """(?i)\b(s0?\d+|season\s*\d+|ep\s*0?\d+|episode\s*\d+|web\s*series|complete\s*series|mini\s*series|tv\s*series|all\s*episodes)\b"""
    )

    fun isAdultLeak(item: MediaItem): Boolean {
        return AdultContentFilter.isStrictlyAdultItem(item, trustedAdultSource = false)
    }

    fun looksLikeSeries(item: MediaItem): Boolean {
        if (item.mediaType == MediaCategoryType.SERIES || item.mediaType == MediaCategoryType.DRAMA) return true
        if (item.maxSeasonHint > 0 || item.maxEpisodeHint > 1) return true
        val pathLower = item.detailPath.lowercase(java.util.Locale.US)
        if (pathLower.contains("/series/") || pathLower.contains("/tv/") ||
            pathLower.contains("/drama/") || pathLower.contains("/show/")
        ) {
            return true
        }
        return seriesTitleRegex.containsMatchIn(item.title)
    }

    fun looksLikeAnime(item: MediaItem): Boolean {
        if (item.mediaType == MediaCategoryType.ANIME) return true
        val pathLower = item.detailPath.lowercase(java.util.Locale.US)
        if (pathLower.contains("/anime/")) return true
        if (item.genres.any { it.equals("anime", ignoreCase = true) || it.equals("animation", ignoreCase = true) }) {
            return true
        }
        val titleLower = item.title.lowercase(java.util.Locale.US)
        return titleLower.contains("anime") || titleLower.contains("crunchyroll")
    }

    fun filterForCategory(items: List<MediaItem>, category: String): List<MediaItem> {
        val cat = category.trim().lowercase(java.util.Locale.US)
        if (cat in setOf("adult", "18+", "adult18plus")) {
            return items.filter { !AdultContentFilter.isBlockedKidsOrFamily(it) }
        }

        // Strict quarantine: ZERO 18+ items and ZERO Nollywood/foreign spam in any standard category
        val cleanBase = items.filterNot { isAdultLeak(it) || MainstreamRegionFilter.isForeignOrNicheSpam(it) }

        return when (cat) {
            "movies", "movie" -> {
                val pureMovies = cleanBase.filter { item ->
                    !looksLikeSeries(item) &&
                        item.mediaType != MediaCategoryType.ANIME &&
                        item.mediaType != MediaCategoryType.SHORT
                }
                pureMovies.ifEmpty { cleanBase }
            }
            "tv", "series" -> {
                val pureSeries = cleanBase.filter { item ->
                    looksLikeSeries(item) && item.mediaType != MediaCategoryType.SHORT
                }
                pureSeries.ifEmpty { cleanBase.filter { it.mediaType != MediaCategoryType.SHORT } }
            }
            "anime" -> {
                val pureAnime = cleanBase.filter { looksLikeAnime(it) }
                pureAnime.ifEmpty { cleanBase }
            }
            "drama", "dramas", "kdrama", "k-drama" -> {
                val pureDramas = cleanBase.filter { item ->
                    item.mediaType != MediaCategoryType.ANIME && item.mediaType != MediaCategoryType.SHORT
                }
                pureDramas.ifEmpty { cleanBase }
            }
            else -> cleanBase
        }
    }
}

private val DEDUPE_BRACKETS_REGEX = Regex("""\[[^\]]*]|\([^)]*\)""")
private val DEDUPE_SEASON_EXTRACT_REGEX = Regex("""(?i)\b(?:season|s)\s*0*(\d{1,2})\b""")
private val DEDUPE_TRAILING_TAGS_REGEX = Regex(
    """(?i)(?:\s*[-:|/•]\s*|\s+)(hindi\s*dub(?:bed)?|tamil\s*dub(?:bed)?|telugu\s*dub(?:bed)?|bengali\s*dub(?:bed)?|bangla\s*dub(?:bed)?|english\s*dub(?:bed)?|japanese\s*dub(?:bed)?|malayalam\s*dub(?:bed)?|kannada\s*dub(?:bed)?|spanish\s*dub(?:bed)?|dual\s*audio|multi\s*audio|eng\s*dub|hin\s*dub|jpn\s*dub|subbed|dubbed|english\s*sub|eng\s*sub|hindi|tamil|telugu|malayalam|kannada|bengali|bangla|urdu|punjabi|marathi|gujarati|english|japanese|korean|chinese|french|spanish|arabic|camrip|hdtc|hdts|cam|web-dl|webrip|bluray|hdrip|4k|1080p|720p|480p|uncut|unrated|extended|dub|sub)\s*$"""
)
private val DEDUPE_NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")
private val DEDUPE_INLINE_DUB_REGEX = Regex("""\b(dub|dubbed|subbed|english dub|hindi dub|japanese dub)\b""")
private val DEDUPE_SEASON_MARK_REGEXES = Array(100) { n ->
    Regex("""\b(?:s|season)\s*0*$n\b""")
}

/**
 * Canonical title key that strips dub/language/quality/year brackets & suffixes so
 * "Unaccustomed Earth", "Unaccustomed Earth [Hindi]", "Unaccustomed Earth [English Dub]",
 * and "Unaccustomed Earth (2026)" all resolve to the exact same key — while preserving
 * distinct seasons (e.g. "Demon Slayer S1" vs "Demon Slayer S2").
 */
fun MediaItem.canonicalDedupeKey(): String {
    val seasonMatch = DEDUPE_SEASON_EXTRACT_REGEX.find(title)?.groupValues?.getOrNull(1)
    var cleaned = title.trim()
    cleaned = DEDUPE_BRACKETS_REGEX.replace(cleaned, " ").trim()
    repeat(4) {
        val next = DEDUPE_TRAILING_TAGS_REGEX.replace(cleaned, "").trim()
        if (next == cleaned) return@repeat
        cleaned = next
    }
    val base = DEDUPE_NON_ALNUM_REGEX.replace(cleaned.lowercase(java.util.Locale.US), " ").trim()
    val seasonNum = seasonMatch?.toIntOrNull()
    val hasSeasonMark = if (seasonNum != null && seasonNum in 1..99) {
        DEDUPE_SEASON_MARK_REGEXES[seasonNum].containsMatchIn(base)
    } else if (!seasonMatch.isNullOrBlank()) {
        base.contains(" s$seasonMatch ") || base.endsWith(" s$seasonMatch") ||
            base.contains(" season$seasonMatch ") || base.endsWith(" season $seasonMatch")
    } else {
        false
    }
    val withSeason = if (!seasonMatch.isNullOrBlank() && !hasSeasonMark) {
        "$base s$seasonMatch"
    } else {
        base
    }
    return withSeason.ifBlank {
        title.lowercase(java.util.Locale.US).trim().ifBlank { id.lowercase(java.util.Locale.US).trim() }
    }
}

private fun MediaItem.dedupePreferenceScore(): Int {
    val t = title.lowercase(java.util.Locale.US)
    val badge = languageBadge.lowercase(java.util.Locale.US)
    val q = qualityBadge.uppercase(java.util.Locale.US)
    var score = 0
    if (!t.contains("[cam]") && !t.contains("camrip") && !t.contains("hdtc") && !t.contains("hdts")) score += 40
    if (q.contains("4K") || q.contains("2160") || q.contains("UHD")) score += 16
    if (q.contains("1080")) score += 10
    if (backdropUrl.isNotBlank()) score += 8
    if (rating.isNotBlank()) score += 5
    // Prefer original / clean unbracketed title as the single card (dubs appear cleanly inside Details)
    val hasBracketDub = t.contains('[')
    val hasInlineDubTag = DEDUPE_INLINE_DUB_REGEX.containsMatchIn(t)
    if (!hasBracketDub && !hasInlineDubTag) {
        score += 34
    } else if (t.contains("[english]") || t.contains("english dub")) {
        score += 22
    } else if (t.contains("[hindi]") || t.contains("[bengali]") || t.contains("[bangla]") || t.contains("[dual")) {
        score += 20
    } else if (t.contains("[tamil]") || t.contains("[telugu]") || t.contains("[malayalam]") || t.contains("[kannada]")) {
        score += 2
    } else {
        score += 4
    }
    if (badge.contains("hindi") || badge.contains("bengali") || badge.contains("bangla") || badge.contains("dual") || badge.contains("english")) {
        score += 6
    }
    return score
}

private fun normalizedPosterDedupeKey(posterUrl: String): String {
    val clean = posterUrl.substringBefore('?').trim().lowercase(java.util.Locale.US)
    if (clean.length < 16) return ""
    val fileName = clean.substringAfterLast('/')
    return if (fileName.length >= 12) fileName else clean
}

/**
 * Collapses duplicate dub/source entries (e.g. MovieBox Original + [Hindi] + [Tamil] + [Telugu])
 * into a single best-quality card while preserving the original first-seen order.
 */
fun List<MediaItem>.deduplicateByCanonicalTitle(): List<MediaItem> {
    if (size <= 1) return this
    val orderKeys = ArrayList<String>(size)
    val bestByKey = LinkedHashMap<String, MediaItem>(size)
    val bestScoreByKey = HashMap<String, Int>(size)
    val posterToKey = HashMap<String, String>(size)

    for (item in this) {
        val titleKey = item.canonicalDedupeKey()
        val posterKey = normalizedPosterDedupeKey(item.posterUrl)
        val matchedKey = when {
            bestByKey.containsKey(titleKey) -> titleKey
            posterKey.isNotEmpty() && posterToKey.containsKey(posterKey) -> posterToKey.getValue(posterKey)
            else -> titleKey
        }
        val existing = bestByKey[matchedKey]
        if (existing == null) {
            val score = item.dedupePreferenceScore()
            orderKeys.add(matchedKey)
            bestByKey[matchedKey] = item
            bestScoreByKey[matchedKey] = score
            if (posterKey.isNotEmpty()) posterToKey[posterKey] = matchedKey
        } else {
            val score = item.dedupePreferenceScore()
            if (score > (bestScoreByKey[matchedKey] ?: 0)) {
                bestByKey[matchedKey] = item
                bestScoreByKey[matchedKey] = score
            }
        }
    }
    return orderKeys.mapNotNull { bestByKey[it] }
}

@Immutable
data class HomeSection(
    val id: String,
    val title: String,
    val items: List<MediaItem>,
    val categoryPath: String = "",
    val isRanked: Boolean = false,
    val isUpcoming: Boolean = false
)

@Immutable
data class SportsMatch(
    val id: String,
    val league: String,
    val homeTeam: String,
    val awayTeam: String,
    val homeLogo: String = "",
    val awayLogo: String = "",
    val scoreText: String = "",
    val statusText: String = "",
    val startTime: String = "",
    val isLive: Boolean = false,
    val streamUrl: String = "",
    val streamOptions: List<StreamOption> = emptyList(),
    val detailUrl: String = ""
)

@Immutable
data class HomeFeed(
    val banners: List<MediaItem> = emptyList(),
    val sections: List<HomeSection> = emptyList(),
    val sportsMatches: List<SportsMatch> = emptyList(),
    val upcomingItems: List<MediaItem> = emptyList(),
    val trendingItems: List<MediaItem> = emptyList()
)

@Immutable
data class SeasonInfo(
    val seasonNumber: Int,
    val title: String,
    val episodes: List<EpisodeInfo>
)

@Immutable
data class EpisodeInfo(
    val season: Int,
    val episode: Int,
    val title: String,
    val thumbnailUrl: String = "",
    val durationText: String = ""
)

@Immutable
data class StreamOption(
    val id: String,
    val label: String,
    val quality: String,
    val url: String,
    val format: String = "",
    val audioLanguage: String = "",
    val sizeText: String = "",
    val headers: Map<String, String> = emptyMap()
)

@Immutable
data class CaptionTrack(
    val id: String,
    val language: String,
    val label: String,
    val url: String
)

@Immutable
data class CommentItem(
    val id: String,
    val author: String,
    val avatarUrl: String = "",
    val text: String,
    val timeText: String = "",
    val likes: Int = 0,
    val likesText: String = ""
)

@Immutable
data class CastMember(
    val id: String,
    val name: String,
    val role: String = "",
    val avatarUrl: String = ""
)

@Immutable
data class StaffDetail(
    val member: CastMember,
    val bio: String = "",
    val works: List<MediaItem> = emptyList()
)

@Immutable
data class DubOption(
    val subjectId: String,
    val label: String,
    val languageCode: String = "",
    val detailPath: String = "",
    val isCurrent: Boolean = false
)

@Immutable
data class MediaDetail(
    val item: MediaItem,
    val synopsis: String = "",
    val durationText: String = "",
    val uploadedBy: String = "",
    val resourceTitle: String = "",
    val seasonCount: Int = 0,
    val seasons: List<SeasonInfo> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    val audioLanguages: List<String> = emptyList(),
    val dubs: List<DubOption> = emptyList(),
    val streams: List<StreamOption> = emptyList(),
    val captions: List<CaptionTrack> = emptyList(),
    val related: List<MediaItem> = emptyList(),
    val comments: List<CommentItem> = emptyList(),
    val totalCommentsCount: Int = 0
)

@Immutable
data class ReelItem(
    val id: String,
    val title: String,
    val description: String = "",
    val videoUrl: String,
    val posterUrl: String = "",
    val subjectId: String = "",
    val source: String = "moviebox",
    val category: String = "Reel",
    val durationText: String = "",
    val likesText: String = ""
)

@Immutable
data class CategoryChip(
    val id: String,
    val name: String,
    val path: String,
    val group: String = "Collections",
    val imageUrl: String = ""
)

data class FilterOptions(
    val genres: List<String> = listOf("Action", "Drama", "Anime", "Sci-Fi", "Thriller", "Comedy", "Romance", "Horror", "Adventure"),
    val years: List<String> = listOf("2026", "2025", "2024", "2023", "2022", "2021", "2020"),
    val categories: List<Pair<String, String>> = listOf(
        "movies" to "Movies",
        "tv" to "TV Series",
        "anime" to "Anime",
        "drama" to "Dramas"
    ),
    val platforms: List<Pair<String, String>> = listOf(
        "chorki" to "Chorki",
        "hoichoi" to "Hoichoi",
        "bongo" to "Bongo",
        "netflix" to "Netflix",
        "prime" to "Prime Video",
        "disney" to "Disney+",
        "zee5" to "ZEE5",
        "sonyliv" to "SonyLIV",
        "jiocinema" to "JioCinema",
        "hotstar" to "Hotstar",
        "appletv" to "Apple TV+",
        "max" to "Max",
        "hulu" to "Hulu",
        "viu" to "Viu",
        "crunchyroll" to "Crunchyroll",
        "paramount" to "Paramount+",
        "showmax" to "Showmax"
    )
)

data class ApiStatusInfo(
    val isOnline: Boolean,
    val statusText: String,
    val version: String = "",
    val latencyMs: Long = 0L
)
