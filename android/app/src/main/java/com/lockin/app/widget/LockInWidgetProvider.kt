package com.lockin.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.lockin.app.MainActivity
import com.lockin.app.R
import com.lockin.app.data.TaskStore
import com.lockin.app.model.TaskEngine
import com.lockin.app.model.Zone

class LockInWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateWidget(context, manager, id)
        }
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, LockInWidgetProvider::class.java))
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val store = TaskStore.getInstance(context)
            val settings = store.getSettings()
            val pending = TaskEngine.sortedTasks(store.getAllTasks().filter { !it.done }, settings.staleDays)
            val danger = pending.count { TaskEngine.classify(it, settings.staleDays).zone == Zone.DANGER }
            val overdue = pending.count { TaskEngine.classify(it, settings.staleDays).isOverdue }
            val locked = store.isGateLocked()

            val views = RemoteViews(context.packageName, R.layout.widget_lockin)
            views.setTextViewText(R.id.widget_danger, danger.toString())
            views.setTextViewText(R.id.widget_overdue, overdue.toString())
            views.setTextViewText(R.id.widget_pending, pending.size.toString())
            views.setTextViewText(R.id.widget_gate, if (locked) "Locked" else "Ready")
            views.setTextColor(R.id.widget_gate, Color.parseColor(if (locked) "#FF4D52" else "#25C665"))
            views.setTextViewText(
                R.id.widget_next,
                pending.firstOrNull()?.title ?: "All clear"
            )

            val launchIntent = Intent(context, MainActivity::class.java)
            val pi = PendingIntent.getActivity(
                context,
                widgetId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)

            val addIntent = Intent(context, MainActivity::class.java).apply {
                putExtra("open_add", true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val addPi = PendingIntent.getActivity(
                context,
                widgetId + 10000,
                addIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_add, addPi)

            manager.updateAppWidget(widgetId, views)
        }
    }
}
