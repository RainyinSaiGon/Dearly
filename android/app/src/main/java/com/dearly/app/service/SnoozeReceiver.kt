package com.dearly.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.dearly.app.data.repository.MedicationRepository
import com.dearly.app.domain.DoseKey
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** Handles "Nhắc lại" on a reminder, also while the phone is locked. */
@AndroidEntryPoint
class SnoozeReceiver : BroadcastReceiver() {
    @Inject lateinit var medicationRepository: MedicationRepository

    override fun onReceive(context: Context, intent: Intent) {
        val dose = DearlyNotifications.doseIn(intent) ?: return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                snoozeReminder(context, medicationRepository, dose, DearlyNotifications.doseTextIn(intent))
            } finally {
                result.finish()
            }
        }
    }
}

// Android stops a receiver after ten seconds.
private const val SNOOZE_TIMEOUT_MILLIS = 8_000L

internal suspend fun snoozeReminder(
    context: Context,
    medicationRepository: MedicationRepository,
    dose: DoseKey,
    doseText: String?
) {
    val snoozed = try {
        withTimeout(SNOOZE_TIMEOUT_MILLIS) { medicationRepository.snooze(dose) }
    } catch (error: Exception) {
        Log.w("SnoozeReceiver", "The reminder was not snoozed", error)
        DearlyNotifications.showSnoozeFailed(context, dose, doseText)
        return
    }
    if (snoozed) DearlyNotifications.showSnoozed(context, dose, doseText)
    else DearlyNotifications.cancel(context, dose)
}
