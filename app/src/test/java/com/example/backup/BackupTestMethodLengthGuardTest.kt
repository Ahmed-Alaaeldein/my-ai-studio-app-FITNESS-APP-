package com.example.backup

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Pure-JVM guard ensuring all `@Test` method names under `app/src/test/java/com/example/backup/`
 * stay at or below 60 characters so Robolectric temp directories
 * (`C:\Users\<user>\AppData\Local\Temp\robolectric-<Class>_<method>...`) + engine scratch paths
 * never exceed the Windows 260-character `MAX_PATH` limit in native SQLite (`SQLITE_CANTOPEN` 14).
 */
class BackupTestMethodLengthGuardTest {

    private val maxMethodNameLength = 60

    @Test
    fun `backup test method names stay within 60 chars`() {
        val backupTestDir = resolveBackupTestDir()
        assertTrue(
            "Could not locate app/src/test/java/com/example/backup from user.dir=${System.getProperty("user.dir")}",
            backupTestDir.isDirectory
        )

        val ktFiles = backupTestDir
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.name }
            .toList()
        assertTrue("Expected backup test files under ${backupTestDir.absolutePath}", ktFiles.isNotEmpty())

        val testMethodPattern = Regex(
            """@Test(?:\s*\([^)]*\))?(?:\s+@\w+(?:\s*\([^)]*\))?)*\s+(?:suspend\s+)?fun\s+(?:`([^`]+)`|([A-Za-z0-9_]+))\s*\("""
        )

        val violations = mutableListOf<String>()
        var totalMethods = 0
        for (file in ktFiles) {
            val content = file.readText(Charsets.UTF_8)
            testMethodPattern.findAll(content).forEach { match ->
                totalMethods++
                val methodName = match.groupValues[1].ifEmpty { match.groupValues[2] }
                if (methodName.length > maxMethodNameLength) {
                    val line = content.substring(0, match.range.first).count { it == '\n' } + 1
                    violations.add("${file.name}:$line `$methodName` (${methodName.length} chars > $maxMethodNameLength)")
                }
            }
        }

        assertTrue("Guard scanned zero @Test methods in ${backupTestDir.absolutePath}", totalMethods > 0)
        if (violations.isNotEmpty()) {
            fail(
                "Backup @Test method name(s) exceed $maxMethodNameLength chars. Robolectric names its temp dir " +
                    "`robolectric-<ClassName>_<methodName><digits>`, which triggers Windows 260-character MAX_PATH " +
                    "native SQLite failures (SQLITE_CANTOPEN code 14) on nested scratch/WAL paths:\n" +
                    violations.joinToString("\n")
            )
        }
    }

    private fun resolveBackupTestDir(): File {
        var cur: File? = File(System.getProperty("user.dir") ?: ".")
        while (cur != null) {
            val candidate = File(cur, "app/src/test/java/com/example/backup")
            if (candidate.isDirectory) return candidate
            cur = cur.parentFile
        }
        return File(System.getProperty("user.dir") ?: ".", "app/src/test/java/com/example/backup")
    }
}
