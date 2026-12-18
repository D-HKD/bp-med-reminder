package hk.danie.bpmed.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import hk.danie.bpmed.R
import hk.danie.bpmed.core.BackupCodec
import hk.danie.bpmed.data.ReminderStore
import hk.danie.bpmed.data.SettingsStore
import hk.danie.bpmed.databinding.ActivitySettingsBinding
import hk.danie.bpmed.reminder.ReminderEngine
import hk.danie.bpmed.widget.NextDoseWidgetProvider
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class SettingsActivity : BaseActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var settings: SettingsStore

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) exportBackup(uri)
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importBackup(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        settings = SettingsStore(this)

        binding.btnBack.setOnClickListener { finish() }

        binding.switchLargeText.isChecked = settings.largeText
        binding.switchLargeText.setOnCheckedChangeListener { _, checked ->
            if (settings.largeText != checked) {
                settings.largeText = checked
                recreate()
            }
        }

        binding.switchVoice.isChecked = settings.voiceEnabled
        binding.switchVoice.setOnCheckedChangeListener { _, checked ->
            settings.voiceEnabled = checked
        }

        binding.btnExportBackup.setOnClickListener {
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
            exportLauncher.launch("bp-med-reminder-android-backup-$stamp.json")
        }
        binding.btnImportBackup.setOnClickListener {
            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
        binding.btnPinWidget.setOnClickListener { pinWidget() }
    }

    private fun pinWidget() {
        try {
            val manager = AppWidgetManager.getInstance(this)
            val launched = manager.requestPinAppWidget(
                ComponentName(this, NextDoseWidgetProvider::class.java),
                null,
                null
            )
            if (launched) {
                Toast.makeText(this, "請喺主畫面揀位置", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, R.string.settings_widget_help, Toast.LENGTH_LONG).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, R.string.settings_widget_help, Toast.LENGTH_LONG).show()
        }
    }

    private fun exportBackup(uri: Uri) {
        try {
            val store = ReminderStore(this)
            store.pruneHistory()
            val json = BackupCodec.encode(
                medications = store.medications(),
                history = store.history(),
                largeText = settings.largeText,
                voiceEnabled = settings.voiceEnabled
            )
            val stream = contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Cannot open backup file")
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(json) }
            Toast.makeText(this, "備份已匯出", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "匯出備份失敗", Toast.LENGTH_LONG).show()
        }
    }

    private fun importBackup(uri: Uri) {
        val text = try {
            contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
        } catch (_: Exception) {
            null
        }
        if (text.isNullOrBlank()) {
            Toast.makeText(this, "讀取備份檔失敗", Toast.LENGTH_LONG).show()
            return
        }
        val backup = BackupCodec.decode(text)
        if (backup == null) {
            Toast.makeText(this, "備份檔格式唔啱", Toast.LENGTH_LONG).show()
            return
        }

        val settingsLine = if (backup.largeText != null || backup.voiceEnabled != null) {
            "\n顯示同語音設定亦會按備份更新。"
        } else {
            ""
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("匯入備份")
            .setMessage(
                "會用備份入面嘅 ${backup.medications.size} 種藥物同 ${backup.history.size} 條記錄，" +
                    "取代目前嘅藥物同記錄。$settingsLine\n\n確定匯入？"
            )
            .setNegativeButton("取消", null)
            .setPositiveButton("匯入") { _, _ -> applyBackup(backup) }
            .show()
    }

    private fun applyBackup(backup: BackupCodec.Backup) {
        val oldLargeText = settings.largeText
        val store = ReminderStore(this)
        store.saveMedications(backup.medications)
        store.saveHistory(backup.history)
        store.saveSnoozes(emptyMap())
        backup.largeText?.let { settings.largeText = it }
        backup.voiceEnabled?.let { settings.voiceEnabled = it }
        ReminderEngine.rebuildAll(this)
        Toast.makeText(this, "已匯入備份", Toast.LENGTH_SHORT).show()
        if (settings.largeText != oldLargeText) {
            recreate()
        } else {
            binding.switchLargeText.isChecked = settings.largeText
            binding.switchVoice.isChecked = settings.voiceEnabled
        }
    }
}
