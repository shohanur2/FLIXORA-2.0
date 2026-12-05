package com.example.flixora20

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.content.Context
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

internal data class FlixoraSubtitleCue(val startMs: Long, val endMs: Long, val text: String)

internal suspend fun loadPlayerSubtitleDocument(context: Context, subtitle: PlayerSubtitle): FlixoraSubtitleDocument = withContext(Dispatchers.IO) {
    val uri = Uri.parse(subtitle.url)
    val bytes = when (uri.scheme?.lowercase()) {
        "file" -> File(uri.path ?: error("Subtitle file path is missing.")).readBytes()
        "content" -> context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not open subtitle file.")
        else -> {
            val connection = (URL(subtitle.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000; readTimeout = 30000
                setRequestProperty("Accept", "text/plain, text/vtt, application/x-subrip, */*")
                setRequestProperty("User-Agent", "FLIXORA/2.0 Android")
            }
            try {
                require(connection.responseCode in 200..299) { "Subtitle download failed (HTTP \${connection.responseCode})." }
                connection.inputStream.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192); var total = 0
                    while (true) { val count = input.read(buffer); if (count < 0) break; total += count; require(total <= 5 * 1024 * 1024) { "Subtitle file is too large." }; output.write(buffer, 0, count) }
                    output.toByteArray()
                }
            } finally { connection.disconnect() }
        }
    }
    require(bytes.size in 8..(5 * 1024 * 1024)) { "Subtitle file is empty or too large." }
    val text = when {
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> bytes.copyOfRange(2, bytes.size - ((bytes.size - 2) % 2)).toString(Charsets.UTF_16LE)
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> bytes.copyOfRange(2, bytes.size - ((bytes.size - 2) % 2)).toString(Charsets.UTF_16BE)
        else -> bytes.toString(Charsets.UTF_8).removePrefix("\\uFEFF")
    }
    val pathExtension = uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase()
    val extension = when { pathExtension in setOf("srt", "vtt", "ass", "ssa", "sub") -> pathExtension; text.trimStart().startsWith("WEBVTT", true) -> "vtt"; text.contains("[Script Info]", true) -> "ass"; else -> "srt" }
    FlixoraSubtitleParser.parse(subtitle.label, subtitle.language.ifBlank { "und" }, text, extension)
}
internal data class FlixoraSubtitleDocument(val name: String, val language: String, val cues: List<FlixoraSubtitleCue>)

internal fun FlixoraSubtitleDocument.toSrtText(): String = cues.mapIndexed { index, cue ->
    fun stamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        return String.format(java.util.Locale.US, "%02d:%02d:%02d,%03d", safe / 3_600_000L, (safe % 3_600_000L) / 60_000L, (safe % 60_000L) / 1_000L, safe % 1_000L)
    }
    "${index + 1}\\n${stamp(cue.startMs)} --> ${stamp(cue.endMs)}\\n${cue.text}"
}.joinToString("\\n\\n")
internal data class FlixoraSubtitleStyle(
    val fontSize: Float = 20f,
    val textColor: Long = 0xFFFFFFFF,
    val backgroundColor: Long = 0xFF000000,
    val backgroundOpacity: Float = 0.24f,
    val verticalPosition: Float = 92f,
    val outline: Float = 1.5f,
    val shadow: Float = 1f
)

internal object FlixoraSubtitleParser {
    private val timestamp = Regex("""(?:(\d{1,2}):)?(\d{2}):(\d{2})[,.](\d{1,3})""")

    private fun timeMs(value: String): Long? {
        val m = timestamp.find(value) ?: return null
        val h = m.groupValues[1].ifBlank { "0" }.toLongOrNull() ?: 0L
        val min = m.groupValues[2].toLongOrNull() ?: return null
        val sec = m.groupValues[3].toLongOrNull() ?: return null
        val fraction = m.groupValues[4].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return ((h * 3600 + min * 60 + sec) * 1000) + fraction
    }

