package com.example.flixora20

import com.example.flixora20.data.MovieBoxTuiNative
import kotlinx.coroutines.delay
import android.content.Context
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.media.MediaMetadataRetriever
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.ForegroundInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

internal data class FlixoraDownload(
    val id: String, val title: String, val subtitle: String, val poster: String,
    val sourceUrl: String, val headers: Map<String,String>, val filePath: String,
    val downloaded: Long, val total: Long, val speed: Long, val status: String,
    val quality: String = "", val durationSeconds: Long = 0L,
    val rating: String = "", val contentType: String = "", val sourceQuality: String = ""
) {
    val percent: Int get() = if (total > 0) ((downloaded * 100L) / total).toInt().coerceIn(0,100) else 0
}

internal object FlixoraDownloadStore {
    private const val PREFS = "flixora_download_store"
    private const val KEY_RECORDS = "records"
    fun all(context: Context): List<FlixoraDownload> {
        val a = runCatching { JSONArray(context.getSharedPreferences(PREFS,0).getString(KEY_RECORDS,"[]")) }.getOrDefault(JSONArray())
        return buildList {
            for(i in 0 until a.length()) {
                val o=a.optJSONObject(i)?:continue; val h=o.optJSONObject("headers")?:JSONObject()
                val headers=buildMap { val it=h.keys(); while(it.hasNext()){val k=it.next();put(k,h.optString(k))} }
                add(FlixoraDownload(o.optString("id"),o.optString("title"),o.optString("subtitle"),o.optString("poster"),
                    o.optString("url"),headers,o.optString("path"),o.optLong("downloaded"),o.optLong("total"),
                    o.optLong("speed"),o.optString("status","Queued"),o.optString("quality"),o.optLong("duration"),o.optString("rating"),o.optString("contentType"),o.optString("sourceQuality")))
            }
        }
    }
    fun get(context:Context,id:String)=all(context).firstOrNull{it.id==id}
    @Synchronized fun put(context:Context,r:FlixoraDownload) {
        val a=JSONArray()
        (all(context).filterNot{it.id==r.id}+r).forEach { d ->
            val h=JSONObject(); d.headers.forEach{(k,v)->h.put(k,v)}
            a.put(JSONObject().put("id",d.id).put("title",d.title).put("subtitle",d.subtitle).put("poster",d.poster)
                .put("url",d.sourceUrl).put("headers",h).put("path",d.filePath).put("downloaded",d.downloaded)
                .put("total",d.total).put("speed",d.speed).put("status",d.status).put("quality",d.quality).put("duration",d.durationSeconds).put("rating",d.rating).put("contentType",d.contentType).put("sourceQuality",d.sourceQuality))
        }
        context.getSharedPreferences(PREFS,0).edit().putString(KEY_RECORDS,a.toString()).apply()
    }
    fun enqueue(context:Context,title:String,subtitle:String,poster:String,url:String,headers:Map<String,String>,
                quality:String,durationSeconds:Long=0L,rating:String="",contentType:String="",
                subtitleContent:String?=null,subtitleLanguage:String="",sourceQuality:String=""):String {
        val id=UUID.randomUUID().toString()
        val ext=if(url.substringBefore("?").endsWith(".m3u8",true)) "m3u8" else "mp4"
        val dir=File(context.getExternalFilesDir(null),"downloads/$id"); dir.mkdirs()
        val file=File(dir,if(ext=="m3u8") "offline.m3u8" else "video.mp4")
        subtitleContent?.takeIf { it.isNotBlank() }?.let { content ->
            val language = subtitleLanguage.replace(Regex("[^A-Za-z0-9_-]"), "").take(12).ifBlank { "und" }
            File(dir, "subtitle_${language}.srt").writeText(content, Charsets.UTF_8)
        }
        put(context,FlixoraDownload(id,title,subtitle,poster,url,headers,file.absolutePath,0,0,0,"Queued",quality,durationSeconds,rating,contentType,sourceQuality))
        enqueueWork(context,id); return id
    }
    private fun enqueueWork(context:Context,id:String) {
        val req=OneTimeWorkRequestBuilder<FlixoraDownloadWorker>().setInputData(Data.Builder().putString("download_id",id).build()).addTag("flixora-download").build()
        // A single WorkManager chain guarantees FIFO downloads: the next item
        // cannot start until the current item has completed or been paused.
        WorkManager.getInstance(context).enqueueUniqueWork("flixora_download_queue",ExistingWorkPolicy.APPEND_OR_REPLACE,req)
    }
    fun pause(context:Context,id:String) {
        context.getSharedPreferences(PREFS,0).edit().putBoolean("paused_$id",true).apply()
        // Do not cancel the queue chain: the worker observes this flag,
        // exits cleanly, and lets the next queued download start.
        get(context,id)?.let {
            val paused = it.copy(status="Paused", speed=0)
            put(context, paused)
            FlixoraNotifications.showDownloadStatus(context, paused, "Download paused")
        }
    }
    fun resume(context:Context,id:String) {
        context.getSharedPreferences(PREFS,0).edit().putBoolean("paused_$id",false).apply()
        get(context,id)?.let {
            val resumed = it.copy(status="Queued", speed=0)
            put(context, resumed)
            FlixoraNotifications.showDownloadStatus(context, resumed, "Download resumed")
        }
        enqueueWork(context,id)
    }

