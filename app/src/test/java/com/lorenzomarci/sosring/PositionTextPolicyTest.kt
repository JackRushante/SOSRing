package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Test

class PositionTextPolicyTest {

    private val now = 1_800_000_000_000L

    private fun age(seconds: Long) = PositionTextPolicy.age(now - seconds * 1_000L, now)

    @Test fun ageUsesTheLargestWholeUnit() {
        assertEquals(PositionAge(0, AgeUnit.NOW), age(9))
        assertEquals(PositionAge(10, AgeUnit.SECONDS), age(10))
        assertEquals(PositionAge(59, AgeUnit.SECONDS), age(59))
        assertEquals(PositionAge(1, AgeUnit.MINUTES), age(60))
        assertEquals(PositionAge(59, AgeUnit.MINUTES), age(3_599))
        assertEquals(PositionAge(1, AgeUnit.HOURS), age(3_600))
        assertEquals(PositionAge(2, AgeUnit.DAYS), age(2 * 86_400L))
    }

    @Test fun futureFixIsNow() {
        assertEquals(PositionAge(0, AgeUnit.NOW), age(-30))
    }
}
