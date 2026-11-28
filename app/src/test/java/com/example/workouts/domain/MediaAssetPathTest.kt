package com.example.workouts.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaAssetPathTest {

    @Test
    fun buildMediaAssetPath_standardPhotoPack() {
        val path = buildMediaAssetPath(
            packFolder = "my_pack_folder",
            mediaFolder = "images",
            file = "press_01.jpg"
        )
        assertEquals("exercises/my_pack_folder/images/press_01.jpg", path)
    }

    @Test
    fun buildMediaAssetPath_gifPack() {
        val path = buildMediaAssetPath(
            packFolder = "gifset_pack",
            mediaFolder = "gifs",
            file = "0001.gif"
        )
        assertEquals("exercises/gifset_pack/gifs/0001.gif", path)
    }

    @Test
    fun buildMediaAssetPath_preservesCaseAndTrimsSlashes() {
        val path = buildMediaAssetPath(
            packFolder = "/PhotoPackFolder/",
            mediaFolder = "/Images/",
            file = "0001_0.WebP"
        )
        assertEquals("exercises/PhotoPackFolder/Images/0001_0.WebP", path)
    }

    @Test
    fun buildMediaAssetPath_emptyMediaFolder() {
        val path = buildMediaAssetPath(
            packFolder = "pack_root",
            mediaFolder = "",
            file = "sample.png"
        )
        assertEquals("exercises/pack_root/sample.png", path)
    }
}
