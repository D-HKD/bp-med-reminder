package hk.danie.bpmed.core

import hk.danie.bpmed.model.DoseStatus
import hk.danie.bpmed.model.HistoryEntry
import hk.danie.bpmed.model.Medication
import java.time.Instant
import java.time.ZoneId

data class PlannedDose(
    val medication: Medication,
    val time: String,
    val scheduledAt: Long
)

data class DoseView(
    val medication: Medication,
    val time: String,
    val scheduledAt: Long,
    val takenAt: Long?,
    val status: DoseStatus
)

object ScheduleLogic {

    fun enabledMedications(medications: List<Medication>): List<Medication> =
        medications.filter { it.enabled && it.times.isNotEmpty() }

    private fun takenMap(history: List<HistoryEntry>): Map<String, HistoryEntry> =
        history.associateBy { TimeUtils.doseKey(it.medId, it.scheduledAt) }

    fun todayDoses(
        medications: List<Medication>,
        history: List<HistoryEntry>,
        now: Long,
        zone: ZoneId
    ): List<DoseView> {
        val taken = takenMap(history)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return enabledMedications(medications)
            .flatMap { med ->
                med.times.mapNotNull { rawTime ->
                    val time = runCatching { TimeUtils.normalizeTime(rawTime) }.getOrNull()
                        ?: return@mapNotNull null
                    val scheduledAt = runCatching { TimeUtils.scheduledAtOn(today, time, zone) }.getOrNull()
                        ?: return@mapNotNull null
                    val entry = taken[TimeUtils.doseKey(med.id, scheduledAt)]
                    DoseView(
                        medication = med,
                        time = time,
                        scheduledAt = scheduledAt,
                        takenAt = entry?.takenAt,
                        status = TimeUtils.statusFor(scheduledAt, entry?.takenAt, now)
                    )
                }
            }
            .distinctBy { it.medication.id to it.scheduledAt }
            .sortedWith(compareBy<DoseView> { it.scheduledAt }.thenBy { it.medication.name })
    }

    fun nextDose(
        medications: List<Medication>,
        now: Long,
        zone: ZoneId
    ): PlannedDose? = enabledMedications(medications)
        .mapNotNull { med ->
            TimeUtils.nextOccurrence(med.times, now, zone)?.let { (time, at) ->
                PlannedDose(med, time, at)
            }
        }
        .minByOrNull { it.scheduledAt }

    /**
     * A dose that is currently inside its alert window and has not been acknowledged.
     * Yesterday is included so a dose just before midnight is still surfaced after midnight.
     */
    fun pendingDue(
        medications: List<Medication>,
        history: List<HistoryEntry>,
        now: Long,
        zone: ZoneId
    ): DoseView? {
        val taken = takenMap(history)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val dates = listOf(today.minusDays(1), today)
        return enabledMedications(medications)
            .flatMap { med ->
                val times = med.times.mapNotNull { runCatching { TimeUtils.normalizeTime(it) }.getOrNull() }
                    .distinct()
                dates.flatMap { date ->
                    times.mapNotNull { time ->
                        val scheduledAt = runCatching { TimeUtils.scheduledAtOn(date, time, zone) }.getOrNull()
                            ?: return@mapNotNull null
                        val entry = taken[TimeUtils.doseKey(med.id, scheduledAt)]
                        val status = TimeUtils.statusFor(scheduledAt, entry?.takenAt, now)
                        if (entry == null && status == DoseStatus.DUE) {
                            DoseView(med, time, scheduledAt, null, status)
                        } else {
                            null
                        }
                    }
                }
            }
            .minByOrNull { it.scheduledAt }
    }
}
