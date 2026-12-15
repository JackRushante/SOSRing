package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactImportPolicyTest {
    @Test fun contactEntriesMergesRowsOfOneContactAndSortsByName() {
        val result = ContactImportPolicy.contactEntries(
            listOf(
                ContactEntry("2", "marta"),
                ContactEntry("1", " Anna "),
                ContactEntry("2", "marta"),
                ContactEntry("3", " "),
                ContactEntry("", "No id"),
                ContactEntry("4", "Marta")
            )
        )
        assertEquals(
            listOf(ContactEntry("1", "Anna"), ContactEntry("2", "marta"), ContactEntry("4", "Marta")),
            result
        )
    }

    @Test fun filterEntriesMatchesEveryWordIgnoringCaseAndOrder() {
        val entries = listOf(ContactEntry("1", "Anna Rossi"), ContactEntry("2", "Marco Rossi"))
        assertEquals(listOf(entries[0]), ContactImportPolicy.filterEntries(entries, "rossi  AN"))
        assertEquals(entries, ContactImportPolicy.filterEntries(entries, "  "))
        assertTrue(ContactImportPolicy.filterEntries(entries, "luca").isEmpty())
    }

    @Test fun uniqueOptionsDropsFormattingDuplicatesAndInvalidNumbers() {
        val result = ContactImportPolicy.uniqueOptions(
            listOf(
                ContactPhoneOption("+39 333 123 4567", "Mobile"),
                ContactPhoneOption("+393331234567", "Private"),
                ContactPhoneOption("12", "Invalid")
            )
        )
        assertEquals(listOf(ContactPhoneOption("+39 333 123 4567", "Mobile")), result)
    }

    @Test fun multipleNumbersBecomeSeparateLabeledVipContacts() {
        val result = ContactImportPolicy.createVipContacts(
            contactName = "Fire alarm",
            selected = listOf(
                ContactPhoneOption("+393331234567", "Primary"),
                ContactPhoneOption("+393339999999", "Backup")
            ),
            existing = emptyList(),
            includeLabels = true
        )
        assertEquals("Fire alarm (Primary)", result[0].name)
        assertEquals("Fire alarm (Backup)", result[1].name)
    }

    @Test fun alreadyConfiguredNumberIsSkipped() {
        val result = ContactImportPolicy.createVipContacts(
            contactName = "Fire alarm",
            selected = listOf(ContactPhoneOption("333 123 4567", "Mobile")),
            existing = listOf(VipContact("Existing", "+39 333 123 4567")),
            includeLabels = true
        )
        assertTrue(result.isEmpty())
    }

    @Test fun singleNumberKeepsPlainContactName() {
        assertEquals(
            "Clizia",
            ContactImportPolicy.displayName(
                "Clizia",
                ContactPhoneOption("+393331234567", "Mobile"),
                includeLabel = false
            )
        )
    }
}
