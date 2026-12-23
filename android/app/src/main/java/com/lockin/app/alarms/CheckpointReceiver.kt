package com.lockin.app.alarms

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.lockin.app.MainActivity
import com.lockin.app.data.TaskStore
import com.lockin.app.model.TaskEngine
import com.lockin.app.model.Zone
import com.lockin.app.widget.LockInWidgetProvider

class CheckpointReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val slot = intent?.getStringExtra("slot") ?: "Check"
        val store = TaskStore.getInstance(context)
        val settings = store.getSettings()
        val pending = store.getAllTasks().filter { !it.done }
        val danger = pending.count { TaskEngine.classify(it, settings.staleDays).zone == Zone.DANGER }
        val overdue = pending.count { TaskEngine.classify(it, settings.staleDays).isOverdue }

        val channelId = "lockin_checkpoints"
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                channelId,
                "Daily Reality Checks",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "High-priority alerts for overdue and pending tasks."
                enableVibration(true)
            }
            nm.createNotificationChannel(ch)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pi = PendingIntent.getActivity(
            context,
            slot.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = if (pending.isEmpty()) {
            "No pending tasks. Add new ones immediately."
        } else {
            "$overdue overdue · $danger danger · ${pending.size} pending. Check now."
        }

        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("LockIn $slot Check")
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        nm.notify(slot.hashCode(), notif)

        // Refresh Home Screen widget + re-arm next day's alarm
        LockInWidgetProvider.updateAll(context)
        CheckpointScheduler.scheduleAll(context)
    }
}
