package com.lockin.app.blocker

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.lockin.app.MainActivity
import com.lockin.app.data.TaskStore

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
        "com.google.android.youtube:id/reel_player_underlay"
    )

    private var lastRedirectAt = 0L
    private var cachedVersion = -1L
    private var cachedAtMs = 0L
    private var cachedSettings = com.lockin.app.model.AppSettings()
    private var cachedGateLocked = false
    private var cachedUnlockUntilMs = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        val now = System.currentTimeMillis()
        if (now - lastRedirectAt < 3000L) return

        val store = TaskStore.getInstance(applicationContext)
        val ver = store.getStateVersion()
        if (ver != cachedVersion || now - cachedAtMs > 2000L) {
            cachedSettings = store.getSettings()
            cachedUnlockUntilMs = store.getGateUnlockUntilMs()
            cachedGateLocked = store.isGateLocked()
            cachedVersion = ver
            cachedAtMs = now
        }

        if (now < cachedUnlockUntilMs) return

        val settings = cachedSettings
        val gateLocked = cachedGateLocked

        var blockMessage = ""

        when {
            pkg in redditPackages && settings.blockReddit -> {
                blockMessage = "Reddit blocked"
            }

            pkg == "com.google.android.youtube" -> {
                if (settings.blockAllYouTubeWhenLocked && gateLocked) {
                    blockMessage = "YouTube paused — clear urgent tasks"
                } else if (settings.blockShorts && isShortsScreenOpen(rootInActiveWindow)) {
                    blockMessage = "Shorts blocked"
                }
            }

            pkg in browserUrlViewIds -> {
                val url = readBrowserUrl(pkg, rootInActiveWindow) ?: return
                blockMessage = evaluateBrowserUrl(url, settings.blockReddit, settings.blockShorts, settings.blockAllYouTubeWhenLocked, gateLocked)
            }
        }

        if (blockMessage.isNotEmpty()) {
            lastRedirectAt = now
            performGlobalAction(GLOBAL_ACTION_HOME)
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("blocked_reason", blockMessage)
            }
            startActivity(intent)
        }
    }

    private fun readBrowserUrl(pkg: String, root: AccessibilityNodeInfo?): String? {
        root ?: return null
        val ids = browserUrlViewIds[pkg] ?: return null
        return try {
            for (viewId in ids) {
                val nodes = root.findAccessibilityNodeInfosByViewId(viewId)
                val node = nodes?.firstOrNull() ?: continue
                if (node.isFocused) return null // Don't kick while typing a search query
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
            val isShortsPath = clean.contains("/shorts") || clean.startsWith("youtube.com/shorts")
            if (blockShorts && isShortsPath) return "Shorts blocked"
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
            false
        } catch (_: Exception) {
            false
        }
    }

    override fun onInterrupt() = Unit
}
