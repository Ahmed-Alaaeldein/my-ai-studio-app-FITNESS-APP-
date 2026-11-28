package com.example.export.domain

import java.io.BufferedWriter
import java.io.Closeable
import java.io.Flushable
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.StandardCharsets

/**
 * Pure RFC 4180 CSV writer that emits a single UTF-8 BOM at byte offset 0,
 * comma-delimited fields, CRLF (\r\n) line endings, and Locale-independent
 * ASCII numeric cells with '.' as the decimal separator.
 */
class CsvWriter(
    private val outputStream: OutputStream
) : Closeable, Flushable {

    private var bomWritten = false
    private val writer: BufferedWriter by lazy {
        writeBomIfNeeded()
        BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
    }

    private fun writeBomIfNeeded() {
        if (!bomWritten) {
            outputStream.write(UTF8_BOM)
            bomWritten = true
        }
    }

    fun writeHeader(columns: List<String>) {
        writeRow(columns)
    }

    fun writeRow(cells: List<String>) {
        val w = writer
        for (i in cells.indices) {
            if (i > 0) {
                w.write(",")
            }
            w.write(escapeField(cells[i]))
        }
        w.write(CRLF)
    }

    override fun flush() {
        writer.flush()
    }

    override fun close() {
        writer.flush()
        writer.close()
    }

    companion object {
        val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        private const val CRLF = "\r\n"

        fun escapeField(value: String): String {
            val needsQuoting = value.any { ch ->
                ch == ',' || ch == '"' || ch == '\r' || ch == '\n'
            }
            if (!needsQuoting) return value

            val sb = StringBuilder(value.length + 4)
            sb.append('"')
            for (ch in value) {
                if (ch == '"') {
                    sb.append("\"\"")
                } else {
                    sb.append(ch)
                }
            }
            sb.append('"')
            return sb.toString()
        }

        fun formatDouble(value: Double?): String {
            if (value == null || value.isNaN() || value.isInfinite()) return ""
            val normalized = if (value == 0.0) 0.0 else value
            val scaled = BigDecimal.valueOf(normalized)
                .setScale(6, RoundingMode.HALF_UP)
                .stripTrailingZeros()
            return if (scaled.compareTo(BigDecimal.ZERO) == 0) {
                "0"
            } else {
                scaled.toPlainString()
            }
        }

        fun formatInt(value: Int?): String {
            return value?.toString() ?: ""
        }
    }
}
