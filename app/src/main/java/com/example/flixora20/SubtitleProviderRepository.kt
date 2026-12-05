package com.example.flixora20

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

internal data class FlixoraSubtitleOption(
    val language: String,
    val provider: String,
    val releaseName: String,
    val format: String,
    val downloadUrl: String,
    val pageUrl: String,
    val subsourceId: Long
) {
    val displayName: String
        get() = "${language.uppercase()} · $provider"
}

internal object SubtitleProviderRepository {
    private const val FUNCTION_URL = "https://vxqqmilgmfrdcndorhvz.supabase.co/functions/v1/flixora-subtitles"
    private const val ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InZ4cXFtaWxnbWZyZGNuZG9yaHZ6Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTQwNTY0MzYsImV4cCI6MjEwOTYzMjQzNn0.e9AaxUe-oRf3ic1F6Db78i-YQlJbEKF1f9evX6fIY3k"
    val supportedLanguages = listOf(
        "EN","BN","HI","UR","AR","ES","FR","DE","PT","RU","JA","KO","ZH","TR","IT","NL","PL","TH","ID","MS","FA"
    )

    private fun normalizeLanguage(raw: String): String = when (raw.trim().lowercase()) {
        "bn", "ben", "bengali", "bangla" -> "bn"
        "en", "eng", "english" -> "en"
        "hi", "hin", "hindi" -> "hi"
        "ur", "urd", "urdu" -> "ur"
        "ko", "kor", "korean" -> "ko"
        "ja", "jpn", "japanese" -> "ja"
        "zh", "zho", "chi", "chinese" -> "zh"
        "ar", "ara", "arabic" -> "ar"
        "es", "spa", "spanish" -> "es"
        "fr", "fra", "french" -> "fr"
        "de", "deu", "ger", "german" -> "de"
        "pt", "por", "portuguese" -> "pt"
        "ru", "rus", "russian" -> "ru"
        "tr", "tur", "turkish" -> "tr"
        "it", "ita", "italian" -> "it"
        "nl", "nld", "dutch" -> "nl"
        "pl", "pol", "polish" -> "pl"
        "th", "tha", "thai" -> "th"
        "id", "ind", "indonesian" -> "id"
        "ms", "msa", "malay" -> "ms"
        "fa", "fas", "persian" -> "fa"
        else -> raw.trim().lowercase()
    }

    suspend fun search(
        title: String,
        year: String,
        isSeries: Boolean,
        season: Int,
        episode: Int
    ): List<FlixoraSubtitleOption> = withContext(Dispatchers.IO) {
        require(title.isNotBlank()) { "A title is required to search subtitles." }
        val body = JSONObject()
            .put("action", "search_title_fallback")
            .put("title", title)
            .put("year", year)
            .put("mediaType", if (isSeries) "tv" else "movie")
            .put("languages", supportedLanguages.joinToString(","))
            .put("season", season)
            .put("episode", episode)
        var payload = post(body)
        var rows = payload.optJSONArray("subtitles") ?: org.json.JSONArray()
        if (rows.length() == 0) {
            payload = post(JSONObject(body.toString()).put("action", "search_last_resort"))
            rows = payload.optJSONArray("subtitles") ?: org.json.JSONArray()
        }
        buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val language = normalizeLanguage(row.optString("language"))
                val provider = row.optString("provider")
                val url = row.optString("downloadUrl")
                val subsourceId = row.optLong("subsourceId", 0L)
                if (language !in supportedLanguages.map { it.lowercase() }) continue
                if (provider.isBlank() || (url.isBlank() && subsourceId <= 0L)) continue
                add(
                    FlixoraSubtitleOption(
                        language = language,
                        provider = provider,
                        releaseName = row.optString("releaseName").ifBlank { provider },
                        format = row.optString("format").ifBlank { "srt" },
                        downloadUrl = url,
                        pageUrl = row.optString("pageUrl"),
                        subsourceId = subsourceId
                    )
                )
            }
        }.distinctBy { "${it.language}|${it.provider}|${it.releaseName}|${it.downloadUrl}" }
            .take(70)
    }

    suspend fun download(
        context: Context,
        option: FlixoraSubtitleOption,
        isSeries: Boolean,
        season: Int,
        episode: Int
    ): FlixoraSubtitleDocument = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "flixora_provider_subtitles").apply { mkdirs() }
        val identity = listOf(option.language, option.provider, option.releaseName, season, episode).joinToString("|")
        val baseName = "provider_${identity.hashCode().toUInt().toString(16)}"
        folder.listFiles()?.firstOrNull { it.name.startsWith("$baseName.") && it.length() >= 16L }?.let { cached ->
            val text = decode(cached.readBytes())
            return@withContext FlixoraSubtitleParser.parse(cached.name, option.language, text, cached.extension)
        }

        val body = if (option.subsourceId > 0L || option.provider.equals("SubSource", true)) {
            JSONObject()
                .put("action", "download_subsource")
                .put("subtitleId", option.subsourceId)
                .put("releaseName", option.releaseName)
                .put("season", season)
                .put("episode", episode)
                .put("mediaType", if (isSeries) "tv" else "movie")
        } else {
            JSONObject()
                .put("action", "download_provider_subtitle")
                .put("provider", providerKey(option.provider))
                .put("downloadUrl", option.downloadUrl)
                .put("pageUrl", option.pageUrl)
                .put("season", season)
                .put("episode", episode)
                .put("mediaType", if (isSeries) "tv" else "movie")
        }
        val payload = post(body)
        val encoded = payload.optString("contentBase64")
        require(encoded.isNotBlank()) { payload.optString("error", "Subtitle download returned no content.") }
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        require(bytes.size in 8..(5 * 1024 * 1024)) { "Downloaded subtitle is empty or too large." }
        val extension = payload.optString("extension").lowercase().takeIf {
            it in setOf("srt","ass","ssa","vtt")
        } ?: "srt"
        val name = payload.optString("fileName").ifBlank { "subtitle.$extension" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val stored = File(folder, "$baseName.$extension")
        stored.writeBytes(bytes)
        FlixoraSubtitleParser.parse(name, option.language, decode(bytes), extension)
    }

    private fun providerKey(provider: String): String = when (provider.lowercase()) {
        "subdl" -> "subdl"
        "opensubtitles" -> "opensubtitles"
        "isubtitles" -> "isubtitles"
        "bollynook" -> "bollynook"
        "gestdown" -> "gestdown"
        "tvsubtitles" -> "tvsubtitles"
        else -> provider.lowercase()
    }

    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return bytes.copyOfRange(2, bytes.size - ((bytes.size - 2) % 2)).toString(Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return bytes.copyOfRange(2, bytes.size - ((bytes.size - 2) % 2)).toString(Charsets.UTF_16BE)
        }
        return bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
    }

    private fun post(body: JSONObject): JSONObject {
        val connection = (URL(FUNCTION_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 35000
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
                val detail = runCatching { JSONObject(text).optString("error") }.getOrNull().orEmpty()
                val message = if (connection.responseCode == 422 &&
                    detail.contains("unambiguous exact episode", ignoreCase = true)
                ) {
                    "This subtitle archive does not contain one clear match for this episode. Please choose another subtitle release."
                } else {
                    detail.takeIf { it.isNotBlank() }
                        ?: "Subtitle service could not download this subtitle (HTTP ${connection.responseCode})."
                }
                throw IllegalStateException(message)
            }
            JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }
}
