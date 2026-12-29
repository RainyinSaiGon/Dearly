package com.dearly.app.ui.caregiver

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.Support
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dearly.app.data.remote.UserDto
import com.dearly.app.service.DearlyNotifications
import com.dearly.app.ui.elder.ElderFooter
import com.dearly.app.ui.elder.ElderTab
import com.dearly.app.ui.components.PinDialog
import com.dearly.app.ui.components.PinResetDialog
import com.dearly.app.ui.components.VoiceCaptureButton
import com.dearly.app.ui.components.notificationsEnabled
import java.io.File

private val SettingsBlue = Color(0xFF294EC6)
private enum class SettingsOption { ACCOUNT, LANGUAGE, SUPPORT }

@Composable
fun CaregiverSettingsScreen(
    displayName: String = "Dearly user",
    phoneNumber: String = "",
    onOpenActivity: () -> Unit = {},
    onOpenCalls: () -> Unit = {},
    onOpenMedications: () -> Unit = {},
    onLogout: () -> Unit = {},
    elderMode: Boolean = false,
    onRoleChanged: (String) -> Unit = {},
    initialAccountRole: String = "Người chăm sóc",
    linkCode: String? = null,
    linkCodeExpiresAt: String? = null,
    linkBusy: Boolean = false,
    linkError: String? = null,
    linkMessage: String? = null,
    linkedElders: List<UserDto> = emptyList(),
    voiceEnrollmentCount: Int = 0,
    voiceMessage: String? = null,
    onGenerateLinkCode: () -> Unit = {},
    onLinkElder: (String) -> Unit = {},
    onUnlinkElder: (String) -> Unit = {},
    onEnrollVoice: (File) -> Unit = {},
    pinSet: Boolean? = null,
    onSetPin: (String?, String, () -> Unit) -> Unit = { _, _, _ -> },
    onRemoveElderPin: (String, () -> Unit) -> Unit = { _, _ -> },
    onClearError: () -> Unit = {}
) {
    var editProfile by remember { mutableStateOf(false) }
    var savedRole by remember { mutableStateOf("Bác") }
    var savedVoice by remember { mutableStateOf("Nam miền Bắc") }
    Column(Modifier.fillMaxSize().background(Color(0xFFF6F7FD))) {
        CaregiverHeader()
        if (editProfile) {
            ProfileEditor(
                modifier = Modifier.weight(1f),
                initialRole = savedRole,
                initialVoice = savedVoice,
                onSave = { role, voice ->
                    savedRole = role
                    savedVoice = voice
                    editProfile = false
                },
                onCancel = { editProfile = false }
            )
        } else {
            SettingsContent(
                modifier = Modifier.weight(1f),
                onEdit = { editProfile = true },
                displayName = displayName,
                phoneNumber = phoneNumber,
                onLogout = onLogout,
                onRoleChanged = onRoleChanged,
                initialAccountRole = initialAccountRole,
                elderMode = elderMode,
                linkCode = linkCode,
                linkCodeExpiresAt = linkCodeExpiresAt,
                linkBusy = linkBusy,
                linkError = linkError,
                linkMessage = linkMessage,
                linkedElders = linkedElders,
                voiceEnrollmentCount = voiceEnrollmentCount,
                voiceMessage = voiceMessage,
                onGenerateLinkCode = onGenerateLinkCode,
                onLinkElder = onLinkElder,
                onUnlinkElder = onUnlinkElder,
                onEnrollVoice = onEnrollVoice,
                pinSet = pinSet,
                onSetPin = onSetPin,
                onRemoveElderPin = onRemoveElderPin,
                onClearError = onClearError
            )
        }
        if (!editProfile) {
            if (elderMode) {
                ElderFooter(ElderTab.SETTINGS, onOpenCalls, onOpenMedications, {})
            } else {
                CaregiverBottomNavigation(
                    selectedTab = CaregiverTab.SETTINGS,
                    onTabSelected = {
                        if (it == CaregiverTab.ACTIVITY) onOpenActivity()
                        if (it == CaregiverTab.CALLS) onOpenCalls()
                        if (it == CaregiverTab.MEDICATIONS) onOpenMedications()
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingsContent(
    modifier: Modifier,
    onEdit: () -> Unit,
    displayName: String,
    phoneNumber: String,
    onLogout: () -> Unit,
    onRoleChanged: (String) -> Unit,
    initialAccountRole: String,
    elderMode: Boolean,
    linkCode: String?,
    linkCodeExpiresAt: String?,
    linkBusy: Boolean,
    linkError: String?,
    linkMessage: String?,
    linkedElders: List<UserDto>,
    voiceEnrollmentCount: Int,
    voiceMessage: String?,
    onGenerateLinkCode: () -> Unit,
    onLinkElder: (String) -> Unit,
    onUnlinkElder: (String) -> Unit,
    onEnrollVoice: (File) -> Unit,
    pinSet: Boolean?,
    onSetPin: (String?, String, () -> Unit) -> Unit,
    onRemoveElderPin: (String, () -> Unit) -> Unit,
    onClearError: () -> Unit
) {
    val context = LocalContext.current
    val notificationChannel = if (elderMode) DearlyNotifications.REMINDERS else DearlyNotifications.FAMILY
    var activeOption by remember { mutableStateOf<SettingsOption?>(null) }
    var language by remember { mutableStateOf("Tiếng Việt") }
    var role by remember { mutableStateOf(initialAccountRole) }
    var showLogoutConfirmation by remember { mutableStateOf(false) }
    var showFamilyLink by remember { mutableStateOf(false) }
    var showVoiceEnrollment by remember { mutableStateOf(false) }
    var showPin by remember { mutableStateOf(false) }
    var elderToResetPin by remember { mutableStateOf<UserDto?>(null) }
    var elderToUnlink by remember { mutableStateOf<UserDto?>(null) }
    // Keep every account action reachable on smaller screens while the bottom navigation stays fixed.
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 22.dp)
    ) {
        Surface(color = Color.White, shape = RoundedCornerShape(12.dp), shadowElevation = 1.dp) {
            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(editable = false)
                Spacer(Modifier.height(10.dp))
                Text(displayName, color = SettingsBlue, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                if (phoneNumber.isNotBlank()) {
                    Text(phoneNumber, color = Color(0xFF788387), fontSize = 15.sp)
                }
                Button(onClick = onEdit, modifier = Modifier.padding(top = 12.dp).height(40.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDCE5FF), contentColor = SettingsBlue)) { Text("Chỉnh sửa", fontSize = 15.sp) }
            }
        }
        Text("TÙY CHỌN", color = Color(0xFF506080), fontSize = 11.sp, modifier = Modifier.padding(top = 22.dp, bottom = 14.dp))
        Surface(color = Color.White, shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(vertical = 6.dp)) {
                SettingRow(Icons.Outlined.PersonOutline, "Cài đặt tài khoản") { activeOption = SettingsOption.ACCOUNT }
                SettingRow(
                    Icons.Outlined.Link,
                    if (elderMode) "Kết nối người chăm sóc" else "Kết nối người thân"
                ) { showFamilyLink = true }
                if (elderMode) {
                    SettingRow(
                        Icons.Outlined.Lock,
                        "Bảo mật giọng nói",
                        "$voiceEnrollmentCount/5 câu đã lưu"
                    ) { showVoiceEnrollment = true }
                    SettingRow(
                        Icons.Outlined.Pin,
                        "Mã PIN xác nhận thuốc",
                        when (pinSet) {
                            true -> "Đã đặt"
                            false -> "Chưa đặt"
                            null -> null
                        }
                    ) {
                        onClearError()
                        showPin = true
                    }
                }
                SettingRow(
                    Icons.Outlined.Notifications,
                    "Thông báo",
                    if (notificationsEnabled(notificationChannel)) "Đang bật" else "Đang tắt"
                ) { DearlyNotifications.openSettings(context) }
                SettingRow(Icons.Outlined.Language, "Ngôn ngữ", language) { activeOption = SettingsOption.LANGUAGE }
                SettingRow(Icons.Outlined.Support, "Hỗ trợ") { activeOption = SettingsOption.SUPPORT }
            }
        }
        if (!elderMode) {
            LinkedEldersSection(
                elders = linkedElders,
                onRequestUnlink = { elderToUnlink = it },
                onRequestPinReset = {
                    onClearError()
                    elderToResetPin = it
                }
            )
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { showLogoutConfirmation = true },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFF6F4), contentColor = Color(0xFFD22C2C)),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFD5D0))
        ) { Text("Đăng xuất", fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(8.dp))
    }
    activeOption?.let { option ->
        SettingsOptionDialog(
            option = option,
            language = language,
            onLanguageChange = { language = it },
            role = role,
            onRoleChange = { newRole ->
                val changed = role != newRole
                role = newRole
                if (changed) onRoleChanged(newRole)
            },
            onDismiss = { activeOption = null }
        )
    }
    if (showLogoutConfirmation) {
        LogoutConfirmationDialog(
            onDismiss = { showLogoutConfirmation = false },
            onConfirm = onLogout
        )
    }
    if (showFamilyLink) {
        FamilyLinkDialog(
            elderMode = elderMode,
            code = linkCode,
            expiresAt = linkCodeExpiresAt,
            busy = linkBusy,
            error = linkError,
            message = linkMessage,
            onGenerateCode = onGenerateLinkCode,
            onLinkElder = onLinkElder,
            onDismiss = { showFamilyLink = false }
        )
    }
    if (showVoiceEnrollment) {
        VoiceEnrollmentDialog(
            enrolledCount = voiceEnrollmentCount,
            busy = linkBusy,
            message = voiceMessage,
            error = linkError,
            onAudioReady = onEnrollVoice,
            onDismiss = { showVoiceEnrollment = false }
        )
    }
    if (showPin) {
        PinDialog(
            pinSet = pinSet == true,
            busy = linkBusy,
            error = linkError,
            onSave = onSetPin,
            onDismiss = { showPin = false }
        )
    }
    elderToResetPin?.let { elder ->
        PinResetDialog(
            elderName = elder.name,
            busy = linkBusy,
            error = linkError,
            onConfirm = { onDone -> onRemoveElderPin(elder.id, onDone) },
            onDismiss = { elderToResetPin = null }
        )
    }
    elderToUnlink?.let { elder ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { elderToUnlink = null },
            title = { Text("Ngắt kết nối với ${elder.name}?") },
            text = { Text("Bác sẽ không còn xem được thông tin chăm sóc của người này.") },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { elderToUnlink = null }) {
                    Text("Giữ kết nối")
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        onUnlinkElder(elder.id)
                        elderToUnlink = null
                    }
                ) {
                    Text("Ngắt kết nối", color = Color(0xFFD22C2C))
                }
            }
        )
    }
}

