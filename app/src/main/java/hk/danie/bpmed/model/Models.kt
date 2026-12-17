package hk.danie.bpmed.model

import java.util.UUID

data class Medication(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val dosage: String = "",
    val note: String = "",
    val times: List<String> = listOf("08:00"),
    val enabled: Boolean = true
)

data class HistoryEntry(
    val medId: String,
    val medName: String,
    val dosage: String,
    val time: String,
    val scheduledAt: Long,
    val takenAt: Long
)

enum class DoseStatus {
    UPCOMING,
    DUE,
    TAKEN,
    MISSED
}
