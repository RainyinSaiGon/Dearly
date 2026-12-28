package com.dearly.app.ui.elder

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dearly.app.domain.model.DoseStatus
import com.dearly.app.domain.model.MedicationLog
import com.dearly.app.ui.components.*
import com.dearly.app.ui.doseTime
import java.io.File

@Composable
fun ElderMedicationScreen(
    logs: List<MedicationLog> = emptyList(),
    busy: Boolean = false,
    error: String? = null,
    onVerifyTaken: (MedicationLog, File, () -> Unit) -> Unit = { _, _, _ -> },
    onOpenCalls: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = logs.find { it.id == selectedId && it.status != DoseStatus.TAKEN }
    Column(Modifier.fillMaxSize().background(Paper)) {
        ElderHeader(0.dp)
        DailySchedule(logs, busy, error, Modifier.weight(1f), onConfirm = { selectedId = it.id })
        ElderFooter(ElderTab.MEDICATIONS, onOpenCalls, {}, onOpenSettings)
    }
    selected?.let { log ->
        AlertDialog(
            onDismissRequest = { if (!busy) selectedId = null },
            containerColor = Color.White,
            title = { Text("Xác nhận đã uống", color = Blue) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("${log.medicationName} · ${doseTime(log.scheduledTime)}", color = Blue,
                        fontSize = 21.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold)
                    Text("Chỉ khi đã uống liều này, bác nhấn micro và nói “Đúng rồi”. Dearly sẽ kiểm tra giọng nói trước khi lưu.",
                        color = Ink, fontSize = 18.sp, lineHeight = 26.sp)
                    if (busy || error != null) {
                        Text(error ?: "Đang xác minh…", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = if (error == null) Blue else AlertInk, fontSize = 17.sp)
                    }
                    VoiceCaptureButton(
                        onAudioReady = { audio -> onVerifyTaken(log, audio) { selectedId = null } },
                        enabled = !busy,
                        idleLabel = "Nhấn để nói"
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(enabled = !busy, onClick = { selectedId = null }) {
                    Text("Quay lại", color = Blue, fontSize = 18.sp)
                }
            }
        )
    }
}
