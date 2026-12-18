package com.example.c001apk.compose.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Gainmap
import android.graphics.Matrix
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import net.mikaelzero.mojito.view.sketch.core.cache.LruBitmapPool
import net.mikaelzero.mojito.view.sketch.core.decode.ImageOrientationCorrector
import org.junit.Assert.*
import org.junit.Test

// Geometry and gainmap regression cases ported from frisk1127/c001apk-Revived, 343-26c7966a.
@SdkSuppress(minSdkVersion = 34)
class HdrImageOrientationTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val corrector = ImageOrientationCorrector()
    private val corners = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
    private val order = listOf(
        intArrayOf(0, 1, 2, 3), intArrayOf(1, 0, 3, 2), intArrayOf(3, 2, 1, 0),
        intArrayOf(2, 3, 0, 1), intArrayOf(0, 2, 1, 3), intArrayOf(2, 0, 3, 1),
        intArrayOf(3, 1, 2, 0), intArrayOf(1, 3, 0, 2),
    )

    private fun pattern(width: Int, height: Int): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until height) for (x in 0 until width) setPixel(x, y,
            corners[(if (y >= height / 2) 2 else 0) + if (x >= width / 2) 1 else 0])
    }

    private fun gainmap(): Gainmap = Gainmap(pattern(3, 2)).apply {
        setRatioMin(1f, 1.1f, 1.2f)
        setRatioMax(2f, 3f, 4f)
        setGamma(.8f, 1f, 1.2f)
        setEpsilonSdr(.001f, .002f, .003f)
        setEpsilonHdr(.004f, .005f, .006f)
        displayRatioForFullHdr = 4f
        minDisplayRatioForHdrTransition = 1.2f
    }

    private fun assertMetadata(expected: Gainmap, actual: Gainmap) {
        assertArrayEquals(expected.ratioMin, actual.ratioMin, .0001f)
        assertArrayEquals(expected.ratioMax, actual.ratioMax, .0001f)
        assertArrayEquals(expected.gamma, actual.gamma, .0001f)
        assertArrayEquals(expected.epsilonSdr, actual.epsilonSdr, .0001f)
        assertArrayEquals(expected.epsilonHdr, actual.epsilonHdr, .0001f)
        assertEquals(expected.displayRatioForFullHdr, actual.displayRatioForFullHdr, .0001f)
        assertEquals(expected.minDisplayRatioForHdrTransition, actual.minDisplayRatioForHdrTransition, .0001f)
    }

    private fun assertCorners(bitmap: Bitmap, orientation: Int) {
        val actual = intArrayOf(bitmap.getPixel(0, 0), bitmap.getPixel(bitmap.width - 1, 0),
            bitmap.getPixel(0, bitmap.height - 1), bitmap.getPixel(bitmap.width - 1, bitmap.height - 1))
        assertArrayEquals("Orientation $orientation", order[orientation - 1].map { corners[it] }.toIntArray(), actual)
    }

    @Test fun allExifOrientationsPreserveHdrAndRotateBothLayers() {
        val pool = LruBitmapPool(context, 1024 * 1024)
        for (orientation in 1..8) {
            val source = pattern(6, 4)
            val originalGainmap = gainmap()
            source.gainmap = originalGainmap
            val rotated = corrector.rotate(source, orientation, pool) ?: source
            assertTrue(rotated.hasGainmap())
            assertEquals(if (orientation >= 5) 4 else 6, rotated.width)
            assertEquals(if (orientation >= 5) 6 else 4, rotated.height)
            assertCorners(rotated, orientation)
            val transformedGainmap = requireNotNull(rotated.gainmap)
            assertEquals(if (orientation >= 5) 2 else 3, transformedGainmap.gainmapContents.width)
            assertEquals(if (orientation >= 5) 3 else 2, transformedGainmap.gainmapContents.height)
            assertCorners(transformedGainmap.gainmapContents, orientation)
            assertMetadata(originalGainmap, transformedGainmap)
            if (rotated !== source) rotated.recycle()
            source.recycle()
        }
        pool.close()
    }

    @Test fun android14GainmapFallbackPreservesGeometryAndParameters() {
        val implementation = ImageOrientationCorrector::class.java.declaredClasses.single { it.simpleName == "Api34Impl" }
        val rotate = implementation.getDeclaredMethod("rotateGainmap", Gainmap::class.java, Matrix::class.java).apply { isAccessible = true }
        for (orientation in 2..8) {
            val source = gainmap()
            val matrix = Matrix().also { ImageOrientationCorrector.initializeMatrixForExifRotation(orientation, it) }
            val result = rotate.invoke(null, source, matrix) as Gainmap
            assertCorners(result.gainmapContents, orientation)
            assertMetadata(source, result)
            result.gainmapContents.recycle()
            source.gainmapContents.recycle()
        }
    }

    @Test fun ordinaryImagesStillFollowAllExifOrientations() {
        val pool = LruBitmapPool(context, 1024 * 1024)
        for (orientation in 1..8) {
            val source = pattern(6, 4)
            val result = corrector.rotate(source, orientation, pool) ?: source
            assertCorners(result, orientation)
            assertFalse(result.hasGainmap())
            if (result !== source) result.recycle()
            source.recycle()
        }
        pool.close()
    }

    @Test fun hdrBitmapsAreNotReusedAsPlainDecodeBuffers() {
        val pool = LruBitmapPool(context, 1024 * 1024)
        val hdr = pattern(6, 4).apply { gainmap = gainmap() }
        val sdr = pattern(6, 4)
        assertFalse(pool.put(hdr))
        assertEquals(0, pool.size)
        assertTrue(pool.put(sdr))
        hdr.recycle()
        pool.close()
    }

}
