package hk.danie.bpmed.data

import android.annotation.SuppressLint
import android.content.Context
import hk.danie.bpmed.core.DoseCodec
import hk.danie.bpmed.core.HistoryLogic
import hk.danie.bpmed.model.HistoryEntry
import hk.danie.bpmed.model.Medication

/**
 * Local-only persistence backed by SharedPreferences. The app has no INTERNET
 * permission, so this data can never leave the phone.
 *
 * Writes deliberately use commit(): the data is tiny, and medication records
 * must be durable even if the process dies right after a reminder action.
 */
@SuppressLint("ApplySharedPref")
class ReminderStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun medications(): List<Medication> =
        DoseCodec.decodeMedications(prefs.getString(KEY_MEDICATIONS, null))

    @Synchronized
    fun saveMedications(list: List<Medication>) {
        prefs.edit().putString(KEY_MEDICATIONS, DoseCodec.encodeMedications(list)).commit()
    }

    @Synchronized
    fun addMedication(medication: Medication) {
        saveMedications(medications() + medication)
    }

    @Synchronized
    fun updateMedication(updated: Medication) {
        saveMedications(medications().map { if (it.id == updated.id) updated else it })
    }

    @Synchronized
    fun deleteMedication(id: String) {
        saveMedications(medications().filterNot { it.id == id })
    }

    @Synchronized
    fun findMedication(id: String): Medication? = medications().firstOrNull { it.id == id }

    @Synchronized
    fun history(): List<HistoryEntry> =
        DoseCodec.decodeHistory(prefs.getString(KEY_HISTORY, null))

    @Synchronized
    fun saveHistory(list: List<HistoryEntry>) {
        prefs.edit().putString(KEY_HISTORY, DoseCodec.encodeHistory(list)).commit()
    }

    /**
     * @return true when a new record was written, false when this dose was already taken.
     */
    @Synchronized
    fun addHistory(entry: HistoryEntry): Boolean {
        val current = history()
        val exists = current.any { it.medId == entry.medId && it.scheduledAt == entry.scheduledAt }
        if (exists) return false
        saveHistory(HistoryLogic.prune(current + entry, System.currentTimeMillis()))
        return true
    }

    @Synchronized
    fun takenEntry(medId: String, scheduledAt: Long): HistoryEntry? =
        history().firstOrNull { it.medId == medId && it.scheduledAt == scheduledAt }

    /**
     * Removes a record only when it still refers to the exact taken event the
     * user saw, so an undo cannot delete a later re-recorded dose.
     */
    @Synchronized
    fun removeHistory(medId: String, scheduledAt: Long, takenAt: Long): Boolean {
        val current = history()
        val remaining = current.filterNot {
            it.medId == medId && it.scheduledAt == scheduledAt && it.takenAt == takenAt
        }
        if (remaining.size == current.size) return false
        saveHistory(remaining)
        return true
    }

    @Synchronized
    fun pruneHistory() {
        saveHistory(HistoryLogic.prune(history(), System.currentTimeMillis()))
    }

    @Synchronized
    fun snoozes(): Map<String, Long> =
        DoseCodec.decodeSnoozes(prefs.getString(KEY_SNOOZES, null))

    @Synchronized
    fun saveSnoozes(map: Map<String, Long>) {
        prefs.edit().putString(KEY_SNOOZES, DoseCodec.encodeSnoozes(map)).commit()
    }

    @Synchronized
    fun setSnooze(doseKey: String, until: Long) {
        val updated = snoozes().toMutableMap()
        updated[doseKey] = until
        saveSnoozes(updated)
    }

    @Synchronized
    fun clearSnooze(doseKey: String) {
        val updated = snoozes().toMutableMap()
        if (updated.remove(doseKey) != null) saveSnoozes(updated)
    }

    @Synchronized
    fun pruneSnoozes(now: Long) {
        val cutoff = now - DAY_MS
        val current = snoozes()
        val kept = current.filterValues { it > cutoff }
        if (kept.size != current.size) saveSnoozes(kept)
    }

    @Synchronized
    fun scheduledSlots(): Set<String> =
        prefs.getStringSet(KEY_SLOTS, emptySet())?.toSet() ?: emptySet()

    @Synchronized
    fun saveScheduledSlots(slots: Set<String>) {
        prefs.edit().putStringSet(KEY_SLOTS, HashSet(slots)).commit()
    }

    companion object {
        private const val PREFS_NAME = "bp_reminder_store"
        private const val KEY_MEDICATIONS = "medications"
        private const val KEY_HISTORY = "history"
        private const val KEY_SNOOZES = "snoozes"
        private const val KEY_SLOTS = "scheduled_slots"
        private const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
