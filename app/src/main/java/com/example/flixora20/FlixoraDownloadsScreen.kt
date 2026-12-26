package com.example.flixora20

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.delay
import java.io.File

private val DownloadGold = Color(0xFFD6AD45)
private val DownloadBlack = Color(0xFF080808)
private val DownloadPanel = Color(0xFF191919)
private val DownloadMuted = Color(0xFF9A9A9A)

@Composable
internal fun FlixoraDownloadsScreen(navigationBar: @Composable () -> Unit, onPlayOffline: (FlixoraDownload) -> Unit) {
    val context = LocalContext.current
    var records by remember { mutableStateOf(FlixoraDownloadStore.all(context)) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            records = FlixoraDownloadStore.all(context).sortedByDescending { it.status == "Downloading" }
            delay(700)
        }
    }
    Column(Modifier.fillMaxSize().background(DownloadBlack).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Downloads", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("${records.size} files", color = DownloadMuted, fontSize = 12.sp)
        }
        if (records.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("↓", color = DownloadGold, fontSize = 42.sp, fontWeight = FontWeight.Bold)
                    Text("No downloads yet", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("Your downloaded videos will appear here", color = DownloadMuted, fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(records, key = { it.id }) { item ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(DownloadPanel).padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            coil.compose.AsyncImage(
                                model = item.poster.takeIf { it.isNotBlank() },
                                contentDescription = item.title,
                                modifier = Modifier.size(width = 62.dp, height = 88.dp).clip(RoundedCornerShape(8.dp)),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(item.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (item.rating.isNotBlank()) FlixoraGoldenRating(item.rating, 10.sp)
                                    if (item.rating.isNotBlank()) Spacer(Modifier.width(6.dp))
                                    Text(item.contentType.ifBlank { "Video" }, color = DownloadGold, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Text(listOf(item.subtitle, item.quality, if (item.durationSeconds > 0) formatDownloadDuration(item.durationSeconds) else "").filter { it.isNotBlank() }.joinToString(" • "), color = DownloadMuted, fontSize = 11.sp)
                                Text(item.status, color = if (item.status == "Completed") DownloadGold else DownloadMuted, fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF353535))) {
                            Box(Modifier.fillMaxWidth(item.percent / 100f).fillMaxHeight().background(DownloadGold))
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(
                            if (item.status == "Completed") "${formatDownloadBytes(item.downloaded)} • 100%"
                            else "${formatDownloadBytes(item.downloaded)} / ${if (item.total > 0) formatDownloadBytes(item.total) else "Calculating…"} • ${item.percent}% • ${String.format("%.2f", item.speed / 1024.0 / 1024.0)} MB/s",
                            color = DownloadMuted, fontSize = 11.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (item.status == "Completed" && File(item.filePath).exists()) {
                                DownloadAction("Play Offline", true) { onPlayOffline(item) }
                            } else if (item.status == "Downloading" || item.status == "Queued") {
                                DownloadAction("Pause", false) { FlixoraDownloadStore.pause(context, item.id); records = FlixoraDownloadStore.all(context) }
                            } else if (item.status == "Paused" || item.status == "Failed") {
                                DownloadAction("Resume", true) { FlixoraDownloadStore.resume(context, item.id); records = FlixoraDownloadStore.all(context) }
                            }
                            Spacer(Modifier.weight(1f))
                            Text("Delete", color = DownloadMuted, fontSize = 12.sp, modifier = Modifier.clickable {
                                confirmDeleteId = item.id
                            }.padding(8.dp))
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { navigationBar() }
    }
    val pendingDelete = records.firstOrNull { it.id == confirmDeleteId }
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            containerColor = DownloadPanel,
            title = { Text("Delete download?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to delete this downloaded file?", color = DownloadMuted) },
            confirmButton = {
                TextButton(onClick = {
                    val deletingId = pendingDelete.id
                    // Dismiss the confirmation first so a list refresh cannot
                    // leave the same dialog visible for a second tap.
                    confirmDeleteId = null
                    records = records.filterNot { it.id == deletingId }
                    FlixoraDownloadStore.delete(context, deletingId)
                    records = FlixoraDownloadStore.all(context).filterNot { it.id == deletingId }
                }) { Text("Delete", color = DownloadGold, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteId = null }) { Text("Not Now", color = Color.White) }
            }
        )
    }
}

@Composable
private fun DownloadAction(label: String, primary: Boolean, onClick: () -> Unit) {
    Text(label, color = if (primary) Color(0xFF080808) else DownloadGold, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(if (primary) DownloadGold else Color(0xFF292317))
            .clickable(onClick = onClick).padding(horizontal = 15.dp, vertical = 9.dp))
}


private fun formatDownloadDuration(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    return if (h > 0) String.format("%02d:%02d:%02d", h, m, seconds % 60) else String.format("%02d:%02d", m, seconds % 60)
}

private fun formatDownloadBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
    else -> "${bytes} B"
}
