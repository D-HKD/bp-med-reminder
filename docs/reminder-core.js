/*
 * 血壓藥提提你（網頁版）核心邏輯
 *
 * 呢個檔案唔依賴 DOM，所以可以喺瀏覽器同 Node.js 測試入面共用。
 * 以 UMD 形式輸出：瀏覽器用 window.BpMedCore，Node 用 module.exports。
 */
(function (root, factory) {
  if (typeof module === "object" && module.exports) {
    module.exports = factory();
  } else {
    root.BpMedCore = factory();
  }
})(typeof self !== "undefined" ? self : this, function () {
  "use strict";

  const ALERT_WINDOW_MS = 2 * 60 * 60 * 1000;
  const SNOOZE_MS = 10 * 60 * 1000;
  const REPEAT_INTERVAL_MS = 5 * 60 * 1000;
  const HISTORY_RETENTION_DAYS = 180;
  const HISTORY_MAX_ENTRIES = 2000;
  const DAY_MS = 24 * 60 * 60 * 1000;
  const WEEKDAYS = ["星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六"];
  const SHARE_APP = "bp-med-reminder-web";
  const SHARE_VERSION = 1;
  const textEncoder = typeof TextEncoder !== "undefined" ? new TextEncoder() : null;
  const textDecoder = typeof TextDecoder !== "undefined" ? new TextDecoder() : null;

  function pad2(value) {
    return String(value).padStart(2, "0");
  }

  /** Accepts "8:00" or "08:00" and returns "HH:mm", or null if invalid. */
  function normalizeTime(raw) {
    if (typeof raw !== "string") return null;
    const match = /^(\d{1,2}):(\d{2})$/.exec(raw.trim());
    if (!match) return null;
    const hour = Number(match[1]);
    const minute = Number(match[2]);
    if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return null;
    return pad2(hour) + ":" + pad2(minute);
  }

  function normalizeTimes(times) {
    if (!Array.isArray(times)) return [];
    const seen = new Set();
    const result = [];
    for (const raw of times) {
      const time = normalizeTime(raw);
      if (time && !seen.has(time)) {
        seen.add(time);
        result.push(time);
      }
    }
    result.sort();
    return result;
  }

  function timeParts(time) {
    const normalized = normalizeTime(time);
    if (!normalized) return null;
    return { hour: Number(normalized.slice(0, 2)), minute: Number(normalized.slice(3, 5)) };
  }

  /** Local date key, e.g. 2026-01-15. */
  function localDateKey(epochMillis) {
    const date = new Date(epochMillis);
    return date.getFullYear() + "-" + pad2(date.getMonth() + 1) + "-" + pad2(date.getDate());
  }

  function localDateKeyOffset(epochMillis, dayOffset) {
    const date = new Date(epochMillis);
    return localDateKey(new Date(date.getFullYear(), date.getMonth(), date.getDate() + dayOffset).getTime());
  }

  function scheduledAtOn(dayKey, time) {
    const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(dayKey || ""));
    const parts = timeParts(time);
    if (!match || !parts) return null;
    const year = Number(match[1]);
    const month = Number(match[2]);
    const day = Number(match[3]);
    const date = new Date(year, month - 1, day, parts.hour, parts.minute, 0, 0);
    if (
      date.getFullYear() !== year ||
      date.getMonth() !== month - 1 ||
      date.getDate() !== day
    ) {
      return null;
    }
    return date.getTime();
  }

  function doseKey(medId, scheduledAt) {
    return String(medId) + "@" + Number(scheduledAt);
  }

  function statusFor(scheduledAt, takenAt, now) {
    if (takenAt !== null && takenAt !== undefined) return "TAKEN";
    if (now < scheduledAt) return "UPCOMING";
    if (now <= scheduledAt + ALERT_WINDOW_MS) return "DUE";
    return "MISSED";
  }

  /**
   * Next daily occurrence strictly after now.
   * @returns {{time: string, scheduledAt: number}|null}
   */
  function nextOccurrence(times, now = Date.now()) {
    const clean = normalizeTimes(times);
    if (!clean.length) return null;
    for (let offset = 0; offset <= 1; offset++) {
      const dayKey = localDateKeyOffset(now, offset);
      for (const time of clean) {
        const scheduledAt = scheduledAtOn(dayKey, time);
        if (scheduledAt !== null && scheduledAt > now) {
          return { time, scheduledAt };
        }
      }
    }
    return null;
  }

  function takenMap(history) {
    const map = new Map();
    if (!Array.isArray(history)) return map;
    for (const entry of history) {
      if (entry && entry.medId && Number.isFinite(entry.scheduledAt)) {
        map.set(doseKey(entry.medId, entry.scheduledAt), entry);
      }
    }
    return map;
  }

  /** Today's doses for enabled medications, sorted by scheduled time. */
  function todayDoses(medications, history, now = Date.now()) {
    const taken = takenMap(history);
    const dayKey = localDateKey(now);
    const doses = [];
    for (const med of Array.isArray(medications) ? medications : []) {
      if (!med || !med.enabled) continue;
      for (const time of normalizeTimes(med.times)) {
        const scheduledAt = scheduledAtOn(dayKey, time);
        if (scheduledAt === null) continue;
        const entry = taken.get(doseKey(med.id, scheduledAt));
        doses.push({
          medication: med,
          time,
          scheduledAt,
          takenAt: entry ? entry.takenAt : null,
          status: statusFor(scheduledAt, entry ? entry.takenAt : null, now)
        });
      }
    }
    doses.sort(function (a, b) {
      if (a.scheduledAt !== b.scheduledAt) return a.scheduledAt - b.scheduledAt;
      return String(a.medication.name || "").localeCompare(String(b.medication.name || ""), "zh-HK");
    });
    return doses.filter(function (dose, index) {
      if (index === 0) return true;
      const prev = doses[index - 1];
      return !(prev.medication.id === dose.medication.id && prev.scheduledAt === dose.scheduledAt);
    });
  }

  /** @returns {{medication: object, time: string, scheduledAt: number}|null} */
  function nextDose(medications, now = Date.now()) {
    let best = null;
    for (const med of Array.isArray(medications) ? medications : []) {
      if (!med || !med.enabled) continue;
      const next = nextOccurrence(med.times, now);
      if (!next) continue;
      if (!best || next.scheduledAt < best.scheduledAt) {
        best = { medication: med, time: next.time, scheduledAt: next.scheduledAt };
      }
    }
    return best;
  }

  /**
   * All unacknowledged doses inside the alert window, including yesterday so a
   * dose just before midnight is still surfaced after midnight.
   */
  function pendingDoses(medications, history, now = Date.now()) {
    const taken = takenMap(history);
    const dayKeys = [localDateKeyOffset(now, -1), localDateKey(now)];
    const result = [];
    for (const med of Array.isArray(medications) ? medications : []) {
      if (!med || !med.enabled) continue;
      for (const time of normalizeTimes(med.times)) {
        for (const dayKey of dayKeys) {
          const scheduledAt = scheduledAtOn(dayKey, time);
          if (scheduledAt === null) continue;
          if (taken.has(doseKey(med.id, scheduledAt))) continue;
          if (statusFor(scheduledAt, null, now) === "DUE") {
            result.push({
              medication: med,
              time,
              scheduledAt,
              takenAt: null,
              status: "DUE"
            });
          }
        }
      }
    }
    result.sort(function (a, b) {
      return a.scheduledAt - b.scheduledAt;
    });
    return result;
  }

  function pendingDue(medications, history, now = Date.now()) {
    return pendingDoses(medications, history, now)[0] || null;
  }

  /**
   * Keeps the latest record per dose, removes entries older than 180 days,
   * caps the log at 2000 records and returns entries sorted oldest first.
   */
  function historyPrune(history, now = Date.now()) {
    const cutoff = now - HISTORY_RETENTION_DAYS * DAY_MS;
    const sorted = (Array.isArray(history) ? history : [])
      .filter(function (entry) {
        return entry && Number.isFinite(entry.takenAt) && entry.takenAt >= cutoff;
      })
      .slice()
      .sort(function (a, b) {
        return b.takenAt - a.takenAt;
      });
    const seen = new Set();
    const kept = [];
    for (const entry of sorted) {
      const key = doseKey(entry.medId, entry.scheduledAt);
      if (seen.has(key)) continue;
      seen.add(key);
      kept.push(entry);
      if (kept.length >= HISTORY_MAX_ENTRIES) break;
    }
    return kept.sort(function (a, b) {
      return a.takenAt - b.takenAt;
    });
  }

  /** "08:00" -> "早上 8:00" */
  function displayTime(time) {
    const parts = timeParts(time);
    if (!parts) return String(time || "");
    let period;
    if (parts.hour <= 5) period = "凌晨";
    else if (parts.hour <= 11) period = "早上";
    else if (parts.hour === 12) period = "中午";
    else if (parts.hour <= 17) period = "下午";
    else period = "晚上";
    const hour12 = parts.hour % 12;
    const shownHour = hour12 === 0 ? 12 : hour12;
    return period + " " + shownHour + ":" + pad2(parts.minute);
  }

  function formatClock(epochMillis) {
    const date = new Date(epochMillis);
    return pad2(date.getHours()) + ":" + pad2(date.getMinutes());
  }

  function formatDateHeader(epochMillis) {
    const date = new Date(epochMillis);
    return (date.getMonth() + 1) + "月" + date.getDate() + "日 " + WEEKDAYS[date.getDay()];
  }

  /** "今日 晚上 8:00" / "聽日 早上 8:00" / "12月19日 早上 8:00" */
  function formatDisplayDay(targetMillis, now = Date.now()) {
    const target = new Date(targetMillis);
    const nowDate = new Date(now);
    const targetKey = localDateKey(targetMillis);
    const todayKey = localDateKey(now);
    const tomorrowKey = localDateKeyOffset(now, 1);
    let dayLabel;
    if (targetKey === todayKey) dayLabel = "今日";
    else if (targetKey === tomorrowKey) dayLabel = "聽日";
    else dayLabel = (target.getMonth() + 1) + "月" + target.getDate() + "日";
    return dayLabel + " " + displayTime(pad2(target.getHours()) + ":" + pad2(target.getMinutes()));
  }

  function countdown(targetMillis, now = Date.now()) {
    const diff = targetMillis - now;
    if (diff <= 0) return "而家";
    const totalMinutes = Math.floor(diff / 60000);
    const hours = Math.floor(totalMinutes / 60);
    const minutes = totalMinutes % 60;
    if (hours > 0 && minutes > 0) return "仲有 " + hours + " 小時 " + minutes + " 分";
    if (hours > 0) return "仲有 " + hours + " 小時";
    if (minutes > 0) return "仲有 " + minutes + " 分";
    return "少於 1 分鐘";
  }

  function formatLateness(takenAt, scheduledAt) {
    const diff = takenAt - scheduledAt;
    if (diff >= 60000) return "遲 " + Math.floor(diff / 60000) + " 分鐘";
    if (diff <= -60000) return "早 " + Math.floor(-diff / 60000) + " 分鐘";
    return "";
  }

  // ---- Shareable setup link --------------------------------------------------

  function encodeBase64Url(text) {
    if (!textEncoder) return "";
    const bytes = textEncoder.encode(String(text));
    let binary = "";
    for (let index = 0; index < bytes.length; index++) {
      binary += String.fromCharCode(bytes[index]);
    }
    return btoa(binary)
      .replace(/\+/g, "-")
      .replace(/\//g, "_")
      .replace(/=+$/g, "");
  }

  function decodeBase64Url(encoded) {
    if (!textDecoder) return "";
    const value = String(encoded || "").replace(/-/g, "+").replace(/_/g, "/");
    const padded = value + "=".repeat((4 - (value.length % 4)) % 4);
    const binary = atob(padded);
    const bytes = new Uint8Array(binary.length);
    for (let index = 0; index < binary.length; index++) {
      bytes[index] = binary.charCodeAt(index);
    }
    return textDecoder.decode(bytes);
  }

  /**
   * Encodes medication settings (not history) into a URL-safe text payload.
   * The receiver turns this back into a fresh set of medications.
   */
  function encodeSharePayload(medications) {
    const clean = [];
    for (const med of Array.isArray(medications) ? medications : []) {
      if (!med) continue;
      const name = String(med.name || "").trim();
      const times = normalizeTimes(med.times);
      if (!name || times.length === 0) continue;
      clean.push({
        name: name,
        dosage: String(med.dosage || "").trim(),
        note: String(med.note || "").trim(),
        times: times,
        enabled: med.enabled !== false
      });
    }
    return encodeBase64Url(JSON.stringify({
      app: SHARE_APP,
      v: SHARE_VERSION,
      medications: clean
    }));
  }

  /**
   * @returns {Array<object>|null} normalized medication settings, or null when
   * the payload is damaged / belongs to another version.
   */
  function decodeSharePayload(encoded) {
    if (typeof encoded !== "string" || encoded.length === 0) return null;
    try {
      const text = decodeBase64Url(encoded);
      if (!text) return null;
      const payload = JSON.parse(text);
      if (
        !payload ||
        payload.app !== SHARE_APP ||
        payload.v !== SHARE_VERSION ||
        !Array.isArray(payload.medications)
      ) {
        return null;
      }
      const medications = [];
      for (const item of payload.medications) {
        if (!item || typeof item !== "object") continue;
        const name = String(item.name || "").trim();
        const times = normalizeTimes(item.times);
        if (!name || times.length === 0) continue;
        medications.push({
          name: name,
          dosage: String(item.dosage || "").trim(),
          note: String(item.note || "").trim(),
          times: times,
          enabled: item.enabled !== false
        });
      }
      return medications;
    } catch (error) {
      return null;
    }
  }

  // ---- Calendar (.ics) export ------------------------------------------------

  function escapeIcsText(value) {
    return String(value === null || value === undefined ? "" : value)
      .replace(/\\/g, "\\\\")
      .replace(/\r\n|\r|\n/g, "\\n")
      .replace(/;/g, "\\;")
      .replace(/,/g, "\\,");
  }

  function icsUtc(epochMillis) {
    const date = new Date(epochMillis);
    return (
      date.getUTCFullYear() +
      pad2(date.getUTCMonth() + 1) +
      pad2(date.getUTCDate()) +
      "T" +
      pad2(date.getUTCHours()) +
      pad2(date.getUTCMinutes()) +
      pad2(date.getUTCSeconds()) +
      "Z"
    );
  }

  function icsLocal(epochMillis) {
    const date = new Date(epochMillis);
    return (
      date.getFullYear() +
      pad2(date.getMonth() + 1) +
      pad2(date.getDate()) +
      "T" +
      pad2(date.getHours()) +
      pad2(date.getMinutes()) +
      pad2(date.getSeconds())
    );
  }

  function foldIcsLine(line) {
    if (!textEncoder) return line;
    const chunks = [];
    let current = "";
    let currentBytes = 0;
    for (const character of String(line)) {
      const charBytes = textEncoder.encode(character).length;
      if (currentBytes + charBytes > 75 && current.length > 0) {
        chunks.push(current);
        current = " " + character;
        currentBytes = 1 + charBytes;
      } else {
        current += character;
        currentBytes += charBytes;
      }
    }
    chunks.push(current);
    return chunks.join("\r\n");
  }

  function icsUidPart(value) {
    return String(value || "med").replace(/[^A-Za-z0-9_.-]/g, "_");
  }

  /**
   * Builds an .ics file with one recurring daily event + VALARM per enabled
   * medication time. Uses floating local times so it follows the phone's local
   * clock. Returns null when there are no enabled time slots.
   */
  function generateIcs(medications, now = Date.now()) {
    const lines = [
      "BEGIN:VCALENDAR",
      "VERSION:2.0",
      "PRODID:-//BpMed Reminder//Web//ZH-HK",
      "CALSCALE:GREGORIAN",
      "METHOD:PUBLISH",
      "X-WR-CALNAME:" + escapeIcsText("血壓藥提醒")
    ];
    let eventCount = 0;

    for (const med of Array.isArray(medications) ? medications : []) {
      if (!med || !med.enabled) continue;
      const name = String(med.name || "").trim();
      if (!name) continue;
      for (const time of normalizeTimes(med.times)) {
        const next = nextOccurrence([time], now);
        if (!next) continue;
        const start = next.scheduledAt;
        const end = start + 5 * 60 * 1000;
        const description = [];
        if (med.dosage) description.push("份量：" + med.dosage);
        if (med.note) description.push("備註：" + med.note);
        description.push("食完之後請喺「血壓藥提提你」記錄。");

        lines.push("BEGIN:VEVENT");
        lines.push("UID:bpmed-" + icsUidPart(med.id) + "-" + time.replace(":", "") + "@bpmed.local");
        lines.push("DTSTAMP:" + icsUtc(now));
        lines.push("DTSTART:" + icsLocal(start));
        lines.push("DTEND:" + icsLocal(end));
        lines.push("RRULE:FREQ=DAILY");
        lines.push("SUMMARY:" + escapeIcsText("食藥提醒：" + name));
        lines.push("DESCRIPTION:" + escapeIcsText(description.join("\n")));
        lines.push("TRANSP:TRANSPARENT");
        lines.push("BEGIN:VALARM");
        lines.push("ACTION:DISPLAY");
        lines.push("DESCRIPTION:" + escapeIcsText("食" + name));
        lines.push("TRIGGER:PT0S");
        lines.push("END:VALARM");
        lines.push("END:VEVENT");
        eventCount++;
      }
    }

    if (eventCount === 0) return null;
    lines.push("END:VCALENDAR");
    return lines.map(foldIcsLine).join("\r\n") + "\r\n";
  }

  return {
    ALERT_WINDOW_MS: ALERT_WINDOW_MS,
    SNOOZE_MS: SNOOZE_MS,
    REPEAT_INTERVAL_MS: REPEAT_INTERVAL_MS,
    HISTORY_RETENTION_DAYS: HISTORY_RETENTION_DAYS,
    HISTORY_MAX_ENTRIES: HISTORY_MAX_ENTRIES,
    normalizeTime: normalizeTime,
    normalizeTimes: normalizeTimes,
    timeParts: timeParts,
    localDateKey: localDateKey,
    scheduledAtOn: scheduledAtOn,
    doseKey: doseKey,
    statusFor: statusFor,
    nextOccurrence: nextOccurrence,
    nextDose: nextDose,
    todayDoses: todayDoses,
    pendingDoses: pendingDoses,
    pendingDue: pendingDue,
    historyPrune: historyPrune,
    displayTime: displayTime,
    formatClock: formatClock,
    formatDateHeader: formatDateHeader,
    formatDisplayDay: formatDisplayDay,
    countdown: countdown,
    formatLateness: formatLateness,
    encodeSharePayload: encodeSharePayload,
    decodeSharePayload: decodeSharePayload,
    generateIcs: generateIcs
  };
});
