package com.jecfalo.music.settings

import android.content.Context
import android.content.SharedPreferences

class SettingsManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("music_settings", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_CROSSFADE_ENABLED = "crossfade_enabled"
        private const val KEY_CROSSFADE_DURATION = "crossfade_duration" // in seconds
    }

    var isCrossfadeEnabled: Boolean
        get() = prefs.getBoolean(KEY_CROSSFADE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_CROSSFADE_ENABLED, value).apply()

    var crossfadeDurationSeconds: Int
        get() = prefs.getInt(KEY_CROSSFADE_DURATION, 3)
        set(value) = prefs.edit().putInt(KEY_CROSSFADE_DURATION, value).apply()
}
