package com.jecfalo.music.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ScaledArtworkBitmapLoaderTest {

    @Test
    fun returnsOneForImagesAlreadyWithinMaxSize() {
        assertEquals(1, computeArtworkInSampleSize(srcWidth = 256, srcHeight = 256, maxSizePx = 384))
        assertEquals(1, computeArtworkInSampleSize(srcWidth = 384, srcHeight = 384, maxSizePx = 384))
    }

    @Test
    fun computesPowerOfTwoSampleSizeForLargeSquareCovers() {
        assertEquals(4, computeArtworkInSampleSize(srcWidth = 1000, srcHeight = 1000, maxSizePx = 384))
        assertEquals(8, computeArtworkInSampleSize(srcWidth = 3000, srcHeight = 3000, maxSizePx = 384))
    }

    @Test
    fun usesLargestDimensionForNonSquareCovers() {
        assertEquals(8, computeArtworkInSampleSize(srcWidth = 2048, srcHeight = 1024, maxSizePx = 384))
    }

    @Test
    fun guardsAgainstInvalidDimensions() {
        assertEquals(1, computeArtworkInSampleSize(srcWidth = 0, srcHeight = 1000, maxSizePx = 384))
        assertEquals(1, computeArtworkInSampleSize(srcWidth = 1000, srcHeight = -5, maxSizePx = 384))
        assertEquals(1, computeArtworkInSampleSize(srcWidth = 1000, srcHeight = 1000, maxSizePx = 0))
    }
}
