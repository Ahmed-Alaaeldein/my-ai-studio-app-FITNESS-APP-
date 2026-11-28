package com.example.export.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import java.util.TimeZone

class CsvWriterTest {

    @Test
    fun `writes single UTF-8 BOM, CRLF line endings, RFC 4180 quoting, and Arabic text`() {
        val baos = ByteArrayOutputStream()
        CsvWriter(baos).use { writer ->
            writer.writeHeader(listOf("date", "food_name", "notes"))
            writer.writeRow(listOf("2026-03-01", "صدر دجاج مشوي", "Café \"special\", row 1"))
            writer.writeRow(listOf("2026-03-02", "Line1\nLine2", "Plain"))
        }

        val bytes = baos.toByteArray()
        assertArrayEquals(
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()),
            bytes.copyOfRange(0, 3)
        )

        val text = String(bytes.copyOfRange(3, bytes.size), StandardCharsets.UTF_8)
        assertEquals(
            "date,food_name,notes\r\n" +
                "2026-03-01,صدر دجاج مشوي,\"Café \"\"special\"\", row 1\"\r\n" +
                "2026-03-02,\"Line1\nLine2\",Plain\r\n",
            text
        )
        // Ensure BOM was emitted only once
        assertEquals(0, text.count { it == '\uFEFF' })
    }

    @Test
    fun `formatDouble uses ASCII digits and dot separator regardless of default Locale`() {
        val originalLocale = Locale.getDefault()
        try {
            for (locale in listOf(Locale.GERMANY, Locale.forLanguageTag("ar-EG"))) {
                Locale.setDefault(locale)
                assertEquals("1234.567", CsvWriter.formatDouble(1234.567))
                assertEquals("0", CsvWriter.formatDouble(-0.0))
                assertEquals("0", CsvWriter.formatDouble(0.0))
                assertEquals("", CsvWriter.formatDouble(Double.NaN))
                assertEquals("", CsvWriter.formatDouble(Double.POSITIVE_INFINITY))
                assertEquals("", CsvWriter.formatDouble(Double.NEGATIVE_INFINITY))
                assertEquals("", CsvWriter.formatDouble(null))
                assertEquals("42", CsvWriter.formatInt(42))
                assertEquals("", CsvWriter.formatInt(null))
            }
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `utcMillisToLocalDate preserves exact UTC calendar day under negative and positive time zones`() {
        val originalTz = TimeZone.getDefault()
        try {
            val expectedDate = LocalDate.of(2026, 3, 15)
            val utcMidnightMillis = expectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            assertEquals(expectedDate, utcMillisToLocalDate(utcMidnightMillis))

            TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"))
            assertEquals(expectedDate, utcMillisToLocalDate(utcMidnightMillis))
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }
}
