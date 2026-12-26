package com.example.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.math.BigDecimal
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

data class ImportedContactRow(
    val name: String,
    val phone: String,
    val notes: String = "",
    val extraFields: Map<String, String> = emptyMap()
)

data class CsvParseResult(
    val fileName: String,
    val contacts: List<Pair<String, String>>,
    val skippedInvalid: Int,
    val rows: List<ImportedContactRow> = contacts.map { ImportedContactRow(it.first, it.second) },
    val detectedColumns: List<String> = emptyList()
)

/**
 * Lightweight, zero-dependency Excel (.xlsx) & CSV/TXT contact importer.
 * Uses ZipInputStream + DOM XML parser so no heavy Apache POI dependency is required.
 */
object CsvContactParser {
    private val phoneHeaders = setOf(
        "phone", "phone number", "phonenumber", "mobile", "mobile number", "mob",
        "number", "whatsapp", "whatsapp number", "tel", "telephone", "contact",
        "contact number", "cell", "नंबर", "मोबाईल", "फोन"
    )
    private val nameHeaders = setOf(
        "name", "full name", "fullname", "contact name", "first name", "firstname",
        "recipient", "customer", "customer name", "client", "नाव", "ग्राहक"
    )
    private val notesHeaders = setOf(
        "notes", "note", "remark", "remarks", "comment", "comments", "description", "टीप"
    )

