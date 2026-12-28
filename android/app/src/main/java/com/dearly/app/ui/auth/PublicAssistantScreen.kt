package com.dearly.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dearly.app.ui.components.*
import java.io.File

@Composable
fun PublicAssistantScreen(
    busy: Boolean,
    transcript: String?,
    response: String?,
    error: String?,
    onAudioReady: (File) -> Unit,
    onVoiceCaptureStarted: () -> Unit,
    onSignIn: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Sky),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Wordmark()
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onSignIn) {
                Text("Đăng nhập", color = Blue, fontWeight = FontWeight.SemiBold)
            }
        }
        AssistantPanel(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            busy = busy,
            transcript = transcript,
            response = response,
            error = error,
            onAudioReady = onAudioReady,
            onVoiceCaptureStarted = onVoiceCaptureStarted,
            shortcut = onSignIn,
            example = "Bây giờ là mấy giờ?"
        )
    }
}
