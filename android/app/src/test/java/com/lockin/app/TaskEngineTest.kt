package com.lockin.app

import com.lockin.app.model.TaskEngine
import com.lockin.app.model.TaskItem
import com.lockin.app.model.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class TaskEngineTest {

    private val today = LocalDate.of(2026, 12, 23)

    private fun epochFor(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun computeInternalDate_appliesBufferAndCapsAtSevenDays() {
        assertEquals("2026-12-23", TaskEngine.computeInternalDate("2026-12-23", 30, today))
        assertEquals("2026-12-23", TaskEngine.computeInternalDate("2026-12-24", 30, today))
        assertEquals("2026-12-24", TaskEngine.computeInternalDate("2026-12-25", 30, today))
        assertEquals("2026-12-26", TaskEngine.computeInternalDate("2026-12-28", 30, today))
        assertEquals("2027-01-15", TaskEngine.computeInternalDate("2027-01-22", 30, today))
        assertEquals("", TaskEngine.computeInternalDate("not-a-date", 30, today))
    }

    @Test
    fun classify_identifiesOverdueEarlyLaterStaleAndDone() {
        val freshTouch = epochFor(today)
        val staleTouch = epochFor(today.minusDays(4))

        val overdue = TaskItem("1", "Late", deadline = "2026-12-21", lastTouchedAt = freshTouch)
        assertTrue(TaskEngine.classify(overdue, 3, today).isOverdue)
        assertEquals(Zone.DANGER, TaskEngine.classify(overdue, 3, today).zone)

        val soon = TaskItem("2", "Soon", deadline = "2026-12-29", internalDate = "2026-12-27", lastTouchedAt = freshTouch)
        assertEquals(Zone.EARLY, TaskEngine.classify(soon, 3, today).zone)

        val later = TaskItem("3", "Later", deadline = "2027-01-10", internalDate = "2027-01-04", lastTouchedAt = freshTouch)
        assertEquals(Zone.LATER, TaskEngine.classify(later, 3, today).zone)

        val stale = TaskItem("4", "Idle", deadline = "2027-01-10", internalDate = "2027-01-04", lastTouchedAt = staleTouch)
        assertTrue(TaskEngine.classify(stale, 3, today).isStale)
        assertEquals(Zone.DANGER, TaskEngine.classify(stale, 3, today).zone)

        val finished = overdue.copy(done = true)
        assertFalse(TaskEngine.classify(finished, 3, today).isOverdue)
        assertEquals(Zone.DONE, TaskEngine.classify(finished, 3, today).zone)
    }

    @Test
    fun sortedTasks_ordersDangerThenEarlyThenLaterThenDone() {
        val fresh = epochFor(today)
        val list = listOf(
            TaskItem("d", "Done", deadline = "2026-12-20", done = true, lastTouchedAt = fresh),
            TaskItem("l", "Later", deadline = "2027-01-10", internalDate = "2027-01-04", lastTouchedAt = fresh),
            TaskItem("e", "Early", deadline = "2026-12-29", internalDate = "2026-12-27", lastTouchedAt = fresh),
            TaskItem("u", "Urgent", deadline = "2026-12-24", internalDate = "2026-12-23", lastTouchedAt = fresh),
            TaskItem("o", "Overdue", deadline = "2026-12-20", lastTouchedAt = fresh)
        )
        assertEquals(listOf("o", "u", "e", "l", "d"), TaskEngine.sortedTasks(list, 3, today).map { it.id })
    }

    @Test
    fun nextRepeatDate_movesDailyAndWeeklyForward() {
        assertEquals("2026-12-24", TaskEngine.nextRepeatDate("2026-12-23", "daily", today))
        assertEquals("2026-12-24", TaskEngine.nextRepeatDate("2026-12-10", "daily", today))
        assertEquals("2026-12-30", TaskEngine.nextRepeatDate("2026-12-23", "weekly", today))
        assertEquals("2027-01-02", TaskEngine.nextRepeatDate("2026-12-26", "weekly", today))
        assertEquals("", TaskEngine.nextRepeatDate("2026-12-23", "", today))
    }

    @Test
    fun overrideWaitSeconds_escalatesWithCap() {
        assertEquals(15, TaskEngine.overrideWaitSeconds(0))
        assertEquals(30, TaskEngine.overrideWaitSeconds(1))
        assertEquals(60, TaskEngine.overrideWaitSeconds(2))
        assertEquals(60, TaskEngine.overrideWaitSeconds(5))
    }

    @Test
    fun computeStreak_countsConsecutiveDaysIncludingYesterdayFallback() {
        val activeToday = setOf("2026-12-23", "2026-12-22", "2026-12-21")
        assertEquals(3, TaskEngine.computeStreak(activeToday, today))

        val activeUntilYesterday = setOf("2026-12-22", "2026-12-21")
        assertEquals(2, TaskEngine.computeStreak(activeUntilYesterday, today))

        val broken = setOf("2026-12-20", "2026-12-19")
        assertEquals(0, TaskEngine.computeStreak(broken, today))
    }

    @Test
    fun isUpdateAvailable_comparesVersionCodes() {
        assertTrue(TaskEngine.isUpdateAvailable(3, 12))
        assertFalse(TaskEngine.isUpdateAvailable(12, 12))
        assertFalse(TaskEngine.isUpdateAvailable(15, 12))
    }

    @Test
    fun dailyBreakAndOverrideCaps_preventInfiniteResets() {
        assertEquals(30, TaskEngine.remainingDailyBreakMinutes(30, 0))
        assertEquals(12, TaskEngine.remainingDailyBreakMinutes(30, 18))
        assertEquals(0, TaskEngine.remainingDailyBreakMinutes(30, 30))
        assertEquals(0, TaskEngine.remainingDailyBreakMinutes(30, 45))

        assertTrue(TaskEngine.canOverrideToday(0))
        assertTrue(TaskEngine.canOverrideToday(1))
        assertFalse(TaskEngine.canOverrideToday(2))
        assertFalse(TaskEngine.canOverrideToday(5))
    }

    @Test
    fun parseNaturalInput_extractsCommonDatePhrases() {
        val p1 = TaskEngine.parseNaturalInput("Lab report today", today)
        assertEquals("Lab report", p1.title)
        assertEquals("2026-12-23", p1.deadlineIso)

        val p2 = TaskEngine.parseNaturalInput("Call bank tmrw", today)
        assertEquals("Call bank", p2.title)
        assertEquals("2026-12-24", p2.deadlineIso)

        val p3 = TaskEngine.parseNaturalInput("Demo +3d", today)
        assertEquals("Demo", p3.title)
        assertEquals("2026-12-26", p3.deadlineIso)

        val p4 = TaskEngine.parseNaturalInput("Clean room +2w", today)
        assertEquals("Clean room", p4.title)
        assertEquals("2027-01-06", p4.deadlineIso)

        // 2026-12-23 is Wednesday -> "fri" = 2026-12-25
        val p5 = TaskEngine.parseNaturalInput("Submit slides fri", today)
        assertEquals("Submit slides", p5.title)
        assertEquals("2026-12-25", p5.deadlineIso)

        val p6 = TaskEngine.parseNaturalInput("Pay rent 28 dec", today)
        assertEquals("Pay rent", p6.title)
        assertEquals("2026-12-28", p6.deadlineIso)

        val p7 = TaskEngine.parseNaturalInput("Renew card jan 5", today)
        assertEquals("Renew card", p7.title)
        assertEquals("2027-01-05", p7.deadlineIso)

        val bare = TaskEngine.parseNaturalInput("today", today)
        assertEquals("today", bare.title)
        assertEquals("", bare.deadlineIso)
    }

    @Test
    fun sortedTasks_placesPinnedPendingTaskFirst() {
        val fresh = epochFor(today)
        val list = listOf(
            TaskItem("o", "Overdue", deadline = "2026-12-20", lastTouchedAt = fresh),
            TaskItem("p", "Pinned", deadline = "2027-01-10", internalDate = "2027-01-04", lastTouchedAt = fresh, pinned = true)
        )
        assertEquals(listOf("p", "o"), TaskEngine.sortedTasks(list, 3, today).map { it.id })
    }
}
