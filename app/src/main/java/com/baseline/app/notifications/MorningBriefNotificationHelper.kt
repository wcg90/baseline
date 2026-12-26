package com.baseline.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.baseline.app.MainActivity
import com.baseline.app.R

object MorningBriefNotificationHelper {
    const val CHANNEL_ID = "morning_brief"
    const val CHANNEL_WEEKLY_RECAP = "weekly_recap"
    const val CHANNEL_HEALTH_ALERTS = "health_alerts"

    private const val NOTIFICATION_ID_BRIEF = 2001
    private const val NOTIFICATION_ID_RECAP = 2002
    private const val NOTIFICATION_ID_ALERT = 2003

    fun hasPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureChannel(context: Context) {
        ensureChannels(context)
    }

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CHANNEL_ID,
                    "Morning Brief",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Daily recovery, strain target, and sleep summary after overnight sleep lands."
                },
                NotificationChannel(
                    CHANNEL_WEEKLY_RECAP,
                    "Weekly Recap",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Sunday recap summarizing your weekly recovery, sleep balance, and weight trend."
                },
                NotificationChannel(
                    CHANNEL_HEALTH_ALERTS,
                    "Health Alerts",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Alerts when a vital deviates >2σ from baseline or BP enters Stage 2 / Crisis."
                },
            ),
        )
    }

    fun showBrief(context: Context, title: String, body: String): Boolean {
        return showNotification(
            context = context,
            channelId = CHANNEL_ID,
            notificationId = NOTIFICATION_ID_BRIEF,
            title = title,
            body = body,
            priority = NotificationCompat.PRIORITY_DEFAULT,
        )
    }

    fun showWeeklyRecap(context: Context, title: String, body: String): Boolean {
        return showNotification(
            context = context,
            channelId = CHANNEL_WEEKLY_RECAP,
            notificationId = NOTIFICATION_ID_RECAP,
            title = title,
            body = body,
            priority = NotificationCompat.PRIORITY_DEFAULT,
        )
    }

    fun showHealthAlert(context: Context, title: String, body: String): Boolean {
        return showNotification(
            context = context,
            channelId = CHANNEL_HEALTH_ALERTS,
            notificationId = NOTIFICATION_ID_ALERT,
            title = title,
            body = body,
            priority = NotificationCompat.PRIORITY_HIGH,
        )
    }

    private fun showNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String,
        priority: Int,
    ): Boolean {
        if (!hasPermission(context)) return false
        ensureChannels(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(priority)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Throwable) {
            false
        }
    }
}
