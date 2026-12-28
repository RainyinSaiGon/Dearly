package com.dearly.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.dp
import com.dearly.app.ui.components.*
import kotlinx.coroutines.delay

@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(1800)
        onFinished()
    }
    Column(Modifier.fillMaxSize().background(Sky), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.scale(1.8f)) { Wordmark() }
        Spacer(Modifier.height(52.dp))
        Riverside()
        Spacer(Modifier.fillMaxWidth().weight(0.68f).background(Ink))
    }
}
