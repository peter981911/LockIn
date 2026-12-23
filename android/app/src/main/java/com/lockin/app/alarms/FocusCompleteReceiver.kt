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
import com.lockin.app.widget.LockInWidgetProvider

class FocusCompleteReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val store = TaskStore.getInstance(context)
        val active = store.getActiveFocus() ?: return
        val minutes = active.presetMins.coerceAtLeast(1)
        val title = active.taskTitle.ifBlank { "Focus session" }

        store.addMinutes(active.taskId, minutes)
        store.clearActiveFocus()
        LockInWidgetProvider.updateAll(context)

        val channelId = "lockin_focus_done"
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                channelId,
                "Focus Complete",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Rings when a focus session finishes."
                enableVibration(true)
            }
            nm.createNotificationChannel(ch)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pi = PendingIntent.getActivity(
            context,
            778,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Focus complete · +${minutes}m")
            .setContentText(title)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        nm.notify(778, notif)
    }
}
