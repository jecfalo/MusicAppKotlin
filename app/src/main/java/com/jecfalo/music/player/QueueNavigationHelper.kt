package com.jecfalo.music.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import kotlin.random.Random

/**
 * Construye permutaciones determinísticas/seguras para [ShuffleOrder] evitando ciclos cortos
 * cuando se inicia la reproducción aleatoria en medio de una cola o al completar una vuelta.
 */
object QueueNavigationHelper {

    fun buildShuffledIndicesStartingWith(
        itemCount: Int,
        firstIndex: Int,
        random: Random = Random.Default
    ): IntArray {
        if (itemCount <= 0) return IntArray(0)
        if (itemCount == 1) return intArrayOf(0)

        val safeFirst = firstIndex.coerceIn(0, itemCount - 1)
        val remaining = (0 until itemCount).filter { it != safeFirst }.shuffled(random)
        val result = IntArray(itemCount)
        result[0] = safeFirst
        for (i in remaining.indices) {
            result[i + 1] = remaining[i]
        }
        return result
    }

    fun buildShuffledIndicesAvoidingFirst(
        itemCount: Int,
        avoidIndex: Int,
        random: Random = Random.Default
    ): IntArray {
        if (itemCount <= 0) return IntArray(0)
        if (itemCount == 1) return intArrayOf(0)

        val candidates = (0 until itemCount).filter { it != avoidIndex }
        val newFirst = candidates[random.nextInt(candidates.size)]
        return buildShuffledIndicesStartingWith(itemCount, newFirst, random)
    }

    @OptIn(UnstableApi::class)
    fun createShuffleOrderStartingWith(
        itemCount: Int,
        firstIndex: Int,
        random: Random = Random.Default
    ): ShuffleOrder {
        val indices = buildShuffledIndicesStartingWith(itemCount, firstIndex, random)
        return ShuffleOrder.DefaultShuffleOrder(indices, random.nextLong())
    }

    @OptIn(UnstableApi::class)
    fun createShuffleOrderAvoidingFirst(
        itemCount: Int,
        avoidIndex: Int,
        random: Random = Random.Default
    ): ShuffleOrder {
        val indices = buildShuffledIndicesAvoidingFirst(itemCount, avoidIndex, random)
        return ShuffleOrder.DefaultShuffleOrder(indices, random.nextLong())
    }
}
