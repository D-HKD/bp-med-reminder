package hk.danie.bpmed.ui

import android.os.Bundle
import android.widget.Toast
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import hk.danie.bpmed.R
import hk.danie.bpmed.core.TimeUtils
import hk.danie.bpmed.data.ReminderStore
import hk.danie.bpmed.databinding.ActivityHistoryBinding
import hk.danie.bpmed.databinding.ItemHistoryBinding
import hk.danie.bpmed.databinding.ItemHistoryDayBinding
import hk.danie.bpmed.model.HistoryEntry
import hk.danie.bpmed.reminder.ReminderEngine
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class HistoryActivity : BaseActivity() {

    private lateinit var binding: ActivityHistoryBinding
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val dateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.TRADITIONAL_CHINESE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        binding.historyContainer.removeAllViews()
        val history = ReminderStore(this).history().sortedByDescending { it.takenAt }
        binding.tvHistoryEmpty.isVisible = history.isEmpty()
        binding.tvHistorySummary.text = getString(R.string.history_summary, history.size)

        val grouped = history.groupBy {
            Instant.ofEpochMilli(it.takenAt).atZone(zone).toLocalDate()
        }

        grouped.keys.sortedDescending().forEach { date ->
            val entries = grouped.getValue(date).sortedByDescending { it.takenAt }
            val dayItem = ItemHistoryDayBinding.inflate(layoutInflater, binding.historyContainer, false)
            dayItem.tvDayHeader.text =
                getString(R.string.history_day_header, date.format(dateFormatter), entries.size)
            entries.forEach { entry ->
                val item = ItemHistoryBinding.inflate(layoutInflater, dayItem.dayRows, false)
                bindEntry(item, entry)
                dayItem.dayRows.addView(item.root)
            }
            binding.historyContainer.addView(dayItem.root)
        }
    }

    private fun bindEntry(item: ItemHistoryBinding, entry: HistoryEntry) {
        item.tvTakenClock.text = TimeUtils.formatClock(entry.takenAt, zone)
        item.tvHistoryMed.text = entry.medName.ifBlank { "藥物" }

        val parts = mutableListOf<String>()
        if (entry.dosage.isNotBlank()) parts += entry.dosage
        val scheduledLabel = runCatching { TimeUtils.displayTime(entry.time) }.getOrNull()
            ?: TimeUtils.formatClock(entry.scheduledAt, zone)
        val diffMinutes = (entry.takenAt - entry.scheduledAt) / 60_000L
        val lateSuffix = when {
            diffMinutes >= 1 -> "（遲 $diffMinutes 分鐘）"
            diffMinutes <= -1 -> "（早 ${-diffMinutes} 分鐘）"
            else -> ""
        }
        parts += "應食 $scheduledLabel$lateSuffix"
        item.tvHistoryDetail.text = parts.joinToString(" · ")
        item.btnUndo.setOnClickListener { confirmUndo(entry) }
    }

    private fun confirmUndo(entry: HistoryEntry) {
        val label = entry.medName.ifBlank { "藥物" }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_undo_title)
            .setMessage(getString(R.string.undo_taken_message, label))
            .setNegativeButton("取消", null)
            .setPositiveButton(R.string.undo) { _, _ ->
                if (ReminderEngine.undoMarkedTaken(this, entry)) {
                    Toast.makeText(this, R.string.undo_taken_done, Toast.LENGTH_SHORT).show()
                }
                render()
            }
            .show()
    }
}
