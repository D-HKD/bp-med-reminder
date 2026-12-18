package hk.danie.bpmed.reminder

import android.content.Context
import android.content.Intent
import hk.danie.bpmed.core.ScheduleLogic
import hk.danie.bpmed.core.TimeUtils
import hk.danie.bpmed.data.ReminderStore
import hk.danie.bpmed.model.HistoryEntry
import hk.danie.bpmed.notify.Notifier
import hk.danie.bpmed.widget.NextDoseWidgetProvider
import java.time.Instant
import java.time.ZoneId

object ReminderEngine {

    /**
     * Cancels every alarm and notification this app created, then rebuilds the
     * whole schedule from the current list of medications. Also re-posts any
     * reminder that is still inside its alert window. Safe to call after boot,
     * time changes, or medication edits.
     */
    fun rebuildAll(context: Context) {
        val store = ReminderStore(context)
        val scheduler = AlarmScheduler(context)
        scheduler.cancelSlots(store.scheduledSlots())
        Notifier.cancelAll(context)

        val now = System.currentTimeMillis()
        store.pruneSnoozes(now)
        store.pruneHistory()

        val zone = ZoneId.systemDefault()
        val newSlots = mutableSetOf<String>()
        for (med in store.medications()) {
            if (!med.enabled) continue
            val times = med.times
                .mapNotNull { runCatching { TimeUtils.normalizeTime(it) }.getOrNull() }
                .distinct()
            for (time in times) {
                val slot = TimeUtils.slotKey(med.id, time)
                newSlots += slot
                TimeUtils.nextOccurrence(listOf(time), now, zone)?.let { (_, at) ->
                    scheduler.scheduleDose(slot, med.id, time, at)
                }
            }
        }
        store.saveScheduledSlots(newSlots)
        restorePending(context)
        NextDoseWidgetProvider.updateAll(context)
    }

    /** Re-posts reminders for today's (and just-past-midnight) unacknowledged doses. */
    fun restorePending(context: Context) {
        val store = ReminderStore(context)
        val scheduler = AlarmScheduler(context)
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val takenKeys = store.history()
            .map { TimeUtils.doseKey(it.medId, it.scheduledAt) }
            .toSet()
        val snoozes = store.snoozes()

        for (med in ScheduleLogic.enabledMedications(store.medications())) {
            val times = med.times
                .mapNotNull { runCatching { TimeUtils.normalizeTime(it) }.getOrNull() }
                .distinct()
            for (time in times) {
                val slot = TimeUtils.slotKey(med.id, time)
                for (date in listOf(today.minusDays(1), today)) {
                    val scheduledAt = runCatching {
                        TimeUtils.scheduledAtOn(date, time, zone)
                    }.getOrNull() ?: continue
                    if (now < scheduledAt || now > scheduledAt + TimeUtils.ALERT_WINDOW_MS) continue
                    val doseKey = TimeUtils.doseKey(med.id, scheduledAt)
                    if (doseKey in takenKeys) continue

                    val snoozedUntil = snoozes[doseKey]
                    if (snoozedUntil != null && snoozedUntil > now) {
                        scheduler.scheduleSnooze(slot, med.id, time, scheduledAt, snoozedUntil)
                        continue
                    }
                    if (snoozedUntil != null) store.clearSnooze(doseKey)

                    Notifier.showDose(context, med, time, scheduledAt)
                    val nextRepeat = now + TimeUtils.REPEAT_INTERVAL_MS
                    if (nextRepeat <= scheduledAt + TimeUtils.ALERT_WINDOW_MS) {
                        scheduler.scheduleRepeat(slot, med.id, time, scheduledAt, nextRepeat)
                    }
                }
            }
        }
    }

    /**
     * Records that a dose was taken, clears its notification/repeat alarms and
     * arms the next regular occurrence.
     *
     * @return true if a new history entry was written.
     */
    fun markTaken(context: Context, medId: String, time: String, scheduledAt: Long): Boolean {
        val store = ReminderStore(context)
        val scheduler = AlarmScheduler(context)
        val slot = TimeUtils.slotKey(medId, time)
        val doseKey = TimeUtils.doseKey(medId, scheduledAt)

        scheduler.cancelRepeat(slot)
        scheduler.cancelSnooze(slot)
        store.clearSnooze(doseKey)
        Notifier.cancelDose(context, doseKey)

        val med = store.findMedication(medId)
        var recorded = false
        if (med != null) {
            recorded = store.addHistory(
                HistoryEntry(
                    medId = medId,
                    medName = med.name,
                    dosage = med.dosage,
                    time = time,
                    scheduledAt = scheduledAt,
                    takenAt = System.currentTimeMillis()
                )
            )
            if (med.enabled && time in med.times) {
                scheduleNextFor(context, medId, time)
            } else {
                scheduler.cancelDose(slot)
            }
        } else {
            scheduler.cancelDose(slot)
        }

        broadcastState(context, doseKey)
        NextDoseWidgetProvider.updateAll(context)
        return recorded
    }

    /**
     * Undoes a previous "taken" action and restores the due reminder if the
     * dose is still inside its alert window.
     */
    fun undoMarkedTaken(context: Context, entry: HistoryEntry): Boolean {
        val store = ReminderStore(context)
        if (!store.removeHistory(entry.medId, entry.scheduledAt, entry.takenAt)) return false
        rebuildAll(context)
        broadcastState(context, TimeUtils.doseKey(entry.medId, entry.scheduledAt))
        return true
    }

    /** Postpones the current reminder by ten minutes. */
    fun snooze(context: Context, medId: String, time: String, scheduledAt: Long) {
        val store = ReminderStore(context)
        val scheduler = AlarmScheduler(context)
        val slot = TimeUtils.slotKey(medId, time)
        val doseKey = TimeUtils.doseKey(medId, scheduledAt)
        val med = store.findMedication(medId)

        scheduler.cancelRepeat(slot)
        if (med == null || !med.enabled || time !in med.times ||
            store.takenEntry(medId, scheduledAt) != null
        ) {
            scheduler.cancelSnooze(slot)
            store.clearSnooze(doseKey)
            Notifier.cancelDose(context, doseKey)
            return
        }

        val until = System.currentTimeMillis() + TimeUtils.SNOOZE_MS
        store.setSnooze(doseKey, until)
        scheduler.scheduleSnooze(slot, medId, time, scheduledAt, until)
        Notifier.cancelDose(context, doseKey)
        broadcastState(context, doseKey)
        NextDoseWidgetProvider.updateAll(context)
    }

    private fun scheduleNextFor(context: Context, medId: String, time: String) {
        val med = ReminderStore(context).findMedication(medId) ?: return
        if (!med.enabled || time !in med.times) return
        val next = TimeUtils.nextOccurrence(
            listOf(time),
            System.currentTimeMillis(),
            ZoneId.systemDefault()
        ) ?: return
        AlarmScheduler(context).scheduleDose(
            TimeUtils.slotKey(medId, time),
            medId,
            time,
            next.second
        )
    }

    private fun broadcastState(context: Context, doseKey: String) {
        val intent = Intent(ReminderIntents.ACTION_STATE_CHANGED)
            .setPackage(context.packageName)
            .putExtra(ReminderIntents.EXTRA_DOSE_KEY, doseKey)
        context.sendBroadcast(intent)
    }
}
