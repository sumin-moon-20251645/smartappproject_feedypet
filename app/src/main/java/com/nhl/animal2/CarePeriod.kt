package com.nhl.animal2

import java.time.LocalDate

enum class CarePeriodError {
    START_REQUIRED,
    START_INVALID,
    END_INVALID,
    END_BEFORE_START
}

object CarePeriod {
    fun validate(
        startDate: String,
        endDate: String,
        startRequired: Boolean
    ): CarePeriodError? {
        val start = startDate.takeIf { it.isNotBlank() }?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }
        val end = endDate.takeIf { it.isNotBlank() }?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }

        if (startDate.isNotBlank() && start == null) return CarePeriodError.START_INVALID
        if (endDate.isNotBlank() && end == null) return CarePeriodError.END_INVALID
        if (startRequired && start == null) return CarePeriodError.START_REQUIRED
        if (start != null && end != null && end.isBefore(start)) {
            return CarePeriodError.END_BEFORE_START
        }
        return null
    }
}
