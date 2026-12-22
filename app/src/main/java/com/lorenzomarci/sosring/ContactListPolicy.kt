package com.lorenzomarci.sosring

object ContactListPolicy {
    fun isTaken(contacts: List<VipContact>, number: String, editing: String? = null): Boolean =
        contacts.any { it.number != editing && PhoneUtils.matches(number, it.number) }

    fun changeFirst(contacts: List<VipContact>, number: String, change: (VipContact) -> VipContact): List<VipContact> {
        val index = contacts.indexOfFirst { it.number == number }
        return contacts.mapIndexed { i, contact -> if (i == index) change(contact) else contact }
    }

    fun removeFirst(contacts: List<VipContact>, number: String): List<VipContact> {
        val index = contacts.indexOfFirst { it.number == number }
        return contacts.filterIndexed { i, _ -> i != index }
    }
}
