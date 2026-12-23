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

    private val shortsViewIds = listOf(
        "com.google.android.youtube:id/reel_player_page_container",
        "com.google.android.youtube:id/reel_watch_fragment_root",
        "com.google.android.youtube:id/reel_recycler",
        "com.google.android.youtube:id/reel_player_underlay"
    )

    private var lastRedirectAt = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        val now = System.currentTimeMillis()
        if (now - lastRedirectAt < 3000L) return

        val store = TaskStore(applicationContext)
        val settings = store.getSettings()
        val gateLocked = store.isGateLocked()

        // If earned break window is open, allow through until timer expires
        if (now < store.getGateUnlockUntilMs()) return

        var shouldBlock = false
        var blockMessage = ""

        if (pkg in redditPackages && settings.blockReddit) {
            shouldBlock = true
            blockMessage = "Reddit blocked — check your pending tasks."
        } else if (pkg == "com.google.android.youtube") {
            if (settings.blockAllYouTubeWhenLocked && gateLocked) {
                shouldBlock = true
                blockMessage = "YouTube locked until Red tasks hit ${settings.minWorkPerRedTask}m."
            } else if (settings.blockShorts && isShortsScreenOpen(rootInActiveWindow)) {
                shouldBlock = true
                blockMessage = "Shorts blocked — focus on your tasks."
            }
        }

        if (shouldBlock) {
            lastRedirectAt = now
            performGlobalAction(GLOBAL_ACTION_HOME)
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("blocked_reason", blockMessage)
            }
            startActivity(intent)
        }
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
