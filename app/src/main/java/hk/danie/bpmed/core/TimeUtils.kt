package hk.danie.bpmed.core

import hk.danie.bpmed.model.DoseStatus
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object TimeUtils {
    /** A dose stays alertable for this long after its scheduled time. */
    const val ALERT_WINDOW_MS = 2 * 60 * 60 * 1000L
    const val SNOOZE_MS = 10 * 60 * 1000L
    const val REPEAT_INTERVAL_MS = 5 * 60 * 1000L

    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun parseTime(time: String): LocalTime = LocalTime.parse(time, TIME_FORMAT)

    fun formatTime(time: LocalTime): String = time.format(TIME_FORMAT)

    fun normalizeTime(time: String): String = formatTime(parseTime(time))

    fun slotKey(medId: String, time: String): String = "$medId|$time"

    fun doseKey(medId: String, scheduledAt: Long): String = "$medId@$scheduledAt"

    fun scheduledAtOn(date: LocalDate, time: String, zone: ZoneId): Long =
        LocalDateTime.of(date, parseTime(time)).atZone(zone).toInstant().toEpochMilli()

    /**
     * The next occurrence strictly after [now] for a recurring daily [times] list.
     * Returns null when there are no valid times.
     */
    fun nextOccurrence(times: List<String>, now: Long, zone: ZoneId): Pair<String, Long>? {
        val cleaned = times.mapNotNull { runCatching { normalizeTime(it) }.getOrNull() }
            .distinct()
            .sorted()
        if (cleaned.isEmpty()) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        for (dayOffset in 0L..1L) {
            val date = today.plusDays(dayOffset)
            for (time in cleaned) {
                val at = scheduledAtOn(date, time, zone)
                if (at > now) return time to at
            }
        }
        return null
    }

    fun todayTimes(times: List<String>, now: Long, zone: ZoneId): List<Pair<String, Long>> {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return times.mapNotNull { runCatching { normalizeTime(it) }.getOrNull() }
            .distinct()
            .sorted()
            .map { it to scheduledAtOn(date, it, zone) }
    }

    fun statusFor(scheduledAt: Long, takenAt: Long?, now: Long): DoseStatus = when {
        takenAt != null -> DoseStatus.TAKEN
        now < scheduledAt -> DoseStatus.UPCOMING
        now <= scheduledAt + ALERT_WINDOW_MS -> DoseStatus.DUE
        else -> DoseStatus.MISSED
    }

    /** 24-hour "08:00" written in a friendly Cantonese form such as "早上 8:00". */
    fun displayTime(time: String): String {
        val t = parseTime(time)
        val period = when (t.hour) {
            in 0..5 -> "凌晨"
            6, 7, 8, 9, 10, 11 -> "早上"
            12 -> "中午"
            in 13..17 -> "下午"
            else -> "晚上"
        }
        val hour12 = t.hour % 12
        val shown = if (hour12 == 0) 12 else hour12
        return String.format(Locale.US, "%s %d:%02d", period, shown, t.minute)
    }

    fun displayTimeDay(target: Long, now: Long, zone: ZoneId): String {
        val targetZ = Instant.ofEpochMilli(target).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = when (targetZ.toLocalDate()) {
            today -> "今日"
            today.plusDays(1) -> "聽日"
            else -> "${targetZ.monthValue}月${targetZ.dayOfMonth}日"
        }
        return "$day ${displayTime(targetZ.toLocalTime().format(TIME_FORMAT))}"
    }

    fun formatClock(epochMillis: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalTime().format(TIME_FORMAT)

    fun countdown(target: Long, now: Long): String {
        val diff = target - now
        if (diff <= 0) return "而家"
        val totalMinutes = diff / 60_000L
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 && minutes > 0 -> "仲有 ${hours} 小時 ${minutes} 分"
            hours > 0 -> "仲有 ${hours} 小時"
            minutes > 0 -> "仲有 ${minutes} 分"
            else -> "少於 1 分鐘"
        }
    }
}
