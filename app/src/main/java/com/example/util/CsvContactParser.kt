package com.example.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.BufferedReader
import java.io.InputStreamReader

data class CsvParseResult(
    val fileName: String,
    val contacts: List<Pair<String, String>>,
    val skippedInvalid: Int
)

object CsvContactParser {
    fun getFileName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull() ?: "contacts.csv"
    }

    fun parseFromUri(context: Context, uri: Uri): Result<CsvParseResult> {
        return runCatching {
            val fileName = getFileName(context, uri)
            val rawLines = mutableListOf<String>()
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { seq ->
                    seq.forEach { line ->
                        if (line.isNotBlank()) rawLines.add(line)
                    }
                }
            } ?: error("Could not open selected file.")

            parseLines(fileName, rawLines)
        }
    }

    fun parseLines(fileName: String, lines: List<String>): CsvParseResult {
        if (lines.isEmpty()) {
            return CsvParseResult(fileName, emptyList(), 0)
        }

        val delimiter = detectDelimiter(lines.first())
        val firstRow = splitCsvLine(lines.first(), delimiter)
        val headerIndices = detectHeaderColumns(firstRow)

        val startIndex = if (headerIndices != null) 1 else 0
        val parsed = mutableListOf<Pair<String, String>>()
        var skippedInvalid = 0

        for (i in startIndex until lines.size) {
            val cols = splitCsvLine(lines[i], delimiter).map { it.trim() }
            if (cols.isEmpty()) continue

            val (name, phone) = if (headerIndices != null) {
                val nameIdx = headerIndices.first
                val phoneIdx = headerIndices.second
                val phoneVal = cols.getOrNull(phoneIdx).orEmpty()
                val nameVal = if (nameIdx >= 0) cols.getOrNull(nameIdx).orEmpty() else ""
                nameVal to phoneVal
            } else {
                when {
                    cols.size == 1 -> "" to cols[0]
                    looksLikePhone(cols[0]) && !looksLikePhone(cols[1]) -> cols[1] to cols[0]
                    else -> cols[0] to cols[1]
                }
            }

            if (PhoneFormatter.isValid(phone)) {
                parsed.add(name to phone)
            } else {
                skippedInvalid++
            }
        }

        return CsvParseResult(
            fileName = fileName,
            contacts = parsed,
            skippedInvalid = skippedInvalid
        )
    }

    private fun detectDelimiter(firstLine: String): Char {
        val counts = mapOf(
            ',' to firstLine.count { it == ',' },
            ';' to firstLine.count { it == ';' },
            '\t' to firstLine.count { it == '\t' }
        )
        return counts.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key ?: ','
    }

    private fun detectHeaderColumns(row: List<String>): Pair<Int, Int>? {
        val lowered = row.map { it.trim().lowercase().removePrefix("\uFEFF") }
        val phoneIdx = lowered.indexOfFirst {
            it in listOf("phone", "phone number", "mobile", "number", "whatsapp", "tel", "contact", "cell")
        }
        val nameIdx = lowered.indexOfFirst {
            it in listOf("name", "full name", "fullname", "contact name", "first name", "recipient")
        }
        return if (phoneIdx >= 0 || (nameIdx >= 0 && row.size >= 2)) {
            val resolvedPhone = if (phoneIdx >= 0) phoneIdx else if (nameIdx == 0) 1 else 0
            nameIdx to resolvedPhone
        } else null
    }

    private fun looksLikePhone(value: String): Boolean {
        val digits = value.count { it.isDigit() }
        return digits >= 7 && digits >= value.length / 2
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        val cleanLine = line.removePrefix("\uFEFF")
        while (i < cleanLine.length) {
            val ch = cleanLine[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < cleanLine.length && cleanLine[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}
