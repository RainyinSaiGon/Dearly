package com.dearly.app.data

import androidx.room.InvalidationTracker
import com.dearly.app.data.local.ContactDao
import com.dearly.app.data.local.DearlyDatabase
import com.dearly.app.data.local.DoseLogEntity
import com.dearly.app.data.local.MedicationDao
import com.dearly.app.data.local.MedicationEntity
import com.dearly.app.data.remote.DearlyApi
import com.dearly.app.data.remote.DoseRequest
import com.dearly.app.data.remote.FcmTokenRequest
import com.dearly.app.data.remote.LogoutRequest
import com.dearly.app.data.remote.PinRequest
import com.dearly.app.data.repository.MedicationRepository
import com.dearly.app.domain.model.MedicationLog
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class NoContentResponseTest {
    private val server = MockWebServer()
    private val api = Retrofit.Builder()
        .baseUrl(server.url("/"))
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(DearlyApi::class.java)
    private val dao = FakeMedicationDao()
    private val repository = MedicationRepository(api, UnusedDatabase(), dao, Gson())
    private val dose = MedicationLog("log-1", "medicine-1", "Amlodipine", "2026-12-28T07:00:00+07:00")

    @After fun stopServer() = server.shutdown()

    private fun respond(vararg codes: Int) = codes.forEach { server.enqueue(MockResponse().setResponseCode(it)) }

    @Test fun callsWithoutResponseBodyAccept204() {
        val calls = mapOf<String, suspend () -> Unit>(
            "markTaken" to { api.markTaken("id", "grant", DoseRequest(null, dose.scheduledTime)) },
            "deleteMedication" to { api.deleteMedication("id", null) },
            "deleteContact" to { api.deleteContact("id", null) },
            "unlinkElder" to { api.unlinkElder("id") },
            "snooze" to { api.snooze("id", DoseRequest(null, dose.scheduledTime)) },
            "setPin" to { api.setPin(PinRequest("1234", null)) },
            "removeElderPin" to { api.removeElderPin("id") },
            "logout" to { api.logout(LogoutRequest("token", "phone")) },
            "registerFcmToken" to { api.registerFcmToken(FcmTokenRequest("token")) }
        )
        val failures = calls.mapNotNull { (name, call) ->
            respond(204)
            runCatching { runBlocking { call() } }.exceptionOrNull()?.let { "$name: $it" }
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test fun savedDoseStaysTakenWhenRefreshFails() = runBlocking {
        respond(204, 503)
        repository.markTaken(null, dose, "grant")
        assertEquals(listOf(dose.id), dao.taken)
        assertEquals(2, server.requestCount)
    }

    @Test fun rejectedDoseIsNotMarkedTaken() {
        respond(403)
        val error = runCatching { runBlocking { repository.markTaken(null, dose, "grant") } }.exceptionOrNull()
        assertTrue("$error", error is HttpException)
        assertEquals(emptyList<String>(), dao.taken)
    }
}

private class FakeMedicationDao : MedicationDao {
    val taken = mutableListOf<String>()
    override suspend fun markLogTaken(logId: String) { taken += logId }
    override fun observeMedications(elderId: String): Flow<List<MedicationEntity>> = error("unused")
    override fun observeLogs(elderId: String, start: Long, end: Long): Flow<List<DoseLogEntity>> = error("unused")
    override suspend fun upsertMedications(items: List<MedicationEntity>) = error("unused")
    override suspend fun upsertLogs(items: List<DoseLogEntity>) = error("unused")
    override suspend fun deleteLogsForElder(elderId: String) = error("unused")
    override suspend fun deleteMedicationsForElder(elderId: String) = error("unused")
}

private class UnusedDatabase : DearlyDatabase() {
    override fun contactDao(): ContactDao = error("unused")
    override fun medicationDao(): MedicationDao = error("unused")
    override fun createInvalidationTracker(): InvalidationTracker = error("unused")
    override fun clearAllTables() = error("unused")
}
