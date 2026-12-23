package com.example.flixora20

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.TextStyle
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private data class SportsChannel(
    val name: String,
    val url: String,
    val group: String,
    val logo: String,
    val country: String = "",
    val language: String = "",
    val tvgId: String = ""
)

private object SportsPlaylistRepository {
    private val sources = listOf(
        "https://iptv-org.github.io/iptv/categories/sports.m3u",
        "https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/categories/sports.m3u"
    )

    suspend fun load(): List<SportsChannel> = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        for (source in sources) {
            try {
                val connection = (URL(source).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12000
                    readTimeout = 18000
                    setRequestProperty("User-Agent", "Flixora/2.0 Android")
                    setRequestProperty("Accept", "*/*")
                }
                try {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val result = mutableListOf<SportsChannel>()
                    var name = ""
                    var group = "Sports"
                    var logo = ""
                    var country = ""
                    var language = ""
                    var tvgId = ""
                    fun attribute(line: String, key: String): String =
                        Regex("""(?:^|\s)${Regex.escape(key)}="([^"]*)"""", RegexOption.IGNORE_CASE)
                            .find(line)?.groupValues?.getOrNull(1).orEmpty()
                    body.lineSequence().forEach { raw ->
                        val line = raw.trim().removePrefix("\uFEFF")
                        if (line.startsWith("#EXTINF", true)) {
                            name = line.substringAfterLast(',', "Sports Channel").trim()
                            group = attribute(line, "group-title").ifBlank { "Sports" }
                            logo = attribute(line, "tvg-logo")
                            country = attribute(line, "tvg-country")
                            language = attribute(line, "tvg-language")
                            tvgId = attribute(line, "tvg-id")
                        } else if (line.isNotEmpty() && !line.startsWith("#") &&
                            (line.startsWith("https://", true) || line.startsWith("http://", true))) {
                            result += SportsChannel(
                                name.ifBlank { "Sports Channel" }, line, group, logo,
                                country, language, tvgId
                            )
                            name = ""
                            logo = ""
                            country = ""
                            language = ""
                            tvgId = ""
                        }
                    }
                    if (result.isNotEmpty()) return@withContext result.distinctBy { it.url }
                } finally {
                    connection.disconnect()
                }
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Sports channels are temporarily unavailable")
    }
}

private fun Context.findSportsActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

@OptIn(UnstableApi::class)
@Composable
internal fun SportsScreen(
    onBack: () -> Unit,
    navigationBar: @Composable () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findSportsActivity() }
    var channels by remember { mutableStateOf<List<SportsChannel>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedGroup by remember { mutableStateOf("All") }
    val sportCategories = listOf("All", "Football", "Cricket", "Tennis", "Basketball", "Motorsports", "Highlights")
    var selectedChannel by remember { mutableStateOf<SportsChannel?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    val exoPlayer = remember(context) { ExoPlayer.Builder(context).build() }

    LaunchedEffect(reloadKey) {
        loading = true
        try {
            channels = SportsPlaylistRepository.load()
            error = null
        } catch (e: Exception) {
            error = "Live channels could not be loaded. Check your internet and retry."
        } finally {
            loading = false
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    LaunchedEffect(isFullscreen) {
        val window = activity?.window ?: return@LaunchedEffect
        if (isFullscreen) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            WindowInsetsControllerCompat(window, window.decorView)
                .hide(WindowInsetsCompat.Type.systemBars())
        } else {
            WindowInsetsControllerCompat(window, window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    fun stopAndExitPlayer() {
        exoPlayer.playWhenReady = false
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        selectedChannel = null
        isFullscreen = false
    }

    BackHandler(enabled = isFullscreen) { stopAndExitPlayer() }
    BackHandler(enabled = !isFullscreen) { onBack() }

    LaunchedEffect(selectedChannel?.url) {
        val channel = selectedChannel ?: return@LaunchedEffect
        exoPlayer.stop()
        exoPlayer.setMediaItem(MediaItem.fromUri(channel.url))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    val visibleChannels = remember(channels, selectedGroup, query) {
        channels.filter { channel ->
            val categoryMatch = when (selectedGroup) {
                "All" -> true
                "Highlights" -> (channel.group + " " + channel.name).contains("highlight", true)
                else -> {
                    val terms = when (selectedGroup) {
                        "Football" -> listOf("football", "soccer", "premier", "laliga", "la liga", "uefa", "champions league")
                        "Cricket" -> listOf("cricket", "ipl", "icc", "t20")
                        "Motorsports" -> listOf("motorsport", "formula", "f1", "racing", "motogp")
                        else -> listOf(selectedGroup.lowercase())
                    }
                    terms.any { term -> (channel.name + " " + channel.group).contains(term, true) }
                }
            }
            categoryMatch && (query.isBlank() || channel.name.contains(query, true) ||
                channel.group.contains(query, true) || channel.country.contains(query, true) ||
                channel.language.contains(query, true))
        }
    }
    val groupedChannels = remember(visibleChannels, selectedGroup) {
        if (selectedGroup == "All") visibleChannels.groupBy { it.group }.toSortedMap()
        else sortedMapOf(selectedGroup to visibleChannels)
    }

    if (isFullscreen && selectedChannel != null) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        player = exoPlayer
                        useController = true
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = {
                    it.player = exoPlayer
                    it.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            )
        }
        return
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF080808)).statusBarsPadding()) {
        val shine = rememberInfiniteTransition(label = "flixoraSportsShine")
        val shineOffset by shine.animateFloat(
            initialValue = -1f, targetValue = 2f,
            animationSpec = infiniteRepeatable(tween(2600), RepeatMode.Restart),
            label = "sportsShineOffset"
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(52.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    "FLIXORA SPORTS",
                    style = TextStyle(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF9B7027), Color(0xFFFFE7A0), Color(0xFFD39A35), Color(0xFFFFF1BD)),
                            start = androidx.compose.ui.geometry.Offset(shineOffset * 260f, 0f),
                            end = androidx.compose.ui.geometry.Offset((shineOffset + 1f) * 260f, 70f)
                        ),
                        fontSize = 21.sp, fontWeight = FontWeight.Black, letterSpacing = 1.1.sp
                    ),
                    maxLines = 1
                )
            }
            androidx.compose.material3.OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.width(116.dp).height(48.dp),
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 11.sp),
                placeholder = { Text("Search", color = Color.Gray, fontSize = 11.sp) },
                leadingIcon = { Text("⌕", color = Color(0xFFE6BC62), fontSize = 17.sp) },
                shape = RoundedCornerShape(22.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFFE6BC62), unfocusedBorderColor = Color(0xFF444444),
                    cursorColor = Color(0xFFE6BC62)
                )
            )
        }

        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("LIVE SPORTS", color = Color(0xFFE6BC62), fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 9.dp))
                    Box(
                        Modifier.fillMaxWidth().height(112.dp)
                            .background(
                                Brush.horizontalGradient(listOf(Color(0xFF33230D), Color(0xFF17130D), Color(0xFF24201A))),
                                RoundedCornerShape(16.dp)
                            ).padding(15.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("WATCH SPORTS LIVE", color = Color(0xFFFFD879),
                                fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                            Text("Football • Cricket • More", color = Color.White,
                                fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            Text("Browse available live channels below", color = Color(0xFFBDBDBD), fontSize = 11.sp)
                        }
                    }
                }
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    items(sportCategories) { category ->
                        val active = category == selectedGroup
                        Text(category, color = if (active) Color.Black else Color.White,
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.background(
                                if (active) Color(0xFFE6BC62) else Color(0xFF202020),
                                RoundedCornerShape(18.dp)
                            ).clickable { selectedGroup = category }
                                .padding(horizontal = 16.dp, vertical = 10.dp))
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("LIVE CHANNELS", color = Color.White, fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${visibleChannels.size} AVAILABLE", color = Color(0xFFE6BC62),
                        fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
            when {
                loading -> item {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFFE6BC62))
                    }
                }
                error != null -> item {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error!!, color = Color.White, fontSize = 13.sp)
                        Text("RETRY", color = Color(0xFFE6BC62), modifier = Modifier.clickable {
                            reloadKey += 1
                        }.padding(16.dp))
                    }
                }
                visibleChannels.isEmpty() -> item {
                    Text("No channels found in this category.", color = Color.Gray,
                        modifier = Modifier.padding(24.dp))
                }
                else -> groupedChannels.forEach { (group, groupItems) ->
                    item(key = "heading_$group") {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(group.uppercase(), color = Color.White, fontSize = 15.sp,
                                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("${groupItems.size} CHANNELS", color = Color(0xFF888888), fontSize = 9.sp)
                        }
                    }
                    items(groupItems, key = { it.url }) { channel ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                                .background(Color(0xFF171717), RoundedCornerShape(14.dp))
                                .clickable {
                                    selectedChannel = channel
                                    isFullscreen = true
                                }.padding(13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(52.dp).background(Color(0xFF292929), RoundedCornerShape(11.dp)),
                                contentAlignment = Alignment.Center) {
                                if (channel.logo.isNotBlank()) {
                                    AsyncImage(
                                        model = channel.logo,
                                        contentDescription = channel.name,
                                        modifier = Modifier.fillMaxSize().padding(5.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                } else Text("▶", color = Color(0xFFE6BC62), fontSize = 18.sp)
                            }
                            Column(Modifier.weight(1f).padding(start = 13.dp)) {
                                Text(channel.name, color = Color.White, fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOf(channel.group, channel.country, channel.language)
                                        .filter { it.isNotBlank() }.distinct().joinToString(" • "),
                                    color = Color(0xFFAAAAAA), fontSize = 11.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("● LIVE", color = Color(0xFFFF5555), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                Text("WATCH  ›", color = Color(0xFFE6BC62), fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp))
                            }
                        }
                    }
                }
            }
        }
        Box(
            Modifier.fillMaxWidth().background(Color(0xFF080808)),
            contentAlignment = Alignment.Center
        ) { navigationBar() }
    }
}