@Composable
private fun LinkedEldersSection(
    elders: List<UserDto>,
    onRequestUnlink: (UserDto) -> Unit,
    onRequestPinReset: (UserDto) -> Unit
) {
    Text(
        "NGƯỜI THÂN ĐÃ KẾT NỐI",
        color = Color(0xFF506080),
        fontSize = 11.sp,
        modifier = Modifier.padding(top = 22.dp, bottom = 10.dp)
    )
    Surface(color = Color.White, shape = RoundedCornerShape(12.dp)) {
        if (elders.isEmpty()) {
            Text(
                "Chưa có người thân nào được kết nối.",
                color = Color(0xFF506080),
                fontSize = 14.sp,
                modifier = Modifier.padding(16.dp)
            )
        } else {
            Column {
                elders.forEach { elder ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(elder.name, color = SettingsBlue, fontWeight = FontWeight.SemiBold)
                            elder.phoneNumber?.let {
                                Text(it, color = Color(0xFF788387), fontSize = 13.sp)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            androidx.compose.material3.TextButton(onClick = { onRequestPinReset(elder) }) {
                                Text("Xóa mã PIN", color = SettingsBlue, fontSize = 12.sp)
                            }
                            androidx.compose.material3.TextButton(onClick = { onRequestUnlink(elder) }) {
                                Text("Ngắt kết nối", color = Color(0xFFD22C2C), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val enrollmentPhrases = listOf(
    "Dearly ơi, hôm nay tôi cần uống thuốc gì?",
    "Dearly ơi, hãy gọi cho người thân của tôi.",
    "Dearly ơi, tôi đã uống thuốc đúng giờ.",
    "Dearly ơi, hãy nhắc tôi lịch hẹn hôm nay.",
    "Dearly ơi, đây là giọng nói của tôi."
)

@Composable
private fun VoiceEnrollmentDialog(
    enrolledCount: Int,
    busy: Boolean,
    message: String?,
    error: String?,
    onAudioReady: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val count = enrolledCount.coerceIn(0, enrollmentPhrases.size)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Color.White,
        title = {
            Text(
                "Đăng ký giọng nói",
                color = SettingsBlue,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LinearProgressIndicator(
                    progress = { count.toFloat() / enrollmentPhrases.size },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    color = SettingsBlue,
                    trackColor = Color(0xFFE9EEFF)
                )
                Text(
                    if (count == enrollmentPhrases.size) {
                        "Đã lưu đủ ${enrollmentPhrases.size} câu xác minh."
                    } else {
                        "Đọc rõ câu ${count + 1}/${enrollmentPhrases.size}:"
                    },
                    color = Color(0xFF506080),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (count < enrollmentPhrases.size) {
                    Text(
                        enrollmentPhrases[count],
                        color = SettingsBlue,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(top = 14.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    VoiceCaptureButton(
                        onAudioReady = onAudioReady,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        idleLabel = "Ghi câu này",
                        onError = { /* The component shows the Vietnamese retry message. */ }
                    )
                }
                message?.let {
                    Text(it, color = SettingsBlue, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
                }
                error?.let {
                    Text(it, color = Color(0xFFC62828), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Xong", color = SettingsBlue, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun FamilyLinkDialog(
    elderMode: Boolean,
    code: String?,
    expiresAt: String?,
    busy: Boolean,
    error: String?,
    message: String?,
    onGenerateCode: () -> Unit,
    onLinkElder: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var enteredCode by remember { mutableStateOf("") }
    val normalizedLength = enteredCode.count { it.isLetterOrDigit() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Text(
                if (elderMode) "Kết nối người chăm sóc" else "Kết nối người thân",
                color = SettingsBlue,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (elderMode) {
                    Text(
                        "Tạo mã và gửi trực tiếp cho người chăm sóc của bạn.",
                        color = Color(0xFF506080),
                        fontSize = 14.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    code?.let {
                        Text(
                            it,
                            color = SettingsBlue,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 18.dp)
                        )
                    }
                    if (expiresAt != null) {
                        Text(
                            "Mã có hiệu lực trong 10 phút và chỉ dùng một lần.",
                            color = Color(0xFF67736F),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                } else {
                    Text(
                        "Nhập mã do người thân cung cấp.",
                        color = Color(0xFF506080),
                        fontSize = 14.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    OutlinedTextField(
                        value = enteredCode,
                        onValueChange = { value ->
                            enteredCode = value.uppercase()
                                .filter { it.isLetterOrDigit() || it == '-' }
                                .take(9)
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        label = { Text("Mã liên kết") },
                        singleLine = true,
                        isError = error != null
                    )
                }
                error?.let {
                    Text(
                        it,
                        color = Color(0xFFC83A32),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                message?.let {
                    Text(
                        it,
                        color = SettingsBlue,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    Text("Đóng", color = SettingsBlue, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.size(10.dp))
                Button(
                    onClick = {
                        if (elderMode) onGenerateCode() else onLinkElder(enteredCode)
                    },
                    enabled = !busy && (elderMode || normalizedLength == 8),
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsBlue)
                ) {
                    Text(
                        if (elderMode && code != null) "Tạo mã mới"
                        else if (elderMode) "Tạo mã"
                        else "Kết nối",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    )
}

@Composable
private fun SettingRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String? = null, onClick: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(color = Color(0xFFF1F5F2), shape = RoundedCornerShape(9.dp), modifier = Modifier.size(32.dp)) { Icon(icon, null, tint = SettingsBlue, modifier = Modifier.padding(8.dp)) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, color = Color(0xFF162750), fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, color = Color(0xFF506080), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Color(0xFF506080), modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SettingsOptionDialog(
    option: SettingsOption,
    language: String,
    onLanguageChange: (String) -> Unit,
    role: String,
    onRoleChange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pendingRole by remember(role) { mutableStateOf(role) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text(when (option) {
            SettingsOption.ACCOUNT -> "Cài đặt tài khoản"
            SettingsOption.LANGUAGE -> "Ngôn ngữ"
            SettingsOption.SUPPORT -> "Hỗ trợ"
        }, color = SettingsBlue, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
        text = {
            when (option) {
                SettingsOption.ACCOUNT -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Vai trò tài khoản: $pendingRole",
                        color = SettingsBlue,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Text(
                        "Vai trò được bảo vệ bởi tài khoản và không thể đổi trong cài đặt.",
                        color = Color(0xFF506080),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                SettingsOption.LANGUAGE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LanguageChoice("Tiếng Việt", language, onLanguageChange)
                    LanguageChoice("English", language, onLanguageChange)
                }
                SettingsOption.SUPPORT -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Chúng tôi luôn sẵn sàng hỗ trợ bạn.", color = Color(0xFF506080), fontSize = 14.sp, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text("Hotline: 1900 1234\nEmail: hotro@dearly.vn", color = Color(0xFF162750), fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(top = 16.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (option == SettingsOption.ACCOUNT) {
                    androidx.compose.material3.TextButton(onClick = onDismiss) {
                        Text("Hủy", color = SettingsBlue, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.size(10.dp))
                }
                Button(
                    onClick = {
                        if (option == SettingsOption.ACCOUNT) onRoleChange(pendingRole)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsBlue)
                ) { Text("Xong", fontWeight = FontWeight.Bold) }
            }
        }
    )
}

@Composable
private fun RoleChoice(label: String, description: String, selectedRole: String, onSelected: (String) -> Unit) {
    val selected = label == selectedRole
    Surface(
        color = if (selected) Color(0xFFE9EEFF) else Color(0xFFF8FAF8),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) SettingsBlue else Color(0xFFE1E7E4)),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clickable { onSelected(label) }
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = SettingsBlue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(description, color = Color(0xFF67736F), fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun LanguageChoice(label: String, selectedLanguage: String, onSelected: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onSelected(label) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.RadioButton(selected = label == selectedLanguage, onClick = { onSelected(label) })
        Spacer(Modifier.size(8.dp))
        Text(label, color = Color(0xFF162750), fontSize = 14.sp)
    }
}

@Composable
private fun LogoutConfirmationDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Text(
                "Đăng xuất tài khoản?",
                color = SettingsBlue,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        },
        text = {
            Text(
                "Bạn có chắc muốn đăng xuất khỏi tài khoản này không?",
                color = Color(0xFF506080),
                fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        },
        confirmButton = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    Text("Hủy", color = SettingsBlue, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.size(10.dp))
                Button(
                    onClick = onConfirm,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC83A32))
                ) { Text("Đăng xuất", fontWeight = FontWeight.Bold) }
            }
        }
    )
}

@Composable
private fun ProfileEditor(
    modifier: Modifier,
    initialRole: String,
    initialVoice: String,
    onSave: (String, String) -> Unit,
    onCancel: () -> Unit
) {
    var role by remember(initialRole) { mutableStateOf(initialRole) }
    var voice by remember(initialVoice) { mutableStateOf(initialVoice) }
    Column(modifier.padding(22.dp)) {
        Spacer(Modifier.height(18.dp))
        Avatar(editable = true, avatarSize = 112.dp)
        Text("Xưng hô với ba/mẹ", color = Color(0xFF162750), fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 34.dp))
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { listOf("Bác", "Ông", "Ba/Mẹ").forEach { item -> Choice(item, role == item) { role = item } } }
        Text("Giọng đọc", color = Color(0xFF162750), fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
        listOf("Nữ miền Bắc", "Nam miền Bắc", "Nữ miền Nam", "Nam miền Nam").forEach { item -> Choice(item, voice == item, Modifier.fillMaxWidth().padding(vertical = 4.dp)) { voice = item } }
        Spacer(Modifier.weight(1f))
        Button(onClick = { onSave(role, voice) }, modifier = Modifier.fillMaxWidth().height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = SettingsBlue)) { Text("Lưu thông tin", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        Text("Hủy", color = SettingsBlue, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clickable(onClick = onCancel), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun Avatar(editable: Boolean, avatarSize: androidx.compose.ui.unit.Dp = 78.dp) { androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { androidx.compose.foundation.layout.Box(Modifier.size(avatarSize)) { Surface(color = Color(0xFFE8EBE9), shape = CircleShape, modifier = Modifier.fillMaxSize()) { Icon(Icons.Outlined.PersonOutline, null, tint = Color(0xFF404946), modifier = Modifier.padding(if (editable) 30.dp else 22.dp)) }; if (editable) Surface(color = SettingsBlue, shape = CircleShape, modifier = Modifier.size(26.dp).align(Alignment.BottomEnd)) { Icon(Icons.Outlined.Edit, null, tint = Color.White, modifier = Modifier.padding(6.dp)) } } } }

@Composable
private fun Choice(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) { Surface(color = if (selected) Color(0xFFE9EEFF) else Color.White, shape = RoundedCornerShape(9.dp), border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) SettingsBlue else Color(0xFFE2E6E3)), modifier = modifier.clickable(onClick = onClick)) { Text(label, color = Color(0xFF162750), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp)) } }
