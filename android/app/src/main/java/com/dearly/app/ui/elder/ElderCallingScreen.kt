package com.dearly.app.ui.elder

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.dearly.app.data.remote.VoicePersonalizationDto
import com.dearly.app.ui.components.*
import java.io.File

@Composable
fun ElderCallingScreen(
    busy: Boolean = false,
    transcript: String? = null,
    response: String? = null,
    personalization: VoicePersonalizationDto? = null,
    error: String? = null,
    requiresVerification: Boolean = false,
    onVoiceAudio: (File) -> Unit = {},
    onVerificationAudio: (File) -> Unit = {},
    onVoiceCaptureStarted: () -> Unit = {},
    onOpenMedications: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    Column(Modifier.fillMaxSize().background(Paper)) {
        com.dearly.app.ui.caregiver.CaregiverHeader(color = Sky)
        AssistantPanel(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            busy = busy,
            transcript = transcript,
            response = response,
            error = error,
            onAudioReady = if (requiresVerification) onVerificationAudio else onVoiceAudio,
            onVoiceCaptureStarted = onVoiceCaptureStarted,
            shortcut = onOpenMedications,
            signedIn = true,
            example = "Hôm nay tôi uống thuốc gì?",
            verifying = requiresVerification,
            detail = personalization?.let {
                val style = if (it.reminderStyle == "DIRECT") "rõ ràng" else "nhẹ nhàng"
                val contact = it.preferredContactName?.let { name -> " · Liên hệ ưu tiên: $name" }.orEmpty()
                "Cách nhắc: $style$contact"
            }
        )
        ElderFooter(ElderTab.CALLS, {}, onOpenMedications, onOpenSettings)
    }
}
