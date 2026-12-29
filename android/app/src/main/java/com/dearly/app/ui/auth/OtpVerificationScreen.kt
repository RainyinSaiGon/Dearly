package com.dearly.app.ui.auth

import android.graphics.Color as AndroidColor
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.dearly.app.R
import kotlinx.coroutines.delay

private val OtpBlue = Color(0xFF294EC6)
private val OtpBackground = Color(0xFFF6F7FD)
private val OtpErrorBackground = Color(0xFFFFF3F1)
private val OtpErrorBorder = Color(0xFFFFC8C2)
private val OtpErrorText = Color(0xFFB3261E)

@Composable
fun OtpVerificationScreen(
    onContinue: (String) -> Unit,
    onResend: () -> Unit,
    busy: Boolean = false,
    error: String? = null
) {
    val otp = remember { mutableStateListOf("", "", "", "", "", "") }
    val focusRequesters = remember { List(otp.size) { FocusRequester() } }
    var secondsRemaining by remember { mutableIntStateOf(60) }
    var focusedIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(secondsRemaining) {
        if (secondsRemaining > 0) {
            delay(1_000)
            secondsRemaining -= 1
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(OtpBackground)
            .imePadding()
    ) {
        // The picture gets the space left over by everything else, so it goes away when the
        // keyboard is open, on short screens and with large text.
        val illustrationHeight = (maxHeight - 190.dp - 160.dp * LocalDensity.current.fontScale)
            .coerceAtMost(280.dp)
        val roomy = illustrationHeight >= 120.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // The button stays below the scrolling part, so it can never cover the code boxes.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (roomy) {
                    OtpHeader()
                    OtpIllustration(illustrationHeight)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Xác thực số điện thoại",
                    color = OtpBlue,
                    fontSize = 28.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Box(modifier = Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    if (secondsRemaining > 0) {
                        Text(
                            text = "Gửi lại mã sau ${secondsRemaining}s",
                            color = Color(0xFF414844),
                            fontSize = 18.sp
                        )
                    } else {
                        TextButton(
                            onClick = {
                                secondsRemaining = 60
                                // The old code no longer counts.
                                otp.indices.forEach { otp[it] = "" }
                                focusRequesters.first().requestFocus()
                                onResend()
                            },
                            enabled = !busy,
                            colors = ButtonDefaults.textButtonColors(contentColor = OtpBlue)
                        ) {
                            Text("Gửi lại mã", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    otp.forEachIndexed { index, digit ->
                        BasicTextField(
                            value = digit,
                            onValueChange = { value ->
                                val enteredDigits = value.filter(Char::isDigit)
                                if (enteredDigits.isEmpty()) {
                                    otp[index] = ""
                                } else {
                                    enteredDigits.take(otp.size - index).forEachIndexed { offset, enteredDigit ->
                                        otp[index + offset] = enteredDigit.toString()
                                    }
                                    focusRequesters[(index + enteredDigits.length).coerceAtMost(otp.lastIndex)]
                                        .requestFocus()
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .width(44.dp)
                                .heightIn(min = 52.dp)
                                .focusRequester(focusRequesters[index])
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) focusedIndex = index
                                }
                                .onPreviewKeyEvent { event ->
                                    if (
                                        event.type == KeyEventType.KeyDown &&
                                        event.key == Key.Backspace &&
                                        otp[index].isEmpty() &&
                                        index > 0
                                    ) {
                                        focusRequesters[index - 1].requestFocus()
                                        true
                                    } else {
                                        false
                                    }
                                },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = if (index == otp.lastIndex) ImeAction.Done else ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusRequesters[(index + 1).coerceAtMost(otp.lastIndex)].requestFocus() },
                                onDone = { if (otp.all { it.length == 1 }) onContinue(otp.joinToString("")) }
                            ),
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = OtpBlue,
                                textAlign = TextAlign.Center,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            cursorBrush = SolidColor(OtpBlue),
                            decorationBox = { innerTextField ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .background(Color.White, RoundedCornerShape(7.dp))
                                        .border(
                                            width = if (focusedIndex == index) 2.dp else 1.dp,
                                            color = if (focusedIndex == index) OtpBlue else Color(0xFF8A8F98),
                                            shape = RoundedCornerShape(7.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    innerTextField()
                                }
                            }
                        )
                    }
                }
                error?.let { OtpErrorMessage(it) }
                Spacer(modifier = Modifier.height(8.dp))
            }
            Button(
                onClick = { onContinue(otp.joinToString("")) },
                enabled = !busy && otp.all { it.length == 1 },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp)
                    .heightIn(min = 56.dp),
                shape = RoundedCornerShape(28.dp),
                colors = ButtonDefaults.buttonColors(containerColor = OtpBlue)
            ) {
                Text("Tiếp tục  →", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }

        // In here because the boxes only exist once this layout has been measured.
        LaunchedEffect(Unit) {
            focusRequesters.first().requestFocus()
        }
    }
}

@Composable
private fun OtpErrorMessage(error: String) {
    val text = otpProblem(error)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .background(OtpErrorBackground, RoundedCornerShape(14.dp))
            .border(1.dp, OtpErrorBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(OtpErrorText, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("!", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = text.title,
                color = OtpErrorText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = text.message,
                color = Color(0xFF70413D),
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }
    }
}

internal data class OtpProblem(val title: String, val message: String)

/** Firebase reports errors as English text; the app's own messages start with "Không thể". */
internal fun otpProblem(error: String): OtpProblem {
    val normalized = error.lowercase()
    fun mentions(vararg words: String) = words.any { it in normalized }
    return when {
        mentions("expired", "hết hạn") ->
            OtpProblem("Mã xác thực đã hết hạn", "Bác hãy nhấn Gửi lại mã để nhận mã mới nhé.")
        mentions("network", "kết nối") ->
            OtpProblem("Chưa có kết nối mạng", "Bác kiểm tra mạng rồi thử lại nhé.")
        mentions("unusual activity", "too many", "quota") ->
            OtpProblem("Đã thử quá nhiều lần", "Bác hãy đợi một lúc rồi thử lại nhé.")
        mentions("verification code", "sms/totp") ->
            OtpProblem("Mã xác thực chưa đúng", "Bác hãy kiểm tra tin nhắn và nhập lại 6 số vừa nhận được nhé.")
        error.startsWith("Không thể") -> OtpProblem("Chưa đăng nhập được", error)
        else -> OtpProblem("Chưa đăng nhập được", "Bác hãy thử lại sau ít phút nhé.")
    }
}

@Composable
private fun OtpHeader() {
    Row(
        modifier = Modifier.height(64.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(R.drawable.ic_dearly_mark), null, Modifier.size(32.dp), tint = Color.Unspecified)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Dearly", color = OtpBlue, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun OtpIllustration(height: Dp) {
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                settings.javaScriptEnabled = false
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                val svg = context.assets.open("role_selection_illustration.svg")
                    .bufferedReader().use { it.readText() }
                    .replaceFirst("<svg width=\"222\" height=\"271\"", "<svg width=\"810\" height=\"930\"")
                loadDataWithBaseURL(null, svg, "image/svg+xml", "UTF-8", null)
            }
        },
        modifier = Modifier
            .size(width = height * (244f / 280f), height = height)
            .offset(x = 20.dp)
    )
}
