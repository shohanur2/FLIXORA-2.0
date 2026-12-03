package com.example.flixora20

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

internal data class FlixoraDownload(
    val id: String,
    val title: String,
    val subtitle: String,
    val poster: String,
    val sourceUrl: String,
    val headers: Map<String, String>,
    val filePath: String,
    val downloaded: Long,
    val total: Long,
    val speed: Long,
    val status: String
) {
    val percent: Int get() = if (total > 0) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
}

internal object FlixoraDownloadStore {
    private const val PREFS = "flixora_download_store"
    private const val KEY_RECORDS = "records"
    private const val KEY_PAUSED = "paused"

    fun all(context: Context): List<FlixoraDownload> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RECORDS, "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val h = o.optJSONObject("headers") ?: JSONObject()
                val headers = buildMap { val keys = h.keys(); while (keys.hasNext()) { val k = keys.next(); put(k, h.optString(k)) } }
                add(FlixoraDownload(o.optString("id"), o.optString("title"), o.optString("subtitle"),
                    o.optString("poster"), o.optString("url"), headers, o.optString("path"),
                    o.optLong("downloaded"), o.optLong("total"), o.optLong("speed"), o.optString("status", "Queued")))
            }
        }
    }

    fun get(context: Context, id: String) = all(context).firstOrNull { it.id == id }

    @Synchronized fun put(context: Context, record: FlixoraDownload) {
        val records = all(context).filterNot { it.id == record.id } + record
        val array = JSONArray()
        records.forEach { r ->
            val h = JSONObject(); r.headers.forEach { (k,v) -> h.put(k,v) }
            array.put(JSONObject().put("id",r.id).put("title",r.title).put("subtitle",r.subtitle)
                .put("poster",r.poster).put("url",r.sourceUrl).put("headers",h).put("path",r.filePath)
                .put("downloaded",r.downloaded).put("total",r.total).put("speed",r.speed).put("status",r.status))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_RECORDS,array.toString()).apply()
    }

    fun setPaused(context: Context, id: String, paused: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("paused_$id", paused).apply()
    }
    fun isPaused(context: Context, id: String) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("paused_$id", false)

    fun enqueue(context: Context, title: String, subtitle: String, poster: String, url: String, headers: Map<String,String>): String {
        val id = UUID.randomUUID().toString()
        val safe = title.replace(Regex("[^A-Za-z0-9._-]"), "_").take(70)
        val file = File(File(context.getExternalFilesDir(null), "downloads"), "${safe}_${id.take(8)}.mp4")
        file.parentFile?.mkdirs()
        put(context, FlixoraDownload(id,title,subtitle,poster,url,headers,file.absolutePath,0,0,0,"Queued"))
        enqueueWork(context,id)
        return id
    }

    fun enqueueWork(context: Context, id: String) {
        val request = OneTimeWorkRequestBuilder<FlixoraDownloadWorker>()
            .setInputData(Data.Builder().putString("download_id",id).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork("flixora_download_$id", ExistingWorkPolicy.REPLACE, request)
    }

    fun pause(context: Context, id: String) {
        setPaused(context,id,true)
        WorkManager.getInstance(context).cancelUniqueWork("flixora_download_$id")
        get(context,id)?.let { put(context,it.copy(status="Paused",speed=0)) }
    }

    fun resume(context: Context, id: String) {
        setPaused(context,id,false)
        get(context,id)?.let { put(context,it.copy(status="Queued",speed=0)) }
        enqueueWork(context,id)
    }
}

internal class FlixoraDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString("download_id") ?: return@withContext Result.failure()
        val record = FlixoraDownloadStore.get(applicationContext,id) ?: return@withContext Result.failure()
        if (FlixoraDownloadStore.isPaused(applicationContext,id)) return@withContext Result.success()
        val file = File(record.filePath)
        file.parentFile?.mkdirs()
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(record.sourceUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20000; readTimeout = 30000; instanceFollowRedirects = true
                record.headers.forEach { (k,v) -> setRequestProperty(k,v) }
                if (file.exists() && file.length() > 0) setRequestProperty("Range","bytes=${file.length()}-")
                connect()
            }
            val code = connection.responseCode
            if (code !in 200..299 && code != 206) throw IllegalStateException("HTTP $code")
            val append = code == 206 && file.exists() && file.length() > 0
            if (!append && file.exists()) file.delete()
            val base = if (append) file.length() else 0L
            val responseLength = connection.getHeaderFieldLong("Content-Length",-1L)
            val total = if (responseLength > 0) base + responseLength else connection.getHeaderField("Content-Range")?.substringAfter("/")?.toLongOrNull() ?: -1L
            FlixoraDownloadStore.put(applicationContext,record.copy(status="Downloading",downloaded=base,total=total))
            var lastBytes = base
            var lastTime = System.currentTimeMillis()
            connection.inputStream.use { input ->
                java.io.FileOutputStream(file, append).buffered().use { output ->
                    if (append) {
                        // Existing bytes are retained; this stream writes only the remaining range.
                    }
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        if (isStopped || FlixoraDownloadStore.isPaused(applicationContext,id)) {
                            FlixoraDownloadStore.get(applicationContext,id)?.let { FlixoraDownloadStore.put(applicationContext,it.copy(status="Paused",speed=0)) }
                            return@withContext Result.success()
                        }
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer,0,count)
                        val now = System.currentTimeMillis()
                        val bytes = file.length()
                        val speed = if (now > lastTime) ((bytes-lastBytes)*1000L/(now-lastTime)).coerceAtLeast(0) else 0
                        FlixoraDownloadStore.get(applicationContext,id)?.let { FlixoraDownloadStore.put(applicationContext,it.copy(downloaded=bytes,total=total,speed=speed,status="Downloading")) }
                        setProgress(Data.Builder().putLong("downloaded",bytes).putLong("total",total).putLong("speed",speed).build())
                        if (now-lastTime >= 900) { lastBytes=bytes; lastTime=now }
                    }
                }
            }
            val finalSize = file.length()
            FlixoraDownloadStore.get(applicationContext,id)?.let {
                FlixoraDownloadStore.put(applicationContext,it.copy(downloaded=finalSize,total=if(total>0) total else finalSize,speed=0,status="Completed"))
            }
            Result.success()
        } catch (e: Exception) {
            FlixoraDownloadStore.get(applicationContext,id)?.let { FlixoraDownloadStore.put(applicationContext,it.copy(downloaded=file.length(),speed=0,status=if(FlixoraDownloadStore.isPaused(applicationContext,id)) "Paused" else "Failed")) }
            if (FlixoraDownloadStore.isPaused(applicationContext,id)) Result.success() else Result.retry()
        } finally { connection?.disconnect() }
    }
}
