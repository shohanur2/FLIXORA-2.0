package com.example.flixora20.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class FlixoraMediaItem(
    val id: String,
    val title: String,
    val isSeries: Boolean,
    val detailPath: String,
    val cover: String,
    val backdrop: String,
    val rating: String,
    val year: String,
    val genre: String,
    val country: String,
    val description: String,
    val durationMin: Int,
    val subjectType: Int
)

data class FlixoraHomeSection(
    val title: String,
    val items: List<FlixoraMediaItem>,
    val ranked: Boolean,
    val isBanner: Boolean
)

object SparkBoxCoreRepository {
    suspend fun loadHome(): List<FlixoraHomeSection> = withContext(Dispatchers.IO) {
        val envelope = JSONObject(SparkBoxNative.home())
        if (!envelope.optBoolean("ok")) {
            throw IllegalStateException(
                envelope.optString("error", "Unable to load MovieBox home feed")
            )
        }

        val data = envelope.optJSONArray("data")
            ?: throw IllegalStateException("MovieBox returned an invalid home feed")

        buildList {
            for (sectionIndex in 0 until data.length()) {
                val section = data.optJSONObject(sectionIndex) ?: continue
                val rawItems = section.optJSONArray("items")
                val items = buildList {
                    if (rawItems != null) {
                        for (itemIndex in 0 until rawItems.length()) {
                            val item = rawItems.optJSONObject(itemIndex) ?: continue
                            add(
                                FlixoraMediaItem(
                                    id = item.optString("id"),
                                    title = item.optString("title"),
                                    isSeries = item.optBoolean("isSeries"),
                                    detailPath = item.optString("detailPath"),
                                    cover = item.optString("cover"),
                                    backdrop = item.optString("backdrop"),
                                    rating = item.optString("rating"),
                                    year = item.optString("year"),
                                    genre = item.optString("genre"),
                                    country = item.optString("country"),
                                    description = item.optString("description"),
                                    durationMin = item.optInt("durationMin"),
                                    subjectType = item.optInt("subjectType")
                                )
                            )
                        }
                    }
                }
                add(
                    FlixoraHomeSection(
                        title = section.optString("title"),
                        items = items,
                        ranked = section.optBoolean("ranked"),
                        isBanner = section.optBoolean("isBanner")
                    )
                )
            }
        }
    }
}
