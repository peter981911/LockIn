package com.lockin.app.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lockin.app.widget.LockInWidgetProvider

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            CheckpointScheduler.scheduleAll(context)
            LockInWidgetProvider.updateAll(context)
        }
    }
}
