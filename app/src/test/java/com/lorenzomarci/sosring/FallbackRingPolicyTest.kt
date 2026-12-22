package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FallbackRingPolicyTest {
    private val window = 5 * 60_000L

    @Test fun firstCallMode_alwaysRings() {
        assertTrue(FallbackRingPolicy.shouldRing(CallAlertMode.FIRST, null, window))
        assertTrue(FallbackRingPolicy.shouldRing(CallAlertMode.INHERIT, null, window))
    }

    @Test fun secondCallMode_staysQuietOnTheFirstCall() =
        assertFalse(FallbackRingPolicy.shouldRing(CallAlertMode.SECOND, null, window))

    @Test fun secondCallMode_ringsWithinTheWindowOnly() {
        assertTrue(FallbackRingPolicy.shouldRing(CallAlertMode.SECOND, window - 1, window))
        assertFalse(FallbackRingPolicy.shouldRing(CallAlertMode.SECOND, window, window))
    }

    @Test fun theWindowStartsFromTheFirstUnansweredCall() {
        val now = 1_800_000_000_000L
        assertEquals(now, FallbackRingPolicy.firstCallAt(null, now, window))
        assertEquals(now - 60_000L, FallbackRingPolicy.firstCallAt(now - 60_000L, now, window))
        assertEquals(now, FallbackRingPolicy.firstCallAt(now - window, now, window))
    }

    @Test fun clockMovedBack_doesNotCountAsARepeatedCall() =
        assertFalse(FallbackRingPolicy.shouldRing(CallAlertMode.SECOND, -1L, window))
}
