package com.example.flixora20

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class BanglaSubtitleTrack(val label: String, val url: String)

object BanglaSubtitleRepository {
    private const val FUNCTION_URL = "https://vxqqmilgmfrdcndorhvz.supabase.co/functions/v1/flixora-subtitles"
    private const val ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InZ4cXFtaWxnbWZyZGNuZG9yaHZ6Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTQwNTY0MzYsImV4cCI6MjEwOTYzMjQzNn0.e9AaxUe-oRf3ic1F6Db78i-YQlJbEKF1f9evX6fIY3k"

    suspend fun findForPlayback(
        context: Context,
        title: String,
        year: String,
        isSeries: Boolean,
        season: Int,
        episode: Int
    ): List<BanglaSubtitleTrack> = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext emptyList()
        runCatching {
            val mediaType = if (isSeries) "tv" else "movie"
            val common = JSONObject()
                .put("title", title)
                .put("year", year)
                .put("mediaType", mediaType)
                .put("languages", "BN")
                .put("season", season)
                .put("episode", episode)

            var result = post(common.put("action", "search_title_fallback"))
            var rows = result.optJSONArray("subtitles") ?: JSONArray()
            if (rows.length() == 0) {
                result = post(JSONObject(common.toString()).put("action", "search_last_resort"))
                rows = result.optJSONArray("subtitles") ?: JSONArray()
            }

            val output = mutableListOf<BanglaSubtitleTrack>()
            val seen = mutableSetOf<String>()
            val folder = File(context.cacheDir, "flixora_bangla_subtitles").apply { mkdirs() }
            for (index in 0 until minOf(rows.length(), 5)) {
                val row = rows.optJSONObject(index) ?: continue
                val languageCandidates = listOf("language", "lang", "languageName", "language_name", "languageCode", "language_code", "langCode", "lang_code", "label", "releaseName", "fileName", "subtitleName")
                    .map { key -> row.optString(key).trim().lowercase() }
                    .filter { it.isNotBlank() && it != "null" }
                val isBangla = languageCandidates.any { candidate ->
                    candidate.contains("বাংলা") || candidate.contains("bangla") || candidate.contains("bengali") ||
                        candidate == "bn" || candidate == "ben" || candidate.startsWith("bn-") || candidate.startsWith("ben-")
                }
                if (!isBangla) continue
                val provider = row.optString("provider").ifBlank { "Subtitle" }
                val identity = row.optString("subsourceId").ifBlank {
                    row.optString("downloadUrl").ifBlank { row.optString("fileName") }
                }
                if (!seen.add(identity)) continue

                val baseName = "bn_${(title + season + episode + provider + identity).hashCode().toUInt().toString(16)}"
                val cached = folder.listFiles()?.firstOrNull {
                    it.name.startsWith("$baseName.") && it.isFile && it.length() >= 16L
                }
                val target = if (cached != null) cached else {
                    val downloadBody = if (row.has("subsourceId")) {
                        JSONObject()
                            .put("action", "download_subsource")
                            .put("subtitleId", row.optLong("subsourceId"))
                            .put("releaseName", row.optString("releaseName"))
                            .put("season", season)
                            .put("episode", episode)
                            .put("mediaType", mediaType)
                    } else {
                        JSONObject()
                            .put("action", "download_provider_subtitle")
                            .put("provider", provider.lowercase())
                            .put("downloadUrl", row.optString("downloadUrl"))
                            .put("pageUrl", row.optString("pageUrl"))
                            .put("season", season)
                            .put("episode", episode)
                            .put("mediaType", mediaType)
                    }
                    val downloaded = post(downloadBody)
                    val encoded = downloaded.optString("contentBase64")
                    if (encoded.isBlank()) continue
                    val bytes = Base64.decode(encoded, Base64.DEFAULT)
                    if (bytes.size < 16 || bytes.size > 5 * 1024 * 1024) continue
                    val extension = downloaded.optString("extension").lowercase()
                        .takeIf { it in setOf("srt", "ass", "ssa", "vtt", "ttml", "xml") } ?: "srt"
                    File(folder, "$baseName.$extension").also { it.writeBytes(bytes) }
                }
                if (target.isFile && target.length() >= 16L) {
                    output += BanglaSubtitleTrack("Bangla • $provider", target.toURI().toString())
                }
                if (output.size >= 3) break
            }
            output
        }.getOrElse { error ->
            android.util.Log.w("FLIXORA_SUBTITLE", "Bangla subtitle lookup failed", error)
            emptyList()
        }
    }

    private fun post(body: JSONObject): JSONObject {
        val connection = (URL(FUNCTION_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 30000
            doOutput = true
            setRequestProperty("apikey", ANON_KEY)
            setRequestProperty("Authorization", "Bearer $ANON_KEY")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Subtitle service HTTP ${connection.responseCode}: ${text.take(180)}")
            }
            JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }
}
