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
    val lastDeferReason: String = ""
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
    val blockAllYouTubeWhenLocked: Boolean = false
)

object TaskEngine {
    private val ISO_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val SHORT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM")

    fun todayIso(): String = LocalDate.now().format(ISO_FMT)

    fun parseDate(iso: String): LocalDate? =
        if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(iso)) {
            runCatching { LocalDate.parse(iso, ISO_FMT) }.getOrNull()
        } else {
            null
        }

    fun formatShort(iso: String): String =
        parseDate(iso)?.format(SHORT_FMT) ?: ""

    fun daysUntil(iso: String): Int? {
        val target = parseDate(iso) ?: return null
        return ChronoUnit.DAYS.between(LocalDate.now(), target).toInt()
    }

    fun daysSince(epochMs: Long): Int {
        if (epochMs <= 0L) return 0
        val then = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()
        return max(0, ChronoUnit.DAYS.between(then, LocalDate.now()).toInt())
    }

    fun computeInternalDate(deadlineIso: String, bufferPercent: Int): String {
        val due = parseDate(deadlineIso) ?: return ""
        val daysOut = ChronoUnit.DAYS.between(LocalDate.now(), due).toInt()
        if (daysOut <= 1) return todayIso()
        var buffer = ceil(daysOut * (bufferPercent / 100.0)).toInt()
        if (daysOut in 2..3) buffer = max(1, buffer)
        if (daysOut in 4..7) buffer = max(2, buffer)
        buffer = min(buffer, 7)
        if (buffer >= daysOut) buffer = daysOut - 1
        return due.minusDays(buffer.toLong()).format(ISO_FMT)
    }

    fun minutesLoggedToday(task: TaskItem): Int =
        if (task.todayDate == todayIso()) task.todayMinutes else 0

    fun classify(task: TaskItem, staleDays: Int): TaskClassification {
        val realDays = daysUntil(task.deadline)
        val earlyDays = daysUntil(task.internalDate)
        val untouched = daysSince(task.lastTouchedAt)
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

    fun sortedTasks(tasks: List<TaskItem>, staleDays: Int): List<TaskItem> {
        val rank = mapOf(Zone.DANGER to 0, Zone.EARLY to 1, Zone.LATER to 2, Zone.DONE to 3)
        return tasks.sortedWith(
            compareBy<TaskItem>(
                { rank[classify(it, staleDays).zone] ?: 3 },
                { if (classify(it, staleDays).isOverdue) 0 else 1 },
                { classify(it, staleDays).realDays ?: 9999 },
                { -classify(it, staleDays).untouchedDays }
            )
        )
    }
}
