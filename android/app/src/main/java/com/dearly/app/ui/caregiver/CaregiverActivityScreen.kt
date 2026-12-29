package com.dearly.app.ui.caregiver

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dearly.app.domain.model.MedicationLog
import com.dearly.app.ui.components.*
import com.dearly.app.ui.doseTime

@Composable
fun CaregiverActivityScreen(
    medicationLogs: List<MedicationLog> = emptyList(),
    contactsCount: Int = 0,
    hasLinkedElder: Boolean = true,
    busy: Boolean = false,
    error: String? = null,
    onMarkTaken: (MedicationLog) -> Unit = {},
    onOpenCalls: () -> Unit = {},
    onOpenMedications: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    var confirming by remember { mutableStateOf<MedicationLog?>(null) }
    Column(Modifier.fillMaxSize().background(Color.White)) {
        CaregiverHeader(color = if (hasLinkedElder) Color.White else Sky)
        if (hasLinkedElder) {
            DailySchedule(medicationLogs, busy, error, Modifier.weight(1f),
                contactsCount = contactsCount, onConfirm = { confirming = it }, onManage = onOpenMedications)
        } else {
            LinkElderPrompt(
                modifier = Modifier.weight(1f),
                onOpenSettings = onOpenSettings
            )
        }
        CaregiverBottomNavigation(
            selectedTab = CaregiverTab.ACTIVITY,
            onTabSelected = {
                if (it == CaregiverTab.CALLS) onOpenCalls()
                if (it == CaregiverTab.MEDICATIONS) onOpenMedications()
                if (it == CaregiverTab.SETTINGS) onOpenSettings()
            }
        )
    }
    confirming?.let { log ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            containerColor = Color.White,
            title = { Text("Người thân đã uống thuốc?", color = Ink) },
            text = {
                Text("${log.medicationName} · ${doseTime(log.scheduledTime)}\n\n" +
                    "Chỉ xác nhận khi chắc chắn người thân đã uống liều này. Dearly sẽ ghi lại là bạn đã xác nhận.",
                    color = Ink, fontSize = 18.sp, lineHeight = 26.sp)
            },
            confirmButton = {
                Button(
                    onClick = { onMarkTaken(log); confirming = null },
                    colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White)
                ) { Text("Đã uống") }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text("Quay lại", color = Blue) } }
        )
    }
}

@Composable
private fun LinkElderPrompt(modifier: Modifier, onOpenSettings: () -> Unit) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.fillMaxWidth().background(Sky).padding(top = 36.dp)) {
            Text("Kết nối người thân", Modifier.fillMaxWidth(), color = Ink, fontWeight = FontWeight.Bold,
                fontSize = 28.sp, lineHeight = 36.sp, textAlign = TextAlign.Center)
            Riverside()
        }
        Text("Nhập mã kết nối của người thân trong Cài đặt để cùng theo dõi lịch thuốc mỗi ngày.",
            Modifier.padding(26.dp), color = Muted, textAlign = TextAlign.Center,
            fontSize = 18.sp, lineHeight = 27.sp)
        Button(onClick = onOpenSettings, modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White)) {
            Text("Mở Cài đặt", Modifier.padding(vertical = 8.dp))
        }
    }
}
