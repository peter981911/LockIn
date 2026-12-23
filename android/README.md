# LockIn Native Android APK — Build & Install

Native Kotlin + Jetpack Compose Android app with:
- **SQLite offline storage** (zero laptop needed)
- **Live Home Screen widget** (`Danger / Overdue / Pending / Gate`)
- **Real OS-level YouTube Shorts & Reddit blocker** (`AccessibilityService` — with optional **Block ALL YouTube** toggle when Red tasks are locked)
- **Exact daily checkpoint alarms** (`08:30`, `14:00`, `21:00`, survives reboot)
- **Two-Date early deadline engine + 3-day stale escalation + 15s Gate pause + Focus timer + 7-step Guided Tour**

## Build Your APK (Fastest — GitHub Actions, Zero PC Install)
1. Create a **private GitHub repo** and push this folder:
   ```powershell
   git init
   git add .
   git commit -m "Initial LockIn web + Android APK"
   git branch -M main
   git remote add origin https://github.com/<YOUR-USERNAME>/<YOUR-REPO>.git
   git push -u origin main
   ```
2. On GitHub, open the **Actions** tab → **Build LockIn Android APK** (takes ~3–5 min).
3. Download **`LockIn-Android-APK`** → unzip → transfer `app-debug.apk` to your Android phone → install.

## First-Time Android Setup (Takes 1 Minute)
1. Complete the built-in **7-step Guided Tour** when the app opens.
2. Open **Setup** tab and turn ON:
   - **Notifications**
   - **Shorts & Reddit Blocker** *(if grayed out on Android 13/14+, open phone **Settings → Apps → LockIn → ⋮ → Allow restricted settings** first)*
   - **Exact Daily Alarms**
   - **Unrestricted Battery**
3. Long-press your Android Home Screen → **Widgets** → add **LockIn Radar** to Page 1.
