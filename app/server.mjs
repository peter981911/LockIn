import http from "node:http";
import fs from "node:fs";
import fsp from "node:fs/promises";
import path from "node:path";
import os from "node:os";
import crypto from "node:crypto";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PUBLIC_DIR = path.join(__dirname, "public");
const DATA_DIR = path.join(__dirname, "data");
const STATE_FILE = path.join(DATA_DIR, "state.json");

const PORT = Number(process.env.PORT || 4173);
const ALLOW_LAN = process.argv.includes("--lan") || process.env.LOCKIN_LAN === "1";
const HOST = ALLOW_LAN ? "0.0.0.0" : "127.0.0.1";

const MIME_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".mjs": "application/javascript; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".webmanifest": "application/manifest+json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".ico": "image/x-icon",
};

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

function todayIso() {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, "0");
  const d = String(now.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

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

let writeQueue = Promise.resolve();

async function ensureDataDir() {
  await fsp.mkdir(DATA_DIR, { recursive: true });
}

async function readState() {
  await ensureDataDir();
  try {
    const raw = await fsp.readFile(STATE_FILE, "utf8");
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
  } catch (err) {
    if (err.code === "ENOENT") {
      const fresh = defaultState();
      await writeStateAtomic(fresh);
      return fresh;
    }
    throw err;
  }
}

async function writeStateAtomic(state) {
  await ensureDataDir();
  state.updatedAt = new Date().toISOString();
  const tmpFile = `${STATE_FILE}.${crypto.randomUUID()}.tmp`;
  await fsp.writeFile(tmpFile, JSON.stringify(state, null, 2), "utf8");
  await fsp.rename(tmpFile, STATE_FILE);
}

function mutateState(fn) {
  const job = writeQueue.then(async () => {
    const state = await readState();
    const result = await fn(state);
    await writeStateAtomic(state);
    return { state, result };
  });
  writeQueue = job.catch(() => {});
  return job;
}

function computeInternalDate(deadlineStr, bufferPercent = 30) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(deadlineStr)) return "";
  const now = new Date(`${todayIso()}T00:00:00`);
  const due = new Date(`${deadlineStr}T00:00:00`);
  const daysOut = Math.round((due - now) / 86400000);
  if (daysOut <= 0) return todayIso();
  if (daysOut === 1) return todayIso();
  let bufferDays = Math.ceil((daysOut * bufferPercent) / 100);
  if (daysOut >= 2 && daysOut <= 3) bufferDays = Math.max(1, bufferDays);
  if (daysOut >= 4 && daysOut <= 7) bufferDays = Math.max(2, bufferDays);
  if (bufferDays > 7) bufferDays = 7;
  if (bufferDays >= daysOut) bufferDays = daysOut - 1;
  const internal = new Date(due.getTime() - bufferDays * 86400000);
  const y = internal.getFullYear();
  const m = String(internal.getMonth() + 1).padStart(2, "0");
  const d = String(internal.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

function sendJson(res, status, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store",
  });
  res.end(body);
}

function readJsonBody(req, maxBytes = 1024 * 512) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on("data", (chunk) => {
      size += chunk.length;
      if (size > maxBytes) {
        reject(new Error("Payload too large"));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => {
      if (chunks.length === 0) return resolve({});
      try {
        resolve(JSON.parse(Buffer.concat(chunks).toString("utf8")));
      } catch {
        reject(new Error("Invalid JSON body"));
      }
    });
    req.on("error", reject);
  });
}

function sanitizeText(value, maxLen = 200) {
  return String(value ?? "").trim().slice(0, maxLen);
}

function icsEscape(str) {
  return String(str ?? "")
    .replace(/\\/g, "\\\\")
    .replace(/;/g, "\\;")
    .replace(/,/g, "\\,")
    .replace(/\r?\n/g, "\\n");
}

function toIcsDate(isoDate) {
  return isoDate.replace(/-/g, "");
}

