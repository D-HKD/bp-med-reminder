package hk.danie.bpmed.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import hk.danie.bpmed.ui.MainActivity

class AlarmScheduler(context: Context) {
    private val appContext = context.applicationContext
    private val alarmManager: AlarmManager = appContext.getSystemService(AlarmManager::class.java)
    private val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun intentFor(action: String, scheme: String, slot: String): Intent =
        Intent(appContext, AlarmReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("bpmed://$scheme/${Uri.encode(slot)}")
        }

    fun scheduleDose(slot: String, medId: String, time: String, scheduledAt: Long) {
        schedule(
            ReminderIntents.ACTION_DOSE, "dose", slot,
            medId, time, scheduledAt, scheduledAt
        )
    }

    fun scheduleRepeat(slot: String, medId: String, time: String, scheduledAt: Long, triggerAt: Long) {
        schedule(
            ReminderIntents.ACTION_REPEAT, "repeat", slot,
            medId, time, scheduledAt, triggerAt
        )
    }

    fun scheduleSnooze(slot: String, medId: String, time: String, scheduledAt: Long, triggerAt: Long) {
        schedule(
            ReminderIntents.ACTION_SNOOZE_ALARM, "snooze", slot,
            medId, time, scheduledAt, triggerAt
        )
    }

    private fun schedule(
        action: String,
        scheme: String,
        slot: String,
        medId: String,
        time: String,
        scheduledAt: Long,
        triggerAt: Long
    ) {
        val intent = intentFor(action, scheme, slot).apply {
            putExtra(ReminderIntents.EXTRA_MED_ID, medId)
            putExtra(ReminderIntents.EXTRA_TIME, time)
            putExtra(ReminderIntents.EXTRA_SCHEDULED_AT, scheduledAt)
        }
        val pending = PendingIntent.getBroadcast(appContext, 0, intent, piFlags)
        val showIntent = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            ),
            piFlags
        )
        try {
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showIntent), pending)
        } catch (_: SecurityException) {
            // Exact alarms are unavailable; this inexact variant still wakes the device.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
    }

    fun cancelDose(slot: String) = cancel(ReminderIntents.ACTION_DOSE, "dose", slot)

    fun cancelRepeat(slot: String) = cancel(ReminderIntents.ACTION_REPEAT, "repeat", slot)

    fun cancelSnooze(slot: String) = cancel(ReminderIntents.ACTION_SNOOZE_ALARM, "snooze", slot)

    fun cancelSlot(slot: String) {
        cancelDose(slot)
        cancelRepeat(slot)
        cancelSnooze(slot)
    }

    fun cancelSlots(slots: Set<String>) {
        slots.forEach { cancelSlot(it) }
    }

    private fun cancel(action: String, scheme: String, slot: String) {
        val pending = PendingIntent.getBroadcast(
            appContext,
            0,
            intentFor(action, scheme, slot),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(pending)
        pending.cancel()
    }
}
