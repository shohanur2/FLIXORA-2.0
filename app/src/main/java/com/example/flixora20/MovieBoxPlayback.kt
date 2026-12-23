package com.example.flixora20

import android.net.Uri
import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Brush
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.Intent
import android.app.DownloadManager
import android.os.Environment
import android.widget.Toast
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import android.app.PictureInPictureParams
import android.os.Build
import android.content.res.Configuration
import android.content.pm.ActivityInfo
import android.app.Activity
import android.os.SystemClock
import android.media.AudioManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.flixora20.data.FlixoraMediaItem
import com.example.flixora20.data.SparkBoxCoreRepository
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

private val PlayerRoboto = FontFamily(Font(R.font.roboto_variable, FontWeight.Normal))
private const val PLAYER_ERROR_MESSAGE = "FLIXORA\nWe couldn't load this video right now.\nPlease try again in a moment."

private val PlayerBackground = Color(0xFF080808)

private fun detailsArtworkGradient(bitmap: Bitmap): List<Color> {
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0L
    val stepX = (bitmap.width / 32).coerceAtLeast(1)
    val stepY = (bitmap.height / 32).coerceAtLeast(1)
    for (y in 0 until bitmap.height step stepY) {
        for (x in 0 until bitmap.width step stepX) {
            val pixel = bitmap.getPixel(x, y)
            val alpha = android.graphics.Color.alpha(pixel)
            val r = android.graphics.Color.red(pixel)
            val g = android.graphics.Color.green(pixel)
            val b = android.graphics.Color.blue(pixel)
            val brightness = (r + g + b) / 3
            if (alpha > 160 && brightness in 12..245) {
                red += r
                green += g
                blue += b
                count++
            }
        }
    }
    if (count == 0L) return listOf(PlayerBackground, PlayerBackground, PlayerBackground)
    val r = (red.toFloat() / count / 255f).coerceIn(0f, 1f)
    val g = (green.toFloat() / count / 255f).coerceIn(0f, 1f)
    val b = (blue.toFloat() / count / 255f).coerceIn(0f, 1f)
    fun shade(factor: Float) = Color(
        red = (r * factor).coerceIn(0f, 1f),
        green = (g * factor).coerceIn(0f, 1f),
        blue = (b * factor).coerceIn(0f, 1f),
        alpha = 1f
    )
    return listOf(shade(0.72f), shade(0.43f), shade(0.19f))
}
private val PlayerPanel = Color(0xFF191919)
private val PlayerText = Color.White
private val PlayerMuted = Color(0xFF9A9A9A)

internal data class PlayerStream(
    val label: String,
    val url: String,
    val kind: String,
    val headers: Map<String, String>,
    val language: String = "",
    val quality: String = ""
)

