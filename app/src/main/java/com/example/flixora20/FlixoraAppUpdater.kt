// FLIXORA 2.0 website-driven in-app update prompt and APK installer.
package com.example.flixora20

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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

private const val FLIXORA_UPDATE_METADATA_URL = "https://flixora-web-site.vercel.app/app-update.json"
private const val FLIXORA_UPDATE_PREFS = "flixora_app_update"
private const val FLIXORA_UPDATE_FILE = "flixora-update.apk"

internal object FlixoraUpdateSession {
    // Process-local: automatic update checks run silently once per app launch.
    @Volatile var dismissedThisLaunch: Boolean = false
    @Volatile var autoCheckStartedThisLaunch: Boolean = false
}

private data class FlixoraUpdateInfo(
    val available: Boolean,
    val versionName: String,
    val versionCode: Long,
    val apkUrl: String,
    val releaseNotes: String
)

@Composable
internal fun FlixoraAppUpdateDialog(
    onDismiss: () -> Unit,
    autoCheck: Boolean = false
) {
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

    fun checkForUpdate(showNoUpdateResult: Boolean = true) {
        checking = true
        showDialog = showNoUpdateResult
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
                        setRequestProperty("Cache-Control", "no-cache, no-store")
                    }
                    try {
                        if (connection.responseCode !in 200..299) {
                            throw java.io.IOException("Could not check for updates right now.")
                        }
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
                @Suppress("DEPRECATION")
                val legacyInstalledVersion = packageInfo.versionCode.toLong()
                installedVersion = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else legacyInstalledVersion
                info = result
                if (result.versionCode > installedVersion && result.available && result.apkUrl.startsWith("https://")) {
                    downloadedReady = inspectDownloadedApk(result.versionCode)
                    downloadedBytes = if (updateFile.exists()) updateFile.length() else 0L
                    isPaused = downloadedBytes > 0L && !downloadedReady
                    showDialog = true
                } else {
                    // Keep the manual Check Updates result visible even when this build is current.
                    statusMessage = "You're using the latest available version of FLIXORA."
                    showDialog = showNoUpdateResult
                }
            } catch (failure: Exception) {
                // Manual checks should show a useful failure state with a retry action.
                error = failure.message ?: "Could not connect to the FLIXORA website."
                showDialog = showNoUpdateResult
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

    LaunchedEffect(Unit) {
        if (!autoCheck || !FlixoraUpdateSession.autoCheckStartedThisLaunch) {
            if (autoCheck) FlixoraUpdateSession.autoCheckStartedThisLaunch = true
            checkForUpdate(showNoUpdateResult = !autoCheck)
        }
    }

    if (showDialog) AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        title = {
            val updateAvailable = info?.let {
                it.available && it.versionCode > installedVersion && it.apkUrl.startsWith("https://")
            } == true
            Column {
                Text(
                    "FLIXORA",
                    color = Color(0xFFD6AD45),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold
                )
                Text(
                    if (updateAvailable) "A NEW VERSION IS READY" else "APP UPDATE",
                    color = Color.White,
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF171717), RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0xFF8F7134), RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when {
                    checking -> Text("Checking for the latest FLIXORA version…", color = Color.White)
                    error != null -> Text(error!!, color = Color(0xFFFFB4AB))
                    info == null -> Text("Update information is unavailable.", color = Color.White)
                    info!!.versionCode <= installedVersion -> Text(
                        statusMessage ?: "You're using the latest version.",
                        color = Color.White
                    )
                    downloadedReady -> {
                        Text("FLIXORA ${info!!.versionName}", color = Color(0xFFD6AD45),
                            style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Text("Your update is downloaded and ready.", color = Color.White)
                        if (info!!.releaseNotes.isNotBlank()) FlixoraReleaseNotes(info!!.releaseNotes)
                        statusMessage?.let { Text(it, color = Color(0xFFBDBDBD)) }
                    }
                    else -> {
                        Text("FLIXORA ${info!!.versionName}", color = Color(0xFFD6AD45),
                            style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Text(
                            if (info!!.available) "A newer version is available. Update now to enjoy the latest FLIXORA experience."
                            else "No new version has been published yet.",
                            color = Color.White
                        )
                        if (info!!.releaseNotes.isNotBlank()) FlixoraReleaseNotes(info!!.releaseNotes)
                        if (isDownloading || downloadedBytes > 0L) {
                            Spacer(Modifier.height(2.dp))
                            val progress = if (totalBytes > 0L) {
                                (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
                            } else 0f
                            if (totalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color(0xFFD6AD45),
                                    trackColor = Color(0xFF39332A)
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color(0xFFD6AD45),
                                    trackColor = Color(0xFF39332A)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    if (totalBytes > 0L) "${(progress * 100).toInt()}%"
                                    else "Downloading",
                                    color = Color(0xFFD6AD45),
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                )
                                Text(
                                    "${formatUpdateBytes(downloadedBytes)} / ${if (totalBytes > 0L) formatUpdateBytes(totalBytes) else "—"}",
                                    color = Color(0xFFBDBDBD)
                                )
                            }
                            Text(
                                "Speed  ${formatUpdateSpeed(downloadSpeed)}",
                                color = Color.White
                            )
                        }
                        statusMessage?.let { Text(it, color = Color(0xFFBDBDBD)) }
                    }
                }
            }
        },
        dismissButton = {
            when {
                checking -> TextButton(onClick = {}, enabled = false) {
                    Text("Checking…", color = Color(0xFFD6AD45))
                }
                downloadedReady -> Button(
                    onClick = ::installUpdate,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFD6AD45),
                        contentColor = Color(0xFF101010)
                    )
                ) { Text("INSTALL UPDATE", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                isDownloading -> Button(
                    onClick = { pauseRequested.set(true) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFD6AD45),
                        contentColor = Color(0xFF101010)
                    )
                ) { Text("PAUSE", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                isPaused && info?.available == true -> Button(
                    onClick = ::startDownload,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFD6AD45),
                        contentColor = Color(0xFF101010)
                    )
                ) { Text("RESUME DOWNLOAD", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                info?.available == true &&
                    (info?.versionCode ?: 0L) > installedVersion &&
                    info?.apkUrl?.startsWith("https://") == true -> Button(
                    onClick = ::startDownload,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFD6AD45),
                        contentColor = Color(0xFF101010)
                    )
                ) { Text(if (downloadedBytes > 0L) "RESUME DOWNLOAD" else "DOWNLOAD UPDATE",
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                error != null || info == null -> TextButton(
                    onClick = ::checkForUpdate,
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD6AD45))
                ) { Text("CHECK AGAIN") }
                else -> Unit
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (!isDownloading) onDismiss() },
                enabled = !isDownloading,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
            ) { Text("NOT NOW") }
        },
        containerColor = Color(0xFF101010),
        titleContentColor = Color(0xFFD6AD45),
        textContentColor = Color.White
    )
}

@Composable
private fun FlixoraReleaseNotes(notes: String) {
    val points = notes.lines()
        .map { it.trim().removePrefix("•").removePrefix("-").trim() }
        .filter { it.isNotBlank() }
    Column {
        Text("What's New", color = Color(0xFFD6AD45))
        Spacer(Modifier.height(6.dp))
        points.forEach { point ->
            Text("•  $point", color = Color.White)
            Spacer(Modifier.height(4.dp))
        }
    }
}

private enum class DownloadResult { Paused, Cancelled, Completed }

private fun formatUpdateBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "%.1f MB", mb)
}

private fun formatUpdateSpeed(bytesPerSecond: Long): String {
    val mbPerSecond = bytesPerSecond / (1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "%.2f MB/s", mbPerSecond)
}
