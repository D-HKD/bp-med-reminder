(function () {
  "use strict";

  const Core = window.BpMedCore;
  if (!Core) {
    console.error("BpMedCore 未載入，請重新整理頁面。");
    return;
  }

  const STORE_KEY = "bpmed.web.v1";
  const TAB_IDS = ["today", "meds", "history", "settings"];
  const APPLE_TOUCH_ICON = new URL("icons/icon-192.png", window.location.href).href;
  const BADGE_ICON = new URL("icons/icon-192.png", window.location.href).href;

  const ui = {
    installHeaderBtn: document.getElementById("installHeaderBtn"),
    permissionBanner: document.getElementById("permissionBanner"),
    permissionBannerTitle: document.getElementById("permissionBannerTitle"),
    permissionBannerText: document.getElementById("permissionBannerText"),
    permissionBannerBtn: document.getElementById("permissionBannerBtn"),
    nextLabel: document.getElementById("nextLabel"),
    nextTime: document.getElementById("nextTime"),
    nextDetail: document.getElementById("nextDetail"),
    todayDate: document.getElementById("todayDate"),
    todaySummary: document.getElementById("todaySummary"),
    todayList: document.getElementById("todayList"),
    todayEmpty: document.getElementById("todayEmpty"),
    todayAddBtn: document.getElementById("todayAddBtn"),
    calendarHint: document.getElementById("calendarHint"),
    calendarHintBtn: document.getElementById("calendarHintBtn"),
    addMedBtn: document.getElementById("addMedBtn"),
    medsList: document.getElementById("medsList"),
    medsEmpty: document.getElementById("medsEmpty"),
    historySummary: document.getElementById("historySummary"),
    historyList: document.getElementById("historyList"),
    historyEmpty: document.getElementById("historyEmpty"),
    notifStatus: document.getElementById("notifStatus"),
    notifHint: document.getElementById("notifHint"),
    requestNotifBtn: document.getElementById("requestNotifBtn"),
    testNotifBtn: document.getElementById("testNotifBtn"),
    downloadIcsBtn: document.getElementById("downloadIcsBtn"),
    soundToggle: document.getElementById("soundToggle"),
    testSoundBtn: document.getElementById("testSoundBtn"),
    largeTextToggle: document.getElementById("largeTextToggle"),
    shareSetupBtn: document.getElementById("shareSetupBtn"),
    installBtn: document.getElementById("installBtn"),
    installHint: document.getElementById("installHint"),
    exportDataBtn: document.getElementById("exportDataBtn"),
    importDataBtn: document.getElementById("importDataBtn"),
    importFileInput: document.getElementById("importFileInput"),
    clearDataBtn: document.getElementById("clearDataBtn"),
    tabbar: document.getElementById("tabbar"),
    medDialog: document.getElementById("medDialog"),
    medForm: document.getElementById("medForm"),
    medDialogTitle: document.getElementById("medDialogTitle"),
    medCloseBtn: document.getElementById("medCloseBtn"),
    medName: document.getElementById("medName"),
    medDosage: document.getElementById("medDosage"),
    medNote: document.getElementById("medNote"),
    quickTimes: document.getElementById("quickTimes"),
    timesList: document.getElementById("timesList"),
    addTimeBtn: document.getElementById("addTimeBtn"),
    medError: document.getElementById("medError"),
    medEnabled: document.getElementById("medEnabled"),
    deleteMedBtn: document.getElementById("deleteMedBtn"),
    medCancelBtn: document.getElementById("medCancelBtn"),
    confirmDialog: document.getElementById("confirmDialog"),
    confirmTitle: document.getElementById("confirmTitle"),
    confirmMessage: document.getElementById("confirmMessage"),
    confirmCancelBtn: document.getElementById("confirmCancelBtn"),
    confirmOkBtn: document.getElementById("confirmOkBtn"),
    alarmDialog: document.getElementById("alarmDialog"),
    alarmCloseBtn: document.getElementById("alarmCloseBtn"),
    alarmTime: document.getElementById("alarmTime"),
    alarmMed: document.getElementById("alarmMed"),
    alarmDose: document.getElementById("alarmDose"),
    alarmNote: document.getElementById("alarmNote"),
    alarmTakenBtn: document.getElementById("alarmTakenBtn"),
    alarmSnoozeBtn: document.getElementById("alarmSnoozeBtn"),
    toast: document.getElementById("toast"),
    toastMessage: document.getElementById("toastMessage"),
    toastAction: document.getElementById("toastAction")
  };

  const tabButtons = Array.from(document.querySelectorAll(".tab-btn"));
  const panels = Array.from(document.querySelectorAll(".tab-panel"));

  let store = loadStore();
  let currentTab = "today";
  let editingMedId = null;
  let activeAlarm = null;
  let confirmAction = null;
  let toastTimer = null;
  let installPrompt = null;
  let swRegistration = null;
  let lastTodaySignature = "";
  let lastNotificationPermission = permissionState();
  let lastDayKey = Core.localDateKey(Date.now());
  let permissionBannerAction = null;
  let audioContext = null;
  let hasUserActivation = false;

  // Alert time is kept in memory for this page session: closing / re-opening the
  // page while a dose is due should bring the reminder back immediately.
  const alertLog = new Map();
  const fallbackNotifications = new Map();

  // ---- Local storage --------------------------------------------------------

  function newId() {
    if (window.crypto && typeof window.crypto.randomUUID === "function") {
      return window.crypto.randomUUID();
    }
    return "m-" + Date.now().toString(36) + "-" + Math.random().toString(36).slice(2, 10);
  }

  function emptyStore() {
    return {
      medications: [],
      history: [],
      snoozes: {},
      meta: { calendarExported: false, soundEnabled: true, largeText: false }
    };
  }

  function normalizeMedication(raw, usedIds) {
    if (!raw || typeof raw !== "object") return null;
    const name = String(raw.name || "").trim();
    if (!name) return null;
    let id = raw.id ? String(raw.id) : newId();
    if (usedIds && usedIds.has(id)) id = newId();
    return {
      id: id,
      name: name,
      dosage: String(raw.dosage || "").trim(),
      note: String(raw.note || "").trim(),
      times: Core.normalizeTimes(raw.times),
      enabled: raw.enabled !== false
    };
  }

  function normalizeHistory(raw, now) {
    if (!Array.isArray(raw)) return [];
    const entries = [];
    for (const item of raw) {
      if (!item || typeof item !== "object") continue;
      const medId = item.medId ? String(item.medId) : "";
      const scheduledAt = Number(item.scheduledAt);
      const takenAt = Number(item.takenAt);
      if (!medId || !Number.isFinite(scheduledAt) || !Number.isFinite(takenAt)) continue;
      entries.push({
        medId: medId,
        medName: String(item.medName || "藥物"),
        dosage: String(item.dosage || ""),
        time: Core.normalizeTime(item.time) || Core.formatClock(scheduledAt),
        scheduledAt: scheduledAt,
        takenAt: takenAt
      });
    }
    return Core.historyPrune(entries, now);
  }

  function normalizeSnoozes(raw, now) {
    const result = {};
    if (!raw || typeof raw !== "object") return result;
    for (const key of Object.keys(raw)) {
      const until = Number(raw[key]);
      if (Number.isFinite(until) && until > now - 24 * 60 * 60 * 1000) {
        result[key] = until;
      }
    }
    return result;
  }

  function normalizeStore(raw) {
    const source = raw && typeof raw === "object" ? raw : {};
    const now = Date.now();
    const usedIds = new Set();
    const medications = [];
    if (Array.isArray(source.medications)) {
      for (const item of source.medications) {
        const med = normalizeMedication(item, usedIds);
        if (med && med.times.length > 0) {
          medications.push(med);
          usedIds.add(med.id);
        }
      }
    }
    return {
      medications: medications,
      history: normalizeHistory(source.history, now),
      snoozes: normalizeSnoozes(source.snoozes, now),
      meta: {
        calendarExported: !!(source.meta && source.meta.calendarExported),
        soundEnabled: !(source.meta && source.meta.soundEnabled === false),
        largeText: !!(source.meta && source.meta.largeText)
      }
    };
  }

  function loadStore() {
    try {
      const raw = window.localStorage.getItem(STORE_KEY);
      if (raw) return normalizeStore(JSON.parse(raw));
    } catch (error) {
      console.warn("讀取本機資料失敗", error);
    }
    return emptyStore();
  }

  function saveStore() {
    try {
      window.localStorage.setItem(STORE_KEY, JSON.stringify(store));
      return true;
    } catch (error) {
      console.warn("儲存本機資料失敗", error);
      showToast("儲存失敗：瀏覽器空間不足或私密模式");
      return false;
    }
  }

  // ---- Utilities ------------------------------------------------------------

  function applyTextSize() {
    document.documentElement.classList.toggle("large-text", store.meta.largeText === true);
  }

  function hideToast() {
    if (toastTimer) {
      window.clearTimeout(toastTimer);
      toastTimer = null;
    }
    ui.toast.hidden = true;
    ui.toastAction.hidden = true;
    ui.toastAction.onclick = null;
  }

  function showToast(message, options) {
    const opts = options || {};
    hideToast();
    ui.toastMessage.textContent = message;
    if (opts.actionLabel && typeof opts.onAction === "function") {
      ui.toastAction.textContent = opts.actionLabel;
      ui.toastAction.hidden = false;
      ui.toastAction.onclick = function (event) {
        event.preventDefault();
        hideToast();
        opts.onAction();
      };
    }
    ui.toast.hidden = false;
    toastTimer = window.setTimeout(
      hideToast,
      typeof opts.duration === "number" ? opts.duration : 3200
    );
  }

  function triggerDownload(blob, filename) {
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = filename;
    link.rel = "noopener";
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.setTimeout(function () {
      URL.revokeObjectURL(url);
    }, 15000);
  }

  function hasEnabledMedications() {
    return store.medications.some(function (med) {
      return med.enabled && Core.normalizeTimes(med.times).length > 0;
    });
  }

  function findMedication(id) {
    return store.medications.find(function (med) {
      return med.id === id;
    }) || null;
  }

  function isMedicationValidForTime(med, time) {
    return !!med && med.enabled && Core.normalizeTimes(med.times).indexOf(time) !== -1;
  }

  function displayMedicationTimes(med) {
    const times = Core.normalizeTimes(med.times);
    return times.map(Core.displayTime).join(" · ");
  }

  function parseDoseKey(key) {
    const value = String(key || "");
    const index = value.lastIndexOf("@");
    if (index <= 0) return null;
    const medId = value.slice(0, index);
    const scheduledAt = Number(value.slice(index + 1));
    if (!medId || !Number.isFinite(scheduledAt)) return null;
    return { medId: medId, scheduledAt: scheduledAt };
  }

  /**
   * Core.pendingDoses() plus a short grace period after a snooze expires. This
   * keeps a snoozed reminder alive even if it was snoozed right at the end of
   * the normal two-hour alert window.
   */
  function alertableDoses(now) {
    const due = Core.pendingDoses(store.medications, store.history, now);
    const seen = new Set(due.map(function (dose) {
      return Core.doseKey(dose.medication.id, dose.scheduledAt);
    }));
    for (const key of Object.keys(store.snoozes)) {
      const until = store.snoozes[key];
      if (!(until <= now) || now - until > Core.SNOOZE_MS) continue;
      if (seen.has(key)) continue;
      const parsed = parseDoseKey(key);
      if (!parsed) continue;
      const med = findMedication(parsed.medId);
      if (!med || !med.enabled) continue;
      const time = Core.formatClock(parsed.scheduledAt);
      if (!isMedicationValidForTime(med, time)) continue;
      if (store.history.some(function (entry) {
        return entry.medId === med.id && entry.scheduledAt === parsed.scheduledAt;
      })) continue;
      due.push({
        medication: med,
        time: time,
        scheduledAt: parsed.scheduledAt,
        takenAt: null,
        status: "DUE"
      });
      seen.add(key);
    }
    due.sort(function (a, b) {
      return a.scheduledAt - b.scheduledAt;
    });
    return due;
  }

  // ---- Notification permission ---------------------------------------------

  function notificationSupported() {
    return "Notification" in window && window.isSecureContext;
  }

  function permissionState() {
    if (!notificationSupported()) return "unsupported";
    return Notification.permission;
  }

  async function registerServiceWorker() {
    if (!("serviceWorker" in navigator)) return null;
    try {
      const registration = await navigator.serviceWorker.register("./sw.js");
      swRegistration = registration;
      return registration;
    } catch (error) {
      console.warn("Service worker 註冊失敗", error);
      return null;
    }
  }

  async function getSwRegistration() {
    if (!("serviceWorker" in navigator)) return null;
    if (swRegistration) return swRegistration;
    try {
      swRegistration = await Promise.race([
        navigator.serviceWorker.ready,
        new Promise(function (resolve) {
          window.setTimeout(function () {
            resolve(null);
          }, 1800);
        })
      ]);
      return swRegistration;
    } catch (error) {
      return null;
    }
  }

  async function showBrowserNotification(title, options) {
    if (!notificationSupported() || Notification.permission !== "granted") return false;
    const registration = await getSwRegistration();
    try {
      if (registration && typeof registration.showNotification === "function") {
        await registration.showNotification(title, options);
        return true;
      }
      const notification = new Notification(title, options);
      if (options.tag) {
        fallbackNotifications.set(options.tag, notification);
        notification.onclose = function () {
          fallbackNotifications.delete(options.tag);
        };
      }
      notification.onclick = function () {
        window.focus();
        notification.close();
        handleReminderAction({ action: "open", data: options.data || {} });
      };
      return true;
    } catch (error) {
      console.warn("瀏覽器通知失敗", error);
      return false;
    }
  }

  async function closeNotificationsByTag(tag) {
    const fallback = fallbackNotifications.get(tag);
    if (fallback) {
      try {
        fallback.close();
      } catch (error) {
        // Ignore.
      }
      fallbackNotifications.delete(tag);
    }
    const registration = await getSwRegistration();
    if (!registration || typeof registration.getNotifications !== "function") return;
    try {
      const notifications = await registration.getNotifications({ tag: tag });
      notifications.forEach(function (notification) {
        notification.close();
      });
    } catch (error) {
      // Ignore.
    }
  }

  async function closeNotificationsForMedication(medId) {
    const registration = await getSwRegistration();
    if (!registration || typeof registration.getNotifications !== "function") return;
    try {
      const notifications = await registration.getNotifications();
      notifications.forEach(function (notification) {
        if (notification.data && notification.data.medId === medId) {
          notification.close();
        }
      });
    } catch (error) {
      // Ignore.
    }
  }

  async function closeAllNotifications() {
    const registration = await getSwRegistration();
    if (!registration || typeof registration.getNotifications !== "function") return;
    try {
      const notifications = await registration.getNotifications();
      notifications.forEach(function (notification) {
        notification.close();
      });
    } catch (error) {
      // Ignore.
    }
    fallbackNotifications.forEach(function (notification) {
      try {
        notification.close();
      } catch (error) {
        // Ignore.
      }
    });
    fallbackNotifications.clear();
  }

  async function requestNotifications() {
    if (!notificationSupported()) {
      showToast("呢個瀏覽器唔支援網頁通知，或者唔係 HTTPS");
      return;
    }
    try {
      const result = await Notification.requestPermission();
      lastNotificationPermission = result;
      updatePermissionBanner();
      renderSettingsPanel();
      if (result === "granted") {
        showToast("通知已開啟");
        await showTestNotification();
      } else if (result === "denied") {
        showToast("通知已被拒絕，可以用日曆提醒");
      } else {
        showToast("未開啟通知");
      }
    } catch (error) {
      showToast("開啟通知失敗");
    }
  }

  async function showTestNotification() {
    if (!notificationSupported() || Notification.permission !== "granted") {
      showToast("請先開啟通知權限");
      return false;
    }
    const shown = await showBrowserNotification("測試通知：提醒功能正常", {
      body: "如果你見到呢個通知，代表網頁通知已經設定好。",
      icon: APPLE_TOUCH_ICON,
      badge: BADGE_ICON,
      tag: "bpmed-test",
      renotify: false,
      data: { test: true }
    });
    showToast(shown ? "已發出測試通知，你應該會見到佢" : "發出通知失敗");
    return shown;
  }

  // ---- Sound ----------------------------------------------------------------

  function getAudioContext() {
    if (audioContext) return audioContext;
    const AudioContextClass = window.AudioContext || window.webkitAudioContext;
    if (!AudioContextClass) return null;
    try {
      audioContext = new AudioContextClass();
    } catch (error) {
      audioContext = null;
    }
    return audioContext;
  }

  function unlockAudio() {
    hasUserActivation = true;
    const context = getAudioContext();
    if (context && context.state === "suspended") {
      context.resume().catch(function () {
        // Ignore; browsers can still be unlocked on the next gesture.
      });
    }
  }

  function playAlertSound(force) {
    if (!force && store.meta.soundEnabled === false) return;
    const context = getAudioContext();
    if (!context) return;
    try {
      if (context.state === "suspended") {
        context.resume().catch(function () {
          // Ignore.
        });
      }
      const start = context.currentTime + 0.03;
      const frequencies = [880, 660, 880, 660];
      for (let index = 0; index < frequencies.length; index++) {
        const time = start + index * 0.32;
        const oscillator = context.createOscillator();
        const gain = context.createGain();
        oscillator.type = "sine";
        oscillator.frequency.value = frequencies[index];
        gain.gain.setValueAtTime(0.0001, time);
        gain.gain.exponentialRampToValueAtTime(0.18, time + 0.03);
        gain.gain.exponentialRampToValueAtTime(0.0001, time + 0.25);
        oscillator.connect(gain);
        gain.connect(context.destination);
        oscillator.start(time);
        oscillator.stop(time + 0.28);
      }
    } catch (error) {
      // Audio is best effort; notification / overlay still remind the user.
    }
  }

  // ---- Tabs & navigation ----------------------------------------------------

  function initialTab() {
    const hash = window.location.hash.replace(/^#/, "");
    return TAB_IDS.indexOf(hash) !== -1 ? hash : "today";
  }

  function setTab(tab, updateHash) {
    if (TAB_IDS.indexOf(tab) === -1) tab = "today";
    currentTab = tab;
    panels.forEach(function (panel) {
      panel.hidden = panel.id !== "panel-" + tab;
    });
    tabButtons.forEach(function (button) {
      const active = button.dataset.tab === tab;
      button.classList.toggle("is-active", active);
      if (active) button.setAttribute("aria-current", "page");
      else button.removeAttribute("aria-current");
    });
    if (updateHash) {
      window.history.replaceState(
        null,
        "",
        window.location.pathname + window.location.search + "#" + tab
      );
    }
    window.scrollTo({ top: 0, behavior: "auto" });
  }

  // ---- Rendering ------------------------------------------------------------

  function updatePermissionBanner() {
    if (!hasEnabledMedications() || notificationSupported() && Notification.permission === "granted" || store.meta.calendarExported) {
      ui.permissionBanner.hidden = true;
      permissionBannerAction = null;
      return;
    }

    const permission = permissionState();
    ui.permissionBanner.hidden = false;
    if (permission === "unsupported") {
      ui.permissionBannerTitle.textContent = "瀏覽器唔支援通知";
      ui.permissionBannerText.textContent = "可以用日曆提醒，或者開住呢個頁面。";
      ui.permissionBannerBtn.textContent = "下載日曆";
      permissionBannerAction = downloadCalendar;
    } else if (permission === "default") {
      ui.permissionBannerTitle.textContent = "通知未開啟";
      ui.permissionBannerText.textContent = "允許通知之後，頁面開住時到鐘會彈通知提示。";
      ui.permissionBannerBtn.textContent = "開啟通知";
      permissionBannerAction = requestNotifications;
    } else {
      ui.permissionBannerTitle.textContent = "通知已被拒絕";
      ui.permissionBannerText.textContent = "請去瀏覽器嘅網站設定開啟通知；亦可以用日曆提醒。";
      ui.permissionBannerBtn.textContent = "查看設定";
      permissionBannerAction = function () {
        setTab("settings");
      };
    }
  }

  function updateCalendarHint() {
    ui.calendarHint.hidden = !hasEnabledMedications() || !!store.meta.calendarExported;
  }

  function updateNextCard(now) {
    const pending = Core.pendingDue(store.medications, store.history, now);
    if (pending) {
      ui.nextLabel.textContent = "而家要食藥";
      ui.nextTime.textContent = pending.medication.name;
      const parts = [];
      if (pending.medication.dosage) parts.push(pending.medication.dosage);
      parts.push("原定 " + Core.displayTime(pending.time));
      parts.push("未確認已食");
      ui.nextDetail.textContent = parts.join(" · ");
      return;
    }

    const next = Core.nextDose(store.medications, now);
    if (!next) {
      ui.nextLabel.textContent = "下次食藥";
      ui.nextTime.textContent = "未設定";
      ui.nextDetail.textContent = store.medications.length === 0
        ? "撳下面「新增藥物」開始設定"
        : "冇啟用中嘅藥物提醒";
      return;
    }
    ui.nextLabel.textContent = "下次食藥";
    ui.nextTime.textContent = Core.formatDisplayDay(next.scheduledAt, now);
    const parts = [next.medication.name];
    if (next.medication.dosage) parts.push(next.medication.dosage);
    parts.push(Core.countdown(next.scheduledAt, now));
    ui.nextDetail.textContent = parts.join(" · ");
  }

  function statusClassName(status) {
    if (status === "TAKEN") return "status-taken";
    if (status === "DUE") return "status-due";
    if (status === "MISSED") return "status-missed";
    return "status-upcoming";
  }

  function statusText(dose) {
    if (dose.status === "TAKEN") {
      return "已食 " + (dose.takenAt ? Core.formatClock(dose.takenAt) : "");
    }
    if (dose.status === "DUE") return "未食 · 撳一下確認";
    if (dose.status === "MISSED") return "已錯過 · 撳一下補記";
    return "未夠鐘";
  }

  function createDoseCard(dose, previousDay) {
    const card = document.createElement("div");
    card.className = "dose-card is-" + dose.status.toLowerCase();
    card.setAttribute("role", "listitem");

    const time = document.createElement("div");
    time.className = "dose-time";
    time.textContent = dose.time;

    const body = document.createElement("div");
    body.className = "dose-body";

    const name = document.createElement("div");
    name.className = "dose-name";
    name.textContent = dose.medication.name;
    body.appendChild(name);

    const metaParts = [];
    if (dose.medication.dosage) metaParts.push(dose.medication.dosage);
    if (dose.medication.note) metaParts.push(dose.medication.note);
    if (previousDay) metaParts.push("昨晚未確認");
    if (metaParts.length > 0) {
      const meta = document.createElement("div");
      meta.className = "dose-meta";
      meta.textContent = metaParts.join(" · ");
      body.appendChild(meta);
    }

    let status;
    if (dose.status === "DUE" || dose.status === "MISSED") {
      status = document.createElement("button");
      status.type = "button";
      status.addEventListener("click", function () {
        confirmTaken(dose);
      });
    } else {
      status = document.createElement("span");
    }
    status.className = "status-chip " + statusClassName(dose.status);
    status.textContent = statusText(dose);
    if (status.tagName === "BUTTON") {
      status.setAttribute(
        "aria-label",
        (dose.status === "MISSED" ? "補記已食藥：" : "確認已食藥：") + dose.medication.name
      );
    }
    body.appendChild(status);

    card.appendChild(time);
    card.appendChild(body);
    return card;
  }

  function renderTodayPanel(now, due) {
    const todayKey = Core.localDateKey(now);
    const doses = Core.todayDoses(store.medications, store.history, now);
    const pending = due || Core.pendingDoses(store.medications, store.history, now);
    const previousDay = pending.filter(function (dose) {
      return Core.localDateKey(dose.scheduledAt) !== todayKey;
    });
    const takenCount = doses.filter(function (dose) {
      return dose.status === "TAKEN";
    }).length;

    ui.todayDate.textContent = Core.formatDateHeader(now);
    const summaryParts = [];
    if (doses.length > 0) summaryParts.push("今日 " + doses.length + " 次 · 已食 " + takenCount + " 次");
    if (previousDay.length > 0) summaryParts.push("昨晚 " + previousDay.length + " 劑未確認");
    ui.todaySummary.textContent = summaryParts.join(" · ");

    ui.todayList.replaceChildren();
    previousDay.forEach(function (dose) {
      ui.todayList.appendChild(createDoseCard(dose, true));
    });
    doses.forEach(function (dose) {
      ui.todayList.appendChild(createDoseCard(dose, false));
    });

    const isEmpty = previousDay.length === 0 && doses.length === 0;
    ui.todayEmpty.hidden = !isEmpty;
    ui.todayEmpty.querySelector("p").textContent = store.medications.length === 0
      ? "今日未有食藥提醒。"
      : "今日未有啟用中嘅食藥提醒。";
  }

  function renderMedsPanel() {
    ui.medsList.replaceChildren();
    ui.medsEmpty.hidden = store.medications.length > 0;

    store.medications.forEach(function (med) {
      const card = document.createElement("div");
      card.className = "med-card" + (med.enabled ? "" : " is-disabled");

      const main = document.createElement("button");
      main.type = "button";
      main.className = "med-main";
      main.setAttribute("aria-label", "編輯 " + med.name);

      const name = document.createElement("span");
      name.className = "med-name";
      name.textContent = med.name;
      main.appendChild(name);

      const dose = document.createElement("span");
      dose.className = "med-dose";
      dose.textContent = med.dosage || "未填份量";
      main.appendChild(dose);

      const times = document.createElement("span");
      times.className = "med-times";
      times.textContent = med.enabled
        ? "每日 " + displayMedicationTimes(med)
        : "已暫停提醒";
      main.appendChild(times);

      const noteText = med.enabled
        ? med.note
        : "原本時間：" + displayMedicationTimes(med);
      if (noteText) {
        const note = document.createElement("span");
        note.className = "med-note";
        note.textContent = noteText;
        main.appendChild(note);
      }
      main.addEventListener("click", function () {
        openMedDialog(med.id);
      });

      const switchWrap = document.createElement("div");
      switchWrap.className = "med-switch";
      const toggle = document.createElement("input");
      toggle.type = "checkbox";
      toggle.className = "switch";
      toggle.checked = med.enabled;
      toggle.setAttribute("aria-label", "開啟或暫停 " + med.name + " 提醒");
      toggle.addEventListener("change", function () {
        toggleMedication(med.id, toggle.checked);
      });
      switchWrap.appendChild(toggle);

      card.appendChild(main);
      card.appendChild(switchWrap);
      ui.medsList.appendChild(card);
    });
  }

  function renderHistoryPanel() {
    const history = Core.historyPrune(store.history, Date.now());
    const descending = history.slice().sort(function (a, b) {
      return b.takenAt - a.takenAt;
    });
    ui.historySummary.textContent = "共 " + history.length + " 次食藥記錄";
    ui.historyEmpty.hidden = history.length > 0;
    ui.historyList.replaceChildren();

    if (history.length === 0) return;

    const groups = new Map();
    for (const entry of descending) {
      const key = Core.localDateKey(entry.takenAt);
      if (!groups.has(key)) groups.set(key, []);
      groups.get(key).push(entry);
    }

    const keys = Array.from(groups.keys()).sort().reverse();
    for (const key of keys) {
      const entries = groups.get(key);
      const day = document.createElement("div");
      day.className = "history-day";

      const head = document.createElement("div");
      head.className = "history-day-head";
      head.textContent = Core.formatDateHeader(entries[0].takenAt) + "（" + entries.length + " 次）";
      day.appendChild(head);

      for (const entry of entries) {
        const row = document.createElement("div");
        row.className = "history-row";

        const clock = document.createElement("div");
        clock.className = "history-clock";
        clock.textContent = Core.formatClock(entry.takenAt);
        row.appendChild(clock);

        const body = document.createElement("div");
        body.className = "history-body";

        const medName = document.createElement("div");
        medName.className = "history-med";
        medName.textContent = entry.medName || "藥物";
        body.appendChild(medName);

        const detail = document.createElement("div");
        detail.className = "history-detail";
        const parts = [];
        if (entry.dosage) parts.push(entry.dosage);
        const scheduledLabel = Core.displayTime(entry.time || Core.formatClock(entry.scheduledAt));
        const lateness = Core.formatLateness(entry.takenAt, entry.scheduledAt);
        parts.push("應食 " + scheduledLabel + (lateness ? "（" + lateness + "）" : ""));
        detail.textContent = parts.join(" · ");
        body.appendChild(detail);

        row.appendChild(body);
        day.appendChild(row);
      }
      ui.historyList.appendChild(day);
    }
  }

  function installHintText() {
    if (isStandalone()) return "已經安裝咗，可以由主畫面打開。";
    if (installPrompt) return "撳「安裝 App」就可以加到主畫面。";
    return "iPhone：Safari 分享掣 → 加入主畫面。Android Chrome：右上角 ⋮ → 安裝應用程式或加入主畫面。";
  }

  function renderSettingsPanel() {
    const permission = permissionState();
    const statusOk = permission === "granted";
    const statusWarn = permission === "default";

    ui.notifStatus.textContent = permission === "granted"
      ? "已開啟通知"
      : permission === "denied"
        ? "通知已被拒絕"
        : permission === "unsupported"
          ? "唔支援網頁通知"
          : "通知未開啟";
    ui.notifStatus.className = "status-line " + (statusOk ? "status-ok" : statusWarn ? "status-warn" : "status-bad");

    ui.notifHint.textContent = permission === "granted"
      ? "頁面／PWA 開住嗰陣，到鐘會彈通知。關咗頁面之後就要靠日曆提醒。"
      : permission === "denied"
        ? "你之前拒絕咗通知。請去瀏覽器嘅網站設定（網址左邊嘅鎖頭圖示）→ 通知 → 允許，然後重新載入呢頁。"
        : permission === "unsupported"
          ? "呢個瀏覽器唔支援網頁通知，或者你而家唔係用 HTTPS。可以改用日曆提醒。"
          : "撳「開啟通知」之後，瀏覽器會問你允唔允許。";

    ui.requestNotifBtn.hidden = permission !== "default";
    ui.requestNotifBtn.disabled = permission !== "default";
    ui.testNotifBtn.disabled = permission !== "granted";
    ui.soundToggle.checked = store.meta.soundEnabled !== false;
    ui.largeTextToggle.checked = store.meta.largeText === true;

    ui.installBtn.hidden = !installPrompt || isStandalone();
    ui.installHint.textContent = installHintText();
  }

  function computeTodaySignature(now, due) {
    const doses = Core.todayDoses(store.medications, store.history, now);
    const pending = due || Core.pendingDoses(store.medications, store.history, now);
    return [
      Core.localDateKey(now),
      doses.map(function (dose) {
        return [dose.medication.id, dose.scheduledAt, dose.status, dose.takenAt || 0].join(":");
      }).join(","),
      pending.map(function (dose) {
        return [dose.medication.id, dose.scheduledAt].join(":");
      }).join(","),
      store.medications.length,
      store.history.length
    ].join("|");
  }

  function renderAll() {
    applyTextSize();
    const now = Date.now();
    const due = Core.pendingDoses(store.medications, store.history, now);
    lastNotificationPermission = permissionState();
    updatePermissionBanner();
    updateCalendarHint();
    updateNextCard(now);
    renderTodayPanel(now, due);
    renderMedsPanel();
    renderHistoryPanel();
    renderSettingsPanel();
    updateInstallUI();
    lastTodaySignature = computeTodaySignature(now, due);
  }

  // ---- Reminder engine (web) ------------------------------------------------

  function showAlarm(dose) {
    if (!dose) return;
    activeAlarm = {
      medId: dose.medication.id,
      time: dose.time,
      scheduledAt: dose.scheduledAt,
      doseKey: Core.doseKey(dose.medication.id, dose.scheduledAt)
    };
    ui.alarmTime.textContent = Core.displayTime(dose.time);
    ui.alarmMed.textContent = dose.medication.name;
    ui.alarmDose.textContent = dose.medication.dosage || "請跟醫生指示服用";
    ui.alarmNote.textContent = dose.medication.note || "";
    ui.alarmNote.hidden = !dose.medication.note;
    if (!ui.alarmDialog.open) {
      ui.alarmDialog.showModal();
    }
  }

  function hideAlarm() {
    activeAlarm = null;
    if (ui.alarmDialog.open) ui.alarmDialog.close();
  }

  function showNextDueAlarmIfAny() {
    if (ui.alarmDialog.open) return;
    const now = Date.now();
    const due = alertableDoses(now).filter(function (dose) {
      const until = store.snoozes[Core.doseKey(dose.medication.id, dose.scheduledAt)];
      return !(until && until > now);
    });
    if (due.length > 0) showAlarm(due[0]);
  }

  function isAlarmStillValid(alarm, now) {
    if (!alarm) return false;
    const med = findMedication(alarm.medId);
    if (!isMedicationValidForTime(med, alarm.time)) return false;
    if (store.history.some(function (entry) {
      return entry.medId === alarm.medId && entry.scheduledAt === alarm.scheduledAt;
    })) return false;
    const snoozeUntil = store.snoozes[alarm.doseKey];
    if (snoozeUntil && snoozeUntil > now) return false;
    return true;
  }

  function showDoseNotification(dose) {
    const data = {
      doseKey: Core.doseKey(dose.medication.id, dose.scheduledAt),
      medId: dose.medication.id,
      time: dose.time,
      scheduledAt: dose.scheduledAt
    };
    const body = dose.medication.name +
      (dose.medication.dosage ? " · " + dose.medication.dosage : "") +
      "\n原定 " + Core.displayTime(dose.time);
    showBrowserNotification("食藥時間到了", {
      body: body,
      icon: APPLE_TOUCH_ICON,
      badge: BADGE_ICON,
      tag: "bpmed-dose-" + data.doseKey,
      renotify: true,
      requireInteraction: true,
      data: data,
      actions: [
        { action: "taken", title: "已食藥" },
        { action: "snooze", title: "遲 10 分鐘" }
      ]
    });
  }

  function tick() {
    const now = Date.now();
    let snoozeChanged = false;
    for (const key of Object.keys(store.snoozes)) {
      if (store.snoozes[key] <= now - Core.SNOOZE_MS) {
        delete store.snoozes[key];
        snoozeChanged = true;
      }
    }
    if (snoozeChanged) saveStore();

    const permission = permissionState();
    if (permission !== lastNotificationPermission) {
      lastNotificationPermission = permission;
      updatePermissionBanner();
      renderSettingsPanel();
    }

    if (ui.alarmDialog.open && activeAlarm && !isAlarmStillValid(activeAlarm, now)) {
      hideAlarm();
    }

    const due = alertableDoses(now);
    let fired = false;
    for (const dose of due) {
      const key = Core.doseKey(dose.medication.id, dose.scheduledAt);
      const snoozeUntil = store.snoozes[key];
      if (snoozeUntil && snoozeUntil > now) continue;
      const last = alertLog.get(key);
      if (!last || now - last >= Core.REPEAT_INTERVAL_MS) {
        alertLog.set(key, now);
        fired = true;
        showDoseNotification(dose);
        if (!ui.alarmDialog.open) showAlarm(dose);
      }
    }

    if (fired) {
      playAlertSound(false);
      if (hasUserActivation) {
        try {
          if (navigator.vibrate) navigator.vibrate([400, 200, 400]);
        } catch (error) {
          // Vibration is best effort and may be blocked by the browser.
        }
      }
    }

    const dayKey = Core.localDateKey(now);
    if (dayKey !== lastDayKey) {
      lastDayKey = dayKey;
      renderAll();
      return;
    }

    updateNextCard(now);
    const signature = computeTodaySignature(now, due);
    if (signature !== lastTodaySignature) {
      lastTodaySignature = signature;
      renderTodayPanel(now, due);
    }
  }

  function markTaken(medId, time, scheduledAt) {
    const med = findMedication(medId);
    const normalizedTime = Core.normalizeTime(time);
    if (!med || !normalizedTime || !isMedicationValidForTime(med, normalizedTime)) {
      showToast("呢次提醒已經無效");
      return false;
    }
    const numericScheduledAt = Number(scheduledAt);
    if (!Number.isFinite(numericScheduledAt)) return false;

    const key = Core.doseKey(medId, numericScheduledAt);
    const exists = store.history.some(function (entry) {
      return entry.medId === medId && entry.scheduledAt === numericScheduledAt;
    });

    let newEntry = null;
    if (!exists) {
      newEntry = {
        medId: medId,
        medName: med.name,
        dosage: med.dosage || "",
        time: normalizedTime,
        scheduledAt: numericScheduledAt,
        takenAt: Date.now()
      };
      store.history.push(newEntry);
      store.history = Core.historyPrune(store.history, Date.now());
    }

    delete store.snoozes[key];
    alertLog.delete(key);
    saveStore();
    if (activeAlarm && activeAlarm.doseKey === key) hideAlarm();
    closeNotificationsByTag("bpmed-dose-" + key);
    renderAll();
    showNextDueAlarmIfAny();
    if (exists) {
      showToast("呢次已經記錄過");
    } else if (newEntry) {
      showToast("已記錄：已食藥", {
        actionLabel: "撤銷",
        duration: 8000,
        onAction: function () {
          undoTaken(newEntry);
        }
      });
    }
    return true;
  }

  function undoTaken(entry) {
    if (!entry) return;
    const before = store.history.length;
    store.history = store.history.filter(function (item) {
      return !(
        item.medId === entry.medId &&
        item.scheduledAt === entry.scheduledAt &&
        item.takenAt === entry.takenAt
      );
    });
    if (store.history.length === before) return;
    saveStore();
    renderAll();
    showToast("已撤銷已食記錄");
    tick();
  }

  function snoozeDose(medId, time, scheduledAt) {
    const med = findMedication(medId);
    const normalizedTime = Core.normalizeTime(time);
    if (!med || !normalizedTime || !isMedicationValidForTime(med, normalizedTime)) {
      showToast("呢次提醒已經無效");
      return false;
    }
    const numericScheduledAt = Number(scheduledAt);
    if (!Number.isFinite(numericScheduledAt)) return false;

    const key = Core.doseKey(medId, numericScheduledAt);
    const alreadyTaken = store.history.some(function (entry) {
      return entry.medId === medId && entry.scheduledAt === numericScheduledAt;
    });
    if (alreadyTaken) {
      if (activeAlarm && activeAlarm.doseKey === key) hideAlarm();
      closeNotificationsByTag("bpmed-dose-" + key);
      return false;
    }

    store.snoozes[key] = Date.now() + Core.SNOOZE_MS;
    alertLog.delete(key);
    saveStore();
    if (activeAlarm && activeAlarm.doseKey === key) hideAlarm();
    closeNotificationsByTag("bpmed-dose-" + key);
    renderAll();
    showNextDueAlarmIfAny();
    showToast("好，10 分鐘後再提你");
    return true;
  }

  // ---- Dialogs --------------------------------------------------------------

  function showConfirm(options) {
    ui.confirmTitle.textContent = options.title || "確認";
    ui.confirmMessage.textContent = options.message || "";
    ui.confirmOkBtn.textContent = options.okLabel || "確定";
    ui.confirmOkBtn.className = "btn " + (options.danger ? "btn-danger" : "btn-primary");
    confirmAction = options.onConfirm || null;
    if (!ui.confirmDialog.open) ui.confirmDialog.showModal();
  }

  function showMedError(message) {
    ui.medError.textContent = message;
    ui.medError.hidden = false;
  }

  function hideMedError() {
    ui.medError.hidden = true;
    ui.medError.textContent = "";
  }

  function readTimesFromDialog() {
    return Array.from(ui.timesList.querySelectorAll("input[type='time']")).map(function (input) {
      return input.value;
    });
  }

  function appendTimeRow(value) {
    const row = document.createElement("div");
    row.className = "time-row";
    const input = document.createElement("input");
    input.type = "time";
    input.required = true;
    input.value = Core.normalizeTime(value) || "08:00";
    input.setAttribute("aria-label", "食藥時間");
    const remove = document.createElement("button");
    remove.type = "button";
    remove.className = "icon-btn time-remove";
    remove.setAttribute("aria-label", "移除時間");
    remove.textContent = "×";
    remove.addEventListener("click", function () {
      if (ui.timesList.children.length <= 1) {
        showToast("最少要有一個食藥時間");
        return;
      }
      row.remove();
    });
    row.appendChild(input);
    row.appendChild(remove);
    ui.timesList.appendChild(row);
    return input;
  }

  function suggestTime() {
    const times = readTimesFromDialog().map(Core.normalizeTime).filter(Boolean);
    const presets = ["08:00", "20:00", "12:00", "18:00", "09:00", "21:00"];
    for (const preset of presets) {
      if (times.indexOf(preset) === -1) return preset;
    }
    return Core.formatClock(Date.now());
  }

  function openMedDialog(medId) {
    hideMedError();
    ui.medName.classList.remove("invalid");
    if (medId) {
      const med = findMedication(medId);
      if (!med) {
        showToast("搵唔到呢種藥物");
        return;
      }
      editingMedId = med.id;
      ui.medDialogTitle.textContent = "編輯藥物";
      ui.medName.value = med.name;
      ui.medDosage.value = med.dosage;
      ui.medNote.value = med.note;
      ui.medEnabled.checked = med.enabled;
      ui.deleteMedBtn.hidden = false;
      ui.timesList.replaceChildren();
      const times = Core.normalizeTimes(med.times);
      (times.length > 0 ? times : ["08:00"]).forEach(function (time) {
        appendTimeRow(time);
      });
    } else {
      editingMedId = null;
      ui.medDialogTitle.textContent = "新增藥物";
      ui.medName.value = "";
      ui.medDosage.value = "";
      ui.medNote.value = "";
      ui.medEnabled.checked = true;
      ui.deleteMedBtn.hidden = true;
      ui.timesList.replaceChildren();
      appendTimeRow("08:00");
    }
    if (!ui.medDialog.open) ui.medDialog.showModal();
    ui.medName.focus();
  }

  function closeMedDialog() {
    editingMedId = null;
    hideMedError();
    if (ui.medDialog.open) ui.medDialog.close();
  }

  function saveMedication() {
    hideMedError();
    const name = ui.medName.value.trim();
    if (!name) {
      showMedError("請輸入藥名");
      ui.medName.focus();
      return;
    }
    const rawTimes = readTimesFromDialog();
    if (rawTimes.length === 0 || rawTimes.some(function (value) { return !Core.normalizeTime(value); })) {
      showMedError("請最少設定一個有效嘅食藥時間");
      return;
    }
    const times = Core.normalizeTimes(rawTimes);
    if (times.length === 0) {
      showMedError("請最少設定一個有效嘅食藥時間");
      return;
    }
    const dosage = ui.medDosage.value.trim();
    const note = ui.medNote.value.trim();
    const enabled = ui.medEnabled.checked;

    if (editingMedId) {
      const med = findMedication(editingMedId);
      if (!med) {
        showToast("搵唔到呢種藥物");
        return;
      }
      Object.assign(med, { name: name, dosage: dosage, note: note, times: times, enabled: enabled });
    } else {
      store.medications.push({
        id: newId(),
        name: name,
        dosage: dosage,
        note: note,
        times: times,
        enabled: enabled
      });
    }
    store.meta.calendarExported = false;
    saveStore();
    closeMedDialog();
    renderAll();
    tick();
    showToast("已儲存，提醒時間已更新");
  }

  function deleteEditingMedication() {
    if (!editingMedId) return;
    const med = findMedication(editingMedId);
    if (!med) {
      closeMedDialog();
      return;
    }
    const id = med.id;
    showConfirm({
      title: "刪除藥物",
      message: "刪除「" + med.name + "」之後，相關提醒同未確認通知都會取消，但已食記錄會保留。",
      okLabel: "刪除",
      danger: true,
      onConfirm: function () {
        store.medications = store.medications.filter(function (item) {
          return item.id !== id;
        });
        Object.keys(store.snoozes).forEach(function (key) {
          if (key.indexOf(id + "@") === 0) delete store.snoozes[key];
        });
        for (const key of Array.from(alertLog.keys())) {
          if (key.indexOf(id + "@") === 0) alertLog.delete(key);
        }
        store.meta.calendarExported = false;
        saveStore();
        closeMedDialog();
        if (activeAlarm && activeAlarm.medId === id) hideAlarm();
        closeNotificationsForMedication(id);
        renderAll();
        tick();
        showToast("已刪除");
      }
    });
  }

  function confirmTaken(dose) {
    const message = dose.medication.name +
      (dose.medication.dosage ? "（" + dose.medication.dosage + "）" : "") +
      "\n原定時間：" + Core.displayTime(dose.time) +
      (dose.status === "MISSED"
        ? "\n呢次提醒已經過咗時段，仍然想記錄為已食？"
        : "\n係咪已經食咗？");
    showConfirm({
      title: dose.status === "MISSED" ? "補記已食藥" : "確認已食藥",
      message: message,
      okLabel: "已食藥",
      onConfirm: function () {
        markTaken(dose.medication.id, dose.time, dose.scheduledAt);
      }
    });
  }

  function toggleMedication(medId, enabled) {
    const med = findMedication(medId);
    if (!med) return;
    med.enabled = enabled;
    store.meta.calendarExported = false;
    if (!enabled) {
      Object.keys(store.snoozes).forEach(function (key) {
        if (key.indexOf(medId + "@") === 0) delete store.snoozes[key];
      });
      for (const key of Array.from(alertLog.keys())) {
        if (key.indexOf(medId + "@") === 0) alertLog.delete(key);
      }
      if (activeAlarm && activeAlarm.medId === medId) hideAlarm();
      closeNotificationsForMedication(medId);
    }
    saveStore();
    renderAll();
    tick();
    showToast(enabled ? "已開啟提醒" : "已暫停提醒");
  }

  // ---- Notification click handling ----------------------------------------

  function handleReminderAction(message) {
    const action = message.action || "open";
    const data = message.data || {};
    if (action === "taken" || action === "snooze") {
      const scheduledAt = Number(data.scheduledAt);
      if (!data.medId || !data.time || !Number.isFinite(scheduledAt)) return;
      if (action === "taken") markTaken(data.medId, data.time, scheduledAt);
      else snoozeDose(data.medId, data.time, scheduledAt);
      return;
    }
    setTab("today", true);
    showNextDueAlarmIfAny();
    tick();
  }

  function consumeUrlAction() {
    const params = new URLSearchParams(window.location.search);
    const action = params.get("action");
    if (!action) return;
    const data = {
      medId: params.get("medId") || "",
      time: params.get("time") || "",
      scheduledAt: Number(params.get("scheduledAt") || 0),
      doseKey: params.get("doseKey") || ""
    };
    ["action", "medId", "time", "scheduledAt", "doseKey"].forEach(function (key) {
      params.delete(key);
    });
    const remaining = params.toString();
    window.history.replaceState(
      null,
      "",
      window.location.pathname + (remaining ? "?" + remaining : "") + "#today"
    );
    lastDayKey = Core.localDateKey(Date.now());
    handleReminderAction({ action: action, data: data });
  }

  // ---- Shareable setup link -------------------------------------------------

  function buildShareUrl() {
    const url = new URL(window.location.href);
    url.search = "";
    url.hash = "#setup=" + Core.encodeSharePayload(store.medications);
    return url.href;
  }

  async function shareSetup() {
    if (store.medications.length === 0) {
      showToast("未有藥物設定可以分享");
      return;
    }
    const url = buildShareUrl();
    if (navigator.share) {
      try {
        await navigator.share({
          title: "血壓藥提提你：食藥設定",
          text: "打開呢個連結，就可以將食藥設定匯入你部手機。",
          url: url
        });
        return;
      } catch (error) {
        if (error && error.name === "AbortError") return;
        // Fall back to copying the link.
      }
    }
    try {
      if (!navigator.clipboard || typeof navigator.clipboard.writeText !== "function") {
        throw new Error("Clipboard unavailable");
      }
      await navigator.clipboard.writeText(url);
      showToast("已複製設定連結，可以傳畀老豆部手機");
    } catch (error) {
      window.prompt("複製呢個設定連結：", url);
    }
  }

  /**
   * Reads a #setup=... fragment, removes it from the address bar and returns
   * fresh medications (new IDs) ready for the import confirmation dialog.
   */
  function readSetupShare() {
    const rawHash = window.location.hash.replace(/^#/, "");
    if (rawHash.indexOf("setup=") !== 0) return null;
    const encoded = rawHash.slice("setup=".length);
    window.history.replaceState(
      null,
      "",
      window.location.pathname + window.location.search + "#today"
    );
    const shared = Core.decodeSharePayload(encoded);
    if (!shared || shared.length === 0) {
      showToast("分享連結無效，或者冇藥物設定");
      return null;
    }
    const usedIds = new Set();
    const medications = [];
    for (const item of shared) {
      const med = normalizeMedication(Object.assign({}, item, { id: newId() }), usedIds);
      if (med && med.times.length > 0) {
        medications.push(med);
        usedIds.add(med.id);
      }
    }
    if (medications.length === 0) {
      showToast("分享連結無效，或者冇藥物設定");
      return null;
    }
    return medications;
  }

  function promptSetupImport(medications) {
    const preview = medications.slice(0, 4).map(function (med) {
      return "• " + med.name + "：" + displayMedicationTimes(med);
    }).join("\n");
    const extra = medications.length > 4
      ? "\n…另外 " + (medications.length - 4) + " 種藥物"
      : "";
    showConfirm({
      title: "匯入分享嘅食藥設定",
      message: "呢個連結有 " + medications.length + " 種藥物設定：\n" +
        preview + extra +
        "\n\n匯入會取代目前嘅藥物設定，食藥記錄會保留。",
      okLabel: "匯入",
      onConfirm: function () {
        applyImportedMedications(medications);
      }
    });
  }

  function applyImportedMedications(medications) {
    store.medications = medications;
    store.snoozes = {};
    store.meta.calendarExported = false;
    alertLog.clear();
    activeAlarm = null;
    hideAlarm();
    closeAllNotifications();
    saveStore();
    renderAll();
    setTab("meds", true);
    tick();
    showToast("已匯入 " + medications.length + " 種藥物設定");
  }

  // ---- Calendar / backup ----------------------------------------------------

  function downloadCalendar() {
    const ics = Core.generateIcs(store.medications, Date.now());
    if (!ics) {
      showToast("未有啟用中嘅藥物提醒");
      return;
    }
    triggerDownload(
      new Blob([ics], { type: "text/calendar;charset=utf-8" }),
      "bp-med-reminder-calendar.ics"
    );
    store.meta.calendarExported = true;
    saveStore();
    updatePermissionBanner();
    updateCalendarHint();
    renderSettingsPanel();
    showToast("已下載日曆提醒；記得用手機日曆匯入。");
  }

  function exportBackup() {
    const payload = {
      app: "bp-med-reminder-web",
      version: 1,
      exportedAt: new Date().toISOString(),
      medications: store.medications,
      history: store.history,
      snoozes: store.snoozes,
      meta: store.meta
    };
    triggerDownload(
      new Blob([JSON.stringify(payload, null, 2)], { type: "application/json;charset=utf-8" }),
      "bp-med-reminder-backup-" + Core.localDateKey(Date.now()) + ".json"
    );
    showToast("已匯出備份");
  }

  function importBackup(file) {
    if (!file) return;
    file.text().then(function (text) {
      let raw;
      try {
        raw = JSON.parse(text);
      } catch (error) {
        showToast("備份檔格式唔啱");
        return;
      }
      const imported = normalizeStore(raw);
      if (imported.medications.length === 0 && imported.history.length === 0) {
        showToast("備份入面冇藥物或記錄");
        return;
      }
      showConfirm({
        title: "匯入備份",
        message: "會用備份入面嘅 " + imported.medications.length + " 種藥物同 " +
          imported.history.length + " 條記錄，取代目前資料。\n確定？",
        okLabel: "匯入",
        danger: true,
        onConfirm: function () {
          imported.meta.calendarExported = false;
          store = imported;
          alertLog.clear();
          activeAlarm = null;
          hideAlarm();
          saveStore();
          renderAll();
          tick();
          showToast("已匯入備份");
        }
      });
    }).catch(function () {
      showToast("讀取備份檔失敗");
    });
  }

  function confirmClearData() {
    showConfirm({
      title: "清除所有資料",
      message: "會刪除所有藥物、食藥記錄同設定，冇得復原。\n確定？",
      okLabel: "清除",
      danger: true,
      onConfirm: function () {
        store = emptyStore();
        alertLog.clear();
        activeAlarm = null;
        hideAlarm();
        saveStore();
        closeAllNotifications();
        renderAll();
        showToast("已清除所有資料");
      }
    });
  }

  // ---- Install prompt -------------------------------------------------------

  function isStandalone() {
    return (window.matchMedia && window.matchMedia("(display-mode: standalone)").matches) ||
      window.navigator.standalone === true;
  }

  function updateInstallUI() {
    const canInstall = !!installPrompt && !isStandalone();
    ui.installHeaderBtn.hidden = !canInstall;
    ui.installBtn.hidden = !canInstall;
    ui.installHint.textContent = installHintText();
  }

  async function installApp() {
    if (!installPrompt) {
      setTab("settings");
      return;
    }
    const prompt = installPrompt;
    installPrompt = null;
    try {
      prompt.prompt();
      await prompt.userChoice;
    } catch (error) {
      // Ignore; the install hint remains available in Settings.
    }
    updateInstallUI();
  }

  // ---- Event wiring & start -------------------------------------------------

  function bindEvents() {
    tabButtons.forEach(function (button) {
      button.addEventListener("click", function () {
        setTab(button.dataset.tab, true);
      });
    });
    window.addEventListener("hashchange", function () {
      setTab(initialTab(), false);
    });

    ui.permissionBannerBtn.addEventListener("click", function () {
      if (permissionBannerAction) permissionBannerAction();
    });
    ui.calendarHintBtn.addEventListener("click", downloadCalendar);
    ui.todayAddBtn.addEventListener("click", function () {
      openMedDialog(null);
    });
    ui.addMedBtn.addEventListener("click", function () {
      openMedDialog(null);
    });
    ui.requestNotifBtn.addEventListener("click", requestNotifications);
    ui.testNotifBtn.addEventListener("click", showTestNotification);
    ui.downloadIcsBtn.addEventListener("click", downloadCalendar);
    ui.testSoundBtn.addEventListener("click", function () {
      unlockAudio();
      playAlertSound(true);
      showToast("應該會聽到響聲");
    });
    ui.soundToggle.addEventListener("change", function () {
      store.meta.soundEnabled = ui.soundToggle.checked;
      saveStore();
    });
    ui.largeTextToggle.addEventListener("change", function () {
      store.meta.largeText = ui.largeTextToggle.checked;
      applyTextSize();
      saveStore();
      showToast(ui.largeTextToggle.checked ? "已開啟特大字模式" : "已還原標準字體");
    });
    ui.shareSetupBtn.addEventListener("click", shareSetup);
    ui.installHeaderBtn.addEventListener("click", installApp);
    ui.installBtn.addEventListener("click", installApp);
    ui.exportDataBtn.addEventListener("click", exportBackup);
    ui.importDataBtn.addEventListener("click", function () {
      ui.importFileInput.click();
    });
    ui.importFileInput.addEventListener("change", function () {
      const file = ui.importFileInput.files && ui.importFileInput.files[0];
      ui.importFileInput.value = "";
      importBackup(file);
    });
    ui.clearDataBtn.addEventListener("click", confirmClearData);

    ui.medForm.addEventListener("submit", function (event) {
      event.preventDefault();
      saveMedication();
    });
    ui.medName.addEventListener("input", function () {
      hideMedError();
    });
    ui.timesList.addEventListener("input", function () {
      hideMedError();
    });
    ui.quickTimes.addEventListener("click", function (event) {
      const button = event.target.closest("button[data-time]");
      if (!button) return;
      const time = Core.normalizeTime(button.dataset.time);
      if (!time) return;
      const existing = readTimesFromDialog().map(Core.normalizeTime);
      if (existing.indexOf(time) !== -1) {
        showToast("呢個時間已經加咗");
        return;
      }
      hideMedError();
      const input = appendTimeRow(time);
      input.focus();
    });
    ui.medCloseBtn.addEventListener("click", closeMedDialog);
    ui.medCancelBtn.addEventListener("click", closeMedDialog);
    ui.addTimeBtn.addEventListener("click", function () {
      const input = appendTimeRow(suggestTime());
      input.focus();
    });
    ui.deleteMedBtn.addEventListener("click", deleteEditingMedication);
    ui.medDialog.addEventListener("close", function () {
      editingMedId = null;
      hideMedError();
    });

    ui.confirmOkBtn.addEventListener("click", function () {
      const action = confirmAction;
      confirmAction = null;
      ui.confirmDialog.close();
      if (action) action();
    });
    ui.confirmCancelBtn.addEventListener("click", function () {
      confirmAction = null;
      ui.confirmDialog.close();
    });
    ui.confirmDialog.addEventListener("close", function () {
      confirmAction = null;
    });

    ui.alarmTakenBtn.addEventListener("click", function () {
      if (!activeAlarm) return;
      const alarm = activeAlarm;
      markTaken(alarm.medId, alarm.time, alarm.scheduledAt);
    });
    ui.alarmSnoozeBtn.addEventListener("click", function () {
      if (!activeAlarm) return;
      const alarm = activeAlarm;
      snoozeDose(alarm.medId, alarm.time, alarm.scheduledAt);
    });
    ui.alarmCloseBtn.addEventListener("click", function () {
      hideAlarm();
      showToast("提醒仍然有效，稍後會再提你。");
    });
    ui.alarmDialog.addEventListener("close", function () {
      activeAlarm = null;
    });

    document.addEventListener("pointerdown", unlockAudio, { passive: true });
    document.addEventListener("keydown", unlockAudio, { passive: true });

    document.addEventListener("visibilitychange", function () {
      if (!document.hidden) {
        lastDayKey = Core.localDateKey(Date.now());
        renderAll();
        tick();
      }
    });

    window.addEventListener("storage", function (event) {
      if (event.key !== STORE_KEY) return;
      store = loadStore();
      alertLog.clear();
      applyTextSize();
      renderAll();
    });

    window.addEventListener("beforeinstallprompt", function (event) {
      event.preventDefault();
      installPrompt = event;
      updateInstallUI();
    });
    window.addEventListener("appinstalled", function () {
      installPrompt = null;
      updateInstallUI();
      showToast("已安裝到主畫面");
    });

    if ("serviceWorker" in navigator) {
      navigator.serviceWorker.addEventListener("message", function (event) {
        if (event.data && event.data.type === "reminder-action") {
          handleReminderAction({
            action: event.data.action,
            data: event.data.data || {}
          });
        }
      });
    }
  }

  function init() {
    bindEvents();
    registerServiceWorker();
    applyTextSize();
    const sharedMedications = readSetupShare();
    if (window.location.hash) {
      setTab(initialTab(), false);
    }
    renderAll();
    consumeUrlAction();
    if (sharedMedications) {
      promptSetupImport(sharedMedications);
    }
    tick();
    window.setInterval(tick, 1000);
  }

  init();
})();
