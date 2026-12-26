package com.example.util

import android.content.Context
import android.provider.ContactsContract

data class DeviceContactItem(
    val key: String,
    val name: String,
    val phone: String
)

object PhoneContactsLoader {
    fun loadDeviceContacts(context: Context): List<DeviceContactItem> {
        val projection = arrayOf(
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
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val rawName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                    val rawNum = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                    if (!PhoneFormatter.isValid(rawNum)) continue
                    val digits = PhoneFormatter.digitsOnly(rawNum)
                    if (!seenDigits.add(digits)) continue
                    result.add(
                        DeviceContactItem(
                            key = digits,
                            name = rawName.ifBlank { PhoneFormatter.formatDisplay(rawNum) },
                            phone = rawNum
                        )
                    )
                }
            }
        }
        return result
    }
}