function nextDayIcs(isoDate) {
  const dt = new Date(`${isoDate}T00:00:00`);
  dt.setDate(dt.getDate() + 1);
  const y = dt.getFullYear();
  const m = String(dt.getMonth() + 1).padStart(2, "0");
  const d = String(dt.getDate()).padStart(2, "0");
  return `${y}${m}${d}`;
}

function buildIcs(state) {
  const stamp = new Date().toISOString().replace(/[-:]/g, "").split(".")[0] + "Z";
  const lines = [
    "BEGIN:VCALENDAR",
    "VERSION:2.0",
    "PRODID:-//LockIn//Deadly Pending Radar//EN",
    "CALSCALE:GREGORIAN",
    "X-WR-CALNAME:LockIn Deadlines",
  ];

  // Daily audit alarms so Android native calendar rings even if browser is closed
  for (const cp of state.settings.checkpoints || DEFAULT_SETTINGS.checkpoints) {
    if (!/^\d{2}:\d{2}$/.test(cp)) continue;
    const [hh, mm] = cp.split(":");
    const endTotal = Number(hh) * 60 + Number(mm) + 10;
    const endHh = String(Math.floor(endTotal / 60) % 24).padStart(2, "0");
    const endMm = String(endTotal % 60).padStart(2, "0");
    const startDate = toIcsDate(todayIso());
    const endDate = endTotal >= 1440 ? nextDayIcs(todayIso()) : startDate;
    lines.push(
      "BEGIN:VEVENT",
      `UID:lockin-checkpoint-${hh}${mm}@local`,
      `DTSTAMP:${stamp}`,
      `DTSTART:${startDate}T${hh}${mm}00`,
      `DTEND:${endDate}T${endHh}${endMm}00`,
      "RRULE:FREQ=DAILY",
      `SUMMARY:${icsEscape("LockIn Check: Count pending & Red tasks")}`,
      `DESCRIPTION:${icsEscape("Open LockIn. Count pending tasks, advance Red/Stale task, NO Shorts/Reddit.")}`,
      "BEGIN:VALARM",
      "ACTION:DISPLAY",
      `DESCRIPTION:${icsEscape("LockIn Checkpoint — Check your pending count now.")}`,
      "TRIGGER:PT0M",
      "END:VALARM",
      "END:VEVENT"
    );
  }

  for (const task of state.tasks) {
    if (task.done || task.deleted || !/^\d{4}-\d{2}-\d{2}$/.test(task.deadline)) continue;
    const nextNote = task.nextAction ? `Next 5m: ${task.nextAction}` : "Open LockIn and start 5 min.";

    if (task.internalDate && task.internalDate !== task.deadline) {
      lines.push(
        "BEGIN:VEVENT",
        `UID:lockin-early-${task.id}@local`,
        `DTSTAMP:${stamp}`,
        `DTSTART;VALUE=DATE:${toIcsDate(task.internalDate)}`,
        `DTEND;VALUE=DATE:${nextDayIcs(task.internalDate)}`,
        `SUMMARY:${icsEscape(`[FINISH EARLY] ${task.title}`)}`,
        `DESCRIPTION:${icsEscape(`Real deadline: ${task.deadline}. ${nextNote}`)}`,
        "BEGIN:VALARM",
        "ACTION:DISPLAY",
        `DESCRIPTION:${icsEscape(`Early target for: ${task.title}`)}`,
        "TRIGGER:PT9H",
        "END:VALARM",
        "END:VEVENT"
      );
    }

    lines.push(
      "BEGIN:VEVENT",
      `UID:lockin-due-${task.id}@local`,
      `DTSTAMP:${stamp}`,
      `DTSTART;VALUE=DATE:${toIcsDate(task.deadline)}`,
      `DTEND;VALUE=DATE:${nextDayIcs(task.deadline)}`,
      `SUMMARY:${icsEscape(`[REAL DEADLINE] ${task.title}`)}`,
      `DESCRIPTION:${icsEscape(nextNote)}`,
      "BEGIN:VALARM",
      "ACTION:DISPLAY",
      `DESCRIPTION:${icsEscape(`DEADLINE TODAY: ${task.title}`)}`,
      "TRIGGER:PT8H",
      "END:VALARM",
      "END:VEVENT"
    );
  }

  lines.push("END:VCALENDAR");
  return lines.join("\r\n") + "\r\n";
}

