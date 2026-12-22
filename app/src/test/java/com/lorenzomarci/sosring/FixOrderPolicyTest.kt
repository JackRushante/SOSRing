package com.lorenzomarci.sosring

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixOrderPolicyTest {

    @Test fun onlyALaterFixReplacesTheKnownOne() {
        assertTrue(FixOrderPolicy.isNewer(null, 1L))
        assertTrue(FixOrderPolicy.isNewer(1_000L, 1_001L))
        assertFalse(FixOrderPolicy.isNewer(1_000L, 1_000L))
        assertFalse(FixOrderPolicy.isNewer(1_000L, 999L))
    }
}
