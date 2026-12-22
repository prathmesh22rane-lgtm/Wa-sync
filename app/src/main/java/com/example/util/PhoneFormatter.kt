package com.example.util

object PhoneFormatter {
    fun digitsOnly(raw: String): String = raw.filter { it.isDigit() }

    fun normalizeForStorage(raw: String): String {
        val trimmed = raw.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = digitsOnly(trimmed)
        return if (digits.isEmpty()) "" else if (hasPlus) "+$digits" else digits
    }

    fun normalizeWithCountryCode(raw: String, defaultCountryCode: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("+")) {
            return "+${digitsOnly(trimmed)}"
        }
        val digits = digitsOnly(trimmed)
        if (digits.isEmpty()) return ""
        val ccDigits = digitsOnly(defaultCountryCode)
        return when {
            digits.startsWith("00") && digits.length > 8 -> "+${digits.drop(2)}"
            ccDigits.isNotEmpty() && digits.length <= 10 -> "+$ccDigits$digits"
            else -> digits
        }
    }

    fun formatDisplay(raw: String): String {
        val digits = digitsOnly(raw)
        if (digits.isEmpty()) return raw
        return if (raw.trim().startsWith("+") && digits.length > 10) {
            val ccLen = digits.length - 10
            val cc = digits.take(ccLen)
            val rest = digits.drop(ccLen)
            "+$cc ${rest.take(3)} ${rest.drop(3).take(3)} ${rest.drop(6)}"
        } else if (digits.length == 10) {
            "${digits.take(3)} ${digits.drop(3).take(3)} ${digits.drop(6)}"
        } else {
            if (raw.trim().startsWith("+")) "+$digits" else digits
        }
    }

    fun isValid(raw: String): Boolean {
        val len = digitsOnly(raw).length
        return len in 7..15
    }
}
