# LockIn — Quick Start (3 Steps)

One clean custom interface for **Android (phone-first)** and **Windows (quiet & minimal)**. No juggling TickTick, MacroDroid, or complex setups.

## 1. Start It on Your Laptop
Double-click [start-lockin.cmd](file:///c:/Users/Admin-Pc/Documents/Projects/Productive/start-lockin.cmd) *(or run `node app/server.mjs --lan` in this folder)*.

It prints two links:
- **Laptop (quiet):** `http://localhost:4173` — press **`N`** or **`Ctrl+K`** to add a task in 2 seconds; click **`Quiet`** to shrink it down.
- **Android (same Wi-Fi):** `http://<YOUR-LAN-IP>:4173`

*(Note: If your phone can't reach it, allow Node.js on Private Networks when Windows Firewall pops up.)*

## 2. Put It on Your Android Home Screen
1. Open the printed `http://<YOUR-LAN-IP>:4173` link in **Chrome on Android**.
2. Tap **⋮ → Add to Home screen** → **Add**.
3. Open **Setup** tab inside LockIn → tap **Download Deadline Alarms (.ics)** → tap the downloaded file to import into your phone Calendar.
   - Now your phone's **native Calendar rings loudly** for every early target, real deadline, and daily `08:30 / 14:00 / 21:00` reality check — even when Chrome is closed!

## 3. Only 2 Non-App Rules for YouTube / Shorts / Reddit
Because a browser interface cannot uninstall other Android apps:
1. **Uninstall Reddit** and open YouTube → **Settings → Manage all history → Turn OFF Watch History** (kills the Home feed algorithm).
2. *(Optional)* Install **NoScroll** (blocks YouTube Shorts) or add Reddit/YouTube to **NextDNS Private DNS**.

## Want It Online 24/7 (Even When Your Laptop Is Off)?
Right now it syncs over your home Wi-Fi (and still works offline on your phone, auto-syncing when back in range). Whenever you want **HTTPS install + 24/7 anywhere sync + push notifications**, we can deploy this exact app to **Cloudflare Workers + D1** (free tier).
