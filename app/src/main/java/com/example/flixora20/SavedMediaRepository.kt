package com.example.flixora20

import android.content.Context
import com.example.flixora20.data.FlixoraMediaItem
import org.json.JSONArray
import org.json.JSONObject

internal object SavedMediaRepository {
    private const val PREFS = "flixora_player_actions"
    private const val IDS_KEY = "my_list"
    private const val ITEMS_KEY = "saved_items_json"

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isSaved(context: Context, id: String): Boolean {
        val prefs = preferences(context)
        return prefs.getStringSet(IDS_KEY, emptySet())?.contains(id) == true ||
            load(context).any { it.id == id }
    }

    fun load(context: Context): List<FlixoraMediaItem> {
        val raw = preferences(context).getString(ITEMS_KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val json = array.optJSONObject(index) ?: continue
                    val id = json.optString("id").takeIf { it.isNotBlank() } ?: continue
                    add(
                        FlixoraMediaItem(
                            id = id,
                            title = json.optString("title"),
                            isSeries = json.optBoolean("isSeries"),
                            detailPath = json.optString("detailPath"),
                            cover = json.optString("cover"),
                            backdrop = json.optString("backdrop"),
                            rating = json.optString("rating"),
                            year = json.optString("year"),
                            genre = json.optString("genre"),
                            country = json.optString("country"),
                            description = json.optString("description"),
                            durationMin = json.optInt("durationMin"),
                            subjectType = json.optInt("subjectType"),
                            language = json.optString("language"),
                            sourceSection = json.optString("sourceSection"),
                            releaseDate = json.optString("releaseDate"),
                            source = json.optString("source")
                        )
                    )
                }
            }.distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, item: FlixoraMediaItem): List<FlixoraMediaItem> {
        val items = load(context).filterNot { it.id == item.id } + item
        val ids = preferences(context).getStringSet(IDS_KEY, emptySet()).orEmpty() + item.id
        persist(context, items, ids)
        return items
    }

    fun remove(context: Context, id: String): List<FlixoraMediaItem> {
        val items = load(context).filterNot { it.id == id }
        val ids = preferences(context).getStringSet(IDS_KEY, emptySet()).orEmpty() - id
        persist(context, items, ids)
        return items
    }

    fun hydrate(context: Context, availableItems: List<FlixoraMediaItem>): List<FlixoraMediaItem> {
        val prefs = preferences(context)
        val existing = load(context).associateBy { it.id }.toMutableMap()
        val ids = prefs.getStringSet(IDS_KEY, emptySet())?.toSet().orEmpty()
        if (ids.isEmpty()) return existing.values.toList()
        val available = availableItems.distinctBy { it.id }.associateBy { it.id }
        ids.forEach { id ->
            if (!existing.containsKey(id)) available[id]?.let { existing[id] = it }
        }
        val result = existing.values.toList()
        persist(context, result, ids)
        return result
    }

    private fun persist(context: Context, items: List<FlixoraMediaItem>, ids: Set<String>) {
        val unique = items.distinctBy { it.id }
        val array = JSONArray()
        unique.forEach { item ->
            array.put(item.toJson().apply {
                put("language", item.language)
                put("sourceSection", item.sourceSection)
                put("source", item.source)
            })
        }
        preferences(context).edit()
            .putString(ITEMS_KEY, array.toString())
            .putStringSet(IDS_KEY, ids + unique.map { it.id })
            .apply()
    }
}
