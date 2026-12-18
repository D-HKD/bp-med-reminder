package hk.danie.bpmed.core

import hk.danie.bpmed.model.HistoryEntry
import hk.danie.bpmed.model.Medication
import java.time.ZoneId

data class NextDoseWidgetState(
    val mode: Mode,
    val headline: String,
    val timeText: String,
    val medText: String,
    val canTake: Boolean,
    val medId: String? = null,
    val doseTime: String? = null,
    val scheduledAt: Long? = null
) {
    enum class Mode { NONE, UPCOMING, DUE }
}

/**
 * Pure state calculation for the home-screen widget. Keeping this separate
 * from RemoteViews makes the "next dose / can take now" rules testable.
 */
object NextDoseWidgetLogic {

    fun snapshot(
        medications: List<Medication>,
        history: List<HistoryEntry>,
        now: Long,
        zone: ZoneId
    ): NextDoseWidgetState {
        val pending = ScheduleLogic.pendingDue(medications, history, now, zone)
        if (pending != null) {
            return NextDoseWidgetState(
                mode = NextDoseWidgetState.Mode.DUE,
                headline = "而家要食藥",
                timeText = TimeUtils.displayTime(pending.time),
                medText = medicationLine(pending.medication),
                canTake = true,
                medId = pending.medication.id,
                doseTime = pending.time,
                scheduledAt = pending.scheduledAt
            )
        }

        val next = ScheduleLogic.nextDose(medications, now, zone)
        if (next != null) {
            return NextDoseWidgetState(
                mode = NextDoseWidgetState.Mode.UPCOMING,
                headline = "下次食藥",
                timeText = TimeUtils.displayTimeDay(next.scheduledAt, now, zone),
                medText = medicationLine(next.medication),
                canTake = false,
                medId = next.medication.id,
                doseTime = next.time,
                scheduledAt = next.scheduledAt
            )
        }

        val detail = if (medications.isEmpty()) {
            "撳一下打開 app 新增藥物"
        } else {
            "冇啟用中嘅藥物提醒"
        }
        return NextDoseWidgetState(
            mode = NextDoseWidgetState.Mode.NONE,
            headline = "未設定",
            timeText = "",
            medText = detail,
            canTake = false
        )
    }

    private fun medicationLine(medication: Medication): String = buildString {
        append(medication.name)
        if (medication.dosage.isNotBlank()) append(" · ").append(medication.dosage)
    }
}
