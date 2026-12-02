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
import androidx.compose.foundation.layout.BoxWithConstraints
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

    var showLanguagePanel by remember(item.id) { mutableStateOf(false) }
    var showQualityPanel by remember(item.id) { mutableStateOf(false) }
    var showSubtitlePanel by remember(item.id) { mutableStateOf(false) }
    var showInfo by remember(item.id) { mutableStateOf(false) }
    var playbackSpeed by remember(item.id) { mutableStateOf(1f) }
    var fitMode by remember(item.id) { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    val gold = Color(0xFFD6AD55)
    val glass = Color(0x7A000000)

    Column(Modifier.fillMaxSize().background(PlayerBackground)) {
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
                        start = if (isLandscape) 18.dp else 10.dp,
                        end = if (isLandscape) 18.dp else 10.dp,
                        top = 8.dp,
                        bottom = if (isLandscape) 10.dp else 5.dp
                    ),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayerIconButton("‹", Color.White, glass, onBack)
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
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
                        if (streams.isNotEmpty()) {
                            PlayerIconButton("♫", gold, glass, {
                                showLanguagePanel = !showLanguagePanel
                                showQualityPanel = false
                                showSubtitlePanel = false
                            })
                        }
                        PlayerIconButton("⚙", Color.White, glass, {
                            showLanguagePanel = !showLanguagePanel
                            showQualityPanel = false
                            showSubtitlePanel = false
                        })
                        if (isLandscape) {
                            PlayerIconButton(
                                selectedStream?.label?.take(4)?.uppercase() ?: "HD",
                                gold,
                                glass,
                                {
                                    showQualityPanel = !showQualityPanel
                                    showLanguagePanel = false
                                    showSubtitlePanel = false
                                }
                            )
                        }
                    }

                    if (isLandscape) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerIconButton(
                                "↶10", Color.White, glass,
                                { player?.let { it.seekTo((it.currentPosition - 10000L).coerceAtLeast(0L)) } }
                            )
                            Spacer(Modifier.width(22.dp))
                            PlayerIconButton(
                                if (playing) "Ⅱ" else "▶", gold, glass,
                                { player?.let { if (it.isPlaying) it.pause() else it.play() } },
                                true
                            )
                            Spacer(Modifier.width(22.dp))
                            PlayerIconButton(
                                "↷10", Color.White, glass,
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
                            Slider(
                                value = if (playbackDuration > 0L)
                                    playbackPosition.toFloat().coerceIn(0f, playbackDuration.toFloat())
                                else 0f,
                                onValueChange = {
                                    playbackPosition = it.toLong()
                                    if (playbackDuration > 0L) player?.seekTo(it.toLong())
                                },
                                valueRange = 0f..playbackDuration.coerceAtLeast(1L).toFloat(),
                                modifier = Modifier.weight(1f).padding(horizontal = 7.dp).height(25.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = gold,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.34f),
                                    activeTickColor = Color.Transparent,
                                    inactiveTickColor = Color.Transparent
                                )
                            )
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
                                if (playing) "Ⅱ" else "▶", Color.White, glass,
                                { player?.let { if (it.isPlaying) it.pause() else it.play() } }
                            )
                            if (item.isSeries) {
                                PlayerIconButton(
                                    "|◀", Color.White, glass,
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
                                    "▶|", Color.White, glass,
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
                                PlayerIconButton("▣", gold, glass, {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        activity?.enterPictureInPictureMode(PictureInPictureParams.Builder().build())
                                    }
                                })
                            } else {
                                PlayerControlPill("▣", "Fit") {
                                    fitMode = when (fitMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                }
                                PlayerControlPill("CC", "Subtitles") {
                                    showSubtitlePanel = !showSubtitlePanel
                                    showLanguagePanel = false
                                    showQualityPanel = false
                                }
                            }
                            PlayerIconButton(if (isLandscape) "⛶" else "⛶", Color.White, glass, {
                                activity?.requestedOrientation =
                                    if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            })
                        }
                    }
                }

                if (showLanguagePanel || showQualityPanel || showSubtitlePanel) {
                    Column(
                        Modifier.align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = if (isLandscape) 86.dp else 48.dp)
                            .width(235.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color(0xD9161616))
                            .padding(14.dp)
                    ) {
                        when {
                            showLanguagePanel -> {
                                Text("AUDIO LANGUAGE", color = gold, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                if (streams.isEmpty()) {
                                    Text("Original audio", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                                } else streams.forEach { stream ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable { selectedStream = stream; showLanguagePanel = false }
                                            .padding(vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(stream.label.ifBlank { stream.kind.uppercase() }, color = Color.White, fontSize = 12.sp)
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
                                            selectedStream = stream
                                            showQualityPanel = false
                                        }.padding(vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(stream.label.ifBlank { stream.kind.uppercase() }, color = Color.White, fontSize = 12.sp)
                                        Spacer(Modifier.weight(1f))
                                        if (selectedStream == stream) Text("✓", color = gold)
                                    }
                                }
                            }
                            else -> {
                                Text("SUBTITLES", color = gold, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                Text("Off", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                                if (subtitles.isEmpty()) {
                                    Text("No subtitle tracks available", color = PlayerMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                                } else subtitles.forEach { subtitle ->
                                    Text(
                                        subtitle.label,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(top = 7.dp)
                                    )
                                }
                            }
                        }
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
                    .padding(horizontal = 16.dp, vertical = 13.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title,
                        color = PlayerText,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = OpenSansFont,
                        maxLines = 1,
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
                Text(
                    listOf(
                        item.rating.takeIf { it.isNotBlank() }?.let { "★ " + it },
                        item.releaseDate.ifBlank { item.year },
                        when (item.subjectType) {
                            1 -> "Movie"
                            2 -> "Web Series"
                            3 -> "Drama"
                            4 -> "Anime"
                            6 -> "TV Show"
                            else -> if (item.isSeries) "Series" else "Movie"
                        }
                    ).filterNotNull().filter { it.isNotBlank() }.joinToString("  •  "),
                    color = PlayerMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 3.dp, bottom = 10.dp)
                )
                if (showInfo && item.description.isNotBlank()) {
                    Text(item.description, color = PlayerMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                }

                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    PlayerAction("＋", "Add to list", gold)
                    PlayerAction("↗", "Share", gold)
                    PlayerAction("⇩", "Download", gold)
                    PlayerAction("▤", "View downloads", gold)
                }

                Spacer(Modifier.height(18.dp))
                Text("Resources", color = PlayerText, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                if (streams.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        streams.forEach { stream ->
                            SelectorChip(
                                stream.label.ifBlank { stream.kind.uppercase() },
                                selectedStream == stream
                            ) { selectedStream = stream }
                        }
                    }
                } else {
                    Text("Audio resources will appear here when available.", color = PlayerMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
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
                        SelectorChip("All", selectedEpisode == 0) { selectedEpisode = 0 }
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
                    val visibleEpisodes = if (selectedEpisode == 0) {
                        seasons.flatMap { season -> season.second.map { season.first to it } }
                    } else {
                        seasons.firstOrNull { it.first == selectedSeason }?.second.orEmpty()
                            .map { selectedSeason to it }
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        visibleEpisodes.forEach { pair ->
                            SelectorChip(
                                if (selectedEpisode == 0) "S" + pair.first + " · " + pair.second.toString().padStart(2, '0')
                                else pair.second.toString().padStart(2, '0'),
                                selectedSeason == pair.first && selectedEpisode == pair.second
                            ) {
                                selectedSeason = pair.first
                                selectedEpisode = pair.second
                                scope.launch { resolve(selectedSeason, selectedEpisode) }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))
                Text("For You", color = PlayerText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Related Movies",
                    color = PlayerText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 14.dp)
                )
                Text("Recommended titles", color = PlayerMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
                Text(
                    "Recommended for You",
                    color = PlayerText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 18.dp)
                )
            }
        }
    }
}


@Composable
private fun PlayerIconButton(glyph: String, accent: Color, surface: Color, onClick: () -> Unit, large: Boolean = false) {
    Box(Modifier.padding(horizontal=3.dp).clip(CircleShape).background(surface).clickable(onClick=onClick)
        .padding(if(large) 15.dp else 9.dp),contentAlignment=Alignment.Center) {
        Text(glyph,color=accent,fontSize=if(large)24.sp else 17.sp,fontWeight=FontWeight.SemiBold)
    }
}
@Composable
private fun PlayerControlPill(glyph:String,label:String,onClick:()->Unit) {
    Row(Modifier.padding(start=7.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xAA111111))
        .clickable(onClick=onClick).padding(horizontal=10.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(glyph,color=Color(0xFFD6AD55),fontSize=13.sp); Spacer(Modifier.width(5.dp)); Text(label,color=Color.White,fontSize=10.sp)
    }
}
@Composable
private fun PlayerAction(glyph:String,label:String,accent:Color) {
    Row(
        modifier = Modifier.clip(CircleShape)
            .background(Color(0xFF292929))
            .padding(horizontal = 15.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(glyph, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
private fun playerTime(ms:Long):String {
    val t=ms.coerceAtLeast(0L)/1000L
    return (t/3600).toString()+":"+((t/60)%60).toString().padStart(2,'0')+":"+(t%60).toString().padStart(2,'0')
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
