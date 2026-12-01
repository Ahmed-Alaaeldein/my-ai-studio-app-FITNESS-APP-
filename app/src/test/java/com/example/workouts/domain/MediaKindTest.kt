package com.example.workouts.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaKindTest {

    @Test
    fun resolveGifExtensionReturnsGifKind() {
        assertEquals(ExerciseMediaKind.GIF, resolveAnimatedMediaKind("0001.gif"))
        assertEquals(ExerciseMediaKind.GIF, resolveMediaKind("GIF", "0001.gif"))
    }

    @Test
    fun resolveWebpExtensionReturnsGifKind() {
        assertEquals(ExerciseMediaKind.GIF, resolveAnimatedMediaKind("0001.webp"))
        assertEquals(ExerciseMediaKind.GIF, resolveMediaKind("GIF", "anim.WEBP"))
    }

    @Test
    fun resolveMp4ExtensionReturnsVideoKind() {
        assertEquals(ExerciseMediaKind.VIDEO, resolveAnimatedMediaKind("0001.mp4"))
        assertEquals(ExerciseMediaKind.VIDEO, resolveMediaKind("GIF", "0001.mp4"))
    }

    @Test
    fun resolveUnknownExtensionReturnsNoneKind() {
        assertEquals(ExerciseMediaKind.NONE, resolveAnimatedMediaKind("0001.mov"))
        assertEquals(ExerciseMediaKind.NONE, resolveAnimatedMediaKind("0001.avi"))
        assertEquals(ExerciseMediaKind.NONE, resolveAnimatedMediaKind("0001"))
        assertEquals(ExerciseMediaKind.NONE, resolveAnimatedMediaKind("0001."))
    }

    @Test
    fun resolvePhotosPackReturnsPhotosKind() {
        assertEquals(ExerciseMediaKind.PHOTOS, resolveMediaKind("PHOTOS", "3_4_Sit-Up_0.webp"))
        assertEquals(ExerciseMediaKind.NONE, resolveMediaKind("PHOTOS", ""))
    }

    @Test
    fun resolveBlankOrNullReturnsNoneKind() {
        assertEquals(ExerciseMediaKind.NONE, resolveAnimatedMediaKind(null))
        assertEquals(ExerciseMediaKind.NONE, resolveAnimatedMediaKind("   "))
        assertEquals(ExerciseMediaKind.NONE, resolveMediaKind("GIF", null))
        assertEquals(ExerciseMediaKind.NONE, resolveMediaKind(null, "0001.gif"))
    }

    @Test
    fun resolveUpperCaseGifAndMp4Extensions() {
        assertEquals(ExerciseMediaKind.GIF, resolveAnimatedMediaKind("SQUAT.GIF"))
        assertEquals(ExerciseMediaKind.VIDEO, resolveAnimatedMediaKind("SQUAT.MP4"))
    }

    @Test
    fun resolveDoubleExtUsesLastExtension() {
        assertEquals(ExerciseMediaKind.VIDEO, resolveAnimatedMediaKind("a.gif.mp4"))
        assertEquals(ExerciseMediaKind.GIF, resolveAnimatedMediaKind("a.mp4.gif"))
    }

    @Test
    fun resolveLeadingDotOnlyReturnsNoneKind() {
        assertEquals(ExerciseMediaKind.NONE, resolveAnimatedMediaKind(".mp4"))
        assertEquals(ExerciseMediaKind.NONE, resolveAnimatedMediaKind("media/.mp4"))
        assertEquals(ExerciseMediaKind.NONE, resolveAnimatedMediaKind(".gif"))
    }

    @Test
    fun resolveFolderPathWithUpperMp4ReturnsVideo() {
        assertEquals(ExerciseMediaKind.VIDEO, resolveAnimatedMediaKind("media/x.MP4"))
        assertEquals(ExerciseMediaKind.GIF, resolveAnimatedMediaKind("media/x.WEBP"))
    }

    @Test
    fun resolveEmptyStringReturnsNoneKind() {
        assertEquals(ExerciseMediaKind.NONE, resolveAnimatedMediaKind(""))
        assertEquals(ExerciseMediaKind.NONE, resolveMediaKind("GIF", ""))
    }
}