    fun parse(name: String, language: String, source: String, extension: String): FlixoraSubtitleDocument {
        val text = source.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        require(text.isNotBlank()) { "Subtitle file is empty." }
        val lower = text.trimStart().lowercase()
        require(!lower.startsWith("<html") && !lower.startsWith("<!doctype html") && !lower.startsWith("{")) {
            "Selected file is not a subtitle."
        }
        val cues = when (extension.lowercase()) {
            "ass", "ssa" -> parseAss(text)
            "sub" -> parseMicroDvd(text)
            "srt", "vtt" -> parseSrtVtt(text)
            else -> throw IllegalArgumentException("Supported import formats: SRT, VTT, ASS, SSA and SUB.")
        }
        require(cues.isNotEmpty()) { "No valid subtitle cues were found in this file." }
        return FlixoraSubtitleDocument(name, language, cues.sortedBy { it.startMs })
    }

    private fun parseSrtVtt(text: String): List<FlixoraSubtitleCue> {
        val result = mutableListOf<FlixoraSubtitleCue>()
        val blocks = text.split(Regex("\\n\\s*\\n"))
        for (block in blocks) {
            val lines = block.lines()
            val index = lines.indexOfFirst { it.contains("-->") }
            if (index < 0) continue
            val parts = lines[index].split("-->")
            if (parts.size < 2) continue
            val start = timeMs(parts[0].trim()) ?: continue
            val end = timeMs(parts[1].trim().substringBefore(' ').trim()) ?: continue
            val body = lines.drop(index + 1).joinToString("\n")
                .replace(Regex("<[^>]+>"), "").replace("&nbsp;", " ").trim()
            if (body.isNotBlank() && end > start) result += FlixoraSubtitleCue(start, end, body)
        }
        return result
    }

    private fun parseAss(text: String): List<FlixoraSubtitleCue> {
        val result = mutableListOf<FlixoraSubtitleCue>()
        val format = text.lineSequence().firstOrNull { it.trim().startsWith("Format:", true) }
            ?.substringAfter(':')?.split(',')?.map { it.trim().lowercase() }.orEmpty()
        val startIndex = format.indexOf("start")
        val endIndex = format.indexOf("end")
        val textIndex = format.indexOf("text")
        if (startIndex < 0 || endIndex < 0 || textIndex < 0) return result
        for (line in text.lineSequence().filter { it.trim().startsWith("Dialogue:", true) }) {
            val fields = line.substringAfter(':').split(',', limit = format.size)
            if (fields.size < format.size) continue
            val start = timeMs(fields[startIndex].trim()) ?: continue
            val end = timeMs(fields[endIndex].trim()) ?: continue
            val body = fields[textIndex].replace(Regex("\\{[^}]*}"), "")
                .replace("\\N", "\n").replace("\\n", "\n").trim()
            if (body.isNotBlank() && end > start) result += FlixoraSubtitleCue(start, end, body)
        }
        return result
    }

    private fun parseMicroDvd(text: String): List<FlixoraSubtitleCue> {
        val result = mutableListOf<FlixoraSubtitleCue>()
        val fps = 25.0
        val pattern = Regex("""^\{(\d+)}\{(\d+)}(.*)$""")
        for (line in text.lineSequence()) {
            val m = pattern.matchEntire(line.trim()) ?: continue
            val start = ((m.groupValues[1].toLong() / fps) * 1000).toLong()
            val end = ((m.groupValues[2].toLong() / fps) * 1000).toLong()
            val body = m.groupValues[3].replace("|", "\n").trim()
            if (body.isNotBlank() && end > start) result += FlixoraSubtitleCue(start, end, body)
        }
        return result
    }
}

