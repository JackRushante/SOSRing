package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Test

class AppPaletteTest {

    @Test fun storedOrdinals_resolveAllPalettes() {
        AppPalette.values().forEach { palette ->
            assertEquals(palette, AppPalette.fromStoredOrdinal(palette.ordinal))
        }
    }

    @Test fun invalidStoredOrdinal_fallsBackToCorallo() {
        assertEquals(AppPalette.CORALLO, AppPalette.fromStoredOrdinal(-1))
        assertEquals(AppPalette.CORALLO, AppPalette.fromStoredOrdinal(Int.MAX_VALUE))
    }

    @Test fun storedOrdinals_keepTheClosestOfTheFormerPalettes() {
        val expected = listOf(AppPalette.CORALLO, AppPalette.PETROLIO, AppPalette.CIPRIA, AppPalette.LAGUNA)
        assertEquals(expected, (0..3).map(AppPalette::fromStoredOrdinal))
    }
}
