package io.github.yjrqz777.browserpicker.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration

/** 仅用于本地界面，不需要与系统进程同步。 */
enum class ThemeMode(val nightMode: Int) {
    SYSTEM(Configuration.UI_MODE_NIGHT_UNDEFINED),
    LIGHT(Configuration.UI_MODE_NIGHT_NO),
    DARK(Configuration.UI_MODE_NIGHT_YES);

    fun next(): ThemeMode = when (this) {
        SYSTEM -> LIGHT
        LIGHT -> DARK
        DARK -> SYSTEM
    }

    companion object {
        fun fromPreference(value: String?): ThemeMode = entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

abstract class ThemedActivity : Activity() {
    private companion object {
        const val PREFS = "appearance"
        const val KEY_THEME = "theme"
    }

    protected var themeMode = ThemeMode.SYSTEM
        private set

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        val prefs = newBase.getSharedPreferences(PREFS, MODE_PRIVATE)
        themeMode = ThemeMode.fromPreference(prefs.getString(KEY_THEME, null))
        // 在加载主题和布局前只覆盖夜间标志。跟随系统时保留系统下发的完整配置。
        if (themeMode != ThemeMode.SYSTEM) {
            applyOverrideConfiguration(Configuration().apply { uiMode = themeMode.nightMode })
        }
    }

    protected fun changeTheme(mode: ThemeMode) {
        if (mode == themeMode) return
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_THEME, mode.name).apply()
        recreate()
    }
}
