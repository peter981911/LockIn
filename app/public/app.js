const STORAGE_KEY = "lockin_state_v1";
const DIRTY_KEY = "lockin_dirty_v1";
const QUIET_KEY = "lockin_quiet_mode";
const TOUR_DONE_KEY = "lockin_tour_done_v1";
const RING_CIRCUMFERENCE = 2 * Math.PI * 96;

const TOUR_STEPS = [
  {
    tab: "radar",
    selector: null,
    title: "Welcome to LockIn",
    body: "One clean radar for pending tasks, early deadlines, and YouTube/Reddit discipline. Tap Next to see how each part works.",
  },
  {
    tab: "radar",
    selector: "#tour-stats",
    title: "Your Live Counts",
    body: "Danger = overdue, due in ≤3 days, early target reached, or untouched 3+ days. Tap any number to jump straight to those tasks.",
  },
  {
    tab: "radar",
    selector: "#gate-card",
    title: "YouTube & Reddit Gate",
    body: "Stays locked while Red tasks need work. Tapping Unlock? starts a 15-second pause and pushes a quick 5-min start instead of scrolling.",
  },
  {
    tab: "radar",
    selector: "#checkpoints-bar",
    title: "3× Daily Reality Checks",
    body: "Check off 08:30, 14:00, and 21:00 to confirm how many tasks are pending — no more discovering deadlines at the last minute.",
  },
  {
    tab: "radar",
    selector: "#tour-danger-section",
    title: "Auto Early Deadlines",
    body: "Just add a task + real deadline. LockIn sets an earlier target (30% buffer) and escalates untouched tasks to Red after 3 days.",
  },
  {
    tab: "all",
    selector: "#filter-chips",
    title: "Every Task in One View",
    body: "Search or filter Pending, Danger, 4–7d Warning, Later, and Done so nothing is ever lost or forgotten.",
  },
  {
    tab: "focus",
    selector: "#tour-focus-panel",
    title: "Focus Timer",
    body: "Pick a task and run 5m, 25m, or 50m. Minutes log automatically and unlock your YouTube/Reddit Gate once Red tasks reach 25m.",
  },
  {
    tab: "setup",
    selector: "#tour-alarms-panel",
    title: "Phone Setup & Alarms",
    body: "Download .ics once so Android's native Calendar rings loudly. Also uninstall Reddit and turn OFF YouTube Watch History. Replay anytime via ?",
  },
];

let tourIndex = -1;

const DEFAULT_SETTINGS = {
  checkpoints: ["08:30", "14:00", "21:00"],
  staleDays: 3,
  bufferPercent: 30,
  earnedMinutes: 30,
  redUnlockWorkMinutes: 25,
  soundEnabled: true,
  laptopQuietMode: true,
  browserNotifications: false,
};

let state = loadLocalState();
let syncOnline = false;
let currentTab = "radar";
let currentFilter = "pending";
let searchQuery = "";
let deferTargetId = null;
let gateTimerId = null;
let activeAuditSlot = null;
let toastTimerId = null;

// Focus timer state (wall-clock accurate even when tab sleeps)
let focusMinutesPreset = 25;
let focusRunning = false;
let focusEndAt = 0;
let focusRemainingSec = 25 * 60;
let focusStartedAt = 0;
let focusIntervalId = null;
let wakeLock = null;

const $ = (id) => document.getElementById(id);

function defaultState() {
  return {
    version: 1,
    updatedAt: new Date().toISOString(),
    settings: { ...DEFAULT_SETTINGS },
    tasks: [],
    focusLogs: [],
    dailyChecks: {},
    gateUnlocks: {},
  };
}

function loadLocalState() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return defaultState();
    const parsed = JSON.parse(raw);
    return {
      ...defaultState(),
      ...parsed,
      settings: { ...DEFAULT_SETTINGS, ...(parsed.settings || {}) },
      tasks: Array.isArray(parsed.tasks) ? parsed.tasks : [],
      focusLogs: Array.isArray(parsed.focusLogs) ? parsed.focusLogs : [],
      dailyChecks: parsed.dailyChecks && typeof parsed.dailyChecks === "object" ? parsed.dailyChecks : {},
      gateUnlocks: parsed.gateUnlocks && typeof parsed.gateUnlocks === "object" ? parsed.gateUnlocks : {},
    };
  } catch {
    return defaultState();
  }
}

function saveLocalState() {
  state.updatedAt = new Date().toISOString();
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    // ignore storage quota errors gracefully
  }
}

function todayIso() {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
}

