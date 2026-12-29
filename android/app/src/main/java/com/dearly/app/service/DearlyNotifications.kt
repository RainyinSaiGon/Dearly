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
import com.dearly.app.domain.DoseKey
import com.dearly.app.domain.key
import com.dearly.app.domain.model.DoseStatus
import com.dearly.app.domain.model.MedicationLog

/** Channel IDs are also used by the backend, in internal/notification/service.go. */
object DearlyNotifications {
    const val REMINDERS = "medication_reminders"
    const val FAMILY = "family_updates"

    // The names in the data of a push, which are also the names of the extras.
    private const val MEDICATION_ID = "medication_id"
    private const val SCHEDULED_TIME = "scheduled_time"
    private const val DOSE_TEXT = "dose_text"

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

    /**
     * Shows a push. Android shows some pushes itself while the app is in the background,
     * and then without the reminder's buttons.
     */
    fun show(context: Context, title: String?, body: String?, data: Map<String, String>) {
        val dose = DoseKey.of(data[MEDICATION_ID], data[SCHEDULED_TIME])
        if (dose != null) {
            showReminder(context, dose, title, body)
        } else {
            val builder = builder(context, channelFor(data["action"]), title, body)
                .setContentIntent(openApp(context, null))
            post(context, listOf(data["elder_id"], body).hashCode(), builder)
        }
    }

    private fun showReminder(context: Context, dose: DoseKey, title: String?, body: String?) =
        post(context, dose.notificationId, reminder(context, dose, title, body, body))

    /** [doseText] names the medicine and time, and stays when [body] changes. */
    private fun reminder(context: Context, dose: DoseKey, title: String?, body: String?, doseText: String?) =
        builder(context, REMINDERS, title, body)
            .setContentIntent(openApp(context, dose))
            .addAction(R.drawable.ic_notification, "Đã uống", openApp(context, dose))
            .addAction(R.drawable.ic_notification, "Nhắc lại", snooze(context, dose, doseText))

    fun showSnoozed(context: Context, dose: DoseKey, doseText: String?) = post(
        context,
        dose.notificationId,
        builder(context, REMINDERS, "Dearly sẽ nhắc lại sau 10 phút", doseText)
            .setContentIntent(openApp(context, dose))
            .setSilent(true)
            .setTimeoutAfter(60_000)
    )

    fun showSnoozeFailed(context: Context, dose: DoseKey, doseText: String?) = post(
        context,
        dose.notificationId,
        reminder(
            context, dose, "Chưa hẹn nhắc lại được",
            listOfNotNull(doseText, "Bác kiểm tra mạng rồi nhấn “Nhắc lại” lần nữa nhé.").joinToString("\n"),
            doseText
        ).setSilent(true)
    )

    fun cancel(context: Context, dose: DoseKey) =
        NotificationManagerCompat.from(context).cancel(dose.notificationId)

    /** A dose can be confirmed in the app or by a caregiver while its reminder still shows. */
    fun clearTaken(context: Context, logs: List<MedicationLog>) =
        logs.filter { it.status == DoseStatus.TAKEN }.mapNotNull { it.key }.forEach { cancel(context, it) }

    private fun builder(context: Context, channel: String, title: String?, body: String?) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.notification))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)

    /** Opens the app, at the confirmation of [dose] if there is one. */
    private fun openApp(context: Context, dose: DoseKey?): PendingIntent = PendingIntent.getActivity(
        context,
        dose?.notificationId ?: 0,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putDose(dose),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun snooze(context: Context, dose: DoseKey, doseText: String?): PendingIntent = PendingIntent.getBroadcast(
        context,
        dose.notificationId,
        Intent(context, SnoozeReceiver::class.java)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putDose(dose)
            .putExtra(DOSE_TEXT, doseText),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun Intent.putDose(dose: DoseKey?) = apply {
        if (dose != null) {
            putExtra(MEDICATION_ID, dose.medicationId)
            putExtra(SCHEDULED_TIME, dose.scheduledTime.toString())
        }
    }

    /** Also reads the intent that Android makes for a reminder it showed itself. */
    fun doseIn(intent: Intent?): DoseKey? =
        DoseKey.of(intent?.getStringExtra(MEDICATION_ID), intent?.getStringExtra(SCHEDULED_TIME))

    fun doseTextIn(intent: Intent): String? = intent.getStringExtra(DOSE_TEXT)

    private fun post(context: Context, id: Int, builder: NotificationCompat.Builder) {
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (error: SecurityException) {
            Log.w("DearlyNotifications", "Notifications are not allowed", error)
        }
    }
}
