package com.example.flixora20.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

data class ComingSoonRequestStatus(
    val requestCount: Long,
    val requested: Boolean
)

object ComingSoonRequestRepository {
    private const val SUPABASE_URL = "https://vxqqmilgmfrdcndorhvz.supabase.co"
    private const val SUPABASE_PUBLISHABLE_KEY = "sb_publishable_tHcvf0zW4xXg3YaklK2rwg_9FePm6MN"
    private const val PREFS = "flixora_coming_soon"
    private const val DEVICE_ID = "installation_id"

    private fun installationId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString(DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        return UUID.randomUUID().toString().also {
            prefs.edit().putString(DEVICE_ID, it).commit()
        }
    }

    suspend fun getStatus(context: Context, mediaId: String): ComingSoonRequestStatus =
        call(context, mediaId, submit = false)

    suspend fun submit(context: Context, mediaId: String): ComingSoonRequestStatus =
        call(context, mediaId, submit = true)

    private suspend fun call(
        context: Context,
        mediaId: String,
        submit: Boolean
    ): ComingSoonRequestStatus = withContext(Dispatchers.IO) {
        require(mediaId.isNotBlank() && mediaId.length <= 255) { "Invalid Coming Soon content id" }
        val connection = (URL("$SUPABASE_URL/rest/v1/rpc/coming_soon_request").openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("apikey", SUPABASE_PUBLISHABLE_KEY)
            connection.setRequestProperty("Authorization", "Bearer $SUPABASE_PUBLISHABLE_KEY")
            val body = JSONObject()
                .put("p_media_id", mediaId)
                .put("p_device_id", installationId(context))
                .put("p_submit", submit)
                .toString()
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Could not update request count ($code): $response")
            }
            val json = JSONObject(response)
            ComingSoonRequestStatus(
                requestCount = json.optLong("request_count", 0L),
                requested = json.optBoolean("requested", false)
            )
        } finally {
            connection.disconnect()
        }
    }
}
