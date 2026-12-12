package io.github.yjrqz777.browserpicker.data

/**
 * 浏览器列表纯逻辑排序工具（不含 Android 依赖，便于单元测试）。
 *
 * 主页浏览器管理的排序规则：
 * 1. 已开启（未隐藏）的浏览器始终排在前面，已隐藏的自动沉底；
 * 2. 两组内部均按用户自定义顺序排列；
 * 3. 未出现在自定义顺序中的浏览器按应用名升序排列。
 */
object BrowserOrdering {

    fun gridColumns(widthDp: Float, fontScale: Float): Int =
        (widthDp / (60f * fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 5)

    /** 保持最少行数，均摊各行图标，避免五个浏览器排成四加一。 */
    fun gridRowSizes(count: Int, maxColumns: Int): List<Int> {
        require(count >= 0 && maxColumns > 0)
        if (count == 0) return emptyList()
        val rows = (count + maxColumns - 1) / maxColumns
        return List(rows) { count / rows + if (it < count % rows) 1 else 0 }
    }

    private fun buildComparator(customOrder: List<String>): Comparator<BrowserSortKey> {
        val orderIndex = customOrder.withIndex().associate { (index, pkg) -> pkg to index }
        return compareBy<BrowserSortKey> { orderIndex[it.packageName] ?: Int.MAX_VALUE }
            .thenBy { it.label.lowercase() }
    }

    fun sortKeysWithHiddenGrouping(
        keys: List<BrowserSortKey>,
        hidden: Set<String>,
        customOrder: List<String>
    ): List<BrowserSortKey> {
        if (keys.isEmpty()) return emptyList()
        val comparator = buildComparator(customOrder)
        val enabled = keys.filter { it.packageName !in hidden }.sortedWith(comparator)
        val disabled = keys.filter { it.packageName in hidden }.sortedWith(comparator)
        return enabled + disabled
    }

    /**
     * 生成「开启组在前、隐藏组沉底」的新顺序序列，用于写回 KEY_BROWSER_ORDER。
     */
    fun flattenOrderWithHiddenGrouping(
        packageNames: List<String>,
        hidden: Set<String>
    ): List<String> {
        val enabled = packageNames.filter { it !in hidden }
        val disabled = packageNames.filter { it in hidden }
        return enabled + disabled
    }

    /**
     * 在自定义顺序中把指定浏览器移动到「开启组末尾、隐藏组之前」。
     */
    fun promoteToEnabledGroupEnd(
        packageNames: List<String>,
        targetPackage: String,
        hidden: Set<String>
    ): List<String> {
        if (targetPackage !in packageNames) return packageNames
        val remaining = packageNames.filterNot { it == targetPackage }
        val (enabled, disabled) = remaining.partition { it !in hidden }
        return enabled + targetPackage + disabled
    }
}