    fun getFileName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull() ?: "contacts.xlsx"
    }

    fun parseFromUri(context: Context, uri: Uri): Result<CsvParseResult> {
        return runCatching {
            val fileName = getFileName(context, uri)
            val mimeType = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not open selected file.")

            val lowerName = fileName.lowercase(Locale.ROOT)
            val looksLikeXlsx = lowerName.endsWith(".xlsx") ||
                mimeType.contains("spreadsheetml") ||
                (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte())
            val looksLikeVcf = lowerName.endsWith(".vcf") ||
                mimeType.contains("vcard")

            when {
                looksLikeXlsx -> parseXlsxStream(fileName, ByteArrayInputStream(bytes))
                lowerName.endsWith(".xls") -> {
                    error("Old .xls format is not supported directly. Please save as .xlsx or .csv in Excel/Google Sheets.")
                }
                else -> {
                    val rawLines = mutableListOf<String>()
                    BufferedReader(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8)).useLines { seq ->
                        seq.forEach { line ->
                            if (line.isNotBlank()) rawLines.add(line)
                        }
                    }
                    val startsWithVcard = rawLines.firstOrNull()?.trim()?.removePrefix("\uFEFF")
                        ?.equals("BEGIN:VCARD", ignoreCase = true) == true
                    if (looksLikeVcf || startsWithVcard) {
                        VcfContactParser.parseLines(fileName, rawLines)
                    } else {
                        parseLines(fileName, rawLines)
                    }
                }
            }
        }
    }

    fun parseXlsxStream(fileName: String, inputStream: InputStream): CsvParseResult {
        var sharedStringsXml: ByteArray? = null
        var sheetXml: ByteArray? = null
        var fallbackSheetName: String? = null
        var fallbackSheetXml: ByteArray? = null

        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name.lowercase(Locale.ROOT)
                when {
                    name == "xl/sharedstrings.xml" -> {
                        sharedStringsXml = zip.readBytes()
                    }
                    name == "xl/worksheets/sheet1.xml" -> {
                        sheetXml = zip.readBytes()
                    }
                    name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") -> {
                        val currentFallback = fallbackSheetName
                        if (currentFallback == null || name < currentFallback) {
                            fallbackSheetName = name
                            fallbackSheetXml = zip.readBytes()
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val targetSheetBytes = sheetXml ?: fallbackSheetXml
            ?: error("Excel file does not contain a readable worksheet.")

        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(it) }.orEmpty()
        val rows = parseWorksheetRows(targetSheetBytes, sharedStrings)
        return parseTableRows(fileName, rows)
    }

    fun parseLines(fileName: String, lines: List<String>): CsvParseResult {
        if (lines.isEmpty()) {
            return CsvParseResult(fileName, emptyList(), 0, emptyList(), emptyList())
        }
        val delimiter = detectDelimiter(lines.first())
        val rows = lines.map { splitCsvLine(it, delimiter).map { cell -> cell.trim() } }
        return parseTableRows(fileName, rows)
    }

    private fun parseTableRows(fileName: String, rawRows: List<List<String>>): CsvParseResult {
        val nonEmptyRows = rawRows.filter { row -> row.any { it.isNotBlank() } }
        if (nonEmptyRows.isEmpty()) {
            return CsvParseResult(fileName, emptyList(), 0, emptyList(), emptyList())
        }

        val firstRow = nonEmptyRows.first()
        val header = detectHeader(firstRow)
        val startIndex = if (header != null) 1 else 0
        val headerNames = if (header != null) {
            firstRow.map { it.trim().removePrefix("\uFEFF") }
        } else {
            emptyList()
        }

        val parsedRows = mutableListOf<ImportedContactRow>()
        val extraColumnNames = linkedSetOf<String>()
        var skippedInvalid = 0

        for (i in startIndex until nonEmptyRows.size) {
            val cols = nonEmptyRows[i].map { it.trim() }
            if (cols.isEmpty() || cols.all { it.isBlank() }) continue

            val (name, rawPhone, notes, extras) = if (header != null) {
                val phoneVal = normalizeExcelNumber(cols.getOrNull(header.phoneIdx).orEmpty())
                val nameVal = if (header.nameIdx >= 0) cols.getOrNull(header.nameIdx).orEmpty() else ""
                val notesVal = if (header.notesIdx >= 0) cols.getOrNull(header.notesIdx).orEmpty() else ""
                val extraMap = LinkedHashMap<String, String>()
                cols.forEachIndexed { colIdx, cellValue ->
                    if (colIdx != header.phoneIdx && colIdx != header.nameIdx && colIdx != header.notesIdx) {
                        val hName = headerNames.getOrNull(colIdx).orEmpty().trim()
                        val normalizedKey = hName.lowercase(Locale.ROOT).replace(Regex("\\s+"), "_")
                        if (normalizedKey.isNotEmpty() && cellValue.isNotBlank()) {
                            extraMap[normalizedKey] = cellValue
                            extraColumnNames.add(hName)
                        }
                    }
                }
                Quadruple(nameVal, phoneVal, notesVal, extraMap)
            } else {
                when {
                    cols.size == 1 -> Quadruple("", normalizeExcelNumber(cols[0]), "", emptyMap<String, String>())
                    looksLikePhone(cols[0]) && !looksLikePhone(cols[1]) -> {
                        val extraNotes = cols.drop(2).filter { it.isNotBlank() }.joinToString(" • ")
                        Quadruple(cols[1], normalizeExcelNumber(cols[0]), extraNotes, emptyMap<String, String>())
                    }
                    else -> {
                        val extraNotes = cols.drop(2).filter { it.isNotBlank() }.joinToString(" • ")
                        Quadruple(cols[0], normalizeExcelNumber(cols[1]), extraNotes, emptyMap<String, String>())
                    }
                }
            }

            if (PhoneFormatter.isValid(rawPhone)) {
                parsedRows.add(
                    ImportedContactRow(
                        name = name.trim(),
                        phone = rawPhone.trim(),
                        notes = notes.trim(),
                        extraFields = extras
                    )
                )
            } else {
                skippedInvalid++
            }
        }

        return CsvParseResult(
            fileName = fileName,
            contacts = parsedRows.map { it.name to it.phone },
            skippedInvalid = skippedInvalid,
            rows = parsedRows,
            detectedColumns = extraColumnNames.toList()
        )
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val doc = newXmlDocument(xmlBytes)
        val siNodes = doc.getElementsByTagName("si")
        val list = ArrayList<String>(siNodes.length)
        for (i in 0 until siNodes.length) {
            val si = siNodes.item(i) as? Element ?: continue
            val tNodes = si.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) {
                sb.append(tNodes.item(j).textContent.orEmpty())
            }
            list.add(sb.toString())
        }
        return list
    }

    private fun parseWorksheetRows(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val doc = newXmlDocument(xmlBytes)
        val rowNodes = doc.getElementsByTagName("row")
        val rows = ArrayList<List<String>>(rowNodes.length)

        for (i in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(i) as? Element ?: continue
            val cellNodes = rowEl.childNodes
            val cellMap = sortedMapOf<Int, String>()
            var nextImplicitCol = 0

            for (j in 0 until cellNodes.length) {
                val node = cellNodes.item(j)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val cell = node as Element
                if (localTagName(cell) != "c") continue

                val ref = cell.getAttribute("r")
                val colIndex = if (ref.isNotBlank()) columnIndexFromRef(ref) else nextImplicitCol
                nextImplicitCol = colIndex + 1

                val type = cell.getAttribute("t")
                val value = when (type) {
                    "s" -> {
                        val idx = firstChildText(cell, "v")?.trim()?.toIntOrNull()
                        if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                    }
                    "inlineStr" -> {
                        val isEl = firstChildElement(cell, "is")
                        isEl?.let { extractAllTextNodes(it) }.orEmpty()
                    }
                    "str", "b", "e" -> firstChildText(cell, "v").orEmpty()
                    else -> normalizeExcelNumber(firstChildText(cell, "v").orEmpty())
                }
                cellMap[colIndex] = value
            }

            if (cellMap.isNotEmpty()) {
                val maxCol = cellMap.lastKey()
                val rowList = MutableList(maxCol + 1) { "" }
                cellMap.forEach { (colIdx, text) ->
                    rowList[colIdx] = text
                }
                rows.add(rowList)
            }
        }

        return rows
    }

    private fun newXmlDocument(bytes: ByteArray) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun localTagName(el: Element): String {
        val raw = el.tagName
        return if (':' in raw) raw.substringAfter(':') else raw
    }

    private fun firstChildElement(parent: Element, target: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && localTagName(n as Element) == target) {
                return n
            }
        }
        return null
    }

    private fun firstChildText(parent: Element, target: String): String? {
        return firstChildElement(parent, target)?.textContent
    }

    private fun extractAllTextNodes(element: Element): String {
        val tNodes = element.getElementsByTagName("t")
        if (tNodes.length == 0) return element.textContent.orEmpty()
        val sb = StringBuilder()
        for (i in 0 until tNodes.length) {
            sb.append(tNodes.item(i).textContent.orEmpty())
        }
        return sb.toString()
    }

    private fun columnIndexFromRef(ref: String): Int {
        var index = 0
        for (ch in ref) {
            if (ch.isLetter()) {
                index = index * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else {
                break
            }
        }
        return (index - 1).coerceAtLeast(0)
    }

    /**
     * Excel often stores long phone numbers as scientific notation (e.g. 9.87654321E9)
     * or with trailing ".0" (e.g. 9876543210.0). Convert safely back to plain digits.
     */
    internal fun normalizeExcelNumber(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val looksScientific = trimmed.contains('E', ignoreCase = true) &&
            trimmed.matches(Regex("^[+-]?\\d+(\\.\\d+)?[eE][+-]?\\d+$"))
        val looksTrailingDotZero = trimmed.matches(Regex("^[+-]?\\d+\\.0+$"))
        if (looksScientific || looksTrailingDotZero) {
            return runCatching {
                val bd = BigDecimal(trimmed).stripTrailingZeros()
                if (bd.scale() <= 0) bd.toPlainString() else trimmed
            }.getOrDefault(trimmed)
        }
        return trimmed
    }

    private fun detectDelimiter(firstLine: String): Char {
        val counts = mapOf(
            ',' to firstLine.count { it == ',' },
            ';' to firstLine.count { it == ';' },
            '\t' to firstLine.count { it == '\t' }
        )
        return counts.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key ?: ','
    }

    private data class HeaderInfo(
        val nameIdx: Int,
        val phoneIdx: Int,
        val notesIdx: Int
    )

    private fun detectHeader(row: List<String>): HeaderInfo? {
        val lowered = row.map { it.trim().lowercase(Locale.ROOT).removePrefix("\uFEFF") }
        val phoneIdx = lowered.indexOfFirst { it in phoneHeaders }
        val nameIdx = lowered.indexOfFirst { it in nameHeaders }
        val notesIdx = lowered.indexOfFirst { it in notesHeaders }
        return if (phoneIdx >= 0 || (nameIdx >= 0 && row.size >= 2)) {
            val resolvedPhone = if (phoneIdx >= 0) phoneIdx else if (nameIdx == 0) 1 else 0
            HeaderInfo(
                nameIdx = nameIdx,
                phoneIdx = resolvedPhone,
                notesIdx = notesIdx
            )
        } else null
    }

    private fun looksLikePhone(value: String): Boolean {
        val normalized = normalizeExcelNumber(value)
        val digits = normalized.count { it.isDigit() }
        return digits >= 7 && digits >= normalized.length / 2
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

    private data class Quadruple<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D
    )
}
