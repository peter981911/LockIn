package com.lockin.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lockin.app.alarms.CheckpointScheduler
import com.lockin.app.data.TaskStore
import com.lockin.app.ui.LockInApp
import com.lockin.app.ui.LockInTheme
import com.lockin.app.widget.LockInWidgetProvider

class MainActivity : ComponentActivity() {

    private var blockedBanner by mutableStateOf<String?>(null)
    private var openAddTrigger by mutableIntStateOf(0)
    private var sharedText by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = TaskStore.getInstance(applicationContext)
        CheckpointScheduler.scheduleAll(applicationContext)
        LockInWidgetProvider.updateAll(applicationContext)
        handleIncomingIntent(intent)

        setContent {
            LockInTheme {
                LockInApp(
                    store = store,
                    blockedBanner = blockedBanner,
                    openAddTrigger = openAddTrigger,
                    sharedText = sharedText,
                    onConsumeSharedText = { sharedText = "" },
                    onClearBlockedBanner = { blockedBanner = null },
                    onKeepScreenOn = { keepOn ->
                        runOnUiThread {
                            if (keepOn) {
                                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            } else {
                                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            }
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        intent ?: return
        val msg = intent.getStringExtra("blocked_reason")
        if (!msg.isNullOrBlank()) blockedBanner = msg

        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val raw = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            if (raw.isNotBlank()) {
                sharedText = raw.take(180)
                openAddTrigger += 1
            }
        } else if (intent.getBooleanExtra("open_add", false)) {
            openAddTrigger += 1
        }
    }
}
