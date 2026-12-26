package com.koryei.antenna

import com.koryei.antenna.ui.boxBlur
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlurTest {
    @Test
    fun aFlatColourStaysAsItIs() {
        val pixels = IntArray(12 * 8) { 0xFF336699.toInt() }
        boxBlur(pixels, 12, 8, radius = 3)
        assertTrue(pixels.all { it == 0xFF336699.toInt() })
    }

    @Test
    fun aDotSpreadsEvenlyAndStaysOpaque() {
        val pixels = IntArray(15 * 15) { 0xFF000000.toInt() }
        pixels[7 * 15 + 7] = 0xFFFFFFFF.toInt()
        boxBlur(pixels, 15, 15, radius = 1)
        val at = { x: Int, y: Int -> pixels[y * 15 + x] and 255 }
        assertTrue(at(7, 7) < 255 && at(7, 7) > at(8, 7) && at(8, 7) > 0)
        assertEquals(at(6, 7), at(8, 7))
        assertEquals(at(7, 6), at(7, 8))
        assertTrue(pixels.all { it ushr 24 == 255 })
    }
}
