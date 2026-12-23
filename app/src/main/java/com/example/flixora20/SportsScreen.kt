package com.example.flixora20

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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
    val logo: String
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
                    body.lineSequence().forEach { raw ->
                        val line = raw.trim()
                        if (line.startsWith("#EXTINF", true)) {
                            name = line.substringAfterLast(',', "Sports Channel").trim()
                            group = Regex("""group-title="([^"]*)"""", RegexOption.IGNORE_CASE)
                                .find(line)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "Sports"
                            logo = Regex("""tvg-logo="([^"]*)"""", RegexOption.IGNORE_CASE)
                                .find(line)?.groupValues?.getOrNull(1).orEmpty()
                        } else if (line.isNotEmpty() && !line.startsWith("#") &&
                            (line.startsWith("https://") || line.startsWith("http://"))) {
                            result += SportsChannel(name.ifBlank { "Sports Channel" }, line, group, logo)
                            name = ""
                            logo = ""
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

@OptIn(UnstableApi::class)
@Composable
internal fun SportsScreen(
    onBack: () -> Unit,
    navigationBar: @Composable () -> Unit
) {
    val context = LocalContext.current
    var channels by remember { mutableStateOf<List<SportsChannel>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedGroup by remember { mutableStateOf("All") }
    var selectedChannel by remember { mutableStateOf<SportsChannel?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    val exoPlayer = remember(context) { ExoPlayer.Builder(context).build() }

    LaunchedEffect(reloadKey) {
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

    LaunchedEffect(selectedChannel?.url) {
        val channel = selectedChannel ?: return@LaunchedEffect
        exoPlayer.stop()
        exoPlayer.setMediaItem(MediaItem.fromUri(channel.url))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    val groups = remember(channels) {
        listOf("All") + channels.map { it.group }.distinct().sorted()
    }
    BackHandler(enabled = selectedChannel != null) { selectedChannel = null }

    val visibleChannels = remember(channels, selectedGroup, query) {
        channels.filter {
            (selectedGroup == "All" || it.group == selectedGroup) &&
                (query.isBlank() || it.name.contains(query, true) || it.group.contains(query, true))
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF070707))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("‹", color = Color.White, fontSize = 32.sp,
                modifier = Modifier.clickable { if (selectedChannel != null) selectedChannel = null else onBack() }
                    .padding(end = 14.dp))
            Column(Modifier.weight(1f)) {
                Text("FLIXORA SPORTS", color = Color(0xFFE6BC62), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Live sports channels", color = Color(0xFFAAAAAA), fontSize = 11.sp)
            }
            Text("LIVE", color = Color(0xFFFF5555), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }

        if (selectedChannel != null) {
            Text(selectedChannel!!.name, color = Color.White, fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            AndroidView(
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black),
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        this.player = exoPlayer
                        useController = true
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { it.player = exoPlayer }
            )
            Text("If a channel is offline or restricted in your region, try another channel.",
                color = Color(0xFF999999), fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        } else {
            androidx.compose.material3.OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                singleLine = true,
                placeholder = { Text("Search sports channels", color = Color.Gray) },
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFFE6BC62),
                    unfocusedBorderColor = Color(0xFF444444),
                    cursorColor = Color(0xFFE6BC62)
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    .heightIn(min = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                androidx.compose.foundation.lazy.LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(groups) { group ->
                        val active = group == selectedGroup
                        Text(group, color = if (active) Color.Black else Color.White,
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.background(
                                if (active) Color(0xFFE6BC62) else Color(0xFF202020),
                                RoundedCornerShape(18.dp)
                            ).clickable { selectedGroup = group }
                                .padding(horizontal = 14.dp, vertical = 9.dp))
                    }
                }
            }

            when {
                loading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFFE6BC62))
                }
                error != null -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error!!, color = Color.White, fontSize = 13.sp)
                        Text("Retry", color = Color(0xFFE6BC62), modifier = Modifier
                            .clickable {
                                loading = true
                                error = null
                                reloadKey += 1
                            }.padding(16.dp))
                    }
                }
                visibleChannels.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("No channels found in this category.", color = Color.Gray)
                }
                else -> LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleChannels, key = { it.url }) { channel ->
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .background(Color(0xFF171717), RoundedCornerShape(12.dp))
                                .clickable { selectedChannel = channel }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(42.dp).background(Color(0xFF292929), RoundedCornerShape(9.dp)),
                                contentAlignment = Alignment.Center) {
                                if (channel.logo.isNotBlank()) {
                                    AsyncImage(
                                        model = channel.logo,
                                        contentDescription = channel.name,
                                        modifier = Modifier.fillMaxSize().padding(5.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                } else {
                                    Text("▶", color = Color(0xFFE6BC62), fontSize = 17.sp)
                                }
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(channel.name, color = Color.White, fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(channel.group, color = Color(0xFFAAAAAA), fontSize = 11.sp)
                            }
                            Text("WATCH", color = Color(0xFFE6BC62), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { navigationBar() }
    }
}
