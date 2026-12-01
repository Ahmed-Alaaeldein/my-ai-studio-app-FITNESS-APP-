package com.example.ui

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure JVM test verifying that:
 * (a) Unquoted string resource values do not have leading or trailing whitespace that would be trimmed.
 * (b) Strings containing "%%" without positional arguments (%1$ etc.) are marked formatted="false".
 */
class ResourceWhitespaceTest {

    @Test
    fun `check string resources whitespace and formatting`() {
        val targetFile = resolveStringsXml()
        assertTrue(
            "Could not locate app/src/main/res/values/strings.xml from user.dir=${System.getProperty("user.dir")}",
            targetFile.isFile
        )

        val document = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(targetFile)
        val stringNodes = document.getElementsByTagName("string")
        assertTrue("Expected at least one <string> element", stringNodes.length > 0)

        val positionalArgPattern = Regex("""%\d+\$""")
        val whitespaceViolations = mutableListOf<String>()
        val formattingViolations = mutableListOf<String>()

        for (i in 0 until stringNodes.length) {
            val element = stringNodes.item(i) as? Element ?: continue
            val name = element.getAttribute("name")
            val formattedAttr = element.getAttribute("formatted")
            val value = element.textContent ?: ""

            val hasDoublePercent = value.contains("%%")
            val hasPositionalArg = positionalArgPattern.containsMatchIn(value)
            if (hasDoublePercent && !hasPositionalArg && formattedAttr != "false") {
                formattingViolations.add("String '$name' contains %% without positional arg and lacks formatted=\"false\"")
            }

            val isQuoted = value.length >= 2 && value.startsWith("\"") && value.endsWith("\"")
            if (!isQuoted && value.isNotEmpty() && (value.first().isWhitespace() || value.last().isWhitespace())) {
                whitespaceViolations.add("Unquoted string '$name' has leading/trailing whitespace: '$value'")
            }
        }

        val errors = mutableListOf<String>()
        if (whitespaceViolations.isNotEmpty()) {
            errors.add("Whitespace violations (must be quoted):\n" + whitespaceViolations.joinToString("\n"))
        }
        if (formattingViolations.isNotEmpty()) {
            errors.add("Formatting violations (missing formatted=\"false\"):\n" + formattingViolations.joinToString("\n"))
        }
        if (errors.isNotEmpty()) {
            fail(errors.joinToString("\n\n"))
        }
    }

    private fun resolveStringsXml(): File {
        val userDir = File(System.getProperty("user.dir") ?: ".")
        val candidates = listOf(
            File(userDir, "app/src/main/res/values/strings.xml"),
            File(userDir, "src/main/res/values/strings.xml"),
            File(userDir.parentFile ?: userDir, "app/src/main/res/values/strings.xml")
        )
        return candidates.firstOrNull { it.isFile }
            ?: File(userDir, "app/src/main/res/values/strings.xml")
    }
}
