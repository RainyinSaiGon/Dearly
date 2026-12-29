package com.dearly.app.ui

import com.dearly.app.domain.model.DoseStatus
import com.dearly.app.domain.model.MedicationLog
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class MedicationPresentationTest {
    @Test fun vietnamScheduleTime() {
        assertEquals("07:15", doseTime("2026-01-01T00:15:00Z"))
        assertEquals("01:00", doseTime("2026-01-01T18:00:00Z"))
        assertEquals("07:15", doseTime("2026-01-01T07:15:00+07:00"))
        assertEquals("13:40", doseTime("13:40"))
        assertEquals("Chưa rõ giờ", doseTime("bad"))
    }

    @Test fun scheduleRequiresDistinctRealTimes() {
        for (value in listOf("", "7:30", "24:00", "12:60", "29:75")) {
            assertNotNull(slotError(value, listOf(value)))
        }
        assertNotNull(slotError("07:00", listOf("07:00", "07:00")))
        for (value in listOf("00:00", "23:59")) assertNull(slotError(value, listOf(value)))
    }

    @Test fun eachStatusHasItsOwnLabel() {
        assertEquals(4, DoseStatus.values().map { it.label() }.distinct().size)
    }

    @Test fun acceptsWholeAffirmations() {
        for (text in listOf("Đúng rồi!", "  đúng  rồi. ", "dung roi", "Xác nhận", "đồng ý")) {
            assertTrue(text, isMedicationConfirmation(text))
        }
    }

    @Test fun rejectsNegationsAndQuestions() {
        for (text in listOf("không đồng ý", "khong dong y", "chưa xác nhận", "đúng rồi?", "dung roi nhung chua uong", "")) {
            assertFalse(text, isMedicationConfirmation(text))
        }
    }

    @Test fun repeatedMedicationNeedsExplicitDoseSelection() {
        val first = MedicationLog("1", "a", "Thuốc A", "07:00")
        val second = first.copy(id = "2", scheduledTime = "17:00")
        assertNull(unconfirmedDoses(listOf(first, second), "Thuốc A").singleOrNull())
        assertEquals(second, unconfirmedDoses(listOf(first.copy(status = DoseStatus.TAKEN), second), "thuốc A").single())
        assertTrue(unconfirmedDoses(listOf(first), "").isEmpty())
    }

    @Test
    fun `caregivers can confirm only doses that are due`() {
        val log = MedicationLog("id", "m", "Amlodipine", "2026-12-29T08:00:00+07:00")
        assertEquals(false, log.isDue(Instant.parse("2026-12-29T00:59:59Z")))
        assertEquals(true, log.isDue(Instant.parse("2026-12-29T01:00:00Z")))
        assertEquals(false, log.copy(scheduledTime = "?").isDue(Instant.now()))
    }

    @Test
    fun `a locked out elder is told to ask the family`() {
        assertEquals(true, verificationProblem(429, pinSet = false)?.contains("người thân"))
        assertEquals(true, verificationProblem(429, pinSet = true)?.contains("mã PIN"))
        assertEquals(null, verificationProblem(500, pinSet = false))
    }
}
