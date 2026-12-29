package com.dearly.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dearly.app.ui.PIN_LENGTH

@Composable
fun PinField(value: String, label: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { entered -> onValueChange(entered.filter { it in '0'..'9' }.take(PIN_LENGTH)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        textStyle = TextStyle(color = Ink, fontSize = 26.sp, letterSpacing = 8.sp),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
    )
}

@Composable
private fun DialogError(error: String?) {
    error?.let {
        Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = AlertInk,
            fontSize = 17.sp, lineHeight = 24.sp)
    }
}

/** Sets the elder's PIN, or changes it with the current one. */
@Composable
fun PinDialog(
    pinSet: Boolean,
    busy: Boolean,
    error: String?,
    onSave: (current: String?, new: String, onSuccess: () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    val differs = repeated.length == PIN_LENGTH && repeated != new
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Color.White,
        title = { Text(if (pinSet) "Đổi mã PIN" else "Đặt mã PIN", color = Blue) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Mã gồm $PIN_LENGTH chữ số, để xác nhận đã uống thuốc khi Dearly chưa nhận ra giọng nói.",
                        color = Ink, fontSize = 18.sp, lineHeight = 26.sp)
                    if (pinSet) {
                        PinField(current, "Mã PIN hiện tại") { current = it }
                        Text("Quên mã? Bác nhờ người thân xóa mã trong Cài đặt trên điện thoại của họ.",
                            color = Muted, fontSize = 16.sp, lineHeight = 23.sp)
                    }
                    PinField(new, "Mã PIN mới") { new = it }
                    PinField(repeated, "Nhập lại mã") { repeated = it }
                }
                // Outside the scrolling part, so that it is always in view.
                DialogError(if (differs) "Hai mã PIN mới chưa giống nhau." else error)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(current.takeIf { pinSet }, new, onDismiss) },
                enabled = !busy && new.length == PIN_LENGTH && repeated == new &&
                    (!pinSet || current.length == PIN_LENGTH),
                colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White)
            ) { Text("Lưu mã", fontSize = 18.sp) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Quay lại", color = Blue, fontSize = 18.sp) }
        }
    )
}

/** Lets a caregiver remove the PIN of an elder who forgot it. */
@Composable
fun PinResetDialog(
    elderName: String,
    busy: Boolean,
    error: String?,
    onConfirm: (onDone: () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var done by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Color.White,
        title = { Text(if (done) "Đã xóa mã PIN" else "Xóa mã PIN của $elderName?", color = Blue) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (done) "Người thân có thể đặt mã mới trong Cài đặt trên điện thoại của mình."
                    else "Dùng khi người thân quên mã. Sau đó người thân có thể đặt mã mới trên điện thoại của mình.",
                    color = Ink, fontSize = 17.sp, lineHeight = 25.sp
                )
                if (!done) DialogError(error)
            }
        },
        confirmButton = {
            Button(
                onClick = { if (done) onDismiss() else onConfirm { done = true } },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White)
            ) { Text(if (done) "Xong" else "Xóa mã PIN") }
        },
        dismissButton = {
            if (!done) TextButton(onClick = onDismiss, enabled = !busy) { Text("Quay lại", color = Blue) }
        }
    )
}
