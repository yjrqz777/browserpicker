package io.github.yjrqz777.browserpicker.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserOrderTest {
    @Test
    fun compactGridAdaptsToAvailableWidthAndFontScale() {
        assertEquals(5, BrowserOrdering.gridColumns(305f, 1f))
        assertEquals(5, BrowserOrdering.gridColumns(640f, 1f))
        assertEquals(4, BrowserOrdering.gridColumns(296f, 1f))
        assertEquals(3, BrowserOrdering.gridColumns(305f, 1.5f))
        assertEquals(1, BrowserOrdering.gridColumns(72f, 2f))
        assertEquals(listOf(5), BrowserOrdering.gridRowSizes(5, 5))
    }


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

    @Test
    fun promotionPreservesVisibleOrderWhenHiddenEntriesAreInterleaved() {
        assertEquals(
            listOf("b", "d", "c", "a", "e"),
            BrowserOrdering.promoteToEnabledGroupEnd(listOf("a", "b", "c", "d", "e"), "c", setOf("a", "e"))
        )
    }

    @Test
    fun balancesRowsWithoutExceedingAvailableWidth() {
        assertEquals(emptyList<Int>(), BrowserOrdering.gridRowSizes(0, 4))
        assertEquals(listOf(3, 2), BrowserOrdering.gridRowSizes(5, 4))
        assertEquals(listOf(4, 3, 3), BrowserOrdering.gridRowSizes(10, 4))
        assertEquals(listOf(2, 2, 1), BrowserOrdering.gridRowSizes(5, 2))
        assertEquals(listOf(1, 1), BrowserOrdering.gridRowSizes(2, 1))
    }
}
