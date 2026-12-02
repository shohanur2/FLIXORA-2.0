package com.example.flixora20

import android.net.Uri
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import android.app.PictureInPictureParams
import android.os.Build
import android.content.res.Configuration
import android.content.pm.ActivityInfo
import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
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
import org.json.JSONObject

private val OpenSansFont = FontFamily(
    Font(R.font.open_sans_variable, FontWeight.W300),
    Font(R.font.open_sans_variable, FontWeight.W400),
    Font(R.font.open_sans_variable, FontWeight.W500),
    Font(R.font.open_sans_variable, FontWeight.W600),
    Font(R.font.open_sans_variable, FontWeight.W700),
    Font(R.font.open_sans_variable, FontWeight.W800)
)

private val PlayerBackground = Color(0xFF080808)
private val PlayerPanel = Color(0xFF191919)
private val PlayerText = Color.White
private val PlayerMuted = Color(0xFF9A9A9A)

private data class PlayerStream(
    val label: String,
    val url: String,
    val kind: String,
    val headers: Map<String, String>
)

private data class PlayerSubtitle(val label: String, val url: String)

@Composable
fun MovieBoxDetailsScreen(
    item: FlixoraMediaItem,
    onBack: () -> Unit,
    onPlay: () -> Unit
) {
    var detail by remember(item.id) { mutableStateOf<JSONObject?>(null) }
    var loading by remember(item.id) { mutableStateOf(true) }
    LaunchedEffect(item.id) {
        loading = true
        detail = runCatching { SparkBoxCoreRepository.detailRich(item) }.getOrNull()
        loading = false
    }
    val richItem = detail?.optJSONObject("item")
    val description = richItem?.optString("description")
        ?.takeIf { !it.isNullOrBlank() } ?: item.description

    Column(
        modifier = Modifier.fillMaxSize().background(PlayerBackground).statusBarsPadding()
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
            Text("FLIXORA", color = PlayerText, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont, modifier = Modifier.padding(end = 4.dp))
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
            Text(item.title, color = PlayerText, fontSize = 23.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
            Spacer(Modifier.height(8.dp))
            Text(
                listOf(item.year, item.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }, if (item.isSeries) "Series" else "Movie")
                    .filterNotNull().filter { it.isNotBlank() }.joinToString("  •  "),
                color = PlayerMuted,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(12.dp))
            Text(
                description.ifBlank { if (loading) "Loading details…" else "No description available." },
                color = PlayerMuted,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(20.dp))
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(Color.White).clickable(onClick = onPlay).padding(15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("▶  Watch Now", color = PlayerBackground, fontWeight = FontWeight.Bold)
            }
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
fun MovieBoxPlayerScreen(item: FlixoraMediaItem, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var streams by remember(item.id) { mutableStateOf<List<PlayerStream>>(emptyList()) }
    var subtitles by remember(item.id) { mutableStateOf<List<PlayerSubtitle>>(emptyList()) }
    var seasons by remember(item.id) { mutableStateOf<List<Pair<Int, List<Int>>>>(emptyList()) }
    var selectedSeason by remember(item.id) { mutableStateOf(1) }
    var selectedEpisode by remember(item.id) { mutableStateOf(1) }
    var selectedStream by remember(item.id) { mutableStateOf<PlayerStream?>(null) }
    var streamRevision by remember(item.id) { mutableStateOf(0) }
    var playbackDetail by remember(item.id) { mutableStateOf<JSONObject?>(null) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var loading by remember(item.id) { mutableStateOf(true) }
    var error by remember(item.id) { mutableStateOf<String?>(null) }
    var playbackPosition by remember(item.id) { mutableStateOf(0L) }
    var playbackDuration by remember(item.id) { mutableStateOf(0L) }
    var playing by remember(item.id) { mutableStateOf(true) }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val activity = context as? Activity

    LaunchedEffect(player) {
        while (true) {
            player?.let { active ->
                playbackPosition = active.currentPosition.coerceAtLeast(0L)
                playbackDuration = active.duration.takeIf { it > 0L } ?: 0L
                playing = active.isPlaying
            }
            kotlinx.coroutines.delay(350)
        }
    }

    suspend fun resolve(season: Int, episode: Int) {
        loading = true
        error = null
        try {
            val detail = playbackDetail ?: SparkBoxCoreRepository.playDetail(item).also { playbackDetail = it }
            val result = SparkBoxCoreRepository.streams(
                detail, season, episode, item.isSeries
            )
            val rawLinks = result.optJSONArray("links")
            val parsed = buildList {
                if (rawLinks != null) for (i in 0 until rawLinks.length()) {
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
                    add(PlayerStream(link.optString("label"), url, link.optString("kind"), headers))
                }
            }
            if (parsed.isEmpty()) throw IllegalStateException("MovieBox returned no playable streams.")
            streams = parsed
            val rawSubs = result.optJSONArray("subtitles")
            subtitles = buildList {
                if (rawSubs != null) for (i in 0 until rawSubs.length()) {
                    val sub = rawSubs.optJSONObject(i) ?: continue
                    val url = sub.optString("url")
                    if (url.startsWith("http")) add(PlayerSubtitle(sub.optString("label"), url))
                }
            }
            selectedStream = parsed.first()
            streamRevision += 1
        } catch (e: Exception) {
            error = e.message ?: "Could not resolve MovieBox stream."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(item.id) {
        try {
            if (item.isSeries) {
                val result = SparkBoxCoreRepository.seasons(item.id)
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
                if (parsed.isEmpty()) throw IllegalStateException("No playable seasons or episodes were returned.")
                seasons = parsed
                selectedSeason = parsed.first().first
                selectedEpisode = parsed.first().second.first()
            }
            resolve(selectedSeason, selectedEpisode)
        } catch (failure: Exception) {
            error = failure.message ?: "Could not load this MovieBox title."
            loading = false
        }
    }

    LaunchedEffect(selectedStream, subtitles, streamRevision) {
        val stream = selectedStream ?: return@LaunchedEffect
        runCatching {
            val httpFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(stream.headers)
            val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
            val nextPlayer = ExoPlayer.Builder(context)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
            val subtitleConfigs = subtitles.mapIndexedNotNull { index, subtitle ->
                val path = Uri.parse(subtitle.url).lastPathSegment.orEmpty().lowercase()
                val mime = when {
                    path.endsWith(".vtt") -> "text/vtt"
                    path.endsWith(".ttml") || path.endsWith(".xml") -> "application/ttml+xml"
                    path.endsWith(".srt") -> "application/x-subrip"
                    else -> null
                } ?: return@mapIndexedNotNull null
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.url))
                    .setMimeType(mime)
                    .setLanguage(subtitle.label)
                    .setSelectionFlags(if (index == 0) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
            val mediaBuilder = MediaItem.Builder().setUri(stream.url)
            when (stream.kind.lowercase()) {
                "hls" -> mediaBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                "dash" -> mediaBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
                "mp4" -> mediaBuilder.setMimeType(MimeTypes.VIDEO_MP4)
            }
            val mediaItem = mediaBuilder
                .setSubtitleConfigurations(subtitleConfigs)
                .build()
            nextPlayer.setMediaItem(mediaItem)
            nextPlayer.prepare()
            nextPlayer.playWhenReady = true
            player = nextPlayer
        }.onFailure { error = it.message ?: "Player could not start." }
    }

    DisposableEffect(player) {
        val activePlayer = player
        onDispose { activePlayer?.release() }
    }

    Column(Modifier.fillMaxSize().background(PlayerBackground)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("‹  Back", color = PlayerText, modifier = Modifier.clickable(onClick = onBack))
            Spacer(Modifier.weight(1f))
            Text("FLIXORA PLAYER", color = PlayerText, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
        }
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            AndroidView(
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        this.player = player
                    }
                },
                update = { it.player = player },
                modifier = Modifier.fillMaxSize()
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("‹  Back", color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(18.dp))
                            .background(Color.Black.copy(alpha = 0.22f))
                            .clickable(onClick = onBack)
                            .padding(horizontal = 12.dp, vertical = 8.dp))
                    Spacer(Modifier.weight(1f))
                    if (loading) Text("Loading…", color = Color.White, fontSize = 11.sp)
                }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (playing) "Ⅱ" else "▶", color = Color.White, fontSize = 20.sp,
                            modifier = Modifier.clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.20f))
                                .clickable { player?.let { active -> if (active.isPlaying) active.pause() else active.play() } }
                                .padding(horizontal = 12.dp, vertical = 7.dp))
                        Slider(
                            value = if (playbackDuration > 0L) playbackPosition.toFloat().coerceIn(0f, playbackDuration.toFloat()) else 0f,
                            onValueChange = { value ->
                                playbackPosition = value.toLong()
                                if (playbackDuration > 0L) player?.seekTo(value.toLong())
                            },
                            valueRange = 0f..(playbackDuration.coerceAtLeast(1L).toFloat()),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White.copy(alpha = 0.92f),
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                                activeTickColor = Color.Transparent,
                                inactiveTickColor = Color.Transparent
                            )
                        )
                        Text("${playbackPosition / 60000}:${((playbackPosition / 1000) % 60).toString().padStart(2, '0')}",
                            color = Color.White, fontSize = 10.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        Text("PiP", color = Color.White, fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.20f))
                                .clickable {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        activity?.enterPictureInPictureMode(PictureInPictureParams.Builder().build())
                                    }
                                }.padding(horizontal = 12.dp, vertical = 7.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isLandscape) "Portrait" else "Landscape", color = Color.White, fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.20f))
                                .clickable {
                                    activity?.requestedOrientation = if (isLandscape)
                                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                }.padding(horizontal = 12.dp, vertical = 7.dp))
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).padding(16.dp)) {
            Text(item.title, color = PlayerText, fontSize = 19.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
            Spacer(Modifier.height(5.dp))
            Text(
                if (item.isSeries) "Season $selectedSeason  •  Episode $selectedEpisode" else "Movie",
                color = PlayerMuted, fontSize = 12.sp
            )
            if (loading) {
                Spacer(Modifier.height(14.dp))
                Text("Resolving MovieBox streams…", color = PlayerMuted, fontSize = 13.sp)
            }
            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = Color(0xFFFFC857), fontSize = 12.sp)
                Text("Retry", color = PlayerText, modifier = Modifier.clickable {
                    scope.launch { resolve(selectedSeason, selectedEpisode) }
                }.padding(top = 10.dp))
            }
            if (item.isSeries && seasons.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("Seasons", color = PlayerText, fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    seasons.forEach { season ->
                        SelectorChip("Season ${season.first}", selectedSeason == season.first) {
                            selectedSeason = season.first
                            selectedEpisode = season.second.first()
                            scope.launch { resolve(selectedSeason, selectedEpisode) }
                        }
                    }
                }
                val episodes = seasons.firstOrNull { it.first == selectedSeason }?.second.orEmpty()
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    episodes.forEach { ep ->
                        SelectorChip("E$ep", selectedEpisode == ep) {
                            selectedEpisode = ep
                            scope.launch { resolve(selectedSeason, selectedEpisode) }
                        }
                    }
                }
            }
            if (streams.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("Audio / Quality", color = PlayerText, fontWeight = FontWeight.SemiBold)
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    streams.forEach { stream ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .background(if (selectedStream == stream) Color(0xFF303030) else PlayerPanel)
                                .clickable { selectedStream = stream }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stream.label.ifBlank { stream.kind.uppercase() }, color = PlayerText, fontSize = 12.sp)
                            Spacer(Modifier.weight(1f))
                            if (selectedStream == stream) Text("✓", color = PlayerText)
                        }
                    }
                }
            }
        }
    }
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
