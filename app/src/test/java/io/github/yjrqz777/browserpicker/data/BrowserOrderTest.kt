package io.github.yjrqz777.browserpicker.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserOrderTest {

    private fun key(pkg: String, label: String) = BrowserSortKey(pkg, label)

    @Test
    fun enabledBrowsersComeBeforeHiddenOnes() {
        val keys = listOf(
            key("com.android.browser", "小米浏览器"),
            key("com.android.chrome", "Chrome"),
            key("mark.via", "Via"),
            key("com.quark.browser", "夸克")
        )
        val hidden = setOf("mark.via", "com.android.browser")
        val sorted = BrowserOrdering.sortKeysWithHiddenGrouping(
            keys = keys,
            hidden = hidden,
            customOrder = listOf("com.android.browser", "mark.via", "com.android.chrome", "com.quark.browser")
        )
        assertEquals(
            listOf("com.android.chrome", "com.quark.browser", "com.android.browser", "mark.via"),
            sorted.map { it.packageName }
        )
    }

    @Test
    fun keepsCustomOrderInsideEachGroup() {
        val keys = listOf(
            key("a.browser", "A"),
            key("b.browser", "B"),
            key("c.browser", "C")
        )
        val sorted = BrowserOrdering.sortKeysWithHiddenGrouping(
            keys = keys,
            hidden = emptySet(),
            customOrder = listOf("c.browser", "a.browser", "b.browser")
        )
        assertEquals(listOf("c.browser", "a.browser", "b.browser"), sorted.map { it.packageName })
    }

    @Test
    fun unknownBrowsersFallBackToLabelOrder() {
        val keys = listOf(
            key("z.browser", "Zeta"),
            key("a.browser", "Alpha"),
            key("m.browser", "Mike")
        )
        val sorted = BrowserOrdering.sortKeysWithHiddenGrouping(
            keys = keys,
            hidden = emptySet(),
            customOrder = emptyList()
        )
        assertEquals(listOf("a.browser", "m.browser", "z.browser"), sorted.map { it.packageName })
    }

    @Test
    fun flattenOrderPutsHiddenBrowsersLast() {
        val flattened = BrowserOrdering.flattenOrderWithHiddenGrouping(
            packageNames = listOf("a", "b", "c", "d"),
            hidden = setOf("b", "d")
        )
        assertEquals(listOf("a", "c", "b", "d"), flattened)
    }

    @Test
    fun promoteMovesBrowserToEndOfEnabledGroup() {
        val promoted = BrowserOrdering.promoteToEnabledGroupEnd(
            packageNames = listOf("a", "b", "c", "d"),
            targetPackage = "c",
            hidden = emptySet()
        )
        assertEquals(listOf("a", "b", "d", "c"), promoted)

        val promotedWithHidden = BrowserOrdering.promoteToEnabledGroupEnd(
            packageNames = listOf("a", "b", "c", "d"),
            targetPackage = "d",
            hidden = setOf("c", "d")
        )
        assertEquals(listOf("a", "b", "d", "c"), promotedWithHidden)
    }
}
