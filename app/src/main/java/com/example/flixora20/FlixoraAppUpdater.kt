// FLIXORA 2.0 website-driven in-app update prompt and APK installer.
package com.example.flixora20

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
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

private val FLIXORA_UPDATE_METADATA_URLS = listOf(
    "https://flixora.eu.org/app-update.json",
    "https://flixora-web-site.vercel.app/app-update.json"
)
private const val FLIXORA_UPDATE_PREFS = "flixora_app_update"
private const val FLIXORA_UPDATE_FILE = "flixora-update.apk"
// Temporary UI-only preview for the private testing build. Set to false before public release.
private const val FLIXORA_UPDATE_POPUP_TEST_MODE = true

internal object FlixoraUpdateSession {
    // Process-local: Not Now suppresses the prompt until FLIXORA is fully closed and opened again.
    @Volatile var dismissedThisLaunch: Boolean = false
}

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
    var showDialog by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<FlixoraUpdateInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var installedVersion by remember { mutableStateOf(0L) }
    var isDownloading by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var downloadedBytes by remember { mutableStateOf(0L) }
    var totalBytes by remember { mutableStateOf(0L) }
    var downloadSpeed by remember { mutableStateOf(0L) }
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
        @Suppress("DEPRECATION")
        val legacyArchiveVersion = archive.versionCode.toLong()
        val archiveVersion = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else legacyArchiveVersion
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
                    var lastFailure: Exception? = null
                    for (endpoint in FLIXORA_UPDATE_METADATA_URLS) {
                        try {
                            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                                requestMethod = "GET"
                                connectTimeout = 12000
                                readTimeout = 12000
                                setRequestProperty("Cache-Control", "no-cache")
                            }
                            try {
                                if (connection.responseCode !in 200..299) {
                                    throw java.io.IOException("Website returned HTTP ${connection.responseCode}")
                                }
                                val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                                return@withContext FlixoraUpdateInfo(
                                    available = json.optBoolean("available", false),
                                    versionName = json.optString("versionName", ""),
                                    versionCode = json.optLong("versionCode", 0L),
                                    apkUrl = json.optString("apkUrl", ""),
                                    releaseNotes = json.optString("releaseNotes", "")
                                )
                            } finally {
                                connection.disconnect()
                            }
                        } catch (failure: Exception) {
                            lastFailure = failure
                        }
                    }
                    throw lastFailure ?: java.io.IOException("Could not reach the FLIXORA website.")
                }
                val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                @Suppress("DEPRECATION")
                val legacyInstalledVersion = packageInfo.versionCode.toLong()
                installedVersion = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else legacyInstalledVersion
                info = result
                if (FLIXORA_UPDATE_POPUP_TEST_MODE || (result.versionCode > installedVersion && result.available && result.apkUrl.startsWith("https://"))) {
                    downloadedReady = inspectDownloadedApk(result.versionCode)
                    downloadedBytes = if (updateFile.exists()) updateFile.length() else 0L
                    isPaused = downloadedBytes > 0L && !downloadedReady
                    showDialog = true
                } else {
                    // No update: keep the Home page clean and do not show an empty update dialog.
                    onDismiss()
                }
            } catch (failure: Exception) {
                // If metadata cannot be reached, do not interrupt the user with an error popup.
                if (FLIXORA_UPDATE_POPUP_TEST_MODE) {
                    info = FlixoraUpdateInfo(
                        available = false,
                        versionName = "2.0.1",
                        versionCode = installedVersion + 1L,
                        apkUrl = "",
                        releaseNotes = "This is a private testing preview. No update will be downloaded or installed."
                    )
                    showDialog = true
                } else {
                    error = failure.message ?: "Could not connect to the FLIXORA website."
                    onDismiss()
                }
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
                        if (response !in 200..299) throw java.io.IOException("Download failed (HTTP $response)")
                        val append = existingLength > 0L && response == HttpURLConnection.HTTP_PARTIAL
                        val startAt = if (append) existingLength else 0L
                        val contentLength = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                        val expectedTotal = if (contentLength > 0L) startAt + contentLength else 0L
                        var count = startAt
                        var lastSpeedAt = SystemClock.elapsedRealtime()
                        var lastSpeedCount = count
                        connection.inputStream.use { input ->
                            java.io.FileOutputStream(updateFile, append).buffered().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    if (cancelRequested.get() || pauseRequested.get()) break
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    count += read
                                    val now = SystemClock.elapsedRealtime()
                                    if (now - lastSpeedAt >= 700L) {
                                        val currentSpeed = ((count - lastSpeedCount) * 1000L) / (now - lastSpeedAt)
                                        withContext(Dispatchers.Main) {
                                            downloadedBytes = count
                                            totalBytes = expectedTotal
                                            downloadSpeed = currentSpeed
                                        }
                                        lastSpeedAt = now
                                        lastSpeedCount = count
                                    }
                                }
                                output.flush()
                            }
                        }
                        withContext(Dispatchers.Main) { downloadedBytes = count; totalBytes = expectedTotal; downloadSpeed = 0L }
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

    if (showDialog) AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        title = { Text("A New Update Is Available", color = Color(0xFFD6AD45)) },
        text = {
            Column {
                when {
                    FLIXORA_UPDATE_POPUP_TEST_MODE -> {
                        Text("This is a preview of the FLIXORA update popup.")
                        Spacer(Modifier.height(8.dp))
                        Text("Testing only — no APK will be downloaded or installed.")
                        if (info?.releaseNotes?.isNotBlank() == true) {
                            Spacer(Modifier.height(8.dp))
                            Text(info!!.releaseNotes)
                        }
                    }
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
                            Text("${formatUpdateBytes(downloadedBytes)} / ${if (totalBytes > 0L) formatUpdateBytes(totalBytes) else "—"}  •  ${formatUpdateBytes(downloadSpeed)}/s")
                        }
                        statusMessage?.let { Spacer(Modifier.height(8.dp)); Text(it) }
                    }
                }
            }
        },
        confirmButton = {
            when {
                FLIXORA_UPDATE_POPUP_TEST_MODE -> TextButton(onClick = {}, enabled = false) { Text("Testing Only") }
                checking -> TextButton(onClick = {}, enabled = false) { Text("Checking…") }
                downloadedReady -> TextButton(
                    onClick = ::installUpdate,
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD6AD45))
                ) { Text("Install Update") }
                isDownloading -> TextButton(
                    onClick = { pauseRequested.set(true) },
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD6AD45))
                ) { Text("Pause") }
                isPaused && info?.available == true -> TextButton(
                    onClick = ::startDownload,
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD6AD45))
                ) { Text("Resume") }
                info?.available == true && (info?.versionCode ?: 0L) > installedVersion && info?.apkUrl?.startsWith("https://") == true ->
                    TextButton(
                        onClick = ::startDownload,
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD6AD45))
                    ) { Text(if (downloadedBytes > 0L) "Resume Download" else "Update Now") }
                else -> TextButton(onClick = ::checkForUpdate) { Text("Check again") }
            }
        },
        containerColor = Color(0xFF111111),
        titleContentColor = Color(0xFFD6AD45),
        textContentColor = Color.White,
        dismissButton = {
            androidx.compose.foundation.layout.Row {
                if (isDownloading) {
                    TextButton(onClick = { cancelRequested.set(true) }) { Text("Cancel") }
                } else {
                    if (downloadedBytes > 0L && !downloadedReady) {
                        TextButton(onClick = {
                            updateFile.delete()
                            downloadedBytes = 0L
                            totalBytes = 0L
                            downloadSpeed = 0L
                            isPaused = false
                            statusMessage = "Partial download cancelled."
                        }) { Text("Cancel Download") }
                    }
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD6AD45))
                    ) { Text("Not Now") }
                }
            }
        }
    )
}

private enum class DownloadResult { Paused, Cancelled, Completed }

private fun formatUpdateBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "%.1f MB", mb)
}
