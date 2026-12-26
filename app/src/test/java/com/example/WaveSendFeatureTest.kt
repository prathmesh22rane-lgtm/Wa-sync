package com.example

import com.example.data.ContactEntity
import com.example.data.RepeatType
import com.example.scheduler.CampaignScheduler
import com.example.util.AntiSpamPolicy
import com.example.util.CsvContactParser
import com.example.util.ExtraFieldsCodec
import com.example.util.PhoneFormatter
import com.example.util.SmartTextExtractor
import com.example.util.VcfContactParser
import com.example.util.WhatsAppLauncher
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveSendFeatureTest {

    @Test
    fun `parseXlsxStream reads shared strings, scientific phone numbers, and extra columns`() {
        val xlsxBytes = buildMinimalXlsx()
        val result = CsvContactParser.parseXlsxStream("leads.xlsx", ByteArrayInputStream(xlsxBytes))

        assertEquals("leads.xlsx", result.fileName)
        assertEquals(2, result.rows.size)
        assertEquals(1, result.skippedInvalid)

        val first = result.rows[0]
        assertEquals("Rahul Patil", first.name)
        assertEquals("9876543210", first.phone)
        assertEquals("VIP", first.notes)
        assertEquals("Pune", first.extraFields["city"])

        val second = result.rows[1]
        assertEquals("Sneha Kulkarni", second.name)
        assertEquals("+919822334455", second.phone)
        assertEquals("Mumbai", second.extraFields["city"])
        assertTrue(result.detectedColumns.contains("City"))
    }

    @Test
    fun `parseLines handles Marathi headers and extra columns`() {
        val lines = listOf(
            "नाव,नंबर,City,Notes",
            "Amit Deshmukh,9765432109,Nashik,Follow up",
            "Bad Row,123,Nagpur,Invalid"
        )
        val result = CsvContactParser.parseLines("marathi.csv", lines)

        assertEquals(1, result.rows.size)
        assertEquals(1, result.skippedInvalid)
        assertEquals("Amit Deshmukh", result.rows[0].name)
        assertEquals("9765432109", result.rows[0].phone)
        assertEquals("Nashik", result.rows[0].extraFields["city"])
        assertEquals("Follow up", result.rows[0].notes)
    }

    @Test
    fun `normalizeExcelNumber converts scientific notation safely`() {
        assertEquals("9876543210", CsvContactParser.normalizeExcelNumber("9.87654321E9"))
        assertEquals("9876543210", CsvContactParser.normalizeExcelNumber("9876543210.0"))
        assertEquals("+919876543210", CsvContactParser.normalizeExcelNumber("+919876543210"))
    }

    @Test
    fun `renderTemplate resolves spintax, built-in tokens, and Excel extra columns`() {
        val encoded = ExtraFieldsCodec.encode(mapOf("City" to "Pune", "Order ID" to "ORD-42"))
        val contact = ContactEntity(
            id = 1L,
            name = "Rahul Patil",
            phone = "+919876543210",
            extraFields = encoded
        )
        val template = "{Namaskar|Hello|Hi} {first_name}, order {order_id} for {city} ({group}) is ready!"
        val rendered = WhatsAppLauncher.renderTemplate(
            template = template,
            contact = contact,
            groupName = "VIP",
            random = Random(7)
        )

        assertTrue(rendered.contains("Rahul"))
        assertTrue(rendered.contains("ORD-42"))
        assertTrue(rendered.contains("Pune"))
        assertTrue(rendered.contains("VIP"))
        assertFalse(rendered.contains("|"))
    }

    @Test
    fun `normalizeWithCountryCode applies +91 to 10-digit Indian numbers`() {
        assertEquals("+919876543210", PhoneFormatter.normalizeWithCountryCode("9876543210", "+91"))
        assertEquals("+15551234567", PhoneFormatter.normalizeWithCountryCode("+15551234567", "+91"))
    }

    @Test
    fun `antiSpamPolicy checks safe hours, daily limit, and batch cooldown`() {
        assertTrue(AntiSpamPolicy.isWithinSafeHours(10, enabled = true, startHour = 9, endHour = 20))
        assertFalse(AntiSpamPolicy.isWithinSafeHours(22, enabled = true, startHour = 9, endHour = 20))
        assertTrue(AntiSpamPolicy.isWithinSafeHours(22, enabled = false, startHour = 9, endHour = 20))

        assertFalse(AntiSpamPolicy.shouldTriggerCooldown(14, batchSize = 15))
        assertTrue(AntiSpamPolicy.shouldTriggerCooldown(15, batchSize = 15))

        val status = AntiSpamPolicy.evaluate(
            sentToday = 50,
            dailyLimit = 50,
            safeHoursEnabled = true,
            safeHourStart = 9,
            safeHourEnd = 20,
            batchSize = 15,
            sessionDispatchedSinceBreak = 5
        )
        assertTrue(status.isDailyLimitReached)
        assertEquals(10, status.messagesUntilCooldown)
    }

    @Test
    fun `computeNextTriggerMillis advances past daily and weekly alarms`() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 26, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val pastDaily = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 25, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val nextDaily = CampaignScheduler.computeNextTriggerMillis(pastDaily, RepeatType.DAILY, now)
        assertTrue(nextDaily > now)

        val nextWeekly = CampaignScheduler.computeNextTriggerMillis(pastDaily, RepeatType.WEEKLY, now)
        assertTrue(nextWeekly > now)
    }

    @Test
    fun `smartTextExtractor extracts WhatsApp copied numbers with invisible marks and names`() {
        val raw = """
            1. Rahul Patil - ${'\u200E'}+91 98765 43210${'\u200E'}
            ~Sneha Kulkarni
            +91 98223-34455
            +91 97654 32109, +91 98765 43210
            Meeting on 26/12/2026
        """.trimIndent()

        val extracted = SmartTextExtractor.extract(raw)
        assertEquals(3, extracted.size)
        assertEquals("Rahul Patil", extracted[0].name)
        assertEquals("+919876543210", extracted[0].phone)
        assertEquals("Sneha Kulkarni", extracted[1].name)
        assertEquals("+919822334455", extracted[1].phone)
        assertEquals("+919765432109", extracted[2].phone)
    }

    @Test
    fun `vcfContactParser reads vCard 3 and 4 contacts with unfolding and extra org`() {
        val vcfLines = listOf(
            "BEGIN:VCARD",
            "VERSION:3.0",
            "FN:Amit Deshmukh",
            "ORG:Deshmukh Traders;Pune",
            "TEL;TYPE=CELL:+91 97654 32109",
            "TEL;TYPE=WORK:123",
            "END:VCARD",
            "BEGIN:VCARD",
            "VERSION:4.0",
            "N:Kulkarni;Priya;;;",
            "TEL;VALUE=URI:+919811223344",
            "END:VCARD"
        )
        val parsed = VcfContactParser.parseLines("group.vcf", vcfLines)
        assertEquals(2, parsed.rows.size)
        assertEquals(1, parsed.skippedInvalid)
        assertEquals("Amit Deshmukh", parsed.rows[0].name)
        assertEquals("+919765432109", parsed.rows[0].phone)
        assertEquals("Deshmukh Traders", parsed.rows[0].extraFields["company"])
        assertEquals("Priya Kulkarni", parsed.rows[1].name)
        assertEquals("+919811223344", parsed.rows[1].phone)
    }

    @Test
    fun `whatsappLauncher normalizes 10-digit Indian numbers and encodes spaces as percent20`() {
        assertEquals("919209527081", WhatsAppLauncher.normalizePhoneForWhatsApp("9209527081", "+91"))
        assertEquals("919209527081", WhatsAppLauncher.normalizePhoneForWhatsApp("+91 92095 27081", "+91"))
        assertEquals("Namaskar%20Rahul%20ji", WhatsAppLauncher.encodeMessage("Namaskar Rahul ji"))
    }

    @Test
    fun `computeRemainingSeconds uses wall clock and never drifts negative`() {
        assertEquals(0, AntiSpamPolicy.computeRemainingSeconds(targetMillis = 10_000L, nowMillis = 10_000L))
        assertEquals(0, AntiSpamPolicy.computeRemainingSeconds(targetMillis = 10_000L, nowMillis = 15_000L))
        assertEquals(1, AntiSpamPolicy.computeRemainingSeconds(targetMillis = 10_001L, nowMillis = 10_000L))
        assertEquals(15, AntiSpamPolicy.computeRemainingSeconds(targetMillis = 25_000L, nowMillis = 10_000L))
        assertEquals(12, AntiSpamPolicy.computeRemainingSeconds(targetMillis = 22_000L, nowMillis = 10_400L))
        assertEquals("1m 5s", AntiSpamPolicy.formatDuration(65))
        assertEquals("18s", AntiSpamPolicy.formatDuration(18))
    }

    @Test
    fun `formatTime and computeBatchLimit slice Night Schedule batches accurately`() {
        assertEquals("10:00 AM", AntiSpamPolicy.formatTime(10, 0))
        assertEquals("12:05 AM", AntiSpamPolicy.formatTime(0, 5))
        assertEquals("3:30 PM", AntiSpamPolicy.formatTime(15, 30))

        assertEquals(50, AntiSpamPolicy.computeBatchLimit(pendingCount = 200, dailyLimit = 50, sentToday = 0))
        assertEquals(5, AntiSpamPolicy.computeBatchLimit(pendingCount = 200, dailyLimit = 50, sentToday = 45))
        assertEquals(0, AntiSpamPolicy.computeBatchLimit(pendingCount = 200, dailyLimit = 50, sentToday = 50))
        assertEquals(12, AntiSpamPolicy.computeBatchLimit(pendingCount = 12, dailyLimit = 50, sentToday = 0))
    }

    @Test
    fun `phoneContactsLoader matches WhatsApp JID digits per number and falls back to contactId`() {
        assertEquals(
            "919876543210",
            com.example.util.PhoneContactsLoader.extractDigitsFromJid("919876543210@s.whatsapp.net")
        )
        assertEquals(
            "919876543210",
            com.example.util.PhoneContactsLoader.extractDigitsFromJid("Message +91 98765 43210")
        )
        assertEquals("", com.example.util.PhoneContactsLoader.extractDigitsFromJid("123"))

        // Contact 1 has a synced WA JID for 9876543210, so landline 02025551234 should NOT match
        assertTrue(
            com.example.util.PhoneContactsLoader.isWhatsAppNumberMatch(
                rawPhone = "9876543210",
                contactId = 1L,
                waPhoneKeysForContact = setOf("9876543210"),
                allWaPhoneKeys = setOf("9876543210"),
                waContactIds = setOf(1L, 2L)
            )
        )
        assertFalse(
            com.example.util.PhoneContactsLoader.isWhatsAppNumberMatch(
                rawPhone = "02025551234",
                contactId = 1L,
                waPhoneKeysForContact = setOf("9876543210"),
                allWaPhoneKeys = setOf("9876543210"),
                waContactIds = setOf(1L, 2L)
            )
        )
        // Contact 2 has a WA profile row with no JID digits, so fall back to contactId
        assertTrue(
            com.example.util.PhoneContactsLoader.isWhatsAppNumberMatch(
                rawPhone = "+91 98223 34455",
                contactId = 2L,
                waPhoneKeysForContact = emptySet(),
                allWaPhoneKeys = setOf("9876543210"),
                waContactIds = setOf(1L, 2L)
            )
        )
        assertFalse(
            com.example.util.PhoneContactsLoader.isWhatsAppNumberMatch(
                rawPhone = "9765432109",
                contactId = 3L,
                waPhoneKeysForContact = emptySet(),
                allWaPhoneKeys = setOf("9876543210"),
                waContactIds = setOf(1L, 2L)
            )
        )
    }

    private fun buildMinimalXlsx(): ByteArray {
        val sharedStrings = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="10" uniqueCount="10">
              <si><t>Name</t></si>
              <si><t>Phone</t></si>
              <si><t>City</t></si>
              <si><t>Notes</t></si>
              <si><t>Rahul Patil</t></si>
              <si><t>Pune</t></si>
              <si><t>VIP</t></si>
              <si><t>Sneha Kulkarni</t></si>
              <si><t>+919822334455</t></si>
              <si><t>Mumbai</t></si>
            </sst>
        """.trimIndent()

        val sheet1 = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="B1" t="s"><v>1</v></c>
                  <c r="C1" t="s"><v>2</v></c>
                  <c r="D1" t="s"><v>3</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="s"><v>4</v></c>
                  <c r="B2"><v>9.87654321E9</v></c>
                  <c r="C2" t="s"><v>5</v></c>
                  <c r="D2" t="s"><v>6</v></c>
                </row>
                <row r="3">
                  <c r="A3" t="s"><v>7</v></c>
                  <c r="B3" t="s"><v>8</v></c>
                  <c r="C3" t="s"><v>9</v></c>
                </row>
                <row r="4">
                  <c r="A4" t="inlineStr"><is><t>Invalid Contact</t></is></c>
                  <c r="B4"><v>12345</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(sharedStrings.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(sheet1.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return baos.toByteArray()
    }
}
