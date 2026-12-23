# Android "High & Deadly" Lockdown + Pending-Task Radar

> **Goal:** Make **forgetting pending tasks impossible**, make **YouTube Shorts / useless YouTube / Reddit painful or unreachable**, and keep your Android phone screaming what actually matters — not swipeable notifications.

---

## Step 1: Destroy the 3 Time-Sinks (No Half-Measures)

### A. Reddit — Full Nuke
1. **Uninstall** the Reddit app (and any third-party Reddit client) right now.
2. Add these domains to **NextDNS Denylist** (see Step 2):
   - `reddit.com`
   - `old.reddit.com`
   - `new.reddit.com`
   - `sh.reddit.com`
   - `redd.it`
   - `v.redd.it`
   - `i.redd.it`
3. *Earned-only option:* Leave Reddit blocked 24/7. If you genuinely need a specific thread for work/debugging, search via Google on your laptop during your learning/work block — never browse the feed.

### B. YouTube Shorts & Useless YouTube — Choose Your Kill Level

| Level | Setup | Best For |
| :--- | :--- | :--- |
| **Level 1 — Surgical** *(Keep long-form learning)* | Keep official YouTube app + install **NoScroll** (auto-kicks you out of Shorts instantly) + **Disable Watch History** in Google Account (*kills the Home feed algorithm completely — YouTube becomes a blank search box!*) | If you actively watch technical tutorials on phone |
| **Level 2 — Deadly** *(Recommended)* | **Uninstall/Disable** official YouTube app. Install **Firefox for Android** → add extensions **uBlock Origin** + **Untrap for YouTube** (hides Home feed, Shorts tab, sidebar recommendations, comments, autoplay). Block `youtube.com` inside Chrome/Brave via AppBlock/NextDNS. | Stops 95% of mindless rabbit holes while keeping intentional search |
| **Level 3 — Nuclear** | Uninstall/Disable YouTube app **AND** block `youtube.com`, `m.youtube.com`, `youtu.be`, `googlevideo.com` (strict schedule) in **NextDNS** + lock in **AppBlock Strict Mode**. Allow only during one fixed 30–45 min evening window *after* Red/Overdue tasks hit 0. | If YouTube still steals hours every day |

> **Instant #1 hack (do this right now, takes 30 seconds):** Open YouTube → **Settings → Manage all history → Controls → Turn OFF YouTube History** (and clear watch history). Without history, YouTube turns off the personalized Home feed and stops feeding you junk immediately.

---

