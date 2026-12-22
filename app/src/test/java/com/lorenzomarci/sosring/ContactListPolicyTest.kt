package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactListPolicyTest {
    private val anna = VipContact("Anna", "+393331234567")
    private val annaWork = VipContact("Anna work", "+393331234567")
    private val bruno = VipContact("Bruno", "+393337654321")

    @Test fun sameNumberWrittenDifferentlyIsTaken() {
        assertTrue(ContactListPolicy.isTaken(listOf(anna, bruno), "333 123 4567"))
        assertFalse(ContactListPolicy.isTaken(listOf(anna, bruno), "+393339999999"))
    }

    @Test fun contactBeingEditedKeepsItsNumber() {
        assertFalse(ContactListPolicy.isTaken(listOf(anna, bruno), anna.number, editing = anna.number))
        assertTrue(ContactListPolicy.isTaken(listOf(anna, bruno), bruno.number, editing = anna.number))
    }

    @Test fun onlyOneOfTwoEqualNumbersChanges() {
        val changed = ContactListPolicy.changeFirst(listOf(bruno, anna, annaWork), anna.number) { it.copy(name = "New") }
        assertEquals(listOf("Bruno", "New", "Anna work"), changed.map { it.name })
    }

    @Test fun onlyOneOfTwoEqualNumbersIsRemoved() {
        assertEquals(listOf(bruno, annaWork), ContactListPolicy.removeFirst(listOf(bruno, anna, annaWork), anna.number))
        assertEquals(listOf(bruno), ContactListPolicy.removeFirst(listOf(bruno), anna.number))
    }
}
