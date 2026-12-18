package hk.danie.bpmed.core

import hk.danie.bpmed.model.HistoryEntry
import hk.danie.bpmed.model.Medication
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads and writes a human-readable backup file.
 *
 * The top-level "medications" and "history" arrays deliberately use the same
 * shape as the web version, so a backup exported from one version can be
 * imported into the other. Device-specific settings are optional.
 */
object BackupCodec {
    const val VERSION = 1
    const val APP_ID = "bp-med-reminder-android"

    data class Backup(
        val medications: List<Medication>,
        val history: List<HistoryEntry>,
        val largeText: Boolean? = null,
        val voiceEnabled: Boolean? = null
    )

    fun encode(
        medications: List<Medication>,
        history: List<HistoryEntry>,
        largeText: Boolean,
        voiceEnabled: Boolean
    ): String {
        val root = JSONObject().apply {
            put("app", APP_ID)
            put("version", VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("medications", JSONArray(DoseCodec.encodeMedications(medications)))
            put("history", JSONArray(DoseCodec.encodeHistory(history)))
            put("settings", JSONObject().apply {
                put("largeText", largeText)
                put("voiceEnabled", voiceEnabled)
            })
        }
        return root.toString(2)
    }

    /**
     * Returns null when the file does not contain both medication and history
     * arrays, is not valid JSON, or comes from a newer incompatible format.
     */
    fun decode(text: String?): Backup? {
        if (text.isNullOrBlank()) return null
        return try {
            val root = JSONObject(text)
            if (root.optInt("version", VERSION) > VERSION) return null
            val medicationsJson = root.optJSONArray("medications")?.toString() ?: return null
            val historyJson = root.optJSONArray("history")?.toString() ?: return null
            val settings = root.optJSONObject("settings")
            Backup(
                medications = DoseCodec.decodeMedications(medicationsJson),
                history = DoseCodec.decodeHistory(historyJson),
                largeText = if (settings != null && settings.has("largeText")) {
                    settings.optBoolean("largeText", false)
                } else {
                    null
                },
                voiceEnabled = if (settings != null && settings.has("voiceEnabled")) {
                    settings.optBoolean("voiceEnabled", true)
                } else {
                    null
                }
            )
        } catch (_: Exception) {
            null
        }
    }
}
