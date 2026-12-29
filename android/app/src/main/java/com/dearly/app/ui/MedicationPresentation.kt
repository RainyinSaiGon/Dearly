package com.dearly.app.ui

import com.dearly.app.domain.ScheduleZone
import com.dearly.app.domain.model.DoseStatus
import com.dearly.app.domain.model.MedicationLog
import java.text.Normalizer
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

// The API returns UTC instants.
private val scheduleClock = DateTimeFormatter.ofPattern("HH:mm").withZone(ScheduleZone)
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

/** A caregiver confirms only doses that are due, so that a slip cannot silence a later reminder. */
internal fun MedicationLog.isDue(now: Instant): Boolean = runCatching {
    !OffsetDateTime.parse(scheduledTime).toInstant().isAfter(now)
}.getOrDefault(false)

// What an elder can do when voice does not work.
private fun otherWay(pinSet: Boolean) =
    if (pinSet) "bác mở Lịch thuốc và dùng mã PIN nhé."
    else "bác nhờ người thân xác nhận giúp trên điện thoại của họ nhé."

internal fun voiceNotVerified(pinSet: Boolean) =
    "Dearly chưa xác minh được giọng nói. Bác hãy nói ‘Đúng rồi’ thêm một lần. Nếu vẫn chưa được, ${otherWay(pinSet)}"

/** What to tell the elder when voice verification is refused, or null for other errors. */
internal fun verificationProblem(status: Int, pinSet: Boolean): String? = when (status) {
    409 -> "Bản ghi này đã được dùng để xác minh. Bác hãy nói lại ‘Đúng rồi’ nhé."
    422 -> "Dearly chưa nghe rõ. Bác hãy nói ‘Đúng rồi’ gần micro hơn nhé."
    429 -> "Dearly tạm dừng xác minh để bảo vệ tài khoản. Bác hãy thử lại sau 15 phút, hoặc ${otherWay(pinSet)}"
    else -> null
}

internal const val PIN_LENGTH = 4

/** What to tell the elder when the PIN is refused, or null for other errors. */
internal fun pinProblem(status: Int): String? = when (status) {
    403 -> "Mã PIN chưa đúng. Bác hãy nhập lại nhé."
    409 -> "Liều này đã được xác nhận rồi."
    412 -> "Bác chưa có mã PIN. Bác hãy đặt mã trong Cài đặt nhé."
    429 -> "Bác đã nhập sai nhiều lần nên mã PIN tạm khóa. Bác hãy thử lại sau 15 phút, hoặc ${otherWay(false)}"
    else -> null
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
