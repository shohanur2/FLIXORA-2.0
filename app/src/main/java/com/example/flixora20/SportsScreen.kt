package com.example.flixora20

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class SportsChannel(val name: String, val group: String, val url: String)

@Composable
internal fun SportsScreen(navigationBar: @Composable () -> Unit) {
    val context = LocalContext.current
    var channels by remember { mutableStateOf<List<SportsChannel>>(emptyList()) }
    var selectedGroup by remember { mutableStateOf("All") }
    var selectedChannel by remember { mutableStateOf<SportsChannel?>(null) }
    var message by remember { mutableStateOf("Import an authorized M3U/M3U8 playlist to load your live channels.") }
    var loading by remember { mutableStateOf(false) }
    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(player) { onDispose { player.release() } }

    val playlistPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            loading = true
            message = "Loading playlist…"
            LaunchedEffect(uri) { }
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Could not open playlist")
            }.onSuccess { text ->
                channels = parseSportsM3u(text)
                selectedChannel = null
                selectedGroup = "All"
                message = if (channels.isEmpty()) "No playable channel entries found in this playlist."
                    else "${channels.size} channels loaded."
                loading = false
            }.onFailure {
                message = "Could not read this playlist."
                loading = false
            }
        }
    }

    val groups = remember(channels) { listOf("All") + channels.map { it.group }.filter { it.isNotBlank() }.distinct().sorted() }
    val visible = remember(channels, selectedGroup) {
        if (selectedGroup == "All") channels else channels.filter { it.group == selectedGroup }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF080808)).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("SPORTS", color = Color(0xFFFFD76A), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Live TV • Sports • Channels", color = Color(0xFFAAAAAA), fontSize = 11.sp)
            }
            Text(
                "＋ Add playlist",
                color = Color(0xFF080808),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFFD6AD45))
                    .clickable { playlistPicker.launch(arrayOf("audio/*", "application/*", "text/*")) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        selectedChannel?.let { channel ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                AndroidView(
                    factory = { viewContext ->
                        PlayerView(viewContext).apply {
                            this.player = player
                            useController = true
                        }
                    },
                    update = { it.player = player },
                    modifier = Modifier.fillMaxWidth().height(218.dp).clip(RoundedCornerShape(14.dp))
                )
                Text(channel.name, color = Color.White, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 9.dp))
                Text(channel.group, color = Color(0xFFAAAAAA), fontSize = 11.sp)
            }
        }

        if (channels.isNotEmpty()) {
            androidx.compose.foundation.lazy.LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(groups) { group ->
                    Text(group, color = if (selectedGroup == group) Color.Black else Color.White,
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(18.dp))
                            .background(if (selectedGroup == group) Color(0xFFD6AD45) else Color(0xFF202020))
                            .clickable { selectedGroup = group }
                            .padding(horizontal = 13.dp, vertical = 9.dp))
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(visible) { channel ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (selectedChannel == channel) Color(0xFF292315) else Color(0xFF171717))
                            .clickable {
                                selectedChannel = channel
                                player.setMediaItem(MediaItem.fromUri(channel.url))
                                player.prepare()
                                player.playWhenReady = true
                            }.padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("▶", color = Color(0xFFD6AD45), fontSize = 15.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(channel.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(channel.group, color = Color(0xFF999999), fontSize = 10.sp)
                        }
                        if (selectedChannel == channel) Text("PLAYING", color = Color(0xFFFFD76A), fontSize = 9.sp)
                    }
                }
            }
        } else {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("◉", color = Color(0xFFD6AD45), fontSize = 54.sp)
                Spacer(Modifier.height(12.dp))
                Text("Live TV starts here", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(message, color = Color(0xFFAAAAAA), fontSize = 12.sp,
                    lineHeight = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Text(if (loading) "LOADING…" else "IMPORT M3U / M3U8",
                    color = Color(0xFF080808), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFFD6AD45))
                        .clickable(enabled = !loading) { playlistPicker.launch(arrayOf("audio/*", "application/*", "text/*")) }
                        .padding(horizontal = 18.dp, vertical = 11.dp))
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { navigationBar() }
    }
}

private fun parseSportsM3u(source: String): List<SportsChannel> {
    val result = mutableListOf<SportsChannel>()
    var name = ""
    var group = "Live TV"
    source.lineSequence().forEach { raw ->
        val line = raw.trim()
        when {
            line.startsWith("#EXTINF", ignoreCase = true) -> {
                name = line.substringAfterLast(',').trim().ifBlank { "Live Channel" }
                group = Regex("""group-title=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(line)?.groupValues?.getOrNull(1) ?: "Live TV"
            }
            line.isNotBlank() && !line.startsWith("#") && (line.startsWith("http://") || line.startsWith("https://")) -> {
                result += SportsChannel(name.ifBlank { "Live Channel ${result.size + 1}" }, group, line)
                name = ""
            }
        }
    }
    return result
}
