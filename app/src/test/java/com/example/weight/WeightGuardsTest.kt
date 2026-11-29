package com.example.weight

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class WeightGuardsTest {

    private val forbiddenLiteralPattern =
        Regex("""\bText\("|(?<![A-Za-z0-9_])contentDescription\s*=\s*""" + "\"")

    private val testMethodPattern =
        Regex("""@Test\b[\s\S]*?fun\s+(?:`([^`]+)`|([A-Za-z0-9_]+))\s*\(""")

    @Test
    fun `weight screens have zero hardcoded text`() {
        val root = resolveProjectRoot()
        val weightMainDir = File(root, "app/src/main/java/com/example/weight")
        assertTrue(weightMainDir.isDirectory)

        val violations = mutableListOf<String>()
        weightMainDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                file.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("//") && !trimmed.startsWith("*") &&
                        forbiddenLiteralPattern.containsMatchIn(line)
                    ) {
                        violations.add("${file.name}:${idx + 1}: $trimmed")
                    }
                }
            }

        if (violations.isNotEmpty()) {
            fail("Hardcoded UI strings found:\n" + violations.joinToString("\n"))
        }
    }

    @Test
    fun `new weight test names obey length limits`() {
        val root = resolveProjectRoot()
        val weightTestDir = File(root, "app/src/test/java/com/example/weight")
        assertTrue(weightTestDir.isDirectory)

        val violations = mutableListOf<String>()
        val testFiles = weightTestDir.walkTopDown()
            .filter { it.isFile && it.name.endsWith("Test.kt") }
            .toList()
        assertTrue(testFiles.isNotEmpty())

        for (file in testFiles) {
            val className = file.nameWithoutExtension
            if (className.length > 30) {
                violations.add("Class name > 30 chars (${className.length}): $className")
            }
            val content = file.readText(Charsets.UTF_8)
            for (match in testMethodPattern.findAll(content)) {
                val methodName = match.groupValues[1].ifEmpty { match.groupValues[2] }
                if (methodName.length > 50) {
                    violations.add("$className: method > 50 chars (${methodName.length}): $methodName")
                }
            }
        }

        if (violations.isNotEmpty()) {
            fail("Test naming length violations:\n" + violations.joinToString("\n"))
        }
    }

    private fun resolveProjectRoot(): File {
        var cur: File? = File(System.getProperty("user.dir") ?: ".")
        while (cur != null) {
            if (File(cur, "app/src/main/java").isDirectory) return cur
            cur = cur.parentFile
        }
        return File(System.getProperty("user.dir") ?: ".")
    }
}
