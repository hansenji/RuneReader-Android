package dev.vikingsen.runereader.feature.reader.impl

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarginCropDetectorTest {

    private val white = 0xFFFFFFFF.toInt()
    private val cream = 0xFFF7F4EC.toInt()
    private val black = 0xFF000000.toInt()
    private val artwork = 0xFF224488.toInt()

    @Test
    fun `detects white margins around centered artwork`() {
        val w = 400
        val h = 600
        val bounds = MarginCropDetector.detectBounds(w, h) { x, y ->
            if (x in 50 until 350 && y in 60 until 540) artwork else white
        }

        assertNotNull(bounds)
        bounds!!
        assertTrue("left=${bounds.left}", bounds.left in 40..50)
        assertTrue("top=${bounds.top}", bounds.top in 50..60)
        assertTrue("right=${bounds.right}", bounds.right in 350..360)
        assertTrue("bottom=${bounds.bottom}", bounds.bottom in 540..550)
    }

    @Test
    fun `detects black letterbox margins around bright artwork`() {
        val w = 400
        val h = 600
        val bounds = MarginCropDetector.detectBounds(w, h) { x, y ->
            if (x in 40 until 360 && y in 80 until 520) white else black
        }

        assertNotNull(bounds)
        bounds!!
        assertTrue(bounds.left in 30..40)
        assertTrue(bounds.top in 70..80)
        assertTrue(bounds.right in 360..370)
        assertTrue(bounds.bottom in 520..530)
    }

    @Test
    fun `tolerates slight off-white scanner variance and isolated dust speck`() {
        val w = 400
        val h = 600
        val bounds = MarginCropDetector.detectBounds(w, h) { x, y ->
            when {
                x == 10 && y == 10 -> black // isolated dust speck
                x in 60 until 340 && y in 70 until 530 -> artwork
                (x + y) % 2 == 0 -> white
                else -> cream
            }
        }

        assertNotNull(bounds)
        bounds!!
        assertTrue(bounds.left in 50..60)
        assertTrue(bounds.top in 60..70)
    }

    @Test
    fun `returns null for full-bleed artwork with no uniform border`() {
        val w = 400
        val h = 600
        val bounds = MarginCropDetector.detectBounds(w, h) { x, y ->
            val r = (x * 255 / w) and 0xFF
            val g = (y * 255 / h) and 0xFF
            val b = ((x + y) * 127 / (w + h)) and 0xFF
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        assertNull(bounds)
    }

    @Test
    fun `returns null for completely blank page to avoid over-cropping`() {
        val bounds = MarginCropDetector.detectBounds(400, 600) { _, _ -> white }
        assertNull(bounds)
    }

    @Test
    fun `returns null for tiny images`() {
        val bounds = MarginCropDetector.detectBounds(32, 32) { x, y ->
            if (x in 10..20 && y in 10..20) artwork else white
        }
        assertNull(bounds)
    }

    @Test
    fun `returns null when margin is negligible`() {
        val w = 400
        val h = 600
        val bounds = MarginCropDetector.detectBounds(w, h) { x, y ->
            if (x in 2 until 398 && y in 2 until 598) artwork else white
        }
        assertNull(bounds)
    }
}
