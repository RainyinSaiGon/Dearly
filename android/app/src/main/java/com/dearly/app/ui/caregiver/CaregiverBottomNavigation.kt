package com.dearly.app.ui.caregiver

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.dearly.app.ui.components.DayTab

enum class CaregiverTab { ACTIVITY, CALLS, MEDICATIONS, SETTINGS }

@Composable
fun CaregiverBottomNavigation(
    selectedTab: CaregiverTab,
    onTabSelected: (CaregiverTab) -> Unit = {}
) {
    Surface(shadowElevation = 3.dp, color = Color.White) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 5.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DayTab(Icons.Outlined.Home, "Hoạt động", selectedTab == CaregiverTab.ACTIVITY) { onTabSelected(CaregiverTab.ACTIVITY) }
            DayTab(Icons.Outlined.Call, "Gọi điện", selectedTab == CaregiverTab.CALLS) { onTabSelected(CaregiverTab.CALLS) }
            DayTab(Icons.Outlined.CalendarToday, "Lịch thuốc", selectedTab == CaregiverTab.MEDICATIONS) { onTabSelected(CaregiverTab.MEDICATIONS) }
            DayTab(Icons.Outlined.Settings, "Cài đặt", selectedTab == CaregiverTab.SETTINGS) { onTabSelected(CaregiverTab.SETTINGS) }
        }
    }
}
