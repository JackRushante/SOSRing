package com.lorenzomarci.sosring

data class ContactPhoneOption(val number: String, val label: String)

data class ContactEntry(val id: String, val name: String)

object ContactImportPolicy {
    fun contactEntries(rows: List<ContactEntry>): List<ContactEntry> = rows
        .map { it.copy(name = it.name.trim()) }
        .filter { it.id.isNotBlank() && it.name.isNotEmpty() }
        .distinctBy { it.id }
        .sortedBy { it.name.lowercase() }

    fun filterEntries(entries: List<ContactEntry>, query: String): List<ContactEntry> {
        val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
        return entries.filter { entry -> words.all { it in entry.name.lowercase() } }
    }

    fun uniqueOptions(options: List<ContactPhoneOption>): List<ContactPhoneOption> = options
        .map { it.copy(number = it.number.trim(), label = it.label.trim()) }
        .filter { it.number.count(Char::isDigit) >= 4 }
        .distinctBy { PhoneUtils.normalize(it.number) }

    fun createVipContacts(
        contactName: String,
        selected: List<ContactPhoneOption>,
        existing: List<VipContact>,
        includeLabels: Boolean
    ): List<VipContact> {
        val unique = uniqueOptions(selected)
        return unique
            .filterNot { option -> existing.any { PhoneUtils.matches(it.number, option.number) } }
            .map { option ->
                VipContact(
                    name = displayName(contactName, option, includeLabels),
                    number = option.number
                )
            }
    }

    fun displayName(
        contactName: String,
        option: ContactPhoneOption,
        includeLabel: Boolean
    ): String {
        val base = contactName.trim()
        if (!includeLabel) return base
        val suffix = option.label.ifBlank { option.number }
        return "$base ($suffix)"
    }
}