internal data class PlayerSubtitle(val label: String, val url: String, val language: String = "")
/**
 * Holds one already-prepared Original player while the user is on the details
 * screen. The player screen consumes it only when the exact episode and URL match.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private object FlixoraPreparedPlayback {
    private data class Entry(
        val itemId: String,
        val season: Int,
        val episode: Int,
        val url: String,
        val player: ExoPlayer
    )

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var entry: Entry? = null
    private var expiry: Runnable? = null

    @Synchronized
    fun prepare(context: Context, itemId: String, season: Int, episode: Int, stream: PlayerStream) {
        val current = entry
        if (current != null && current.itemId == itemId &&
            current.season == season && current.episode == episode && current.url == stream.url
        ) return

        expiry?.let(handler::removeCallbacks)
        entry?.player?.release()
        entry = null

        runCatching {
            val httpFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(stream.headers)
            val dataSourceFactory = DefaultDataSource.Factory(context.applicationContext, httpFactory)
            val nextPlayer = ExoPlayer.Builder(context.applicationContext)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
            val mediaBuilder = MediaItem.Builder().setUri(Uri.parse(stream.url))
            when {
                stream.kind.equals("hls", true) || stream.url.substringBefore("?").endsWith(".m3u8", true) ->
                    mediaBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                stream.kind.equals("dash", true) ->
                    mediaBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
                stream.kind.equals("mp4", true) ->
                    mediaBuilder.setMimeType(MimeTypes.VIDEO_MP4)
            }
            nextPlayer.setMediaItem(mediaBuilder.build())
            nextPlayer.playWhenReady = false
            nextPlayer.prepare()
            val prepared = Entry(itemId, season, episode, stream.url, nextPlayer)
            entry = prepared
            val releaseTask = Runnable {
                synchronized(this) {
                    if (entry === prepared) {
                        entry = null
                        expiry = null
                        prepared.player.release()
                    }
                }
            }
            expiry = releaseTask
            handler.postDelayed(releaseTask, 90_000L)
        }.onFailure {
            android.util.Log.w("FLIXORA_PLAYER", "Background player preparation failed", it)
        }
    }

    @Synchronized
    fun take(itemId: String, season: Int, episode: Int, stream: PlayerStream): ExoPlayer? {
        val current = entry ?: return null
        if (current.itemId != itemId || current.season != season ||
            current.episode != episode || current.url != stream.url
        ) return null
        expiry?.let(handler::removeCallbacks)
        expiry = null
        entry = null
        return current.player
    }
}


private fun playerSubtitleCacheFile(context: Context, itemId: String, season: Int, episode: Int): File {
    val folder = File(context.filesDir, "flixora_subtitle_cache").apply { mkdirs() }
    return File(folder, itemId.hashCode().toString() + "_" + season + "_" + episode + ".srt")
}

private fun savePlayerSubtitleCache(context: Context, itemId: String, season: Int, episode: Int, document: FlixoraSubtitleDocument) {
    val file = playerSubtitleCacheFile(context, itemId, season, episode)
    file.writeText(document.toSrtText(), Charsets.UTF_8)
    File(file.parentFile, file.nameWithoutExtension + ".lang").writeText(document.language.ifBlank { "und" }, Charsets.UTF_8)
}


private fun playerDownloadQualityHeight(stream: PlayerStream): Int? {
    val source = "${stream.quality} ${stream.label} ${stream.url}"
    return Regex("(?i)(?:^|[^0-9])(480|720|1080)\\s*p?(?:[^0-9]|$)").find(source)?.groupValues?.get(1)?.toIntOrNull()
}

private fun playerDownloadQualityMatches(stream: PlayerStream, quality: String): Boolean {
    val target = Regex("(480|720|1080)", RegexOption.IGNORE_CASE).find(quality)?.groupValues?.get(1)?.toIntOrNull() ?: return false
    return if (stream.url.substringBefore("?").endsWith(".m3u8", true)) true else playerDownloadQualityHeight(stream) == target
}

private fun parsePlayerStreams(result: JSONObject): List<PlayerStream> {
    val rawLinks = result.optJSONArray("links") ?: return emptyList()
    return buildList {
        for (i in 0 until rawLinks.length()) {
            val link = rawLinks.optJSONObject(i) ?: continue
            val url = link.optString("url")
            if (!url.startsWith("https://") && !url.startsWith("http://")) continue
            val rawHeaders = link.optJSONObject("headers")
            val headers = buildMap {
                if (rawHeaders != null) {
                    val keys = rawHeaders.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        put(key, rawHeaders.optString(key))
                    }
                }
            }
            val label = link.optString("label")
            val labelQuality = label.split(" · ").drop(1).joinToString(" · ").trim()
            // MovieBox responses use several different shapes for audio metadata.
            // Read explicit language/audio fields first, then inspect nested track
            // objects and descriptive labels without mistaking quality/format for language.
            val languageKeys = listOf(
                "language", "audioLanguage", "audio_language", "audioLang", "audio_lang",
                "lang", "langName", "lang_name", "languageName", "language_name",
                "languageCode", "language_code", "langCode", "lang_code",
                "dub", "dubLanguage", "dub_language", "audioTrack", "audio_track",
                "trackLanguage", "track_language", "locale", "srclang"
            )
            // Provider metadata is not consistent: language can be nested several
            // levels deep (for example audio.track.language or audio[0].lang).
            // Walk language-related fields recursively instead of assuming one shape.
            fun readLanguageValue(value: Any?): List<String> = when (value) {
                is JSONObject -> {
                    val found = mutableListOf<String>()
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val child = value.opt(key)
                        if (key.contains(Regex("(?i)(lang|locale|iso.?639|dub|audio.?track|track.?lang)"))) {
                            found += readLanguageValue(child)
                        } else if (child is JSONObject || child is JSONArray) {
                            found += readLanguageValue(child)
                        }
                    }
                    found
                }
                is JSONArray -> buildList {
                    for (index in 0 until value.length()) addAll(readLanguageValue(value.opt(index)))
                }
                null -> emptyList()
                else -> value.toString().trim().takeIf { it.isNotBlank() && it != "null" }?.let(::listOf).orEmpty()
            }
            val metadataCandidates = languageKeys
                .filter { link.has(it) }
                .flatMap { key -> readLanguageValue(link.opt(key)) } +
                readLanguageValue(link)
            val descriptiveCandidates = listOf("name", "title", "trackName", "track_name", "audio", "label", "source")
                .filter { link.has(it) }
                .flatMap { key -> readLanguageValue(link.opt(key)) }
            val metadataLanguage = (metadataCandidates + descriptiveCandidates)
                .firstOrNull { playerLanguageName(it) != "Unknown language" }.orEmpty()
            val labelLanguage = label.split(Regex("[·•|]")).firstOrNull().orEmpty().trim()
            val urlLanguage = runCatching {
                val uri = Uri.parse(url)
                listOf("language", "lang", "audio_language", "audioLang", "lang_code")
                    .firstNotNullOfOrNull { key -> uri.getQueryParameter(key)?.takeIf { playerLanguageName(it) != "Unknown language" } }
                    .orEmpty()
            }.getOrDefault("")
            val metadataQuality = listOf("quality", "resolution", "definition", "videoQuality")
                .firstNotNullOfOrNull { key ->
                    link.optString(key).takeIf { it.isNotBlank() && it != "null" }
                }.orEmpty()
            add(
                PlayerStream(
                    label = label,
                    url = url,
                    kind = link.optString("kind"),
                    headers = headers,
                    language = when {
                        metadataLanguage.isNotBlank() -> metadataLanguage
                        playerLanguageName(labelLanguage) != "Unknown language" -> labelLanguage
                        urlLanguage.isNotBlank() -> urlLanguage
                        else -> ""
                    },
                    quality = metadataQuality.ifBlank { labelQuality }
                )
            )
        }
    }
}

private fun parsePlayerSubtitles(result: JSONObject): List<PlayerSubtitle> {
    val rawSubs = result.optJSONArray("subtitles") ?: return emptyList()
    return buildList {
        for (i in 0 until rawSubs.length()) {
            val subtitle = rawSubs.optJSONObject(i) ?: continue
            val url = subtitle.optString("url")
            if (!url.startsWith("http")) continue

            // MovieBox subtitle entries may carry the language separately from
            // the display label. Prefer structured language metadata over labels
            // such as "Audio", "aduio", or generic track names.
            val metadataLanguage = listOf(
                "language", "lang", "languageName", "language_name",
                "languageCode", "language_code", "langCode", "lang_code",
                "srclang", "iso639", "iso639_1"
            ).firstNotNullOfOrNull { key ->
                when (val value = subtitle.opt(key)) {
                    is JSONObject -> listOf("name", "label", "code", "iso639")
                        .firstNotNullOfOrNull { nestedKey ->
                            value.optString(nestedKey).takeIf { it.isNotBlank() && it != "null" }
                        }
                    null -> null
                    else -> value.toString().trim().takeIf { it.isNotBlank() && it != "null" }
                }
            }.orEmpty()
            val rawLabel = subtitle.optString("label").takeUnless { it == "null" }.orEmpty()
            val language = listOf(metadataLanguage, rawLabel).firstNotNullOfOrNull { candidate ->
                playerLanguageName(candidate).takeIf { it != "Unknown language" }
            }.orEmpty()
            val label = rawLabel.ifBlank { language.ifBlank { url } }
            add(PlayerSubtitle(label, url, language))
        }
    }
}

@Composable
fun MovieBoxDetailsScreen(
    item: FlixoraMediaItem,
    onBack: () -> Unit,
    onPlay: () -> Unit
) {
    var detail by remember(item.id) { mutableStateOf<JSONObject?>(null) }
    var loading by remember(item.id) { mutableStateOf(true) }
    val context = LocalContext.current
    val artworkUrl = item.backdrop.ifBlank { item.cover }
    var artworkPalette by remember(item.id) {
        mutableStateOf(listOf(PlayerBackground, PlayerBackground, PlayerBackground))
    }
    val gradientTop by animateColorAsState(artworkPalette[0], animationSpec = tween(900), label = "detailsGradientTop")
    val gradientMiddle by animateColorAsState(artworkPalette[1], animationSpec = tween(900), label = "detailsGradientMiddle")
    val gradientBottom by animateColorAsState(artworkPalette[2], animationSpec = tween(900), label = "detailsGradientBottom")
    LaunchedEffect(item.id, artworkUrl) {
        artworkPalette = listOf(PlayerBackground, PlayerBackground, PlayerBackground)
        if (artworkUrl.isNotBlank()) {
            val sampled = runCatching {
                val request = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .allowHardware(false)
                    .build()
                val drawable = context.imageLoader.execute(request).drawable
                    ?: throw IllegalStateException("Artwork image unavailable")
                val bitmap = drawable.toBitmap(width = 64, height = 64, config = Bitmap.Config.ARGB_8888)
                withContext(Dispatchers.Default) { detailsArtworkGradient(bitmap) }
            }.getOrNull()
            if (sampled != null) artworkPalette = sampled
        }
    }
    LaunchedEffect(item.id) {
        loading = true
        SparkBoxCoreRepository.prewarmPlayback(item)
        detail = runCatching { SparkBoxCoreRepository.detailRich(item) }.getOrNull()
        loading = false

        // Prepare the first/resume episode in the background while the details
        // page is visible, so Watch Now can attach a ready ExoPlayer immediately.
        runCatching {
            val saved = FlixoraWatchHistory.find(context, item.id)
            val playbackDetail = SparkBoxCoreRepository.playDetail(item)
            // Fetch season metadata concurrently; never make the first stream wait
            // for the season list before preparing the player.
            val seasonsRequest = if (item.isSeries) async {
                SparkBoxCoreRepository.seasons(item.id)
            } else null
            var season = if (item.isSeries) saved?.season?.takeIf { it > 0 } ?: 1 else 0
            var episode = if (item.isSeries) saved?.episode?.takeIf { it > 0 } ?: 1 else 0

            suspend fun prepareEpisode(targetSeason: Int, targetEpisode: Int) {
                val result = SparkBoxCoreRepository.streamsFast(
                    playbackDetail, targetSeason, targetEpisode, item.isSeries
                )
                val available = parsePlayerStreams(result)
                val stream = available.firstOrNull {
                    it.language.equals("Original", ignoreCase = true)
                } ?: available.firstOrNull()
                if (stream != null) {
                    FlixoraPreparedPlayback.prepare(
                        context, item.id, targetSeason, targetEpisode, stream
                    )
                }
            }

            // Prime the saved/default episode immediately, while seasons resolve
            // in parallel. If metadata corrects the episode, replace the prewarm.
            prepareEpisode(season, episode)
            if (seasonsRequest != null) {
                val seasonRequest = seasonsRequest.await()
                val matching = (0 until seasonRequest.length()).mapNotNull { index ->
                    seasonRequest.optJSONObject(index)
                }
                val target = matching.firstOrNull { it.optInt("se") == season }
                    ?: matching.firstOrNull()
                if (target != null) {
                    val correctedSeason = target.optInt("se", season)
                    val episodes = target.optJSONArray("episodes")
                    val episodeNumbers = if (episodes == null) emptyList() else
                        (0 until episodes.length()).map { episodes.optInt(it) }.filter { it > 0 }
                    val correctedEpisode = if (episodeNumbers.isNotEmpty() && episode !in episodeNumbers) {
                        episodeNumbers.first()
                    } else episode
                    if (correctedSeason != season || correctedEpisode != episode) {
                        season = correctedSeason
                        episode = correctedEpisode
                        prepareEpisode(season, episode)
                    }
                }
            }
        }.onFailure {
            android.util.Log.w("FLIXORA_PLAYER", "Details-page player prewarm unavailable", it)
        }
    }
    val richItem = detail?.optJSONObject("item")
    val description = richItem?.optString("description")
        ?.takeIf { !it.isNullOrBlank() } ?: item.description

    Column(
        modifier = Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(gradientTop, gradientMiddle, gradientBottom)))
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(52.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "‹  Back",
                color = PlayerText,
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            )
            Spacer(Modifier.weight(1f))
            Text("FLIXORA", color = PlayerText, fontWeight = FontWeight.Bold, fontFamily = PlayerRoboto, modifier = Modifier.padding(end = 4.dp))
        }
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .background(PlayerPanel),
            contentAlignment = Alignment.Center
        ) {
            coil.compose.AsyncImage(
                model = item.backdrop.ifBlank { item.cover },
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop
            )
        }
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(item.title, color = PlayerText, fontSize = 23.sp, fontWeight = FontWeight.Bold, fontFamily = PlayerRoboto)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.year, color = PlayerMuted, fontSize = 12.sp, fontFamily = PlayerRoboto)
                item.rating.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.width(8.dp))
                    FlixoraGoldenRating(it, 12.sp)
                }
                Spacer(Modifier.width(8.dp))
                Text(if (item.isSeries) "Series" else "Movie", color = PlayerMuted, fontSize = 12.sp, fontFamily = PlayerRoboto)
            }
            Spacer(Modifier.height(16.dp))
            // Keep the primary action above long descriptions so it is immediately
            // reachable for every content type, including long Bangla drama synopses.
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(Color.White).clickable(onClick = onPlay).padding(15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("▶  Watch Now", color = PlayerBackground, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(18.dp))
            Text(
                description.ifBlank { if (loading) "Loading details…" else "No description available." },
                color = PlayerMuted,
                fontSize = 14.sp
            )
            if (detail?.optJSONArray("dubs")?.length()?.let { it > 0 } == true) {
                Spacer(Modifier.height(16.dp))
                Text("Available audio versions", color = PlayerText, fontWeight = FontWeight.SemiBold)
                val dubs = detail?.optJSONArray("dubs")
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (dubs != null) for (i in 0 until dubs.length()) {
                        val dub = dubs.optJSONObject(i) ?: continue
                        Text(
                            dub.optString("name"),
                            color = PlayerText,
                            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(PlayerPanel).padding(horizontal = 12.dp, vertical = 8.dp),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun MovieBoxPlayerScreen(item: FlixoraMediaItem, onBack: () -> Unit, onItemClick: (FlixoraMediaItem) -> Unit, isOnline: Boolean, onPlaybackProgress: (FlixoraMediaItem, Long, Long, Int, Int) -> Unit = { _, _, _, _, _ -> }, existingSession: FlixoraMiniPlayerSession? = null, onRestoreConsumed: () -> Unit = {}, onMinimize: (FlixoraMiniPlayerSession) -> Unit = {}, onOpenDownloads: () -> Unit = {}, offlineFilePath: String? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedWatchRecord = remember(context, item.id) { FlixoraWatchHistory.find(context, item.id) }
    var streams by remember(item.id, offlineFilePath) { mutableStateOf(existingSession?.streams ?: emptyList()) }
    var subtitles by remember(item.id) { mutableStateOf(existingSession?.subtitles ?: emptyList()) }
    var seasons by remember(item.id) { mutableStateOf(existingSession?.seasons ?: emptyList()) }
    val savedSeason = savedWatchRecord?.season?.takeIf { it > 0 } ?: 1
    val savedEpisode = savedWatchRecord?.episode?.takeIf { it > 0 } ?: 1
    var selectedSeason by remember(item.id) { mutableStateOf(existingSession?.selectedSeason ?: savedSeason) }
    var selectedEpisode by remember(item.id) { mutableStateOf(existingSession?.selectedEpisode ?: savedEpisode) }
    var activePlaybackSeason by remember(item.id) { mutableStateOf(existingSession?.selectedSeason ?: savedSeason) }
    var activePlaybackEpisode by remember(item.id) { mutableStateOf(existingSession?.selectedEpisode ?: savedEpisode) }
    var selectedStream by remember(item.id, offlineFilePath) {
        mutableStateOf(
            existingSession?.selectedStream ?: offlineFilePath?.let { path ->
                val extension = path.substringAfterLast('.', "").lowercase()
                PlayerStream(
                    label = "Downloaded",
                    url = Uri.fromFile(java.io.File(path)).toString(),
                    kind = if (extension == "m3u8") "hls" else "mp4",
                    headers = emptyMap(),
                    language = "Original",
                    quality = "Offline"
                )
            }
        )
    }
    var streamRevision by remember(item.id) { mutableStateOf(existingSession?.streamRevision ?: 0) }
    var playbackDetail by remember(item.id) { mutableStateOf(existingSession?.playbackDetail) }
    var resolveRequestToken by remember(item.id) { mutableStateOf(0) }
    var player by remember(item.id) { mutableStateOf(existingSession?.player) }
    val audioBoostController = remember(context) { PlayerSystemVolumeController(context) }
    DisposableEffect(audioBoostController) {
        onDispose { audioBoostController?.release() }
    }
    val hasRestoredPlayer = remember(item.id) { existingSession != null }
    var preservePlayerOnDispose by remember(item.id) { mutableStateOf(false) }
    var loading by remember(item.id, offlineFilePath) { mutableStateOf(existingSession == null && offlineFilePath == null) }
    var error by remember(item.id) { mutableStateOf<String?>(null) }
    var playbackNetworkMessage by remember(item.id) { mutableStateOf<String?>(null) }
    val latestIsOnline = rememberUpdatedState(isOnline)
    val latestStreams = rememberUpdatedState(streams)
    val latestSelectedStream = rememberUpdatedState(selectedStream)
    var playbackPosition by remember(item.id) {
        mutableStateOf(
            existingSession?.player?.currentPosition
                ?: FlixoraEpisodeResume.find(context, item.id, selectedSeason, selectedEpisode)
                    .takeIf { it > 0L }
                ?: savedWatchRecord?.takeIf {
                    val episodic = item.isSeries || item.subjectType == 2 || item.subjectType == 6
                    !episodic || (it.season > 0 && it.episode > 0)
                }?.positionMs
                ?: 0L
        )
    }
    var isScrubbing by remember(item.id) { mutableStateOf(false) }
    var scrubPosition by remember(item.id) { mutableStateOf(playbackPosition) }
    var pendingSeekPosition by remember(item.id) { mutableStateOf<Long?>(null) }
    var pendingSeekStartedAt by remember(item.id) { mutableStateOf(0L) }
    var playbackRecoveryAttempts by remember(item.id) { mutableStateOf(0) }
    var failedStreamUrls by remember(item.id) { mutableStateOf<Set<String>>(emptySet()) }
    var playbackDuration by remember(item.id) { mutableStateOf(0L) }
    var playing by remember(item.id) { mutableStateOf(true) }
    var recommendedItems by remember(item.id) { mutableStateOf<List<FlixoraMediaItem>>(emptyList()) }
    var genreRecommendationRows by remember(item.id) { mutableStateOf<List<Pair<String, List<FlixoraMediaItem>>>>(emptyList()) }
    var recommendationsLoading by remember(item.id) { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val playerContentHorizontalPadding = when {
        configuration.screenWidthDp < 360 -> 12.dp
        configuration.screenWidthDp >= 600 -> 24.dp
        else -> 16.dp
    }
    val playerContentTitleSize = when {
        configuration.screenWidthDp < 360 -> 18.sp
        configuration.screenWidthDp < 400 -> 20.sp
        else -> 21.sp
    }
    val playerOverlayTitleSize = when {
        configuration.screenWidthDp < 360 -> 12.sp
        configuration.screenWidthDp < 400 -> 13.sp
        else -> 14.sp
    }
    val activity = context as? Activity
    val requestPlayerSeek: (Long) -> Unit = { requested ->
        val active = player
        val duration = active?.duration?.takeIf { it > 0L } ?: playbackDuration
        val target = if (duration > 0L) requested.coerceIn(0L, duration) else requested.coerceAtLeast(0L)
        pendingSeekPosition = target
        pendingSeekStartedAt = android.os.SystemClock.elapsedRealtime()
        playbackPosition = target
        scrubPosition = target
        active?.seekTo(target)
    }

    LaunchedEffect(existingSession) {
        if (existingSession != null) onRestoreConsumed()
    }

    LaunchedEffect(player, item.id, activePlaybackSeason, activePlaybackEpisode) {
        // Do not keep a polling coroutine alive when no player is attached.
        val currentPlayer = player ?: return@LaunchedEffect
        val hostActivity = activity as? MainActivity
        hostActivity?.setActivePlayer(currentPlayer)
        if (hostActivity?.shouldStartPlayback() == false) {
            currentPlayer.pause()
        }
        var lastHistoryWriteAt = 0L
        var wasPlaying = currentPlayer.isPlaying
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            val actualPosition = currentPlayer.currentPosition.coerceAtLeast(0L)
            val now = android.os.SystemClock.elapsedRealtime()
            val pending = pendingSeekPosition
            if (pending != null) {
                val difference = kotlin.math.abs(actualPosition - pending)
                if (difference <= 2_500L || now - pendingSeekStartedAt >= 6_000L) {
                    pendingSeekPosition = null
                    playbackPosition = actualPosition
                } else {
                    playbackPosition = pending
                }
            } else if (!isScrubbing) {
                playbackPosition = actualPosition
            }
            playbackDuration = currentPlayer.duration.takeIf { it > 0L } ?: 0L
            val isNowPlaying = currentPlayer.isPlaying
            playing = isNowPlaying
            // Persist progress every five seconds while playing, and once when
            // playback pauses. Avoid rewriting watch history on every UI tick.
            if (playbackDuration > 0L &&
                ((isNowPlaying && now - lastHistoryWriteAt >= 5_000L) ||
                    (wasPlaying && !isNowPlaying))
            ) {
                onPlaybackProgress(item, playbackPosition, playbackDuration, activePlaybackSeason, activePlaybackEpisode)
                FlixoraEpisodeResume.update(context, item.id, activePlaybackSeason, activePlaybackEpisode, playbackPosition, playbackDuration)
                lastHistoryWriteAt = now
            }
            wasPlaying = isNowPlaying
            // A one-second UI/progress refresh is sufficient for the seekbar;
            // when paused, back off further to reduce idle work and recompositions.
            kotlinx.coroutines.delay(if (isNowPlaying) 1_000L else 2_000L)
        }
    }

    suspend fun resolve(season: Int, episode: Int, preservePosition: Boolean = false) {
        val requestToken = resolveRequestToken + 1
        resolveRequestToken = requestToken
        failedStreamUrls = emptySet()
        playbackRecoveryAttempts = 0
        loading = true
        error = null
        player?.let { previousPlayer ->
            val previousPosition = previousPlayer.currentPosition.coerceAtLeast(0L)
            val previousDuration = previousPlayer.duration.coerceAtLeast(0L)
            if (previousDuration > 0L) FlixoraEpisodeResume.update(context, item.id, activePlaybackSeason, activePlaybackEpisode, previousPosition, previousDuration)
            previousPlayer.pause()
            player = null
        }
        if (!preservePosition) {
            playbackPosition = FlixoraEpisodeResume.find(context, item.id, season, episode)
            pendingSeekPosition = null
            pendingSeekStartedAt = 0L
        }
        try {
            val detail = playbackDetail
                ?: SparkBoxCoreRepository.playDetail(item).also { playbackDetail = it }
            val fastResult = try {
                SparkBoxCoreRepository.streamsFast(detail, season, episode, item.isSeries)
            } catch (firstFailure: Exception) {
                android.util.Log.w(
                    "FLIXORA_PLAYER",
                    "Fast Original stream request failed; refreshing once",
                    firstFailure
                )
                SparkBoxCoreRepository.streamsFast(
                    detail, season, episode, item.isSeries, forceRefresh = true
                )
            }
            if (requestToken != resolveRequestToken) return

            val fastStreams = parsePlayerStreams(fastResult)
            if (fastStreams.isEmpty()) {
                throw IllegalStateException("MovieBox returned no playable Original stream.")
            }
            val fastSubtitles = parsePlayerSubtitles(fastResult)
            streams = fastStreams
            subtitles = fastSubtitles
            selectedStream = fastStreams.firstOrNull {
                it.language.equals("Original", ignoreCase = true)
            } ?: fastStreams.first()
            activePlaybackSeason = season
            activePlaybackEpisode = episode
            streamRevision += 1
            loading = false

            // Build 1685 starts the Original video first. Full dub, quality and
            // external-caption discovery runs only after the first stream is ready.
            val subtitleRequestRevision = streamRevision
            scope.launch {
                val fullResult = runCatching {
                    SparkBoxCoreRepository.streams(detail, season, episode, item.isSeries)
                }.getOrNull() ?: return@launch
                if (requestToken != resolveRequestToken) return@launch

                val enrichedStreams = parsePlayerStreams(fullResult)
                val activeUrl = selectedStream?.url
                if (enrichedStreams.isNotEmpty()) {
                    streams = if (activeUrl != null && enrichedStreams.none { it.url == activeUrl }) {
                        listOfNotNull(selectedStream) + enrichedStreams
                    } else {
                        enrichedStreams
                    }
                }

                val enrichedSubtitles = parsePlayerSubtitles(fullResult)
                val subtitleSource = enrichedSubtitles.ifEmpty { fastSubtitles }
                subtitles = subtitleSource
                val hasNativeBangla = subtitleSource.any {
                    playerLanguageName(it.language.ifBlank { it.label }) == "Bangla"
                }
                if (!hasNativeBangla) {
                    val additionalBangla = BanglaSubtitleRepository.findForPlayback(
                        context = context,
                        title = item.title,
                        year = item.year,
                        isSeries = item.isSeries,
                        season = season,
                        episode = episode
                    ).map { PlayerSubtitle(it.label, it.url, "bn") }
                    if (additionalBangla.isNotEmpty() &&
                        requestToken == resolveRequestToken &&
                        streamRevision == subtitleRequestRevision &&
                        selectedSeason == season && selectedEpisode == episode
                    ) {
                        subtitles = subtitleSource + additionalBangla
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("FLIXORA_PLAYER", "Fast stream resolution failed", e)
            if (requestToken == resolveRequestToken) error = PLAYER_ERROR_MESSAGE
        } finally {
            if (requestToken == resolveRequestToken) loading = false
        }
    }

    suspend fun loadRecommendations() {
        if (recommendationsLoading) return
        recommendationsLoading = true
        try {
            fun visible(items: List<FlixoraMediaItem>) = items.asSequence()
                .filter { it.id.isNotBlank() && it.id != item.id && (it.cover.isNotBlank() || it.backdrop.isNotBlank()) }
                .distinctBy { it.id }
                .take(90)
                .toList()

            // Use the currently playing title's genres as the recommendation signal.
            val genres = item.genre.split(',', '/', '|', '&')
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
            val genreQuery = genres.joinToString(" ").ifBlank { item.genre.trim() }
            val genreResults = if (genreQuery.isNotBlank()) {
                runCatching { SparkBoxCoreRepository.searchItems(genreQuery, 1, 60) }
                    .getOrDefault(emptyList())
            } else emptyList()
            val candidates = visible(genreResults)
            val usedIds = mutableSetOf<String>()

            fun unique(items: List<FlixoraMediaItem>): List<FlixoraMediaItem> =
                items.asSequence()
                    .filter { it.id !in usedIds }
                    .distinctBy { it.id }
                    .take(12)
                    .toList()
                    .also { selected -> usedIds.addAll(selected.map { it.id }) }

            // Separate content types, while keeping the playing video's genre relevant.
            val anime = unique(candidates.filter { candidate ->
                candidate.subjectType == 4 ||
                    candidate.genre.contains("anime", ignoreCase = true) ||
                    candidate.title.contains("anime", ignoreCase = true)
            })
            val webSeries = unique(candidates.filter { candidate ->
                candidate.subjectType in listOf(2, 3, 6) || candidate.isSeries
            }.filterNot { it.subjectType == 4 || it.genre.contains("anime", ignoreCase = true) })
            val movies = unique(candidates.filter { candidate ->
                (candidate.subjectType == 1 || candidate.subjectType == 0) && !candidate.isSeries
            }.filterNot { it.subjectType == 4 || it.genre.contains("anime", ignoreCase = true) })

            genreRecommendationRows = listOf(
                "Anime" to anime,
                "Movies" to movies,
                "Web Series" to webSeries
            ).filter { it.second.isNotEmpty() }
        } finally {
            recommendationsLoading = false
        }
    }
    LaunchedEffect(item.id, offlineFilePath) {
        if (offlineFilePath == null) loadRecommendations()
    }

    // When connectivity returns, retry any stream request that failed offline and
    // reload recommendations that could not be fetched while disconnected.
    LaunchedEffect(isOnline, item.id, offlineFilePath) {
        if (offlineFilePath != null || !isOnline) return@LaunchedEffect

        // Re-prepare the same stream from its last position after internet returns.
        val activePlayer = player
        if (activePlayer != null && activePlayer.playerError != null) {
            playbackPosition = (pendingSeekPosition ?: playbackPosition).coerceAtLeast(0L)
            playbackRecoveryAttempts = 0
            streamRevision += 1
        }

        if (!hasRestoredPlayer && !loading && (error != null || streams.isEmpty())) {
            resolve(selectedSeason, selectedEpisode, preservePosition = true)
        }
        if (recommendedItems.isEmpty()) {
            loadRecommendations()
        }
    }

    LaunchedEffect(item.id, offlineFilePath) {
        if (hasRestoredPlayer || offlineFilePath != null) return@LaunchedEffect
        if (!isOnline) {
            loading = false
            error = "Connect to the internet to play this title."
            return@LaunchedEffect
        }
        try {
            // Match Build 1685: detail + season metadata start together, but
            // the selected Original stream starts as soon as detail is ready.
            val detailRequest = async {
                playbackDetail ?: SparkBoxCoreRepository.playDetail(item)
            }
            val seasonsRequest = if (item.isSeries) {
                async { SparkBoxCoreRepository.seasons(item.id) }
            } else null

            val detail = detailRequest.await()
            playbackDetail = detail
            resolve(selectedSeason, selectedEpisode, preservePosition = true)

            // Season selector data is optional for first-frame playback.
            // If the requested default episode is invalid, switch after the
            // metadata arrives and resolve the valid first available episode.
            if (seasonsRequest != null) {
                val result = seasonsRequest.await()
                val parsed = buildList {
                    for (i in 0 until result.length()) {
                        val season = result.optJSONObject(i) ?: continue
                        val se = season.optInt("se")
                        val eps = season.optJSONArray("episodes") ?: continue
                        val numbers = buildList {
                            for (j in 0 until eps.length()) {
                                val number = eps.optInt(j)
                                if (number > 0) add(number)
                            }
                        }
                        if (se > 0 && numbers.isNotEmpty()) add(se to numbers)
                    }
                }
                if (parsed.isNotEmpty()) {
                    seasons = parsed
                    val currentSeason = parsed.firstOrNull { it.first == selectedSeason }
                    val targetSeason = currentSeason ?: parsed.first()
                    val targetEpisode = if (selectedEpisode in targetSeason.second) {
                        selectedEpisode
                    } else {
                        targetSeason.second.first()
                    }
                    if (targetSeason.first != selectedSeason || targetEpisode != selectedEpisode) {
                        selectedSeason = targetSeason.first
                        selectedEpisode = targetEpisode
                        resolve(targetSeason.first, targetEpisode)
                    }
                }
            }
        } catch (failure: Exception) {
            android.util.Log.e("FLIXORA_PLAYER", "Playback startup or season metadata failed", failure)
            if (streams.isEmpty()) {
                error = PLAYER_ERROR_MESSAGE
                loading = false
            } else {
                android.util.Log.w("FLIXORA_PLAYER", "Season metadata failed after playback started", failure)
            }
        }
    }

    LaunchedEffect(selectedStream, streamRevision) {
        if (hasRestoredPlayer && streamRevision == (existingSession?.streamRevision ?: streamRevision)) return@LaunchedEffect
        val stream = selectedStream ?: return@LaunchedEffect
        runCatching {
            val preparedPlayer = if (offlineFilePath == null) {
                FlixoraPreparedPlayback.take(
                    item.id, activePlaybackSeason, activePlaybackEpisode, stream
                )
            } else null
            val nextPlayer = preparedPlayer ?: run {
                val httpFactory = DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setDefaultRequestProperties(stream.headers)
                val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
                val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
                val created = ExoPlayer.Builder(context)
                    .setMediaSourceFactory(mediaSourceFactory)
                    .build()
                val mediaUri = offlineFilePath?.let { Uri.fromFile(java.io.File(it)) } ?: Uri.parse(stream.url)
                val mediaBuilder = MediaItem.Builder().setUri(mediaUri)
                when {
                    offlineFilePath?.endsWith(".m3u8", ignoreCase = true) == true || stream.kind.equals("hls", true) ->
                        mediaBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                    stream.kind.equals("dash", true) ->
                        mediaBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
                    offlineFilePath != null || stream.kind.equals("mp4", true) ->
                        mediaBuilder.setMimeType(MimeTypes.VIDEO_MP4)
                }
                created.setMediaItem(mediaBuilder.build())
                created.prepare()
                created
            }
            if (playbackPosition > 0L) nextPlayer.seekTo(playbackPosition)
            nextPlayer.playWhenReady = (activity as? MainActivity)?.shouldStartPlayback() ?: true
            player = nextPlayer
        }.onFailure { failure ->
            android.util.Log.e("FLIXORA_PLAYER", "Media player initialization failed", failure)
            error = PLAYER_ERROR_MESSAGE
        }
    }

    DisposableEffect(player, activePlaybackSeason, activePlaybackEpisode) {
        val activePlayer = player
        val listener = object : Player.Listener {
            override fun onPlayerError(playerError: PlaybackException) {
                android.util.Log.e("FLIXORA_PLAYER", "Playback error", playerError)
                val positionAtError = activePlayer?.currentPosition?.coerceAtLeast(0L) ?: playbackPosition
                scope.launch {
                    // Match the proven FLIXORA player policy: transient errors during
                    // active playback/seek must not immediately cover or stop the video.
                    kotlinx.coroutines.delay(1_800L)
                    val current = activePlayer ?: return@launch
                    if (player !== current) return@launch
                    if (current.isPlaying || current.currentPosition > positionAtError) {
                        playbackNetworkMessage = null
                        return@launch
                    }

                    if (!latestIsOnline.value) {
                        playbackNetworkMessage = "Internet connection lost. Waiting for connection…"
                        return@launch
                    }

                    val failedUrl = latestSelectedStream.value?.url.orEmpty()
                    val attempted = failedStreamUrls + listOf(failedUrl).filter { it.isNotBlank() }
                    failedStreamUrls = attempted
                    var fallback = latestStreams.value.firstOrNull {
                        it.url.isNotBlank() && it.url != failedUrl && it.url !in attempted
                    }
                    // Fast metadata can contain only the first source. If that source fails,
                    // fetch the complete source list before deciding that playback is unavailable.
                    if (fallback == null && playbackRecoveryAttempts == 0) {
                        val refreshedStreams = runCatching {
                            val detail = playbackDetail ?: SparkBoxCoreRepository.playDetail(item)
                            parsePlayerStreams(
                                SparkBoxCoreRepository.streams(
                                    detail, activePlaybackSeason, activePlaybackEpisode, item.isSeries
                                )
                            )
                        }.getOrDefault(emptyList())
                        if (refreshedStreams.isNotEmpty()) {
                            streams = (latestStreams.value + refreshedStreams).distinctBy { it.url }
                            fallback = refreshedStreams.firstOrNull {
                                it.url.isNotBlank() && it.url != failedUrl && it.url !in attempted
                            }
                        }
                    }
                    if (fallback != null) {
                        playbackRecoveryAttempts += 1
                        val resumeAt = (pendingSeekPosition ?: current.currentPosition.takeIf { it > 0L } ?: playbackPosition)
                            .coerceAtLeast(0L)
                        playbackPosition = resumeAt
                        pendingSeekPosition = resumeAt.takeIf { it > 0L }
                        playbackNetworkMessage = "Trying another available stream…"
                        selectedStream = fallback
                        // A new stream gets a fresh ExoPlayer while keeping this video's position.
                        streamRevision += 1
                    } else if (playbackRecoveryAttempts == 0) {
                        // One clean retry of the current source before reporting failure.
                        playbackRecoveryAttempts += 1
                        playbackPosition = (pendingSeekPosition ?: current.currentPosition.takeIf { it > 0L } ?: playbackPosition)
                            .coerceAtLeast(0L)
                        playbackNetworkMessage = "Retrying video…"
                        streamRevision += 1
                    } else {
                        playbackNetworkMessage = "We couldn't play this source. Please try another available source."
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    playbackNetworkMessage = null
                }
            }
        }
        activePlayer?.addListener(listener)
        (activity as? MainActivity)?.setActivePlayer(activePlayer)
        onDispose {
            activePlayer?.removeListener(listener)
            activePlayer?.let { current ->
                val finalPosition = current.currentPosition.coerceAtLeast(0L)
                val finalDuration = current.duration.coerceAtLeast(0L)
                if (finalDuration > 0L) {
                    onPlaybackProgress(item, finalPosition, finalDuration, activePlaybackSeason, activePlaybackEpisode)
                    FlixoraEpisodeResume.update(context, item.id, activePlaybackSeason, activePlaybackEpisode, finalPosition, finalDuration)
                }
            }
            if (!preservePlayerOnDispose) {
                activePlayer?.release()
                (activity as? MainActivity)?.setActivePlayer(null)
            }
        }
    }

    var showLanguagePanel by remember(item.id) { mutableStateOf(false) }
    var showQualityPanel by remember(item.id) { mutableStateOf(false) }
    var showSubtitlePanel by remember(item.id) { mutableStateOf(false) }
    var selectedSubtitle by remember(item.id) { mutableStateOf<String?>(existingSession?.selectedSubtitle) }
    val subtitlePrefs = remember(context) { context.getSharedPreferences("flixora_subtitle_style", Context.MODE_PRIVATE) }
    var importedSubtitle by remember(item.id) { mutableStateOf<FlixoraSubtitleDocument?>(null) }
    var importedSubtitleEnabled by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id, offlineFilePath, selectedSeason, selectedEpisode) {
        val offlineSubtitleTracks = offlineFilePath?.let { path ->
            File(path).parentFile?.listFiles()?.filter { it.isFile && it.name.startsWith("subtitle_", true) && it.extension.equals("srt", true) }
                ?.map { file ->
                    val language = file.nameWithoutExtension.removePrefix("subtitle_").ifBlank { "und" }
                    PlayerSubtitle(playerLanguageName(language).let { if (it == "Unknown language") file.nameWithoutExtension else it }, Uri.fromFile(file).toString(), language)
                }.orEmpty()
        }.orEmpty()
        if (offlineFilePath != null) {
            // Offline playback only uses sidecar subtitles stored beside the video.
            subtitles = offlineSubtitleTracks
            val sidecar = offlineSubtitleTracks.firstOrNull()
            val sidecarFile = sidecar?.url?.let { runCatching { File(Uri.parse(it).path.orEmpty()) }.getOrNull() }
            if (sidecar != null && sidecarFile?.isFile == true && sidecarFile.length() > 8L) {
                runCatching {
                    FlixoraSubtitleParser.parse(
                        sidecar.label,
                        sidecar.language.ifBlank { "und" },
                        sidecarFile.readText(Charsets.UTF_8),
                        "srt"
                    )
                }.onSuccess { document ->
                    importedSubtitle = document
                    importedSubtitleEnabled = true
                    selectedSubtitle = null
                }
            }
        }
        val cached = playerSubtitleCacheFile(context, item.id, selectedSeason, selectedEpisode)
        if (cached.isFile && cached.length() > 8L) {
            runCatching {
                val languageFile = File(cached.parentFile, cached.nameWithoutExtension + ".lang")
                val language = languageFile.takeIf { it.isFile }?.readText()?.trim().orEmpty().ifBlank { "und" }
                FlixoraSubtitleParser.parse(if (playerLanguageName(language) == "Bangla") "Bangla" else "Saved subtitle", language, cached.readText(Charsets.UTF_8), "srt")
            }.onSuccess { document ->
                importedSubtitle = document
                importedSubtitleEnabled = true
                selectedSubtitle = null
            }.onFailure {
                cached.delete()
                File(cached.parentFile, cached.nameWithoutExtension + ".lang").delete()
            }
        } else if (offlineFilePath == null) {
            importedSubtitle = null
            importedSubtitleEnabled = false
        }
    }
    var providerOptions by remember(item.id) { mutableStateOf<List<FlixoraSubtitleOption>>(emptyList()) }
    var providerLoading by remember(item.id) { mutableStateOf(false) }
    var providerMessage by remember(item.id) { mutableStateOf<String?>(null) }
    var showSubtitleStyleDialog by remember(item.id) { mutableStateOf(false) }
    var bilingualEnabled by remember(item.id) { mutableStateOf(false) }
    var subtitleDelayMs by remember(item.id) { mutableStateOf(subtitlePrefs.getLong("delay_ms", 0L)) }
    var subtitleStyle by remember(item.id) {
        mutableStateOf(FlixoraSubtitleStyle(
            fontSize = subtitlePrefs.getFloat("font_size", 20f),
            textColor = subtitlePrefs.getLong("text_color", 0xFFFFFFFF),
            backgroundColor = subtitlePrefs.getLong("background_color", 0xFF000000),
            backgroundOpacity = subtitlePrefs.getFloat("background_opacity", 0.24f),
            verticalPosition = subtitlePrefs.getFloat("vertical_position", 92f),
            outline = subtitlePrefs.getFloat("outline", 1.5f),
            shadow = subtitlePrefs.getFloat("shadow", 1f)
        ))
    }
    val subtitleImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val imported = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Could not read the selected file.")
                    require(bytes.size in 8..(10 * 1024 * 1024)) { "Subtitle file must be between 8 bytes and 10 MB." }
                    val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "Imported subtitle"
                    val extension = name.substringAfterLast('.', "").lowercase()
                    val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
                    val language = Regex("(?i)(?:^|[._ -])(en|bn|hi|ur|ar|es|fr|de|pt|ru|ja|ko|zh|tr|it|nl|pl|th|id|ms|fa)(?:[._ -]|$)")
                        .find(name)?.groupValues?.getOrNull(1)?.lowercase() ?: "und"
                    FlixoraSubtitleParser.parse(name, language, text, extension)
                }
                importedSubtitle = imported
                importedSubtitleEnabled = true
                selectedSubtitle = null
                withContext(Dispatchers.IO) { savePlayerSubtitleCache(context, item.id, selectedSeason, selectedEpisode, imported) }
                Toast.makeText(context, "Subtitle imported: ${imported.name}", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, it.message ?: "Could not import subtitle.", Toast.LENGTH_LONG).show()
            }
        }
    }
    var showSettingsPanel by remember(item.id) { mutableStateOf(false) }
    var skipDurationSeconds by remember(item.id) {
        val saved = context.getSharedPreferences("flixora_player_settings", Context.MODE_PRIVATE)
            .getInt("skip_duration_seconds", 90)
        mutableStateOf(if (saved in listOf(30, 60, 90)) saved else 90)
    }
    var showSkipDurationMenu by remember(item.id) { mutableStateOf(false) }
    var showInfo by remember(item.id) { mutableStateOf(false) }
    var showResourcePanel by remember(item.id) { mutableStateOf(false) }
    var showAllEpisodesPanel by remember(item.id) { mutableStateOf(false) }
    var showDownloadDialog by remember(item.id) { mutableStateOf(false) }
    var downloadSeason by remember(item.id) { mutableStateOf(selectedSeason) }
    var downloadEpisodes by remember(item.id) { mutableStateOf(setOf(selectedEpisode)) }
    var downloadQuality by remember(item.id) { mutableStateOf("720P") }
    var downloadResource by remember(item.id) { mutableStateOf(selectedStream?.label.orEmpty()) }
    var downloadStarting by remember(item.id) { mutableStateOf(false) }
    var downloadQueuedIds by remember(item.id) { mutableStateOf(setOf<String>()) }
    var downloadProgressRecords by remember(item.id) { mutableStateOf<List<FlixoraDownload>>(emptyList()) }
    var downloadResourceExpanded by remember(item.id) { mutableStateOf(false) }
    var downloadSeasonExpanded by remember(item.id) { mutableStateOf(false) }
    var downloadMetadata by remember(item.id) { mutableStateOf<Map<Int, Pair<Long, Long>>>(emptyMap()) }
    var downloadMetadataLoading by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(showDownloadDialog, downloadSeason, downloadQuality, downloadResource) {
        if (showDownloadDialog) {
            downloadMetadataLoading = true
            downloadMetadata = emptyMap()
            val found = mutableMapOf<Int, Pair<Long, Long>>()
            try {
                val detail = playbackDetail ?: SparkBoxCoreRepository.playDetail(item)
                val targets = if (item.isSeries) seasons.firstOrNull { it.first == downloadSeason }?.second.orEmpty() else listOf(0)
                fun isDirectDownload(stream: PlayerStream): Boolean {
                    val path = stream.url.substringBefore("?").lowercase()
                    return path.endsWith(".mp4") || path.endsWith(".m3u8") ||
                        stream.kind.lowercase() in listOf("mp4", "file", "direct", "hls", "m3u8")
                }
                for (episode in targets) {
                    val options = if (item.isSeries) {
                        parsePlayerStreams(SparkBoxCoreRepository.streamsFast(detail, downloadSeason, episode, true))
                    } else {
                        val fresh = runCatching { SparkBoxCoreRepository.streamsFast(detail, 0, 0, false) }.getOrNull()
                        (fresh?.let { parsePlayerStreams(it) }.orEmpty() + streams + listOfNotNull(selectedStream)).distinctBy { it.url }
                    }
                    val qualityMatchedOptions = options.filter { isDirectDownload(it) && playerDownloadQualityMatches(it, downloadQuality) }
                    val candidate = qualityMatchedOptions.firstOrNull { it.label == downloadResource }
                        ?: qualityMatchedOptions.firstOrNull()
                    if (candidate != null) {
                        val estimate = runCatching { inspectFlixoraDownloadSource(candidate.url, candidate.headers, downloadQuality, candidate.quality.ifBlank { candidate.label }) }.getOrNull()
                        if (estimate != null) found[episode] = estimate
                    }
                }
            } catch (failure: Exception) {
                android.util.Log.w("FLIXORA_DOWNLOAD", "Could not inspect download metadata", failure)
            }
            downloadMetadata = found
            downloadMetadataLoading = false
        }
    }
    LaunchedEffect(showDownloadDialog, downloadQueuedIds) {
        while (showDownloadDialog && downloadQueuedIds.isNotEmpty()) {
            downloadProgressRecords = downloadQueuedIds.mapNotNull { FlixoraDownloadStore.get(context, it) }
            if (downloadProgressRecords.isNotEmpty() && downloadProgressRecords.all { it.status == "Completed" || it.status == "Failed" || it.status == "Paused" }) break
            delay(650)
        }
    }
    var returnedToPlayerSection by remember(item.id) { mutableStateOf(false) }
    val preferences = remember(context) { context.getSharedPreferences("flixora_player_actions", Context.MODE_PRIVATE) }
    var isSaved by remember(item.id) { mutableStateOf(SavedMediaRepository.isSaved(context, item.id)) }
    var playbackSpeed by remember(item.id) { mutableStateOf(existingSession?.playbackSpeed ?: 1f) }
    var fitMode by remember(item.id) { mutableStateOf(existingSession?.fitMode ?: AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    val gold = Color(0xFFD6AD55)
    val glass = Color(0x99090909)
    var playerControlsVisible by remember(item.id) { mutableStateOf(true) }
    var controlsActivityNonce by remember(item.id) { mutableStateOf(0) }
    var sceneLocked by remember(item.id) { mutableStateOf(false) }
    var showUnlockHint by remember(item.id) { mutableStateOf(false) }
    val isAnyPlayerPanelOpen = showLanguagePanel || showQualityPanel || showSubtitlePanel ||
        showSettingsPanel || showResourcePanel || showAllEpisodesPanel || showDownloadDialog ||
        showSkipDurationMenu

    DisposableEffect(activity, isLandscape) {
        val window = activity?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        if (isLandscape) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(isLandscape) {
        if (isLandscape) {
            kotlinx.coroutines.delay(1400)
            activity?.window?.let { window ->
                WindowInsetsControllerCompat(window, window.decorView)
                    .hide(WindowInsetsCompat.Type.systemBars())
            }
        } else {
            // The lock is a landscape-only control: returning to portrait always unlocks.
            sceneLocked = false
            showUnlockHint = false
            activity?.window?.let { window ->
                WindowInsetsControllerCompat(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(player, offlineFilePath) {
        val active = player ?: return@LaunchedEffect
        // Match the legacy FLIXORA offline behavior: allow the local media's
        // embedded subtitle tracks to be selected automatically.
        active.trackSelectionParameters = active.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, offlineFilePath == null)
            .build()
    }

    LaunchedEffect(selectedSubtitle, subtitles) {
        val selectedTrack = subtitles.firstOrNull { it.label == selectedSubtitle } ?: return@LaunchedEffect
        runCatching { loadPlayerSubtitleDocument(context, selectedTrack) }
            .onSuccess { document ->
                if (selectedSubtitle == selectedTrack.label) {
                    importedSubtitle = document
                    importedSubtitleEnabled = true
                    withContext(Dispatchers.IO) { savePlayerSubtitleCache(context, item.id, selectedSeason, selectedEpisode, document) }
                }
            }
            .onFailure { failure ->
                android.util.Log.e("FLIXORA_SUBTITLE", "Could not load selected MovieBox subtitle", failure)
                if (selectedSubtitle == selectedTrack.label) {
                    selectedSubtitle = null
                    importedSubtitleEnabled = false
                    Toast.makeText(context, failure.message ?: "Could not load subtitle.", Toast.LENGTH_LONG).show()
                }
            }
    }

    val closePanels = {
        showLanguagePanel = false
        showQualityPanel = false
        showSubtitlePanel = false
        showSettingsPanel = false
        showResourcePanel = false
        showAllEpisodesPanel = false
    }
    val minimizePlayer: () -> Unit = {
        player?.let { activePlayer ->
            preservePlayerOnDispose = true
            onMinimize(
                FlixoraMiniPlayerSession(
                    item = item,
                    player = activePlayer,
                    streams = streams,
                    subtitles = subtitles,
                    seasons = seasons,
                    selectedSeason = selectedSeason,
                    selectedEpisode = selectedEpisode,
                    selectedStream = selectedStream,
                    streamRevision = streamRevision,
                    playbackDetail = playbackDetail,
                    selectedSubtitle = selectedSubtitle,
                    playbackSpeed = playbackSpeed,
                    fitMode = fitMode
                )
            )
        }
    }

    LaunchedEffect(playerControlsVisible, controlsActivityNonce, isAnyPlayerPanelOpen, sceneLocked) {
        // Keep every player section open until the user explicitly exits it.
        // The normal 4-second control auto-hide only applies when no section is open.
        if (playerControlsVisible && !sceneLocked && !isAnyPlayerPanelOpen) {
            kotlinx.coroutines.delay(4000)
            if (!isAnyPlayerPanelOpen) playerControlsVisible = false
        }
    }
    LaunchedEffect(showUnlockHint, sceneLocked) {
        if (showUnlockHint && sceneLocked) {
            kotlinx.coroutines.delay(2200)
            showUnlockHint = false
        }
    }

    val handlePlayerBack = {
        when {
            showLanguagePanel || showQualityPanel || showSubtitlePanel || showSettingsPanel || showResourcePanel || showAllEpisodesPanel -> closePanels()
            isLandscape -> activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            !returnedToPlayerSection -> {
                player?.pause()
                returnedToPlayerSection = true
            }
            else -> onBack()
        }
    }
    BackHandler { handlePlayerBack() }

    if (showSubtitleStyleDialog) {
        FlixoraSubtitleStyleDialog(
            initial = subtitleStyle,
            onDismiss = { showSubtitleStyleDialog = false },
            onSave = { updated ->
                subtitleStyle = updated
                subtitlePrefs.edit()
                    .putFloat("font_size", updated.fontSize)
                    .putLong("text_color", updated.textColor)
                    .putLong("background_color", updated.backgroundColor)
                    .putFloat("background_opacity", updated.backgroundOpacity)
                    .putFloat("vertical_position", updated.verticalPosition)
                    .putFloat("outline", updated.outline)
                    .putFloat("shadow", updated.shadow)
                    .apply()
                showSubtitleStyleDialog = false
            }
        )
    }

    CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium.copy(fontFamily = PlayerRoboto)) {
    Column(
        Modifier.fillMaxSize().background(PlayerBackground)
            .then(if (isLandscape) Modifier else Modifier.statusBarsPadding())
            .then(if (isLandscape) Modifier else Modifier.navigationBarsPadding())
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().then(if (isLandscape) Modifier.weight(1f) else Modifier)
        ) {
            val videoModifier = if (isLandscape) Modifier.fillMaxSize()
                else Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            Box(videoModifier.background(Color.Black)) {
                AndroidView(
                    factory = { vc ->
                        PlayerView(vc).apply {
                            useController = false
                            resizeMode = fitMode
                            this.player = player
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                        }
                    },
                    update = { view ->
                        view.player = player
                        view.resizeMode = fitMode
                    },
                    modifier = Modifier.fillMaxSize()
                )

                FlixoraSubtitleOverlay(
                    player = player,
                    document = importedSubtitle,
                    enabled = importedSubtitleEnabled,
                    delayMs = subtitleDelayMs,
                    style = subtitleStyle,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )

                // Gesture surface stays inside the player viewport; the status-bar edge remains untouched.
                PlayerGestureSurface(
                    player = player,
                    volumeController = audioBoostController,
                    context = context,
                    activity = activity,
                    isLandscape = isLandscape,
                    sceneLocked = sceneLocked,
                    onSeek = requestPlayerSeek,
                    onScreenTap = {
                        if (!isAnyPlayerPanelOpen) {
                            playerControlsVisible = !playerControlsVisible
                            if (playerControlsVisible) controlsActivityNonce++
                        }
                    },
                    onLockedTap = {
                        showUnlockHint = !showUnlockHint
                    },
                    modifier = Modifier.fillMaxSize()
                )

                playbackNetworkMessage?.let { message ->
                    Text(
                        message,
                        color = Color(0xFFFFC857),
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.Center)
                            .padding(horizontal = 22.dp, vertical = 12.dp)
                    )
                }

                if (playerControlsVisible) {
                // FLIXORA Build 1685 player overlay: transparent top and bottom controls.
                Box(
                    Modifier.fillMaxSize().background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.62f),
                            0.28f to Color.Transparent,
                            0.64f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.58f)
                        )
                    )
                )
                Column(
                    Modifier.fillMaxSize().padding(
                        start = if (isLandscape) 18.dp else if (configuration.screenWidthDp < 360) 6.dp else 10.dp,
                        end = if (isLandscape) 18.dp else if (configuration.screenWidthDp < 360) 6.dp else 10.dp,
                        top = if (configuration.screenHeightDp < 640) 4.dp else 8.dp,
                        bottom = if (isLandscape) 10.dp else 5.dp
                    ),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayerIconButton("back", Color.White, glass, { handlePlayerBack() })
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (item.isSeries) {
                                    "${item.title}  ·  S${selectedSeason.toString().padStart(2, '0')} E${selectedEpisode.toString().padStart(2, '0')}"
                                } else {
                                    item.title
                                },
                                color = Color.White,
                                fontSize = playerOverlayTitleSize,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = PlayerRoboto,
                                maxLines = 1
                            )
                            Text(
                                "FLIXORA CINEMA",
                                color = gold,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.7.sp
                            )
                        }
                        Text(
                            playbackSpeed.toString() + "x",
                            color = gold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    playbackSpeed = when (playbackSpeed) {
                                        1f -> 1.25f
                                        1.25f -> 1.5f
                                        1.5f -> 2f
                                        else -> 1f
                                    }
                                    player?.setPlaybackSpeed(playbackSpeed)
                                }.padding(horizontal = 8.dp, vertical = 7.dp)
                        )
                        PlayerIconButton("audio", gold, glass, {
                            showLanguagePanel = !showLanguagePanel
                            showQualityPanel = false
                            showSubtitlePanel = false
                            showSettingsPanel = false
                        })
                        PlayerIconButton("settings", Color.White, glass, {
                            showSettingsPanel = !showSettingsPanel
                            showLanguagePanel = false
                            showQualityPanel = false
                            showSubtitlePanel = false
                        })
                        if (isLandscape) {
                            PlayerControlPill("fit", selectedStream?.let { playerQualityLabel(it) } ?: "HD") {
                                showQualityPanel = !showQualityPanel
                                showLanguagePanel = false
                                showSubtitlePanel = false
                                showSettingsPanel = false
                            }
                        }
                    }

                    if (isLandscape) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerIconButton(
                                "rewind", Color.White, glass,
                                { player?.let { it.seekTo((it.currentPosition - 10000L).coerceAtLeast(0L)) } }
                            )
                            Spacer(Modifier.width(22.dp))
                            PlayerIconButton(
                                if (playing) "pause" else "play", gold, glass,
                                { player?.let { if (it.isPlaying) it.pause() else it.play() } },
                                true
                            )
                            Spacer(Modifier.width(22.dp))
                            PlayerIconButton(
                                "forward", Color.White, glass,
                                { player?.let { it.seekTo((it.currentPosition + 10000L).coerceAtMost(it.duration.coerceAtLeast(0L))) } }
                            )
                        }
                    } else {
                        Spacer(Modifier.height(1.dp))
                    }

                    Column {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(Color.Transparent)
                                .padding(horizontal = if (isLandscape) 8.dp else 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                playerTime(playbackPosition),
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Canvas(
                                Modifier.weight(1f).padding(horizontal = 9.dp).height(22.dp)
                                    .pointerInput(playbackDuration, player) {
                                        detectTapGestures { point ->
                                            if (playbackDuration > 0L) {
                                                val target = ((point.x / size.width).coerceIn(0f, 1f) * playbackDuration).toLong()
                                                playbackPosition = target
                                                scrubPosition = target
                                                requestPlayerSeek(target)
                                            }
                                        }
                                    }
                                    .pointerInput(playbackDuration, player) {
                                        detectDragGestures(
                                            onDragStart = { point ->
                                                isScrubbing = true
                                                scrubPosition = ((point.x / size.width).coerceIn(0f, 1f) * playbackDuration).toLong()
                                                playbackPosition = scrubPosition
                                            },
                                            onDragEnd = {
                                                val target = scrubPosition.coerceIn(0L, playbackDuration.coerceAtLeast(0L))
                                                playbackPosition = target
                                                isScrubbing = false
                                                requestPlayerSeek(target)
                                            },
                                            onDragCancel = { isScrubbing = false }
                                        ) { change, _ ->
                                            if (playbackDuration > 0L) {
                                                val target = ((change.position.x / size.width).coerceIn(0f, 1f) * playbackDuration).toLong()
                                                scrubPosition = target
                                                playbackPosition = target
                                                change.consume()
                                            }
                                        }
                                    }
                            ) {
                                val y = size.height / 2f
                                val shownPosition = if (isScrubbing) scrubPosition else playbackPosition
                                val progress = if (playbackDuration > 0L) (shownPosition.toFloat() / playbackDuration).coerceIn(0f, 1f) else 0f
                                drawLine(Color.White.copy(alpha = 0.30f), Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), cap = StrokeCap.Round)
                                drawLine(gold, Offset(0f, y), Offset(size.width * progress, y), 2.2.dp.toPx(), cap = StrokeCap.Round)
                                drawCircle(Color.White, 4.dp.toPx(), Offset(size.width * progress, y))
                            }
                            Text(
                                playerTime(playbackDuration),
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(Color.Transparent)
                                .padding(horizontal = 1.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerIconButton(
                                if (playing) "pause" else "play", Color.White, glass,
                                { player?.let { if (it.isPlaying) it.pause() else it.play() } }
                            )
                            if (item.isSeries) {
                                PlayerIconButton(
                                    "previous", Color.White, glass,
                                    {
                                        val eps = seasons.firstOrNull { it.first == selectedSeason }?.second.orEmpty()
                                        val index = eps.indexOf(selectedEpisode)
                                        if (index > 0) {
                                            selectedEpisode = eps[index - 1]
                                            scope.launch { resolve(selectedSeason, selectedEpisode) }
                                        }
                                    }
                                )
                                PlayerIconButton(
                                    "next", Color.White, glass,
                                    {
                                        val eps = seasons.firstOrNull { it.first == selectedSeason }?.second.orEmpty()
                                        val index = eps.indexOf(selectedEpisode)
                                        if (index >= 0 && index < eps.lastIndex) {
                                            selectedEpisode = eps[index + 1]
                                            scope.launch { resolve(selectedSeason, selectedEpisode) }
                                        }
                                    }
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (!isLandscape) {
                                PlayerControlPill("subtitle", "CC") {
                                    showSubtitlePanel = !showSubtitlePanel
                                    showLanguagePanel = false
                                    showQualityPanel = false
                                    showSettingsPanel = false
                                }
                                PlayerIconButton("pip", gold, glass, minimizePlayer)
                            } else {
                                PlayerControlPill("fit", "Fit") {
                                    fitMode = when (fitMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                }
                                PlayerControlPill("subtitle", "Subtitles") {
                                    showSubtitlePanel = !showSubtitlePanel
                                    showLanguagePanel = false
                                    showQualityPanel = false
                                }
                                PlayerIconButton("pip", gold, glass, minimizePlayer)
                            }
                            PlayerIconButton("fullscreen", Color.White, glass, {
                                activity?.requestedOrientation =
                                    if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            })
                        }
                    }
                }

                if (isLandscape) {
                    Row(
                        Modifier.align(Alignment.BottomStart)
                            .padding(start = 20.dp, bottom = 116.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                sceneLocked = true
                                showUnlockHint = true
                                playerControlsVisible = false
                                closePanels()
                            }
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PlayerGlyph("lock", Color.White, 17.dp)
                        Text("Tap to lock", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(end = 60.dp, bottom = 96.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                    player?.let { active ->
                                        val delta = skipDurationSeconds * 1000L
                                        val target = (active.currentPosition + delta).coerceAtMost(active.duration.coerceAtLeast(0L))
                                        requestPlayerSeek(target)
                                        playbackPosition = target
                                    }
                                }.padding(start = 7.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                PlayerGlyph("forward", Color.White, 18.dp)
                                Text("+${skipDurationSeconds}s", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = PlayerRoboto)
                            }
                            Text(
                                "⌄",
                                color = Color.White,
                                fontSize = 14.sp,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                    .clickable { showSkipDurationMenu = true }
                                    .padding(horizontal = 5.dp, vertical = 4.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showSkipDurationMenu,
                            onDismissRequest = { showSkipDurationMenu = false },
                            containerColor = Color.Transparent,
                            tonalElevation = 0.dp
                        ) {
                            listOf(30, 60, 90).forEach { seconds ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "${seconds}sec",
                                            color = Color(0xFFD6AD45),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    onClick = {
                                        skipDurationSeconds = seconds
                                        context.getSharedPreferences("flixora_player_settings", Context.MODE_PRIVATE)
                                            .edit().putInt("skip_duration_seconds", seconds).apply()
                                        showSkipDurationMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (showLanguagePanel || showQualityPanel || showSettingsPanel) {
                    Column(
                        Modifier.align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = if (isLandscape) 86.dp else 48.dp)
                            .width(250.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xF0141414))
                            .border(BorderStroke(1.dp, gold.copy(alpha = 0.72f)), RoundedCornerShape(12.dp))
                            .padding(14.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("‹ Back", color = PlayerMuted, fontSize = 11.sp, modifier = Modifier.clickable { closePanels() }.padding(end = 8.dp))
                            Spacer(Modifier.weight(1f))
                            Text("×", color = gold, fontSize = 18.sp, modifier = Modifier.clickable { closePanels() }.padding(horizontal = 4.dp))
                        }
                        when {
                            showSettingsPanel -> {
                                Text("PLAYER SETTINGS", color = gold, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                Text("PLAYBACK SPEED", color = PlayerMuted, fontSize = 9.sp, modifier = Modifier.padding(top = 12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 7.dp)) {
                                    listOf(1f, 1.25f, 1.5f, 2f).forEach { speed ->
                                        SelectorChip("${speed}x", playbackSpeed == speed) {
                                            playbackSpeed = speed
                                            player?.setPlaybackSpeed(speed)
                                        }
                                    }
                                }
                                Text("VIDEO FIT", color = PlayerMuted, fontSize = 9.sp, modifier = Modifier.padding(top = 12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 7.dp)) {
                                    val modes = listOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL)
                                    listOf("Fit", "Zoom", "Fill").forEachIndexed { index, label ->
                                        SelectorChip(label, fitMode == modes[index]) { fitMode = modes[index] }
                                    }
                                }
                                Text("VIDEO QUALITY", color = PlayerMuted, fontSize = 9.sp, modifier = Modifier.padding(top = 12.dp))
                                streams.forEach { stream ->
                                    Row(Modifier.fillMaxWidth().clickable { failedStreamUrls = emptySet(); playbackRecoveryAttempts = 0; selectedStream = stream; showSettingsPanel = false }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(playerQualityLabel(stream), color = Color.White, fontSize = 12.sp)
                                        Spacer(Modifier.weight(1f))
                                        if (selectedStream == stream) Text("✓", color = gold)
                                    }
                                }
                            }
                            showLanguagePanel -> {
                                Text("AUDIO LANGUAGE", color = gold, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                if (streams.isEmpty()) {
                                    Text(playerLanguageName(item.language).takeUnless { it == "Unknown language" } ?: "Original Audio", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                                } else streams.forEach { stream ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable { failedStreamUrls = emptySet(); playbackRecoveryAttempts = 0; selectedStream = stream; showLanguagePanel = false }
                                            .padding(vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(playerAudioLanguageName(stream, item.language), color = Color.White, fontSize = 12.sp)
                                        Spacer(Modifier.weight(1f))
                                        if (selectedStream == stream) Text("✓", color = gold)
                                    }
                                }
                            }
                            showQualityPanel -> {
                                Text("VIDEO QUALITY", color = gold, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                streams.forEach { stream ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            failedStreamUrls = emptySet()
                                            playbackRecoveryAttempts = 0
                                            selectedStream = stream
                                            showQualityPanel = false
                                        }.padding(vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(playerQualityLabel(stream), color = Color.White, fontSize = 12.sp)
                                        Spacer(Modifier.weight(1f))
                                        if (selectedStream == stream) Text("✓", color = gold)
                                    }
                                }
                            }
                            else -> {
                                Text("SUBTITLES", color = gold, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                Row(Modifier.fillMaxWidth().clickable {
                                    selectedSubtitle = null
                                    importedSubtitleEnabled = false
                                    val subtitleCache = playerSubtitleCacheFile(context, item.id, selectedSeason, selectedEpisode)
                                    subtitleCache.delete()
                                    File(subtitleCache.parentFile, subtitleCache.nameWithoutExtension + ".lang").delete()
                                    showSubtitlePanel = false
                                }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Off", color = Color.White, fontSize = 12.sp)
                                    Spacer(Modifier.weight(1f))
                                    if (selectedSubtitle == null && !importedSubtitleEnabled) Text("✓", color = gold)
                                }
                                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.End) {
                                    SelectorChip("On", selectedSubtitle != null || importedSubtitleEnabled) {
                                        if (importedSubtitle != null) {
                                            importedSubtitleEnabled = true
                                            selectedSubtitle = null
                                        } else {
                                            selectedSubtitle = subtitles.firstOrNull()?.label
                                        }
                                    }
                                }
                                if (subtitles.isEmpty()) {
                                    Text("No subtitle tracks available", color = PlayerMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                                } else subtitles.forEach { subtitle ->
                                    val language = playerLanguageName(subtitle.language.ifBlank { subtitle.label })
                                    if (language != "Unknown language") {
                                        Row(Modifier.fillMaxWidth().clickable {
                                            selectedSubtitle = subtitle.label
                                            importedSubtitleEnabled = false
                                            showSubtitlePanel = false
                                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(language, color = Color.White, fontSize = 12.sp)
                                            Spacer(Modifier.weight(1f))
                                            if (selectedSubtitle == subtitle.label && !importedSubtitleEnabled) Text("✓", color = gold)
                                        }
                                    }
                                }
                                if (importedSubtitle != null) {
                                    Row(Modifier.fillMaxWidth().clickable {
                                        importedSubtitleEnabled = true
                                        selectedSubtitle = null
                                    }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(importedSubtitle!!.language.let { if (it == "und") "Imported subtitle" else playerLanguageName(it) }, color = Color.White, fontSize = 12.sp)
                                        Spacer(Modifier.weight(1f))
                                        if (importedSubtitleEnabled) Text("✓", color = gold)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SelectorChip(if (providerLoading) "Loading" else "Find", false) {
                                        if (!providerLoading) {
                                            providerLoading = true
                                            providerMessage = null
                                            scope.launch {
                                                runCatching {
                                                    SubtitleProviderRepository.search(
                                                        item.title, item.year, item.isSeries,
                                                        selectedSeason, selectedEpisode
                                                    )
                                                }.onSuccess { results ->
                                                    providerOptions = results
                                                    providerMessage = if (results.isEmpty()) "No provider subtitles found." else "${results.size} subtitle options found."
                                                }.onFailure {
                                                    providerMessage = it.message ?: "Subtitle search failed."
                                                }
                                                providerLoading = false
                                            }
                                        }
                                    }
                                    SelectorChip("Import", false) {
                                        subtitleImportLauncher.launch(arrayOf("text/*", "application/octet-stream", "application/x-subrip"))
                                    }
                                    SelectorChip("Custom", false) { showSubtitleStyleDialog = true }
                                }
                                if (providerMessage != null) {
                                    Text(providerMessage!!, color = PlayerMuted, fontSize = 9.sp, modifier = Modifier.padding(top = 6.dp))
                                }
                                Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                                providerOptions.forEach { option ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable(enabled = !providerLoading) {
                                            providerLoading = true
                                            providerMessage = "Downloading ${option.provider}…"
                                            scope.launch {
                                                runCatching {
                                                    SubtitleProviderRepository.download(
                                                        context, option, item.isSeries,
                                                        selectedSeason, selectedEpisode
                                                    )
                                                }.onSuccess { document ->
                                                    importedSubtitle = document
                                                    importedSubtitleEnabled = true
                                                    selectedSubtitle = null
                                                    withContext(Dispatchers.IO) {
                                                        savePlayerSubtitleCache(context, item.id, selectedSeason, selectedEpisode, document)
                                                    }
                                                    providerMessage = "${playerLanguageName(option.language)} subtitle loaded."
                                                    showSubtitlePanel = false
                                                }.onFailure {
                                                    providerMessage = it.message ?: "Could not download this subtitle."
                                                }
                                                providerLoading = false
                                            }
                                        }.padding(vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(playerLanguageName(option.language), color = Color.White, fontSize = 11.sp)
                                            Text(option.provider + " · " + option.releaseName.take(32), color = PlayerMuted, fontSize = 9.sp, maxLines = 1)
                                        }
                                        Text("↓", color = gold, fontSize = 14.sp)
                                    }
                                }
                                }
                                Text("Subtitle delay: ${if (subtitleDelayMs >= 0) "+" else ""}${"%.1f".format(subtitleDelayMs / 1000f)}s", color = PlayerMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp))
                                Slider(
                                    value = (subtitleDelayMs / 1000f).toFloat().coerceIn(-10f, 10f),
                                    onValueChange = {
                                        subtitleDelayMs = (it * 1000).toLong()
                                        subtitlePrefs.edit().putLong("delay_ms", subtitleDelayMs).apply()
                                    },
                                    valueRange = -10f..10f
                                )
                                Text("Imported subtitle is rendered independently; existing MovieBox tracks remain unchanged.", color = PlayerMuted, fontSize = 9.sp)
                            }
                        }
                    }
                }
                }

                if (showSubtitlePanel) {
                    FlixoraReferenceSubtitlePopup(
                        modifier = Modifier.align(Alignment.CenterEnd)
                            .fillMaxWidth(if (isLandscape) 0.40f else 0.94f)
                            .fillMaxHeight()
                            .padding(vertical = if (isLandscape) 7.dp else 12.dp, horizontal = 7.dp),
                        isLandscape = isLandscape,
                        streams = streams,
                        subtitles = subtitles,
                        importedSubtitle = importedSubtitle,
                        importedEnabled = importedSubtitleEnabled,
                        selectedSubtitle = selectedSubtitle,
                        selectedStream = selectedStream,
                        providerOptions = providerOptions,
                        providerLoading = providerLoading,
                        providerMessage = providerMessage ?: if (selectedSubtitle != null && !importedSubtitleEnabled && importedSubtitle == null) "Loading subtitle…" else null,
                        bilingualEnabled = bilingualEnabled,
                        delayMs = subtitleDelayMs,
                        onBilingualChange = { bilingualEnabled = it },
                        onSelectStream = { failedStreamUrls = emptySet(); playbackRecoveryAttempts = 0; selectedStream = it; showSubtitlePanel = false },
                        onSelectSubtitle = { selectedSubtitle = it; importedSubtitleEnabled = false; showSubtitlePanel = false },
                        onSelectImported = { importedSubtitleEnabled = true; selectedSubtitle = null; showSubtitlePanel = false },
                        onToggleSubtitle = { enabled ->
                            if (!enabled) {
                                selectedSubtitle = null
                                importedSubtitleEnabled = false
                                val subtitleCache = playerSubtitleCacheFile(context, item.id, selectedSeason, selectedEpisode)
                                subtitleCache.delete()
                                File(subtitleCache.parentFile, subtitleCache.nameWithoutExtension + ".lang").delete()
                            }
                            else if (importedSubtitle != null) { importedSubtitleEnabled = true; selectedSubtitle = null }
                            else if (subtitles.isNotEmpty()) selectedSubtitle = subtitles.first().label
                        },
                        onSearch = {
                            if (!providerLoading) {
                                providerLoading = true
                                providerMessage = null
                                scope.launch {
                                    runCatching {
                                        SubtitleProviderRepository.search(item.title, item.year, item.isSeries, selectedSeason, selectedEpisode)
                                    }.onSuccess { results ->
                                        providerOptions = results
                                        providerMessage = if (results.isEmpty()) "No provider subtitles found." else "${results.size} subtitle options found."
                                    }.onFailure { providerMessage = it.message ?: "Subtitle search failed." }
                                    providerLoading = false
                                }
                            }
                        },
                        onDownload = { option ->
                            if (!providerLoading) {
                                providerLoading = true
                                providerMessage = "Downloading ${option.provider}…"
                                scope.launch {
                                    runCatching {
                                        SubtitleProviderRepository.download(context, option, item.isSeries, selectedSeason, selectedEpisode)
                                    }.onSuccess { document ->
                                        importedSubtitle = document
                                        importedSubtitleEnabled = true
                                        selectedSubtitle = null
                                        withContext(Dispatchers.IO) { savePlayerSubtitleCache(context, item.id, selectedSeason, selectedEpisode, document) }
                                        providerMessage = "${playerLanguageName(option.language)} subtitle loaded."
                                        showSubtitlePanel = false
                                    }.onFailure { providerMessage = it.message ?: "Could not download this subtitle." }
                                    providerLoading = false
                                }
                            }
                        },
                        onImport = { subtitleImportLauncher.launch(arrayOf("text/*", "application/octet-stream", "application/x-subrip")) },
                        onStyle = { showSubtitleStyleDialog = true },
                        onDelayChange = {
                            subtitleDelayMs = it
                            subtitlePrefs.edit().putLong("delay_ms", it).apply()
                        },
                        onClose = { showSubtitlePanel = false }
                    )
                }

                if (isLandscape && sceneLocked && showUnlockHint) {
                    Row(
                        Modifier.align(Alignment.BottomStart)
                            .padding(start = 20.dp, bottom = 116.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                sceneLocked = false
                                showUnlockHint = false
                                playerControlsVisible = true
                                controlsActivityNonce++
                            }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        PlayerGlyph("unlock", Color.White, 18.dp)
                        Text("Tap to unlock", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }

                if (loading) {
                    Text(
                        "Loading",
                        color = Color.White.copy(alpha = 0.82f),
                        fontSize = 10.sp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                error?.let {
                    Text(
                        it,
                        color = Color(0xFFFFC857),
                        fontSize = 11.sp,
                        modifier = Modifier.align(Alignment.Center).padding(18.dp)
                    )
                }
            }
        }

        if (!isLandscape) {
            Column(
                Modifier.fillMaxWidth().weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = playerContentHorizontalPadding, vertical = 13.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        item.title,
                        color = PlayerText,
                        fontSize = playerContentTitleSize,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = PlayerRoboto,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Info  ›",
                        color = Color(0xFFBDBDBD),
                        fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .clickable { showInfo = !showInfo }
                            .padding(horizontal = 5.dp, vertical = 8.dp)
                    )
                }
                Row(
                    modifier = Modifier.padding(top = 3.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item.rating.takeIf { it.isNotBlank() }?.let {
                        FlixoraGoldenRating(it, 12.sp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        listOf(
                            item.releaseDate.ifBlank { item.year },
                            when (item.subjectType) {
                                1 -> "Movie"
                                2 -> "Web Series"
                                3 -> "Drama"
                                4 -> "Anime"
                                6 -> "TV Show"
                                else -> if (item.isSeries) "Series" else "Movie"
                            }
                        ).filter { it.isNotBlank() }.joinToString("  •  "),
                        color = PlayerMuted,
                        fontSize = 12.sp,
                        fontFamily = PlayerRoboto,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                val playerInfoDescription = item.description.ifBlank {
                    playbackDetail?.optString("description").orEmpty().ifBlank {
                        playbackDetail?.optJSONObject("item")?.optString("description").orEmpty()
                    }
                }
                if (showInfo) {
                    Text(
                        playerInfoDescription.ifBlank { "No description available." },
                        color = PlayerMuted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                }

                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    PlayerAction(if (isSaved) "saved" else "add", if (isSaved) "Remove from list" else "Add to list", gold) {
                        if (isSaved) {
                            SavedMediaRepository.remove(context, item.id)
                        } else {
                            SavedMediaRepository.add(context, item)
                        }
                        isSaved = !isSaved
                        Toast.makeText(context, if (isSaved) "Added to Saved" else "Removed from Saved", Toast.LENGTH_SHORT).show()
                    }
                    PlayerAction("share", "Share", gold) {
                        val share = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, item.title); putExtra(Intent.EXTRA_TEXT, item.title) }
                        context.startActivity(Intent.createChooser(share, "Share ${item.title}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    PlayerAction("download", "Download", gold) {
                        downloadSeason = selectedSeason
                        downloadEpisodes = setOf(selectedEpisode)
                        downloadResource = selectedStream?.label ?: streams.firstOrNull()?.label.orEmpty()
                        showDownloadDialog = true
                    }
                    PlayerAction("downloads", "View downloads", gold, onOpenDownloads)
                }

                Spacer(Modifier.height(18.dp))
                Text("Resources", color = PlayerText, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                // Keep every distinct playable stream. Do not hide streams just because
                // their provider metadata has no recognizable language name.
                // Keep separate quality/source URLs, but collapse exact duplicate URLs only.
                val availableResources = streams.filter { it.url.isNotBlank() }.distinctBy { it.url }
                if (availableResources.isNotEmpty()) {
                    val currentResource = availableResources.firstOrNull { it.url == selectedStream?.url }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 9.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(PlayerPanel)
                            .border(BorderStroke(1.dp, gold.copy(alpha = 0.55f)), RoundedCornerShape(12.dp))
                            .clickable { showResourcePanel = !showResourcePanel }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                currentResource?.let { playerQualityLabel(it) } ?: "Choose resource",
                                color = PlayerText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = PlayerRoboto
                            )
                            Text(
                                "${availableResources.size} playable resource(s)",
                                color = PlayerMuted,
                                fontSize = 10.sp,
                                fontFamily = PlayerRoboto
                            )
                        }
                        Text(if (showResourcePanel) "Close  ×" else "Change  ⌄", color = gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (showResourcePanel) {
                        Dialog(
                            onDismissRequest = { showResourcePanel = false },
                            properties = DialogProperties(usePlatformDefaultWidth = false)
                        ) {
                            Column(
                                Modifier.fillMaxWidth(0.86f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xF0121212))
                                    .border(BorderStroke(1.2.dp, gold.copy(alpha = 0.82f)), RoundedCornerShape(6.dp))
                                    .padding(16.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("AVAILABLE RESOURCES", color = gold, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), fontFamily = PlayerRoboto)
                                    Text("‹ Back", color = PlayerMuted, fontSize = 12.sp, modifier = Modifier.clickable { showResourcePanel = false }.padding(4.dp), fontFamily = PlayerRoboto)
                                }
                                Spacer(Modifier.height(8.dp))
                                availableResources.forEachIndexed { index, stream ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            // Selecting a resource changes the actual ExoPlayer source;
                                            // preserve the current playback position while the new URL prepares.
                                            val active = player
                                            if (active != null && active.duration > 0L) {
                                                playbackPosition = active.currentPosition.coerceAtLeast(0L)
                                            }
                                            failedStreamUrls = emptySet()
                                            playbackRecoveryAttempts = 0
                                            selectedStream = stream
                                            streamRevision += 1
                                            showResourcePanel = false
                                        }.padding(vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(playerQualityLabel(stream), color = PlayerText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = PlayerRoboto)
                                            Text(
                                                stream.kind.uppercase(),
                                                color = PlayerMuted,
                                                fontSize = 10.sp,
                                                fontFamily = PlayerRoboto
                                            )
                                        }
                                        if (selectedStream?.url == stream.url) Text("✓", color = gold, fontWeight = FontWeight.Bold, fontFamily = PlayerRoboto)
                                    }
                                    if (index != availableResources.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
                                }
                            }
                        }
                    }
                } else {
                    Text("No playable resources available.", color = PlayerMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                }

                if (item.isSeries && seasons.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Episodes (" + seasons.sumOf { it.second.size } + ")",
                        color = PlayerText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SelectorChip("All", false) { showAllEpisodesPanel = true }
                        seasons.forEach { season ->
                            SelectorChip(
                                "Season " + season.first.toString().padStart(2, '0'),
                                selectedSeason == season.first
                            ) {
                                selectedSeason = season.first
                                selectedEpisode = 0
                            }
                        }
                    }
                    val visibleEpisodes = seasons.firstOrNull { it.first == selectedSeason }?.second.orEmpty()
                        .map { selectedSeason to it }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        visibleEpisodes.forEach { pair ->
                            SelectorChip(
                                pair.second.toString().padStart(2, '0'),
                                selectedSeason == pair.first && selectedEpisode == pair.second
                            ) {
                                selectedSeason = pair.first
                                selectedEpisode = pair.second
                                scope.launch { resolve(selectedSeason, selectedEpisode) }
                            }
                        }
                    }
                }

                if (showDownloadDialog) {
        Dialog(
            onDismissRequest = { if (!downloadStarting) showDownloadDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                Modifier.fillMaxSize()
                    .navigationBarsPadding()
                    .padding(bottom = 56.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
            val eps = seasons.firstOrNull { it.first == downloadSeason }?.second.orEmpty()
            Column(
                Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.78f)
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                    .background(Color(0xFF101010))
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("FLIXORA", color = gold, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                        Text("DOWNLOAD MANAGER", color = PlayerMuted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("×", color = PlayerMuted, fontSize = 28.sp,
                        modifier = Modifier.clickable(enabled = !downloadStarting) { showDownloadDialog = false }.padding(horizontal = 5.dp))
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C1D20)).padding(13.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Resources", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("  FLIXORA QUALITY", color = gold.copy(alpha = 0.9f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) {
                                val selectedDownloadStreamIndex = streams.indexOfFirst { it.label == downloadResource }
                                val selectedDownloadStream = streams.getOrNull(selectedDownloadStreamIndex)
                                    ?: streams.firstOrNull()
                                val downloadLanguageName = selectedDownloadStream?.let {
                                    playerAudioLanguageName(it, item.language)
                                } ?: playerLanguageName(item.language).ifBlank { "Select resource" }
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, Color(0xFF4A4A4A), RoundedCornerShape(8.dp))
                                        .clickable {
                                            if (streams.size > 1) {
                                                val nextIndex = if (selectedDownloadStreamIndex < 0) 0
                                                    else (selectedDownloadStreamIndex + 1) % streams.size
                                                downloadResource = streams[nextIndex].label
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        downloadLanguageName,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1
                                    )
                                    if (streams.size > 1) Text("↻", color = PlayerMuted, fontSize = 15.sp)
                                }
                            }
                            if (item.isSeries && seasons.isNotEmpty()) Box(Modifier.weight(1f)) {
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).border(1.dp, Color(0xFF4A4A4A), RoundedCornerShape(8.dp)).clickable { downloadSeasonExpanded = true }.padding(horizontal = 10.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Season ${downloadSeason.toString().padStart(2, '0')}", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text("⌄", color = PlayerMuted, fontSize = 16.sp)
                                }
                                DropdownMenu(expanded = downloadSeasonExpanded, onDismissRequest = { downloadSeasonExpanded = false }) {
                                    seasons.forEach { season -> DropdownMenuItem(text = { Text("Season ${season.first.toString().padStart(2, '0')}") }, onClick = { downloadSeason = season.first; downloadEpisodes = emptySet(); downloadSeasonExpanded = false }) }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("480P", "720P", "1080P").forEach { quality ->
                                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                    .background(if (downloadQuality == quality) Color(0xFF4B3A18) else Color(0xFF2B2C30))
                                    .border(1.dp, if (downloadQuality == quality) gold else Color.Transparent, RoundedCornerShape(8.dp))
                                    .clickable { downloadQuality = quality }.padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center) {
                                    Text(quality, color = if (downloadQuality == quality) gold else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (item.isSeries) {
                        eps.forEach { ep ->
                            Row(Modifier.fillMaxWidth().clickable {
                                downloadEpisodes = if (ep in downloadEpisodes) downloadEpisodes - ep else downloadEpisodes + ep
                            }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                val checked = ep in downloadEpisodes
                                Box(Modifier.size(22.dp).clip(CircleShape).background(if (checked) gold else Color.Transparent)
                                    .border(1.5.dp, if (checked) gold else PlayerMuted, CircleShape), contentAlignment = Alignment.Center) {
                                    if (checked) Text("✓", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text("S${downloadSeason.toString().padStart(2, '0')} E${ep.toString().padStart(2, '0')}", color = Color.White, fontSize = 16.sp)
                                    Text(
                                        listOfNotNull(
                                            downloadMetadata[ep]?.first?.takeIf { it > 0L }?.let(::formatPlayerDownloadBytes)
                                                ?: if (downloadMetadataLoading) null else "Size on download",
                                            downloadMetadata[ep]?.second?.takeIf { it > 0L }?.let { playerTime(it * 1000L) },
                                            downloadQuality
                                        ).joinToString(" • "),
                                        color = PlayerMuted, fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    } else {
                        Text(item.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 18.dp))
                        Text(
                            listOfNotNull(
                                downloadMetadata[0]?.first?.takeIf { it > 0L }?.let(::formatPlayerDownloadBytes)
                                    ?: if (downloadMetadataLoading) null else "Size on download",
                                downloadMetadata[0]?.second?.takeIf { it > 0L }?.let { playerTime(it * 1000L) },
                                downloadQuality
                            ).joinToString(" • "),
                            color = PlayerMuted, fontSize = 11.sp
                        )
                    }
                    if (downloadProgressRecords.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF201B10)).border(1.dp, gold.copy(alpha = 0.55f), RoundedCornerShape(14.dp)).padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("DOWNLOAD PROGRESS", color = gold, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                                Spacer(Modifier.weight(1f))
                                Text("${downloadProgressRecords.count { it.status == \"Completed\" }}/${downloadProgressRecords.size} complete", color = PlayerMuted, fontSize = 10.sp)
                            }
                            downloadProgressRecords.forEach { record ->
                                val percent = record.percent
                                Spacer(Modifier.height(9.dp))
                                Text(record.subtitle.ifBlank { record.title }, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF39342A))) {
                                    Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().background(Brush.horizontalGradient(listOf(Color(0xFFB8860B), Color(0xFFFFE6A0), gold))))
                                }
                                Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("$percent%", color = gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.weight(1f))
                                    Text(if (record.status == "Completed") "Completed" else if (record.status == "Failed") "Failed" else "${String.format("%.2f", record.speed / 1024.0 / 1024.0)} MB/s", color = PlayerMuted, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().background(Color(0xFF111111)).padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (item.isSeries) {
                        val allEpisodesSelected = downloadEpisodes.size == eps.size && eps.isNotEmpty()
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFF292929))
                                .border(1.dp, gold.copy(alpha = 0.8f), RoundedCornerShape(9.dp))
                                .clickable(enabled = !downloadStarting) {
                                    downloadEpisodes = if (allEpisodesSelected) emptySet() else eps.toSet()
                                }.padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (allEpisodesSelected) "✓  Deselect All" else "□  Select All", color = gold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Text(item.title.take(18), color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    }
                    Box(Modifier.weight(1.7f).clip(RoundedCornerShape(9.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFFB8860B), Color(0xFFFFE6A0), Color(0xFFD6AD45))))
                        .clickable(enabled = !downloadStarting && (!item.isSeries || downloadEpisodes.isNotEmpty())) {
                            downloadStarting = true
                            scope.launch {
                                try {
                                    val detail = playbackDetail ?: SparkBoxCoreRepository.playDetail(item)
                                    val targets = if (item.isSeries) downloadEpisodes.sorted() else listOf(0)
                                    var started = 0
                                    val queuedIds = mutableSetOf<String>()
                                    fun isDirectDownload(stream: PlayerStream): Boolean {
                                        val path = stream.url.substringBefore("?").lowercase()
                                        return path.endsWith(".mp4") || path.endsWith(".m3u8") ||
                                            stream.kind.lowercase() in listOf("mp4", "file", "direct", "hls", "m3u8")
                                    }
                                    val preferredSubtitleLanguage = when {
                                        importedSubtitleEnabled -> importedSubtitle?.language.orEmpty()
                                        else -> subtitles.firstOrNull { it.label == selectedSubtitle }?.language
                                            ?: subtitles.firstOrNull()?.language.orEmpty()
                                    }
                                    for (episode in targets) {
                                        val episodePayload = runCatching {
                                            SparkBoxCoreRepository.streamsFast(detail, if (item.isSeries) downloadSeason else 0, if (item.isSeries) episode else 0, item.isSeries)
                                        }.getOrNull()
                                        val options = (episodePayload?.let { parsePlayerStreams(it) }.orEmpty() +
                                            if (item.isSeries) emptyList() else streams + listOfNotNull(selectedStream)).distinctBy { it.url }
                                        val qualityMatchedOptions = options.filter {
                                            isDirectDownload(it) && playerDownloadQualityMatches(it, downloadQuality)
                                        }
                                        val stream = qualityMatchedOptions.firstOrNull { it.label == downloadResource }
                                            ?: qualityMatchedOptions.firstOrNull()
                                        if (stream != null) {
                                            var episodeSubtitleTracks = episodePayload?.let { parsePlayerSubtitles(it) }.orEmpty()
                                            if (preferredSubtitleLanguage.equals("bn", true) && episodeSubtitleTracks.none { it.language.equals("bn", true) }) {
                                                episodeSubtitleTracks = episodeSubtitleTracks + BanglaSubtitleRepository.findForPlayback(
                                                    context, item.title, item.year, item.isSeries, downloadSeason, episode
                                                ).map { PlayerSubtitle(it.label, it.url, "bn") }
                                            }
                                            var subtitleDocument = if (episode == selectedEpisode && importedSubtitleEnabled) {
                                                importedSubtitle
                                            } else {
                                                val matchingSubtitle = episodeSubtitleTracks.firstOrNull {
                                                    it.language.equals(preferredSubtitleLanguage, true) ||
                                                        playerLanguageName(it.language).equals(playerLanguageName(preferredSubtitleLanguage), true)
                                                } ?: if (preferredSubtitleLanguage.isBlank()) episodeSubtitleTracks.firstOrNull() else null
                                                matchingSubtitle?.let { track ->
                                                    runCatching { loadPlayerSubtitleDocument(context, track) }
                                                        .onFailure { android.util.Log.w("FLIXORA_DOWNLOAD", "Subtitle sidecar could not be fetched", it) }
                                                        .getOrNull()
                                                }
                                            }
                                            // If the active player/source did not provide a downloadable
                                            // subtitle track, fetch the matching language from the same
                                            // FLIXORA subtitle provider service before queuing the video.
                                            if (subtitleDocument == null) {
                                                runCatching {
                                                    val providerOptions = SubtitleProviderRepository.search(
                                                        item.title, item.year, item.isSeries, downloadSeason, episode
                                                    )
                                                    val preferred = providerOptions.firstOrNull {
                                                        it.language.equals(preferredSubtitleLanguage, true)
                                                    } ?: providerOptions.firstOrNull {
                                                        it.language.equals("en", true)
                                                    } ?: providerOptions.firstOrNull()
                                                    preferred?.let {
                                                        SubtitleProviderRepository.download(
                                                            context, it, item.isSeries, downloadSeason, episode
                                                        )
                                                    }
                                                }.onSuccess { fetched ->
                                                    if (fetched != null) subtitleDocument = fetched
                                                }.onFailure {
                                                    android.util.Log.w("FLIXORA_DOWNLOAD", "Provider subtitle could not be saved for offline playback", it)
                                                }
                                            }
                                            val label = if (item.isSeries) "S${downloadSeason.toString().padStart(2, '0')} E${episode.toString().padStart(2, '0')}" else item.title
                                            val metadata = downloadMetadata[episode]
                                            queuedIds += FlixoraDownloadStore.enqueue(
                                                context, item.title, label, item.cover, stream.url, stream.headers, downloadQuality,
                                                metadata?.second ?: 0L, item.rating, if (item.isSeries) "Series" else "Movie",
                                                subtitleDocument?.toSrtText(), subtitleDocument?.language ?: preferredSubtitleLanguage,
                                                stream.quality.ifBlank { stream.label }
                                            )
                                            started++
                                        }
                                    }
                                    Toast.makeText(context, if (started > 0) "$started download(s) added" else "No direct MP4/HLS source is available for this selection.", Toast.LENGTH_LONG).show()
                                    if (started > 0) {
                                        downloadQueuedIds = downloadQueuedIds + queuedIds
                                        downloadProgressRecords = queuedIds.mapNotNull { FlixoraDownloadStore.get(context, it) }
                                    }
                                } catch (failure: Exception) {
                                    Toast.makeText(context, failure.message ?: "Download could not start", Toast.LENGTH_LONG).show()
                                } finally { downloadStarting = false }
                            }
                        }.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                        Text(if (downloadStarting) "Preparing…" else "↓  Download", color = Color(0xFF080808), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            }
        }
    }

    if (showAllEpisodesPanel) {
                    Dialog(
                        onDismissRequest = { showAllEpisodesPanel = false },
                        properties = DialogProperties(usePlatformDefaultWidth = false)
                    ) {
                        Column(
                            Modifier.fillMaxWidth(0.88f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xF0121212))
                                .border(BorderStroke(1.2.dp, gold.copy(alpha = 0.84f)), RoundedCornerShape(8.dp))
                                .padding(16.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("ALL EPISODES", color = gold, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), fontFamily = PlayerRoboto)
                                Text("‹ Back", color = PlayerMuted, fontSize = 12.sp, modifier = Modifier.clickable { showAllEpisodesPanel = false }.padding(4.dp), fontFamily = PlayerRoboto)
                            }
                            Spacer(Modifier.height(8.dp))
                            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                                seasons.forEach { season ->
                                    Text("SEASON " + season.first.toString().padStart(2, '0'), color = gold, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp), fontFamily = PlayerRoboto)
                                    season.second.forEach { episode ->
                                        Row(
                                            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    selectedSeason = season.first
                                                    selectedEpisode = episode
                                                    showAllEpisodesPanel = false
                                                    scope.launch { resolve(season.first, episode) }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Episode " + episode.toString().padStart(2, '0'), color = PlayerText, fontSize = 13.sp, modifier = Modifier.weight(1f), fontFamily = PlayerRoboto)
                                            if (selectedSeason == season.first && selectedEpisode == episode) Text("✓", color = gold, fontWeight = FontWeight.Bold, fontFamily = PlayerRoboto)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))
                genreRecommendationRows.forEach { (sectionTitle, sectionItems) ->
                    Spacer(Modifier.height(18.dp))
                    Text(
                        sectionTitle,
                        color = PlayerText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = PlayerRoboto
                    )
                    PlayerRecommendationRail(
                        items = sectionItems,
                        onItemClick = onItemClick
                    )
                }
            }
        }
    }
    }
}


@Composable
private fun PlayerRecommendationRail(
    items: List<FlixoraMediaItem>,
    onItemClick: (FlixoraMediaItem) -> Unit
) {
    val context = LocalContext.current
    val railState = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.foundation.lazy.LazyRow(
        state = railState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(items, key = { _, related -> "player-extra-recommended-${related.id}" }) { index, related ->
            Column(
                modifier = Modifier.width(104.dp).clickable { onItemClick(related) }
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .background(Color(0xFF191919))
                        .border(
                            BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
                            RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    coil.compose.AsyncImage(
                        model = coil.request.ImageRequest.Builder(context)
                            .data(related.cover.ifBlank { related.backdrop })
                            .size(360, 540)
                            .crossfade(false)
                            .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                            .build(),
                        contentDescription = related.title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                        .background(Color(0xFF292929))
                        .padding(horizontal = 5.dp, vertical = 5.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        related.title,
                        color = PlayerText,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium,
                        fontFamily = PlayerRoboto
                    )
                }
            }
        }
    }
}

private class PlayerSystemVolumeController(context: Context) {
    private val audioManager = context.applicationContext
        .getSystemService(Context.AUDIO_SERVICE) as AudioManager

    val currentPercent: Int
        get() {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            return ((current.toFloat() / max) * 100f).toInt().coerceIn(0, 100)
        }

    // Adjust the real Android media stream. Android displays its native volume UI.
    fun adjustBySteps(steps: Int): Int {
        if (steps == 0) return currentPercent
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val target = (current - steps).coerceIn(0, max)
        if (target != current) {
            audioManager.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                target,
                AudioManager.FLAG_SHOW_UI
            )
        }
        return currentPercent
    }

    fun release() = Unit
}
@Composable
private fun PlayerGestureSurface(
    player: ExoPlayer?,
    volumeController: PlayerSystemVolumeController?,
    context: Context,
    activity: Activity?,
    isLandscape: Boolean,
    sceneLocked: Boolean,
    onSeek: (Long) -> Unit,
    onScreenTap: () -> Unit,
    onLockedTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val gestureScope = rememberCoroutineScope()
    val currentOnSeek = rememberUpdatedState(onSeek)
    val currentOnScreenTap = rememberUpdatedState(onScreenTap)
    val currentOnLockedTap = rememberUpdatedState(onLockedTap)
    var lastTapAt by remember { mutableStateOf(0L) }
    var lastTapSide by remember { mutableStateOf(-1) }
    var singleTapJob by remember { mutableStateOf<Job?>(null) }
    var brightness by remember(activity) {
        mutableStateOf(activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f)
    }
    var feedbackType by remember { mutableStateOf("") }
    var feedbackSide by remember { mutableStateOf(-1) }
    var sweepPreviewActive by remember { mutableStateOf(false) }
    var feedbackProgress by remember { mutableStateOf(0f) }
    var volumePercent by remember(player) { mutableStateOf(volumeController?.currentPercent ?: 0) }
    var feedbackNonce by remember { mutableStateOf(0) }

    LaunchedEffect(feedbackNonce) {
        val nonceAtStart = feedbackNonce
        if (feedbackType.isNotEmpty()) {
            kotlinx.coroutines.delay(1050)
            if (feedbackNonce == nonceAtStart) feedbackType = ""
        }
    }

    Box(modifier = modifier.pointerInput(player, isLandscape, activity, sceneLocked) {
        val topSafeZone = with(density) { 40.dp.toPx() }
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.position.y <= topSafeZone) {
                waitForUpOrCancellation()
                return@awaitEachGesture
            }
            val start = down.position
            if (sceneLocked) {
                val lockedUp = waitForUpOrCancellation()
                if (lockedUp != null) currentOnLockedTap.value()
                return@awaitEachGesture
            }
            val pointerId = down.id
            val downAt = SystemClock.uptimeMillis()
            var movedVertically = false
            var movedHorizontally = false
            var longPressed = false
            var pendingVerticalDelta = 0f
            var previousY = start.y
            var previousX = start.x
            var totalHorizontalDelta = 0f
            var horizontalReleased = false
            var holdJob: Job? = null
            var released = false

            while (!released && !movedVertically && !movedHorizontally && !longPressed) {
                val remainingLongPress = (500L - (SystemClock.uptimeMillis() - downAt)).coerceAtLeast(1L)
                val event = withTimeoutOrNull(remainingLongPress) { awaitPointerEvent() }
                if (event == null) {
                    longPressed = true
                    val rightSide = start.x >= size.width / 2f
                    val activePlayer = player
                    if (activePlayer != null) {
                        if (rightSide) {
                            val originalSpeed = activePlayer.playbackParameters.speed
                            activePlayer.setPlaybackSpeed(maxOf(originalSpeed, 2.5f))
                            feedbackType = "Fast forward"
                            feedbackSide = 1
                            feedbackNonce++
                            holdJob = gestureScope.launch {
                                try {
                                    while (isActive) kotlinx.coroutines.delay(100)
                                } finally {
                                    activePlayer.setPlaybackSpeed(originalSpeed)
                                }
                            }
                        } else {
                            feedbackType = "Rewind"
                            feedbackSide = 0
                            feedbackNonce++
                            holdJob = gestureScope.launch {
                                while (isActive) {
                                    currentOnSeek.value((activePlayer.currentPosition - 2_000L).coerceAtLeast(0L))
                                    kotlinx.coroutines.delay(250)
                                }
                            }
                        }
                    }
                    break
                }
                val change = event.changes.firstOrNull { it.id == pointerId } ?: continue
                val delta = change.position - start
                if (kotlin.math.abs(delta.y) > touchSlop && kotlin.math.abs(delta.y) > kotlin.math.abs(delta.x)) {
                    movedVertically = true
                    pendingVerticalDelta = delta.y
                    previousY = change.position.y
                    change.consume()
                } else if (kotlin.math.abs(delta.x) > touchSlop && kotlin.math.abs(delta.x) > kotlin.math.abs(delta.y)) {
                    movedHorizontally = true
                    totalHorizontalDelta = delta.x
                    previousX = change.position.x
                    horizontalReleased = !change.pressed
                    change.consume()
                } else if (!change.pressed) {
                    released = true
                }
            }

            if (movedHorizontally) {
                val activePlayer = player
                if (activePlayer != null && activePlayer.duration > 0L) {
                    val duration = activePlayer.duration
                    // Capture the playback position as soon as the swipe becomes a seek.
                    val sweepStartPosition = activePlayer.currentPosition.coerceIn(0L, duration)
                    val sweepSensitivityMs = minOf(duration, 120_000L)
                    var sweepTargetPosition = sweepStartPosition
                    fun updateSweepPreview() {
                        sweepPreviewActive = true
                        val deltaMs = (totalHorizontalDelta / size.width.coerceAtLeast(1).toFloat() * sweepSensitivityMs).toLong()
                        sweepTargetPosition = (sweepStartPosition + deltaMs).coerceIn(0L, duration)
                        val actualDelta = sweepTargetPosition - sweepStartPosition
                        val direction = if (actualDelta < 0L) "−" else "+"
                        feedbackType = "$direction${playerTime(kotlin.math.abs(actualDelta))}  ${playerTime(sweepTargetPosition)} / ${playerTime(duration)}"
                        feedbackSide = if (actualDelta < 0L) 0 else 1
                        feedbackNonce++
                    }
                    updateSweepPreview()
                    // Update the preview continuously while the same finger is moving.
                    while (!horizontalReleased) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        totalHorizontalDelta += change.position.x - previousX
                        previousX = change.position.x
                        updateSweepPreview()
                        change.consume()
                        horizontalReleased = !change.pressed
                    }
                    // Commit exactly the previewed position when the finger is lifted.
                    currentOnSeek.value(sweepTargetPosition)
                }
            } else if (movedVertically) {
                sweepPreviewActive = false
                // Right-side vertical swipe controls device media volume; left side controls brightness.
                val volumeSide = start.x >= size.width / 2f
                feedbackType = if (volumeSide) "Volume" else "Brightness"
                feedbackSide = if (volumeSide) 1 else 0
                if (volumeSide) volumePercent = volumeController?.currentPercent ?: volumePercent
                feedbackProgress = if (volumeSide) volumePercent / 100f else brightness
                feedbackNonce++
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    val deltaY = change.position.y - previousY
                    previousY = change.position.y
                    pendingVerticalDelta += deltaY
                    val stepSize = with(density) { 14.dp.toPx() }
                    val steps = (pendingVerticalDelta / stepSize).toInt()
                    if (steps != 0 && volumeSide) {
                        volumePercent = volumeController?.adjustBySteps(steps) ?: volumePercent
                        feedbackProgress = volumePercent / 100f
                        pendingVerticalDelta -= steps * stepSize
                        feedbackNonce++
                    } else if (steps != 0) {
                        brightness = (brightness - steps * 0.035f).coerceIn(0.02f, 1f)
                        activity?.window?.attributes = activity.window.attributes.apply { screenBrightness = brightness }
                        feedbackProgress = brightness
                        pendingVerticalDelta -= steps * stepSize
                        feedbackNonce++
                    }
                    change.consume()
                    if (!change.pressed) break
                }
                feedbackNonce++
            } else if (longPressed) {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) break
                }
                holdJob?.cancel()
                feedbackType = ""
            } else {
                val now = SystemClock.uptimeMillis()
                val side = if (start.x < size.width / 2f) 0 else 1
                if (now - lastTapAt <= 320L && side == lastTapSide && now - downAt < 500L) {
                    player?.let { active ->
                        val target = if (side == 0) (active.currentPosition - 10_000L).coerceAtLeast(0L)
                        else (active.currentPosition + 10_000L).coerceAtMost(active.duration.coerceAtLeast(0L))
                        currentOnSeek.value(target)
                    }
                    feedbackType = if (side == 0) "−10s" else "+10s"
                    sweepPreviewActive = false
                    feedbackSide = side
                    feedbackNonce++
                    singleTapJob?.cancel()
                    lastTapAt = 0L
                    lastTapSide = -1
                } else {
                    singleTapJob?.cancel()
                    lastTapAt = now
                    lastTapSide = side
                    singleTapJob = gestureScope.launch {
                        kotlinx.coroutines.delay(330)
                        currentOnScreenTap.value()
                    }
                }
            }
        }
    }) {
        if (feedbackType == "Volume" || feedbackType == "Brightness") {
            Column(
                Modifier.align(if (feedbackSide == 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                PlayerGlyph(if (feedbackType == "Volume") "audio" else "brightness", Color.White, 20.dp)
                Canvas(Modifier.width(7.dp).height(116.dp)) {
                    val progress = feedbackProgress.coerceIn(0f, 1f)
                    val barWidth = size.width
                    val radius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.24f),
                        topLeft = Offset(0f, 0f),
                        size = Size(barWidth, size.height),
                        cornerRadius = radius
                    )
                    val filledHeight = size.height * progress
                    if (filledHeight > 0f) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(0f, size.height - filledHeight),
                            size = Size(barWidth, filledHeight),
                            cornerRadius = radius
                        )
                    }
                }
                Text(
                    if (feedbackType == "Brightness") "${(feedbackProgress.coerceAtLeast(0f) * 100).toInt()}%" else "",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else if (feedbackType.startsWith("−") || feedbackType.startsWith("+")) {
            Text(
                text = feedbackType,
                modifier = Modifier.align(if (sweepPreviewActive) Alignment.Center else if (feedbackSide == 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 40.dp),
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PlayerRoboto
            )
        } else if (feedbackType == "Fast forward" || feedbackType == "Rewind") {
            Row(
                Modifier.align(if (feedbackSide == 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 28.dp)
                    .padding(horizontal = 17.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                PlayerGlyph(if (feedbackSide == 0) "rewind" else "forward", Color.White, 27.dp)
                Text(feedbackType, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}


@Composable
private fun PlayerIconButton(glyph: String, accent: Color, surface: Color, onClick: () -> Unit, large: Boolean = false) {
    Box(Modifier.padding(horizontal = 3.dp).size(if (large) 58.dp else 42.dp).clip(CircleShape).background(surface).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        PlayerGlyph(glyph, accent, if (large) 29.dp else 21.dp)
    }
}
@Composable
private fun PlayerGlyph(name: String, color: Color, iconSize: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / 24f; val sy = size.height / 24f
            fun p(x: Float, y: Float) = Offset(x * sx, y * sy)
            val sw = 1.9.dp.toPx()
            when (name) {
                "rewind", "forward" -> {
                    val rev = name == "rewind"
                    drawArc(color, if (rev) 205f else -25f, 250f, false, Offset(3f*sx,3f*sy), Size(18f*sx,18f*sy), style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = StrokeCap.Round))
                    val arrow = Path().apply { if (rev) { moveTo(3f*sx,8f*sy); lineTo(3f*sx,3f*sy); lineTo(8f*sx,4f*sy) } else { moveTo(21f*sx,8f*sy); lineTo(21f*sx,3f*sy); lineTo(16f*sx,4f*sy) } }
                    drawPath(arrow,color,style=androidx.compose.ui.graphics.drawscope.Stroke(sw,cap=StrokeCap.Round))
                }
                "play" -> drawPath(Path().apply { moveTo(7f*sx,4f*sy); lineTo(19f*sx,12f*sy); lineTo(7f*sx,20f*sy); close() },color)
                "pause" -> { drawRoundRect(color,Offset(6f*sx,4f*sy),Size(4f*sx,16f*sy),androidx.compose.ui.geometry.CornerRadius(1f*sx)); drawRoundRect(color,Offset(14f*sx,4f*sy),Size(4f*sx,16f*sy),androidx.compose.ui.geometry.CornerRadius(1f*sx)) }
                "fullscreen" -> { listOf(Triple(4f to 9f,4f to 4f,9f to 4f),Triple(15f to 4f,20f to 4f,20f to 9f),Triple(4f to 15f,4f to 20f,9f to 20f),Triple(15f to 20f,20f to 20f,20f to 15f)).forEach { (a,b,c) -> drawLine(color,p(a.first,a.second),p(b.first,b.second),sw,cap=StrokeCap.Round); drawLine(color,p(b.first,b.second),p(c.first,c.second),sw,cap=StrokeCap.Round) } }
                "subtitle" -> { drawRoundRect(color,Offset(2f*sx,4f*sy),Size(20f*sx,16f*sy),androidx.compose.ui.geometry.CornerRadius(3f*sx),style=androidx.compose.ui.graphics.drawscope.Stroke(sw)); drawLine(color,p(6f,10f),p(11f,10f),sw); drawLine(color,p(13f,10f),p(18f,10f),sw); drawLine(color,p(6f,14f),p(10f,14f),sw); drawLine(color,p(14f,14f),p(18f,14f),sw) }
                "lock", "unlock" -> {
                    drawRoundRect(color, Offset(4f*sx,10f*sy), Size(16f*sx,11f*sy), androidx.compose.ui.geometry.CornerRadius(2f*sx), style=androidx.compose.ui.graphics.drawscope.Stroke(sw))
                    if (name == "lock") {
                        drawArc(color, 180f, 180f, false, Offset(7f*sx,4f*sy), Size(10f*sx,12f*sy), style=androidx.compose.ui.graphics.drawscope.Stroke(sw, cap=StrokeCap.Round))
                    } else {
                        drawArc(color, 205f, 130f, false, Offset(7f*sx,4f*sy), Size(10f*sx,12f*sy), style=androidx.compose.ui.graphics.drawscope.Stroke(sw, cap=StrokeCap.Round))
                    }
                    drawCircle(color,1.2f*sx,p(12f,15f))
                }
                "brightness" -> { drawCircle(color,5f*sx,p(12f,12f),style=androidx.compose.ui.graphics.drawscope.Stroke(sw)); for(i in 0..7){val angle=i*Math.PI/4; drawLine(color,p((12+8*kotlin.math.cos(angle)).toFloat(),(12+8*kotlin.math.sin(angle)).toFloat()),p((12+10*kotlin.math.cos(angle)).toFloat(),(12+10*kotlin.math.sin(angle)).toFloat()),sw,cap=StrokeCap.Round)} }
                "audio" -> { drawPath(Path().apply { moveTo(3f*sx,9f*sy); lineTo(7f*sx,9f*sy); lineTo(12f*sx,5f*sy); lineTo(12f*sx,19f*sy); lineTo(7f*sx,15f*sy); lineTo(3f*sx,15f*sy); close() },color); drawArc(color,-50f,100f,false,Offset(9f*sx,6f*sy),Size(12f*sx,12f*sy),style=androidx.compose.ui.graphics.drawscope.Stroke(sw)) }
                "settings" -> { drawCircle(color,7f*sx,p(12f,12f),style=androidx.compose.ui.graphics.drawscope.Stroke(sw)); drawCircle(color,2f*sx,p(12f,12f)); for(i in 0..7){val angle=i*Math.PI/4; drawLine(color,p((12+8*kotlin.math.cos(angle)).toFloat(),(12+8*kotlin.math.sin(angle)).toFloat()),p((12+10*kotlin.math.cos(angle)).toFloat(),(12+10*kotlin.math.sin(angle)).toFloat()),sw,cap=StrokeCap.Round)} }
                "pip" -> { drawRoundRect(color,Offset(2f*sx,4f*sy),Size(20f*sx,16f*sy),androidx.compose.ui.geometry.CornerRadius(2f*sx),style=androidx.compose.ui.graphics.drawscope.Stroke(sw)); drawRoundRect(color,Offset(11f*sx,11f*sy),Size(8f*sx,6f*sy),androidx.compose.ui.geometry.CornerRadius(1f*sx)) }
                "fit" -> { drawRoundRect(color,Offset(2f*sx,5f*sy),Size(20f*sx,14f*sy),androidx.compose.ui.geometry.CornerRadius(2f*sx),style=androidx.compose.ui.graphics.drawscope.Stroke(sw)); drawLine(color,p(5f,12f),p(19f,12f),sw) }
                "back" -> { drawLine(color,p(19f,12f),p(5f,12f),sw,cap=StrokeCap.Round); drawLine(color,p(5f,12f),p(12f,5f),sw,cap=StrokeCap.Round); drawLine(color,p(5f,12f),p(12f,19f),sw,cap=StrokeCap.Round) }
                "previous", "next" -> { val rev=name=="previous"; drawLine(color,p(if(rev)18f else 6f,4f),p(if(rev)18f else 6f,20f),sw); val path=Path().apply { if(rev){moveTo(15f*sx,5f*sy);lineTo(6f*sx,12f*sy);lineTo(15f*sx,19f*sy)}else{moveTo(9f*sx,5f*sy);lineTo(18f*sx,12f*sy);lineTo(9f*sx,19f*sy)};close() }; drawPath(path,color) }
                "add", "saved" -> { drawRoundRect(color,Offset(3f*sx,3f*sy),Size(18f*sx,18f*sy),androidx.compose.ui.geometry.CornerRadius(3f*sx),style=androidx.compose.ui.graphics.drawscope.Stroke(sw)); drawLine(color,p(12f,7f),p(12f,17f),sw); drawLine(color,p(7f,12f),p(17f,12f),sw) }
                "share" -> { drawCircle(color,2.5f*sx,p(6f,12f)); drawCircle(color,2.5f*sx,p(18f,5f)); drawCircle(color,2.5f*sx,p(18f,19f)); drawLine(color,p(8f,11f),p(16f,6f),sw); drawLine(color,p(8f,13f),p(16f,18f),sw) }
                "download", "downloads" -> { drawLine(color,p(12f,3f),p(12f,15f),sw,cap=StrokeCap.Round); drawLine(color,p(7f,10f),p(12f,15f),sw,cap=StrokeCap.Round); drawLine(color,p(17f,10f),p(12f,15f),sw,cap=StrokeCap.Round); drawLine(color,p(4f,20f),p(20f,20f),sw,cap=StrokeCap.Round) }
                else -> drawCircle(color,7f*sx,p(12f,12f),style=androidx.compose.ui.graphics.drawscope.Stroke(sw))
            }
        }
        if (name == "rewind" || name == "forward") Text("10",color=color,fontSize=7.sp,fontWeight=FontWeight.Bold)
    }
}
@Composable
private fun PlayerControlPill(glyph:String,label:String,onClick:()->Unit) {
    Row(Modifier.padding(start=7.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xAA111111)).clickable(onClick=onClick).padding(horizontal=10.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
        PlayerGlyph(glyph,Color(0xFFD6AD55),18.dp); Spacer(Modifier.width(5.dp)); Text(label,color=Color.White,fontSize=10.sp)
    }
}
@Composable
private fun PlayerAction(glyph:String,label:String,accent:Color,onClick:()->Unit) {
    Row(Modifier.clip(RoundedCornerShape(22.dp)).background(Color(0xFF202020)).clickable(onClick=onClick).padding(horizontal=15.dp,vertical=11.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        PlayerGlyph(glyph,accent,18.dp)
        Text(label,color=Color.White,fontSize=12.sp,fontWeight=FontWeight.Medium,maxLines=1)
    }
}
private fun playerLanguageName(raw:String, fallback:String = ""):String {
    val names = mapOf(
        "hi" to "Hindi", "hin" to "Hindi", "hindi" to "Hindi",
        "bn" to "Bangla", "ben" to "Bangla", "bangla" to "Bangla", "bengali" to "Bangla", "বাংলা" to "Bangla",
        "en" to "English", "eng" to "English", "english" to "English",
        "ur" to "Urdu", "urd" to "Urdu", "urdu" to "Urdu",
        "ko" to "Korean", "kor" to "Korean", "korean" to "Korean",
        "ja" to "Japanese", "jpn" to "Japanese", "japanese" to "Japanese",
        "zh" to "Chinese", "zho" to "Chinese", "chi" to "Chinese", "chinese" to "Chinese",
        "ta" to "Tamil", "tam" to "Tamil", "tamil" to "Tamil",
        "te" to "Telugu", "tel" to "Telugu", "telugu" to "Telugu",
        "ar" to "Arabic", "ara" to "Arabic", "arabic" to "Arabic",
        "es" to "Spanish", "spa" to "Spanish", "spanish" to "Spanish",
        "fr" to "French", "fra" to "French", "french" to "French",
        "de" to "German", "deu" to "German", "ger" to "German", "german" to "German",
        "pt" to "Portuguese", "por" to "Portuguese", "portuguese" to "Portuguese",
        "ru" to "Russian", "rus" to "Russian", "russian" to "Russian",
        "tr" to "Turkish", "tur" to "Turkish", "turkish" to "Turkish",
        "it" to "Italian", "ita" to "Italian", "italian" to "Italian",
        "nl" to "Dutch", "nld" to "Dutch", "dutch" to "Dutch",
        "pl" to "Polish", "pol" to "Polish", "polish" to "Polish",
        "th" to "Thai", "tha" to "Thai", "thai" to "Thai",
        "id" to "Indonesian", "ind" to "Indonesian", "indonesian" to "Indonesian",
        "ms" to "Malay", "msa" to "Malay", "malay" to "Malay",
        "fa" to "Persian", "fas" to "Persian", "persian" to "Persian",
        "kn" to "Kannada", "kan" to "Kannada", "kannada" to "Kannada",
        "ml" to "Malayalam", "mal" to "Malayalam", "malayalam" to "Malayalam",
        "vi" to "Vietnamese", "vie" to "Vietnamese", "vietnamese" to "Vietnamese",
        "tl" to "Filipino", "fil" to "Filipino", "filipino" to "Filipino",
        "uk" to "Ukrainian", "ukr" to "Ukrainian", "el" to "Greek", "ell" to "Greek",
        "he" to "Hebrew", "heb" to "Hebrew", "sv" to "Swedish", "swe" to "Swedish",
        "no" to "Norwegian", "nor" to "Norwegian", "da" to "Danish", "dan" to "Danish",
        "fi" to "Finnish", "fin" to "Finnish", "cs" to "Czech", "ces" to "Czech",
        "hu" to "Hungarian", "hun" to "Hungarian", "ro" to "Romanian", "ron" to "Romanian",
        "bg" to "Bulgarian", "bul" to "Bulgarian", "hr" to "Croatian", "hrv" to "Croatian",
        "sr" to "Serbian", "srp" to "Serbian", "sk" to "Slovak", "slk" to "Slovak",
        "sl" to "Slovenian", "slv" to "Slovenian", "et" to "Estonian", "est" to "Estonian",
        "lv" to "Latvian", "lav" to "Latvian", "lt" to "Lithuanian", "lit" to "Lithuanian"
    )
    fun resolve(source:String):String? {
        val ignored = setOf("und", "unknown", "null", "n/a", "audio", "aduio", "subtitle", "subtitles", "track")
        // Normalize provider labels such as eng_AAC, hi-IN, and "Hindi · 2.0".
        val tokens = source.trim().lowercase()
            .split(Regex("[·•|,/()\\[\\]{}:_\\s-]+"))
        for (rawToken in tokens) {
            val token = rawToken.trim('.', ':', ';', '_')
            if (token.isBlank() || token in ignored) continue
            names[token]?.let { return it }
        }
        return null
    }
    return resolve(raw) ?: resolve(fallback) ?: "Unknown language"
}

private fun playerResourceLanguageName(stream: PlayerStream): String? {
    if (stream.language.contains("original", ignoreCase = true) ||
        stream.label.contains("original", ignoreCase = true)
    ) return null
    return listOf(stream.language, stream.label)
        .filter { it.isNotBlank() }
        .firstNotNullOfOrNull { candidate ->
            playerLanguageName(candidate).takeIf { it != "Unknown language" }
        }
}

private fun playerAudioLanguageName(stream: PlayerStream, fallback: String = ""): String {
    // Prefer a resolved language over generic provider wording such as "Original Audio".
    listOf(stream.language, stream.label, fallback).forEach { candidate ->
        if (candidate.isBlank()) return@forEach
        val resolved = playerLanguageName(candidate)
        if (resolved != "Unknown language") return resolved
    }
    return if (stream.language.contains("original", true) || stream.label.contains("original", true)) {
        "Original (language unavailable)"
    } else {
        "Language unavailable"
    }
}

private fun playerQualityLabel(stream: PlayerStream):String {
    val source = stream.quality + " " + stream.label + " " + Uri.parse(stream.url).lastPathSegment.orEmpty()
    val resolution = Regex("(?i)\\b(2160|1440|1080|720|576|480|360)\\s*p?\\b").find(source)?.groupValues?.getOrNull(1)
    if (resolution != null) return resolution + "p"
    if (Regex("(?i)\\b4k\\b").containsMatchIn(source)) return "2160p"
    return "Auto"
}
private fun subtitleLanguageCode(label:String):String=when(playerLanguageName(label)) {
    "Hindi"->"hi";"Bangla"->"bn";"English"->"en";"Urdu"->"ur";"Korean"->"ko";"Japanese"->"ja";"Chinese"->"zh";"Tamil"->"ta";"Telugu"->"te";"Arabic"->"ar";"Spanish"->"es";"French"->"fr";"German"->"de";"Portuguese"->"pt";"Russian"->"ru";"Turkish"->"tr";"Italian"->"it";"Dutch"->"nl";"Polish"->"pl";"Thai"->"th";"Indonesian"->"id";"Malay"->"ms";"Persian"->"fa";"Kannada"->"kn";"Malayalam"->"ml";"Vietnamese"->"vi";"Filipino"->"tl";"Ukrainian"->"uk";"Greek"->"el";"Hebrew"->"he";"Swedish"->"sv";"Norwegian"->"no";"Danish"->"da";"Finnish"->"fi";"Czech"->"cs";"Hungarian"->"hu";"Romanian"->"ro";"Bulgarian"->"bg";"Croatian"->"hr";"Serbian"->"sr";"Slovak"->"sk";"Slovenian"->"sl";"Estonian"->"et";"Latvian"->"lv";"Lithuanian"->"lt";else->label.take(3).lowercase()
}
private fun formatPlayerDownloadBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun playerTime(ms: Long): String {
    val t = ms.coerceAtLeast(0L) / 1000L
    return (t / 3600).toString() + ":" + ((t / 60) % 60).toString().padStart(2, '0') + ":" + (t % 60).toString().padStart(2, '0')
}

@Composable
private fun SelectorChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) PlayerBackground else PlayerText,
        modifier = Modifier.clip(RoundedCornerShape(18.dp))
            .background(if (selected) PlayerText else PlayerPanel)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        fontSize = 12.sp
    )
}


internal data class FlixoraMiniPlayerSession(
    val item: FlixoraMediaItem,
    val player: ExoPlayer,
    val streams: List<PlayerStream>,
    val subtitles: List<PlayerSubtitle>,
    val seasons: List<Pair<Int, List<Int>>>,
    val selectedSeason: Int,
    val selectedEpisode: Int,
    val selectedStream: PlayerStream?,
    val streamRevision: Int,
    val playbackDetail: JSONObject?,
    val selectedSubtitle: String?,
    val playbackSpeed: Float,
    val fitMode: Int
)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun MiniPlayerLayer(
    session: FlixoraMiniPlayerSession?,
    isSystemPipMode: Boolean,
    onExpand: (FlixoraMiniPlayerSession) -> Unit,
    onClose: (FlixoraMiniPlayerSession) -> Unit
) {
    val activeSession = session ?: return
    var playing by remember(activeSession.player) { mutableStateOf(activeSession.player.isPlaying) }
    DisposableEffect(activeSession.player) {
        val observedPlayer = activeSession.player
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        observedPlayer.addListener(listener)
        playing = observedPlayer.isPlaying
        onDispose { observedPlayer.removeListener(listener) }
    }

    if (isSystemPipMode) {
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    player = activeSession.player
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { view ->
                view.player = activeSession.player
                view.useController = true
                view.showController()
            },
            modifier = Modifier.fillMaxSize().background(Color.Black)
        )
    } else {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val miniWidth = (maxWidth * 0.58f)
                .coerceIn(180.dp, 280.dp)
                .coerceAtMost(maxWidth - 16.dp)
            val miniHeight = miniWidth * (9f / 16f) + 32.dp
            val maxRight = (maxWidth - miniWidth - 8.dp).coerceAtLeast(8.dp)
            val maxBottom = (maxHeight - miniHeight - 8.dp).coerceAtLeast(8.dp)
            var miniRight by remember(activeSession.player) { mutableStateOf(14.dp) }
            var miniBottom by remember(activeSession.player) { mutableStateOf(92.dp) }
            val right = miniRight.coerceIn(8.dp, maxRight)
            val bottom = miniBottom.coerceIn(8.dp, maxBottom)
            val miniTitle = if (activeSession.item.isSeries) {
                "${activeSession.item.title} · S${activeSession.selectedSeason.toString().padStart(2, '0')} E${activeSession.selectedEpisode.toString().padStart(2, '0')}"
            } else {
                activeSession.item.title
            }

            Column(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = -right, y = -bottom)
                    .width(miniWidth)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.Black)
                    .border(1.dp, Color(0x99D6AD55), RoundedCornerShape(13.dp))
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .height(32.dp)
                        .background(Color(0xFF171717))
                        .padding(start = 7.dp, end = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        Modifier
                            .weight(1f)
                            .pointerInput(activeSession.player, maxRight, maxBottom) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val dx = with(density) { dragAmount.x.toDp() }
                                    val dy = with(density) { dragAmount.y.toDp() }
                                    miniRight = (miniRight - dx).coerceIn(8.dp, maxRight)
                                    miniBottom = (miniBottom - dy).coerceIn(8.dp, maxBottom)
                                }
                            }
                            .clickable { onExpand(activeSession) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("⋮", color = Color(0xFFFFD76A), fontSize = 17.sp)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            miniTitle,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    Text(
                        if (playing) "Ⅱ" else "▶",
                        color = Color(0xFFFFD76A),
                        fontSize = 16.sp,
                        modifier = Modifier.clickable {
                            if (activeSession.player.isPlaying) activeSession.player.pause()
                            else activeSession.player.play()
                        }.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    Text(
                        "⤢",
                        color = Color.White,
                        fontSize = 16.sp,
                        modifier = Modifier.clickable { onExpand(activeSession) }
                            .padding(horizontal = 5.dp, vertical = 4.dp)
                    )
                    Text(
                        "×",
                        color = Color.White,
                        fontSize = 19.sp,
                        modifier = Modifier.clickable { onClose(activeSession) }
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                Box(
                    Modifier.fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                ) {
                    AndroidView(
                        factory = { viewContext ->
                            PlayerView(viewContext).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                player = activeSession.player
                                setShutterBackgroundColor(android.graphics.Color.BLACK)
                            }
                        },
                        update = { view -> view.player = activeSession.player },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}


@Composable
private fun FlixoraGlassToggle(enabled: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.width(46.dp).height(25.dp).clip(RoundedCornerShape(20.dp))
            .background(if (enabled) Color(0xFFD6AD55) else Color(0xFF555555))
            .clickable { onChange(!enabled) }.padding(3.dp),
        contentAlignment = if (enabled) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(Modifier.size(19.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun FlixoraReferenceSubtitlePopup(
    modifier: Modifier,
    isLandscape: Boolean,
    streams: List<PlayerStream>,
    subtitles: List<PlayerSubtitle>,
    importedSubtitle: FlixoraSubtitleDocument?,
    importedEnabled: Boolean,
    selectedSubtitle: String?,
    selectedStream: PlayerStream?,
    providerOptions: List<FlixoraSubtitleOption>,
    providerLoading: Boolean,
    providerMessage: String?,
    bilingualEnabled: Boolean,
    delayMs: Long,
    onBilingualChange: (Boolean) -> Unit,
    onSelectStream: (PlayerStream) -> Unit,
    onSelectSubtitle: (String) -> Unit,
    onSelectImported: () -> Unit,
    onToggleSubtitle: (Boolean) -> Unit,
    onSearch: () -> Unit,
    onDownload: (FlixoraSubtitleOption) -> Unit,
    onImport: () -> Unit,
    onStyle: () -> Unit,
    onDelayChange: (Long) -> Unit,
    onClose: () -> Unit
) {
    val gold = Color(0xFFD6AD55)
    val line = Color.White.copy(alpha = 0.13f)
    Row(
        modifier.clip(RoundedCornerShape(13.dp))
            .background(Color(0xB8090909))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(13.dp))
    ) {
        Column(Modifier.weight(0.92f).fillMaxHeight()) {
            Text("Audio", color = Color.White, fontSize = if (isLandscape) 22.sp else 19.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 17.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 17.dp)) {
                streams.distinctBy { it.language.ifBlank { it.label } }.forEach { stream ->
                    val name = playerLanguageName(stream.language.ifBlank { stream.label })
                    if (name != "Unknown language") {
                        Row(Modifier.fillMaxWidth().clickable { onSelectStream(stream) }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(name, color = if (selectedStream == stream) gold else Color.White,
                                fontSize = if (isLandscape) 17.sp else 14.sp, modifier = Modifier.weight(1f))
                            if (selectedStream == stream) Text("✓", color = gold, fontSize = 20.sp)
                        }
                    }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(line))
        Column(Modifier.weight(1.38f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(start = 17.dp, end = 13.dp, top = 15.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Subtitle", color = Color.White, fontSize = if (isLandscape) 22.sp else 19.sp, modifier = Modifier.weight(1f))
                Text("‹ Back", color = gold, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onClose).padding(horizontal = 8.dp, vertical = 6.dp))
                FlixoraGlassToggle(selectedSubtitle != null || importedEnabled, onToggleSubtitle)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Bilingual", color = Color.White, fontSize = if (isLandscape) 17.sp else 14.sp, modifier = Modifier.weight(1f))
                FlixoraGlassToggle(bilingualEnabled, onBilingualChange)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 17.dp)) {
                if (subtitles.isEmpty() && importedSubtitle == null) {
                    Text("No subtitle tracks found. Use Download to search Bangla and other languages.", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp, modifier = Modifier.padding(vertical = 8.dp))
                }
                subtitles.forEach { subtitle ->
                    val language = playerLanguageName(subtitle.language.ifBlank { subtitle.label })
                    if (language != "Unknown language") {
                        Row(Modifier.fillMaxWidth().clickable { onSelectSubtitle(subtitle.label) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(language, color = if (selectedSubtitle == subtitle.label) gold else Color.White,
                                fontSize = if (isLandscape) 17.sp else 14.sp, modifier = Modifier.weight(1f))
                            if (selectedSubtitle == subtitle.label) Text("✓", color = gold, fontSize = 20.sp)
                        }
                    }
                }
                if (importedSubtitle != null && selectedSubtitle == null) {
                    Row(Modifier.fillMaxWidth().clickable(onClick = onSelectImported).padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(if (importedSubtitle.language == "und") "Imported subtitle" else playerLanguageName(importedSubtitle.language),
                            color = if (importedEnabled) gold else Color.White, fontSize = if (isLandscape) 17.sp else 14.sp,
                            modifier = Modifier.weight(1f))
                        if (importedEnabled) Text("✓", color = gold, fontSize = 20.sp)
                    }
                }
                providerOptions.forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable(enabled = !providerLoading) { onDownload(option) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(playerLanguageName(option.language), color = Color.White, fontSize = 13.sp)
                            Text(option.provider + " · " + option.releaseName.take(26), color = Color.White.copy(alpha = 0.58f), fontSize = 10.sp, maxLines = 1)
                        }
                        Text("↓", color = gold, fontSize = 18.sp)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable(onClick = onSearch).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (providerLoading) "Searching…" else "Download", color = Color.White, fontSize = if (isLandscape) 16.sp else 13.sp, modifier = Modifier.weight(1f))
                    Text("›", color = Color.White, fontSize = 24.sp)
                }
                Row(Modifier.fillMaxWidth().clickable(onClick = onImport).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Import from device", color = gold, fontSize = 12.sp)
                }
                if (providerMessage != null) Text(providerMessage, color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp, modifier = Modifier.padding(vertical = 5.dp))
            }
            Column {
                Row(Modifier.fillMaxWidth().height(1.dp).background(line)) {}
                Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(0.85f).fillMaxHeight().clickable(onClick = onStyle).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Text("▧ Style", color = Color.White, fontSize = if (isLandscape) 16.sp else 13.sp)
                    }
                    Box(Modifier.width(1.dp).height(42.dp).background(line))
                    Column(Modifier.weight(1.4f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                            Text("−", color = gold, fontSize = 22.sp, modifier = Modifier.clickable { onDelayChange((delayMs - 500L).coerceAtLeast(-10000L)) }.padding(horizontal = 8.dp))
                            Text(String.format(java.util.Locale.US, "%+.1fs", delayMs / 1000.0), color = Color.White, fontSize = 11.sp)
                            Text("+", color = gold, fontSize = 22.sp, modifier = Modifier.clickable { onDelayChange((delayMs + 500L).coerceAtMost(10000L)) }.padding(horizontal = 8.dp))
                        }
                        Text("Reset", color = PlayerMuted, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally).clickable { onDelayChange(0L) })
                    }
                }
            }
        }
    }
}
