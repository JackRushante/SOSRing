package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveIntervalPolicyTest {

    @Test fun choicesAreFastNormalAndLight() {
        assertEquals(listOf(3, 10, 30), LiveIntervalPolicy.OPTIONS)
        assertEquals(10, LiveIntervalPolicy.DEFAULT)
    }

    @Test fun receivedValuesStayBetweenThreeAndSixtySeconds() {
        assertEquals(3, LiveIntervalPolicy.coerce(0))
        assertEquals(3, LiveIntervalPolicy.coerce(3))
        assertEquals(45, LiveIntervalPolicy.coerce(45))
        assertEquals(60, LiveIntervalPolicy.coerce(600))
    }

    @Test fun unknownChoiceFallsBackToNormal() {
        assertEquals(30, LiveIntervalPolicy.choice(30))
        assertEquals(10, LiveIntervalPolicy.choice(7))
    }
}
