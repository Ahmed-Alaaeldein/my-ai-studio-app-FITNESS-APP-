package com.example.workouts.domain

/**
 * Pure SVG path string normalizer that separates compact elliptical arc (`A`/`a`) flag tokens
 * from adjacent flags and following numeric coordinates so Compose's `PathParser` cannot
 * misread glued sequences such as `a910.025 910.025 0 0136.94-.25`.
 *
 * Non-arc commands and paths containing no `A`/`a` commands are returned unchanged.
 */
object SvgArcNormalizer {

    fun normalizeArcFlags(pathData: String): String {
        if (pathData.indexOf('a') == -1 && pathData.indexOf('A') == -1) {
            return pathData
        }

        val out = StringBuilder(pathData.length + 16)
        val len = pathData.length
        var i = 0

        while (i < len) {
            val ch = pathData[i]
            if (ch == 'a' || ch == 'A') {
                out.append(ch)
                i++
                // Preserve a single leading space if the original path had whitespace after A/a
                val hadLeadingSpace = i < len && pathData[i].isWhitespace()
                val afterCmdPos = skipSeparators(pathData, i)
                if (hadLeadingSpace && afterCmdPos < len && !isCommandLetter(pathData[afterCmdPos])) {
                    out.append(' ')
                }
                i = afterCmdPos

                var tupleCount = 0
                while (i < len && !isCommandLetter(pathData[i])) {
                    val tupleStart = i
                    val rx = readNumber(pathData, i) ?: break
                    i = skipSeparators(pathData, rx.nextIndex)
                    val ry = readNumber(pathData, i) ?: break
                    i = skipSeparators(pathData, ry.nextIndex)
                    val xAxisRotation = readNumber(pathData, i) ?: break
                    i = skipSeparators(pathData, xAxisRotation.nextIndex)
                    val largeArcFlag = readFlag(pathData, i) ?: break
                    i = skipSeparators(pathData, largeArcFlag.nextIndex)
                    val sweepFlag = readFlag(pathData, i) ?: break
                    i = skipSeparators(pathData, sweepFlag.nextIndex)
                    val x = readNumber(pathData, i) ?: break
                    i = skipSeparators(pathData, x.nextIndex)
                    val y = readNumber(pathData, i) ?: break
                    val afterY = y.nextIndex
                    i = skipSeparators(pathData, afterY)

                    if (tupleCount > 0) {
                        out.append(' ')
                    }
                    out.append(rx.text).append(' ')
                        .append(ry.text).append(' ')
                        .append(xAxisRotation.text).append(' ')
                        .append(largeArcFlag.text).append(' ')
                        .append(sweepFlag.text).append(' ')
                        .append(x.text).append(' ')
                        .append(y.text)
                    tupleCount++

                    if (i < len && isCommandLetter(pathData[i]) && i > afterY && pathData[i - 1].isWhitespace()) {
                        out.append(' ')
                    }

                    // Safety progress check
                    if (i <= tupleStart) break
                }

                // If anything unparsed remains before the next command letter (malformed arc),
                // copy it verbatim rather than dropping data.
                if (i < len && !isCommandLetter(pathData[i])) {
                    val nextCmd = findNextCommand(pathData, i)
                    if (tupleCount > 0) out.append(' ')
                    out.append(pathData, i, nextCmd)
                    i = nextCmd
                }
            } else {
                // Copy non-arc command / chunk verbatim up to the next A/a command
                val start = i
                i++
                while (i < len && pathData[i] != 'a' && pathData[i] != 'A') {
                    i++
                }
                out.append(pathData, start, i)
            }
        }

        return out.toString()
    }

    private data class Token(val text: String, val nextIndex: Int)

    private fun readFlag(s: String, start: Int): Token? {
        if (start >= s.length) return null
        val c = s[start]
        return if (c == '0' || c == '1') {
            Token(c.toString(), start + 1)
        } else {
            null
        }
    }

    private fun readNumber(s: String, start: Int): Token? {
        val len = s.length
        var i = start
        if (i >= len) return null

        if (s[i] == '+' || s[i] == '-') {
            i++
        }

        var hasDigits = false
        while (i < len && s[i] in '0'..'9') {
            hasDigits = true
            i++
        }
        if (i < len && s[i] == '.') {
            i++
            while (i < len && s[i] in '0'..'9') {
                hasDigits = true
                i++
            }
        }
        if (!hasDigits) return null

        // Optional scientific exponent: e/E [+-]? digits
        if (i < len && (s[i] == 'e' || s[i] == 'E')) {
            val expStart = i
            i++
            if (i < len && (s[i] == '+' || s[i] == '-')) {
                i++
            }
            var hasExpDigits = false
            while (i < len && s[i] in '0'..'9') {
                hasExpDigits = true
                i++
            }
            if (!hasExpDigits) {
                // Roll back if 'e'/'E' was not followed by exponent digits
                i = expStart
            }
        }

        return Token(s.substring(start, i), i)
    }

    private fun skipSeparators(s: String, start: Int): Int {
        var i = start
        while (i < s.length && (s[i].isWhitespace() || s[i] == ',')) {
            i++
        }
        return i
    }

    private fun isCommandLetter(c: Char): Boolean {
        return when (c) {
            'M', 'm', 'L', 'l', 'H', 'h', 'V', 'v',
            'C', 'c', 'S', 's', 'Q', 'q', 'T', 't',
            'A', 'a', 'Z', 'z' -> true
            else -> false
        }
    }

    private fun findNextCommand(s: String, start: Int): Int {
        var i = start
        while (i < s.length && !isCommandLetter(s[i])) {
            i++
        }
        return i
    }
}
