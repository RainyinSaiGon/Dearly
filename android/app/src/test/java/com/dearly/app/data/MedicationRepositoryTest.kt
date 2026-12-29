package com.dearly.app.data

import android.app.Application
import androidx.room.Room
import com.dearly.app.data.local.DearlyDatabase
import com.dearly.app.data.local.DoseLogEntity
import com.dearly.app.data.local.MedicationEntity
import com.dearly.app.data.remote.DearlyApi
import com.dearly.app.data.repository.DoseNotFoundException
import com.dearly.app.data.repository.MedicationRepository
import com.dearly.app.domain.model.MedicationLog
import com.dearly.app.domain.startInstant
import com.google.gson.Gson
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MedicationRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(), DearlyDatabase::class.java
    ).build()
    private val dao = database.medicationDao()
    private val server = MockWebServer()

    @After
    fun close() {
        database.close()
        server.shutdown()
    }

    private suspend fun store(vararg scheduledTimes: String) {
        dao.upsertMedications(listOf(MedicationEntity("m", "elder", "Amlodipine", "5 mg", 1, "[]", null)))
        dao.upsertLogs(scheduledTimes.map { DoseLogEntity(it, "m", "Amlodipine", it, "PENDING", null) })
    }

    @Test
    fun `only the doses of one Vietnamese day are returned`() = runBlocking {
        store(
            "2026-12-28T16:59:59Z", // 28 December, 23:59 in Vietnam
            "2026-12-28T17:00:00Z", // 29 December, 00:00
            "2026-12-29T08:00:00+07:00",
            "2026-12-29T16:59:00Z", // 29 December, 23:59
            "2026-12-29T17:00:00Z" // 30 December, 00:00
        )
        val day = LocalDate.of(2026, 12, 29)

        val logs = dao.observeLogs(
            "elder", day.startInstant().epochSecond, day.plusDays(1).startInstant().epochSecond
        ).first()

        assertEquals(
            setOf("2026-12-28T17:00:00Z", "2026-12-29T08:00:00+07:00", "2026-12-29T16:59:00Z"),
            logs.map { it.scheduledTime }.toSet()
        )
    }

    @Test
    fun `a dose that no longer exists refreshes the schedule`() = runBlocking {
        val api = Retrofit.Builder().baseUrl(server.url("/"))
            .addConverterFactory(GsonConverterFactory.create()).build().create(DearlyApi::class.java)
        val repository = MedicationRepository(api, database, dao, Gson())
        val time = "2026-12-29T01:00:00Z"
        store(time)
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setBody("[]"))

        assertThrows(DoseNotFoundException::class.java) {
            runBlocking { repository.markTaken("elder", MedicationLog(time, "m", "Amlodipine", time), "grant") }
        }

        assertEquals(emptyList<MedicationEntity>(), dao.observeMedications("elder").first())
    }

    @Test
    fun `a dose is confirmed without a voice grant`() = runBlocking {
        val api = Retrofit.Builder().baseUrl(server.url("/"))
            .addConverterFactory(GsonConverterFactory.create()).build().create(DearlyApi::class.java)
        val time = "2026-12-29T01:00:00Z"
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setBody("[]"))
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setBody("[]"))
        val repository = MedicationRepository(api, database, dao, Gson())
        val dose = MedicationLog(time, "m", "Amlodipine", time)

        repository.markTaken("elder", dose)
        repository.markTaken("elder", dose, pin = "1234")

        val request = server.takeRequest()
        assertEquals("/medications/m/taken", request.path)
        assertEquals(null, request.getHeader("X-Voice-Grant"))
        assertEquals("""{"elder_id":"elder","scheduled_time":"$time"}""", request.body.readUtf8())
        server.takeRequest() // The refresh
        assertEquals(
            """{"elder_id":"elder","scheduled_time":"$time","pin":"1234"}""",
            server.takeRequest().body.readUtf8()
        )
    }
}
