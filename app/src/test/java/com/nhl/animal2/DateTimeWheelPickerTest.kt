package com.nhl.animal2

import org.junit.Assert.assertEquals
import org.junit.Test

class DateTimeWheelPickerTest {
    @Test
    fun dayRangeUpdatesForLeapAndNonLeapYears() {
        assertEquals(29, DateTimeWheelPicker.daysInMonth(2028, 2))
        assertEquals(28, DateTimeWheelPicker.daysInMonth(2027, 2))
    }
}
