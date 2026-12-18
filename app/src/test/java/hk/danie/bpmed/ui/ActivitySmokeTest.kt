package hk.danie.bpmed.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import hk.danie.bpmed.R
import hk.danie.bpmed.core.TimeUtils
import hk.danie.bpmed.data.ReminderStore
import hk.danie.bpmed.data.SettingsStore
import hk.danie.bpmed.model.Medication
import hk.danie.bpmed.notify.Notifier
import hk.danie.bpmed.reminder.AlarmReceiver
import hk.danie.bpmed.reminder.ReminderEngine
import hk.danie.bpmed.reminder.ReminderIntents
import hk.danie.bpmed.widget.NextDoseWidgetProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.time.Instant
import java.time.ZoneId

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
        context.getSharedPreferences("bp_reminder_settings", Context.MODE_PRIVATE)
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

    @Test
    fun editMedication_quickTimeChipAddsAndDeduplicates() {
        val editor = Robolectric.buildActivity(EditMedicationActivity::class.java).setup().get()
        val timesContainer = editor.findViewById<LinearLayout>(R.id.timesContainer)
        assertEquals(1, timesContainer.childCount)

        val evening = editor.findViewById<Chip>(R.id.chipTimeEvening)
        evening.performClick()
        assertEquals(2, timesContainer.childCount)

        evening.performClick()
        assertEquals(2, timesContainer.childCount)

        editor.findViewById<TextInputEditText>(R.id.etName).setText("血壓藥")
        editor.findViewById<MaterialButton>(R.id.btnSave).performClick()
        val saved = ReminderStore(editor).medications().single()
        assertEquals(listOf("08:00", "20:00"), saved.times)
    }

    @Test
    fun settingsActivity_voiceIsOnByDefaultAndCanBeTurnedOff() {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val large = activity.findViewById<MaterialSwitch>(R.id.switchLargeText)
        val voice = activity.findViewById<MaterialSwitch>(R.id.switchVoice)

        assertFalse(large.isChecked)
        assertTrue(voice.isChecked)

        voice.isChecked = false
        assertFalse(SettingsStore(context).voiceEnabled)
    }

    @Test
    fun largeTextMode_scalesActivityText() {
        val baseScale = context.resources.configuration.fontScale
        SettingsStore(context).largeText = true

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        assertEquals(
            baseScale * BaseActivity.LARGE_TEXT_SCALE,
            activity.resources.configuration.fontScale,
            0.01f
        )
    }

    @Test
    fun undoMarkedTaken_removesTheHistoryEntry() {
        val store = ReminderStore(context)
        val med = Medication(id = "bp-undo", name = "血壓藥", times = listOf("08:00"))
        store.addMedication(med)
        val scheduledAt = System.currentTimeMillis() - 60_000L

        ReminderEngine.markTaken(context, med.id, "08:00", scheduledAt)
        val entry = store.takenEntry(med.id, scheduledAt)
        assertNotNull(entry)

        assertTrue(ReminderEngine.undoMarkedTaken(context, entry!!))
        assertNull(store.takenEntry(med.id, scheduledAt))
    }

    @Test
    fun nextDoseWidgetLayout_inflates() {
        val view = LayoutInflater.from(context).inflate(R.layout.widget_next_dose, null)
        assertNotNull(view.findViewById(R.id.widgetTime))
        assertNotNull(view.findViewById(R.id.widgetMed))
        assertNotNull(view.findViewById(R.id.widgetTaken))
    }

    @Test
    fun alarmActivity_doesNotCreateVoiceWhenDisabled() {
        ShadowTextToSpeech.reset()
        SettingsStore(context).voiceEnabled = false
        val med = Medication(id = "bp-voice-off", name = "血壓藥", dosage = "1 粒", times = listOf("08:00"))
        ReminderStore(context).addMedication(med)
        val scheduledAt = System.currentTimeMillis()
        val intent = Intent(context, AlarmActivity::class.java).apply {
            putExtra(ReminderIntents.EXTRA_MED_ID, med.id)
            putExtra(ReminderIntents.EXTRA_TIME, "08:00")
            putExtra(ReminderIntents.EXTRA_SCHEDULED_AT, scheduledAt)
        }

        Robolectric.buildActivity(AlarmActivity::class.java, intent).setup().get()

        assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
    }

    @Test
    fun nextDoseWidget_showsDueDoseAndEnablesTakenButton() {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val doseTime = TimeUtils.formatTime(
            Instant.ofEpochMilli(now - 60_000L).atZone(zone).toLocalTime()
        )
        ReminderStore(context).addMedication(
            Medication(id = "widget-bp", name = "血壓藥", dosage = "1 粒", times = listOf(doseTime))
        )

        val manager = AppWidgetManager.getInstance(context)
        val shadowManager = shadowOf(manager)
        val widgetId = shadowManager.createWidget(
            NextDoseWidgetProvider::class.java,
            R.layout.widget_next_dose
        )
        NextDoseWidgetProvider.updateAll(context)

        val view = shadowManager.getViewFor(widgetId)
        assertNotNull(view)
        val headline = view.findViewById<TextView>(R.id.widgetHeadline).text.toString()
        val time = view.findViewById<TextView>(R.id.widgetTime).text.toString()
        val med = view.findViewById<TextView>(R.id.widgetMed).text.toString()
        val button = view.findViewById<Button>(R.id.widgetTaken)

        assertEquals("而家要食藥", headline)
        assertEquals(TimeUtils.displayTime(doseTime), time)
        assertEquals("血壓藥 · 1 粒", med)
        assertEquals("已食藥", button.text.toString())
        assertTrue(button.isEnabled)
    }

    @Test
    fun widgetTakenAction_recordsTheDueDose() {
        val now = System.currentTimeMillis()
        val scheduledAt = now - 60_000L
        val doseTime = TimeUtils.formatTime(
            Instant.ofEpochMilli(scheduledAt).atZone(ZoneId.systemDefault()).toLocalTime()
        )
        val store = ReminderStore(context)
        val med = Medication(
            id = "widget-action",
            name = "血壓藥",
            dosage = "1 粒",
            times = listOf(doseTime)
        )
        store.addMedication(med)

        val intent = Intent(context, NextDoseWidgetProvider::class.java).apply {
            action = NextDoseWidgetProvider.ACTION_WIDGET_TAKEN
            putExtra("widget_med_id", med.id)
            putExtra("widget_time", doseTime)
            putExtra("widget_scheduled_at", scheduledAt)
        }
        NextDoseWidgetProvider().onReceive(context, intent)

        val entry = store.takenEntry(med.id, scheduledAt)
        assertNotNull(entry)
        assertEquals("血壓藥", entry!!.medName)
    }
}
