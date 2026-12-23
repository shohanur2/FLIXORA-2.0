package com.example.flixora20

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private data class SportsChannel(
    val id: String,
    val name: String,
    val group: String,
    val url: String,
    val logo: String = ""
)

private val SportsGold = Color(0xFFD6AD45)
private val SportsBackground = Color(0xFF080808)
private val SportsPanel = Color(0xFF191919)

@Composable
internal fun SportsScreen(navigationBar: @Composable () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var channels by remember { mutableStateOf<List<SportsChannel>>(emptyList()) }
    var selectedGroup by remember { mutableStateOf("All") }
    var selectedChannel by remember { mutableStateOf<SportsChannel?>(null) }
    var playlistUrl by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showXtream by remember { mutableStateOf(false) }
    var showUrlImport by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Add your authorized live-TV playlist or provider details to start watching.") }
    var playerError by remember { mutableStateOf<String?>(null) }
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var fullScreen by remember { mutableStateOf(false) }

    val exoPlayer = remember {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .setTrackSelector(DefaultTrackSelector(context))
            .build()
            .apply {
                setHandleAudioBecomingNoisy(true)
                playWhenReady = false
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                playbackState = state
                if (state == Player.STATE_READY) playerError = null
            }
            override fun onPlayerError(error: PlaybackException) {
                playerError = "This live stream is unavailable. Check the source or try another channel."
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            loading = true
            status = "Reading playlist…"
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: error("Unable to read selected playlist")
                    }
                }.onSuccess { content ->
                    channels = parseSportsPlaylist(content)
                    selectedChannel = null
                    selectedGroup = "All"
                    status = if (channels.isEmpty()) "No channel entries were found in this playlist."
                        else "${channels.size} channels loaded."
                }.onFailure {
                    status = "Could not read this playlist file."
                }
                loading = false
            }
        }
    }

    val groups = remember(channels) {
        listOf("All") + channels.map { it.group }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val visibleChannels = remember(channels, selectedGroup) {
        if (selectedGroup == "All") channels else channels.filter { it.group == selectedGroup }
    }

    fun playChannel(channel: SportsChannel) {
        selectedChannel = channel
        playerError = null
        fullScreen = false
        val cleanUrl = channel.url.substringBefore('?')
        val mime = when {
            cleanUrl.endsWith(".m3u8", true) -> MimeTypes.APPLICATION_M3U8
            cleanUrl.endsWith(".mpd", true) -> MimeTypes.APPLICATION_MPD
            cleanUrl.endsWith(".ism", true) || cleanUrl.contains(".ism/manifest", true) -> MimeTypes.APPLICATION_SS
            cleanUrl.endsWith(".ts", true) -> MimeTypes.VIDEO_MP2T
            else -> null
        }
        val item = MediaItem.Builder().setUri(channel.url)
            .apply { if (mime != null) setMimeType(mime) }
            .build()
        exoPlayer.setMediaItem(item)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    suspend fun loadPlaylistFromUrl() {
        loading = true
        status = "Connecting to playlist…"
        runCatching {
            val text = fetchSportsText(playlistUrl.trim())
            parseSportsPlaylist(text)
        }.onSuccess { loaded ->
            channels = loaded
            selectedChannel = null
            selectedGroup = "All"
            status = if (loaded.isEmpty()) "No channels found. Check the playlist URL."
                else "${loaded.size} live channels loaded."
        }.onFailure {
            status = "Could not load playlist. Check the URL and internet connection."
        }
        loading = false
    }

    suspend fun loadXtreamChannels() {
        loading = true
        status = "Connecting to your live-TV provider…"
        runCatching {
            val base = serverUrl.trim().trimEnd('/')
            require(base.startsWith("https://") || base.startsWith("http://")) { "Invalid server URL" }
            val auth = "username=${enc(username.trim())}&password=${enc(password)}"
            val categoryText = fetchSportsText("$base/player_api.php?$auth&action=get_live_categories")
            val categories = JSONArray(categoryText)
            val categoryNames = mutableMapOf<String, String>()
            for (i in 0 until categories.length()) {
                val c = categories.optJSONObject(i) ?: continue
                categoryNames[c.optString("category_id")] = c.optString("category_name", "Live TV")
            }
            val streamText = fetchSportsText("$base/player_api.php?$auth&action=get_live_streams")
            val streams = JSONArray(streamText)
            buildList {
                for (i in 0 until streams.length()) {
                    val stream = streams.optJSONObject(i) ?: continue
                    val id = stream.optString("stream_id")
                    if (id.isBlank() || id == "null") continue
                    val categoryId = stream.optString("category_id")
                    val category = categoryNames[categoryId] ?: stream.optString("category_name", "Live TV")
                    val name = stream.optString("name").ifBlank { "Live Channel ${i + 1}" }
                    val logo = stream.optString("stream_icon")
                    add(SportsChannel(
                        id = "xtream-$id",
                        name = name,
                        group = category.ifBlank { "Live TV" },
                        url = "$base/live/${enc(username.trim())}/${enc(password)}/$id.m3u8",
                        logo = logo
                    ))
                }
            }
        }.onSuccess { loaded ->
            channels = loaded
            selectedChannel = null
            selectedGroup = "All"
            status = if (loaded.isEmpty()) "The provider returned no live channels."
                else "${loaded.size} live channels loaded."
        }.onFailure {
            status = "Could not connect to provider. Verify server URL and login details."
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(SportsBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("SPORTS", color = SportsGold, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("Live TV • Sports • News • Entertainment", color = Color(0xFFAAAAAA), fontSize = 11.sp)
            }
            TextButton(onClick = { showUrlImport = !showUrlImport; showXtream = false }) {
                Text("Playlist URL", color = SportsGold, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { showXtream = !showXtream; showUrlImport = false }) {
                Text("Xtream", color = SportsGold, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                Text("File", color = SportsGold, fontWeight = FontWeight.Bold)
            }
        }

        if (showUrlImport) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(RoundedCornerShape(14.dp))
                .background(SportsPanel).padding(12.dp)) {
                OutlinedTextField(
                    value = playlistUrl, onValueChange = { playlistUrl = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("M3U / M3U8 playlist URL") }
                )
                Button(onClick = { scope.launch { loadPlaylistFromUrl() } },
                    enabled = playlistUrl.startsWith("http") && !loading,
                    modifier = Modifier.padding(top = 8.dp)) { Text("Load playlist") }
            }
        }

        if (showXtream) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(RoundedCornerShape(14.dp))
                .background(SportsPanel).padding(12.dp)) {
                OutlinedTextField(value = serverUrl, onValueChange = { serverUrl = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Server URL") })
                OutlinedTextField(value = username, onValueChange = { username = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Username") })
                OutlinedTextField(value = password, onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), label = { Text("Password") })
                Button(onClick = { scope.launch { loadXtreamChannels() } },
                    enabled = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank() && !loading,
                    modifier = Modifier.padding(top = 8.dp)) { Text("Connect provider") }
            }
        }

        selectedChannel?.let { channel ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                AndroidView(
                    factory = { viewContext ->
                        PlayerView(viewContext).apply {
                            this.player = exoPlayer
                        }
                    },
                    update = { view ->
                        view.player = exoPlayer
                        view.useController = true
                        view.controllerAutoShow = true
                        view.controllerShowTimeoutMs = 4_000
                        view.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        view.keepScreenOn = true
                    },
                    modifier = Modifier.fillMaxWidth()
                        .height(if (fullScreen) 360.dp else 210.dp)
                        .clip(RoundedCornerShape(13.dp))
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(channel.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f), maxLines = 1)
                    Text(if (fullScreen) "EXIT FULL" else "FULL SCREEN", color = SportsGold,
                        fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { fullScreen = !fullScreen }.padding(8.dp))
                    Text("LIVE", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(SportsGold)
                            .padding(horizontal = 7.dp, vertical = 4.dp))
                }
                if (playbackState == Player.STATE_BUFFERING) {
                    Text("BUFFERING…", color = SportsGold, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                }
                playerError?.let { error ->
                    Text(error, color = Color(0xFFFF8A80), fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
                    Text("RETRY", color = SportsGold, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { playChannel(channel) }.padding(vertical = 8.dp))
                }
            }
        }

        if (channels.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups) { group ->
                    Text(group, color = if (selectedGroup == group) Color.Black else Color.White,
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(18.dp))
                            .background(if (selectedGroup == group) SportsGold else Color(0xFF242424))
                            .clickable { selectedGroup = group }
                            .padding(horizontal = 13.dp, vertical = 9.dp))
                }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(visibleChannels, key = { it.id }) { channel ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp))
                        .background(if (selectedChannel?.id == channel.id) Color(0xFF2A2415) else SportsPanel)
                        .clickable { playChannel(channel) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("▶", color = SportsGold, fontSize = 15.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(channel.name, color = Color.White, fontSize = 13.sp,
                                fontWeight = FontWeight.Medium, maxLines = 1)
                            Text(channel.group, color = Color(0xFF999999), fontSize = 10.sp, maxLines = 1)
                        }
                        if (selectedChannel?.id == channel.id) {
                            Text("PLAYING", color = SportsGold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("◉", color = SportsGold, fontSize = 52.sp)
                Spacer(Modifier.height(12.dp))
                Text("Live TV starts here", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(status, color = Color(0xFFAAAAAA), fontSize = 12.sp, lineHeight = 18.sp,
                    textAlign = TextAlign.Center)
                if (loading) {
                    Spacer(Modifier.height(12.dp))
                    CircularProgressIndicator(color = SportsGold, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Import M3U / M3U8") }
                }
            }
        }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { navigationBar() }
    }
}

private suspend fun fetchSportsText(address: String): String = withContext(Dispatchers.IO) {
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 20_000
    connection.setRequestProperty("Accept", "*/*")
    connection.setRequestProperty("User-Agent", "FLIXORA/2.0 Android Live TV")
    try {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("HTTP $code")
        body
    } finally {
        connection.disconnect()
    }
}

private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

private fun parseSportsPlaylist(source: String): List<SportsChannel> {
    val trimmed = source.trimStart().removePrefix("\uFEFF")
    return if (trimmed.startsWith("[playlist]", true) || Regex("(?im)^File\\d+=").containsMatchIn(trimmed)) {
        parseSportsPls(trimmed)
    } else {
        parseSportsM3u(trimmed)
    }
}

private fun parseSportsPls(source: String): List<SportsChannel> {
    val entries = linkedMapOf<Int, Pair<String, String>>()
    val titles = mutableMapOf<Int, String>()
    source.lineSequence().forEach { raw ->
        val line = raw.trim()
        val match = Regex("(?i)^(File|Title)(\\d+)=(.*)$").matchEntire(line) ?: return@forEach
        val index = match.groupValues[2].toIntOrNull() ?: return@forEach
        if (match.groupValues[1].equals("File", true)) {
            val previous = entries[index]
            entries[index] = (match.groupValues[3].trim() to (previous?.second ?: ""))
        } else {
            titles[index] = match.groupValues[3].trim()
        }
    }
    return entries.mapNotNull { (index, pair) ->
        val url = pair.first
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true) && !url.startsWith("rtsp://", true)) {
            null
        } else {
            SportsChannel("pls-$index", titles[index].orEmpty().ifBlank { "Live Channel $index" },
                "Live TV", url)
        }
    }
}

private fun parseSportsM3u(source: String): List<SportsChannel> {
    val result = mutableListOf<SportsChannel>()
    var name = ""
    var group = "Live TV"
    var logo = ""
    var id = ""
    source.lineSequence().forEach { raw ->
        val line = raw.trim().removePrefix("\uFEFF")
        when {
            line.startsWith("#EXTINF", true) -> {
                val comma = line.lastIndexOf(',')
                name = if (comma >= 0) line.substring(comma + 1).trim() else "Live Channel"
                fun attr(key: String): String? =
                    Regex("""(?:^|\s)$key=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
                        .find(line)?.groupValues?.getOrNull(1)
                group = attr("group-title")?.ifBlank { null } ?: "Live TV"
                logo = attr("tvg-logo").orEmpty()
                id = attr("tvg-id").orEmpty()
            }
            line.startsWith("#EXTGRP:", true) -> group = line.substringAfter(':').trim().ifBlank { "Live TV" }
            line.startsWith("http://", true) || line.startsWith("https://", true) || line.startsWith("rtsp://", true) -> {
                result += SportsChannel(
                    id = id.ifBlank { "m3u-${result.size}-${line.hashCode()}" },
                    name = name.ifBlank { "Live Channel ${result.size + 1}" },
                    group = group,
                    url = line,
                    logo = logo
                )
                name = ""
                logo = ""
                id = ""
            }
        }
    }
    return result.distinctBy { it.url }
}
