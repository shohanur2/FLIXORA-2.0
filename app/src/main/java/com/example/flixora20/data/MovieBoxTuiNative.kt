package com.example.flixora20.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * JNI bridge to the MovieBox-Tui v0.1.31 resolver and in-process stream relay.
 * The existing FLIXORA Media3/ExoPlayer UI remains the playback surface.
 */
internal object MovieBoxTuiNative {
    init {
        System.loadLibrary("flixora_moviebox")
    }

    external fun resolveStreams(subjectId: String, season: Int, episode: Int, isSeries: Boolean): String
    external fun details(subjectId: String): String
    external fun captions(subjectId: String, resourceId: String): String
}

internal object MovieBoxTuiPlaybackRepository {
    suspend fun resolveStreams(
        subjectId: String,
        season: Int,
        episode: Int,
        isSeries: Boolean
    ): JSONObject = withContext(Dispatchers.IO) {
        val result = JSONObject(MovieBoxTuiNative.resolveStreams(subjectId, season, episode, isSeries))
        if (!result.optBoolean("ok")) {
            throw IllegalStateException(result.optString("error", "Playback source unavailable"))
        }
        result
    }

    suspend fun details(subjectId: String): JSONObject = withContext(Dispatchers.IO) {
        val result = JSONObject(MovieBoxTuiNative.details(subjectId))
        if (!result.optBoolean("ok")) {
            throw IllegalStateException(result.optString("error", "Media details unavailable"))
        }
        result
    }

    suspend fun captions(subjectId: String, resourceId: String): JSONObject = withContext(Dispatchers.IO) {
        val result = JSONObject(MovieBoxTuiNative.captions(subjectId, resourceId))
        if (!result.optBoolean("ok")) {
            throw IllegalStateException(result.optString("error", "Subtitle sources unavailable"))
        }
        result
    }
}