    fun isAutoSaveEnabled(context: Context): Boolean =
        context.getSharedPreferences("flixora_me_preferences", Context.MODE_PRIVATE)
            .getBoolean("auto_save_downloads", false)

    fun saveCompleted(context: Context, download: FlixoraDownload): Boolean {
        if (download.status != "Completed") return false
        // Respect the user setting: disabled means keep downloads app-private only.
        if (!isAutoSaveEnabled(context)) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedKey = "public_saved_${download.id}"
        if (prefs.getBoolean(savedKey, false)) return true
        val sourceRoot = File(download.filePath).parentFile ?: return false
        if (!sourceRoot.exists()) return false

        val safeTitle = download.title.replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_', '.', '-').take(48).ifBlank { "FLIXORA_Video" }
        val isSeries = download.contentType.equals("Series", ignoreCase = true)
        // Series episodes share one stable parent folder; movies keep their existing per-download folder.
        val folderName = if (isSeries) safeTitle else "${safeTitle}_${download.id.take(8)}"
        val episodeName = download.subtitle
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_', '.', '-').take(48).ifBlank { "Episode_${download.id.take(8)}" }
        val files = sourceRoot.walkTopDown().filter { it.isFile }.toList()
        if (files.isEmpty()) return false
        val isHls = files.any { it.extension.equals("m3u8", ignoreCase = true) }
        val inserted = mutableListOf<android.net.Uri>()

        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                files.forEach { source ->
                    val relative = source.relativeTo(sourceRoot).invariantSeparatorsPath
                    val sourceRelativeParent = relative.substringBeforeLast('/', "")
                    val isPlaylist = source.extension.equals("m3u8", ignoreCase = true)
                    val isPrimaryMp4 = source.extension.equals("mp4", ignoreCase = true) &&
                        (source.name.equals("video.mp4", true) || files.count { it.extension.equals("mp4", true) } == 1)
                    val isSubtitleSidecar = source.name.startsWith("subtitle_", ignoreCase = true) &&
                        source.extension.equals("srt", ignoreCase = true)
                    val targetSubFolder = when {
                        isSeries && isHls && (isPlaylist || isSubtitleSidecar) ->
                            listOf(episodeName, sourceRelativeParent).filter { it.isNotBlank() }.joinToString("/")
                        isSeries && isHls -> listOf(episodeName, sourceRelativeParent).filter { it.isNotBlank() }.joinToString("/")
                        sourceRelativeParent.isNotBlank() -> sourceRelativeParent
                        else -> ""
                    }
                    val targetName = when {
                        isSeries && !isHls && isPrimaryMp4 -> "$episodeName.mp4"
                        isSeries && isHls && isPlaylist -> "$episodeName.m3u8"
                        else -> source.name
                    }
                    val targetPath = buildString {
                        append(android.os.Environment.DIRECTORY_DOWNLOADS)
                        append("/Flixora/").append(folderName)
                        if (targetSubFolder.isNotBlank()) append("/").append(targetSubFolder)
                        append("/")
                    }
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, targetName)
                        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, when (source.extension.lowercase()) {
                            "mp4" -> "video/mp4"
                            "m3u8" -> "application/vnd.apple.mpegurl"
                            "jpg", "jpeg" -> "image/jpeg"
                            "png" -> "image/png"
                            else -> "application/octet-stream"
                        })
                        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, targetPath)
                        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("Could not create public download file")
                    inserted += uri
                    resolver.openOutputStream(uri, "w")?.use { output ->
                        source.inputStream().use { input -> input.copyTo(output, 128 * 1024) }
                    } ?: error("Could not write public download file")
                    val updated = resolver.update(uri, android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                    }, null, null)
                    if (updated <= 0) error("Could not finalize public download file")
                }
            } else {
                val permission = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                if (androidx.core.content.ContextCompat.checkSelfPermission(context, permission) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED) return false
                val publicRoot = File(
                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                    "Flixora/$folderName"
                )
                files.forEach { source ->
                    val relative = source.relativeTo(sourceRoot).invariantSeparatorsPath
                    val sourceRelativeParent = relative.substringBeforeLast('/', "")
                    val isPlaylist = source.extension.equals("m3u8", ignoreCase = true)
                    val isPrimaryMp4 = source.extension.equals("mp4", ignoreCase = true) &&
                        (source.name.equals("video.mp4", true) || files.count { it.extension.equals("mp4", true) } == 1)
                    val targetSubFolder = when {
                        isSeries && isHls -> listOf(episodeName, sourceRelativeParent).filter { it.isNotBlank() }.joinToString("/")
                        sourceRelativeParent.isNotBlank() -> sourceRelativeParent
                        else -> ""
                    }
                    val targetName = when {
                        isSeries && !isHls && isPrimaryMp4 -> "$episodeName.mp4"
                        isSeries && isHls && isPlaylist -> "$episodeName.m3u8"
                        else -> source.name
                    }
                    val target = File(File(publicRoot, targetSubFolder), targetName)
                    target.parentFile?.mkdirs()
                    source.copyTo(target, overwrite = true)
                }
            }
            val uriJson = JSONArray().apply { inserted.forEach { put(it.toString()) } }
            prefs.edit().putBoolean(savedKey, true)
                .putString("public_path_${download.id}", "Download/Flixora/$folderName")
                .putString("public_uris_${download.id}", uriJson.toString())
                .apply()
            true
        }.getOrElse { error ->
            inserted.forEach { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
            false
        }
    }

    fun isPaused(context:Context,id:String)=context.getSharedPreferences(PREFS,0).getBoolean("paused_$id",false)
    fun isDeleted(context:Context,id:String)=context.getSharedPreferences(PREFS,0).getBoolean("deleted_$id",false)
    fun delete(context:Context,id:String) {
        context.getSharedPreferences(PREFS,0).edit().putBoolean("paused_$id",true).putBoolean("deleted_$id",true).apply()
        // Leave the serialized chain intact; a deleted queued item becomes a no-op.
        get(context,id)?.let{File(it.filePath).parentFile?.deleteRecursively()}
        val a=JSONArray(); all(context).filterNot{it.id==id}.forEach{d->
            val h=JSONObject();d.headers.forEach{(k,v)->h.put(k,v)}
            a.put(JSONObject().put("id",d.id).put("title",d.title).put("subtitle",d.subtitle).put("poster",d.poster).put("url",d.sourceUrl).put("headers",h).put("path",d.filePath).put("downloaded",d.downloaded).put("total",d.total).put("speed",d.speed).put("status",d.status).put("quality",d.quality).put("duration",d.durationSeconds).put("rating",d.rating).put("contentType",d.contentType))
        }
        context.getSharedPreferences(PREFS,0).edit().putString(KEY_RECORDS,a.toString()).remove("paused_$id").apply()
    }
}

