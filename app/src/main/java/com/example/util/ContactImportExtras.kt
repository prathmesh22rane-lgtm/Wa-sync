package com.example.util

/**
 * Pure-Kotlin extractors for WhatsApp-friendly contact import sources:
 * 1. SmartTextExtractor: extracts phone numbers (and nearby names) from pasted text,
 *    including copied WhatsApp group/member lists with invisible LTR/RTL marks.
 * 2. VcfContactParser: parses RFC 2426 / vCard 3.0 & 4.0 (.vcf) contact files.
 */
object SmartTextExtractor {
    private val invisibleMarksRegex = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]")
    private val phoneCandidateRegex = Regex("(?:\\+|00)?\\d[\\d\\s()\\-]{5,18}\\d")
    private val dateLikeRegex = Regex("^\\d{1,4}[-/]\\d{1,2}[-/]\\d{1,4}$")

    fun extract(rawText: String): List<ImportedContactRow> {
        if (rawText.isBlank()) return emptyList()
        val cleanedText = rawText
            .replace(invisibleMarksRegex, "")
            .replace('\u00A0', ' ')

        val results = mutableListOf<ImportedContactRow>()
        val seenDigits = mutableSetOf<String>()
        val lines = cleanedText.lines()
        var pendingName = ""

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            val matches = phoneCandidateRegex.findAll(line).toList()
                .mapNotNull { match ->
                    val token = match.value.trim()
                    if (dateLikeRegex.matches(token)) return@mapNotNull null
                    val digits = PhoneFormatter.digitsOnly(token)
                    if (digits.length !in 7..15) return@mapNotNull null
                    // Avoid matching pure timestamps/short numbers separated with spaces like "12 30 2026"
                    if (digits.length == 8 && token.contains(Regex("\\s{2,}"))) return@mapNotNull null
                    match to token
                }

            if (matches.isEmpty()) {
                // Remember short single-line text as possible contact name for the next line's phone number
                val candidate = line.removePrefix("~").trim().trimEnd(':', '-', ',')
                if (candidate.length in 2..40 && candidate.any { it.isLetter() } && candidate.count { it.isDigit() } <= 2) {
                    pendingName = candidate
                }
                continue
            }

            if (matches.size == 1) {
                val (match, token) = matches[0]
                val digits = PhoneFormatter.digitsOnly(token)
                if (!seenDigits.add(digits)) {
                    pendingName = ""
                    continue
                }
                val before = cleanNameFragment(line.substring(0, match.range.first))
                val after = cleanNameFragment(line.substring(match.range.last + 1))
                val resolvedName = when {
                    before.length >= 2 -> before
                    after.length >= 2 -> after
                    pendingName.isNotEmpty() -> pendingName
                    else -> ""
                }
                results.add(
                    ImportedContactRow(
                        name = resolvedName,
                        phone = compactPhoneToken(token)
                    )
                )
                pendingName = ""
            } else {
                // Multiple numbers on one line (e.g., copied comma-separated group header line)
                for ((_, token) in matches) {
                    val digits = PhoneFormatter.digitsOnly(token)
                    if (seenDigits.add(digits)) {
                        results.add(
                            ImportedContactRow(
                                name = "",
                                phone = compactPhoneToken(token)
                            )
                        )
                    }
                }
                pendingName = ""
            }
        }

        return results
    }

    private fun compactPhoneToken(token: String): String {
        val trimmed = token.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = PhoneFormatter.digitsOnly(trimmed)
        return if (hasPlus) "+$digits" else digits
    }

    private fun cleanNameFragment(raw: String): String {
        val cleaned = raw
            .replace(Regex("^\\s*\\d+[.)\\-]\\s*"), "") // strip leading list numbers like "1. "
            .replace(Regex("^[\\s~,:;|\\-–—()]+|[\\s~,:;|\\-–—()]+$"), "")
            .trim()
        return if (cleaned.any { it.isLetter() } && cleaned.length <= 50) cleaned else ""
    }
}

object VcfContactParser {
    fun parseLines(fileName: String, rawLines: List<String>): CsvParseResult {
        val unfolded = unfoldLines(rawLines)
        val rows = mutableListOf<ImportedContactRow>()
        val seenDigits = mutableSetOf<String>()
        var skippedInvalid = 0

        var inCard = false
        var fullName = ""
        var structuredName = ""
        var orgName = ""
        val phones = mutableListOf<String>()

        fun flushCard() {
            val resolvedName = fullName.ifBlank { structuredName }.ifBlank { orgName }.trim()
            if (phones.isEmpty()) {
                return
            }
            for (phone in phones) {
                if (PhoneFormatter.isValid(phone)) {
                    val digits = PhoneFormatter.digitsOnly(phone)
                    if (seenDigits.add(digits)) {
                        val extras = if (orgName.isNotBlank() && resolvedName != orgName) {
                            mapOf("company" to orgName)
                        } else emptyMap()
                        rows.add(
                            ImportedContactRow(
                                name = resolvedName,
                                phone = phone,
                                extraFields = extras
                            )
                        )
                    }
                } else {
                    skippedInvalid++
                }
            }
        }

        for (line in unfolded) {
            val trimmed = line.trim().removePrefix("\uFEFF")
            if (trimmed.isEmpty()) continue
            when {
                trimmed.equals("BEGIN:VCARD", ignoreCase = true) -> {
                    inCard = true
                    fullName = ""
                    structuredName = ""
                    orgName = ""
                    phones.clear()
                }
                trimmed.equals("END:VCARD", ignoreCase = true) -> {
                    if (inCard) flushCard()
                    inCard = false
                }
                inCard -> {
                    val colonIdx = trimmed.indexOf(':')
                    if (colonIdx <= 0) continue
                    val propHeader = trimmed.substring(0, colonIdx).uppercase()
                    val propName = propHeader.substringBefore(';').substringAfter('.')
                    val rawValue = trimmed.substring(colonIdx + 1).trim()
                    if (rawValue.isEmpty()) continue

                    when (propName) {
                        "FN" -> fullName = unescapeVcfValue(rawValue)
                        "N" -> {
                            val parts = rawValue.split(';').map { unescapeVcfValue(it).trim() }
                            val last = parts.getOrNull(0).orEmpty()
                            val first = parts.getOrNull(1).orEmpty()
                            structuredName = listOf(first, last).filter { it.isNotBlank() }.joinToString(" ")
                        }
                        "ORG" -> orgName = unescapeVcfValue(rawValue.substringBefore(';')).trim()
                        "TEL" -> {
                            val cleanedPhone = rawValue
                                .replace(Regex("[^+\\d]"), "")
                            if (cleanedPhone.isNotBlank()) {
                                phones.add(cleanedPhone)
                            }
                        }
                    }
                }
            }
        }

        return CsvParseResult(
            fileName = fileName,
            contacts = rows.map { it.name to it.phone },
            skippedInvalid = skippedInvalid,
            rows = rows,
            detectedColumns = if (rows.any { it.extraFields.containsKey("company") }) listOf("Company") else emptyList()
        )
    }

    private fun unfoldLines(rawLines: List<String>): List<String> {
        val result = mutableListOf<String>()
        for (line in rawLines) {
            if ((line.startsWith(" ") || line.startsWith("\t")) && result.isNotEmpty()) {
                result[result.lastIndex] = result.last() + line.drop(1)
            } else {
                result.add(line)
            }
        }
        return result
    }

    private fun unescapeVcfValue(value: String): String {
        return value
            .replace("\\,", ",")
            .replace("\\;", ";")
            .replace("\\n", " ")
            .replace("\\N", " ")
            .replace("\\\\", "\\")
            .trim()
    }
}
