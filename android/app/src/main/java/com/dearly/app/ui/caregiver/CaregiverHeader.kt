package com.dearly.app.ui.caregiver

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dearly.app.ui.components.Wordmark

@Composable
fun CaregiverHeader(shadowElevation: Dp = 0.dp, color: Color = Color.White) {
    Surface(color = color, shadowElevation = shadowElevation) {
        Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Wordmark()
        }
    }
}
