package com.example.util

import android.content.Context
import android.provider.ContactsContract

data class DeviceContactItem(
    val key: String,
    val name: String,
    val phone: String,
    val isOnWhatsApp: Boolean = false
)

object PhoneContactsLoader {
    private val WHATSAPP_MIME_TYPES = arrayOf(
        "vnd.android.cursor.item/vnd.com.whatsapp.profile",
        "vnd.android.cursor.item/vnd.com.whatsapp.w4b.profile"
    )

    fun extractDigitsFromJid(rawData: String): String {
        val cleaned = rawData.trim()
        if (cleaned.isEmpty()) return ""
        val beforeAt = cleaned.substringBefore("@")
        val digits = PhoneFormatter.digitsOnly(beforeAt)
        return if (digits.length in 7..15) digits else ""
    }

    fun phoneMatchKey(rawPhone: String): String {
        val digits = PhoneFormatter.digitsOnly(rawPhone)
        return if (digits.length >= 10) digits.takeLast(10) else digits
    }

    /**
     * Checks whether a saved phone number belongs to a WhatsApp-synced profile.
     * If WhatsApp synced explicit JID phone digits for this contact, match per number
     * so secondary non-WhatsApp numbers (e.g. landlines) are excluded accurately.
     * Otherwise fall back to the aggregated CONTACT_ID match.
     */
    fun isWhatsAppNumberMatch(
        rawPhone: String,
        contactId: Long,
        waPhoneKeysForContact: Set<String>,
        allWaPhoneKeys: Set<String>,
        waContactIds: Set<Long>
    ): Boolean {
        val key = phoneMatchKey(rawPhone)
        if (key.length < 7) return false
        if (key in allWaPhoneKeys) return true
        if (waPhoneKeysForContact.isNotEmpty()) {
            return key in waPhoneKeysForContact
        }
        return contactId in waContactIds
    }

    fun loadDeviceContacts(context: Context): List<DeviceContactItem> {
        val waContactIds = mutableSetOf<Long>()
        val waPhoneKeysByContact = mutableMapOf<Long, MutableSet<String>>()
        val allWaPhoneKeys = mutableSetOf<String>()

        runCatching {
            val waProjection = arrayOf(
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.Data.DATA1,
                ContactsContract.Data.DATA3
            )
            val selection = "${ContactsContract.Data.MIMETYPE} IN (?, ?)"
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                waProjection,
                selection,
                WHATSAPP_MIME_TYPES,
                null
            )?.use { cursor ->
                val contactIdIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val data1Idx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
                val data3Idx = cursor.getColumnIndex(ContactsContract.Data.DATA3)
                while (cursor.moveToNext()) {
                    val contactId = if (contactIdIdx >= 0) cursor.getLong(contactIdIdx) else -1L
                    if (contactId <= 0L) continue
                    waContactIds.add(contactId)

                    val data1 = if (data1Idx >= 0) cursor.getString(data1Idx).orEmpty() else ""
                    val data3 = if (data3Idx >= 0) cursor.getString(data3Idx).orEmpty() else ""
                    val digitsFromData1 = extractDigitsFromJid(data1)
                    val digitsFromData3 = if (digitsFromData1.isEmpty()) extractDigitsFromJid(data3) else ""
                    val resolvedDigits = digitsFromData1.ifEmpty { digitsFromData3 }
                    if (resolvedDigits.isNotEmpty()) {
                        val key = phoneMatchKey(resolvedDigits)
                        if (key.length >= 7) {
                            allWaPhoneKeys.add(key)
                            waPhoneKeysByContact.getOrPut(contactId) { mutableSetOf() }.add(key)
                        }
                    }
                }
            }
        }

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val result = mutableListOf<DeviceContactItem>()
        val seenDigits = mutableSetOf<String>()

        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val contactIdIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val contactId = if (contactIdIdx >= 0) cursor.getLong(contactIdIdx) else -1L
                    val rawName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                    val rawNum = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                    if (!PhoneFormatter.isValid(rawNum)) continue
                    val digits = PhoneFormatter.digitsOnly(rawNum)
                    if (!seenDigits.add(digits)) continue
                    val onWhatsApp = isWhatsAppNumberMatch(
                        rawPhone = rawNum,
                        contactId = contactId,
                        waPhoneKeysForContact = waPhoneKeysByContact[contactId].orEmpty(),
                        allWaPhoneKeys = allWaPhoneKeys,
                        waContactIds = waContactIds
                    )
                    result.add(
                        DeviceContactItem(
                            key = digits,
                            name = rawName.ifBlank { PhoneFormatter.formatDisplay(rawNum) },
                            phone = rawNum,
                            isOnWhatsApp = onWhatsApp
                        )
                    )
                }
            }
        }
        return result
    }
}