## Step 2: System-Wide DNS Block (Cannot Bypass with Incognito)
1. Create a free account at **nextdns.io**.
2. In **Denylist**, add Reddit domains above (and YouTube domains if using Level 3, OR put YouTube on a scheduled block using **Parental Control → Recreation Time** so it only opens during your earned evening window).
3. On Android: **Settings → Network & internet → Private DNS → Private DNS provider hostname** → paste your `<your-id>.dns.nextdns.io` → **Save**.
4. Same NextDNS ID goes on your Windows laptop (see [WINDOWS_QUIET_SETUP.md](file:///c:/Users/Admin-Pc/Documents/Projects/Productive/WINDOWS_QUIET_SETUP.md)).

---

## Step 3: Anti-Uninstall Fortress (Stop Yourself in Weak Moments)

Willpower dies at 11 PM. Use **AppBlock (Strict Mode)** OR **Lock Me Out** so you literally cannot undo your setup on impulse:

1. **Install AppBlock** (or **Lock Me Out** — stronger timed lockouts).
2. Grant **Usage Access**, **Display over other apps**, **Accessibility**, and **Device Administrator** permissions.
3. **Create a Strict Schedule** (e.g., **00:00–20:00** and **21:00–23:59**):
   - Block: `Reddit`, `YouTube` (if Level 2/3), `Chrome`/`Brave` (if bypassing into YouTube mobile web), **Google Play Store** (blocks re-installing!).
   - Block access to Android **Settings** during strict hours *(prevents Force Stop / Clear Data / turning off Private DNS / revoking Accessibility!)*.
4. **Turn ON Strict Mode:**
   - Choose **Time-based lock** (cannot cancel until schedule ends) OR **PIN held by a friend** (strongest).
   - Enable **Prevent uninstall** and **Prevent changing settings**.
5. **Fix Battery Killing (Mandatory!):**
   - Go to **Settings → Apps → [AppBlock / Lock Me Out / NoScroll / MacroDroid / TickTick] → Battery → Unrestricted**.
   - Lock them in your Recent Apps view if your phone brand (Xiaomi/Oppo/Vivo/OnePlus/Samsung) aggressively kills background apps.

---

## Step 4: Turn Android into a "Pending-Task Radar" (Unignorable!)

Install **TickTick** (Free plan covers all of this and syncs quietly to Windows).

### A. Home Screen Page 1 Takeover
- **Delete every entertainment/browser/social shortcut** from Page 1 (keep at most Phone, Messages, Camera, Maps).
- Add a **full-width, 4×4 or 4×5 TickTick Tasks Widget** showing **`Today` + `Overdue`** sorted by **Priority** (Red on top).
- Add a **2nd widget or compact strip** showing **`Next 7 Days`** (so upcoming deadlines are visible a full week *before* panic!).
- Add a **TickTick Quick Add `+` button** directly in your dock or Page 1 bottom corner.
- Turn ON **TickTick Settings → App Icon Badge → Unfinished tasks (Today + Overdue)** so the raw pending count stares at you on every unlock.
- Turn ON **TickTick Settings → Sounds & Notifications → Ongoing / Persistent Notification** (pinned in your notification shade & lock screen — **cannot be accidentally swiped away**).

### B. Android Lock Screen Takeover
- **Settings → Display → Lock screen → Add text on lock screen** → paste:
  `CHECK OVERDUE COUNT FIRST. NO SHORTS. NO REDDIT.`
- Turn ON **Grayscale** permanently or via **Modes & Routines / Digital Wellbeing** (kills colorful dopamine triggers instantly).

---

## Step 5: The Anti-Deadline-Ambush Rules (Never Rush Again)

This directly fixes *"I forget how many tasks are pending and only notice near the deadline"*:

1. **Zero-Memory Capture Rule:** The second a new task, email request, assignment, or promise appears — **never** keep it in your head. Hit `+` (phone) or `Ctrl + Shift + A` (laptop) within **10 seconds**. Drop it into **`Inbox`**.
2. **The Two-Date Rule (Mandatory on every deadline task):**
   - **Title format:** `[DUE: 28 Dec] Finish API report — Next: draft outline`
   - **TickTick Due Date** = **Internal Finish Date** = Real Deadline minus **30% buffer**:
     - Small task (≤3 days out): **1–2 days early**
     - Medium task (1 week out): **2–3 days early**
     - Large task (2+ weeks out): **5–7 days early**
   - **Reminder 1:** Start Trigger Date (morning — *before* urgency starts).
   - **Reminder 2:** Internal Finish Date (hard deadline for you).
3. **Color-Coded Priority Gate:**
   - **Red (High):** Real deadline ≤3 days OR Internal date today/overdue → **BLOCKS earned YouTube window** until completed or progressed 30+ min.
   - **Amber (Medium):** Real deadline 4–7 days → must appear in your daily plan.
   - **Blue (Low):** Real deadline >7 days → waits with a Start Trigger reminder so it never sneaks up.
4. **3-Day Stale Rule:** Any pending task untouched for **3 consecutive days** automatically escalates to **Red** during your nightly audit. No silent rotting!

---

## Step 6: 4 "Deadly" MacroDroid Automations (Beats Ignorable Notifications)

Install **MacroDroid** (Free allows up to 5 macros — you only need 4!). Give it **Unrestricted Battery** + Accessibility/Overlay permission.

| # | Macro Name | Trigger | Action (What Actually Happens) |
| :--- | :--- | :--- | :--- |
| **1** | **Wake-Up Reality Check** | Alarm dismissed *(pair with Alarmy QR/math alarm away from bed)* OR first Screen Unlock after 06:00 | **Wait 1 sec → Launch App: TickTick (Today/Overdue)** + vibrate + Dialog: *"How many pending? Pick MIT #1 before anything else."* |
| **2** | **Distraction Trap Redirect** | Application Launched: **YouTube / Reddit / Chrome** *(during Focus hours)* | **Press Home → Launch TickTick** + Full-screen Alert: *"NO. Clear your Red/Overdue tasks first."* |
| **3** | **Forced Pending Audit (2×/day)** | Day/Time: **14:00** and **21:00** daily | **Launch TickTick → Vibrate pattern + Alert:** *"2-min Audit: Count pending tasks, clear Inbox, apply 3-Day Stale rule, set tomorrow's MIT #1."* |
| **4** | **Unlock Friction Gate** | Screen Unlocked *(every unlock during Focus hours, rate-limited e.g. every 15–20 min)* | Optional **hard dialog** with single button: *"Why am I picking up this phone? Check TickTick?"* (Breaks autopilot thumb unlocks.) |

> **Why this works when notifications fail:** A notification asks politely for attention and dies in one swipe. MacroDroid physically **hijacks the screen** and puts your overdue/pending list in front of your eyes every single morning, every distraction attempt, and twice a day.

---

## Step 7: 15-Minute Deployment Checklist (Do In This Exact Order)
- [ ] Uninstall Reddit app (and disable/uninstall official YouTube app OR install **NoScroll** + turn off YouTube Watch History).
- [ ] Create **NextDNS** profile, add Reddit (and optional YouTube schedule), set **Private DNS** on Android.
- [ ] Install **TickTick**, create 1 **`Pending / Active`** list + `Inbox`, add the giant Page-1 widget + Ongoing Notification + app icon badge count.
- [ ] Dump **every single pending task** you currently know about into TickTick using `[DUE: DD MMM] Task — Next: first step` with Internal Finish Dates.
- [ ] Install **AppBlock (Strict Mode)** or **Lock Me Out** → block Reddit, Play Store, Settings during focus hours → enable **Prevent Uninstall**.
- [ ] Install **MacroDroid** → build Macros #1, #2, and #3 (add #4 if you still compulsively unlock).
- [ ] Set **Battery = Unrestricted** for all 4 apps (AppBlock, NoScroll, MacroDroid, TickTick).
- [ ] Turn ON **Grayscale** + Lock screen text + charge phone **outside bed reach** tonight.
