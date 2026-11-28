package com.example.ui

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Pure JVM guard test scanning `app/src/main/java` for single-line `Text("` and
 * `contentDescription = "` string literals.
 *
 * The allow-list is strictly empty: every single-line UI text or contentDescription literal must
 * live in `strings.xml`. Fails if zero source files are scanned or if any literal is detected.
 */
class SingleLineHardcodedUiStringsGuardTest {

    private val allowList: Set<String> = emptySet()

    private val forbiddenLiteralPattern = Regex("""\bText\("|(?<![A-Za-z0-9_])contentDescription\s*=\s*""" + "\"")

    @Test
    fun `single-line Text and contentDescription literals are absent from app main sources`() {
        val mainJavaDir = resolveMainJavaDir()
        assertTrue(
            "Could not locate app/src/main/java from user.dir=${System.getProperty("user.dir")}",
            mainJavaDir.isDirectory
        )

        val kotlinFiles = mainJavaDir
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .toList()

        assertTrue(
            "Guard test scanned zero Kotlin files under ${mainJavaDir.absolutePath}",
            kotlinFiles.isNotEmpty()
        )
        assertTrue("Allow-list must remain empty", allowList.isEmpty())

        val violations = mutableListOf<String>()
        for (file in kotlinFiles) {
            val relativePath = file.relativeTo(mainJavaDir).invariantSeparatorsPath
            if (relativePath in allowList) continue

            val lines = file.readLines(Charsets.UTF_8)
            lines.forEachIndexed { index, rawLine ->
                val trimmed = rawLine.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                if (forbiddenLiteralPattern.containsMatchIn(rawLine)) {
                    violations.add("app/src/main/java/$relativePath:${index + 1}: $trimmed")
                }
            }
        }

        if (violations.isNotEmpty()) {
            fail(
                "Found ${violations.size} hard-coded single-line Text(\" or contentDescription = \" " +
                    "literal(s) in app/src/main/java:\n" +
                    violations.joinToString("\n")
            )
        }
    }

    private fun resolveMainJavaDir(): File {
        val userDir = File(System.getProperty("user.dir") ?: ".")
        val candidates = listOf(
            File(userDir, "app/src/main/java"),
            File(userDir, "src/main/java"),
            File(userDir.parentFile ?: userDir, "app/src/main/java")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: File(userDir, "app/src/main/java")
    }
}