@Composable
internal fun FlixoraSubtitleOverlay(
    player: ExoPlayer?,
    document: FlixoraSubtitleDocument?,
    enabled: Boolean,
    delayMs: Long,
    style: FlixoraSubtitleStyle,
    modifier: Modifier = Modifier
) {
    var position by remember(player) { mutableStateOf(0L) }
    LaunchedEffect(player) {
        while (true) {
            position = player?.currentPosition ?: 0L
            delay(100)
        }
    }
    val cue = if (enabled) document?.cues?.firstOrNull {
        position - delayMs >= it.startMs && position - delayMs <= it.endMs
    } else null
    if (cue != null) {
        val bottom = (100f - style.verticalPosition).coerceIn(5f, 95f)
        androidx.compose.foundation.layout.Box(
            modifier = modifier.fillMaxWidth().padding(bottom = (bottom * 2.2f).dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Text(
                cue.text,
                color = Color(style.textColor),
                fontSize = style.fontSize.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black,
                        blurRadius = (style.outline + style.shadow).coerceAtLeast(0.1f),
                        offset = Offset(style.shadow, style.shadow)
                    )
                ),
                modifier = Modifier.clip(RoundedCornerShape(4.dp))
                    .background(Color(style.backgroundColor).copy(alpha = style.backgroundOpacity))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
internal fun FlixoraSubtitleStyleDialog(
    initial: FlixoraSubtitleStyle,
    onDismiss: () -> Unit,
    onSave: (FlixoraSubtitleStyle) -> Unit
) {
    var fontSize by remember { mutableStateOf(initial.fontSize) }
    var opacity by remember { mutableStateOf(initial.backgroundOpacity) }
    var position by remember { mutableStateOf(initial.verticalPosition) }
    var outline by remember { mutableStateOf(initial.outline) }
    var shadow by remember { mutableStateOf(initial.shadow) }
    var textColor by remember { mutableStateOf(initial.textColor) }
    var backgroundColor by remember { mutableStateOf(initial.backgroundColor) }
    val textColors = listOf(0xFFFFFFFF, 0xFFFFFF00, 0xFF00FF80, 0xFF00D5FF, 0xFFFFB347, 0xFFFF7070)
    val backgrounds = listOf(0xFF000000, 0xFF333333, 0xFF101827)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Subtitle Appearance", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Font size: ${fontSize.toInt()} sp", color = Color.White)
                Slider(fontSize, { fontSize = it }, valueRange = 12f..60f, colors = SliderDefaults.colors(thumbColor = Color(0xFFD6AD55), activeTrackColor = Color(0xFFD6AD55), inactiveTrackColor = Color(0xFFD6AD55).copy(alpha = 0.25f)))
                Text("Text colour", color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    textColors.forEach { c ->
                        Spacer(Modifier.width(24.dp).height(24.dp).clip(RoundedCornerShape(50))
                            .background(Color(c)).clickable { textColor = c })
                    }
                }
                Text("Background colour", color = Color.White, modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    backgrounds.forEach { c ->
                        Spacer(Modifier.width(24.dp).height(24.dp).clip(RoundedCornerShape(50))
                            .background(Color(c)).clickable { backgroundColor = c })
                    }
                }
                Text("Background opacity: ${(opacity * 100).toInt()}%", color = Color.White)
                Slider(opacity, { opacity = it }, valueRange = 0f..1f, colors = SliderDefaults.colors(thumbColor = Color(0xFFD6AD55), activeTrackColor = Color(0xFFD6AD55), inactiveTrackColor = Color(0xFFD6AD55).copy(alpha = 0.25f)))
                Text("Vertical position: ${position.toInt()}%", color = Color.White)
                Slider(position, { position = it }, valueRange = 5f..95f, colors = SliderDefaults.colors(thumbColor = Color(0xFFD6AD55), activeTrackColor = Color(0xFFD6AD55), inactiveTrackColor = Color(0xFFD6AD55).copy(alpha = 0.25f)))
                Text("Outline: ${"%.1f".format(outline)}", color = Color.White)
                Slider(outline, { outline = it }, valueRange = 0f..5f, colors = SliderDefaults.colors(thumbColor = Color(0xFFD6AD55), activeTrackColor = Color(0xFFD6AD55), inactiveTrackColor = Color(0xFFD6AD55).copy(alpha = 0.25f)))
                Text("Shadow: ${"%.1f".format(shadow)}", color = Color.White)
                Slider(shadow, { shadow = it }, valueRange = 0f..5f, colors = SliderDefaults.colors(thumbColor = Color(0xFFD6AD55), activeTrackColor = Color(0xFFD6AD55), inactiveTrackColor = Color(0xFFD6AD55).copy(alpha = 0.25f)))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(FlixoraSubtitleStyle(fontSize, textColor, backgroundColor, opacity, position, outline, shadow))
            }) { Text("Save", color = Color(0xFFD6AD55)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = Color(0xFF171717),
        titleContentColor = Color.White,
        textContentColor = Color.White
    )
}
