package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactSummaryPolicyTest {

    private val position = KnownPosition(45.0, 11.0, 5f, fixAtMs = 1_000L, battery = 60, charging = true)
    private val signal = ContactSignal(2_000L, 82, false, 2_000L, silent = false, lastExit = null)

    @Test fun numberWhenNothingIsKnown() {
        assertEquals(ContactSummary(SummaryKind.NUMBER), ContactSummaryPolicy.of(false, null, null))
    }

    @Test fun positionWithItsOwnBattery() {
        assertEquals(
            ContactSummary(SummaryKind.POSITION, 1_000L, 60, true),
            ContactSummaryPolicy.of(false, null, position)
        )
    }

    @Test fun newerSignalGivesTheBattery() {
        assertEquals(
            ContactSummary(SummaryKind.POSITION, 1_000L, 82, false),
            ContactSummaryPolicy.of(false, signal, position)
        )
    }

    @Test fun olderSignalDoesNotReplaceTheBattery() {
        val old = signal.copy(batteryAtMs = 500L)
        assertEquals(60, ContactSummaryPolicy.of(false, old, position).battery)
    }

    @Test fun signalBatteryFillsAPositionWithoutBattery() {
        val old = signal.copy(batteryAtMs = 500L)
        assertEquals(82, ContactSummaryPolicy.of(false, old, position.copy(battery = null)).battery)
    }

    @Test fun signalAloneIsShown() {
        assertEquals(ContactSummary(SummaryKind.SIGNAL, 2_000L, 82), ContactSummaryPolicy.of(false, signal, null))
    }

    @Test fun silentPhoneWinsOverItsPosition() {
        val summary = ContactSummaryPolicy.of(false, signal.copy(silent = true), position)
        assertEquals(ContactSummary(SummaryKind.SILENT, 2_000L), summary)
        assertNull(summary.battery)
    }

    @Test fun followedPhoneWinsOverSilence() {
        assertEquals(SummaryKind.FOLLOWING, ContactSummaryPolicy.of(true, signal.copy(silent = true), position).kind)
    }
}
