package com.lockin.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.lockin.app.model.AppSettings
import com.lockin.app.model.DayStat
import com.lockin.app.model.TaskEngine
import com.lockin.app.model.TaskItem
import com.lockin.app.model.Zone
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

data class ActiveFocusSession(
    val taskId: String?,
    val taskTitle: String,
    val presetMins: Int,
    val endAtMs: Long
)

class TaskStore private constructor(context: Context) : SQLiteOpenHelper(context.applicationContext, "lockin.db", null, 2) {

    private val prefs = context.applicationContext.getSharedPreferences("lockin_prefs", Context.MODE_PRIVATE)

    @Volatile
    private var stateVersion: Long = 1L

    fun getStateVersion(): Long = stateVersion

    private fun bumpStateVersion() {
        stateVersion += 1L
    }

    companion object {
        @Volatile
        private var INSTANCE: TaskStore? = null

        fun getInstance(context: Context): TaskStore =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: TaskStore(context.applicationContext).also { INSTANCE = it }
            }
    }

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
                last_defer_reason TEXT NOT NULL,
                repeat_rule TEXT NOT NULL DEFAULT '',
                deleted INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching { db.execSQL("ALTER TABLE tasks ADD COLUMN repeat_rule TEXT NOT NULL DEFAULT ''") }
            runCatching { db.execSQL("ALTER TABLE tasks ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0") }
        }
    }

    private fun readTasks(includeDeleted: Boolean): List<TaskItem> {
        val list = mutableListOf<TaskItem>()
        val sql = if (includeDeleted) "SELECT * FROM tasks" else "SELECT * FROM tasks WHERE deleted = 0"
        readableDatabase.rawQuery(sql, null).use { c ->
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
                        lastDeferReason = c.getString(c.getColumnIndexOrThrow("last_defer_reason")),
                        repeatRule = c.getString(c.getColumnIndexOrThrow("repeat_rule")),
                        deleted = c.getInt(c.getColumnIndexOrThrow("deleted")) == 1
                    )
                )
            }
        }
        return list
    }

    fun getAllTasks(): List<TaskItem> = readTasks(includeDeleted = false)

    fun getAllTasksIncludingDeleted(): List<TaskItem> = readTasks(includeDeleted = true)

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
            put("repeat_rule", task.repeatRule)
            put("deleted", if (task.deleted) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("tasks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        bumpStateVersion()
    }

    fun addTask(
        title: String,
        deadline: String,
        nextAction: String,
        category: String,
        repeatRule: String = ""
    ): TaskItem {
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
            todayDate = TaskEngine.todayIso(),
            repeatRule = repeatRule
        )
        upsertTask(item)
        return item
    }

    fun completeTask(task: TaskItem): TaskItem? {
        val now = System.currentTimeMillis()
        val today = TaskEngine.todayIso()
        upsertTask(task.copy(done = true, doneAt = now, lastTouchedAt = now))
        val doneCount = prefs.getInt("done_count_$today", 0) + 1
        prefs.edit().putInt("done_count_$today", doneCount).apply()

        if (task.repeatRule == "daily" || task.repeatRule == "weekly") {
            val nextDue = TaskEngine.nextRepeatDate(task.deadline, task.repeatRule)
            val nextEarly = if (nextDue.isNotBlank()) {
                TaskEngine.computeInternalDate(nextDue, getSettings().bufferPercent)
            } else ""
            val respawn = task.copy(
                id = UUID.randomUUID().toString(),
                deadline = nextDue,
                internalDate = nextEarly,
                done = false,
                doneAt = 0L,
                createdAt = now,
                lastTouchedAt = now,
                todayMinutes = 0,
                todayDate = today,
                deferCount = 0,
                lastDeferReason = ""
            )
            upsertTask(respawn)
            return respawn
        }
        return null
    }

    fun reopenTask(task: TaskItem) {
        upsertTask(task.copy(done = false, doneAt = 0L, lastTouchedAt = System.currentTimeMillis()))
    }

    fun deleteTask(id: String) {
        val existing = getAllTasksIncludingDeleted().find { it.id == id } ?: return
        upsertTask(existing.copy(deleted = true, lastTouchedAt = System.currentTimeMillis()))
    }

    fun clearCompleted() {
        val now = System.currentTimeMillis()
        getAllTasks().filter { it.done }.forEach {
            upsertTask(it.copy(deleted = true, lastTouchedAt = now))
        }
    }

    fun addMinutes(taskId: String?, minutes: Int) {
        val safeMins = minutes.coerceAtLeast(1)
        val today = TaskEngine.todayIso()
        val totalToday = prefs.getInt("focus_mins_$today", 0) + safeMins
        prefs.edit().putInt("focus_mins_$today", totalToday).apply()
        if (taskId == null) return
        val existing = getAllTasks().find { it.id == taskId } ?: return
        val newMins = if (existing.todayDate == today) existing.todayMinutes + safeMins else safeMins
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

    fun getOverridesToday(): Int =
        prefs.getInt("override_count_${TaskEngine.todayIso()}", 0)

    fun getWeekStats(): List<DayStat> {
        val today = LocalDate.now()
        return (6 downTo 0).map { offset ->
            val day = today.minusDays(offset.toLong())
            val iso = TaskEngine.todayIso(day)
            val label = day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())
            DayStat(
                date = iso,
                label = label,
                focusMinutes = prefs.getInt("focus_mins_$iso", 0),
                completed = prefs.getInt("done_count_$iso", 0),
                overrides = prefs.getInt("override_count_$iso", 0)
            )
        }
    }

    fun getStreak(): Int {
        val today = LocalDate.now()
        val active = mutableSetOf<String>()
        for (offset in 0..90) {
            val iso = TaskEngine.todayIso(today.minusDays(offset.toLong()))
            val mins = prefs.getInt("focus_mins_$iso", 0)
            val done = prefs.getInt("done_count_$iso", 0)
            if (mins > 0 || done > 0) active.add(iso)
        }
        return TaskEngine.computeStreak(active, today)
    }

    // Active focus session (persists across backgrounding & screen-off)
    fun saveActiveFocus(taskId: String?, taskTitle: String, presetMins: Int, endAtMs: Long) {
        prefs.edit()
            .putString("focus_task_id", taskId ?: "")
            .putString("focus_task_title", taskTitle)
            .putInt("focus_preset_mins", presetMins)
            .putLong("focus_end_at", endAtMs)
            .apply()
    }

    fun getActiveFocus(): ActiveFocusSession? {
        val endAt = prefs.getLong("focus_end_at", 0L)
        if (endAt <= 0L) return null
        val id = prefs.getString("focus_task_id", "")?.takeIf { it.isNotBlank() }
        val title = prefs.getString("focus_task_title", "") ?: "Focus"
        val preset = prefs.getInt("focus_preset_mins", 25)
        return ActiveFocusSession(id, title, preset, endAt)
    }

    fun clearActiveFocus() {
        prefs.edit().putLong("focus_end_at", 0L).apply()
    }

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
        blockAllYouTubeWhenLocked = prefs.getBoolean("block_all_yt", false),
        syncUrl = prefs.getString("sync_url", "") ?: "",
        updateToken = prefs.getString("update_token", "") ?: ""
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
            .putString("sync_url", s.syncUrl.trim().trimEnd('/'))
            .putString("update_token", s.updateToken.trim())
            .apply()
        bumpStateVersion()
    }

    fun getCheckedSlotsToday(): Set<String> =
        prefs.getStringSet("checked_${TaskEngine.todayIso()}", emptySet())?.toSet() ?: emptySet()

    fun markSlotChecked(slot: String) {
        val next = getCheckedSlotsToday() + slot
        prefs.edit().putStringSet("checked_${TaskEngine.todayIso()}", next).apply()
    }

    fun getGateUnlockUntilMs(): Long = prefs.getLong("gate_unlock_until", 0L)

    fun setGateUnlock(minutes: Int, reason: String, isOverride: Boolean = false) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        val editor = prefs.edit()
            .putLong("gate_unlock_until", until)
            .putString("gate_unlock_reason", reason)
        if (isOverride) {
            val today = TaskEngine.todayIso()
            editor.putInt("override_count_$today", prefs.getInt("override_count_$today", 0) + 1)
        }
        editor.apply()
        bumpStateVersion()
    }

    fun isGateLocked(): Boolean {
        if (System.currentTimeMillis() < getGateUnlockUntilMs()) return false
        val settings = getSettings()
        val pending = getAllTasks().filter { !it.done }
        return pending.any { task ->
            val info = TaskEngine.classify(task, settings.staleDays)
            info.zone == Zone.DANGER && TaskEngine.minutesLoggedToday(task) < settings.minWorkPerRedTask
        }
    }

    fun isTourDone(): Boolean = prefs.getBoolean("tour_done_v2", false)

    fun setTourDone(done: Boolean) {
        prefs.edit().putBoolean("tour_done_v2", done).apply()
    }
}
