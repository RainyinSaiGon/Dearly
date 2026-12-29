package com.dearly.app.domain

import com.dearly.app.domain.model.MedicationLog
import java.time.Instant
import java.time.OffsetDateTime

/** Identifies a dose in the same way for reminders, the schedule and the server. */
data class DoseKey(val medicationId: String, val scheduledTime: Instant) {
    /** One notification per dose, so a repeated reminder replaces the first one. */
    val notificationId: Int get() = hashCode()

    companion object {
        fun of(medicationId: String?, scheduledTime: String?): DoseKey? {
            if (medicationId.isNullOrBlank() || scheduledTime == null) return null
            val time = runCatching { OffsetDateTime.parse(scheduledTime).toInstant() }.getOrNull() ?: return null
            return DoseKey(medicationId, time)
        }
    }
}

val MedicationLog.key: DoseKey? get() = DoseKey.of(medicationId, scheduledTime)
