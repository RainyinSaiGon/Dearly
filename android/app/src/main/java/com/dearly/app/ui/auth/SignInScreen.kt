package com.dearly.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dearly.app.ui.components.*

@Composable
fun SignInScreen(
    onContinue: (String) -> Unit,
    onGoogleSignIn: () -> Unit,
    onSignUp: () -> Unit,
    busy: Boolean = false,
    error: String? = null
) {
    var phone by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Color.White).imePadding().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().background(Sky).padding(20.dp)) { Wordmark() }
        Riverside()
        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Đăng nhập", Modifier.semantics { heading() }, color = Ink, fontSize = 30.sp,
                lineHeight = 38.sp, fontWeight = FontWeight.Bold)
            Text("Dearly sẽ gửi mã xác minh qua SMS.", color = Muted, fontSize = 16.sp)
            OutlinedTextField(value = phone, onValueChange = { phone = it }, enabled = !busy,
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                label = { Text("Số điện thoại", color = Muted) },
                leadingIcon = { Icon(Icons.Outlined.Phone, null, tint = Blue) },
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ink, unfocusedTextColor = Ink,
                    focusedBorderColor = Blue, cursorColor = Blue),
                shape = RoundedCornerShape(16.dp))
            error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = AlertInk) }
            Button(onClick = { onContinue(phone.trim()) }, enabled = !busy && phone.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White,
                    disabledContainerColor = Wash, disabledContentColor = Muted),
                shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(if (busy) "Vui lòng chờ…" else "Nhận mã xác minh")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                HorizontalDivider(Modifier.weight(1f))
                Text("hoặc", Modifier.padding(horizontal = 14.dp), color = Muted, fontSize = 15.sp)
                HorizontalDivider(Modifier.weight(1f))
            }
            OutlinedButton(onClick = onGoogleSignIn, enabled = !busy, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("G", color = Blue, fontWeight = FontWeight.Bold)
                Text("Đăng nhập với Google", Modifier.padding(start = 12.dp), color = Ink, fontSize = 16.sp)
            }
            TextButton(onClick = onSignUp, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Tạo tài khoản mới", color = Blue, fontSize = 17.sp)
            }
        }
    }
}
