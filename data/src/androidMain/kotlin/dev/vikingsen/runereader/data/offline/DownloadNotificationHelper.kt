package dev.vikingsen.runereader.data.offline

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import dev.vikingsen.runereader.data.R

internal class DownloadNotificationHelper(
    private val context: Context,
) {
    fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.download_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.download_notification_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun createForegroundInfo(state: DownloadNotificationState): ForegroundInfo {
        ensureChannel()

        val title = if (state.seriesName.isNotBlank()) {
            context.getString(R.string.download_notification_title_series, state.seriesName)
        } else {
            context.getString(R.string.download_notification_title_generic)
        }

        val contentText = if (state.totalChapters > 1) {
            val currentIndex = (state.completedChapters + 1).coerceAtMost(state.totalChapters)
            context.getString(
                R.string.download_notification_text_multi,
                state.chapterTitle,
                currentIndex,
                state.totalChapters,
            )
        } else {
            context.getString(R.string.download_notification_text_single, state.chapterTitle)
        }

        val cancelIntent = Intent(context, DownloadCancelReceiver::class.java).apply {
            action = DownloadCancelReceiver.ACTION_CANCEL_ALL_DOWNLOADS
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context,
            CANCEL_REQUEST_CODE,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download_notification)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .addAction(
                0,
                context.getString(R.string.download_notification_action_cancel),
                cancelPendingIntent,
            )

        val launchIntent = context.packageManager?.getLaunchIntentForPackage(context.packageName)
        if (launchIntent != null) {
            val openPendingIntent = PendingIntent.getActivity(
                context,
                OPEN_REQUEST_CODE,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setContentIntent(openPendingIntent)
        }

        val progress = computeOverallProgress(state)
        if (progress != null) {
            builder.setProgress(100, progress, false)
        } else {
            builder.setProgress(0, 0, true)
        }

        val notification = builder.build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    internal fun computeOverallProgress(state: DownloadNotificationState): Int? {
        if (state.totalChapters <= 1) {
            return state.chapterProgressPercent.takeIf { it in 0..100 }
        }
        val chapterFraction = if (state.chapterProgressPercent in 0..100) {
            state.chapterProgressPercent / 100.0
        } else {
            0.0
        }
        val overall = ((state.completedChapters + chapterFraction) / state.totalChapters.toDouble()) * 100.0
        return overall.toInt().coerceIn(0, 100)
    }

    companion object {
        const val CHANNEL_ID = "rune_reader_downloads"
        const val NOTIFICATION_ID = 4201
        private const val CANCEL_REQUEST_CODE = 4202
        private const val OPEN_REQUEST_CODE = 4203
    }
}
