/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Ported from Hushfacebook's PatcherMathTest (https://github.com/SysAdminDoc/Hushfacebook, 16e3b7cc1).
 */
package app.morphe.patches.tiktok.shared

import app.morphe.patches.tiktok.misc.theme.ACCENT_CUSTOM_COLORS
import app.morphe.patches.tiktok.misc.theme.ACCENT_CUSTOM_HUE_STEP
import app.morphe.patches.tiktok.misc.theme.ACCENT_CUSTOM_LUMINANCE
import app.morphe.patches.tiktok.misc.theme.Hsl
import app.morphe.patches.tiktok.misc.theme.relativeLuminance
import app.morphe.patches.tiktok.misc.theme.rgb
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PatcherMath gives what java.lang.Math gives on a JVM that gets it right, over the ranges the accent
 * and reaction color code feeds it.
 */
class PatcherMathTest {
    private fun assertClose(what: String, expected: Double, actual: Double, relative: Double = 1e-14) {
        val error = Math.abs(expected - actual)
        assertTrue("$what: $actual, Math gives $expected", error <= relative * Math.max(1.0, Math.abs(expected)))
    }

    @Test
    fun `pow matches Math pow on the sRGB transfer curve`() {
        for (channel in 0..255) {
            val base = (channel / 255.0 + 0.055) / 1.055
            assertClose("pow($base, 2.4)", Math.pow(base, 2.4), PatcherMath.pow(base, 2.4))
        }
    }

    @Test
    fun `pow refuses a base it can't take`() {
        for (base in listOf(0.0, -0.5)) {
            val refused = runCatching { PatcherMath.pow(base, 2.4) }.exceptionOrNull()
            assertTrue("pow($base) answered", refused is IllegalArgumentException)
        }
    }

    /** AccentPick's luminance as it was before PatcherMath, on Math.pow. */
    private fun referenceLuminance(rgb: Int): Double {
        fun linear(channel: Int): Double {
            val value = channel / 255.0
            return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(rgb shr 16 and 0xff) + 0.7152 * linear(rgb shr 8 and 0xff) + 0.0722 * linear(rgb and 0xff)
    }

    @Test
    fun `relative luminance matches the Math pow version for every gray and primary`() {
        for (level in 0..255) {
            for (rgb in listOf(level * 0x010101, level shl 16, level shl 8, level)) {
                assertClose("luminance(#%06X)".format(rgb), referenceLuminance(rgb), relativeLuminance(rgb))
            }
        }
    }

    @Test
    fun `the Custom accent colors land where they did with Math pow`() {
        fun reference(hue: Double, saturation: Double, luminance: Double): String {
            var low = 0.0
            var high = 1.0
            repeat(40) {
                val middle = (low + high) / 2
                if (referenceLuminance(rgb(Hsl(hue, saturation, middle))) < luminance) low = middle else high = middle
            }
            return "#" + String.format(Locale.ROOT, "%06X", rgb(Hsl(hue, saturation, (low + high) / 2)))
        }
        val expected = (0 until 360 step ACCENT_CUSTOM_HUE_STEP).flatMap { hue ->
            ACCENT_CUSTOM_LUMINANCE.map { reference(hue.toDouble(), 0.85, it) }
        } + ACCENT_CUSTOM_LUMINANCE.map { reference(0.0, 0.0, it) }
        assertEquals(expected, ACCENT_CUSTOM_COLORS)
    }

    @Test
    fun `abs matches Math abs`() {
        for (x in listOf(-3.7, -0.0, 0.0, 1e-300, -1e300, 2.5)) {
            assertEquals("abs($x)", Math.abs(x), PatcherMath.abs(x), 0.0)
        }
    }

    @Test
    fun `isFinite matches Double isFinite`() {
        val values = listOf(
            0.0, -0.0, 1.5, -2e300, Double.MAX_VALUE, -Double.MAX_VALUE, Double.MIN_VALUE,
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
            Float.POSITIVE_INFINITY.toDouble(), Float.NaN.toDouble(), Float.MAX_VALUE.toDouble(),
        )
        for (x in values) {
            assertEquals("isFinite($x)", java.lang.Double.isFinite(x), PatcherMath.isFinite(x))
        }
    }

    @Test
    fun `fixed prints as the old format strings did`() {
        for (alpha in 0..255) {
            val value = alpha / 255.0
            assertEquals("alpha $alpha", "%.4f".format(Locale.ROOT, value), PatcherMath.fixed(value, 4))
        }
        for (bytes in listOf(0L, 1L, 5_242_880L, 123_456_789L, 9_999_999_999L)) {
            val mebibytes = bytes.toDouble() / (1024.0 * 1024.0)
            assertEquals("$bytes bytes", String.format(Locale.US, "%.2f", mebibytes), PatcherMath.fixed(mebibytes, 2))
        }
    }
}
