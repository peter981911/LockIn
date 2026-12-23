# Windows Laptop: Quiet, Low-Visibility Setup

> **Design rule:** High & deadly on **Android**; **nearly invisible** on **Windows**. No desktop widgets, no floating banners, no popup spam — only silent blocking + 3-second task capture feeding your phone radar.

---

## 1. Silent Task Capture (Feeds Your Android Radar Automatically)
1. Install **TickTick for Windows** (sign into the **exact same account** as Android).
2. **Settings:**
   - **Start with Windows:** ON (minimized to system tray — zero taskbar clutter).
   - **Notifications / Popups:** Turn OFF noisy toast alerts on Windows (your Android phone is the loud alarm!).
   - **Global Quick Add Hotkey:** Confirm **`Ctrl + Shift + A`** (or set your favorite chord).
3. **Rule:** Anytime a new pending task arrives while working on your laptop (email, chat, meeting, bug, assignment):
   - Press **`Ctrl + Shift + A`** → type `[DUE: DD MMM] Task — Next: <5-min step>` → set **Internal Finish Date** (real deadline minus 30% buffer) → hit `Enter`.
   - Window vanishes in 3 seconds. Your **Android phone** immediately updates its widget, badge count, persistent notification, and 2×/day MacroDroid audit!

---

## 2. Silent Distraction Blocking (Zero Clutter)
1. **System-Wide DNS (NextDNS):**
   - Attach the **same NextDNS profile** from [ANDROID_DEADLY_SETUP.md](file:///c:/Users/Admin-Pc/Documents/Projects/Productive/ANDROID_DEADLY_SETUP.md) to Windows (NextDNS Windows app *or* Browser DNS-over-HTTPS using `https://dns.nextdns.io/<your-id>`).
   - Reddit dies silently everywhere (all browsers, incognito included).
2. **YouTube Feedectomy (Silent Browser Extensions):**
   - Install **Unhook** (Chrome/Edge/Firefox): hide **Home Feed, Shorts, Video Sidebar, End Screen Suggestions, Comments, Autoplay**. YouTube quietly becomes a calm, blank search tool for learning.
   - Install **LeechBlock NG** (free) on your main browser: set strict blocks for `reddit.com` and `youtube.com/shorts*` (and optional full `youtube.com` schedule during deep work hours).
3. **Browser Profile Split (Optional, Ultra Clean):**
   - Stay logged **out** of personal Google/YouTube/Reddit accounts in your main work browser profile.

---

## 3. Optional Extra Hard Block: `windows/focus-block.ps1`
If you want an extra zero-cost OS-level `hosts` block (in addition to NextDNS) that stays completely invisible in the background, use [focus-block.ps1](file:///c:/Users/Admin-Pc/Documents/Projects/Productive/windows/focus-block.ps1):

```powershell
# Check status (works without Admin)
.\windows\focus-block.ps1 -Mode status

# Run PowerShell as Administrator to enable Reddit block:
.\windows\focus-block.ps1 -Mode enable

# Also block ALL YouTube domains at OS level (warning: blocks learning videos too):
.\windows\focus-block.ps1 -Mode enable -IncludeYouTube

# Restore clean hosts file:
.\windows\focus-block.ps1 -Mode disable
```

> **Note:** On Windows, editing the `hosts` file automatically creates a backup at `%SystemRoot%\System32\drivers\etc\hosts.productive-backup` and flushes DNS cache. Pair with NextDNS + Unhook because a `hosts` file alone cannot block *only* YouTube Shorts without blocking all of YouTube.