private data class HlsVariant(val url:String,val height:Int,val bandwidth:Long)
private data class HlsSegment(val url:String,val duration:Double,val range:String?=null)

internal class FlixoraDownloadWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    private fun createDownloadForegroundInfo(download: FlixoraDownload):ForegroundInfo {
        FlixoraNotifications.createChannels(applicationContext)
        val notification=NotificationCompat.Builder(applicationContext,"flixora_downloads")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading: ${download.title}")
            .setContentText("Preparing download…")
            .setContentIntent(FlixoraNotifications.downloadsPendingIntent(applicationContext, download.id))
            .setProgress(100, download.percent, download.total <= 0L)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        val notificationId=download.id.hashCode().and(0x3fffffff).coerceAtLeast(1)
        return if(Build.VERSION.SDK_INT>=29) ForegroundInfo(notificationId,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else ForegroundInfo(notificationId,notification)
    }
    private fun connection(url:String,headers:Map<String,String>):HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout=25000;readTimeout=45000;instanceFollowRedirects=true;headers.forEach{(k,v)->setRequestProperty(k,v)} }
    private fun readText(url:String,headers:Map<String,String>):String = connection(url,headers).let { c->try{c.inputStream.bufferedReader().use{it.readText()}}finally{c.disconnect()} }
    private fun resolve(url:String,base:String)=URL(URL(base),url).toString()
    private fun update(r:FlixoraDownload,downloaded:Long,total:Long,speed:Long,status:String,duration:Long=r.durationSeconds) {
        if (FlixoraDownloadStore.isDeleted(applicationContext, r.id)) return
        val updated = r.copy(downloaded=downloaded,total=total,speed=speed,status=status,durationSeconds=duration)
        FlixoraDownloadStore.put(applicationContext, updated)
        when (status) {
            "Downloading" -> FlixoraNotifications.showDownloadProgress(applicationContext, updated)
            "Completed" -> {
                FlixoraNotifications.showDownloadStatus(applicationContext, updated, "Download completed • 100%", completed = true)
                if (FlixoraDownloadStore.saveCompleted(applicationContext, updated)) {
                    FlixoraNotifications.showDownloadStatus(applicationContext, updated, "Also saved to Download/Flixora")
                }
            }
        }
    }
    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        val id=inputData.getString("download_id")?:return@withContext Result.failure()
        var r=FlixoraDownloadStore.get(applicationContext,id)?:return@withContext Result.success()
        // A resume request may be appended while the original queued worker is
        // still waiting. Skip the duplicate if the earlier queue entry finished.
        if (r.status == "Completed") return@withContext Result.success()
        if (FlixoraDownloadStore.isPaused(applicationContext,id)) {
            FlixoraDownloadStore.put(applicationContext, r.copy(status="Paused", speed=0))
            return@withContext Result.success()
        }
        setForeground(createDownloadForegroundInfo(r))
        val root=File(r.filePath).parentFile?:return@withContext Result.failure();root.mkdirs()
        try {
            val sourceText=if(r.sourceUrl.substringBefore("?").endsWith(".m3u8",true)) readText(r.sourceUrl,r.headers) else ""
            if(sourceText.isNotEmpty()) downloadHls(r,root,sourceText) else downloadFile(r,File(r.filePath))
            Result.success()
        } catch(e:Exception) {
            val latest=FlixoraDownloadStore.get(applicationContext,id)?:r
            if(FlixoraDownloadStore.isPaused(applicationContext,id)||isStopped) {
                if (FlixoraDownloadStore.get(applicationContext,id) != null) {
                    update(latest,latest.downloaded,latest.total,0,"Paused")
                }
                Result.success()
            } else {
                val failed = latest.copy(downloaded=File(latest.filePath).length(), speed=0, status="Failed")
                FlixoraDownloadStore.put(applicationContext, failed)
                FlixoraNotifications.showDownloadStatus(
                    applicationContext, failed,
                    "Download failed: ${e.message?.take(110)?.ifBlank { "Unknown error" } ?: "Unknown error"}"
                )
                Result.retry()
            }
        }
    }
    private suspend fun downloadFile(r:FlixoraDownload,file:File) {
        file.parentFile?.mkdirs()
        val headers = JSONObject().apply { r.headers.forEach { (k,v) -> put(k,v) } }
        val started = JSONObject(MovieBoxTuiNative.startDownload(r.sourceUrl, headers.toString(), file.absolutePath))
        if (!started.optBoolean("ok")) error(started.optString("error", "Could not start download"))
        val taskId = started.optString("id")
        if (taskId.isBlank()) error("Download task did not return an id")
        try {
            while (true) {
                if (isStopped || FlixoraDownloadStore.isPaused(applicationContext,r.id) ||
                    FlixoraDownloadStore.isDeleted(applicationContext,r.id)) {
                    MovieBoxTuiNative.cancelDownload(taskId)
                    throw InterruptedException("Paused")
                }
                val state = JSONObject(MovieBoxTuiNative.downloadStatus(taskId))
                if (!state.optBoolean("ok")) error(state.optString("error", "Download status unavailable"))
                val downloaded = state.optLong("downloaded")
                val total = state.optLong("total")
                val speed = state.optLong("speed")
                val status = state.optString("status", "Downloading")
                update(r, downloaded, total, speed, if (status == "Completed") "Completed" else "Downloading")
                when (status) {
                    "Completed" -> return
                    "Paused" -> throw InterruptedException("Paused")
                    "Failed" -> error(state.optString("error", "Download failed"))
                }
                delay(650)
            }
        } finally {
            if (isStopped || FlixoraDownloadStore.isPaused(applicationContext,r.id) ||
                FlixoraDownloadStore.isDeleted(applicationContext,r.id)) {
                MovieBoxTuiNative.cancelDownload(taskId)
            }
        }
    }

    private fun downloadFileLegacy(r:FlixoraDownload,file:File) {
        file.parentFile?.mkdirs()
        val offset=if(file.exists())file.length() else 0L
        val c=connection(r.sourceUrl,r.headers)
        try {
            if(offset>0)c.setRequestProperty("Range","bytes=$offset-")
            c.connect()
            val code=c.responseCode
            if(code !in 200..299) error("Download server returned HTTP $code")
            val append=offset>0&&code==206
            if(!append&&file.exists())file.delete()
            val base=if(append)offset else 0L
            val len=c.getHeaderFieldLong("Content-Length",-1L)
            val total=if(len>0)base+len else c.getHeaderField("Content-Range")?.substringAfter("/")?.toLongOrNull()?:-1L
            var downloaded=base;var last=base;var lastAt=System.currentTimeMillis()
            c.inputStream.use{input->FileOutputStream(file,append).buffered().use{out->
                val b=ByteArray(128*1024)
                while(true){
                    if(isStopped||FlixoraDownloadStore.isPaused(applicationContext,r.id)||FlixoraDownloadStore.isDeleted(applicationContext,r.id))throw InterruptedException("Paused")
                    val n=input.read(b);if(n<0)break;out.write(b,0,n);downloaded+=n
                    val now=System.currentTimeMillis()
                    if(now-lastAt>=800){val speed=(downloaded-last)*1000L/(now-lastAt).coerceAtLeast(1L);update(r,downloaded,total,speed,"Downloading");last=downloaded;lastAt=now}
                }
            }}
            if(FlixoraDownloadStore.isDeleted(applicationContext,r.id)) throw InterruptedException("Deleted")
            update(r,file.length(),if(total>0)total else file.length(),0,"Completed")
        }finally{c.disconnect()}
    }
    private fun downloadHls(r:FlixoraDownload,root:File,initial:String) {
        var playlistUrl=r.sourceUrl
        var text=initial
        val targetHeight=when{r.quality.contains("1080")->1080;r.quality.contains("720")->720;else->480}
        if(text.contains("#EXT-X-STREAM-INF")) {
            val lines=text.lines();val variants=mutableListOf<HlsVariant>()
            for(i in lines.indices) if(lines[i].startsWith("#EXT-X-STREAM-INF")) {
                val next=lines.drop(i+1).firstOrNull{it.isNotBlank()&&!it.startsWith("#")}?:continue
                val res=Regex("RESOLUTION=\\d+x(\\d+)",RegexOption.IGNORE_CASE).find(lines[i])?.groupValues?.get(1)?.toIntOrNull()?:0
                val bw=Regex("BANDWIDTH=(\\d+)").find(lines[i])?.groupValues?.get(1)?.toLongOrNull()?:0L
                variants+=HlsVariant(resolve(next,playlistUrl),res,bw)
            }
            val target=when{r.quality.contains("1080")->1080;r.quality.contains("720")->720;else->480}
            val selected=variants.filter { it.height == target }.maxByOrNull { it.bandwidth }
                ?: error("The selected ${target}p quality is not available for this video")
            playlistUrl=selected.url;text=readText(playlistUrl,r.headers)
            if(text.contains("#EXT-X-STREAM-INF")) error("Nested HLS master playlists are not supported by this source")
        } else {
            val declaredHeight = Regex("(?i)(?:^|[^0-9])(480|720|1080)\\s*p?(?:[^0-9]|$)")
                .find(r.sourceQuality)?.groupValues?.get(1)?.toIntOrNull()
            if (declaredHeight != targetHeight) error("The source quality cannot be verified as the selected ${targetHeight}p")
        }
        if(!text.contains("#EXT-X-ENDLIST")) error("This HLS source is live or incomplete; offline download needs a VOD playlist")
        val lines=text.lines();val duration=lines.mapNotNull{Regex("#EXTINF:([0-9.]+)").find(it)?.groupValues?.get(1)?.toDoubleOrNull()}.sum().toLong()
        val segments=mutableListOf<HlsSegment>()
        for(i in lines.indices) if(lines[i].startsWith("#EXTINF:")) {
            val next=lines.drop(i+1).firstOrNull{it.isNotBlank()&&!it.startsWith("#")}?:continue
            val d=Regex("#EXTINF:([0-9.]+)").find(lines[i])?.groupValues?.get(1)?.toDoubleOrNull()?:0.0
            segments+=HlsSegment(resolve(next,playlistUrl),d)
        }
        if(segments.isEmpty()) error("HLS playlist contains no media segments")
        val keyFiles=mutableMapOf<String,String>()
        val rewritten=mutableListOf<String>();var segIndex=0;var downloaded=0L;var total=0L;var last=0L;var lastAt=System.currentTimeMillis()
        var totalKnown = true
        segments.forEach { segment ->
            var segmentSize = 0L
            val probe=connection(segment.url,r.headers)
            try {
                probe.requestMethod="HEAD";probe.connect()
                segmentSize=probe.getHeaderFieldLong("Content-Length",0L)
            } catch(_:Exception) { }
            finally { probe.disconnect() }
            if(segmentSize<=0L) {
                val rangeProbe=connection(segment.url,r.headers)
                try {
                    rangeProbe.setRequestProperty("Range","bytes=0-0");rangeProbe.connect()
                    segmentSize=rangeProbe.getHeaderField("Content-Range")?.substringAfter("/")?.toLongOrNull()
                        ?: rangeProbe.getHeaderFieldLong("Content-Length",0L)
                } catch(_:Exception) { }
                finally { rangeProbe.disconnect() }
            }
            if(segmentSize>0L) total+=segmentSize else totalKnown=false
        }
        if(!totalKnown) total=0L
        for(line in lines) {
            if(line.startsWith("#EXT-X-KEY")&&line.contains("URI=")) {
                val uri=Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)?:error("Unsupported HLS encryption key")
                val method=Regex("METHOD=([^,]+)").find(line)?.groupValues?.get(1).orEmpty()
                if(method!="AES-128") error("DRM-protected HLS cannot be saved for offline playback")
                val absolute=resolve(uri,playlistUrl)
                val local=keyFiles.getOrPut(absolute) {
                    val keyName="key_${keyFiles.size}.bin";val c=connection(absolute,r.headers)
                    try{c.inputStream.use{it.copyTo(FileOutputStream(File(root,keyName)))}}finally{c.disconnect()}
                    keyName
                }
                rewritten+=line.replace(uri,local);continue
            }
            if(line.startsWith("#EXT-X-MAP")&&line.contains("URI=")) {
                val uri=Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)?:error("Invalid HLS init map")
                val absolute=resolve(uri,playlistUrl);val name="init.bin";fetchToFile(absolute,File(root,name),r.headers)
                rewritten+=line.replace(uri,name);continue
            }
            if(line.isNotBlank()&&!line.startsWith("#")) {
                val seg=segments.getOrNull(segIndex++)?:continue
                val name="segment_${segIndex.toString().padStart(5,'0')}.bin";val file=File(root,name)
                if(!file.exists()||file.length()==0L) fetchToFile(seg.url,file,r.headers)
                downloaded+=file.length()
                 val now=System.currentTimeMillis();val speed=(downloaded-last)*1000L/(now-lastAt).coerceAtLeast(1L)
                update(r,downloaded,total,speed,"Downloading",duration);last=downloaded;lastAt=now
                rewritten+=name
            } else rewritten+=line
        }
        File(r.filePath).writeText(rewritten.joinToString("\n"))
        if(FlixoraDownloadStore.isDeleted(applicationContext,r.id)) throw InterruptedException("Deleted")
        update(r,downloaded,total,0,"Completed",duration)
    }
    private fun fetchToFile(url:String,file:File,headers:Map<String,String>) {
        if(FlixoraDownloadStore.isPaused(applicationContext,inputData.getString("download_id").orEmpty())||FlixoraDownloadStore.isDeleted(applicationContext,inputData.getString("download_id").orEmpty())||isStopped)throw InterruptedException("Paused")
        val c=connection(url,headers)
        try{if(c.responseCode !in 200..299)error("HLS segment HTTP ${c.responseCode}");c.inputStream.use{input->FileOutputStream(file).use{input.copyTo(it,128*1024)}}}finally{c.disconnect()}
    }
}


