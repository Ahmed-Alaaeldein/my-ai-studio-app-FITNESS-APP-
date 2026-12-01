package com.example.recipes.data

import com.example.backup.data.BackupRestoreEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CustomDbHashesTest {

    @Test
    fun knownHashesMatchAllExportedCustomDbSchemas() {
        val schemasDir = resolveSchemasDir()
        assertTrue("Missing CustomFoodDatabase schemas directory: ${schemasDir.path}", schemasDir.isDirectory)

        val hashRegex = Regex("\"identityHash\"\\s*:\\s*\"([0-9a-f]+)\"")
        val exportedByVersion = schemasDir.listFiles { file ->
            file.isFile && file.extension == "json"
        }.orEmpty().associate { file ->
            val version = file.nameWithoutExtension.toInt()
            val text = file.readText(Charsets.UTF_8)
            val match = hashRegex.find(text)
                ?: error("Could not find identityHash in ${file.path}")
            version to match.groupValues[1]
        }

        assertTrue("Expected exported schema JSON files in ${schemasDir.path}", exportedByVersion.isNotEmpty())
        assertEquals(exportedByVersion, BackupRestoreEngine.KNOWN_CUSTOM_FOOD_DB_SCHEMA_HASHES)
    }

    private fun resolveSchemasDir(): File {
        var cur: File? = File(System.getProperty("user.dir") ?: ".")
        while (cur != null) {
            val candidate = File(cur, "app/schemas/com.example.customfoods.data.CustomFoodDatabase")
            if (candidate.isDirectory) return candidate
            val directCandidate = File(cur, "schemas/com.example.customfoods.data.CustomFoodDatabase")
            if (directCandidate.isDirectory) return directCandidate
            cur = cur.parentFile
        }
        return File("app/schemas/com.example.customfoods.data.CustomFoodDatabase")
    }
}
