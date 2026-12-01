package com.nhl.animal2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarePeriodTest {
    @Test
    fun allowsFutureStartDateWithoutAnEndDate() {
        assertNull(CarePeriod.validate("2026-12-10", "", startRequired = false))
    }

    @Test
    fun rejectsEndDateBeforeStartOnEndField() {
        assertEquals(
            CarePeriodError.END_BEFORE_START,
            CarePeriod.validate("2026-12-10", "2026-12-09", startRequired = false)
        )
    }

    @Test
    fun requiresStartDateForOneTimeTask() {
        assertEquals(
            CarePeriodError.START_REQUIRED,
            CarePeriod.validate("", "", startRequired = true)
        )
    }

    @Test
    fun reportsInvalidStartAndEndSeparately() {
        assertEquals(
            CarePeriodError.START_INVALID,
            CarePeriod.validate("2026-02-30", "", startRequired = false)
        )
        assertEquals(
            CarePeriodError.END_INVALID,
            CarePeriod.validate("2026-02-28", "not-a-date", startRequired = false)
        )
    }
}
