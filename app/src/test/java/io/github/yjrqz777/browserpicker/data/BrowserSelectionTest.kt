package io.github.yjrqz777.browserpicker.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserSelectionTest {
    private val defaults = BrowserSelection(emptySet(), emptySet())

    @Test
    fun genericHandlersRequireExplicitOptIn() {
        assertFalse(defaults.isVisible("store", false))
        val enabled = defaults.withVisibility("store", recognized = false, visible = true)
        assertTrue(enabled.isVisible("store", false))
        val disabled = enabled.withVisibility("store", recognized = false, visible = false)
        assertFalse(disabled.isBrowser("store", false))
    }

    @Test
    fun hiddenBrowsersRemainInterceptionTargets() {
        assertTrue(defaults.isVisible("browser", true))
        val hidden = defaults.withVisibility("browser", recognized = true, visible = false)
        assertFalse(hidden.isVisible("browser", true))
        assertTrue(hidden.isBrowser("browser", true))
        assertFalse(hidden.isVisible("browser", false))
    }
}
