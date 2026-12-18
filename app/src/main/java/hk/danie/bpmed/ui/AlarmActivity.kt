package hk.danie.bpmed.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import hk.danie.bpmed.R
import hk.danie.bpmed.core.TimeUtils
import hk.danie.bpmed.data.ReminderStore
import hk.danie.bpmed.data.SettingsStore
import hk.danie.bpmed.databinding.ActivityAlarmBinding
import hk.danie.bpmed.reminder.ReminderEngine
import hk.danie.bpmed.reminder.ReminderIntents
import hk.danie.bpmed.voice.VoiceReminder

class AlarmActivity : BaseActivity() {

    private lateinit var binding: ActivityAlarmBinding
    private var currentMedId: String? = null
    private var currentMedName: String? = null
    private var currentMedDosage: String? = null
    private var currentTime: String? = null
    private var currentScheduledAt: Long = 0L
    private var currentDoseKey: String? = null
    private var spokenDoseKey: String? = null
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var voice: VoiceReminder? = null
    private var receiverRegistered = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ReminderIntents.ACTION_STATE_CHANGED) return
            val key = intent.getStringExtra(ReminderIntents.EXTRA_DOSE_KEY)
            if (key == null || key == currentDoseKey) finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAlarmBinding.inflate(layoutInflater)
        setContentView(binding.root)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        if (!loadFromIntent(intent)) {
            finish()
            return
        }

        binding.btnTaken.setOnClickListener {
            val medId = currentMedId ?: return@setOnClickListener
            val time = currentTime ?: return@setOnClickListener
            val recorded = ReminderEngine.markTaken(this, medId, time, currentScheduledAt)
            if (recorded) {
                Toast.makeText(this, R.string.alarm_taken_recorded, Toast.LENGTH_SHORT).show()
            }
            finish()
        }
        binding.btnSnooze.setOnClickListener {
            val medId = currentMedId ?: return@setOnClickListener
            val time = currentTime ?: return@setOnClickListener
            ReminderEngine.snooze(this, medId, time, currentScheduledAt)
            Toast.makeText(this, "好，10 分鐘後再提你", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        stopAlarm()
        currentMedId = null
        currentMedName = null
        currentMedDosage = null
        currentTime = null
        currentScheduledAt = 0L
        currentDoseKey = null
        spokenDoseKey = null
        if (!loadFromIntent(intent)) {
            finish()
            return
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            startAlarm()
        }
    }

    private fun loadFromIntent(intent: Intent): Boolean {
        val medId = intent.getStringExtra(ReminderIntents.EXTRA_MED_ID) ?: return false
        val time = intent.getStringExtra(ReminderIntents.EXTRA_TIME) ?: return false
        val scheduledAt = intent.getLongExtra(ReminderIntents.EXTRA_SCHEDULED_AT, 0L)
        if (scheduledAt <= 0L) return false

        val store = ReminderStore(this)
        val med = store.findMedication(medId) ?: return false
        if (!med.enabled || time !in med.times) return false
        if (store.takenEntry(medId, scheduledAt) != null) return false

        currentMedId = medId
        currentMedName = med.name
        currentMedDosage = med.dosage
        currentTime = time
        currentScheduledAt = scheduledAt
        currentDoseKey = TimeUtils.doseKey(medId, scheduledAt)

        binding.tvAlarmTime.text = TimeUtils.displayTime(time)
        binding.tvAlarmMed.text = med.name
        binding.tvAlarmDose.text = med.dosage.ifBlank { "請跟醫生指示服用" }
        binding.tvAlarmNote.isVisible = med.note.isNotBlank()
        binding.tvAlarmNote.text = med.note
        return true
    }

    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                stateReceiver,
                IntentFilter(ReminderIntents.ACTION_STATE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
    }

    override fun onResume() {
        super.onResume()
        val medId = currentMedId
        if (medId == null) {
            finish()
            return
        }
        val store = ReminderStore(this)
        if (store.findMedication(medId) == null ||
            store.takenEntry(medId, currentScheduledAt) != null
        ) {
            finish()
            return
        }
        val snoozedUntil = store.snoozes()[TimeUtils.doseKey(medId, currentScheduledAt)]
        if (snoozedUntil != null && snoozedUntil > System.currentTimeMillis()) {
            finish()
            return
        }
        startAlarm()
    }

    override fun onPause() {
        stopAlarm()
        super.onPause()
    }

    override fun onStop() {
        if (receiverRegistered) {
            unregisterReceiver(stateReceiver)
            receiverRegistered = false
        }
        stopAlarm()
        super.onStop()
    }

    override fun onDestroy() {
        stopAlarm()
        voice?.shutdown()
        voice = null
        super.onDestroy()
    }

    private fun startAlarm() {
        if (player == null) {
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            if (soundUri != null) {
                try {
                    player = MediaPlayer().apply {
                        setDataSource(this@AlarmActivity, soundUri)
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        isLooping = true
                        prepare()
                        start()
                    }
                } catch (_: Exception) {
                    player = null
                }
            }
        }
        if (vibrator == null) {
            vibrator = getSystemService(Vibrator::class.java).also { v ->
                try {
                    v.vibrate(
                        VibrationEffect.createWaveform(
                            longArrayOf(0, 700, 400, 700, 400, 1000),
                            0
                        )
                    )
                } catch (_: Exception) {
                    // Vibration is best-effort; the notification and sound still alert.
                }
            }
        }
        announceDose()
    }

    private fun announceDose() {
        if (!SettingsStore(this).voiceEnabled) return
        val doseKey = currentDoseKey ?: return
        if (spokenDoseKey == doseKey) return
        val name = currentMedName ?: return
        spokenDoseKey = doseKey
        val speaker = voice ?: VoiceReminder(this) { speaking ->
            setRingtoneDucked(speaking)
        }.also { voice = it }
        val dose = currentMedDosage.orEmpty()
        val speech = buildString {
            append("食藥時間到了。請食").append(name)
            if (dose.isNotBlank()) append("，").append(dose)
        }
        speaker.speak(speech)
    }

    private fun setRingtoneDucked(ducked: Boolean) {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            try {
                val volume = if (ducked) 0.35f else 1f
                player?.setVolume(volume, volume)
            } catch (_: Exception) {
                // Ignore; the alarm sound still plays.
            }
        }
    }

    private fun stopAlarm() {
        voice?.stop()
        player?.let { p ->
            try {
                p.stop()
            } catch (_: Exception) {
                // Already stopped.
            }
            try {
                p.release()
            } catch (_: Exception) {
                // Nothing else to release.
            }
        }
        player = null
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
            // Ignore.
        }
        vibrator = null
    }
}
