package com.example.flixora20

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

internal object FlixoraNotifications {
    private const val CHANNEL_DOWNLOADS = "flixora_downloads"
    private const val CHANNEL_UPDATES = "flixora_updates"
    private const val CHANNEL_GENERAL = "flixora_general"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DOWNLOADS, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Download progress and download status"
                setShowBadge(false)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_UPDATES, "New content", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "New movies and episodes available on FLIXORA"
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_GENERAL, "FLIXORA updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Important app announcements and updates"
            }
        )
    }

    private fun notificationId(id: String): Int = (id.hashCode() and 0x3fffffff).coerceAtLeast(1)
    private fun eventNotificationId(id: String): Int = notificationId(id) or 0x40000000

    private fun appNotificationsEnabled(context: Context): Boolean =
        context.getSharedPreferences("flixora_me_preferences", Context.MODE_PRIVATE)
            .getBoolean("notifications", false)

    fun cancelAppNotifications(context: Context) {
        NotificationManagerCompat.from(context).cancelAll()
    }

    internal fun downloadsPendingIntent(context: Context, downloadId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra("flixora_open_downloads", true)
            putExtra("flixora_download_id", downloadId)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(
            context, notificationId(downloadId), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showRemoteMessage(context: Context, title: String, body: String, messageId: String, isUpdate: Boolean) {
        if (!appNotificationsEnabled(context)) return
        createChannels(context)
        val channel = if (isUpdate) CHANNEL_UPDATES else CHANNEL_GENERAL
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, notificationId(messageId), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title.ifBlank { "FLIXORA" })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        val notifications = NotificationManagerCompat.from(context)
        if (notifications.areNotificationsEnabled()) {
            notifications.notify(notificationId(messageId), notification)
        }
    }

    fun showDownloadProgress(context: Context, download: FlixoraDownload) {
        if (!appNotificationsEnabled(context)) return
        createChannels(context)
        val text = buildString {
            append("${download.percent}%")
            append(" • ")
            append(formatBytes(download.downloaded))
            if (download.total > 0L) append(" / ${formatBytes(download.total)}")
            append(" • ")
            append(String.format(java.util.Locale.US, "%.2f MB/s", download.speed / 1024.0 / 1024.0))
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading: ${download.title}")
            .setContentText(text)
            .setSubText("FLIXORA • ${download.quality.ifBlank { "Video" }}")
            .setContentIntent(downloadsPendingIntent(context, download.id))
            .setProgress(100, download.percent, download.total <= 0L)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
        val notifications = NotificationManagerCompat.from(context)
        if (notifications.areNotificationsEnabled()) notifications.notify(notificationId(download.id), notification)
    }

    fun showDownloadStatus(context: Context, download: FlixoraDownload, message: String, completed: Boolean = false) {
        if (!appNotificationsEnabled(context)) return
        createChannels(context)
        NotificationManagerCompat.from(context).cancel(notificationId(download.id))
        val notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(if (completed) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_sys_download)
            .setContentTitle(download.title)
            .setContentText(message)
            .setSubText("FLIXORA Downloads")
            .setContentIntent(downloadsPendingIntent(context, download.id))
            .setAutoCancel(true)
            .setOngoing(false)
            .setOnlyAlertOnce(true)
            .build()
        val notifications = NotificationManagerCompat.from(context)
        if (notifications.areNotificationsEnabled()) notifications.notify(eventNotificationId(download.id), notification)
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val mb = bytes / 1024.0 / 1024.0
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}
