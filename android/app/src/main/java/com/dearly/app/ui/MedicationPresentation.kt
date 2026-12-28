package com.dearly.app.ui

import com.dearly.app.domain.model.DoseStatus
import com.dearly.app.domain.model.MedicationLog
import java.text.Normalizer
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// The API returns UTC instants. Match the default APP_TIMEZONE used to create schedules.
private val scheduleClock = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Asia/Ho_Chi_Minh"))
private val clockInput = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")

internal fun doseTime(value: String): String = runCatching {
    scheduleClock.format(OffsetDateTime.parse(value))
}.getOrElse { if (clockInput.matches(value)) value else "Chưa rõ giờ" }

internal fun slotError(value: String, slots: List<String>): String? = when {
    !clockInput.matches(value) -> "Nhập giờ từ 00:00 đến 23:59."
    slots.count { it == value } > 1 -> "Giờ này đã có trong lịch."
    else -> null
}

internal fun DoseStatus.label(): String = when (this) {
    DoseStatus.PENDING -> "Chưa xác nhận"
    DoseStatus.SNOOZED -> "Đã hoãn"
    DoseStatus.MISSED -> "Đã lỡ giờ"
    DoseStatus.TAKEN -> "Đã uống"
}

// Only accept a complete affirmative utterance. Speaker verification is still required.
internal fun isMedicationConfirmation(transcript: String): Boolean {
    val phrase = Normalizer.normalize(transcript.lowercase(), Normalizer.Form.NFC)
        .trim { it.isWhitespace() || it in ".,!…" }
        .replace(Regex("\\s+"), " ")
    return phrase in setOf("đúng rồi", "xác nhận", "đồng ý", "dung roi", "xac nhan", "dong y")
}

internal fun unconfirmedDoses(logs: List<MedicationLog>, requestedName: String): List<MedicationLog> {
    val requested = requestedName.lowercase().filter(Char::isLetterOrDigit)
    if (requested.isBlank()) return emptyList()
    return logs.filter { log ->
        val name = log.medicationName.lowercase().filter(Char::isLetterOrDigit)
        log.status != DoseStatus.TAKEN && name.isNotBlank() &&
            (name.contains(requested) || requested.contains(name))
    }
}
