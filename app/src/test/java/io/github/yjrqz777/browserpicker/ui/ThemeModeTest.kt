package io.github.yjrqz777.browserpicker.ui

import android.content.res.Configuration
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeModeTest {
    @Test
    fun cyclesThroughAllModesAndReturnsToSystem() {
        assertEquals(ThemeMode.LIGHT, ThemeMode.SYSTEM.next())
        assertEquals(ThemeMode.DARK, ThemeMode.LIGHT.next())
        assertEquals(ThemeMode.SYSTEM, ThemeMode.DARK.next())
    }

    @Test
    fun defaultsToSystemWithoutAValidPreference() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromPreference(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromPreference("UNKNOWN"))
        assertEquals(Configuration.UI_MODE_NIGHT_UNDEFINED, ThemeMode.SYSTEM.nightMode)
    }

    @Test
    fun restoresExplicitNightModeOverrides() {
        assertEquals(Configuration.UI_MODE_NIGHT_NO, ThemeMode.fromPreference("LIGHT").nightMode)
        assertEquals(Configuration.UI_MODE_NIGHT_YES, ThemeMode.fromPreference("DARK").nightMode)
    }
}
