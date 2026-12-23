package com.jecfalo.music.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueNavigationHelperTest {

    @Test
    fun `buildShuffledIndicesStartingWith places firstIndex first and keeps full permutation`() {
        val sizes = listOf(1, 2, 10, 500)
        val random = Random(12345)

        for (size in sizes) {
            val start = (size / 2).coerceIn(0, size - 1)
            val indices = QueueNavigationHelper.buildShuffledIndicesStartingWith(size, start, random)

            assertEquals(size, indices.size)
            assertEquals(start, indices[0])
            assertEquals((0 until size).toSet(), indices.toSet())
        }
    }

    @Test
    fun `createShuffleOrderStartingWith traverses every track before reaching INDEX_UNSET`() {
        val size = 50
        val start = 37
        val order = QueueNavigationHelper.createShuffleOrderStartingWith(size, start, Random(99))

        assertEquals(size, order.length)
        assertEquals(start, order.firstIndex)

        val visited = mutableListOf<Int>()
        var cursor = order.firstIndex
        while (cursor != C.INDEX_UNSET && visited.size <= size + 1) {
            visited.add(cursor)
            cursor = order.getNextIndex(cursor)
        }

        assertEquals(size, visited.size)
        assertEquals((0 until size).toSet(), visited.toSet())
        assertEquals(C.INDEX_UNSET, cursor)
    }

    @Test
    fun `buildShuffledIndicesAvoidingFirst and createShuffleOrderAvoidingFirst avoid immediate repeat`() {
        val size = 12
        val avoid = 7
        val random = Random(77)

        repeat(20) {
            val indices = QueueNavigationHelper.buildShuffledIndicesAvoidingFirst(size, avoid, random)
            assertEquals(size, indices.size)
            assertNotEquals(avoid, indices[0])
            assertEquals((0 until size).toSet(), indices.toSet())

            val order = QueueNavigationHelper.createShuffleOrderAvoidingFirst(size, avoid, random)
            assertNotEquals(avoid, order.firstIndex)
            assertEquals(size, order.length)
        }
    }

    @Test
    fun `edge cases empty single item and out of bounds firstIndex are handled safely`() {
        assertEquals(0, QueueNavigationHelper.buildShuffledIndicesStartingWith(0, 0).size)
        assertEquals(0, QueueNavigationHelper.buildShuffledIndicesAvoidingFirst(0, 0).size)

        assertTrue(intArrayOf(0).contentEquals(QueueNavigationHelper.buildShuffledIndicesStartingWith(1, 0)))
        assertTrue(intArrayOf(0).contentEquals(QueueNavigationHelper.buildShuffledIndicesAvoidingFirst(1, 0)))

        val clampedHigh = QueueNavigationHelper.buildShuffledIndicesStartingWith(5, 99, Random(1))
        assertEquals(4, clampedHigh[0])
        assertEquals((0 until 5).toSet(), clampedHigh.toSet())

        val clampedLow = QueueNavigationHelper.buildShuffledIndicesStartingWith(5, -3, Random(1))
        assertEquals(0, clampedLow[0])
        assertEquals((0 until 5).toSet(), clampedLow.toSet())
    }
}
