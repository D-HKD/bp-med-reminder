package hk.danie.bpmed.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import hk.danie.bpmed.R
import hk.danie.bpmed.core.DoseView
import hk.danie.bpmed.core.ScheduleLogic
import hk.danie.bpmed.core.TimeUtils
import hk.danie.bpmed.data.ReminderStore
import hk.danie.bpmed.databinding.ActivityMainBinding
import hk.danie.bpmed.databinding.ItemDoseBinding
import hk.danie.bpmed.databinding.ItemMedicationBinding
import hk.danie.bpmed.model.DoseStatus
import hk.danie.bpmed.model.HistoryEntry
import hk.danie.bpmed.model.Medication
import hk.danie.bpmed.reminder.ReminderEngine
import hk.danie.bpmed.util.PermissionUtils
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : BaseActivity() {

    private lateinit var binding: ActivityMainBinding
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val dateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.TRADITIONAL_CHINESE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnHistory.setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.btnPermissions.setOnClickListener {
            startActivity(Intent(this, PermissionsActivity::class.java))
        }
        binding.fabAdd.setOnClickListener {
            startActivity(Intent(this, EditMedicationActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val store = ReminderStore(this)
        val meds = store.medications()
        val history = store.history()
        val now = System.currentTimeMillis()

        val missing = PermissionUtils.missingSummary(this)
        binding.permissionCard.isVisible = missing.isNotEmpty()
        if (missing.isNotEmpty()) {
            binding.tvPermissionDetail.text =
                getString(R.string.permission_banner_detail, missing.joinToString("、"))
        }

        binding.tvDate.text = Instant.ofEpochMilli(now).atZone(zone)
            .toLocalDate().format(dateFormatter)

        renderNextCard(meds, history, now)
        renderToday(meds, history, now)
        renderMedications(meds)
    }

    private fun renderNextCard(meds: List<Medication>, history: List<HistoryEntry>, now: Long) {
        val pending = ScheduleLogic.pendingDue(meds, history, now, zone)
        if (pending != null) {
            binding.tvNextLabel.text = getString(R.string.next_now)
            binding.tvNextTime.text = pending.medication.name
            val parts = mutableListOf<String>()
            if (pending.medication.dosage.isNotBlank()) parts += pending.medication.dosage
            parts += "原定 ${TimeUtils.displayTime(pending.time)}"
            parts += "未確認已食"
            binding.tvNextMed.text = parts.joinToString(" · ")
            return
        }

        val next = ScheduleLogic.nextDose(meds, now, zone)
        if (next == null) {
            binding.tvNextLabel.text = getString(R.string.next_label)
            binding.tvNextTime.text = getString(R.string.next_none_time)
            binding.tvNextMed.text = if (meds.isEmpty()) {
                getString(R.string.next_none_med)
            } else {
                "冇啟用中嘅藥物提醒"
            }
            return
        }
        binding.tvNextLabel.text = getString(R.string.next_label)
        binding.tvNextTime.text = TimeUtils.displayTimeDay(next.scheduledAt, now, zone)
        binding.tvNextMed.text = buildString {
            append(next.medication.name)
            if (next.medication.dosage.isNotBlank()) {
                append(" · ").append(next.medication.dosage)
            }
            append(" · ").append(TimeUtils.countdown(next.scheduledAt, now))
        }
    }

    private fun renderToday(
        meds: List<Medication>,
        history: List<HistoryEntry>,
        now: Long
    ) {
        binding.todayContainer.removeAllViews()
        val doses = ScheduleLogic.todayDoses(meds, history, now, zone)
        binding.tvTodayEmpty.isVisible = doses.isEmpty()
        doses.forEach { dose ->
            val item = ItemDoseBinding.inflate(layoutInflater, binding.todayContainer, false)
            bindDose(item, dose)
            binding.todayContainer.addView(item.root)
        }
    }

    private fun bindDose(item: ItemDoseBinding, dose: DoseView) {
        item.tvDoseTime.text = dose.time
        item.tvDoseName.text = dose.medication.name
        val details = mutableListOf<String>()
        if (dose.medication.dosage.isNotBlank()) details += dose.medication.dosage
        if (dose.medication.note.isNotBlank()) details += dose.medication.note
        item.tvDoseDetail.text = details.joinToString(" · ")
        item.tvDoseDetail.isVisible = details.isNotEmpty()

        when (dose.status) {
            DoseStatus.TAKEN -> {
                val clock = dose.takenAt?.let { TimeUtils.formatClock(it, zone) }.orEmpty()
                item.tvDoseStatus.text = if (clock.isBlank()) "已食" else "已食 $clock"
                styleStatus(item, R.color.green_100, R.color.green_700)
                item.doseRow.isClickable = false
                item.doseRow.isFocusable = false
                item.doseRow.setOnClickListener(null)
            }
            DoseStatus.DUE -> {
                item.tvDoseStatus.text = "未食 · 撳一下確認"
                styleStatus(item, R.color.amber_100, R.color.amber_900)
                attachConfirm(item, dose)
            }
            DoseStatus.MISSED -> {
                item.tvDoseStatus.text = "已錯過 · 撳一下補記"
                styleStatus(item, R.color.red_100, R.color.red_700)
                attachConfirm(item, dose)
            }
            DoseStatus.UPCOMING -> {
                item.tvDoseStatus.text = "未夠鐘"
                styleStatus(item, R.color.chip_neutral, R.color.ink_muted)
                item.doseRow.isClickable = false
                item.doseRow.isFocusable = false
                item.doseRow.setOnClickListener(null)
            }
        }
        item.doseRow.contentDescription =
            "${dose.medication.name}，${TimeUtils.displayTime(dose.time)}，${item.tvDoseStatus.text}"
    }

    private fun styleStatus(item: ItemDoseBinding, backgroundRes: Int, textRes: Int) {
        item.tvDoseStatus.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, backgroundRes))
        item.tvDoseStatus.setTextColor(ContextCompat.getColor(this, textRes))
    }

    private fun attachConfirm(item: ItemDoseBinding, dose: DoseView) {
        item.doseRow.isClickable = true
        item.doseRow.isFocusable = true
        item.doseRow.setOnClickListener { confirmTaken(dose) }
    }

    private fun confirmTaken(dose: DoseView) {
        val message = buildString {
            append(dose.medication.name)
            if (dose.medication.dosage.isNotBlank()) {
                append("（").append(dose.medication.dosage).append("）")
            }
            append("\n原定時間：").append(TimeUtils.displayTime(dose.time))
            if (dose.status == DoseStatus.MISSED) {
                append("\n呢次提醒已經過咗時段，仍然想記錄為已食？")
            } else {
                append("\n係咪已經食咗？")
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(if (dose.status == DoseStatus.MISSED) "補記已食藥" else "確認已食藥")
            .setMessage(message)
            .setNegativeButton("取消", null)
            .setPositiveButton("已食藥") { _, _ ->
                val recorded = ReminderEngine.markTaken(
                    this,
                    dose.medication.id,
                    dose.time,
                    dose.scheduledAt
                )
                if (recorded) {
                    val entry = ReminderStore(this).takenEntry(
                        dose.medication.id,
                        dose.scheduledAt
                    )
                    if (entry != null) {
                        Snackbar.make(
                            binding.root,
                            getString(R.string.undo_taken_snackbar),
                            Snackbar.LENGTH_LONG
                        ).setAction(getString(R.string.undo)) {
                            if (ReminderEngine.undoMarkedTaken(this, entry)) {
                                Toast.makeText(
                                    this,
                                    getString(R.string.undo_taken_done),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            render()
                        }.show()
                    } else {
                        Toast.makeText(this, "已記錄：已食藥", Toast.LENGTH_SHORT).show()
                    }
                }
                render()
            }
            .show()
    }

    private fun renderMedications(meds: List<Medication>) {
        binding.medsContainer.removeAllViews()
        binding.tvMedsEmpty.isVisible = meds.isEmpty()

        meds.forEach { med ->
            val item = ItemMedicationBinding.inflate(layoutInflater, binding.medsContainer, false)
            item.tvMedName.text = med.name
            item.tvMedDose.text = med.dosage.ifBlank { "未填份量" }
            val sortedTimes = med.times
                .mapNotNull { runCatching { TimeUtils.normalizeTime(it) }.getOrNull() }
                .distinct()
                .sorted()

            if (med.enabled) {
                item.medContent.alpha = 1f
                item.tvMedTimes.text = if (sortedTimes.isEmpty()) {
                    "未設定食藥時間"
                } else {
                    "每日 " + sortedTimes.joinToString(" · ") { TimeUtils.displayTime(it) }
                }
                item.tvMedNote.isVisible = med.note.isNotBlank()
                item.tvMedNote.text = med.note
            } else {
                item.medContent.alpha = 0.55f
                item.tvMedTimes.text = "已暫停提醒"
                item.tvMedNote.visibility = View.VISIBLE
                item.tvMedNote.text = if (sortedTimes.isEmpty()) {
                    "撳右邊掣重新開啟"
                } else {
                    "原本時間：" + sortedTimes.joinToString(" · ") { TimeUtils.displayTime(it) }
                }
            }

            item.switchMed.setOnCheckedChangeListener(null)
            item.switchMed.isChecked = med.enabled
            item.switchMed.contentDescription = "開啟或暫停 ${med.name} 提醒"
            item.switchMed.setOnCheckedChangeListener { _, checked ->
                val latest = ReminderStore(this).findMedication(med.id)
                    ?: return@setOnCheckedChangeListener
                ReminderStore(this).updateMedication(latest.copy(enabled = checked))
                ReminderEngine.rebuildAll(this)
                Toast.makeText(
                    this,
                    if (checked) "已開啟提醒" else "已暫停提醒",
                    Toast.LENGTH_SHORT
                ).show()
                render()
            }

            item.medCard.contentDescription = "編輯 ${med.name}"
            item.medCard.setOnClickListener {
                startActivity(
                    Intent(this, EditMedicationActivity::class.java)
                        .putExtra(EditMedicationActivity.EXTRA_MED_ID, med.id)
                )
            }
            binding.medsContainer.addView(item.root)
        }
    }
}
