package com.novapixelstudios.resolve

import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.common.BitMatrix
import com.google.zxing.oned.EAN13Writer
import com.novapixelstudios.resolve.ui.Codes
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Reads codes from what a camera gives: how light every point is, with rows that are longer than the picture. */
@RunWith(RobolectricTestRunner::class)
class CodesTest {
    private val wide = 1280
    private val high = 960
    private val row = 1344

    private fun picture(dark: (Int, Int) -> Boolean): ByteArray {
        val chance = Random(3)
        return ByteArray(row * high) { i ->
            val x = i % row
            ((if (x < wide && dark(x, i / row)) 46 else 205) + chance.nextInt(-14, 14)).toByte()
        }
    }

    /** A camera gives many pictures a second, and every fourth look is the same again. */
    private fun Codes.looks(bytes: ByteArray): String? = (1..4).firstNotNullOfOrNull { read(bytes, row, wide, high) }

    @Test fun `the code it prints is the code it reads, whichever way it is held`() {
        val side = 420
        val made = Codes.write("RESOLVE-7F3K9QXD", side, Color.BLACK, Color.WHITE)
        val dots = IntArray(side * side).also { made.getPixels(it, 0, side, 0, 0, side, side) }
        val left = (wide - side) / 2
        val top = (high - side) / 2
        fun at(x: Int, y: Int) = x in 0 until side && y in 0 until side && dots[y * side + x] == Color.BLACK
        assertEquals("RESOLVE-7F3K9QXD", Codes().looks(picture { x, y -> at(x - left, y - top) }))
        assertEquals("RESOLVE-7F3K9QXD", Codes().looks(picture { x, y -> at(y - top, side - 1 - (x - left)) }))
    }

    @Test fun `the lines on a pack are read standing and lying`() {
        val lines: BitMatrix = EAN13Writer().encode("4006381333931", BarcodeFormat.EAN_13, 560, 1)
        fun at(i: Int, across: Int) = i in 0 until lines.width && across in 0 until 240 && lines[i, 0]
        assertEquals("4006381333931", Codes().looks(picture { x, y -> at(x - (wide - lines.width) / 2, y - 360) }))
        assertEquals("4006381333931", Codes().looks(picture { x, y -> at(y - (high - lines.width) / 2, x - 520) }))
    }

    @Test fun `a wall has no code on it`() {
        val codes = Codes()
        repeat(4) { assertNull(codes.looks(picture { x, y -> (x / 90 + y / 70) % 5 == 0 })) }
    }
}
