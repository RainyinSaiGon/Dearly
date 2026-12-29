package com.dearly.app.service

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.room.Room
import com.dearly.app.MainActivity
import com.dearly.app.data.local.DearlyDatabase
import com.dearly.app.data.remote.DearlyApi
import com.dearly.app.data.repository.MedicationRepository
import com.dearly.app.domain.DoseKey
import com.dearly.app.domain.model.DoseStatus
import com.dearly.app.domain.model.MedicationLog
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReminderTest {
    private val context = RuntimeEnvironment.getApplication()
    private val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val server = MockWebServer()
    private val database = Room.inMemoryDatabaseBuilder(context, DearlyDatabase::class.java).build()
    private val api = Retrofit.Builder().baseUrl(server.url("/"))
        .addConverterFactory(GsonConverterFactory.create()).build().create(DearlyApi::class.java)
    private val repository = MedicationRepository(api, database, database.medicationDao(), Gson())
    private val dose = DoseKey.of("m", "2026-12-29T01:00:00Z")!!
    private val text = "Amlodipine — 08:00"

    @Before
    fun prepare() {
        shadowOf(context).grantPermissions("android.permission.POST_NOTIFICATIONS")
        DearlyNotifications.createChannels(context)
    }

    @After
    fun close() {
        database.close()
        server.shutdown()
    }

    private fun remind(time: String = "2026-12-29T01:00:00Z") = DearlyNotifications.show(
        context, "Đến giờ uống thuốc", text,
        mapOf("action" to "MEDICATION_REMINDER", "medication_id" to "m", "scheduled_time" to time)
    )

    private fun shown(): Notification = notifications.allNotifications.single()
    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()
    private fun Notification.buttons() = actions.orEmpty().map { it.title.toString() }

    private fun snooze(status: Int?) {
        if (status == null) server.shutdown() else server.enqueue(MockResponse().setResponseCode(status))
        runBlocking { snoozeReminder(context, repository, dose, text) }
    }

    @Test
    fun `a reminder has buttons for its own dose`() {
        remind()
        remind("2026-12-29T08:00:00+07:00") // The same dose again
        remind("2026-12-29T13:00:00Z")

        assertEquals(2, notifications.allNotifications.size)
        val first = notifications.getNotification(dose.notificationId)
        assertEquals(listOf("Đã uống", "Nhắc lại"), first.buttons())
        val taken = shadowOf(first.actions[0].actionIntent)
        assertTrue(taken.isActivityIntent)
        assertEquals(MainActivity::class.java.name, taken.savedIntent.component?.className)
        assertEquals(dose, DearlyNotifications.doseIn(taken.savedIntent))
        val snooze = shadowOf(first.actions[1].actionIntent)
        assertTrue(snooze.isBroadcastIntent)
        assertEquals(dose, DearlyNotifications.doseIn(snooze.savedIntent))
        assertEquals(text, DearlyNotifications.doseTextIn(snooze.savedIntent))
    }

    @Test
    fun `family news has no buttons and opens no dose`() {
        DearlyNotifications.show(context, "Dearly", "Đã uống Amlodipine", mapOf("action" to "ELDER_STATUS", "elder_id" to "e"))

        assertEquals(emptyList<String>(), shown().buttons())
        assertNull(DearlyNotifications.doseIn(shadowOf(shown().contentIntent).savedIntent))
        assertNull(DearlyNotifications.doseIn(Intent()))
    }

    @Test
    fun `snoozing tells that the reminder will come back`() {
        remind()
        snooze(204)

        val request = server.takeRequest()
        assertEquals("/medications/m/snooze", request.path)
        assertEquals("""{"scheduled_time":"2026-12-29T01:00:00Z"}""", request.body.readUtf8())
        assertTrue(shown().title().contains("sau 10 phút"))
        assertEquals(emptyList<String>(), shown().buttons())
    }

    @Test
    fun `a dose that was already confirmed needs no reminder`() {
        remind()
        snooze(409)
        assertEquals(0, notifications.allNotifications.size)
    }

    @Test
    fun `without a network the reminder stays and can be snoozed again`() {
        remind()
        snooze(null)

        assertEquals("Chưa hẹn nhắc lại được", shown().title())
        assertTrue(shown().text().startsWith(text))
        assertEquals(listOf("Đã uống", "Nhắc lại"), shown().buttons())
        assertEquals(text, DearlyNotifications.doseTextIn(shadowOf(shown().actions[1].actionIntent).savedIntent))
    }

    @Test
    fun `only the reminders of confirmed doses are removed`() {
        remind()
        remind("2026-12-29T13:00:00Z")
        DearlyNotifications.clearTaken(
            context,
            listOf(
                MedicationLog("1", "m", "Amlodipine", "2026-12-29T01:00:00Z", DoseStatus.TAKEN),
                MedicationLog("2", "m", "Amlodipine", "2026-12-29T13:00:00Z", DoseStatus.MISSED)
            )
        )
        assertNull(notifications.getNotification(dose.notificationId))
        assertEquals(1, notifications.allNotifications.size)
    }
}
