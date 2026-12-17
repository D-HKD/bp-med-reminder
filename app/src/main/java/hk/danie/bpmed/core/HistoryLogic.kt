package hk.danie.bpmed.core

import hk.danie.bpmed.model.HistoryEntry

object HistoryLogic {
    const val RETENTION_DAYS = 180
    const val MAX_ENTRIES = 2000
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /**
     * Keeps the latest entry per dose, removes entries older than 180 days and caps
     * the log at 2000 records. Returns entries sorted oldest first.
     */
    fun prune(history: List<HistoryEntry>, now: Long): List<HistoryEntry> {
        val cutoff = now - RETENTION_DAYS * DAY_MS
        return history
            .filter { it.takenAt >= cutoff }
            .sortedByDescending { it.takenAt }
            .distinctBy { TimeUtils.doseKey(it.medId, it.scheduledAt) }
            .take(MAX_ENTRIES)
            .sortedBy { it.takenAt }
    }
}
