package com.example.workouts.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExerciseParserTest {

    @Test
    fun parseManifest_extractsAllFields() {
        val json = """
            {
              "dataVersion": 2,
              "sourceKey": "CUSTOM_SET",
              "displayName": "Custom Set",
              "mediaType": "GIF",
              "mediaFolder": "media",
              "attributionNote": "Personal use only"
            }
        """.trimIndent()

        val manifest = ExerciseParser.parseManifest(json)
        assertEquals(2, manifest.dataVersion)
        assertEquals("CUSTOM_SET", manifest.sourceKey)
        assertEquals("Custom Set", manifest.displayName)
        assertEquals("GIF", manifest.mediaType)
        assertEquals("media", manifest.mediaFolder)
        assertEquals("Personal use only", manifest.attributionNote)
    }

    @Test
    fun parseGifsetLine_validRecord() {
        val line = """
            {"id":"0001","name":"3/4 Sit-up","bodyPart":"waist","equipment":"body weight","target":"abs","secondary":["hip flexors"],"instructions":["Lie flat on your back."],"media":"0001.gif"}
        """.trimIndent()

        val parsed = ExerciseParser.parseExerciseLine(
            line = line,
            sourceKey = "GIFSET",
            defaultMediaType = "GIF",
            mediaFolder = "media",
            mediaExists = { file -> file == "0001.gif" }
        )

        assertNotNull(parsed)
        parsed!!
        assertEquals("GIFSET", parsed.sourceKey)
        assertEquals("0001", parsed.id)
        assertEquals("3/4 Sit-up", parsed.name)
        assertEquals("body weight", parsed.equipmentRaw)
        assertEquals("waist", parsed.bodyPart)
        assertEquals(1, parsed.instructions.size)
        assertEquals("Lie flat on your back.", parsed.instructions[0])
        assertEquals("GIF", parsed.mediaType)
        assertEquals(listOf("0001.gif"), parsed.mediaFiles)

        assertEquals(2, parsed.muscles.size)
        assertEquals("abs", parsed.muscles[0].name)
        assertEquals("PRIMARY", parsed.muscles[0].role)
        assertEquals("hip flexors", parsed.muscles[1].name)
        assertEquals("SECONDARY", parsed.muscles[1].role)
    }

    @Test
    fun parsePhotosetLine_validRecord() {
        val line = """
            {"id":"p01","name":"Barbell Bench Press","category":"strength","level":"intermediate","equipment":"barbell","force":"push","mechanic":"compound","primary":["chest"],"secondary":["triceps","shoulders"],"instructions":["Lie on the bench.","Press the barbell."],"images":["p01_0.webp","p01_1.webp"]}
        """.trimIndent()

        val parsed = ExerciseParser.parseExerciseLine(
            line = line,
            sourceKey = "PHOTOSET",
            defaultMediaType = "PHOTOS",
            mediaFolder = "images",
            mediaExists = { file -> file.startsWith("p01_") }
        )

        assertNotNull(parsed)
        parsed!!
        assertEquals("PHOTOSET", parsed.sourceKey)
        assertEquals("p01", parsed.id)
        assertEquals("Barbell Bench Press", parsed.name)
        assertEquals("strength", parsed.category)
        assertEquals("intermediate", parsed.level)
        assertEquals("barbell", parsed.equipmentRaw)
        assertEquals("push", parsed.force)
        assertEquals("compound", parsed.mechanic)
        assertEquals(2, parsed.instructions.size)
        assertEquals("PHOTOS", parsed.mediaType)
        assertEquals(listOf("p01_0.webp", "p01_1.webp"), parsed.mediaFiles)

        assertEquals(3, parsed.muscles.size)
        assertEquals("chest", parsed.muscles[0].name)
        assertEquals("PRIMARY", parsed.muscles[0].role)
        assertEquals("triceps", parsed.muscles[1].name)
        assertEquals("SECONDARY", parsed.muscles[1].role)
        assertEquals("shoulders", parsed.muscles[2].name)
        assertEquals("SECONDARY", parsed.muscles[2].role)
    }

    @Test
    fun parseExerciseLine_nullFields() {
        val line = """
            {"id":"null_test","name":"Minimal Exercise","category":null,"level":null,"equipment":null,"instructions":null,"images":null}
        """.trimIndent()

        val parsed = ExerciseParser.parseExerciseLine(
            line = line,
            sourceKey = "PHOTOSET",
            defaultMediaType = "PHOTOS",
            mediaFolder = "images",
            mediaExists = { false }
        )

        assertNotNull(parsed)
        parsed!!
        assertEquals("null_test", parsed.id)
        assertEquals("Minimal Exercise", parsed.name)
        assertNull(parsed.category)
        assertNull(parsed.level)
        assertNull(parsed.equipmentRaw)
        assertEquals(0, parsed.instructions.size)
        assertEquals("NONE", parsed.mediaType)
        assertEquals(0, parsed.mediaFiles.size)
    }

    @Test
    fun parseExerciseLine_malformedLine_skippedAndCounted() {
        assertNull(
            ExerciseParser.parseExerciseLine(
                line = "not a valid json string",
                sourceKey = "SET",
                defaultMediaType = "GIF",
                mediaFolder = "media",
                mediaExists = { true }
            )
        )

        assertNull(
            ExerciseParser.parseExerciseLine(
                line = "{\"id\":\"\"}",
                sourceKey = "SET",
                defaultMediaType = "GIF",
                mediaFolder = "media",
                mediaExists = { true }
            )
        )

        assertNull(
            ExerciseParser.parseExerciseLine(
                line = "{\"id\":\"123\"}", // missing name
                sourceKey = "SET",
                defaultMediaType = "GIF",
                mediaFolder = "media",
                mediaExists = { true }
            )
        )
    }

    @Test
    fun parseExerciseLine_nameWithSlashAndDegreeSign() {
        val line = """
            {"id":"deg01","name":"45° / Incline Press","equipment":"dumbbell","target":"chest","instructions":["Push up."]}
        """.trimIndent()

        val parsed = ExerciseParser.parseExerciseLine(
            line = line,
            sourceKey = "GIFSET",
            defaultMediaType = "GIF",
            mediaFolder = "media",
            mediaExists = { false }
        )

        assertNotNull(parsed)
        parsed!!
        assertEquals("45° / Incline Press", parsed.name)
    }
}
