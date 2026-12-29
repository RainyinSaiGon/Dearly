package com.dearly.app.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.dearly.app.service.DearlyNotifications
import java.util.concurrent.TimeUnit

private val AskAgainAfter = TimeUnit.DAYS.toMillis(3)

internal fun shouldAskForReminders(enabled: Boolean, postponedAt: Long, now: Long): Boolean =
    !enabled && now - postponedAt !in 0 until AskAgainAfter

/** Follows the system setting, which the user can change while the app is in the background. */
@Composable
internal fun notificationsEnabled(channel: String): Boolean {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var enabled by remember(channel) { mutableStateOf(DearlyNotifications.enabled(context, channel)) }
    DisposableEffect(lifecycle, channel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) enabled = DearlyNotifications.enabled(context, channel)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return enabled
}

/** Explains why reminders need notifications, then asks for them or opens the system settings. */
@SuppressLint("InlinedApi")
@Composable
internal fun ReminderPermission(isElder: Boolean) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("dearly_reminders", Context.MODE_PRIVATE) }
    var postponedAt by remember { mutableStateOf(preferences.getLong("postponed_at", 0)) }
    val enabled = notificationsEnabled(if (isElder) DearlyNotifications.REMINDERS else DearlyNotifications.FAMILY)
    // Android also refuses without a prompt after two refusals, so any refusal leads to the settings.
    var refused by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refused = !granted
    }
    if (!shouldAskForReminders(enabled, postponedAt, System.currentTimeMillis())) return

    val useSettings = refused || DearlyNotifications.permissionGranted(context)
    val postpone = {
        postponedAt = System.currentTimeMillis()
        preferences.edit().putLong("postponed_at", postponedAt).apply()
    }
    AlertDialog(
        onDismissRequest = postpone,
        containerColor = Color.White,
        title = {
            Text(
                if (useSettings) "Thông báo đang tắt" else if (isElder) "Bật nhắc uống thuốc" else "Bật tin từ người thân",
                color = Ink, fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                when {
                    useSettings && isElder ->
                        "Dearly chưa thể nhắc bác uống thuốc. Bác hãy mở Cài đặt và bật thông báo cho Dearly nhé."
                    useSettings ->
                        "Dearly chưa thể báo khi người thân uống thuốc. Bạn hãy mở Cài đặt và bật thông báo cho Dearly nhé."
                    isElder -> "Dearly cần gửi thông báo để nhắc bác uống thuốc đúng giờ."
                    else -> "Dearly cần gửi thông báo để báo cho bạn khi người thân đã uống thuốc."
                },
                color = Ink, fontSize = 19.sp, lineHeight = 28.sp
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (useSettings) DearlyNotifications.openSettings(context)
                    else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
                modifier = Modifier.heightIn(min = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White)
            ) { Text(if (useSettings) "Mở Cài đặt" else "Bật thông báo", fontSize = 18.sp) }
        },
        dismissButton = {
            TextButton(onClick = postpone, modifier = Modifier.heightIn(min = 52.dp)) {
                Text("Để sau", color = Blue, fontSize = 18.sp)
            }
        }
    )
}
