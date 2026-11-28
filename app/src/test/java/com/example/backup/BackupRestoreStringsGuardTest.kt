package com.example.backup

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Guard test verifying zero single-line OR multi-line hardcoded UI string literals exist in
 * Backup & Restore UI files and modified SettingsScreen UI code, and that all referenced
 * R.string.* keys are declared in res/values/strings.xml.
 */
class BackupRestoreStringsGuardTest {

    private val multilineUiLiteralPattern = Regex(
        """(?s)(?:\bText\s*\(\s*(?:text\s*=\s*)?"|contentDescription\s*=\s*")"""
    )

    @Test
    fun `backup ui and modified settings screen contain zero single-line or multi-line hardcoded string literals`() {
        val root = resolveProjectRoot()
        val backupUiDir = File(root, "app/src/main/java/com/example/backup")
        val backupKtFiles = backupUiDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue(backupKtFiles.isNotEmpty())

        val singleLinePattern = Regex("""\bText\("|(?<![A-Za-z0-9_])contentDescription\s*=\s*""" + "\"")
        backupKtFiles.forEach { file ->
            val content = stripComments(file.readText(Charsets.UTF_8))
            val multiMatch = multilineUiLiteralPattern.find(content)
            if (multiMatch != null) {
                val line = content.substring(0, multiMatch.range.first).count { it == '\n' } + 1
                fail("Hardcoded UI string literal in ${file.name}:$line near '${multiMatch.value.take(40)}'")
            }
            val singleMatch = singleLinePattern.find(content)
            if (singleMatch != null) {
                val line = content.substring(0, singleMatch.range.first).count { it == '\n' } + 1
                fail("Hardcoded single-line UI string literal in ${file.name}:$line near '${singleMatch.value}'")
            }
        }

        // Verify the newly added SettingsScreen backup row and MainScreen contain no hardcoded literals
        val settingsFile = File(root, "app/src/main/java/com/example/settings/ui/SettingsScreen.kt")
        val settingsText = settingsFile.readText(Charsets.UTF_8)
        val backupRowIdx = settingsText.indexOf("settings_row_backup_restore")
        assertTrue("Expected settings_row_backup_restore in SettingsScreen.kt", backupRowIdx >= 0)
        val settingsDataSlice = settingsText.substring(backupRowIdx, (backupRowIdx + 2200).coerceAtMost(settingsText.length))
        val settingsMatch = multilineUiLiteralPattern.find(stripComments(settingsDataSlice))
        if (settingsMatch != null) {
            fail("Hardcoded UI string literal in SettingsScreen backup row near '${settingsMatch.value.take(40)}'")
        }

        val mainScreenFile = File(root, "app/src/main/java/com/example/ui/MainScreen.kt")
        val mainContent = stripComments(mainScreenFile.readText(Charsets.UTF_8))
        val mainMatch = multilineUiLiteralPattern.find(mainContent)
        if (mainMatch != null) {
            val line = mainContent.substring(0, mainMatch.range.first).count { it == '\n' } + 1
            fail("Hardcoded UI string literal in MainScreen.kt:$line near '${mainMatch.value.take(40)}'")
        }
    }

    @Test
    fun `all R string keys referenced in backup package exist in strings xml`() {
        val root = resolveProjectRoot()
        val stringsXml = File(root, "app/src/main/res/values/strings.xml")
        assertTrue(stringsXml.isFile)
        val xmlContent = stringsXml.readText(Charsets.UTF_8)
        val declaredNames = Regex("""<string\s+name="([^"]+)"""")
            .findAll(xmlContent)
            .map { it.groupValues[1] }
            .toSet()

        val backupFiles = File(root, "app/src/main/java/com/example/backup")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        val extraFiles = listOf(
            File(root, "app/src/main/java/com/example/ui/MainScreen.kt"),
            File(root, "app/src/main/java/com/example/settings/ui/SettingsScreen.kt")
        )
        val refPattern = Regex("""R\.string\.([a-zA-Z0-9_]+)""")
        val missing = mutableListOf<String>()
        for (file in backupFiles + extraFiles) {
            refPattern.findAll(file.readText(Charsets.UTF_8)).forEach { m ->
                val key = m.groupValues[1]
                if (key !in declaredNames) {
                    missing.add("${file.name}: R.string.$key")
                }
            }
        }
        if (missing.isNotEmpty()) {
            fail("Missing string resource declarations in strings.xml:\n${missing.joinToString("\n")}")
        }
    }

    private fun stripComments(source: String): String {
        val noBlock = source.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        return noBlock.lines()
            .filterNot { it.trim().startsWith("//") }
            .joinToString("\n")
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
