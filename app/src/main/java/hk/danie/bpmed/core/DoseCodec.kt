package hk.danie.bpmed.core

import hk.danie.bpmed.model.HistoryEntry
import hk.danie.bpmed.model.Medication
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object DoseCodec {

    fun encodeMedications(medications: List<Medication>): String {
        val array = JSONArray()
        medications.forEach { med ->
            array.put(JSONObject().apply {
                put("id", med.id)
                put("name", med.name)
                put("dosage", med.dosage)
                put("note", med.note)
                put("times", JSONArray(med.times))
                put("enabled", med.enabled)
            })
        }
        return array.toString()
    }

    fun decodeMedications(json: String?): List<Medication> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            val result = mutableListOf<Medication>()
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                val name = obj.optString("name").trim()
                if (name.isEmpty()) continue
                val id = obj.optString("id").takeIf { it.isNotBlank() }
                    ?: UUID.randomUUID().toString()
                val timesArray = obj.optJSONArray("times")
                val times = if (timesArray != null) {
                    (0 until timesArray.length()).mapNotNull { timeIndex ->
                        val raw = timesArray.optString(timeIndex)
                        runCatching { TimeUtils.normalizeTime(raw) }.getOrNull()
                    }.distinct().sorted()
                } else {
                    emptyList()
                }
                result += Medication(
                    id = id,
                    name = name,
                    dosage = obj.optString("dosage"),
                    note = obj.optString("note"),
                    times = times,
                    enabled = obj.optBoolean("enabled", true)
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    fun encodeHistory(history: List<HistoryEntry>): String {
        val array = JSONArray()
        history.forEach { entry ->
            array.put(JSONObject().apply {
                put("medId", entry.medId)
                put("medName", entry.medName)
                put("dosage", entry.dosage)
                put("time", entry.time)
                put("scheduledAt", entry.scheduledAt)
                put("takenAt", entry.takenAt)
            })
        }
        return array.toString()
    }

    fun decodeHistory(json: String?): List<HistoryEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            val result = mutableListOf<HistoryEntry>()
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                val medId = obj.optString("medId")
                val scheduledAt = obj.optLong("scheduledAt", 0L)
                val takenAt = obj.optLong("takenAt", 0L)
                if (medId.isBlank() || scheduledAt <= 0L || takenAt <= 0L) continue
                result += HistoryEntry(
                    medId = medId,
                    medName = obj.optString("medName"),
                    dosage = obj.optString("dosage"),
                    time = obj.optString("time"),
                    scheduledAt = scheduledAt,
                    takenAt = takenAt
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    fun encodeSnoozes(snoozes: Map<String, Long>): String {
        val obj = JSONObject()
        snoozes.forEach { (key, value) -> obj.put(key, value) }
        return obj.toString()
    }

    fun decodeSnoozes(json: String?): Map<String, Long> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val result = mutableMapOf<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optLong(key, 0L)
                if (value > 0L) result[key] = value
            }
            result
        }.getOrDefault(emptyMap())
    }
}