internal suspend fun inspectFlixoraDownloadSource(url:String, headers:Map<String,String>, quality:String, sourceQuality:String=""):Pair<Long,Long> = withContext(Dispatchers.IO) {
    fun open(target:String, method:String="GET")=(URL(target).openConnection() as HttpURLConnection).apply {
        requestMethod=method;connectTimeout=12000;readTimeout=18000;instanceFollowRedirects=true
        headers.forEach{(k,v)->setRequestProperty(k,v)}
    }
    fun resolve(base:String,path:String)=URL(URL(base),path).toString()
    if(!url.substringBefore("?").endsWith(".m3u8",true)) {
        val c=open(url,"HEAD")
        try {
            c.connect()
            var length=c.getHeaderFieldLong("Content-Length",0L)
            c.disconnect()
            if(length<=0L) {
                val probe=open(url,"GET")
                try { probe.setRequestProperty("Range","bytes=0-0");probe.connect();length=probe.getHeaderField("Content-Range")?.substringAfter("/")?.toLongOrNull()?:probe.getHeaderFieldLong("Content-Length",0L) }
                finally { probe.disconnect() }
            }
            val retriever = MediaMetadataRetriever()
            val durationSeconds = try {
                retriever.setDataSource(url, headers)
                (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000L
            } catch (_: Exception) { 0L } finally { runCatching { retriever.release() } }
            length.coerceAtLeast(0L) to durationSeconds
        } finally { c.disconnect() }
    } else {
        var base=url
        var c=open(base)
        var body=try { c.inputStream.bufferedReader().use{it.readText()} } finally { c.disconnect() }
        val target=when { quality.contains("1080")->1080; quality.contains("720")->720; else->480 }
        if(body.contains("#EXT-X-STREAM-INF")) {
            val lines=body.lines(); val variants=mutableListOf<Triple<String,Int,Long>>()
            for(i in lines.indices) if(lines[i].startsWith("#EXT-X-STREAM-INF")) {
                val next=lines.drop(i+1).firstOrNull{it.isNotBlank()&&!it.startsWith("#")}?:continue
                val height=Regex("RESOLUTION=\\d+x(\\d+)",RegexOption.IGNORE_CASE).find(lines[i])?.groupValues?.get(1)?.toIntOrNull()?:0
                val bandwidth=Regex("BANDWIDTH=(\\d+)").find(lines[i])?.groupValues?.get(1)?.toLongOrNull()?:0L
                variants+=Triple(resolve(base,next),height,bandwidth)
            }
            base=variants.filter { it.second == target }.maxByOrNull { it.third }?.first
                ?: error("The selected ${target}p quality is not available for this video")
            c=open(base);body=try { c.inputStream.bufferedReader().use{it.readText()} } finally { c.disconnect() }
        } else {
            val declaredHeight = Regex("(?i)(?:^|[^0-9])(480|720|1080)\\s*p?(?:[^0-9]|$)")
                .find(sourceQuality)?.groupValues?.get(1)?.toIntOrNull()
            require(declaredHeight == target) { "The source quality cannot be verified as the selected ${target}p" }
        }
        val durations=Regex("#EXTINF:([0-9.]+)").findAll(body).mapNotNull{it.groupValues[1].toDoubleOrNull()}.toList()
        val segments=body.lines().map{it.trim()}.filter{it.isNotEmpty()&&!it.startsWith("#")}.map{resolve(base,it)}
        var sampleBytes=0L
        var allSizesKnown=segments.isNotEmpty()
        segments.forEach { segment ->
            val h=open(segment,"HEAD")
            try {
                h.connect()
                var length=h.getHeaderFieldLong("Content-Length",0L)
                h.disconnect()
                if(length<=0L) {
                    val probe=open(segment,"GET")
                    try { probe.setRequestProperty("Range","bytes=0-0");probe.connect();length=probe.getHeaderField("Content-Range")?.substringAfter("/")?.toLongOrNull()?:probe.getHeaderFieldLong("Content-Length",0L) }
                    finally { probe.disconnect() }
                }
                if(length>0L) sampleBytes+=length else allSizesKnown=false
            } catch(_:Exception) { allSizesKnown=false } finally { h.disconnect() }
        }
        val exactTotal=if(allSizesKnown&&sampleBytes>0L) sampleBytes else 0L
        exactTotal to durations.sum().toLong()
    }
}
