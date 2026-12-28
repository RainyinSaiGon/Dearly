package com.dearly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

@Composable
internal fun AssistantPanel(
    modifier: Modifier,
    busy: Boolean,
    transcript: String?,
    response: String?,
    error: String?,
    onAudioReady: (File) -> Unit,
    onVoiceCaptureStarted: () -> Unit,
    example: String,
    verifying: Boolean = false,
    detail: String? = null,
    shortcut: (() -> Unit)? = null,
    signedIn: Boolean = false
) {
    var state by remember { mutableStateOf(VoiceCaptureState.IDLE) }
    LaunchedEffect(busy, response, error, transcript) {
        if (!busy && (state == VoiceCaptureState.SPEECH_PROCESSING || state == VoiceCaptureState.PROCESSING)) {
            state = VoiceCaptureState.IDLE
        }
    }
    val title = when {
        busy -> "Đang xử lý…"
        state == VoiceCaptureState.LISTENING -> "Dearly đang nghe…"
        state == VoiceCaptureState.SPEECH_DETECTED -> "Đã nghe thấy bác"
        verifying -> "Xác nhận đã uống"
        else -> "Bác cần giúp gì?"
    }
    Column(modifier.background(Color.White).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.fillMaxWidth().background(Sky).padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                color = Ink, fontSize = 31.sp, lineHeight = 39.sp, letterSpacing = (-1).sp,
                textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
            Text(when {
                verifying -> response ?: "Bác kiểm tra tên thuốc và giờ uống trước khi xác nhận."
                response != null -> "Trợ lý tiếng Việt"
                else -> "Bác thử hỏi “$example”"
            }, Modifier.padding(top = 7.dp), color = Muted, fontSize = 17.sp, lineHeight = 25.sp,
                textAlign = TextAlign.Center)
        }
        Riverside()
        VoiceCaptureButton(
            prominent = true,
            modifier = Modifier.padding(top = 16.dp, start = 22.dp, end = 22.dp),
            onAudioReady = onAudioReady,
            enabled = !busy,
            idleLabel = if (busy) "Vui lòng chờ…" else "Nhấn để nói",
            onStateChanged = {
                state = it
                if (it == VoiceCaptureState.LISTENING && !verifying) onVoiceCaptureStarted()
            }
        )
        Text(if (verifying) "Nếu đúng, bác hãy nói “Đúng rồi”."
            else "Bản ghi tự gửi khi bác ngừng nói.",
            Modifier.padding(horizontal = 22.dp, vertical = 6.dp), color = Muted,
            textAlign = TextAlign.Center, fontSize = 16.sp, lineHeight = 23.sp)
        if (verifying && !busy && state == VoiceCaptureState.IDLE) {
            TextButton(onClick = onVoiceCaptureStarted, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Hủy xác nhận", color = Blue, fontSize = 18.sp)
            }
        }
        if (error != null) {
            Text(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = AlertInk, fontSize = 18.sp)
        }
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state == VoiceCaptureState.IDLE && !busy && !verifying && response == null &&
                error == null && transcript == null && shortcut != null) {
                Surface(onClick = shortcut, modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    color = Wash, shape = RoundedCornerShape(22.dp)) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(if (signedIn) Icons.Outlined.CalendarToday else Icons.Outlined.Lock,
                            null, Modifier.size(28.dp), tint = Blue)
                        Column(Modifier.weight(1f)) {
                            Text(if (signedIn) "Lịch thuốc hôm nay" else "Lịch thuốc cá nhân",
                                color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text(if (signedIn) "Xem giờ uống và xác nhận" else "Đăng nhập để xem lịch",
                                color = Muted, fontSize = 15.sp, lineHeight = 22.sp)
                        }
                        Icon(Icons.Outlined.ChevronRight, null, tint = Blue)
                    }
                }
            }
            transcript?.let {
                Text("“$it”", Modifier.align(Alignment.End).background(Wash, RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp), color = Ink, fontSize = 17.sp, lineHeight = 25.sp)
            }
            if (!verifying && response != null) {
                Text("Dearly", color = Blue, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(response, color = Ink, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 28.sp)
            }
            detail?.let { Text(it, color = Muted, fontSize = 16.sp) }
        }
    }
}
