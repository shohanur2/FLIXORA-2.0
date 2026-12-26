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
    external fun startDownload(url: String, headersJson: String, destination: String): String
    external fun downloadStatus(id: String): String
    external fun cancelDownload(id: String): String
}
