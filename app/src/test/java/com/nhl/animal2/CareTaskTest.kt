package com.nhl.animal2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CareTaskTest {
    @Test
    fun dailyTaskHonorsItsDateRange() {
        val task = CareTask(recurrence = "daily", startDate = "2026-11-02", endDate = "2026-11-05")

        assertFalse(task.isScheduledOn(LocalDate.parse("2026-11-01")))
        assertTrue(task.isScheduledOn(LocalDate.parse("2026-11-03")))
        assertFalse(task.isScheduledOn(LocalDate.parse("2026-11-06")))
    }

    @Test
    fun weeklyTaskRunsOnlyOnSelectedWeekday() {
        val task = CareTask(recurrence = "weekly", dayOfWeek = 3)

        assertTrue(task.isScheduledOn(LocalDate.parse("2026-11-25")))
        assertFalse(task.isScheduledOn(LocalDate.parse("2026-11-26")))
    }

    @Test
    fun monthlyDayThirtyOneRunsOnLastDayOfShorterMonth() {
        val task = CareTask(recurrence = "monthly", dayOfMonth = 31)

        assertTrue(task.isScheduledOn(LocalDate.parse("2026-02-28")))
        assertFalse(task.isScheduledOn(LocalDate.parse("2026-02-27")))
    }

    @Test
    fun oneTimeTaskRunsOnlyOnItsStartDate() {
        val task = CareTask(recurrence = "once", startDate = "2026-11-30")

        assertTrue(task.isScheduledOn(LocalDate.parse("2026-11-30")))
        assertFalse(task.isScheduledOn(LocalDate.parse("2026-12-01")))
    }

    @Test
    fun defaultMealHasThreeDailyTimes() {
        val meal = CareTask.defaults.first()

        assertEquals("meal", meal.id)
        assertEquals("🍚", meal.icon)
        assertEquals("식사", meal.title)
        assertEquals("08:00", meal.scheduledTime)
        assertEquals(listOf("08:00", "12:00", "18:00"), meal.times())
    }

    @Test
    fun recurringTimesTrackIndependentCompletions() {
        val meal = CareTask(
            id = "meal",
            scheduledTime = "08:00",
            scheduledTimes = listOf("08:00", "12:00", "18:00")
        )
        val breakfast = RealtimeCareItem(
            id = "meal",
            scheduledTime = "08:00",
            completed = true
        )
        val completions = mapOf(breakfast.id to breakfast)

        assertEquals(1, meal.completedCount(completions))
        assertEquals("12:00", meal.nextIncompleteTime(completions))
        assertEquals("12:00", meal.nextTimeToToggle(completions))
        assertEquals("meal__1200", meal.occurrenceId("12:00"))
    }

    @Test
    fun completedScheduleCanBeToggledBackFromLastTime() {
        val task = CareTask(
            id = "medicine",
            scheduledTime = "08:00",
            scheduledTimes = listOf("08:00", "20:00")
        )
        val completions = mapOf(
            "medicine" to RealtimeCareItem(id = "medicine", scheduledTime = "08:00", completed = true),
            "medicine__2000" to RealtimeCareItem(
                id = "medicine__2000",
                scheduledTime = "20:00",
                completed = true
            )
        )

        assertEquals("20:00", task.nextTimeToToggle(completions))
    }

    @Test
    fun lastCompletedTimeUsesMostRecentCompletionTime() {
        val task = CareTask(
            id = "meal",
            scheduledTime = "08:00",
            scheduledTimes = listOf("08:00", "12:00", "18:00")
        )
        val completions = mapOf(
            "meal" to RealtimeCareItem(
                id = "meal",
                scheduledTime = "08:00",
                completed = true,
                completedAt = "09:15"
            ),
            "meal__1200" to RealtimeCareItem(
                id = "meal__1200",
                scheduledTime = "12:00",
                completed = true,
                completedAt = "12:05"
            )
        )

        assertEquals("12:00", task.lastCompletedTime(completions))
    }
}
