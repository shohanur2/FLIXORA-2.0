package com.example.data.remote

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.StreamOption
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * ClipBox-style FastLoad memory:
 * Remembers which server actually worked for a title / season / episode / language so the next
 * open (or the prefetched next episode) can go straight to the proven winner instead of probing
 * every candidate from scratch.
 */
object FastLoadCache {
    private const val PREFS_NAME = "cinenova_fastload_v1"
    private const val KEY_ENTRIES_JSON = "fastload_entries_json"
    private const val MAX_ENTRIES = 160
    private const val MAX_AGE_MS = 14L * 24L * 60L * 60L * 1000L

    /** A cached entry verified within this window can skip the startup probe entirely. */
    const val FRESH_VERIFIED_MS = 10L * 60L * 1000L

    data class Entry(
        val streamUrl: String,
        val streamLabel: String,
        val quality: String,
        val format: String,
        val verifiedAtMs: Long,
        val savedAtMs: Long,
        val useCount: Int = 0,
        val pinned: Boolean = false
    )

    @Volatile
    private var prefs: SharedPreferences? = null

    private val entries = ConcurrentHashMap<String, Entry>()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val raw = sp.getString(KEY_ENTRIES_JSON, null)
        if (raw.isNullOrBlank()) return
        runCatching {
            val root = JSONObject(raw)
            val now = System.currentTimeMillis()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                val savedAt = obj.optLong("savedAtMs", 0L)
                val streamUrl = obj.optString("url", "")
                if (savedAt <= 0L || streamUrl.isBlank() || now - savedAt > MAX_AGE_MS) continue
                entries[key] = Entry(
                    streamUrl = streamUrl,
                    streamLabel = obj.optString("label", ""),
                    quality = obj.optString("quality", ""),
                    format = obj.optString("format", ""),
                    verifiedAtMs = obj.optLong("verifiedAtMs", 0L),
                    savedAtMs = savedAt,
                    useCount = obj.optInt("useCount", 0),
                    pinned = obj.optBoolean("pinned", false)
                )
            }
        }
    }

    fun key(itemId: String, season: Int, episode: Int, isMovie: Boolean, langCode: String): String {
        val id = itemId.trim()
        if (id.isBlank()) return ""
        val se = if (isMovie) "movie" else "s${season}e${episode}"
        val lang = langCode.trim().lowercase().ifBlank { "default" }
        return "$id|$se|$lang"
    }

    @Synchronized
    fun remember(key: String, stream: StreamOption, verified: Boolean = true, pinned: Boolean = false) {
        if (key.isBlank() || stream.url.isBlank()) return
        val now = System.currentTimeMillis()
        val streamUrl = stream.url.trim()
        val old = entries[key]
        val sameUrl = old != null && old.streamUrl.equals(streamUrl, ignoreCase = true)
        entries[key] = Entry(
            streamUrl = streamUrl,
            streamLabel = stream.label,
            quality = stream.quality,
            format = stream.format,
            // Never carry a previous URL's verification timestamp onto a different URL, otherwise
            // an unverified fallback URL could bypass the FastLoad probe as if it were fresh.
            verifiedAtMs = if (verified) now else if (sameUrl) (old?.verifiedAtMs ?: 0L) else 0L,
            savedAtMs = now,
            useCount = (old?.useCount ?: 0) + 1,
            pinned = pinned || (sameUrl && old?.pinned == true)
        )
        if (entries.size > MAX_ENTRIES) {
            val staleKeys = entries.entries
                .sortedByDescending { it.value.savedAtMs }
                .drop(MAX_ENTRIES)
                .map { it.key }
            staleKeys.forEach { entries.remove(it) }
        }
        persist()
    }

    fun get(key: String): Entry? {
        if (key.isBlank()) return null
        val entry = entries[key] ?: return null
        if (System.currentTimeMillis() - entry.savedAtMs > MAX_AGE_MS) {
            entries.remove(key)
            return null
        }
        return entry
    }

    /** Returns the remembered entry only if it was actually probed/verified recently. */
    fun getFresh(key: String, maxAgeMs: Long = FRESH_VERIFIED_MS): Entry? {
        val entry = get(key) ?: return null
        if (entry.verifiedAtMs <= 0L) return null
        val age = System.currentTimeMillis() - entry.verifiedAtMs
        return if (age in 0..maxAgeMs) entry else null
    }

    /**
     * Moves a remembered server to the front when it is at least as high quality as the best
     * candidate (or the user explicitly pinned it). Lower-quality remembered servers only move
     * to the front of their own quality tier so a 480p memory can never override a 1080p/4K pick.
     */
    fun orderWithRemembered(key: String, rankedStreams: List<StreamOption>): List<StreamOption> {
        if (key.isBlank() || rankedStreams.size <= 1) return rankedStreams
        val remembered = get(key) ?: return rankedStreams
        val idx = rankedStreams.indexOfFirst {
            it.url.trim().equals(remembered.streamUrl.trim(), ignoreCase = true)
        }
        if (idx <= 0) return rankedStreams

        val target = rankedStreams[idx]
        val topHeight = resolutionHeight(rankedStreams.first())
        val targetHeight = resolutionHeight(target)
        val destination = if (remembered.pinned || topHeight == null || targetHeight == null || targetHeight >= topHeight) {
            0
        } else {
            val firstOfTier = rankedStreams.indexOfFirst { resolutionHeight(it) == targetHeight }
            if (firstOfTier in 0 until idx) firstOfTier else idx
        }
        if (destination == idx) return rankedStreams
        val mutable = rankedStreams.toMutableList()
        mutable.removeAt(idx)
        mutable.add(destination.coerceIn(0, mutable.size), target)
        return mutable
    }

    /** Returns the matching StreamOption if this key has a recently verified winner. */
    fun freshStream(key: String, streams: List<StreamOption>, maxAgeMs: Long = FRESH_VERIFIED_MS): StreamOption? {
        val entry = getFresh(key, maxAgeMs) ?: return null
        return streams.firstOrNull {
            it.url.trim().equals(entry.streamUrl.trim(), ignoreCase = true)
        }
    }

    @Synchronized
    fun forgetUrl(url: String) {
        val target = url.trim()
        if (target.isBlank()) return
        var changed = false
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.streamUrl.equals(target, ignoreCase = true)) {
                iterator.remove()
                changed = true
            }
        }
        if (changed) persist()
    }

    private fun persist() {
        val sp = prefs ?: return
        val now = System.currentTimeMillis()
        val trimmed = entries.entries
            .filter { now - it.value.savedAtMs <= MAX_AGE_MS }
            .sortedByDescending { it.value.savedAtMs }
            .take(MAX_ENTRIES)
        val root = JSONObject()
        trimmed.forEach { (key, entry) ->
            root.put(
                key,
                JSONObject().apply {
                    put("url", entry.streamUrl)
                    put("label", entry.streamLabel)
                    put("quality", entry.quality)
                    put("format", entry.format)
                    put("verifiedAtMs", entry.verifiedAtMs)
                    put("savedAtMs", entry.savedAtMs)
                    put("useCount", entry.useCount)
                    put("pinned", entry.pinned)
                }
            )
        }
        runCatching { sp.edit().putString(KEY_ENTRIES_JSON, root.toString()).apply() }
    }

    private fun resolutionHeight(opt: StreamOption): Int? {
        val text = "${opt.quality} ${opt.label}".lowercase()
        Regex("""(2160|1440|1080|720|540|480|360)""").find(text)?.value?.toIntOrNull()?.let { return it }
        return when {
            text.contains("4k") || text.contains("uhd") -> 2160
            text.contains("2k") -> 1440
            text.contains("fhd") -> 1080
            text.contains("hd") -> 720
            text.contains("sd") -> 480
            else -> null
        }
    }
}
