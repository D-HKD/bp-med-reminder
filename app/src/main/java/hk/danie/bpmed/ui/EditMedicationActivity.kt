package hk.danie.bpmed.ui

import android.app.TimePickerDialog
import android.os.Bundle
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import hk.danie.bpmed.R
import hk.danie.bpmed.core.TimeUtils
import hk.danie.bpmed.data.ReminderStore
import hk.danie.bpmed.databinding.ActivityEditMedicationBinding
import hk.danie.bpmed.databinding.ItemTimeBinding
import hk.danie.bpmed.model.Medication
import hk.danie.bpmed.reminder.ReminderEngine
import java.time.LocalTime
import java.util.Locale

class EditMedicationActivity : BaseActivity() {

    companion object {
        const val EXTRA_MED_ID = "med_id"
    }

    private lateinit var binding: ActivityEditMedicationBinding
    private var editing: Medication? = null
    private val times = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditMedicationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnAddTime.setOnClickListener { pickTime() }
        binding.btnSave.setOnClickListener { save() }
        binding.etName.doAfterTextChanged { binding.tilName.error = null }
        binding.chipTimeMorning.setOnClickListener { addQuickTime("08:00") }
        binding.chipTimeNoon.setOnClickListener { addQuickTime("12:30") }
        binding.chipTimeEvening.setOnClickListener { addQuickTime("20:00") }
        binding.chipTimeBedtime.setOnClickListener { addQuickTime("22:00") }

        val medId = intent.getStringExtra(EXTRA_MED_ID)
        if (medId != null) {
            val med = ReminderStore(this).findMedication(medId)
            if (med == null) {
                Toast.makeText(this, "搵唔到呢種藥物", Toast.LENGTH_SHORT).show()
                finish()
                return
            }
            editing = med
            times += med.times
                .mapNotNull { runCatching { TimeUtils.normalizeTime(it) }.getOrNull() }
                .distinct()
                .sorted()
            binding.tvEditTitle.text = getString(R.string.edit_title)
            binding.etName.setText(med.name)
            binding.etDosage.setText(med.dosage)
            binding.etNote.setText(med.note)
            binding.switchEnabled.isChecked = med.enabled
            binding.btnDelete.isVisible = true
            binding.btnDelete.setOnClickListener { confirmDelete(med) }
        } else {
            times += "08:00"
            binding.tvEditTitle.text = getString(R.string.edit_new_title)
            binding.switchEnabled.isChecked = true
        }
        renderTimes()
    }

    private fun renderTimes() {
        binding.timesContainer.removeAllViews()
        times.sort()
        times.forEach { time ->
            val item = ItemTimeBinding.inflate(layoutInflater, binding.timesContainer, false)
            item.tvTimeItem.text = TimeUtils.displayTime(time)
            item.btnRemoveTime.setOnClickListener {
                times.remove(time)
                renderTimes()
            }
            binding.timesContainer.addView(item.root)
        }
    }

    private fun addQuickTime(time: String) {
        if (times.contains(time)) {
            Toast.makeText(this, "呢個時間已經設定咗", Toast.LENGTH_SHORT).show()
            return
        }
        times.add(time)
        renderTimes()
    }

    private fun pickTime() {
        val initial: LocalTime = when {
            times.isEmpty() -> LocalTime.of(8, 0)
            times == listOf("08:00") -> LocalTime.of(20, 0)
            else -> LocalTime.now().withSecond(0).withNano(0)
        }
        TimePickerDialog(
            this,
            { _, hour, minute ->
                val formatted = String.format(Locale.US, "%02d:%02d", hour, minute)
                addQuickTime(formatted)
            },
            initial.hour,
            initial.minute,
            true
        ).show()
    }

    private fun save() {
        val name = binding.etName.text?.toString()?.trim().orEmpty()
        val dosage = binding.etDosage.text?.toString()?.trim().orEmpty()
        val note = binding.etNote.text?.toString()?.trim().orEmpty()
        binding.tilName.error = null

        if (name.isEmpty()) {
            binding.tilName.error = getString(R.string.edit_name_error)
            binding.etName.requestFocus()
            return
        }
        if (times.isEmpty()) {
            Toast.makeText(this, R.string.edit_times_error, Toast.LENGTH_SHORT).show()
            return
        }

        val cleanTimes = times.distinct().sorted()
        val enabled = binding.switchEnabled.isChecked
        val store = ReminderStore(this)
        val current = editing
        if (current == null) {
            store.addMedication(
                Medication(
                    name = name,
                    dosage = dosage,
                    note = note,
                    times = cleanTimes,
                    enabled = enabled
                )
            )
        } else {
            store.updateMedication(
                current.copy(
                    name = name,
                    dosage = dosage,
                    note = note,
                    times = cleanTimes,
                    enabled = enabled
                )
            )
        }
        ReminderEngine.rebuildAll(this)
        Toast.makeText(this, "已儲存，提醒時間已更新", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun confirmDelete(med: Medication) {
        MaterialAlertDialogBuilder(this)
            .setTitle("刪除藥物")
            .setMessage(
                "刪除「${med.name}」之後，相關提醒同未確認通知都會取消，但已食記錄會保留。"
            )
            .setNegativeButton("取消", null)
            .setPositiveButton("刪除") { _, _ ->
                ReminderStore(this).deleteMedication(med.id)
                ReminderEngine.rebuildAll(this)
                Toast.makeText(this, "已刪除", Toast.LENGTH_SHORT).show()
                finish()
            }
            .show()
    }
}
