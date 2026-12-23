package com.lockin.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.lockin.app.model.AppSettings
import com.lockin.app.model.TaskEngine
import com.lockin.app.model.TaskItem
import com.lockin.app.model.Zone
import java.util.UUID

class TaskStore(context: Context) : SQLiteOpenHelper(context, "lockin.db", null, 1) {

    private val prefs = context.getSharedPreferences("lockin_prefs", Context.MODE_PRIVATE)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE tasks (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                deadline TEXT NOT NULL,
                internal_date TEXT NOT NULL,
                next_action TEXT NOT NULL,
                category TEXT NOT NULL,
                done INTEGER NOT NULL,
                done_at INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                last_touched_at INTEGER NOT NULL,
                today_minutes INTEGER NOT NULL,
                today_date TEXT NOT NULL,
                defer_count INTEGER NOT NULL,
                last_defer_reason TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun getAllTasks(): List<TaskItem> {
        val list = mutableListOf<TaskItem>()
        readableDatabase.rawQuery("SELECT * FROM tasks", null).use { c ->
            while (c.moveToNext()) {
                list.add(
                    TaskItem(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        title = c.getString(c.getColumnIndexOrThrow("title")),
                        deadline = c.getString(c.getColumnIndexOrThrow("deadline")),
                        internalDate = c.getString(c.getColumnIndexOrThrow("internal_date")),
                        nextAction = c.getString(c.getColumnIndexOrThrow("next_action")),
                        category = c.getString(c.getColumnIndexOrThrow("category")),
                        done = c.getInt(c.getColumnIndexOrThrow("done")) == 1,
                        doneAt = c.getLong(c.getColumnIndexOrThrow("done_at")),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
                        lastTouchedAt = c.getLong(c.getColumnIndexOrThrow("last_touched_at")),
                        todayMinutes = c.getInt(c.getColumnIndexOrThrow("today_minutes")),
                        todayDate = c.getString(c.getColumnIndexOrThrow("today_date")),
                        deferCount = c.getInt(c.getColumnIndexOrThrow("defer_count")),
                        lastDeferReason = c.getString(c.getColumnIndexOrThrow("last_defer_reason"))
                    )
                )
            }
        }
        return list
    }

    fun upsertTask(task: TaskItem) {
        val cv = ContentValues().apply {
            put("id", task.id)
            put("title", task.title)
            put("deadline", task.deadline)
            put("internal_date", task.internalDate)
            put("next_action", task.nextAction)
            put("category", task.category)
            put("done", if (task.done) 1 else 0)
            put("done_at", task.doneAt)
            put("created_at", task.createdAt)
            put("last_touched_at", task.lastTouchedAt)
            put("today_minutes", task.todayMinutes)
            put("today_date", task.todayDate)
            put("defer_count", task.deferCount)
            put("last_defer_reason", task.lastDeferReason)
        }
        writableDatabase.insertWithOnConflict("tasks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun addTask(title: String, deadline: String, nextAction: String, category: String): TaskItem {
        val settings = getSettings()
        val now = System.currentTimeMillis()
        val item = TaskItem(
            id = UUID.randomUUID().toString(),
            title = title.trim().take(180),
            deadline = deadline.trim(),
            internalDate = if (deadline.isNotBlank()) TaskEngine.computeInternalDate(deadline, settings.bufferPercent) else "",
            nextAction = nextAction.trim().take(180),
            category = category.ifBlank { "Work" },
            done = false,
            doneAt = 0L,
            createdAt = now,
            lastTouchedAt = now,
            todayMinutes = 0,
            todayDate = TaskEngine.todayIso()
        )
        upsertTask(item)
        return item
    }

    fun deleteTask(id: String) {
        writableDatabase.delete("tasks", "id = ?", arrayOf(id))
    }

    fun clearCompleted() {
        writableDatabase.delete("tasks", "done = 1", null)
    }

    fun addMinutes(taskId: String?, minutes: Int) {
        val today = TaskEngine.todayIso()
        val totalToday = prefs.getInt("focus_mins_$today", 0) + minutes
        prefs.edit().putInt("focus_mins_$today", totalToday).apply()
        if (taskId == null) return
        val existing = getAllTasks().find { it.id == taskId } ?: return
        val newMins = if (existing.todayDate == today) existing.todayMinutes + minutes else minutes
        upsertTask(
            existing.copy(
                todayMinutes = newMins,
                todayDate = today,
                lastTouchedAt = System.currentTimeMillis()
            )
        )
    }

    fun getFocusedMinutesToday(): Int =
        prefs.getInt("focus_mins_${TaskEngine.todayIso()}", 0)

    fun getSettings(): AppSettings = AppSettings(
        checkpoint1 = prefs.getString("cp1", "08:30") ?: "08:30",
        checkpoint2 = prefs.getString("cp2", "14:00") ?: "14:00",
        checkpoint3 = prefs.getString("cp3", "21:00") ?: "21:00",
        bufferPercent = prefs.getInt("buffer_pct", 30),
        staleDays = prefs.getInt("stale_days", 3),
        minWorkPerRedTask = prefs.getInt("min_red_work", 25),
        earnedBreakMinutes = prefs.getInt("earned_break", 30),
        blockShorts = prefs.getBoolean("block_shorts", true),
        blockReddit = prefs.getBoolean("block_reddit", true),
        blockAllYouTubeWhenLocked = prefs.getBoolean("block_all_yt", false)
    )

    fun saveSettings(s: AppSettings) {
        prefs.edit()
            .putString("cp1", s.checkpoint1)
            .putString("cp2", s.checkpoint2)
            .putString("cp3", s.checkpoint3)
            .putInt("buffer_pct", s.bufferPercent.coerceIn(10, 60))
            .putInt("stale_days", s.staleDays.coerceIn(1, 14))
            .putInt("min_red_work", s.minWorkPerRedTask.coerceIn(5, 90))
            .putInt("earned_break", s.earnedBreakMinutes.coerceIn(10, 90))
            .putBoolean("block_shorts", s.blockShorts)
            .putBoolean("block_reddit", s.blockReddit)
            .putBoolean("block_all_yt", s.blockAllYouTubeWhenLocked)
            .apply()
    }

    fun getCheckedSlotsToday(): Set<String> =
        prefs.getStringSet("checked_${TaskEngine.todayIso()}", emptySet())?.toSet() ?: emptySet()

    fun markSlotChecked(slot: String) {
        val next = getCheckedSlotsToday() + slot
        prefs.edit().putStringSet("checked_${TaskEngine.todayIso()}", next).apply()
    }

    fun getGateUnlockUntilMs(): Long = prefs.getLong("gate_unlock_until", 0L)

    fun setGateUnlock(minutes: Int, reason: String) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        prefs.edit()
            .putLong("gate_unlock_until", until)
            .putString("gate_unlock_reason", reason)
            .apply()
    }

    fun getGateUnlockReason(): String = prefs.getString("gate_unlock_reason", "") ?: ""

    fun isGateLocked(): Boolean {
        if (System.currentTimeMillis() < getGateUnlockUntilMs()) return false
        val settings = getSettings()
        val pending = getAllTasks().filter { !it.done }
        return pending.any { task ->
            val info = TaskEngine.classify(task, settings.staleDays)
            info.zone == Zone.DANGER && TaskEngine.minutesLoggedToday(task) < settings.minWorkPerRedTask
        }
    }

    fun isTourDone(): Boolean = prefs.getBoolean("tour_done_v1", false)

    fun setTourDone(done: Boolean) {
        prefs.edit().putBoolean("tour_done_v1", done).apply()
    }
}
