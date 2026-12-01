package com.nhl.animal2

import java.time.LocalDate

data class CareTask(
    val id: String = "",
    val icon: String = "🐾",
    val title: String = "",
    val scheduledTime: String = "09:00",
    val description: String = "",
    val assignedToUid: String = "",
    val assignedToName: String = "",
    val recurrence: String = "daily",
    val dayOfWeek: Int = 1,
    val dayOfMonth: Int = 1,
    val startDate: String = "",
    val endDate: String = "",
    val enabled: Boolean = true,
    val petId: String = "",
    val scheduledTimes: List<String> = emptyList()
) {
    fun times(): List<String> =
        (scheduledTimes.ifEmpty { listOf(scheduledTime) })
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

    fun occurrenceId(time: String): String =
        if (time == scheduledTime) id else "${id}__${time.replace(":", "")}"

    fun completionFor(
        time: String,
        completions: Map<String, RealtimeCareItem>
    ): RealtimeCareItem? {
        val occurrence = completions[occurrenceId(time)]
        if (occurrence != null) return occurrence
        return completions[id]?.takeIf { it.scheduledTime == time }
    }

    fun completedCount(completions: Map<String, RealtimeCareItem>): Int =
        times().count { completionFor(it, completions)?.completed == true }

    fun nextIncompleteTime(completions: Map<String, RealtimeCareItem>): String? =
        times().firstOrNull { completionFor(it, completions)?.completed != true }

    fun lastCompletedTime(completions: Map<String, RealtimeCareItem>): String? =
        times()
            .mapNotNull { time ->
                completionFor(time, completions)
                    ?.takeIf { it.completed }
                    ?.let { time to it.completedAt }
            }
            .maxByOrNull { it.second }
            ?.first

    fun nextTimeToToggle(completions: Map<String, RealtimeCareItem>): String? {
        val times = times()
        return nextIncompleteTime(completions) ?: times.lastOrNull()
    }

    fun isScheduledOn(date: LocalDate): Boolean {
        if (!enabled) return false
        val start = startDate.takeIf { it.isNotBlank() }?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }
        val end = endDate.takeIf { it.isNotBlank() }?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }
        if (startDate.isNotBlank() && start == null) return false
        if (endDate.isNotBlank() && end == null) return false
        if (start != null && date.isBefore(start)) return false
        if (end != null && date.isAfter(end)) return false

        return when (recurrence) {
            "once" -> start == date
            "weekly" -> date.dayOfWeek.value == dayOfWeek
            "monthly" -> date.dayOfMonth == minOf(dayOfMonth, date.lengthOfMonth())
            else -> true
        }
    }

    companion object {
        val defaults = listOf(
            CareTask(
                "meal",
                "🍚",
                "식사",
                "08:00",
                "80g",
                scheduledTimes = listOf("08:00", "12:00", "18:00")
            ),
            CareTask("med", "💊", "아침 영양제", "09:00", "1알"),
            CareTask("walk", "🐶", "저녁 산책", "18:30", "30분"),
            CareTask("snack", "🦴", "저녁 간식", "20:00", "덴탈껌")
        )
    }
}