function esc(value) {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function makeId() {
  if (window.crypto && crypto.randomUUID) return crypto.randomUUID();
  return `t-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
}

function daysUntil(isoDate) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(isoDate || "")) return null;
  const now = new Date(`${todayIso()}T00:00:00`);
  const target = new Date(`${isoDate}T00:00:00`);
  return Math.round((target - now) / 86400000);
}

function daysSinceIso(ts) {
  if (!ts) return 0;
  const then = new Date(ts);
  if (Number.isNaN(then.getTime())) return 0;
  return Math.floor((Date.now() - then.getTime()) / 86400000);
}

function computeInternalDate(deadlineStr, bufferPercent = state.settings.bufferPercent) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(deadlineStr || "")) return "";
  const now = new Date(`${todayIso()}T00:00:00`);
  const due = new Date(`${deadlineStr}T00:00:00`);
  const daysOut = Math.round((due - now) / 86400000);
  if (daysOut <= 1) return todayIso();
  let bufferDays = Math.ceil((daysOut * bufferPercent) / 100);
  if (daysOut >= 2 && daysOut <= 3) bufferDays = Math.max(1, bufferDays);
  if (daysOut >= 4 && daysOut <= 7) bufferDays = Math.max(2, bufferDays);
  if (bufferDays > 7) bufferDays = 7;
  if (bufferDays >= daysOut) bufferDays = daysOut - 1;
  const internal = new Date(due.getTime() - bufferDays * 86400000);
  return `${internal.getFullYear()}-${String(internal.getMonth() + 1).padStart(2, "0")}-${String(internal.getDate()).padStart(2, "0")}`;
}

function formatShortDate(isoDate) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(isoDate || "")) return "";
  const dt = new Date(`${isoDate}T00:00:00`);
  return dt.toLocaleDateString(undefined, { day: "numeric", month: "short" });
}

function minutesToday(task) {
  return Number(task?.minutesByDate?.[todayIso()]) || 0;
}

function classifyTask(task) {
  const realDays = daysUntil(task.deadline);
  const earlyDays = daysUntil(task.internalDate);
  const untouchedDays = daysSinceIso(task.lastTouchedAt);
  const isOverdue = !task.done && realDays !== null && realDays < 0;
  const isEarlyReached = !task.done && earlyDays !== null && earlyDays <= 0;
  const isStale = !task.done && untouchedDays >= state.settings.staleDays;
  const isDueSoon = !task.done && realDays !== null && realDays <= 3;

  let zone = "later";
  if (task.done) zone = "done";
  else if (isOverdue || isDueSoon || isEarlyReached || isStale) zone = "danger";
  else if (realDays !== null && realDays <= 7) zone = "early";

  return { realDays, earlyDays, untouchedDays, isOverdue, isEarlyReached, isStale, zone };
}

function sortedPending(tasks) {
  const rank = { danger: 0, early: 1, later: 2, done: 3 };
  return [...tasks].sort((a, b) => {
    const ca = classifyTask(a);
    const cb = classifyTask(b);
    if (rank[ca.zone] !== rank[cb.zone]) return rank[ca.zone] - rank[cb.zone];
    if (ca.isOverdue !== cb.isOverdue) return ca.isOverdue ? -1 : 1;
    const da = ca.realDays ?? 9999;
    const db = cb.realDays ?? 9999;
    if (da !== db) return da - db;
    return (cb.untouchedDays || 0) - (ca.untouchedDays || 0);
  });
}

function setSyncStatus(online, text) {
  syncOnline = online;
  const pill = $("sync-status");
  pill.classList.toggle("online", online);
  pill.classList.toggle("offline", !online);
  $("sync-label").textContent = text;
}

function showToast(msg) {
  const el = $("toast");
  el.textContent = msg;
  el.classList.remove("hidden");
  clearTimeout(toastTimerId);
  toastTimerId = setTimeout(() => el.classList.add("hidden"), 2600);
}

function playChime() {
  if (!state.settings.soundEnabled) return;
  try {
    const Ctx = window.AudioContext || window.webkitAudioContext;
    if (Ctx) {
      const ctx = new Ctx();
      const notes = [523.25, 659.25, 783.99];
      notes.forEach((freq, i) => {
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.type = "triangle";
        osc.frequency.value = freq;
        gain.gain.setValueAtTime(0.001, ctx.currentTime + i * 0.14);
        gain.gain.exponentialRampToValueAtTime(0.18, ctx.currentTime + i * 0.14 + 0.02);
        gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + i * 0.14 + 0.25);
        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start(ctx.currentTime + i * 0.14);
        osc.stop(ctx.currentTime + i * 0.14 + 0.28);
      });
    }
  } catch {
    // ignore autoplay restriction
  }
  if (navigator.vibrate) {
    try {
      navigator.vibrate([180, 90, 180, 90, 280]);
    } catch {
      // ignore
    }
  }
}

function notifyUser(title, body) {
  if (!state.settings.browserNotifications) return;
  if (!("Notification" in window) || Notification.permission !== "granted") return;
  if (navigator.serviceWorker && navigator.serviceWorker.controller) {
    navigator.serviceWorker.ready
      .then((reg) => reg.showNotification(title, { body, icon: "/icon-192.png", badge: "/icon-192.png", tag: "lockin-alert" }))
      .catch(() => {});
  } else {
    try {
      new Notification(title, { body, icon: "/icon-192.png" });
    } catch {
      // ignore
    }
  }
}

function markDirty(dirty) {
  try {
    if (dirty) localStorage.setItem(DIRTY_KEY, "1");
    else localStorage.removeItem(DIRTY_KEY);
  } catch {
    // ignore
  }
}

function isDirty() {
  try {
    return localStorage.getItem(DIRTY_KEY) === "1";
  } catch {
    return false;
  }
}

async function apiFetch(url, options = {}) {
  const controller = new AbortController();
  const t = setTimeout(() => controller.abort(), 5000);
  try {
    const res = await fetch(url, {
      ...options,
      headers: { "Content-Type": "application/json", ...(options.headers || {}) },
      signal: controller.signal,
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    setSyncStatus(true, "Synced");
    return await res.json();
  } catch (err) {
    if (options.method && options.method !== "GET") markDirty(true);
    setSyncStatus(false, "Offline (local)");
    throw err;
  } finally {
    clearTimeout(t);
  }
}

async function pullServerState(silent = false) {
  try {
    if (isDirty()) {
      const pushed = await apiFetch("/api/import", {
        method: "POST",
        body: JSON.stringify(state),
      });
      state = {
        ...defaultState(),
        ...pushed,
        settings: { ...DEFAULT_SETTINGS, ...(pushed.settings || {}) },
      };
      markDirty(false);
      saveLocalState();
      renderAll();
      if (!silent) showToast("Offline changes synced");
      return;
    }
    const data = await apiFetch("/api/state");
    state = {
      ...defaultState(),
      ...data,
      settings: { ...DEFAULT_SETTINGS, ...(data.settings || {}) },
    };
    saveLocalState();
    renderAll();
    if (!silent) showToast("Synced with laptop");
  } catch {
    if (!silent) renderAll();
  }
}

function renderTaskCard(task, compact = false) {
  const info = classifyTask(task);
  let chipText = "No date";
  let chipClass = "";
  if (task.done) {
    chipText = "DONE";
    chipClass = "green";
  } else if (info.realDays !== null) {
    if (info.realDays < 0) {
      chipText = `OVERDUE ${Math.abs(info.realDays)}d`;
      chipClass = "danger";
    } else if (info.realDays === 0) {
      chipText = "DUE TODAY";
      chipClass = "danger";
    } else if (info.realDays <= 3) {
      chipText = `${info.realDays}d LEFT`;
      chipClass = "danger";
    } else if (info.realDays <= 7) {
      chipText = `${info.realDays}d LEFT`;
      chipClass = "amber";
    } else {
      chipText = `${info.realDays}d LEFT`;
      chipClass = "green";
    }
  } else if (info.isStale) {
    chipText = `STALE ${info.untouchedDays}d`;
    chipClass = "danger";
  }

  const mins = minutesToday(task);
    const metaParts = [];
  if (task.category) metaParts.push(`<span class="meta-tag">${esc(task.category)}</span>`);
  if (task.internalDate && task.internalDate !== task.deadline && !task.done) {
    metaParts.push(`<span class="meta-tag">Target ${esc(formatShortDate(task.internalDate))}</span>`);
  }
  if (task.deadline) {
    metaParts.push(`<span class="meta-tag">Due ${esc(formatShortDate(task.deadline))}</span>`);
  }
  if (info.isStale && !task.done) {
    metaParts.push(`<span class="meta-tag stale">Stale ${info.untouchedDays}d</span>`);
  }
  if (mins > 0) {
    metaParts.push(`<span class="meta-tag progress">${mins}m</span>`);
  }
  if (task.deferCount > 0 && !task.done) {
    metaParts.push(`<span class="meta-tag">×${task.deferCount}</span>`);
  }

  const nextHtml =
    task.nextAction && !compact
      ? `<div class="task-next">${esc(task.nextAction)}</div>`
      : "";

  const actionsHtml = task.done
    ? `<button class="btn-chip" data-action="reopen" data-id="${esc(task.id)}" type="button">Reopen</button>
       <button class="btn-chip" data-action="edit" data-id="${esc(task.id)}" type="button">Edit</button>`
    : `<button class="btn-chip go" data-action="focus" data-id="${esc(task.id)}" type="button">Focus</button>
       <button class="btn-chip" data-action="plus15" data-id="${esc(task.id)}" type="button">+15m</button>
       <button class="btn-chip done" data-action="done" data-id="${esc(task.id)}" type="button">Done</button>
       <button class="btn-chip" data-action="defer" data-id="${esc(task.id)}" type="button">Defer</button>`;

  return `
    <article class="task-card zone-${info.zone} ${task.done ? "is-done" : ""}">
      <div class="task-top">
        <div class="task-title" data-action="edit" data-id="${esc(task.id)}">${esc(task.title)}</div>
        <span class="due-chip ${chipClass}">${esc(chipText)}</span>
      </div>
      <div class="task-meta">${metaParts.join(" · ")}</div>
      ${nextHtml}
      <div class="task-actions">${actionsHtml}</div>
    </article>`;
}

function getStats() {
  const pending = state.tasks.filter((t) => !t.done);
  const done = state.tasks.filter((t) => t.done);
  const danger = pending.filter((t) => classifyTask(t).zone === "danger");
  const early = pending.filter((t) => classifyTask(t).zone === "early");
  const later = pending.filter((t) => classifyTask(t).zone === "later");
  const overdue = pending.filter((t) => classifyTask(t).isOverdue);
  const stale = pending.filter((t) => classifyTask(t).isStale);
  const unclearedDanger = danger.filter((t) => minutesToday(t) < state.settings.redUnlockWorkMinutes);
  return { pending, done, danger, early, later, overdue, stale, unclearedDanger };
}

function renderGate(stats) {
  const card = $("gate-card");
  const unlock = state.gateUnlocks[todayIso()];
  const remainingMs = unlock && unlock.until ? unlock.until - Date.now() : 0;

  if (remainingMs > 0) {
    const mins = Math.floor(remainingMs / 60000);
    const secs = Math.floor((remainingMs % 60000) / 1000);
    card.classList.remove("locked");
    card.classList.add("unlocked");
    $("gate-title").textContent = `Open · ${String(mins).padStart(2, "0")}:${String(secs).padStart(2, "0")}`;
    $("gate-sub").textContent = unlock.override ? `Override: ${unlock.reason || "logged"}` : "Close on time.";
    $("btn-gate-check").textContent = "Check";
    return;
  }

  if (stats.unclearedDanger.length > 0) {
    card.classList.add("locked");
    card.classList.remove("unlocked");
    $("gate-title").textContent = `Locked · ${stats.unclearedDanger.length} Red`;
    $("gate-sub").textContent = `Log ${state.settings.redUnlockWorkMinutes}m per Red task.`;
    $("btn-gate-check").textContent = "Unlock?";
  } else {
    card.classList.remove("locked");
    card.classList.add("unlocked");
    $("gate-title").textContent = "Clear";
    $("gate-sub").textContent = stats.pending.length === 0 ? "All caught up." : `${stats.pending.length} pending (${stats.early.length} in 4–7d)`;
    $("btn-gate-check").textContent = `${state.settings.earnedMinutes}m Break`;
  }
}

function renderCheckpoints() {
  const bar = $("checkpoints-bar");
  const checks = state.dailyChecks[todayIso()] || [];
  const now = new Date();
  const nowMins = now.getHours() * 60 + now.getMinutes();

  bar.innerHTML = state.settings.checkpoints
    .map((cp) => {
      const [h, m] = cp.split(":").map(Number);
      const cpMins = h * 60 + m;
      const done = checks.includes(cp);
      const due = !done && nowMins >= cpMins;
      return `<button class="cp-pill ${done ? "done" : due ? "due" : ""}" data-cp="${esc(cp)}" type="button">${done ? "✓ " : due ? "! " : ""}${esc(cp)}</button>`;
    })
    .join("");
}

function renderRadar(stats) {
  const setStat = (id, val) => {
    const el = $(id);
    el.textContent = String(val);
    el.closest(".stat-card").classList.toggle("has-items", val > 0);
  };
  setStat("stat-danger", stats.danger.length);
  setStat("stat-overdue", stats.overdue.length);
  setStat("stat-stale", stats.stale.length);
  setStat("stat-pending", stats.pending.length);

  $("count-now").textContent = String(stats.danger.length);
  $("count-early").textContent = String(stats.early.length);

  renderGate(stats);
  renderCheckpoints();

  const dangerSorted = sortedPending(stats.danger);
  const earlySorted = sortedPending(stats.early);

  $("radar-danger-list").innerHTML =
    dangerSorted.length > 0
      ? dangerSorted.map((t) => renderTaskCard(t)).join("")
      : `<div class="panel-sub-tight" style="padding:4px 2px;">All clear right now.</div>`;

  $("radar-early-list").innerHTML =
    earlySorted.length > 0
      ? earlySorted.map((t) => renderTaskCard(t, true)).join("")
      : `<div class="panel-sub-tight" style="padding:4px 2px;">Nothing due soon.</div>`;

  $("radar-empty").classList.toggle("hidden", stats.pending.length > 0);
}

function renderAllTab(stats) {
  let list = [];
  if (currentFilter === "pending") list = sortedPending(stats.pending);
  else if (currentFilter === "danger") list = sortedPending(stats.danger);
  else if (currentFilter === "early") list = sortedPending(stats.early);
  else if (currentFilter === "later") list = sortedPending(stats.later);
  else if (currentFilter === "done") list = [...stats.done].sort((a, b) => String(b.doneAt || "").localeCompare(String(a.doneAt || "")));

  const q = searchQuery.trim().toLowerCase();
  if (q) {
    list = list.filter(
      (t) =>
        t.title.toLowerCase().includes(q) ||
        (t.nextAction || "").toLowerCase().includes(q) ||
        (t.category || "").toLowerCase().includes(q)
    );
  }

  $("all-summary").textContent = `Showing ${list.length} · Total pending: ${stats.pending.length} · Done: ${stats.done.length}`;
  $("all-task-list").innerHTML =
    list.length > 0
      ? list.map((t) => renderTaskCard(t)).join("")
      : `<div class="empty-card"><div class="empty-title">No matching tasks</div></div>`;
}

function renderFocusTab(stats) {
  const sel = $("focus-task-select");
  const prev = sel.value;
  const sorted = sortedPending(stats.pending);
  sel.innerHTML =
    sorted.length > 0
      ? sorted.map((t) => `<option value="${esc(t.id)}">${esc(t.title)}${t.deadline ? ` (${esc(formatShortDate(t.deadline))})` : ""}</option>`).join("")
      : `<option value="">No pending tasks — focus anyway</option>`;
  if (prev && sorted.some((t) => t.id === prev)) sel.value = prev;
  updateFocusHint();

  const today = todayIso();
  const todayLogs = state.focusLogs.filter((l) => l.date === today);
  const totalMins = todayLogs.reduce((sum, l) => sum + (Number(l.minutes) || 0), 0);
  $("today-focus-mins").textContent = String(totalMins);
  $("recent-focus-list").innerHTML = todayLogs
    .slice(0, 5)
    .map((l) => {
      const task = state.tasks.find((t) => t.id === l.taskId);
      return `<div class="log-item"><span>${esc(task ? task.title : l.note || "Focus block")}</span><strong>${l.minutes}m</strong></div>`;
    })
    .join("");
  updateTimerDisplay();
}

function updateFocusHint() {
  const id = $("focus-task-select").value;
  const task = state.tasks.find((t) => t.id === id);
  $("focus-next-action").textContent = task?.nextAction ? `First step: ${task.nextAction}` : "";
}

function renderSetupForm() {
  const [c1 = "08:30", c2 = "14:00", c3 = "21:00"] = state.settings.checkpoints || [];
  $("cp-1").value = c1;
  $("cp-2").value = c2;
  $("cp-3").value = c3;
  $("opt-buffer").value = state.settings.bufferPercent;
  $("opt-stale").value = state.settings.staleDays;
  $("opt-unlock-mins").value = state.settings.redUnlockWorkMinutes;
  $("opt-earned-mins").value = state.settings.earnedMinutes;
  $("opt-sound").checked = Boolean(state.settings.soundEnabled);
}

function renderAll() {
  const stats = getStats();
  renderRadar(stats);
  renderAllTab(stats);
  renderFocusTab(stats);
  renderSetupForm();
  document.title = stats.danger.length > 0 ? `(${stats.danger.length}) LockIn — Pending Radar` : "LockIn — Pending Task Radar";
}

function switchTab(tab) {
  currentTab = tab;
  document.body.classList.remove("tab-radar", "tab-all", "tab-focus", "tab-setup");
  document.body.classList.add(`tab-${tab}`);
  document.querySelectorAll(".view").forEach((v) => v.classList.remove("active"));
  document.querySelectorAll(".nav-btn").forEach((b) => b.classList.toggle("active", b.dataset.tab === tab));
  $(`view-${tab}`).classList.add("active");
  window.scrollTo(0, 0);
}

function openModal(id) {
  $(id).classList.remove("hidden");
}

function closeModal(id) {
  $(id).classList.add("hidden");
  if (id === "modal-gate" && gateTimerId) {
    clearInterval(gateTimerId);
    gateTimerId = null;
  }
}

function updateEarlyPreview() {
  const d = $("task-deadline").value;
  if (!d) {
    $("early-preview").textContent = "No date — auto-escalates after 3 idle days.";
    return;
  }
  const internal = computeInternalDate(d);
  const diff = daysUntil(d);
  $("early-preview").textContent = `Target: ${formatShortDate(internal)} · Real due: ${formatShortDate(d)} (${diff < 0 ? "OVERDUE" : `${diff}d`})`;
}

function openAddTask(task = null) {
  $("task-id").value = task ? task.id : "";
  $("modal-task-heading").textContent = task ? "Edit Task" : "Add Pending Task";
  $("task-title").value = task ? task.title : "";
  $("task-deadline").value = task ? task.deadline || "" : "";
  $("task-category").value = task ? task.category || "Work" : "Work";
  $("task-next").value = task ? task.nextAction || "" : "";
  $("btn-delete-task").classList.toggle("hidden", !task);
  updateEarlyPreview();
  openModal("modal-task");
  setTimeout(() => $("task-title").focus(), 40);
}

async function saveTaskForm(e) {
  e.preventDefault();
  const id = $("task-id").value;
  const title = $("task-title").value.trim();
  if (!title) return;
  const deadline = $("task-deadline").value;
  const category = $("task-category").value;
  const nextAction = $("task-next").value.trim();
  const internalDate = deadline ? computeInternalDate(deadline) : "";

  if (id) {
    const task = state.tasks.find((t) => t.id === id);
    if (task) {
      Object.assign(task, { title, deadline, internalDate, category, nextAction, lastTouchedAt: new Date().toISOString() });
      saveLocalState();
      renderAll();
      closeModal("modal-task");
      showToast("Task updated");
      apiFetch(`/api/tasks/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: JSON.stringify({ title, deadline, internalDate, category, nextAction }),
      }).catch(() => {});
    }
    return;
  }

  const newTask = {
    id: makeId(),
    title,
    deadline,
    internalDate,
    category,
    nextAction,
    done: false,
    doneAt: null,
    createdAt: new Date().toISOString(),
    lastTouchedAt: new Date().toISOString(),
    minutesByDate: {},
    deferCount: 0,
    lastDeferReason: "",
  };
  state.tasks.unshift(newTask);
  saveLocalState();
  renderAll();
  closeModal("modal-task");
  showToast("Added to radar");
  apiFetch("/api/tasks", { method: "POST", body: JSON.stringify(newTask) }).catch(() => {});
}

