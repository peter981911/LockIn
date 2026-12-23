package com.lockin.app.blocker

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.lockin.app.MainActivity
import com.lockin.app.data.TaskStore
import com.lockin.app.model.AppSettings

class DistractionBlockerService : AccessibilityService() {

    private val redditPackages = setOf(
        "com.reddit.frontpage",
        "com.rubenmayayo.reddit",
        "ml.docilealligator.infinityforreddit",
        "com.andrewshu.android.reddit"
    )

    private val browserUrlViewIds = mapOf(
        "com.android.chrome" to listOf("com.android.chrome:id/url_bar"),
        "com.brave.browser" to listOf("com.brave.browser:id/url_bar"),
        "com.microsoft.emmx" to listOf("com.microsoft.emmx:id/url_bar"),
        "com.sec.android.app.sbrowser" to listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text"),
        "org.mozilla.firefox" to listOf(
            "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
            "org.mozilla.firefox:id/url_bar_title"
        ),
        "com.opera.browser" to listOf("com.opera.browser:id/url_field"),
        "com.kiwibrowser.browser" to listOf("com.kiwibrowser.browser:id/url_bar")
    )

    private val shortsViewIds = listOf(
        "com.google.android.youtube:id/reel_player_page_container",
        "com.google.android.youtube:id/reel_watch_fragment_root",
        "com.google.android.youtube:id/reel_recycler",
        "com.google.android.youtube:id/reel_player_underlay",
        "com.google.android.youtube:id/reel_player_overlay_root"
    )

    private var lastRedirectAt = 0L
    private var cachedVersion = -1L
    private var cachedAtMs = 0L
    private var cachedSettings = AppSettings()
    private var cachedGateLocked = false
    private var cachedUnlockUntilMs = 0L
    private var cachedStrictUnlocked = false
    private var cachedHasUrgent = false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == applicationContext.packageName) return

        val now = System.currentTimeMillis()
        if (now - lastRedirectAt < 3000L) return

        val store = TaskStore.getInstance(applicationContext)
        val ver = store.getStateVersion()
        if (ver != cachedVersion || now - cachedAtMs > 2000L) {
            cachedSettings = store.getSettings()
            cachedUnlockUntilMs = store.getGateUnlockUntilMs()
            cachedHasUrgent = store.hasUnclearedUrgentTasks()
            cachedGateLocked = store.isGateLocked()
            cachedStrictUnlocked = store.isStrictUnlockedNow()
            cachedVersion = ver
            cachedAtMs = now
        }

        val settings = cachedSettings

        // Optional Strict Mode: block tampering with LockIn inside Android Settings while urgent tasks exist
        if (settings.strictMode && cachedHasUrgent && !cachedStrictUnlocked && pkg == "com.android.settings") {
            if (isTamperingWithLockIn(rootInActiveWindow)) {
                redirect("Strict Mode active — use cooldown in Settings", now)
                return
            }
        }

        // Fast exit for packages we don't care about
        val isBuiltInWatched = pkg in redditPackages || pkg == "com.google.android.youtube" || pkg in browserUrlViewIds
        val isCustomBlocked = pkg in settings.customBlockedPackages
        if (!isBuiltInWatched && !isCustomBlocked) return

        if (now < cachedUnlockUntilMs) return

        var blockMessage = ""
        when {
            isCustomBlocked -> {
                blockMessage = "App blocked"
            }

            pkg in redditPackages && settings.blockReddit -> {
                blockMessage = "Reddit blocked"
            }

            pkg == "com.google.android.youtube" -> {
                if (settings.blockAllYouTubeWhenLocked && cachedGateLocked) {
                    blockMessage = "YouTube paused — clear urgent tasks"
                } else if (settings.blockShorts && isShortsScreenOpen(rootInActiveWindow)) {
                    blockMessage = "Shorts blocked"
                }
            }

            pkg in browserUrlViewIds -> {
                val url = readBrowserUrl(pkg, rootInActiveWindow) ?: return
                blockMessage = evaluateBrowserUrl(
                    url,
                    settings.blockReddit,
                    settings.blockShorts,
                    settings.blockAllYouTubeWhenLocked,
                    cachedGateLocked
                )
            }
        }

        if (blockMessage.isNotEmpty()) {
            redirect(blockMessage, now)
        }
    }

    private fun redirect(message: String, now: Long) {
        lastRedirectAt = now
        performGlobalAction(GLOBAL_ACTION_HOME)
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("blocked_reason", message)
        }
        startActivity(intent)
    }

    private fun isTamperingWithLockIn(root: AccessibilityNodeInfo?): Boolean {
        root ?: return false
        return try {
            val matches = root.findAccessibilityNodeInfosByText("LockIn")
            if (matches.isNullOrEmpty()) return false
            val dangerWords = listOf("Force stop", "Uninstall", "Disable", "Use LockIn Blocker", "Stop")
            dangerWords.any { word ->
                !root.findAccessibilityNodeInfosByText(word).isNullOrEmpty()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun readBrowserUrl(pkg: String, root: AccessibilityNodeInfo?): String? {
        root ?: return null
        val ids = browserUrlViewIds[pkg] ?: return null
        return try {
            for (viewId in ids) {
                val nodes = root.findAccessibilityNodeInfosByViewId(viewId)
                val node = nodes?.firstOrNull() ?: continue
                if (node.isFocused) return null
                val text = node.text?.toString()?.trim()?.lowercase()
                if (!text.isNullOrEmpty()) return text
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun evaluateBrowserUrl(
        rawUrl: String,
        blockReddit: Boolean,
        blockShorts: Boolean,
        blockAllYouTube: Boolean,
        gateLocked: Boolean
    ): String {
        val clean = rawUrl.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        val isReddit = clean.startsWith("reddit.com") ||
            clean.startsWith("old.reddit.com") ||
            clean.startsWith("new.reddit.com") ||
            clean.startsWith("sh.reddit.com") ||
            clean.startsWith("m.reddit.com") ||
            clean.startsWith("redd.it")
        if (blockReddit && isReddit) return "Reddit blocked"

        val isYt = clean.startsWith("youtube.com") ||
            clean.startsWith("m.youtube.com") ||
            clean.startsWith("youtu.be")
        if (isYt) {
            if (blockShorts && clean.contains("/shorts")) return "Shorts blocked"
            if (blockAllYouTube && gateLocked) return "YouTube paused — clear urgent tasks"
        }
        return ""
    }

    private fun isShortsScreenOpen(root: AccessibilityNodeInfo?): Boolean {
        root ?: return false
        return try {
            for (viewId in shortsViewIds) {
                val found = root.findAccessibilityNodeInfosByViewId(viewId)
                if (!found.isNullOrEmpty()) return true
            }
            // Fallback heuristic resilient to YouTube view-ID renames:
            // Require Remix + Sound while excluding normal watch-page seek bars.
            val hasWatchTimeBar = !root.findAccessibilityNodeInfosByViewId("com.google.android.youtube:id/time_bar").isNullOrEmpty()
            if (hasWatchTimeBar) return false
            val hasRemix = !root.findAccessibilityNodeInfosByText("Remix").isNullOrEmpty()
            val hasSound = !root.findAccessibilityNodeInfosByText("Sound").isNullOrEmpty()
            hasRemix && hasSound
        } catch (_: Exception) {
            false
        }
    }

    override fun onInterrupt() = Unit
}
