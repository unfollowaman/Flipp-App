package com.example.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight private preference store for Flipp's System / Light / Dark appearance mode.
 * Reads synchronously so the first frame renders without a light-to-dark flash and requires
 * zero third-party libraries or database storage.
 */
object ThemePreferenceStore {
    private const val PREFS_NAME = "flipp_ui_preferences"
    private const val KEY_THEME_MODE = "appearance_theme_mode"

    private val _themeMode = MutableStateFlow(AppThemeMode.SYSTEM)
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedName = prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name)
            _themeMode.value = AppThemeMode.entries.firstOrNull { it.name == savedName } ?: AppThemeMode.SYSTEM
            initialized = true
        }
    }

    fun setThemeMode(context: Context, mode: AppThemeMode) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        initialized = true
        _themeMode.value = mode
    }

    internal fun setModeInMemoryForTests(mode: AppThemeMode) {
        initialized = true
        _themeMode.value = mode
    }
}