async function deleteCurrentTask() {
  const id = $("task-id").value;
  if (!id) return;
  state.tasks = state.tasks.filter((t) => t.id !== id);
  saveLocalState();
  renderAll();
  closeModal("modal-task");
  showToast("Deleted");
  apiFetch(`/api/tasks/${encodeURIComponent(id)}`, { method: "DELETE" }).catch(() => {});
}

async function toggleDone(id, done) {
  const task = state.tasks.find((t) => t.id === id);
  if (!task) return;
  task.done = done;
  task.doneAt = done ? new Date().toISOString() : null;
  task.lastTouchedAt = new Date().toISOString();
  saveLocalState();
  renderAll();
  if (done) {
    playChime();
    showToast("Task completed");
  }
  apiFetch(`/api/tasks/${encodeURIComponent(id)}`, {
    method: "PATCH",
    body: JSON.stringify({ done }),
  }).catch(() => {});
}

async function logMinutes(taskId, minutes, note = "") {
  const mins = Math.max(1, Math.round(minutes));
  const key = todayIso();
  const nowIso = new Date().toISOString();
  if (taskId) {
    const task = state.tasks.find((t) => t.id === taskId);
    if (task) {
      if (!task.minutesByDate) task.minutesByDate = {};
      task.minutesByDate[key] = (Number(task.minutesByDate[key]) || 0) + mins;
      task.lastTouchedAt = nowIso;
    }
  }
  state.focusLogs.unshift({ id: makeId(), taskId: taskId || null, minutes: mins, note, date: key, at: nowIso });
  saveLocalState();
  renderAll();
  showToast(`Logged +${mins} min`);
  apiFetch("/api/focus", {
    method: "POST",
    body: JSON.stringify({ taskId, minutes: mins, note }),
  }).catch(() => {});
}

