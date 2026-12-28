package com.dearly.app.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dearly.app.MainActivity
import com.dearly.app.R

/** Channel IDs are also used by the backend, in internal/notification/service.go. */
object DearlyNotifications {
    const val REMINDERS = "medication_reminders"
    const val FAMILY = "family_updates"

    fun channelFor(action: String?): String = if (action == "ELDER_STATUS") FAMILY else REMINDERS

    fun createChannels(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(REMINDERS, "Nhắc uống thuốc", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(FAMILY, "Tin từ người thân", NotificationManager.IMPORTANCE_HIGH)
            )
        )
    }

    fun permissionGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** False when the user has turned off the whole app or just this channel. */
    fun enabled(context: Context, channel: String): Boolean {
        val manager = NotificationManagerCompat.from(context)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun openSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }

    /** Android shows pushes itself only while the app is in the background. */
    fun show(context: Context, title: String?, body: String?, data: Map<String, String>) {
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, channelFor(data["action"]))
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.notification))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        // Different doses stay side by side; a repeated push replaces the first one.
        val id = listOf(data["medication_id"], data["scheduled_time"], body).hashCode()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (error: SecurityException) {
            Log.w("DearlyNotifications", "Notifications are not allowed", error)
        }
    }
}
