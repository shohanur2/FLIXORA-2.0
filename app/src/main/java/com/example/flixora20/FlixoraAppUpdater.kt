package com.example.flixora20

import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

private const val FLIXORA_UPDATE_METADATA_URL = "https://flixora.eu.org/app-update.json"
private const val FLIXORA_UPDATE_PREFS = "flixora_app_update"
private const val FLIXORA_UPDATE_FILE = "flixora-update.apk"

private data class FlixoraUpdateInfo(
    val available: Boolean,
    val versionName: String,
    val versionCode: Long,
    val apkUrl: String,
    val releaseNotes: String
)

@Composable
internal fun FlixoraAppUpdateDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updateFile = remember {
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), FLIXORA_UPDATE_FILE)
    }
    var checking by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf<FlixoraUpdateInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var installedVersion by remember { mutableStateOf(0L) }
    var isDownloading by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var downloadedBytes by remember { mutableStateOf(0L) }
    var totalBytes by remember { mutableStateOf(0L) }
    var downloadedReady by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    val pauseRequested = remember { AtomicBoolean(false) }
    val cancelRequested = remember { AtomicBoolean(false) }

    fun inspectDownloadedApk(targetVersion: Long): Boolean {
        if (!updateFile.isFile || updateFile.length() <= 0L) return false
        val archive = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(updateFile.absolutePath, 0)
        }.getOrNull() ?: return false
        val archiveVersion = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else @Suppress("DEPRECATION") archive.versionCode.toLong()
        return archive.packageName == context.packageName && archiveVersion == targetVersion
    }

    fun checkForUpdate() {
        checking = true
        error = null
        info = null
        statusMessage = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val connection = (URL(FLIXORA_UPDATE_METADATA_URL).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 12000
                        readTimeout = 12000
                        setRequestProperty("Cache-Control", "no-cache")
                    }
                    try {
                        if (connection.responseCode !in 200..299) error("Website returned HTTP ${connection.responseCode}")
                        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                        FlixoraUpdateInfo(
                            available = json.optBoolean("available", false),
                            versionName = json.optString("versionName", ""),
                            versionCode = json.optLong("versionCode", 0L),
                            apkUrl = json.optString("apkUrl", ""),
                            releaseNotes = json.optString("releaseNotes", "")
                        )
                    } finally {
                        connection.disconnect()
                    }
                }
                val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                installedVersion = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else @Suppress("DEPRECATION") packageInfo.versionCode.toLong()
                info = result
                if (result.versionCode > installedVersion && result.available && result.apkUrl.startsWith("https://")) {
                    downloadedReady = inspectDownloadedApk(result.versionCode)
                    downloadedBytes = if (updateFile.exists()) updateFile.length() else 0L
                    isPaused = downloadedBytes > 0L && !downloadedReady
                } else if (result.versionCode <= installedVersion) {
                    statusMessage = "You're up to date. FLIXORA ${packageInfo.versionName ?: ""} is the latest version."
                } else {
                    statusMessage = "No new APK has been published yet."
                }
            } catch (failure: Exception) {
                error = failure.message ?: "Could not connect to the FLIXORA website."
            } finally {
                checking = false
            }
        }
    }

    fun startDownload() {
        val current = info ?: return
        if (!current.apkUrl.startsWith("https://")) {
            error = "The update download link is not available."
            return
        }
        pauseRequested.set(false)
        cancelRequested.set(false)
        isPaused = false
        isDownloading = true
        error = null
        statusMessage = "Preparing download…"
        downloadJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    updateFile.parentFile?.mkdirs()
                    val existingLength = if (updateFile.exists()) updateFile.length() else 0L
                    val connection = (URL(current.apkUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 15000
                        readTimeout = 30000
                        if (existingLength > 0L) setRequestProperty("Range", "bytes=$existingLength-")
                    }
                    try {
                        val response = connection.responseCode
                        if (response !in 200..299) error("Download failed (HTTP $response)")
                        val append = existingLength > 0L && response == HttpURLConnection.HTTP_PARTIAL
                        val startAt = if (append) existingLength else 0L
                        val contentLength = connection.getHeaderFieldLong("Content-Length", -1L)
                        val expectedTotal = if (contentLength > 0L) startAt + contentLength else 0L
                        var count = startAt
                        connection.inputStream.use { input ->
                            updateFile.outputStream().buffered().use { output ->
                                if (append) {
                                    // Re-open in append mode below; this branch is replaced before writing.
                                }
                            }
                        }
                        connection.inputStream.use { input ->
                            updateFile.outputStream().let { raw ->
                                raw.close()
                            }
                            updateFile.outputStream().buffered().use { output ->
                                // The stream is re-opened in append mode when the server honours Range.
                                if (append) {
                                    output.close()
                                    updateFile.outputStream().close()
                                }
                            }
                        }
                        // Stream the response in chunks so pause and cancel take effect promptly.
                        connection.inputStream.use { input ->
                            java.io.FileOutputStream(updateFile, append).buffered().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    if (cancelRequested.get() || pauseRequested.get()) break
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    count += read
                                    withContext(Dispatchers.Main) {
                                        downloadedBytes = count
                                        totalBytes = expectedTotal
                                    }
                                }
                                output.flush()
                            }
                        }
                        if (cancelRequested.get()) {
                            updateFile.delete()
                            DownloadResult.Cancelled
                        } else if (pauseRequested.get()) {
                            DownloadResult.Paused
                        } else {
                            DownloadResult.Completed
                        }
                    } finally {
                        connection.disconnect()
                    }
                }
                when (result) {
                    DownloadResult.Paused -> {
                        isPaused = true
                        statusMessage = "Download paused. Resume whenever you're ready."
                    }
                    DownloadResult.Cancelled -> {
                        downloadedBytes = 0L
                        totalBytes = 0L
                        statusMessage = "Download cancelled."
                    }
                    DownloadResult.Completed -> {
                        downloadedReady = inspectDownloadedApk(current.versionCode)
                        if (downloadedReady) {
                            context.getSharedPreferences(FLIXORA_UPDATE_PREFS, 0).edit()
                                .putLong("downloaded_version_code", current.versionCode).apply()
                            statusMessage = "Update downloaded. You can install it now."
                        } else {
                            updateFile.delete()
                            downloadedBytes = 0L
                            error = "Downloaded file is not a valid FLIXORA update. Please try again."
                        }
                    }
                }
            } catch (failure: Exception) {
                error = failure.message ?: "Download failed. Please try again."
                isPaused = updateFile.exists() && updateFile.length() > 0L
                downloadedBytes = if (updateFile.exists()) updateFile.length() else 0L
            } finally {
                isDownloading = false
            }
        }
    }

    fun installUpdate() {
        if (!inspectDownloadedApk(info?.versionCode ?: return)) {
            downloadedReady = false
            error = "The downloaded APK is incomplete. Download it again."
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(settingsIntent) }
            statusMessage = "Allow FLIXORA to install apps, then return here and tap Install."
            return
        }
        runCatching {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.updateprovider",
                updateFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        }.onFailure {
            error = it.message ?: "Could not open the Android installer."
        }
    }

    LaunchedEffect(Unit) { checkForUpdate() }

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        title = { Text("Check Updates") },
        text = {
            Column {
                when {
                    checking -> Text("Checking the FLIXORA website…")
                    error != null -> Text(error!!)
                    info == null -> Text("Update information is unavailable.")
                    info!!.versionCode <= installedVersion -> Text(statusMessage ?: "You're up to date.")
                    downloadedReady -> {
                        Text("FLIXORA ${info!!.versionName} is downloaded and ready to install.")
                        if (info!!.releaseNotes.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(info!!.releaseNotes)
                        }
                        statusMessage?.let { Spacer(Modifier.height(8.dp)); Text(it) }
                    }
                    else -> {
                        Text(if (info!!.available) "A new version, FLIXORA ${info!!.versionName}, is available." else "No new APK has been published yet.")
                        if (info!!.releaseNotes.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(info!!.releaseNotes)
                        }
                        if (isDownloading || downloadedBytes > 0L) {
                            Spacer(Modifier.height(12.dp))
                            LinearProgressIndicator(
                                progress = { if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            Text("${formatUpdateBytes(downloadedBytes)} / ${if (totalBytes > 0L) formatUpdateBytes(totalBytes) else "—"}")
                        }
                        statusMessage?.let { Spacer(Modifier.height(8.dp)); Text(it) }
                    }
                }
            }
        },
        confirmButton = {
            when {
                checking -> TextButton(onClick = {}, enabled = false) { Text("Checking…") }
                downloadedReady -> TextButton(onClick = ::installUpdate) { Text("Install") }
                isDownloading -> TextButton(onClick = { pauseRequested.set(true) }) { Text("Pause") }
                isPaused && info?.available == true -> TextButton(onClick = ::startDownload) { Text("Resume") }
                info?.available == true && (info?.versionCode ?: 0L) > installedVersion && info?.apkUrl?.startsWith("https://") == true ->
                    TextButton(onClick = ::startDownload) { Text(if (downloadedBytes > 0L) "Resume Download" else "Download") }
                else -> TextButton(onClick = ::checkForUpdate) { Text("Check again") }
            }
        },
        dismissButton = {
            if (isDownloading) {
                TextButton(onClick = { cancelRequested.set(true) }) { Text("Cancel") }
            } else {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

private enum class DownloadResult { Paused, Cancelled, Completed }

private fun formatUpdateBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "%.1f MB", mb)
}
