package com.dearly.app

import android.content.Intent
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.dearly.app.domain.DoseKey
import com.dearly.app.navigation.DearlyNavGraph
import com.dearly.app.service.DearlyNotifications
import com.dearly.app.ui.theme.DearlyTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** Set by a tap on a reminder, until its confirmation is open. */
    private var doseToConfirm by mutableStateOf<DoseKey?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // Android delivers the same intent again after a rotation or from the recent apps.
        val reopened = savedInstanceState != null ||
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!reopened) doseToConfirm = DearlyNotifications.doseIn(intent)
        setContent {
            DearlyTheme {
                ResponsiveDearlyLayout {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        DearlyNavGraph(
                            doseToConfirm = doseToConfirm,
                            onDoseOpened = { doseToConfirm = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        DearlyNotifications.doseIn(intent)?.let { doseToConfirm = it }
    }
}

/**
 * Keeps the phone-first screens visually proportional across Android device widths.
 * The designs were made against a 375dp-wide reference device; system font scaling
 * remains intact for accessibility.
 */
@Composable
private fun ResponsiveDearlyLayout(content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val baseDensity = LocalDensity.current
    val scale = (configuration.screenWidthDp / 375f).coerceIn(0.85f, 1.20f)

    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density * scale,
            fontScale = baseDensity.fontScale
        )
    ) {
        content()
    }
}