function getLanAddresses() {
  const ifaces = os.networkInterfaces();
  const out = [];
  for (const entries of Object.values(ifaces)) {
    for (const info of entries || []) {
      if (info.family === "IPv4" && !info.internal) out.push(info.address);
    }
  }
  return out;
}

async function handleApi(req, res, pathname) {
  if (req.method === "GET" && pathname === "/api/health") {
    return sendJson(res, 200, { ok: true, serverTime: new Date().toISOString(), lan: ALLOW_LAN });
  }

  if (req.method === "GET" && pathname === "/api/state") {
    const state = await readState();
    const visibleTasks = state.tasks.filter((t) => !t.deleted);
    return sendJson(res, 200, { ...state, tasks: visibleTasks });
  }

  if (req.method === "POST" && pathname === "/api/sync") {
    const body = await readJsonBody(req, 1024 * 1024);
    const incoming = Array.isArray(body.tasks) ? body.tasks : [];
    const { state } = await mutateState((s) => {
      const byId = new Map();
      for (const existing of s.tasks) {
        if (existing && existing.id) byId.set(existing.id, existing);
      }
      const parseMs = (v) => {
        if (!v) return 0;
        if (typeof v === "number") return v;
        const ms = Date.parse(v);
        return Number.isNaN(ms) ? 0 : ms;
      };
      for (const raw of incoming.slice(0, 500)) {
        if (!raw || !raw.id) continue;
        const id = sanitizeText(raw.id, 64);
        const existing = byId.get(id);
        const incomingMs = parseMs(raw.lastTouchedAt);
        const existingMs = existing ? parseMs(existing.lastTouchedAt) : -1;
        if (!existing || incomingMs >= existingMs) {
          const deadline = /^\d{4}-\d{2}-\d{2}$/.test(raw.deadline || "") ? raw.deadline : "";
          const repeatRule = raw.repeatRule === "daily" || raw.repeatRule === "weekly" ? raw.repeatRule : "";
          const mergedMinutes = { ...(existing?.minutesByDate || {}) };
          if (raw.minutesByDate && typeof raw.minutesByDate === "object") {
            for (const [k, val] of Object.entries(raw.minutesByDate)) {
              mergedMinutes[k] = Math.max(Number(mergedMinutes[k]) || 0, Number(val) || 0);
            }
          }
          byId.set(id, {
            id,
            title: sanitizeText(raw.title, 180) || existing?.title || "Untitled",
            deadline,
            internalDate: /^\d{4}-\d{2}-\d{2}$/.test(raw.internalDate || "")
              ? raw.internalDate
              : (deadline ? computeInternalDate(deadline, s.settings.bufferPercent) : ""),
            nextAction: sanitizeText(raw.nextAction, 180),
            category: sanitizeText(raw.category, 32) || "Work",
            done: Boolean(raw.done),
            doneAt: raw.doneAt || null,
            createdAt: raw.createdAt || existing?.createdAt || new Date().toISOString(),
            lastTouchedAt: raw.lastTouchedAt || new Date().toISOString(),
            minutesByDate: mergedMinutes,
            deferCount: Number(raw.deferCount) || 0,
            lastDeferReason: sanitizeText(raw.lastDeferReason, 200),
            repeatRule,
            deleted: Boolean(raw.deleted),
          });
        }
      }
      s.tasks = Array.from(byId.values());
    });
    return sendJson(res, 200, { tasks: state.tasks, updatedAt: state.updatedAt });
  }

  if (req.method === "GET" && pathname === "/api/calendar.ics") {
    const state = await readState();
    const ics = buildIcs(state);
    res.writeHead(200, {
      "Content-Type": "text/calendar; charset=utf-8",
      "Content-Disposition": 'attachment; filename="lockin-deadlines.ics"',
      "Cache-Control": "no-store",
    });
    return res.end(ics);
  }

  if (req.method === "POST" && pathname === "/api/tasks") {
    const body = await readJsonBody(req);
    const title = sanitizeText(body.title, 180);
    if (!title) return sendJson(res, 400, { error: "Task title is required" });
    const deadline = /^\d{4}-\d{2}-\d{2}$/.test(body.deadline || "") ? body.deadline : "";
    const nextAction = sanitizeText(body.nextAction, 180);
    const nowIso = new Date().toISOString();
    const { state, result } = await mutateState((s) => {
      const task = {
        id: sanitizeText(body.id, 64) || crypto.randomUUID(),
        title,
        deadline,
        internalDate: deadline
          ? (/^\d{4}-\d{2}-\d{2}$/.test(body.internalDate || "")
              ? body.internalDate
              : computeInternalDate(deadline, s.settings.bufferPercent))
          : "",
        nextAction,
        category: sanitizeText(body.category, 32) || "Task",
        done: false,
        doneAt: null,
        createdAt: nowIso,
        lastTouchedAt: nowIso,
        minutesByDate: {},
        deferCount: 0,
        lastDeferReason: "",
      };
      s.tasks.unshift(task);
      return task;
    });
    return sendJson(res, 201, { task: result, updatedAt: state.updatedAt });
  }

  const taskMatch = pathname.match(/^\/api\/tasks\/([^/]+)$/);
  if (taskMatch && req.method === "PATCH") {
    const id = decodeURIComponent(taskMatch[1]);
    const body = await readJsonBody(req);
    const nowIso = new Date().toISOString();
    let notFound = false;
    const { state, result } = await mutateState((s) => {
      const task = s.tasks.find((t) => t.id === id);
      if (!task) {
        notFound = true;
        return null;
      }
      if (body.title !== undefined) {
        const title = sanitizeText(body.title, 180);
        if (title) task.title = title;
      }
      if (body.nextAction !== undefined) {
        task.nextAction = sanitizeText(body.nextAction, 180);
      }
      if (body.category !== undefined) {
        task.category = sanitizeText(body.category, 32) || "Task";
      }
      if (body.deadline !== undefined) {
        const d = /^\d{4}-\d{2}-\d{2}$/.test(body.deadline || "") ? body.deadline : "";
        task.deadline = d;
        task.internalDate = d ? computeInternalDate(d, s.settings.bufferPercent) : "";
      }
      if (body.internalDate !== undefined && /^\d{4}-\d{2}-\d{2}$/.test(body.internalDate || "")) {
        task.internalDate = body.internalDate;
      }
      if (typeof body.done === "boolean") {
        task.done = body.done;
        task.doneAt = body.done ? nowIso : null;
      }
      if (typeof body.addMinutes === "number" && body.addMinutes > 0) {
        const key = todayIso();
        if (!task.minutesByDate || typeof task.minutesByDate !== "object") {
          task.minutesByDate = {};
        }
        task.minutesByDate[key] = (Number(task.minutesByDate[key]) || 0) + Math.min(240, Math.round(body.addMinutes));
      }
      if (body.deferReason !== undefined) {
        task.deferCount = (Number(task.deferCount) || 0) + 1;
        task.lastDeferReason = sanitizeText(body.deferReason, 200);
      }
      task.lastTouchedAt = nowIso;
      return task;
    });
    if (notFound) return sendJson(res, 404, { error: "Task not found" });
    return sendJson(res, 200, { task: result, updatedAt: state.updatedAt });
  }

  if (taskMatch && req.method === "DELETE") {
    const id = decodeURIComponent(taskMatch[1]);
    const nowIso = new Date().toISOString();
    let removed = false;
    const { state } = await mutateState((s) => {
      const task = s.tasks.find((t) => t.id === id && !t.deleted);
      if (task) {
        task.deleted = true;
        task.lastTouchedAt = nowIso;
        removed = true;
      }
    });
    if (!removed) return sendJson(res, 404, { error: "Task not found" });
    return sendJson(res, 200, { ok: true, updatedAt: state.updatedAt });
  }

  if (req.method === "POST" && pathname === "/api/focus") {
    const body = await readJsonBody(req);
    const minutes = Math.max(1, Math.min(240, Math.round(Number(body.minutes) || 0)));
    const taskId = body.taskId ? sanitizeText(body.taskId, 64) : null;
    const note = sanitizeText(body.note, 220);
    const nowIso = new Date().toISOString();
    const key = todayIso();
    const { state, result } = await mutateState((s) => {
      const log = { id: crypto.randomUUID(), taskId, minutes, note, date: key, at: nowIso };
      s.focusLogs.unshift(log);
      if (s.focusLogs.length > 300) s.focusLogs = s.focusLogs.slice(0, 300);
      if (taskId) {
        const task = s.tasks.find((t) => t.id === taskId);
        if (task) {
          if (!task.minutesByDate || typeof task.minutesByDate !== "object") task.minutesByDate = {};
          task.minutesByDate[key] = (Number(task.minutesByDate[key]) || 0) + minutes;
          task.lastTouchedAt = nowIso;
        }
      }
      return log;
    });
    return sendJson(res, 201, { log: result, updatedAt: state.updatedAt });
  }

  if (req.method === "POST" && pathname === "/api/checkin") {
    const body = await readJsonBody(req);
    const slot = sanitizeText(body.slot, 16);
    const key = todayIso();
    const { state } = await mutateState((s) => {
      if (!Array.isArray(s.dailyChecks[key])) s.dailyChecks[key] = [];
      if (slot && !s.dailyChecks[key].includes(slot)) s.dailyChecks[key].push(slot);
    });
    return sendJson(res, 200, { dailyChecks: state.dailyChecks[key], updatedAt: state.updatedAt });
  }

  if (req.method === "POST" && pathname === "/api/gate-unlock") {
    const body = await readJsonBody(req);
    const key = todayIso();
    const minutes = Math.max(5, Math.min(60, Math.round(Number(body.minutes) || 30)));
    const reason = sanitizeText(body.reason, 180);
    const until = Date.now() + minutes * 60 * 1000;
    const { state } = await mutateState((s) => {
      s.gateUnlocks[key] = { until, reason, override: Boolean(body.override), at: new Date().toISOString() };
    });
    return sendJson(res, 200, { unlock: state.gateUnlocks[key], updatedAt: state.updatedAt });
  }

  if (req.method === "PUT" && pathname === "/api/settings") {
    const body = await readJsonBody(req);
    const { state } = await mutateState((s) => {
      if (Array.isArray(body.checkpoints)) {
        const cleaned = body.checkpoints.filter((c) => /^\d{2}:\d{2}$/.test(c)).slice(0, 5);
        if (cleaned.length > 0) s.settings.checkpoints = cleaned;
      }
      if (typeof body.staleDays === "number") {
        s.settings.staleDays = Math.max(1, Math.min(14, Math.round(body.staleDays)));
      }
      if (typeof body.bufferPercent === "number") {
        s.settings.bufferPercent = Math.max(10, Math.min(60, Math.round(body.bufferPercent)));
      }
      if (typeof body.earnedMinutes === "number") {
        s.settings.earnedMinutes = Math.max(10, Math.min(90, Math.round(body.earnedMinutes)));
      }
      if (typeof body.redUnlockWorkMinutes === "number") {
        s.settings.redUnlockWorkMinutes = Math.max(5, Math.min(90, Math.round(body.redUnlockWorkMinutes)));
      }
      if (typeof body.soundEnabled === "boolean") s.settings.soundEnabled = body.soundEnabled;
      if (typeof body.laptopQuietMode === "boolean") s.settings.laptopQuietMode = body.laptopQuietMode;
      if (typeof body.browserNotifications === "boolean") {
        s.settings.browserNotifications = body.browserNotifications;
      }
    });
    return sendJson(res, 200, { settings: state.settings, updatedAt: state.updatedAt });
  }

  if (req.method === "POST" && pathname === "/api/import") {
    const body = await readJsonBody(req, 1024 * 1024);
    if (!body || !Array.isArray(body.tasks)) {
      return sendJson(res, 400, { error: "Import payload must include tasks array" });
    }
    const { state } = await mutateState((s) => {
      s.tasks = body.tasks.slice(0, 500).map((t) => ({
        id: sanitizeText(t.id, 64) || crypto.randomUUID(),
        title: sanitizeText(t.title, 180) || "Untitled task",
        deadline: /^\d{4}-\d{2}-\d{2}$/.test(t.deadline || "") ? t.deadline : "",
        internalDate: /^\d{4}-\d{2}-\d{2}$/.test(t.internalDate || "") ? t.internalDate : "",
        nextAction: sanitizeText(t.nextAction, 180),
        category: sanitizeText(t.category, 32) || "Task",
        done: Boolean(t.done),
        doneAt: t.doneAt || null,
        createdAt: t.createdAt || new Date().toISOString(),
        lastTouchedAt: t.lastTouchedAt || new Date().toISOString(),
        minutesByDate: t.minutesByDate && typeof t.minutesByDate === "object" ? t.minutesByDate : {},
        deferCount: Number(t.deferCount) || 0,
        lastDeferReason: sanitizeText(t.lastDeferReason, 200),
      }));
      if (body.settings && typeof body.settings === "object") {
        s.settings = { ...s.settings, ...body.settings };
      }
      if (Array.isArray(body.focusLogs)) {
        s.focusLogs = body.focusLogs.slice(0, 300);
      }
    });
    return sendJson(res, 200, state);
  }

  return sendJson(res, 404, { error: "Not found" });
}