function openDefer(id) {
  const task = state.tasks.find((t) => t.id === id);
  if (!task) return;
  deferTargetId = id;
  $("defer-task-name").textContent = task.title;
  $("defer-reason").value = "";
  openModal("modal-defer");
  setTimeout(() => $("defer-reason").focus(), 40);
}

async function confirmDefer() {
  const reason = $("defer-reason").value.trim();
  if (!reason) {
    showToast("Write an honest reason first");
    return;
  }
  const task = state.tasks.find((t) => t.id === deferTargetId);
  if (task) {
    task.deferCount = (Number(task.deferCount) || 0) + 1;
    task.lastDeferReason = reason;
    task.lastTouchedAt = new Date().toISOString();
    saveLocalState();
    renderAll();
    apiFetch(`/api/tasks/${encodeURIComponent(task.id)}`, {
      method: "PATCH",
      body: JSON.stringify({ deferReason: reason }),
    }).catch(() => {});
  }
  closeModal("modal-defer");
  showToast("Postpone logged");
}

// Distraction Gate modal (forces 15-sec reality check!)
function openGateModal() {
  const stats = getStats();
  if (stats.unclearedDanger.length === 0) {
    unlockGate(state.settings.earnedMinutes, "Red tasks clear", false);
    return;
  }

  $("gate-modal-stats").textContent = `${stats.overdue.length} OVERDUE · ${stats.danger.length} DANGER · ${stats.stale.length} STALE · ${stats.pending.length} TOTAL PENDING`;
  $("gate-modal-list").innerHTML = stats.unclearedDanger
    .slice(0, 4)
    .map((t) => `<div class="gate-item"><strong>${esc(t.title)}</strong>${t.nextAction ? ` — ${esc(t.nextAction)}` : ""}</div>`)
    .join("");

  $("gate-override-wrap").classList.add("hidden");
  $("gate-reason").value = "";
  $("btn-gate-unlock").disabled = true;

  let left = 15;
  $("gate-countdown-num").textContent = String(left);
  $("gate-countdown-bar").style.width = "0%";
  $("btn-gate-unlock").textContent = `Wait ${left}s to override…`;
  openModal("modal-gate");

  clearInterval(gateTimerId);
  gateTimerId = setInterval(() => {
    left -= 1;
    $("gate-countdown-num").textContent = String(Math.max(0, left));
    $("gate-countdown-bar").style.width = `${((15 - Math.max(0, left)) / 15) * 100}%`;
    if (left <= 0) {
      clearInterval(gateTimerId);
      gateTimerId = null;
      $("gate-override-wrap").classList.remove("hidden");
      $("btn-gate-unlock").disabled = false;
      $("btn-gate-unlock").textContent = `Still unlock ${state.settings.earnedMinutes}m`;
    } else {
      $("btn-gate-unlock").textContent = `Wait ${left}s to override…`;
    }
  }, 1000);
}

