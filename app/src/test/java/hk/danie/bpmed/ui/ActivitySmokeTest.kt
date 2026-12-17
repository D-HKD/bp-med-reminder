package hk.danie.bpmed.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import hk.danie.bpmed.R
import hk.danie.bpmed.data.ReminderStore
import hk.danie.bpmed.model.Medication
import hk.danie.bpmed.notify.Notifier
import hk.danie.bpmed.reminder.AlarmReceiver
import hk.danie.bpmed.reminder.ReminderIntents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ActivitySmokeTest {

    private lateinit var context: Context

    @Before
    fun clearState() {
        context = ApplicationProvider.getApplicationContext()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shadowOf(context as Application)
                .grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
        context.getSharedPreferences("bp_reminder_store", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("bp_ui_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun mainActivity_showsSetupPromptWhenNoMedicationExists() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        assertEquals("未設定", activity.findViewById<TextView>(R.id.tvNextTime).text.toString())
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.tvTodayEmpty).visibility)
        assertEquals(
            0,
            activity.findViewById<LinearLayout>(R.id.medsContainer).childCount
        )
    }

    @Test
    fun editMedication_savesAndMainScreenShowsIt() {
        val editor = Robolectric.buildActivity(EditMedicationActivity::class.java).setup().get()

        editor.findViewById<TextInputEditText>(R.id.etName).setText("血壓藥")
        editor.findViewById<TextInputEditText>(R.id.etDosage).setText("1 粒")
        editor.findViewById<MaterialButton>(R.id.btnSave).performClick()

        assertTrue(editor.isFinishing)
        val saved = ReminderStore(editor).medications()
        assertEquals(1, saved.size)
        assertEquals("血壓藥", saved.single().name)
        assertEquals("1 粒", saved.single().dosage)
        assertEquals(listOf("08:00"), saved.single().times)

        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertNotEquals("未設定", main.findViewById<TextView>(R.id.tvNextTime).text.toString())
        val medsContainer = main.findViewById<LinearLayout>(R.id.medsContainer)
        assertEquals(1, medsContainer.childCount)
        assertEquals(
            "血壓藥",
            medsContainer.getChildAt(0).findViewById<TextView>(R.id.tvMedName).text.toString()
        )
        assertFalse(main.isFinishing)
    }

    @Test
    fun takenNotificationAction_recordsHistory() {
        val store = ReminderStore(context)
        val med = Medication(id = "bp-test", name = "血壓藥", dosage = "1 粒", times = listOf("08:00"))
        store.addMedication(med)
        val scheduledAt = System.currentTimeMillis() - 60_000L

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ReminderIntents.ACTION_TAKEN
            putExtra(ReminderIntents.EXTRA_MED_ID, med.id)
            putExtra(ReminderIntents.EXTRA_TIME, "08:00")
            putExtra(ReminderIntents.EXTRA_SCHEDULED_AT, scheduledAt)
        }
        AlarmReceiver().onReceive(context, intent)

        val entry = store.takenEntry(med.id, scheduledAt)
        assertNotNull(entry)
        assertEquals("血壓藥", entry!!.medName)
        assertEquals("1 粒", entry.dosage)
    }

    @Test
    fun snoozeNotificationAction_persistsSnooze() {
        val store = ReminderStore(context)
        val med = Medication(id = "bp-test", name = "血壓藥", times = listOf("08:00"))
        store.addMedication(med)
        val scheduledAt = System.currentTimeMillis() - 60_000L

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ReminderIntents.ACTION_SNOOZE
            putExtra(ReminderIntents.EXTRA_MED_ID, med.id)
            putExtra(ReminderIntents.EXTRA_TIME, "08:00")
            putExtra(ReminderIntents.EXTRA_SCHEDULED_AT, scheduledAt)
        }
        AlarmReceiver().onReceive(context, intent)

        val key = "${med.id}@$scheduledAt"
        val until = store.snoozes()[key]
        assertNotNull(until)
        assertTrue(until!! > System.currentTimeMillis())
    }

    @Test
    fun notifier_postsDoseNotificationWithTwoActions() {
        val med = Medication(id = "bp-notify", name = "血壓藥", dosage = "1 粒", times = listOf("08:00"))
        val scheduledAt = System.currentTimeMillis() - 60_000L

        Notifier.showDose(context, med, "08:00", scheduledAt)

        val manager = context.getSystemService(NotificationManager::class.java)
        val doseKey = "${med.id}@$scheduledAt"
        val posted = manager.activeNotifications
            .firstOrNull { it.id == doseKey.hashCode() }
            ?.notification
        assertNotNull(posted)
        assertEquals(2, posted!!.actions.size)
        assertEquals("食藥時間到了", posted.extras.getString("android.title"))
        assertEquals(true, posted.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
    }

    @Test
    fun alarmActivity_showsMedicationAndButtons() {
        val store = ReminderStore(context)
        val med = Medication(id = "bp-test", name = "血壓藥", dosage = "1 粒", times = listOf("08:00"))
        store.addMedication(med)
        val scheduledAt = System.currentTimeMillis()

        val intent = Intent(context, AlarmActivity::class.java).apply {
            putExtra(ReminderIntents.EXTRA_MED_ID, med.id)
            putExtra(ReminderIntents.EXTRA_TIME, "08:00")
            putExtra(ReminderIntents.EXTRA_SCHEDULED_AT, scheduledAt)
        }
        val activity = Robolectric.buildActivity(AlarmActivity::class.java, intent).setup().get()

        assertFalse(activity.isFinishing)
        assertEquals("血壓藥", activity.findViewById<TextView>(R.id.tvAlarmMed).text.toString())
        assertEquals("已食藥", activity.findViewById<MaterialButton>(R.id.btnTaken).text.toString())
        assertEquals(
            "遲 10 分鐘再提我",
            activity.findViewById<MaterialButton>(R.id.btnSnooze).text.toString()
        )
    }
}
