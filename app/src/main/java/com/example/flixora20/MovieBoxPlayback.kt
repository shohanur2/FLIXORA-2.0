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
    var showInfo by remember(item.id) { mutableStateOf(false) }
    var playbackSpeed by remember(item.id) { mutableStateOf(1f) }
    var fitMode by remember(item.id) { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    val gold = Color(0xFFD6AD55)
    val glass = Color(0xCC101010)
    Column(Modifier.fillMaxSize().background(PlayerBackground)) {
        BoxWithConstraints(Modifier.fillMaxWidth().then(if (isLandscape) Modifier.weight(1f) else Modifier)) {
            val videoModifier = if (isLandscape) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            Box(videoModifier.background(Color.Black)) {
                AndroidView(factory = { vc ->
                    PlayerView(vc).apply {
                        useController = false
                        resizeMode = fitMode
                        player = this@MovieBoxPlayerScreen.player
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                    }
                }, update = { it.player = player; it.resizeMode = fitMode }, modifier = Modifier.fillMaxSize())
                Column(Modifier.fillMaxSize().padding(horizontal = if (isLandscape) 26.dp else 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayerIconButton("‹", gold, glass, onBack)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            if (item.isSeries) Text("S" + selectedSeason + " · E" + selectedEpisode, color = Color.White.copy(alpha=.7f), fontSize = 10.sp)
                        }
                        if (loading) Text("Loading", color = Color.White, fontSize = 10.sp)
                        PlayerIconButton("▣", gold, glass, {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) activity?.enterPictureInPictureMode(PictureInPictureParams.Builder().build())
                        })
                        PlayerIconButton(if (isLandscape) "↙" else "⛶", gold, glass, {
                            activity?.requestedOrientation = if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        PlayerIconButton("↶10", Color.White, glass, { player?.let { it.seekTo((it.currentPosition-10000L).coerceAtLeast(0L)) } }, true)
                        Spacer(Modifier.width(34.dp))
                        PlayerIconButton(if (playing) "Ⅱ" else "▶", gold, glass, { player?.let { if(it.isPlaying) it.pause() else it.play() } }, true)
                        Spacer(Modifier.width(34.dp))
                        PlayerIconButton("↷10", Color.White, glass, { player?.let { it.seekTo((it.currentPosition+10000L).coerceAtMost(it.duration.coerceAtLeast(0L))) } }, true)
                    }
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(playerTime(playbackPosition), color = Color.White, fontSize = 10.sp)
                            Slider(value = if(playbackDuration>0L) playbackPosition.toFloat().coerceIn(0f,playbackDuration.toFloat()) else 0f,
                                onValueChange = { playbackPosition=it.toLong(); if(playbackDuration>0L) player?.seekTo(it.toLong()) },
                                valueRange = 0f..playbackDuration.coerceAtLeast(1L).toFloat(),
                                modifier = Modifier.weight(1f).padding(horizontal=8.dp).height(24.dp),
                                colors = SliderDefaults.colors(thumbColor=gold,activeTrackColor=gold,inactiveTrackColor=Color.White.copy(alpha=.34f),
                                    activeTickColor=Color.Transparent,inactiveTickColor=Color.Transparent))
                            Text(playerTime(playbackDuration), color=Color.White,fontSize=10.sp)
                        }
                        if(isLandscape) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically) {
                            PlayerControlPill("▣","Fit") { fitMode=if(fitMode==AspectRatioFrameLayout.RESIZE_MODE_FIT) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT }
                            PlayerControlPill("◉","Language") { showLanguagePanel=!showLanguagePanel; showQualityPanel=false }
                            PlayerControlPill("1×",playbackSpeed.toString()+"×") { playbackSpeed=when(playbackSpeed){1f->1.25f;1.25f->1.5f;1.5f->2f;else->1f}; player?.setPlaybackSpeed(playbackSpeed) }
                            PlayerControlPill("⚙", "Quality") { showQualityPanel=!showQualityPanel; showLanguagePanel=false }
                        }
                    }
                }
                if(showLanguagePanel || showQualityPanel) Column(Modifier.align(Alignment.BottomEnd).padding(end=18.dp,bottom=if(isLandscape) 88.dp else 58.dp)
                    .width(225.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xD9161616)).padding(14.dp)) {
                    if(showLanguagePanel) {
                        Text("LANGUAGE",color=gold,fontSize=10.sp,fontWeight=FontWeight.Bold)
                        Text(selectedStream?.label ?: "Original audio",color=Color.White,fontSize=12.sp,modifier=Modifier.padding(top=7.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("SUBTITLES",color=gold,fontSize=10.sp,fontWeight=FontWeight.Bold)
                        if(subtitles.isEmpty()) Text("Off · No subtitle tracks",color=Color.White,fontSize=11.sp)
                        else subtitles.forEach { Text(it.label,color=Color.White,fontSize=11.sp,modifier=Modifier.padding(top=5.dp)) }
                        Text("Delay     −     0.0s     +",color=Color.White.copy(alpha=.8f),fontSize=10.sp,modifier=Modifier.padding(top=9.dp))
                    }
                    if(showQualityPanel) {
                        Text("VIDEO QUALITY",color=gold,fontSize=10.sp,fontWeight=FontWeight.Bold)
                        streams.forEach { st -> Row(Modifier.fillMaxWidth().clickable { selectedStream=st; showQualityPanel=false }.padding(vertical=7.dp)) {
                            Text(st.label.ifBlank { st.kind.uppercase() },color=Color.White,fontSize=12.sp)
                            Spacer(Modifier.weight(1f)); if(selectedStream==st) Text("✓",color=gold)
                        } }
                    }
                }
            }
        }
        if(!isLandscape) Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=14.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.title,color=PlayerText,fontSize=21.sp,fontWeight=FontWeight.Bold,fontFamily=OpenSansFont)
                    Text(listOf(item.rating.takeIf{it.isNotBlank()}?.let{"★ "+it},item.releaseDate.ifBlank{item.year},
                        when(item.subjectType){1->"Movie";2->"Web Series";3->"Drama";4->"Anime";6->"TV Show";else->if(item.isSeries)"Series" else "Movie"})
                        .filterNotNull().filter{it.isNotBlank()}.joinToString("  ·  "),color=PlayerMuted,fontSize=11.sp)
                }
                PlayerIconButton("ⓘ",gold,PlayerPanel) { showInfo=!showInfo }
            }
            if(showInfo && item.description.isNotBlank()) Text(item.description,color=PlayerMuted,fontSize=12.sp,modifier=Modifier.padding(top=9.dp))
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                PlayerAction("＋","My List",gold); PlayerAction("↗","Share",gold); PlayerAction("⇩","Download",gold); PlayerAction("▤","Downloads",gold)
            }
            if(loading) Text("Finding streams…",color=PlayerMuted,fontSize=12.sp,modifier=Modifier.padding(top=14.dp))
            error?.let { Text(it,color=Color(0xFFFFC857),fontSize=12.sp,modifier=Modifier.padding(top=10.dp)); Text("Retry",color=gold,modifier=Modifier.clickable { scope.launch { resolve(selectedSeason,selectedEpisode) } }.padding(top=8.dp)) }
            if(item.isSeries && seasons.isNotEmpty()) {
                Spacer(Modifier.height(22.dp)); Text("Episodes",color=PlayerText,fontSize=17.sp,fontWeight=FontWeight.Bold)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    SelectorChip("All",selectedEpisode==0) { selectedEpisode=0 }
                    seasons.forEach { se -> SelectorChip("Season "+se.first,selectedSeason==se.first) { selectedSeason=se.first; selectedEpisode=0 } }
                }
                val eps=seasons.firstOrNull{it.first==selectedSeason}?.second.orEmpty()
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top=9.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    eps.forEach { ep -> SelectorChip(ep.toString().padStart(2,'0'),selectedEpisode==ep) { selectedEpisode=ep; scope.launch { resolve(selectedSeason,selectedEpisode) } } }
                }
                if(selectedEpisode==0) Text("Select an episode to play",color=PlayerMuted,fontSize=11.sp,modifier=Modifier.padding(top=7.dp))
            }
            if(streams.isNotEmpty()) {
                Spacer(Modifier.height(18.dp)); Text("Playback options",color=PlayerText,fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top=9.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    streams.forEach { st -> SelectorChip(st.label.ifBlank{st.kind.uppercase()},selectedStream==st) { selectedStream=st } }
                }
            }
            Spacer(Modifier.height(22.dp)); Text("For You",color=PlayerText,fontSize=17.sp,fontWeight=FontWeight.Bold)
            Text("Recommended titles",color=PlayerMuted,fontSize=11.sp,modifier=Modifier.padding(top=8.dp,bottom=16.dp))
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
    Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.clip(RoundedCornerShape(12.dp))
        .background(Color(0xFF171717)).padding(horizontal=13.dp,vertical=9.dp)) {
        Text(glyph,color=accent,fontSize=19.sp); Text(label,color=Color.White,fontSize=9.sp)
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
