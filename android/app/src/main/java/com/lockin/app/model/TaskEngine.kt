package com.lockin.app.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class Zone { DANGER, EARLY, LATER, DONE }

data class TaskItem(
    val id: String,
    val title: String,
    val deadline: String = "",
    val internalDate: String = "",
    val nextAction: String = "",
    val category: String = "Work",
    val done: Boolean = false,
    val doneAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val lastTouchedAt: Long = System.currentTimeMillis(),
    val todayMinutes: Int = 0,
    val todayDate: String = "",
    val deferCount: Int = 0,
    val lastDeferReason: String = "",
    val repeatRule: String = "", // "", "daily", "weekly"
    val deleted: Boolean = false
)

data class TaskClassification(
    val realDays: Int?,
    val earlyDays: Int?,
    val untouchedDays: Int,
    val isOverdue: Boolean,
    val isEarlyReached: Boolean,
    val isStale: Boolean,
    val zone: Zone
)

data class AppSettings(
    val checkpoint1: String = "08:30",
    val checkpoint2: String = "14:00",
    val checkpoint3: String = "21:00",
    val bufferPercent: Int = 30,
    val staleDays: Int = 3,
    val minWorkPerRedTask: Int = 25,
    val earnedBreakMinutes: Int = 30,
    val blockShorts: Boolean = true,
    val blockReddit: Boolean = true,
    val blockAllYouTubeWhenLocked: Boolean = false,
    val updateToken: String = ""
)

data class DayStat(
    val date: String,
    val label: String,
    val focusMinutes: Int,
    val completed: Int,
    val overrides: Int
)

object TaskEngine {
    private val ISO_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val SHORT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM")

    fun todayIso(today: LocalDate = LocalDate.now()): String = today.format(ISO_FMT)

    fun parseDate(iso: String): LocalDate? =
        if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(iso)) {
            runCatching { LocalDate.parse(iso, ISO_FMT) }.getOrNull()
        } else {
            null
        }

    fun formatShort(iso: String): String =
        parseDate(iso)?.format(SHORT_FMT) ?: ""

    fun daysUntil(iso: String, today: LocalDate = LocalDate.now()): Int? {
        val target = parseDate(iso) ?: return null
        return ChronoUnit.DAYS.between(today, target).toInt()
    }

    fun daysSince(epochMs: Long, today: LocalDate = LocalDate.now()): Int {
        if (epochMs <= 0L) return 0
        val then = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()
        return max(0, ChronoUnit.DAYS.between(then, today).toInt())
    }

    fun computeInternalDate(
        deadlineIso: String,
        bufferPercent: Int,
        today: LocalDate = LocalDate.now()
    ): String {
        val due = parseDate(deadlineIso) ?: return ""
        val daysOut = ChronoUnit.DAYS.between(today, due).toInt()
        if (daysOut <= 1) return todayIso(today)
        var buffer = ceil(daysOut * (bufferPercent / 100.0)).toInt()
        if (daysOut in 2..3) buffer = max(1, buffer)
        if (daysOut in 4..7) buffer = max(2, buffer)
        buffer = min(buffer, 7)
        if (buffer >= daysOut) buffer = daysOut - 1
        return due.minusDays(buffer.toLong()).format(ISO_FMT)
    }

    fun nextRepeatDate(
        deadlineIso: String,
        repeatRule: String,
        today: LocalDate = LocalDate.now()
    ): String {
        val current = parseDate(deadlineIso)
        val anchor = if (current != null && current.isAfter(today)) current else today
        return when (repeatRule.lowercase()) {
            "daily" -> anchor.plusDays(1).format(ISO_FMT)
            "weekly" -> anchor.plusDays(7).format(ISO_FMT)
            else -> ""
        }
    }

    const val MAX_OVERRIDES_PER_DAY = 2
    const val OVERRIDE_WINDOW_MINUTES = 10

    fun overrideWaitSeconds(overridesToday: Int): Int = when {
        overridesToday <= 0 -> 15
        overridesToday == 1 -> 30
        else -> 60
    }

    fun canOverrideToday(overridesToday: Int): Boolean =
        overridesToday < MAX_OVERRIDES_PER_DAY

    fun remainingDailyBreakMinutes(dailyBudget: Int, usedMinutes: Int): Int =
        max(0, dailyBudget - max(0, usedMinutes))

    fun computeStreak(activeDates: Set<String>, today: LocalDate = LocalDate.now()): Int {
        var cursor = if (todayIso(today) in activeDates) today else today.minusDays(1)
        var streak = 0
        while (todayIso(cursor) in activeDates) {
            streak += 1
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    fun isUpdateAvailable(currentVersionCode: Int, latestVersionCode: Int): Boolean =
        latestVersionCode > currentVersionCode

    fun minutesLoggedToday(task: TaskItem, today: LocalDate = LocalDate.now()): Int =
        if (task.todayDate == todayIso(today)) task.todayMinutes else 0

    fun classify(
        task: TaskItem,
        staleDays: Int,
        today: LocalDate = LocalDate.now()
    ): TaskClassification {
        val realDays = daysUntil(task.deadline, today)
        val earlyDays = daysUntil(task.internalDate, today)
        val untouched = daysSince(task.lastTouchedAt, today)
        val isOverdue = !task.done && realDays != null && realDays < 0
        val isEarlyReached = !task.done && earlyDays != null && earlyDays <= 0
        val isStale = !task.done && untouched >= staleDays
        val isDueSoon = !task.done && realDays != null && realDays <= 3

        val zone = when {
            task.done -> Zone.DONE
            isOverdue || isDueSoon || isEarlyReached || isStale -> Zone.DANGER
            realDays != null && realDays <= 7 -> Zone.EARLY
            else -> Zone.LATER
        }
        return TaskClassification(realDays, earlyDays, untouched, isOverdue, isEarlyReached, isStale, zone)
    }

    fun sortedTasks(
        tasks: List<TaskItem>,
        staleDays: Int,
        today: LocalDate = LocalDate.now()
    ): List<TaskItem> {
        val rank = mapOf(Zone.DANGER to 0, Zone.EARLY to 1, Zone.LATER to 2, Zone.DONE to 3)
        return tasks.sortedWith(
            compareBy<TaskItem>(
                { rank[classify(it, staleDays, today).zone] ?: 3 },
                { if (classify(it, staleDays, today).isOverdue) 0 else 1 },
                { classify(it, staleDays, today).realDays ?: 9999 },
                { -classify(it, staleDays, today).untouchedDays }
            )
        )
    }
}