async function unlockGate(minutes, reason, override) {
  const key = todayIso();
  state.gateUnlocks[key] = {
    until: Date.now() + minutes * 60000,
    reason,
    override,
    at: new Date().toISOString(),
  };
  saveLocalState();
  renderAll();
  closeModal("modal-gate");
  showToast(override ? "Override logged" : `${minutes}m earned break started`);
  apiFetch("/api/gate-unlock", {
    method: "POST",
    body: JSON.stringify({ minutes, reason, override }),
  }).catch(() => {});
}

// Focus Timer
function updateTimerDisplay() {
  const m = Math.floor(focusRemainingSec / 60);
  const s = focusRemainingSec % 60;
  $("timer-display").textContent = `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
  const total = focusMinutesPreset * 60;
  const pct = total > 0 ? Math.min(1, Math.max(0, (total - focusRemainingSec) / total)) : 0;
  $("ring-progress").style.strokeDasharray = String(RING_CIRCUMFERENCE);
  $("ring-progress").style.strokeDashoffset = String(RING_CIRCUMFERENCE * pct);
  $("timer-state").textContent = focusRunning ? "LOCKED IN" : focusRemainingSec === 0 ? "COMPLETE" : "READY";
  $("btn-timer-toggle").textContent = focusRunning ? "Pause" : "Start";
}

async function requestWakeLock() {
  if (!("wakeLock" in navigator)) return;
  try {
    wakeLock = await navigator.wakeLock.request("screen");
  } catch {
    // ignore
  }
}

function releaseWakeLock() {
  if (wakeLock) {
    wakeLock.release().catch(() => {});
    wakeLock = null;
  }
}

function setFocusPreset(mins) {
  if (focusRunning) stopFocusInterval();
  focusMinutesPreset = mins;
  focusRemainingSec = mins * 60;
  focusStartedAt = 0;
  document.querySelectorAll(".preset-btn").forEach((b) => b.classList.toggle("active", Number(b.dataset.mins) === mins));
  updateTimerDisplay();
}

function stopFocusInterval() {
  focusRunning = false;
  clearInterval(focusIntervalId);
  focusIntervalId = null;
  releaseWakeLock();
}

function startFocusForTask(taskId, mins = 25) {
  switchTab("focus");
  if (taskId) $("focus-task-select").value = taskId;
  updateFocusHint();
  setFocusPreset(mins);
  toggleFocusTimer();
}

function toggleFocusTimer() {
  if (focusRunning) {
    focusRemainingSec = Math.max(0, Math.round((focusEndAt - Date.now()) / 1000));
    stopFocusInterval();
    updateTimerDisplay();
    return;
  }
  if (focusRemainingSec <= 0) focusRemainingSec = focusMinutesPreset * 60;
  focusRunning = true;
  if (!focusStartedAt) focusStartedAt = Date.now();
  focusEndAt = Date.now() + focusRemainingSec * 1000;
  requestWakeLock();
  updateTimerDisplay();

  clearInterval(focusIntervalId);
  focusIntervalId = setInterval(() => {
    focusRemainingSec = Math.max(0, Math.round((focusEndAt - Date.now()) / 1000));
    updateTimerDisplay();
    if (focusRemainingSec <= 0) {
      stopFocusInterval();
      const taskId = $("focus-task-select").value || null;
      playChime();
      notifyUser("Focus block complete!", `Logged ${focusMinutesPreset}m. Keep pushing.`);
      logMinutes(taskId, focusMinutesPreset);
      focusRemainingSec = focusMinutesPreset * 60;
      focusStartedAt = 0;
      updateTimerDisplay();
    }
  }, 500);
}

function finishAndLogEarly() {
  const elapsedSec = focusMinutesPreset * 60 - focusRemainingSec;
  const elapsedMins = Math.max(1, Math.round(elapsedSec / 60));
  if (elapsedSec < 30) {
    showToast("Run at least 30s (or use +15m on a task)");
    return;
  }
  stopFocusInterval();
  const taskId = $("focus-task-select").value || null;
  logMinutes(taskId, elapsedMins);
  focusRemainingSec = focusMinutesPreset * 60;
  focusStartedAt = 0;
  updateTimerDisplay();
}

// Checkpoint Audit Popup
async function markCheckpointDone(slot) {
  const key = todayIso();
  if (!Array.isArray(state.dailyChecks[key])) state.dailyChecks[key] = [];
  if (!state.dailyChecks[key].includes(slot)) state.dailyChecks[key].push(slot);
  saveLocalState();
  renderCheckpoints();
  apiFetch("/api/checkin", { method: "POST", body: JSON.stringify({ slot }) }).catch(() => {});
}

function checkDueCheckpoint() {
  if (!$("modal-audit").classList.contains("hidden")) return;
  const now = new Date();
  const nowMins = now.getHours() * 60 + now.getMinutes();
  const checks = state.dailyChecks[todayIso()] || [];
  const stats = getStats();

  for (const cp of state.settings.checkpoints) {
    const [h, m] = cp.split(":").map(Number);
    const cpMins = h * 60 + m;
    if (!checks.includes(cp) && nowMins >= cpMins && nowMins - cpMins <= 45) {
      activeAuditSlot = cp;
      $("audit-title").textContent = `${cp} Check`;
      $("audit-body").innerHTML = `<p><strong>${stats.overdue.length}</strong> overdue · <strong>${stats.danger.length}</strong> danger · <strong>${stats.stale.length}</strong> stale · <strong>${stats.pending.length}</strong> pending.</p>`;
      playChime();
      notifyUser(`LockIn ${cp} Check`, `${stats.danger.length} danger / ${stats.pending.length} pending tasks.`);
      openModal("modal-audit");
      return;
    }
  }
}

// Client-side ICS generator fallback (works offline!)
function buildClientIcs() {
  const escIcs = (s) => String(s ?? "").replace(/\\/g, "\\\\").replace(/;/g, "\\;").replace(/,/g, "\\,").replace(/\r?\n/g, "\\n");
  const stamp = new Date().toISOString().replace(/[-:]/g, "").split(".")[0] + "Z";
  const td = todayIso().replace(/-/g, "");
  const nextDay = (iso) => {
    const dt = new Date(`${iso}T00:00:00`);
    dt.setDate(dt.getDate() + 1);
    return `${dt.getFullYear()}${String(dt.getMonth() + 1).padStart(2, "0")}${String(dt.getDate()).padStart(2, "0")}`;
  };
  const lines = [
    "BEGIN:VCALENDAR",
    "VERSION:2.0",
    "PRODID:-//LockIn//Deadly Pending Radar//EN",
    "CALSCALE:GREGORIAN",
    "X-WR-CALNAME:LockIn Deadlines",
  ];
  for (const cp of state.settings.checkpoints) {
    const [hh, mm] = cp.split(":");
    const endTotal = Number(hh) * 60 + Number(mm) + 10;
    const endH = String(Math.floor(endTotal / 60) % 24).padStart(2, "0");
    const endM = String(endTotal % 60).padStart(2, "0");
    const endDate = endTotal >= 1440 ? nextDay(todayIso()) : td;
    lines.push(
      "BEGIN:VEVENT",
      `UID:lockin-cp-${hh}${mm}@local`,
      `DTSTAMP:${stamp}`,
      `DTSTART:${td}T${hh}${mm}00`,
      `DTEND:${endDate}T${endH}${endM}00`,
      "RRULE:FREQ=DAILY",
      "SUMMARY:LockIn Check: Count pending & Red tasks",
      "BEGIN:VALARM",
      "ACTION:DISPLAY",
      "DESCRIPTION:Check pending task count now.",
      "TRIGGER:PT0M",
      "END:VALARM",
      "END:VEVENT"
    );
  }
  for (const t of state.tasks) {
    if (t.done || !/^\d{4}-\d{2}-\d{2}$/.test(t.deadline || "")) continue;
    const d = t.deadline.replace(/-/g, "");
    lines.push(
      "BEGIN:VEVENT",
      `UID:lockin-due-${t.id}@local`,
      `DTSTAMP:${stamp}`,
      `DTSTART;VALUE=DATE:${d}`,
      `DTEND;VALUE=DATE:${nextDay(t.deadline)}`,
      `SUMMARY:${escIcs(`[REAL DEADLINE] ${t.title}`)}`,
      "BEGIN:VALARM",
      "ACTION:DISPLAY",
      `DESCRIPTION:${escIcs(`DEADLINE TODAY: ${t.title}`)}`,
      "TRIGGER:PT8H",
      "END:VALARM",
      "END:VEVENT"
    );
  }
  lines.push("END:VCALENDAR");
  return lines.join("\r\n") + "\r\n";
}

function downloadBlob(filename, content, mime) {
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

async function downloadIcs() {
  if (syncOnline) {
    window.location.href = "/api/calendar.ics";
    showToast("Downloading deadline alarms…");
    return;
  }
  downloadBlob("lockin-deadlines.ics", buildClientIcs(), "text/calendar;charset=utf-8");
  showToast("Calendar file ready — tap to import");
}

async function saveSettings() {
  const cps = [$("cp-1").value, $("cp-2").value, $("cp-3").value].filter((v) => /^\d{2}:\d{2}$/.test(v));
  const updated = {
    checkpoints: cps.length ? cps : DEFAULT_SETTINGS.checkpoints,
    bufferPercent: Math.max(10, Math.min(60, Number($("opt-buffer").value) || 30)),
    staleDays: Math.max(1, Math.min(14, Number($("opt-stale").value) || 3)),
    redUnlockWorkMinutes: Math.max(5, Math.min(90, Number($("opt-unlock-mins").value) || 25)),
    earnedMinutes: Math.max(10, Math.min(90, Number($("opt-earned-mins").value) || 30)),
    soundEnabled: $("opt-sound").checked,
  };
  state.settings = { ...state.settings, ...updated };
  saveLocalState();
  renderAll();
  showToast("Rules saved");
  apiFetch("/api/settings", { method: "PUT", body: JSON.stringify(updated) }).catch(() => {});
}

async function enableNotifications() {
  if (!("Notification" in window)) {
    showToast("Use Download .ics on this browser");
    return;
  }
  const perm = await Notification.requestPermission();
  if (perm === "granted") {
    state.settings.browserNotifications = true;
    saveLocalState();
    apiFetch("/api/settings", { method: "PUT", body: JSON.stringify({ browserNotifications: true }) }).catch(() => {});
    notifyUser("LockIn Alerts ON", "You'll be nudged at daily checkpoints.");
    showToast("Browser alerts enabled");
  } else {
    showToast("Permission blocked — use .ics Calendar alarms");
  }
}

async function bulkAddTasks() {
  const lines = $("bulk-input").value.split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
  if (lines.length === 0) return;
  let added = 0;
  for (const line of lines) {
    const parts = line.split("|").map((p) => p.trim());
    const title = parts[0];
    if (!title) continue;
    const deadline = /^\d{4}-\d{2}-\d{2}$/.test(parts[1] || "") ? parts[1] : "";
    const nextAction = parts[2] || "";
    const task = {
      id: makeId(),
      title,
      deadline,
      internalDate: deadline ? computeInternalDate(deadline) : "",
      nextAction,
      category: "Work",
      done: false,
      doneAt: null,
      createdAt: new Date().toISOString(),
      lastTouchedAt: new Date().toISOString(),
      minutesByDate: {},
      deferCount: 0,
      lastDeferReason: "",
    };
    state.tasks.unshift(task);
    added += 1;
    apiFetch("/api/tasks", { method: "POST", body: JSON.stringify(task) }).catch(() => {});
  }
  $("bulk-input").value = "";
  saveLocalState();
  renderAll();
  showToast(`Added ${added} task${added === 1 ? "" : "s"}`);
}

function wireEvents() {
  // Navigation
  document.querySelectorAll(".nav-btn").forEach((b) => b.addEventListener("click", () => switchTab(b.dataset.tab)));

  // Stat cards jump to All tab filtered
  document.querySelectorAll(".stat-card").forEach((card) => {
    card.addEventListener("click", () => {
      const f = card.dataset.jumpFilter;
      currentFilter = f === "overdue" || f === "stale" ? "danger" : f;
      document.querySelectorAll("#filter-chips .chip").forEach((c) => c.classList.toggle("active", c.dataset.filter === currentFilter));
      switchTab("all");
      renderAllTab(getStats());
    });
  });

  // Add buttons & tour buttons
  $("btn-add-top").addEventListener("click", () => openAddTask());
  $("fab-add").addEventListener("click", () => openAddTask());
  $("btn-empty-add").addEventListener("click", () => openAddTask());
  $("btn-tour-top").addEventListener("click", () => startTour());
  $("btn-empty-tour").addEventListener("click", () => startTour());
  $("btn-start-tour").addEventListener("click", () => startTour());
  $("btn-tour-skip").addEventListener("click", () => endTour(true));
  $("btn-tour-prev").addEventListener("click", () => showTourStep(tourIndex - 1));
  $("btn-tour-next").addEventListener("click", () => {
    if (tourIndex >= TOUR_STEPS.length - 1) endTour(true);
    else showTourStep(tourIndex + 1);
  });
  window.addEventListener("resize", () => {
    if (tourIndex >= 0) positionTourSpotlight(TOUR_STEPS[tourIndex]);
  });

  // Quiet laptop toggle
  if (localStorage.getItem(QUIET_KEY) === "1") {
    document.body.classList.add("quiet-mode");
    $("btn-quiet").textContent = "Full";
  }
  $("btn-quiet").addEventListener("click", () => {
    const quiet = document.body.classList.toggle("quiet-mode");
    localStorage.setItem(QUIET_KEY, quiet ? "1" : "0");
    $("btn-quiet").textContent = quiet ? "Full" : "Quiet";
  });

  // Modals close
  document.querySelectorAll("[data-close]").forEach((btn) => {
    btn.addEventListener("click", () => closeModal(btn.dataset.close));
  });
  document.querySelectorAll(".modal").forEach((m) => {
    m.addEventListener("click", (e) => {
      if (e.target === m) closeModal(m.id);
    });
  });

  // Task form
  $("task-deadline").addEventListener("input", updateEarlyPreview);
  $("task-form").addEventListener("submit", saveTaskForm);
  $("btn-delete-task").addEventListener("click", deleteCurrentTask);

  // Task card delegation
  document.addEventListener("click", (e) => {
    const cpBtn = e.target.closest("[data-cp]");
    if (cpBtn) {
      markCheckpointDone(cpBtn.dataset.cp);
      showToast(`Checked off ${cpBtn.dataset.cp}`);
      return;
    }
    const actionBtn = e.target.closest("[data-action]");
    if (!actionBtn) return;
    const { action, id } = actionBtn.dataset;
    if (action === "edit") openAddTask(state.tasks.find((t) => t.id === id));
    else if (action === "done") toggleDone(id, true);
    else if (action === "reopen") toggleDone(id, false);
    else if (action === "plus15") logMinutes(id, 15);
    else if (action === "defer") openDefer(id);
    else if (action === "focus") startFocusForTask(id, 25);
  });

  // Defer confirm
  $("btn-defer-confirm").addEventListener("click", confirmDefer);

  // Search & Filter chips
  $("search-input").addEventListener("input", (e) => {
    searchQuery = e.target.value;
    renderAllTab(getStats());
  });
  document.querySelectorAll("#filter-chips .chip").forEach((chip) => {
    chip.addEventListener("click", () => {
      currentFilter = chip.dataset.filter;
      document.querySelectorAll("#filter-chips .chip").forEach((c) => c.classList.toggle("active", c === chip));
      renderAllTab(getStats());
    });
  });

  // Gate
  $("btn-gate-check").addEventListener("click", openGateModal);
  $("btn-gate-work").addEventListener("click", () => {
    const first = sortedPending(getStats().unclearedDanger)[0] || sortedPending(getStats().pending)[0];
    closeModal("modal-gate");
    startFocusForTask(first ? first.id : null, 5);
  });
  $("btn-gate-unlock").addEventListener("click", () => {
    const reason = $("gate-reason").value.trim() || "No reason entered";
    unlockGate(state.settings.earnedMinutes, reason, true);
  });

  // Audit modal
  $("btn-audit-done").addEventListener("click", () => {
    if (activeAuditSlot) markCheckpointDone(activeAuditSlot);
    closeModal("modal-audit");
  });
  $("btn-audit-work").addEventListener("click", () => {
    if (activeAuditSlot) markCheckpointDone(activeAuditSlot);
    closeModal("modal-audit");
    const first = sortedPending(getStats().pending)[0];
    startFocusForTask(first ? first.id : null, 25);
  });

  // Focus controls
  $("focus-task-select").addEventListener("change", updateFocusHint);
  document.querySelectorAll(".preset-btn").forEach((btn) => {
    btn.addEventListener("click", () => setFocusPreset(Number(btn.dataset.mins)));
  });
  $("btn-timer-toggle").addEventListener("click", toggleFocusTimer);
  $("btn-timer-log").addEventListener("click", finishAndLogEarly);
  $("btn-timer-reset").addEventListener("click", () => setFocusPreset(focusMinutesPreset));

  // Setup controls
  $("btn-download-ics").addEventListener("click", downloadIcs);
  $("btn-enable-notif").addEventListener("click", enableNotifications);
  $("btn-test-chime").addEventListener("click", () => {
    playChime();
    showToast("Chime + vibration triggered");
  });
  $("btn-save-settings").addEventListener("click", saveSettings);
  $("btn-bulk-add").addEventListener("click", bulkAddTasks);
  $("btn-export-json").addEventListener("click", () => {
    downloadBlob(`lockin-backup-${todayIso()}.json`, JSON.stringify(state, null, 2), "application/json");
  });
  $("file-import-json").addEventListener("change", async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const parsed = JSON.parse(await file.text());
      if (!Array.isArray(parsed.tasks)) throw new Error("Invalid backup");
      state = { ...defaultState(), ...parsed, settings: { ...DEFAULT_SETTINGS, ...(parsed.settings || {}) } };
      saveLocalState();
      renderAll();
      showToast("Backup imported");
      apiFetch("/api/import", { method: "POST", body: JSON.stringify(parsed) }).catch(() => {});
    } catch {
      showToast("Invalid JSON backup file");
    }
    e.target.value = "";
  });
  $("btn-clear-done").addEventListener("click", async () => {
    const doneIds = state.tasks.filter((t) => t.done).map((t) => t.id);
    if (doneIds.length === 0) return;
    state.tasks = state.tasks.filter((t) => !t.done);
    saveLocalState();
    renderAll();
    showToast(`Cleared ${doneIds.length} completed`);
    apiFetch("/api/import", { method: "POST", body: JSON.stringify(state) }).catch(() => {});
  });

  // Laptop quick keyboard shortcut: N or Ctrl+K
  document.addEventListener("keydown", (e) => {
    const tag = (e.target && e.target.tagName) || "";
    const inField = tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT";
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") {
      e.preventDefault();
      openAddTask();
    } else if (!inField && e.key.toLowerCase() === "n" && $("modal-task").classList.contains("hidden")) {
      e.preventDefault();
      openAddTask();
    } else if (e.key === "Escape") {
      document.querySelectorAll(".modal:not(.hidden)").forEach((m) => closeModal(m.id));
      if (tourIndex >= 0) endTour(true);
    }
  });
}

// Live tickers: refresh earned break countdown + checkpoint audit + background sync
setInterval(() => {
  const stats = getStats();
  renderGate(stats);
  checkDueCheckpoint();
}, 30000);

setInterval(() => {
  const unlock = state.gateUnlocks[todayIso()];
  if (unlock && unlock.until > Date.now()) renderGate(getStats());
}, 1000);

setInterval(() => {
  if (!document.hidden && !focusRunning) pullServerState(true);
}, 15000);

document.addEventListener("visibilitychange", () => {
  if (!document.hidden) {
    pullServerState(true);
    checkDueCheckpoint();
  }
});

if ("serviceWorker" in navigator) {
  navigator.serviceWorker.register("/sw.js").catch(() => {});
}

function positionTourSpotlight(step) {
  const spot = $("tour-spotlight");
  const backdrop = $("tour-backdrop");
  if (!step.selector) {
    spot.classList.add("hidden");
    backdrop.classList.remove("hidden");
    return;
  }
  const el = document.querySelector(step.selector);
  if (!el || el.offsetParent === null) {
    spot.classList.add("hidden");
    backdrop.classList.remove("hidden");
    return;
  }
  el.scrollIntoView({ behavior: "smooth", block: "center" });
  const applyRect = () => {
    const r = el.getBoundingClientRect();
    const pad = 6;
    backdrop.classList.add("hidden");
    spot.classList.remove("hidden");
    spot.style.top = `${Math.max(4, r.top - pad)}px`;
    spot.style.left = `${Math.max(4, r.left - pad)}px`;
    spot.style.width = `${Math.min(window.innerWidth - 8, r.width + pad * 2)}px`;
    spot.style.height = `${Math.max(36, r.height + pad * 2)}px`;
  };
  setTimeout(applyRect, 120);
}

function showTourStep(idx) {
  if (idx < 0 || idx >= TOUR_STEPS.length) return;
  tourIndex = idx;
  const step = TOUR_STEPS[idx];
  switchTab(step.tab);
  document.body.classList.add("tour-open");
  $("tour-layer").classList.remove("hidden");
  $("tour-step-label").textContent = `${idx + 1} / ${TOUR_STEPS.length}`;
  $("tour-progress-fill").style.width = `${((idx + 1) / TOUR_STEPS.length) * 100}%`;
  $("tour-title").textContent = step.title;
  $("tour-body").textContent = step.body;
  $("btn-tour-prev").disabled = idx === 0;
  $("btn-tour-next").textContent = idx === TOUR_STEPS.length - 1 ? "Done" : "Next";
  positionTourSpotlight(step);
}

function startTour() {
  showTourStep(0);
}

function endTour(markComplete) {
  tourIndex = -1;
  document.body.classList.remove("tour-open");
  $("tour-layer").classList.add("hidden");
  $("tour-spotlight").classList.add("hidden");
  switchTab("radar");
  if (markComplete) {
    try {
      localStorage.setItem(TOUR_DONE_KEY, "1");
    } catch {
      // ignore
    }
  }
}

// Boot
document.body.classList.add("tab-radar");
renderAll();
wireEvents();
pullServerState(true).then(() => {
  checkDueCheckpoint();
  let seen = false;
  try {
    seen = localStorage.getItem(TOUR_DONE_KEY) === "1";
  } catch {
    seen = false;
  }
  if (!seen && $("modal-audit").classList.contains("hidden")) {
    setTimeout(() => startTour(), 350);
  }
});
