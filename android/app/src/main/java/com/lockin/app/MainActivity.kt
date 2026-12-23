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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = TaskStore.getInstance(applicationContext)
        CheckpointScheduler.scheduleAll(applicationContext)
        LockInWidgetProvider.updateAll(applicationContext)
        blockedBanner = intent?.getStringExtra("blocked_reason")
        if (intent?.getBooleanExtra("open_add", false) == true) {
            openAddTrigger += 1
        }

        setContent {
            LockInTheme {
                LockInApp(
                    store = store,
                    blockedBanner = blockedBanner,
                    openAddTrigger = openAddTrigger,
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
        val msg = intent.getStringExtra("blocked_reason")
        if (!msg.isNullOrBlank()) blockedBanner = msg
        if (intent.getBooleanExtra("open_add", false)) openAddTrigger += 1
    }
}