async function serveStatic(res, pathname) {
  const rel = pathname === "/" ? "index.html" : pathname.replace(/^\/+/, "");
  const resolved = path.resolve(PUBLIC_DIR, rel);
  if (!resolved.startsWith(PUBLIC_DIR + path.sep) && resolved !== PUBLIC_DIR) {
    res.writeHead(403);
    return res.end("Forbidden");
  }
  try {
    const stat = await fsp.stat(resolved);
    if (!stat.isFile()) {
      res.writeHead(404);
      return res.end("Not found");
    }
    const ext = path.extname(resolved).toLowerCase();
    const contentType = MIME_TYPES[ext] || "application/octet-stream";
    const headers = { "Content-Type": contentType };
    if (ext === ".html" || ext === ".js" || ext === ".css" || ext === ".webmanifest") {
      headers["Cache-Control"] = "no-cache";
    }
    res.writeHead(200, headers);
    fs.createReadStream(resolved).pipe(res);
  } catch (err) {
    if (err.code === "ENOENT") {
      res.writeHead(404);
      return res.end("Not found");
    }
    throw err;
  }
}

const server = http.createServer(async (req, res) => {
  try {
    const url = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
    if (url.pathname.startsWith("/api/")) {
      await handleApi(req, res, url.pathname);
    } else {
      await serveStatic(res, url.pathname);
    }
  } catch (err) {
    console.error("Request error:", err.message);
    if (!res.headersSent) {
      sendJson(res, 500, { error: err.message || "Internal server error" });
    }
  }
});

server.listen(PORT, HOST, () => {
  console.log(`\nLockIn server running:`);
  console.log(`  Laptop (quiet): http://localhost:${PORT}`);
  if (ALLOW_LAN) {
    const ips = getLanAddresses();
    if (ips.length > 0) {
      console.log(`  Android (Wi-Fi):`);
      for (const ip of ips) {
        console.log(`    -> http://${ip}:${PORT}`);
      }
    } else {
      console.log(`  Android (Wi-Fi): no external IPv4 detected`);
    }
  } else {
    console.log(`  Tip: pass --lan (or run start-lockin.cmd) to connect your Android phone.`);
  }
  console.log("");
});
