package com.dearly.app.ui.elder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.dearly.app.ui.components.DayTab

enum class ElderTab { CALLS, MEDICATIONS, SETTINGS }

@Composable
fun ElderFooter(selectedTab: ElderTab, onOpenCalls: () -> Unit, onOpenMedications: () -> Unit, onOpenSettings: () -> Unit) {
    Surface(shadowElevation = 3.dp, color = Color.White) {
        Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 18.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            DayTab(Icons.Outlined.Mic, "Trợ lý", selectedTab == ElderTab.CALLS, onOpenCalls)
            DayTab(Icons.Outlined.CalendarToday, "Lịch thuốc", selectedTab == ElderTab.MEDICATIONS, onOpenMedications)
            DayTab(Icons.Outlined.Settings, "Cài đặt", selectedTab == ElderTab.SETTINGS, onOpenSettings)
        }
    }
}
