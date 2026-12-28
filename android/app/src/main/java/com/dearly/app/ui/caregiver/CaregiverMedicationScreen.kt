package com.dearly.app.ui.caregiver

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dearly.app.domain.model.Medication
import com.dearly.app.domain.model.NewMedication
import com.dearly.app.ui.components.*
import com.dearly.app.ui.slotError

@Composable
fun CaregiverMedicationScreen(
    medications: List<Medication> = emptyList(),
    busy: Boolean = false,
    error: String? = null,
    onAdd: (NewMedication) -> Unit = {},
    onUpdate: (String, NewMedication) -> Unit = { _, _ -> },
    onDelete: (String) -> Unit = {},
    onOpenActivity: () -> Unit = {},
    onOpenCalls: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Medication?>(null) }
    var deleting by remember { mutableStateOf<Medication?>(null) }
    Column(Modifier.fillMaxSize().background(Paper)) {
        CaregiverHeader(color = Paper)
        Column(Modifier.weight(1f).padding(horizontal = 18.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Tủ thuốc", Modifier.weight(1f), color = Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Button(
                    modifier = Modifier.heightIn(min = 50.dp),
                    onClick = { adding = true },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White)
                ) {
                    Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                    Text("Thêm thuốc", modifier = Modifier.padding(start = 5.dp))
                }
            }
            Text("${medications.size} loại thuốc  ·  Giờ Việt Nam", Modifier.padding(vertical = 6.dp),
                color = Muted, fontSize = 16.sp)
            error?.let { Text(it, color = Color(0xFFC62828), fontSize = 16.sp) }
            if (medications.isEmpty() && error == null) {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Outlined.Medication, null, tint = Color(0xFF637CD9), modifier = Modifier.size(44.dp))
                    Text(if (busy) "Đang tải lịch…" else "Chưa có lịch thuốc", color = Muted, modifier = Modifier.padding(top = 10.dp))
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 14.dp)
                ) {
                    items(medications, key = Medication::id) { medication ->
                        MedicationRow(medication, !busy, { editing = medication }, { deleting = medication })
                    }
                }
            }
        }
        CaregiverBottomNavigation(
            selectedTab = CaregiverTab.MEDICATIONS,
            onTabSelected = {
                if (it == CaregiverTab.ACTIVITY) onOpenActivity()
                if (it == CaregiverTab.CALLS) onOpenCalls()
                if (it == CaregiverTab.SETTINGS) onOpenSettings()
            }
        )
    }
    if (adding) {
        MedicationEditorDialog(null, { adding = false }) { onAdd(it); adding = false }
    }
    editing?.let { medication ->
        MedicationEditorDialog(medication, { editing = null }) {
            onUpdate(medication.id, it)
            editing = null
        }
    }
    deleting?.let { medication ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Xóa thuốc?") },
            text = { Text("Lịch ${medication.name} và các liều chưa uống sẽ bị xóa.") },
            confirmButton = {
                Button(
                    onClick = { onDelete(medication.id); deleting = null },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828), contentColor = Color.White)
                ) { Text("Xóa") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Hủy") } }
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MedicationRow(medication: Medication, enabled: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    Surface(color = Color.White, shape = RoundedCornerShape(20.dp), shadowElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(end = 10.dp).size(44.dp).background(Sky, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Medication, null, tint = AlertInk)
                }
                Column(Modifier.weight(1f)) {
                    Text(medication.name, color = Ink, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text(medication.dosage, color = Muted, fontSize = 16.sp)
                }
                IconButton(enabled = enabled, onClick = onEdit) { Icon(Icons.Outlined.Edit, "Sửa ${medication.name}", tint = Blue) }
                IconButton(enabled = enabled, onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, "Xóa ${medication.name}", tint = Color(0xFFC62828))
                }
            }
            FlowRow(modifier = Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                medication.timeSlots.forEach { time ->
                    Surface(color = Wash, shape = RoundedCornerShape(12.dp)) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Schedule, null, Modifier.size(17.dp), tint = Blue)
                            Text(time, Modifier.padding(start = 5.dp), fontSize = 16.sp, color = Blue,
                                fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MedicationEditorDialog(
    initial: Medication?,
    onDismiss: () -> Unit,
    onSave: (NewMedication) -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var dosage by remember(initial) { mutableStateOf(initial?.dosage.orEmpty()) }
    var notes by remember(initial) { mutableStateOf(initial?.notes.orEmpty()) }
    var slots by remember(initial) { mutableStateOf(initial?.timeSlots?.takeIf { it.isNotEmpty() } ?: listOf("")) }
    val errors = slots.map { slotError(it, slots) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Thêm thuốc" else "Sửa lịch thuốc") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Tên thuốc") }, singleLine = true)
                OutlinedTextField(dosage, { dosage = it }, label = { Text("Liều lượng") }, singleLine = true)
                Text("Giờ Việt Nam · Mỗi giờ chỉ nhập một lần.")
                slots.forEachIndexed { index, value ->
                    OutlinedTextField(
                        value,
                        { updated -> slots = slots.toMutableList().also { it[index] = updated } },
                        label = { Text("Giờ ${index + 1} (HH:mm)") },
                        singleLine = true,
                        isError = errors[index] != null && value.isNotBlank(),
                        supportingText = { Text(errors[index].orEmpty()) },
                        trailingIcon = {
                            if (slots.size > 1) {
                                IconButton(onClick = {
                                    slots = slots.toMutableList().also { it.removeAt(index) }
                                }) {
                                    Icon(Icons.Outlined.DeleteOutline, "Xóa giờ ${index + 1}")
                                }
                            }
                        }
                    )
                }
                TextButton(enabled = slots.size < 12, onClick = { slots = slots + "" }) {
                    Icon(Icons.Outlined.Add, null)
                    Text("Thêm giờ")
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Ghi chú") })
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(NewMedication(name.trim(), dosage, slots.sorted(), notes.ifBlank { null })) },
                enabled = name.isNotBlank() && slots.size in 1..12 && errors.all { it == null },
                colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White)
            ) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}
