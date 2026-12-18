"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const Core = require("../../docs/reminder-core.js");

function localTime(date, hour, minute) {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate(), hour, minute, 0, 0).getTime();
}

const day = new Date(2026, 0, 15, 12, 0, 0, 0);

test("normalizeTime accepts friendly input and rejects invalid values", () => {
  assert.equal(Core.normalizeTime("8:00"), "08:00");
  assert.equal(Core.normalizeTime(" 20:05 "), "20:05");
  assert.equal(Core.normalizeTime("24:00"), null);
  assert.equal(Core.normalizeTime("9:7"), null);
  assert.deepEqual(Core.normalizeTimes(["20:00", "8:00", "20:00", "bad"]), ["08:00", "20:00"]);
});

test("nextOccurrence moves to the next time and then the next day", () => {
  const times = ["08:00", "20:00"];
  assert.deepEqual(Core.nextOccurrence(times, localTime(day, 7, 0)), {
    time: "08:00",
    scheduledAt: localTime(day, 8, 0)
  });
  assert.deepEqual(Core.nextOccurrence(times, localTime(day, 8, 0)), {
    time: "20:00",
    scheduledAt: localTime(day, 20, 0)
  });
  assert.deepEqual(Core.nextOccurrence(times, localTime(day, 20, 0)), {
    time: "08:00",
    scheduledAt: localTime(day, 8, 0) + 24 * 60 * 60 * 1000
  });
  assert.equal(Core.nextOccurrence([], localTime(day, 7, 0)), null);
});

test("statusFor uses the two-hour alert window", () => {
  const scheduled = localTime(day, 8, 0);
  assert.equal(Core.statusFor(scheduled, null, scheduled - 1), "UPCOMING");
  assert.equal(Core.statusFor(scheduled, null, scheduled), "DUE");
  assert.equal(Core.statusFor(scheduled, null, scheduled + Core.ALERT_WINDOW_MS), "DUE");
  assert.equal(Core.statusFor(scheduled, null, scheduled + Core.ALERT_WINDOW_MS + 1), "MISSED");
  assert.equal(Core.statusFor(scheduled, scheduled + 1000, scheduled), "TAKEN");
});

test("todayDoses sorts, excludes disabled medicines and shows taken state", () => {
  const medication = {
    id: "bp",
    name: "血壓藥",
    dosage: "1 粒",
    times: ["20:00", "08:00"],
    enabled: true
  };
  const disabled = {
    id: "stop",
    name: "停用藥",
    times: ["09:00"],
    enabled: false
  };
  const now = localTime(day, 9, 0);
  const history = [
    {
      medId: "bp",
      medName: "血壓藥",
      dosage: "1 粒",
      time: "08:00",
      scheduledAt: localTime(day, 8, 0),
      takenAt: localTime(day, 8, 5)
    }
  ];

  const doses = Core.todayDoses([medication, disabled], history, now);
  assert.equal(doses.length, 2);
  assert.equal(doses[0].time, "08:00");
  assert.equal(doses[0].status, "TAKEN");
  assert.equal(doses[1].time, "20:00");
  assert.equal(doses[1].status, "UPCOMING");
});

test("pendingDoses finds an unacknowledged dose in the alert window", () => {
  const medication = { id: "bp", name: "血壓藥", times: ["08:00", "20:00"], enabled: true };
  const now = localTime(day, 9, 0);
  const pending = Core.pendingDoses([medication], [], now);

  assert.equal(pending.length, 1);
  assert.equal(pending[0].time, "08:00");
  assert.equal(Core.nextDose([medication], now).time, "20:00");
  assert.equal(
    Core.pendingDoses([medication], [
      {
        medId: "bp",
        medName: "血壓藥",
        dosage: "",
        time: "08:00",
        scheduledAt: localTime(day, 8, 0),
        takenAt: localTime(day, 8, 2)
      }
    ], now).length,
    0
  );
});

