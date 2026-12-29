package com.dearly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dearly.app.domain.model.DoseStatus
import com.dearly.app.domain.model.MedicationLog
import com.dearly.app.ui.doseTime
import com.dearly.app.ui.isDue
import com.dearly.app.ui.label
import java.time.Instant

@Composable
internal fun DailySchedule(
    logs: List<MedicationLog>,
    busy: Boolean,
    error: String?,
    modifier: Modifier,
    contactsCount: Int? = null,
    onConfirm: ((MedicationLog) -> Unit)? = null,
    onManage: (() -> Unit)? = null
) {
    val completed = logs.count { it.status == DoseStatus.TAKEN }
    val missed = logs.count { it.status == DoseStatus.MISSED }
    val family = onManage != null
    var onlyMissed by remember(missed) { mutableStateOf(false) }
    val visible = if (onlyMissed) logs.filter { it.status == DoseStatus.MISSED } else logs
    LazyColumn(modifier.fillMaxWidth().background(Color.White), contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(if (family) "Chăm sóc hôm nay" else "Thuốc hôm nay",
                    Modifier.semantics { heading() }, color = Ink, fontWeight = FontWeight.Bold,
                    fontSize = 29.sp, letterSpacing = (-0.8).sp, lineHeight = 38.sp)
                Text("Giờ Việt Nam" + (contactsCount?.let { "   ·   $it liên hệ" } ?: ""),
                    Modifier.padding(top = 4.dp), color = Muted, fontSize = 16.sp)
                if (logs.isNotEmpty()) {
                    Surface(Modifier.fillMaxWidth().padding(top = 18.dp), color = if (family) Ink else Wash,
                        shape = RoundedCornerShape(24.dp)) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(progress = { completed.toFloat() / logs.size },
                                    modifier = Modifier.fillMaxSize(), strokeWidth = 8.dp,
                                    strokeCap = StrokeCap.Round, color = if (family) Coral else Blue,
                                    trackColor = if (family) Color(0xFF3E5077) else Color.White)
                                Text("$completed/${logs.size}", fontSize = 19.sp, fontWeight = FontWeight.Bold,
                                    color = if (family) Color.White else Ink)
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Đã uống $completed liều", fontWeight = FontWeight.Bold,
                                    color = if (family) Color.White else Ink, fontSize = 21.sp, lineHeight = 28.sp)
                                if (missed > 0) {
                                    TextButton(onClick = { onlyMissed = !onlyMissed },
                                        contentPadding = PaddingValues(0.dp)) {
                                        Text(if (onlyMissed) "Xem tất cả" else "$missed liều lỡ giờ",
                                            color = if (family) Color(0xFFFFBEA9) else AlertInk,
                                            fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                        Icon(Icons.Outlined.ChevronRight, null, tint = if (family) Sky else AlertInk)
                                    }
                                } else {
                                    Text(if (completed == logs.size) "Đã hoàn thành" else "Còn ${logs.size - completed} liều",
                                        color = if (family) Wash else Muted, fontSize = 16.sp)
                                }
                            }
                        }
                    }
                }
                if (onManage != null) {
                    Button(onClick = onManage, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Wash, contentColor = Blue),
                        shape = RoundedCornerShape(17.dp)) {
                        Icon(Icons.Outlined.CalendarToday, null, Modifier.size(20.dp))
                        Text("Quản lý lịch thuốc", Modifier.padding(start = 10.dp), fontSize = 17.sp)
                    }
                }
                if (busy || error != null || logs.isEmpty()) {
                    Text(error ?: if (busy) "Đang cập nhật lịch…" else "Hôm nay chưa có lịch thuốc.",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(vertical = 16.dp),
                        color = if (error != null) AlertInk else Ink, fontSize = 18.sp)
                }
                if (logs.isNotEmpty()) {
                    Text(if (onlyMissed) "Liều đã lỡ giờ" else "Lịch trong ngày",
                        Modifier.padding(top = 22.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite },
                        color = Ink, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }
            }
        }
        items(visible, key = MedicationLog::id) { log ->
            DoseEntry(log, busy, family, onConfirm.takeIf { !family || log.isDue(Instant.now()) })
        }
    }
}

@Composable
private fun DoseEntry(log: MedicationLog, busy: Boolean, family: Boolean, onConfirm: ((MedicationLog) -> Unit)?) {
    val (tint, bg, icon) = when (log.status) {
        DoseStatus.TAKEN -> Triple(Color(0xFF137050), Color(0xFFDAF5EB), Icons.Outlined.Check)
        DoseStatus.MISSED -> Triple(AlertInk, Color(0xFFFFE7DF), Icons.Outlined.PriorityHigh)
        DoseStatus.SNOOZED -> Triple(Color(0xFF825000), Color(0xFFFFF1CB), Icons.Outlined.Snooze)
        DoseStatus.PENDING -> Triple(Blue, Wash, Icons.Outlined.Schedule)
    }
    Column(Modifier.padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 15.dp).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(doseTime(log.scheduledTime), color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                modifier = Modifier.widthIn(max = 90.dp))
            Box(Modifier.size(42.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint)
            }
            Column(Modifier.weight(1f)) {
                Text(log.medicationName, color = Ink, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
                Text(log.status.label(), color = tint, fontSize = 16.sp, lineHeight = 23.sp)
            }
        }
        if (onConfirm != null && log.status != DoseStatus.TAKEN) {
            Button(onClick = { onConfirm(log) }, enabled = !busy, shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White),
                modifier = Modifier.padding(bottom = 14.dp).fillMaxWidth().heightIn(min = 54.dp).semantics {
                    contentDescription = "Xác nhận đã uống ${log.medicationName}, ${doseTime(log.scheduledTime)}"
                }) {
                Icon(if (family) Icons.Outlined.Check else Icons.Outlined.Mic, null)
                Text("Xác nhận đã uống", Modifier.padding(start = 8.dp), fontSize = 17.sp)
            }
        }
        HorizontalDivider(color = Color(0xFFE5E9F4))
    }
}
