package hk.danie.bpmed.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import hk.danie.bpmed.core.TimeUtils
import hk.danie.bpmed.data.ReminderStore
import hk.danie.bpmed.notify.Notifier
import hk.danie.bpmed.widget.NextDoseWidgetProvider
import java.time.ZoneId

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderIntents.ACTION_TAKEN -> handleTaken(context, intent)
            ReminderIntents.ACTION_SNOOZE -> handleSnooze(context, intent)
            ReminderIntents.ACTION_DOSE,
            ReminderIntents.ACTION_REPEAT,
            ReminderIntents.ACTION_SNOOZE_ALARM -> handleAlarm(context, intent)
        }
    }

    private fun handleTaken(context: Context, intent: Intent) {
        val medId = intent.getStringExtra(ReminderIntents.EXTRA_MED_ID) ?: return
        val time = intent.getStringExtra(ReminderIntents.EXTRA_TIME) ?: return
        val scheduledAt = intent.getLongExtra(ReminderIntents.EXTRA_SCHEDULED_AT, 0L)
        if (scheduledAt <= 0L) return
        val recorded = ReminderEngine.markTaken(context, medId, time, scheduledAt)
        if (recorded) {
            Toast.makeText(context.applicationContext, "已記錄：已食藥", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleSnooze(context: Context, intent: Intent) {
        val medId = intent.getStringExtra(ReminderIntents.EXTRA_MED_ID) ?: return
        val time = intent.getStringExtra(ReminderIntents.EXTRA_TIME) ?: return
        val scheduledAt = intent.getLongExtra(ReminderIntents.EXTRA_SCHEDULED_AT, 0L)
        if (scheduledAt <= 0L) return
        ReminderEngine.snooze(context, medId, time, scheduledAt)
        Toast.makeText(context.applicationContext, "好，10 分鐘後再提你", Toast.LENGTH_SHORT).show()
    }

    private fun handleAlarm(context: Context, intent: Intent) {
        val action = intent.action
        val medId = intent.getStringExtra(ReminderIntents.EXTRA_MED_ID) ?: return
        val time = intent.getStringExtra(ReminderIntents.EXTRA_TIME) ?: return
        val scheduledAt = intent.getLongExtra(ReminderIntents.EXTRA_SCHEDULED_AT, -1L)
        if (scheduledAt <= 0L) return

        val store = ReminderStore(context)
        val scheduler = AlarmScheduler(context)
        val slot = TimeUtils.slotKey(medId, time)
        val doseKey = TimeUtils.doseKey(medId, scheduledAt)
        val med = store.findMedication(medId)
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()

        if (med == null || !med.enabled || time !in med.times) {
            scheduler.cancelSlot(slot)
            store.clearSnooze(doseKey)
            Notifier.cancelDose(context, doseKey)
            return
        }

        val isDose = action == ReminderIntents.ACTION_DOSE
        val isRepeat = action == ReminderIntents.ACTION_REPEAT
        val isSnooze = action == ReminderIntents.ACTION_SNOOZE_ALARM

        if (isDose || isRepeat) {
            if (isDose) {
                val early = now + 1_500L < scheduledAt
                val next = if (early) {
                    scheduledAt
                } else {
                    TimeUtils.nextOccurrence(listOf(time), now, zone)?.second
                }
                if (next != null) {
                    scheduler.scheduleDose(slot, medId, time, next)
                }
                if (early) return
            }

            if (store.takenEntry(medId, scheduledAt) != null) {
                scheduler.cancelRepeat(slot)
                scheduler.cancelSnooze(slot)
                store.clearSnooze(doseKey)
                Notifier.cancelDose(context, doseKey)
                return
            }

            val snoozedUntil = store.snoozes()[doseKey]
            if (snoozedUntil != null && snoozedUntil > now) {
                scheduler.scheduleSnooze(slot, medId, time, scheduledAt, snoozedUntil)
                scheduler.cancelRepeat(slot)
                Notifier.cancelDose(context, doseKey)
                return
            }
            if (snoozedUntil != null) store.clearSnooze(doseKey)

            if (now > scheduledAt + TimeUtils.ALERT_WINDOW_MS) {
                scheduler.cancelRepeat(slot)
                scheduler.cancelSnooze(slot)
                Notifier.cancelDose(context, doseKey)
                NextDoseWidgetProvider.updateAll(context)
                return
            }
        } else if (isSnooze) {
            if (store.takenEntry(medId, scheduledAt) != null) {
                scheduler.cancelSnooze(slot)
                scheduler.cancelRepeat(slot)
                store.clearSnooze(doseKey)
                Notifier.cancelDose(context, doseKey)
                return
            }
            val snoozedUntil = store.snoozes()[doseKey]
            if (snoozedUntil != null && snoozedUntil > now + 1_000L) {
                scheduler.scheduleSnooze(slot, medId, time, scheduledAt, snoozedUntil)
                return
            }
            store.clearSnooze(doseKey)
        }

        Notifier.showDose(context, med, time, scheduledAt)

        val nextRepeat = System.currentTimeMillis() + TimeUtils.REPEAT_INTERVAL_MS
        if (nextRepeat <= scheduledAt + TimeUtils.ALERT_WINDOW_MS) {
            scheduler.scheduleRepeat(slot, medId, time, scheduledAt, nextRepeat)
        } else {
            scheduler.cancelRepeat(slot)
        }
        NextDoseWidgetProvider.updateAll(context)
    }
}