test("historyPrune removes old and duplicate records", () => {
  const now = localTime(day, 12, 0);
  const old = {
    medId: "bp",
    medName: "血壓藥",
    dosage: "1 粒",
    time: "08:00",
    scheduledAt: now - 200 * 24 * 60 * 60 * 1000,
    takenAt: now - 200 * 24 * 60 * 60 * 1000
  };
  const scheduledAt = localTime(day, 8, 0);
  const first = {
    medId: "bp",
    medName: "血壓藥",
    dosage: "1 粒",
    time: "08:00",
    scheduledAt,
    takenAt: now - 2 * 60 * 60 * 1000
  };
  const second = {
    medId: "bp",
    medName: "血壓藥",
    dosage: "1 粒",
    time: "08:00",
    scheduledAt,
    takenAt: now - 60 * 60 * 1000
  };

  const pruned = Core.historyPrune([old, first, second], now);
  assert.equal(pruned.length, 1);
  assert.equal(pruned[0].takenAt, second.takenAt);
});

test("generateIcs makes one recurring daily alarm per enabled medicine time", () => {
  const medications = [
    {
      id: "bp",
      name: "血壓藥",
      dosage: "1 粒",
      note: "飯後食",
      times: ["08:00", "20:00"],
      enabled: true
    },
    {
      id: "stop",
      name: "停用藥",
      times: ["09:00"],
      enabled: false
    }
  ];

  const ics = Core.generateIcs(medications, localTime(day, 7, 0));
  assert.ok(ics);
  assert.ok(ics.includes("BEGIN:VCALENDAR\r\n"));
  assert.ok(ics.includes("BEGIN:VEVENT\r\n"));
  assert.equal((ics.match(/BEGIN:VEVENT/g) || []).length, 2);
  assert.equal((ics.match(/RRULE:FREQ=DAILY/g) || []).length, 2);
  assert.equal((ics.match(/TRIGGER:PT0S/g) || []).length, 2);
  assert.ok(ics.includes("SUMMARY:食藥提醒：血壓藥"));
  assert.ok(!ics.includes("停用藥"));
  assert.ok(ics.endsWith("END:VCALENDAR\r\n"));
  assert.ok(ics.split("\r\n").every((line) => Buffer.byteLength(line, "utf8") <= 75));

  assert.equal(Core.generateIcs([], localTime(day, 7, 0)), null);
});

test("display helpers read like familiar Cantonese clock times", () => {
  assert.equal(Core.displayTime("08:00"), "早上 8:00");
  assert.equal(Core.displayTime("12:00"), "中午 12:00");
  assert.equal(Core.displayTime("13:05"), "下午 1:05");
  assert.equal(Core.displayTime("20:00"), "晚上 8:00");
  assert.equal(Core.displayTime("00:30"), "凌晨 12:30");
  assert.equal(Core.formatDateHeader(localTime(day, 12, 0)), "1月15日 星期四");
});

test("share payload round-trips medication settings and rejects garbage", () => {
  const medications = [
    {
      id: "bp",
      name: "血壓藥",
      dosage: "1 粒",
      note: "飯後食",
      times: ["20:00", "8:00"],
      enabled: true
    },
    {
      id: "other",
      name: "降血脂藥",
      dosage: "",
      note: "",
      times: ["08:00"],
      enabled: false
    }
  ];

  const encoded = Core.encodeSharePayload(medications);
  assert.match(encoded, /^[A-Za-z0-9_-]+$/);
  assert.deepEqual(Core.decodeSharePayload(encoded), [
    {
      name: "血壓藥",
      dosage: "1 粒",
      note: "飯後食",
      times: ["08:00", "20:00"],
      enabled: true
    },
    {
      name: "降血脂藥",
      dosage: "",
      note: "",
      times: ["08:00"],
      enabled: false
    }
  ]);
  assert.equal(Core.decodeSharePayload("this-is-not-a-valid-payload"), null);
  assert.equal(Core.decodeSharePayload(""), null);
  assert.deepEqual(Core.decodeSharePayload(Core.encodeSharePayload([])), []);
});
