package hk.danie.bpmed.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import hk.danie.bpmed.R
import hk.danie.bpmed.core.TimeUtils
import hk.danie.bpmed.model.Medication
import hk.danie.bpmed.reminder.AlarmReceiver
import hk.danie.bpmed.reminder.ReminderIntents
import hk.danie.bpmed.ui.AlarmActivity

object Notifier {
    const val CHANNEL_ID = "med_reminders"
    private const val TEST_NOTIFICATION_ID = 31415926
    private const val PI_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "食藥提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "定時提醒食血壓藥"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 700, 400, 700, 400, 1000)
            enableLights(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            if (soundUri != null) {
                setSound(
                    soundUri,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }
        }
        manager.createNotificationChannel(channel)
    }

    fun notificationId(doseKey: String): Int = doseKey.hashCode()

    fun showDose(context: Context, medication: Medication, time: String, scheduledAt: Long) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val doseKey = TimeUtils.doseKey(medication.id, scheduledAt)
        val id = notificationId(doseKey)

        val alarmIntent = Intent(context, AlarmActivity::class.java).apply {
            putExtra(ReminderIntents.EXTRA_MED_ID, medication.id)
            putExtra(ReminderIntents.EXTRA_TIME, time)
            putExtra(ReminderIntents.EXTRA_SCHEDULED_AT, scheduledAt)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        val fullScreenPi = PendingIntent.getActivity(context, id, alarmIntent, PI_FLAGS)
        val contentPi = PendingIntent.getActivity(context, id, alarmIntent, PI_FLAGS)

        val takenPi = PendingIntent.getBroadcast(
            context, id,
            actionIntent(context, ReminderIntents.ACTION_TAKEN, medication.id, time, scheduledAt),
            PI_FLAGS
        )
        val snoozePi = PendingIntent.getBroadcast(
            context, id,
            actionIntent(context, ReminderIntents.ACTION_SNOOZE, medication.id, time, scheduledAt),
            PI_FLAGS
        )

        val doseLine = buildString {
            append(medication.name)
            if (medication.dosage.isNotBlank()) {
                append(" · ").append(medication.dosage)
            }
        }
        val bigText = buildString {
            append(doseLine)
            append("\n原定時間：").append(TimeUtils.displayTime(time))
            if (medication.note.isNotBlank()) {
                append("\n備註：").append(medication.note)
            }
            append("\n\n食完之後撳「已食藥」。")
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("食藥時間到了")
            .setContentText(doseLine)
            .setSubText("原定 " + TimeUtils.displayTime(time))
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(false)
            .setShowWhen(false)
            .setColor(ContextCompat.getColor(context, R.color.teal_700))
            .setContentIntent(contentPi)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(NotificationCompat.Action(0, "已食藥", takenPi))
            .addAction(NotificationCompat.Action(0, "遲 10 分鐘", snoozePi))

        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (_: SecurityException) {
            // Notification permission was revoked between the check and notify().
        }
    }

    fun cancelDose(context: Context, doseKey: String) {
        try {
            NotificationManagerCompat.from(context).cancel(notificationId(doseKey))
        } catch (_: SecurityException) {
            // Nothing to cancel when notification access is unavailable.
        }
    }

    fun cancelAll(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancelAll()
        } catch (_: SecurityException) {
            // Ignore.
        }
    }

    fun testNotification(context: Context): Boolean {
        val managerCompat = NotificationManagerCompat.from(context)
        if (!managerCompat.areNotificationsEnabled()) return false
        val channel = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(CHANNEL_ID)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) return false

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("測試通知：提醒功能正常")
            .setContentText("如果你見到呢個通知，代表食藥提醒嘅通知已經設定好。")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "如果你見到呢個通知，代表食藥提醒嘅通知已經設定好。\n\n" +
                        "真正提醒嗰陣，會有大字畫面、提示聲同「已食藥」掣。"
                )
            )
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setColor(ContextCompat.getColor(context, R.color.teal_700))
        return try {
            managerCompat.notify(TEST_NOTIFICATION_ID, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun actionIntent(
        context: Context,
        action: String,
        medId: String,
        time: String,
        scheduledAt: Long
    ): Intent = Intent(context, AlarmReceiver::class.java).apply {
        this.action = action
        putExtra(ReminderIntents.EXTRA_MED_ID, medId)
        putExtra(ReminderIntents.EXTRA_TIME, time)
        putExtra(ReminderIntents.EXTRA_SCHEDULED_AT, scheduledAt)
    }
}
