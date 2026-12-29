package com.dearly.app.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.dearly.app.data.local.DearlyDatabase
import com.dearly.app.data.local.DoseLogEntity
import com.dearly.app.data.local.MedicationDao
import com.dearly.app.data.local.MedicationEntity
import com.dearly.app.data.remote.DearlyApi
import com.dearly.app.data.remote.DoseRequest
import com.dearly.app.data.remote.MedicationRequest
import com.dearly.app.domain.DoseKey
import com.dearly.app.domain.model.DoseStatus
import com.dearly.app.domain.model.MedicationLog
import com.dearly.app.domain.model.Medication
import com.dearly.app.domain.model.NewMedication
import com.dearly.app.domain.scheduleDay
import com.dearly.app.domain.startInstant
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import javax.inject.Inject
import javax.inject.Singleton

/** The family changed the schedule, so the dose to confirm no longer exists. */
class DoseNotFoundException :
    Exception("Lịch thuốc vừa thay đổi nên chưa lưu được. Hãy xem lại lịch thuốc rồi xác nhận lại nhé.")

@Singleton
class MedicationRepository @Inject constructor(
    private val api: DearlyApi,
    private val database: DearlyDatabase,
    private val dao: MedicationDao,
    private val gson: Gson
) {
    fun observeMedications(elderId: String): Flow<List<Medication>> =
        dao.observeMedications(elderId).map { items ->
            items.map {
                Medication(
                    id = it.id,
                    elderId = it.elderId,
                    name = it.name,
                    dosage = it.dosage,
                    frequencyPerDay = it.frequencyPerDay,
                    timeSlots = runCatching {
                        gson.fromJson(it.timeSlotsJson, Array<String>::class.java).toList()
                    }.getOrDefault(emptyList()),
                    notes = it.notes
                )
            }
        }

    /** The day shown as today. Every refresh updates it, even without a connection. */
    private val today = MutableStateFlow(scheduleDay())
    private val refreshing = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeTodayLogs(elderId: String): Flow<List<MedicationLog>> =
        today.flatMapLatest { day ->
            dao.observeLogs(
                elderId, day.startInstant().epochSecond, day.plusDays(1).startInstant().epochSecond
            )
        }.map { items ->
            items.map {
                MedicationLog(
                    id = it.id, medicationId = it.medicationId, medicationName = it.medicationName,
                    scheduledTime = it.scheduledTime,
                    status = runCatching { DoseStatus.valueOf(it.status) }.getOrDefault(DoseStatus.PENDING),
                    takenAt = it.takenAt
                )
            }
        }

    // One at a time, so that an older answer never overwrites a newer one.
    suspend fun refresh(elderId: String?): Unit = refreshing.withLock {
        today.value = scheduleDay()
        val remote = api.medications(elderId)
        val resolvedElderId = elderId ?: remote.firstOrNull()?.elderId ?: return
        database.withTransaction {
            dao.deleteLogsForElder(resolvedElderId)
            dao.deleteMedicationsForElder(resolvedElderId)
            dao.upsertMedications(remote.map {
                MedicationEntity(
                    it.id, it.elderId, it.name, it.dosage, it.frequencyPerDay,
                    gson.toJson(it.timeSlots), it.notes
                )
            })
            dao.upsertLogs(remote.flatMap { medication ->
                medication.todayLogs.map {
                    DoseLogEntity(
                        it.id, it.medicationId, it.medicationName,
                        it.scheduledTime, it.status, it.takenAt
                    )
                }
            })
        }
    }

    suspend fun create(elderId: String?, item: NewMedication) {
        api.createMedication(
            MedicationRequest(
                elderId, item.name, item.dosage, item.timeSlots.size,
                item.timeSlots, item.notes
            )
        )
        refresh(elderId)
    }

    suspend fun update(elderId: String?, medicationId: String, item: NewMedication) {
        api.updateMedication(
            medicationId,
            MedicationRequest(
                elderId, item.name, item.dosage, item.timeSlots.size,
                item.timeSlots, item.notes
            )
        )
        refresh(elderId)
    }

    suspend fun delete(elderId: String?, medicationId: String) {
        api.deleteMedication(medicationId, elderId)
        refresh(elderId)
    }

    /** Elders need a [verificationGrant] from their voice, or their [pin]; linked caregivers need neither. */
    suspend fun markTaken(
        elderId: String?,
        log: MedicationLog,
        verificationGrant: String? = null,
        pin: String? = null
    ) {
        try {
            api.markTaken(log.medicationId, verificationGrant, DoseRequest(elderId, log.scheduledTime, pin))
        } catch (error: HttpException) {
            if (error.code() != 404) throw error
            refreshQuietly(elderId)
            throw DoseNotFoundException()
        }
        dao.markLogTaken(log.id)
        // The dose is saved at this point. A failed refresh must not look like a
        // failed confirmation, because the elder might take the dose again.
        refreshQuietly(elderId)
    }

    /**
     * Asks for another reminder in ten minutes, for the signed-in elder. Returns false
     * if the dose needs none, because it was confirmed or removed in the meantime.
     */
    suspend fun snooze(dose: DoseKey): Boolean {
        try {
            api.snooze(dose.medicationId, DoseRequest(null, dose.scheduledTime.toString()))
        } catch (error: HttpException) {
            if (error.code() != 404 && error.code() != 409) throw error
            return false
        }
        return true
    }

    suspend fun refreshQuietly(elderId: String?) {
        try {
            refresh(elderId)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w("MedicationRepository", "The schedule was not refreshed", error)
        }
    }
}
