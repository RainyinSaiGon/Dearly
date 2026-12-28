package com.dearly.app.ui

import com.dearly.app.service.DearlyNotifications
import com.dearly.app.ui.components.shouldAskForReminders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class ReminderPermissionTest {
    private val now = 1_800_000_000_000L

    @Test
    fun asksUntilNotificationsAreOn() {
        assertTrue(shouldAskForReminders(enabled = false, postponedAt = 0, now = now))
        assertFalse(shouldAskForReminders(enabled = true, postponedAt = 0, now = now))
    }

    @Test
    fun asksAgainThreeDaysAfterBeingPostponed() {
        assertFalse(shouldAskForReminders(false, now - TimeUnit.DAYS.toMillis(2), now))
        assertTrue(shouldAskForReminders(false, now - TimeUnit.DAYS.toMillis(3), now))
    }

    @Test
    fun picksTheChannelFromTheBackendAction() {
        assertEquals("medication_reminders", DearlyNotifications.channelFor("MEDICATION_REMINDER"))
        assertEquals("family_updates", DearlyNotifications.channelFor("ELDER_STATUS"))
    }
}
