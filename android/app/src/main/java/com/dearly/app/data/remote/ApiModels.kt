package com.dearly.app.data.remote

import com.google.gson.annotations.SerializedName

data class SessionRequest(
    @SerializedName("firebase_id_token") val firebaseIdToken: String,
    val role: String? = null
)

data class RefreshRequest(@SerializedName("refresh_token") val refreshToken: String)
data class LogoutRequest(
    @SerializedName("refresh_token") val refreshToken: String,
    @SerializedName("fcm_token") val fcmToken: String?
)

data class SessionDto(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("refresh_token") val refreshToken: String,
    @SerializedName("expires_in") val expiresIn: Long,
    val user: UserDto
)

data class UserDto(
    val id: String,
    @SerializedName("phone_number") val phoneNumber: String?,
    val email: String?,
    val name: String,
    val role: String,
    @SerializedName("avatar_url") val avatarUrl: String?
)

data class ElderLinkRequest(@SerializedName("link_code") val linkCode: String)

data class ElderLinkCodeDto(
    val code: String,
    @SerializedName("expires_at") val expiresAt: String
)

data class ContactDto(
    val id: String,
    @SerializedName("elder_id") val elderId: String,
    val nickname: String,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("phone_number") val phoneNumber: String,
    val relationship: String,
    @SerializedName("call_method") val callMethod: String
)

data class ContactRequest(
    @SerializedName("elder_id") val elderId: String?,
    val nickname: String,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("phone_number") val phoneNumber: String,
    val relationship: String,
    @SerializedName("call_method") val callMethod: String
)

data class MedicationDto(
    val id: String,
    @SerializedName("elder_id") val elderId: String,
    val name: String,
    val dosage: String,
    @SerializedName("frequency_per_day") val frequencyPerDay: Int,
    @SerializedName("time_slots") val timeSlots: List<String>,
    val notes: String?,
    @SerializedName("today_logs") val todayLogs: List<DoseLogDto>
)

data class DoseLogDto(
    val id: String,
    @SerializedName("medication_id") val medicationId: String,
    @SerializedName("medication_name") val medicationName: String,
    @SerializedName("scheduled_time") val scheduledTime: String,
    val status: String,
    @SerializedName("taken_at") val takenAt: String?
)

data class MedicationRequest(
    @SerializedName("elder_id") val elderId: String?,
    val name: String,
    val dosage: String,
    @SerializedName("frequency_per_day") val frequencyPerDay: Int,
    @SerializedName("time_slots") val timeSlots: List<String>,
    val notes: String? = null
)

data class DoseRequest(
    @SerializedName("elder_id") val elderId: String?,
    @SerializedName("scheduled_time") val scheduledTime: String,
    val pin: String? = null
)

data class PinStatusDto(@SerializedName("is_set") val isSet: Boolean)

data class PinRequest(
    val pin: String,
    @SerializedName("current_pin") val currentPin: String?
)

data class FcmTokenRequest(
    @SerializedName("fcm_token") val fcmToken: String,
    /** Asks for reminders as data, which this app shows with buttons. */
    @SerializedName("builds_reminders") val buildsReminders: Boolean = true
)

data class VoiceEnrollmentDto(
    @SerializedName("phrase_index") val phraseIndex: Int,
    @SerializedName("enrolled_count") val enrolledCount: Int,
    @SerializedName("total_required") val totalRequired: Int
)

data class VoiceVerificationDto(
    val passed: Boolean,
    val score: Double,
    @SerializedName("verification_grant") val verificationGrant: String?,
    @SerializedName("expires_in") val expiresIn: Long?
)

data class VoicePersonalizationDto(
    @SerializedName("reminder_style") val reminderStyle: String,
    @SerializedName("speech_rate") val speechRate: Float,
    @SerializedName("preferred_contact_name") val preferredContactName: String?,
    @SerializedName("include_daily_schedule") val includeDailySchedule: Boolean
)

data class VoiceQueryDto(
    val transcript: String,
    val intent: String,
    val entities: Map<String, Any?>,
    @SerializedName("response_text") val responseText: String,
    val personalization: VoicePersonalizationDto? = null,
    @SerializedName("sv_required") val svRequired: Boolean,
    @SerializedName("sv_passed") val svPassed: Boolean?,
    @SerializedName("identified_user_id") val identifiedUserId: String?,
    @SerializedName("recognized_user_name") val recognizedUserName: String?
)
