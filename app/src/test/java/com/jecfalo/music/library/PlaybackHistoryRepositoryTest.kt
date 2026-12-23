package com.jecfalo.music.library

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackHistoryRepositoryTest {

    @Test
    fun `hasReachedQualifiedThreshold requires at least 80 percent of positive duration`() {
        assertFalse(PlaybackHistoryRepository.hasReachedQualifiedThreshold(79_999L, 100_000L))
        assertTrue(PlaybackHistoryRepository.hasReachedQualifiedThreshold(80_000L, 100_000L))
        assertTrue(PlaybackHistoryRepository.hasReachedQualifiedThreshold(95_000L, 100_000L))
        assertFalse(PlaybackHistoryRepository.hasReachedQualifiedThreshold(50_000L, 0L))
        assertFalse(PlaybackHistoryRepository.hasReachedQualifiedThreshold(50_000L, -1000L))
    }

    @Test
    fun `recordRecentlyPlayed orders most recent first deduplicates and caps at 100`() {
        val prefs = InMemorySharedPreferences()
        val repo = PlaybackHistoryRepository(prefs)

        repo.recordRecentlyPlayed(1L)
        repo.recordRecentlyPlayed(2L)
        repo.recordRecentlyPlayed(3L)
        repo.recordRecentlyPlayed(1L)

        assertEquals(listOf(1L, 3L, 2L), repo.recentlyPlayedIds.value)

        for (id in 10L..130L) {
            repo.recordRecentlyPlayed(id)
        }
        assertEquals(100, repo.recentlyPlayedIds.value.size)
        assertEquals(130L, repo.recentlyPlayedIds.value.first())
    }

    @Test
    fun `recordQualifiedPlay increments counts updates recents and persists across reload`() {
        val prefs = InMemorySharedPreferences()
        val repo1 = PlaybackHistoryRepository(prefs)

        repo1.recordQualifiedPlay(42L)
        repo1.recordQualifiedPlay(7L)
        repo1.recordQualifiedPlay(42L)

        assertEquals(mapOf(42L to 2, 7L to 1), repo1.playCounts.value)
        assertEquals(listOf(42L, 7L), repo1.recentlyPlayedIds.value)

        // Simular reinicio de app leyendo las mismas preferencias
        val repo2 = PlaybackHistoryRepository(prefs)
        assertEquals(mapOf(42L to 2, 7L to 1), repo2.playCounts.value)
        assertEquals(listOf(42L, 7L), repo2.recentlyPlayedIds.value)
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = mutableMapOf<String, Any?>()
        private val listeners = linkedSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl()

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners.add(listener)
        }

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners.remove(listener)
        }

        private inner class EditorImpl : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearRequested = true }
            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                val changed = mutableListOf<String>()
                if (clearRequested) {
                    changed.addAll(data.keys)
                    data.clear()
                }
                pending.forEach { (k, v) ->
                    if (v == null) data.remove(k) else data[k] = v
                    changed.add(k)
                }
                changed.distinct().forEach { k ->
                    listeners.toList().forEach { it.onSharedPreferenceChanged(this@InMemorySharedPreferences, k) }
                }
            }
        }
    }
}
