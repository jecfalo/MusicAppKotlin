package com.jecfalo.music.settings

import android.content.Context
import android.content.SharedPreferences

class SettingsManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("music_settings", Context.MODE_PRIVATE)

    companion object {
        const val KEY_CROSSFADE_ENABLED = "crossfade_enabled"
        const val KEY_CROSSFADE_DURATION = "crossfade_duration" // in seconds
        const val KEY_CROSSFADE_AUTO = "crossfade_auto"
        const val KEY_MIN_SONG_DURATION = "min_song_duration_seconds"
        const val KEY_LOSSLESS_AUDIO_ENABLED = "lossless_audio_enabled"
        const val KEY_EQ_ENABLED = "eq_enabled"
        const val KEY_EQ_PRESET = "eq_preset"
        const val KEY_EQ_BANDS = "eq_bands"
        const val KEY_BASS_BOOST = "bass_boost_strength"
        const val KEY_VIRTUALIZER = "virtualizer_strength"
    }

    private fun safeGetBoolean(key: String, defaultValue: Boolean): Boolean {
        return try {
            prefs.getBoolean(key, defaultValue)
        } catch (_: ClassCastException) {
            try {
                when (val raw = prefs.all[key]) {
                    is Boolean -> raw
                    is Number -> raw.toInt() != 0
                    is String -> raw.toBooleanStrictOrNull() ?: defaultValue
                    else -> defaultValue
                }
            } catch (_: Exception) {
                defaultValue
            }
        }
    }

    private fun safeGetInt(key: String, defaultValue: Int): Int {
        return try {
            prefs.getInt(key, defaultValue)
        } catch (_: ClassCastException) {
            try {
                when (val raw = prefs.all[key]) {
                    is Int -> raw
                    is Long -> raw.toInt()
                    is Float -> raw.toInt()
                    is Double -> raw.toInt()
                    is String -> raw.trim().toIntOrNull() ?: raw.trim().toFloatOrNull()?.toInt() ?: defaultValue
                    else -> defaultValue
                }
            } catch (_: Exception) {
                defaultValue
            }
        }
    }

    private fun safeGetString(key: String, defaultValue: String): String {
        return try {
            prefs.getString(key, defaultValue) ?: defaultValue
        } catch (_: ClassCastException) {
            try {
                prefs.all[key]?.toString() ?: defaultValue
            } catch (_: Exception) {
                defaultValue
            }
        }
    }

    var isCrossfadeEnabled: Boolean
        get() = safeGetBoolean(KEY_CROSSFADE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_CROSSFADE_ENABLED, value).apply()

    var crossfadeDurationSeconds: Int
        get() = safeGetInt(KEY_CROSSFADE_DURATION, 3)
        set(value) = prefs.edit().putInt(KEY_CROSSFADE_DURATION, value).apply()

    var isCrossfadeAuto: Boolean
        get() = safeGetBoolean(KEY_CROSSFADE_AUTO, true)
        set(value) = prefs.edit().putBoolean(KEY_CROSSFADE_AUTO, value).apply()

    var minSongDurationSeconds: Int
        get() = safeGetInt(KEY_MIN_SONG_DURATION, 0).coerceIn(0, 120)
        set(value) = prefs.edit().putInt(KEY_MIN_SONG_DURATION, value.coerceIn(0, 120)).apply()

    var isLosslessAudioEnabled: Boolean
        get() = safeGetBoolean(KEY_LOSSLESS_AUDIO_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_LOSSLESS_AUDIO_ENABLED, value).apply()

    var isEqEnabled: Boolean
        get() = safeGetBoolean(KEY_EQ_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_EQ_ENABLED, value).apply()

    var eqPreset: String
        get() = safeGetString(KEY_EQ_PRESET, "Plano")
        set(value) = prefs.edit().putString(KEY_EQ_PRESET, value).apply()

    var eqBandLevelsDb: List<Int>
        get() {
            val raw = safeGetString(KEY_EQ_BANDS, "")
            if (raw.isBlank()) return listOf(0, 0, 0, 0, 0)
            val parsed = raw.split(",").mapNotNull { it.trim().toIntOrNull() }
            return if (parsed.size == 5) parsed else listOf(0, 0, 0, 0, 0)
        }
        set(value) {
            val normalized = if (value.size == 5) value else listOf(0, 0, 0, 0, 0)
            prefs.edit().putString(KEY_EQ_BANDS, normalized.joinToString(",")).apply()
        }

    var bassBoostStrength: Int
        get() = safeGetInt(KEY_BASS_BOOST, 0).coerceIn(0, 1000)
        set(value) = prefs.edit().putInt(KEY_BASS_BOOST, value.coerceIn(0, 1000)).apply()

    var virtualizerStrength: Int
        get() = safeGetInt(KEY_VIRTUALIZER, 0).coerceIn(0, 1000)
        set(value) = prefs.edit().putInt(KEY_VIRTUALIZER, value.coerceIn(0, 1000)).apply()

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }
}
