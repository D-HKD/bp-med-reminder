package hk.danie.bpmed.core

import hk.danie.bpmed.model.DoseStatus
import hk.danie.bpmed.model.HistoryEntry
import hk.danie.bpmed.model.Medication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class ReminderLogicTest {

    private val zone: ZoneId = ZoneId.of("Asia/Hong_Kong")

    private fun at(date: String, time: String): Long =
        LocalDateTime.of(LocalDate.parse(date), LocalTime.parse(time))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    @Test
    fun nextOccurrence_movesToNextTimeThenNextDay() {
        val times = listOf("08:00", "20:00")

        assertEquals(
            "08:00" to at("2026-01-15", "08:00"),
            TimeUtils.nextOccurrence(times, at("2026-01-15", "07:00"), zone)
        )
        // Exactly at a scheduled time means that occurrence has passed.
        assertEquals(
            "20:00" to at("2026-01-15", "20:00"),
            TimeUtils.nextOccurrence(times, at("2026-01-15", "08:00"), zone)
        )
        assertEquals(
            "08:00" to at("2026-01-16", "08:00"),
            TimeUtils.nextOccurrence(times, at("2026-01-15", "20:00"), zone)
        )
        assertNull(TimeUtils.nextOccurrence(emptyList(), at("2026-01-15", "07:00"), zone))
    }

    @Test
    fun displayTime_readsLikeCantoneseClockTime() {
        assertEquals("早上 8:00", TimeUtils.displayTime("08:00"))
        assertEquals("中午 12:00", TimeUtils.displayTime("12:00"))
        assertEquals("下午 1:05", TimeUtils.displayTime("13:05"))
        assertEquals("晚上 8:00", TimeUtils.displayTime("20:00"))
        assertEquals("凌晨 12:30", TimeUtils.displayTime("00:30"))
    }

    @Test
    fun statusFor_matchesAlertWindow() {
        val scheduled = at("2026-01-15", "08:00")
        assertEquals(DoseStatus.UPCOMING, TimeUtils.statusFor(scheduled, null, scheduled - 1))
        assertEquals(DoseStatus.DUE, TimeUtils.statusFor(scheduled, null, scheduled))
        assertEquals(
            DoseStatus.DUE,
            TimeUtils.statusFor(scheduled, null, scheduled + TimeUtils.ALERT_WINDOW_MS)
        )
        assertEquals(
            DoseStatus.MISSED,
            TimeUtils.statusFor(scheduled, null, scheduled + TimeUtils.ALERT_WINDOW_MS + 1)
        )
        assertEquals(DoseStatus.TAKEN, TimeUtils.statusFor(scheduled, scheduled + 1_000, scheduled))
    }

    @Test
    fun todayDoses_sortedAndExcludesDisabledMedication() {
        val bloodPressure = Medication(
            id = "bp",
            name = "血壓藥",
            dosage = "1 粒",
            times = listOf("20:00", "08:00")
        )
        val stopped = Medication(
            id = "stop",
            name = "停用藥",
            times = listOf("09:00"),
            enabled = false
        )
        val now = at("2026-01-15", "09:00")
        val history = listOf(
            HistoryEntry(
                medId = "bp",
                medName = "血壓藥",
                dosage = "1 粒",
                time = "08:00",
                scheduledAt = at("2026-01-15", "08:00"),
                takenAt = at("2026-01-15", "08:05")
            )
        )

        val doses = ScheduleLogic.todayDoses(
            listOf(bloodPressure, stopped), history, now, zone
        )

        assertEquals(2, doses.size)
        assertEquals("08:00", doses[0].time)
        assertEquals(DoseStatus.TAKEN, doses[0].status)
        assertEquals("20:00", doses[1].time)
        assertEquals(DoseStatus.UPCOMING, doses[1].status)
    }

    @Test
    fun pendingDueAndNextDose_areIndependent() {
        val med = Medication(
            id = "bp",
            name = "血壓藥",
            times = listOf("08:00", "20:00")
        )
        val now = at("2026-01-15", "09:00")

        assertEquals("08:00", ScheduleLogic.pendingDue(listOf(med), emptyList(), now, zone)?.time)
        assertEquals("20:00", ScheduleLogic.nextDose(listOf(med), now, zone)?.time)

        val taken = listOf(
            HistoryEntry(
                medId = "bp",
                medName = "血壓藥",
                dosage = "",
                time = "08:00",
                scheduledAt = at("2026-01-15", "08:00"),
                takenAt = at("2026-01-15", "08:02")
            )
        )
        assertNull(ScheduleLogic.pendingDue(listOf(med), taken, now, zone))
        assertEquals("20:00", ScheduleLogic.nextDose(listOf(med), now, zone)?.time)
    }

    @Test
    fun doseCodec_roundTripsAndSurvivesBadInput() {
        val med = Medication(
            id = "id-1",
            name = "血壓藥",
            dosage = "1 粒",
            note = "飯後食",
            times = listOf("20:00", "08:00"),
            enabled = false
        )
        val decodedMed = DoseCodec.decodeMedications(DoseCodec.encodeMedications(listOf(med)))
        assertEquals(listOf(med.copy(times = listOf("08:00", "20:00"))), decodedMed)
        assertTrue(DoseCodec.decodeMedications("not json").isEmpty())

        val entry = HistoryEntry(
            medId = "id-1",
            medName = "血壓藥",
            dosage = "1 粒",
            time = "08:00",
            scheduledAt = at("2026-01-15", "08:00"),
            takenAt = at("2026-01-15", "08:05")
        )
        assertEquals(
            listOf(entry),
            DoseCodec.decodeHistory(DoseCodec.encodeHistory(listOf(entry)))
        )
        assertTrue(DoseCodec.decodeHistory("{}").isEmpty())

        val snoozes = mapOf("id-1@123" to 456L)
        assertEquals(snoozes, DoseCodec.decodeSnoozes(DoseCodec.encodeSnoozes(snoozes)))
    }

    @Test
    fun historyPrune_dropsOldAndDuplicateEntries() {
        val now = at("2026-01-15", "12:00")
        val dayMs = 24 * 60 * 60 * 1000L
        val old = HistoryEntry(
            medId = "bp",
            medName = "血壓藥",
            dosage = "1 粒",
            time = "08:00",
            scheduledAt = now - 200 * dayMs,
            takenAt = now - 200 * dayMs
        )
        val scheduledAt = at("2026-01-15", "08:00")
        val first = HistoryEntry("bp", "血壓藥", "1 粒", "08:00", scheduledAt, now - 2 * 60 * 60 * 1000L)
        val second = HistoryEntry("bp", "血壓藥", "1 粒", "08:00", scheduledAt, now - 60 * 60 * 1000L)

        val pruned = HistoryLogic.prune(listOf(old, first, second), now)

        assertEquals(1, pruned.size)
        assertEquals(second.takenAt, pruned.single().takenAt)
    }

    @Test
    fun countdown_usesHoursAndMinutes() {
        val now = at("2026-01-15", "08:00")
        assertEquals("仲有 2 小時 5 分", TimeUtils.countdown(now + 125 * 60_000L, now))
        assertEquals("仲有 1 小時", TimeUtils.countdown(now + 60 * 60_000L, now))
        assertEquals("而家", TimeUtils.countdown(now, now))
    }

    @Test
    fun backupCodec_roundTripsAndAcceptsWebShape() {
        val med = Medication(
            id = "id-1",
            name = "血壓藥",
            dosage = "1 粒",
            note = "飯後食",
            times = listOf("20:00", "08:00"),
            enabled = false
        )
        val entry = HistoryEntry(
            medId = "id-1",
            medName = "血壓藥",
            dosage = "1 粒",
            time = "08:00",
            scheduledAt = at("2026-01-15", "08:00"),
            takenAt = at("2026-01-15", "08:05")
        )

        val encoded = BackupCodec.encode(
            medications = listOf(med),
            history = listOf(entry),
            largeText = true,
            voiceEnabled = false
        )
        val decoded = BackupCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(listOf(med.copy(times = listOf("08:00", "20:00"))), decoded!!.medications)
        assertEquals(listOf(entry), decoded.history)
        assertEquals(true, decoded.largeText)
        assertEquals(false, decoded.voiceEnabled)

        val webShape = """
            {
              "app": "bp-med-reminder-web",
              "version": 1,
              "medications": [
                {"id": "web-1", "name": "血壓藥", "times": ["08:00"], "enabled": true}
              ],
              "history": []
            }
        """.trimIndent()
        val webDecoded = BackupCodec.decode(webShape)
        assertNotNull(webDecoded)
        assertEquals("血壓藥", webDecoded!!.medications.single().name)
        assertNull(webDecoded.largeText)
        assertNull(webDecoded.voiceEnabled)

        assertNull(BackupCodec.decode("not json"))
        assertNull(BackupCodec.decode("""{"medications":[]}"""))
    }

    @Test
    fun widgetSnapshot_showsDueAndUpcomingStates() {
        val med = Medication(
            id = "bp",
            name = "血壓藥",
            dosage = "1 粒",
            times = listOf("08:00", "20:00")
        )

        val upcoming = NextDoseWidgetLogic.snapshot(
            listOf(med),
            emptyList(),
            at("2026-01-15", "07:00"),
            zone
        )
        assertEquals(NextDoseWidgetState.Mode.UPCOMING, upcoming.mode)
        assertFalse(upcoming.canTake)
        assertEquals("下次食藥", upcoming.headline)
        assertEquals("今日 早上 8:00", upcoming.timeText)
        assertEquals("血壓藥 · 1 粒", upcoming.medText)

        val due = NextDoseWidgetLogic.snapshot(
            listOf(med),
            emptyList(),
            at("2026-01-15", "09:00"),
            zone
        )
        assertEquals(NextDoseWidgetState.Mode.DUE, due.mode)
        assertTrue(due.canTake)
        assertEquals("而家要食藥", due.headline)
        assertEquals("早上 8:00", due.timeText)
        assertEquals("bp", due.medId)

        val none = NextDoseWidgetLogic.snapshot(emptyList(), emptyList(), at("2026-01-15", "09:00"), zone)
        assertEquals(NextDoseWidgetState.Mode.NONE, none.mode)
        assertEquals("未設定", none.headline)
        assertFalse(none.canTake)
    }
}
