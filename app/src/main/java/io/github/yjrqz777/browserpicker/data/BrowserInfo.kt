package io.github.yjrqz777.browserpicker.data

import android.graphics.drawable.Drawable

data class BrowserInfo(
    val packageName: String,
    val activityName: String,
    val label: String,
    val recognized: Boolean,
    val icon: Drawable? = null
)

/**
 * 纯 Kotlin 排序键，用于单元测试验证「开启在前、关闭沉底」的分组排序逻辑。
 */
data class BrowserSortKey(
    val packageName: String,
    val label: String
)
