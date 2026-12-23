package com.jecfalo.music.library

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritesRepositoryTest {

    @Test
    fun `loads existing favorite ids from SharedPreferences on init`() {
        val prefs = InMemorySharedPreferences(
            mutableMapOf(FavoritesRepository.KEY_FAV_IDS to setOf("10", "25", "invalid"))
        )

        val repo = FavoritesRepository(prefs)

        assertEquals(setOf(10L, 25L), repo.favoriteIds.value)
        assertTrue(repo.isFavorite(10L))
        assertTrue(repo.isFavorite("25"))
        assertFalse(repo.isFavorite(99L))
    }

    @Test
    fun `toggleFavorite with songId adds and removes and emits updates`() {
        val prefs = InMemorySharedPreferences()
        val repo = FavoritesRepository(prefs)

        assertTrue(repo.toggleFavorite(42L))
        assertEquals(setOf(42L), repo.favoriteIds.value)
        assertEquals(setOf("42"), prefs.getStringSet(FavoritesRepository.KEY_FAV_IDS, mutableSetOf()))

        assertFalse(repo.toggleFavorite(42L))
        assertTrue(repo.favoriteIds.value.isEmpty())
    }

    @Test
    fun `toggleFavorite with mediaId updates state and ignores invalid or null ids`() {
        val prefs = InMemorySharedPreferences()
        val repo = FavoritesRepository(prefs)

        assertFalse(repo.toggleFavorite(null))
        assertFalse(repo.toggleFavorite("not-a-number"))
        assertTrue(repo.favoriteIds.value.isEmpty())

        assertTrue(repo.toggleFavorite("77"))
        assertTrue(repo.isFavorite(77L))
        assertTrue(repo.isFavorite("77"))

        assertFalse(repo.toggleFavorite("77"))
        assertFalse(repo.isFavorite(77L))
    }

    @Test
    fun `interleaved toggles from notification and app stay synchronized`() {
        val prefs = InMemorySharedPreferences()
        val repo = FavoritesRepository(prefs)

        // Toggle desde notificación
        assertTrue(repo.toggleFavorite("1"))
        // Toggle otra canción desde la app
        assertTrue(repo.toggleFavorite(2L))
        assertEquals(setOf(1L, 2L), repo.favoriteIds.value)

        // Quitar la primera desde la app y validar que permanece la segunda
        assertFalse(repo.toggleFavorite(1L))
        assertEquals(setOf(2L), repo.favoriteIds.value)

        // Quitar la segunda desde la notificación
        assertFalse(repo.toggleFavorite("2"))
        assertTrue(repo.favoriteIds.value.isEmpty())
    }

    @Test
    fun `external write to SharedPreferences updates favoriteIds via listener`() {
        val prefs = InMemorySharedPreferences()
        val repo = FavoritesRepository(prefs)

        prefs.edit().putStringSet(FavoritesRepository.KEY_FAV_IDS, setOf("5", "8")).apply()

        assertEquals(setOf(5L, 8L), repo.favoriteIds.value)
        assertTrue(repo.isFavorite("5"))
        assertTrue(repo.isFavorite(8L))
    }

    private class InMemorySharedPreferences(
        initialData: MutableMap<String, Any?> = mutableMapOf()
    ) : SharedPreferences {
        private val data = initialData
        private val listeners = linkedSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? =
            data[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            val value = data[key] as? Set<String>
            return value?.toMutableSet() ?: defValues
        }

        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = EditorImpl()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
            if (listener != null) {
                listeners.add(listener)
            }
        }

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
            if (listener != null) {
                listeners.remove(listener)
            }
        }

        private inner class EditorImpl : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearRequested = true
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                val changedKeys = mutableListOf<String>()
                if (clearRequested) {
                    changedKeys.addAll(data.keys)
                    data.clear()
                }
                pending.forEach { (key, value) ->
                    if (value == null) {
                        data.remove(key)
                    } else {
                        data[key] = value
                    }
                    changedKeys.add(key)
                }
                changedKeys.distinct().forEach { key ->
                    listeners.toList().forEach { listener ->
                        listener.onSharedPreferenceChanged(this@InMemorySharedPreferences, key)
                    }
                }
            }
        }
    }
}
