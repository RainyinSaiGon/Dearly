package com.dearly.app.ui.auth

import org.junit.Assert.assertEquals
import org.junit.Test

class OtpProblemTest {
    @Test
    fun `the title names the actual problem`() {
        val titles = mapOf(
            "The verification code from SMS/TOTP is invalid. Please check and enter the correct verification code again." to
                "Mã xác thực chưa đúng",
            "The SMS code has expired. Please re-send the verification code to try again." to "Mã xác thực đã hết hạn",
            "A network error (such as timeout, interrupted connection or unreachable host) has occurred." to
                "Chưa có kết nối mạng",
            "We have blocked all requests from this device due to unusual activity. Try again later." to
                "Đã thử quá nhiều lần",
            "Không thể mở tài khoản lúc này. Bác hãy thử lại nhé." to "Chưa đăng nhập được",
            "An internal error has occurred." to "Chưa đăng nhập được"
        )
        titles.forEach { (error, title) -> assertEquals(error, title, otpProblem(error).title) }
    }

    @Test
    fun `the app's own message is shown as it is`() {
        val error = "Không thể mở tài khoản lúc này. Bác hãy thử lại nhé."
        assertEquals(error, otpProblem(error).message)
    }
}
