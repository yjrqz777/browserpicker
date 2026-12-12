package io.github.yjrqz777.browserpicker.data

import android.graphics.drawable.Drawable

internal data class LinkApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: Drawable?
)

// 部分系统会过滤隐式查询中的非默认应用。包名只用于补查，不能代替 URI 匹配。
internal fun linkPackageHint(host: String): String? = when {
    host.equals("b23.tv", true) || host.equals("bilibili.com", true) ||
        matchesAppHost(host, "*.bilibili.com") -> "tv.danmaku.bili"
    else -> null
}

// 仅接受具体域名或带点边界的子域名通配符，不把通用网页处理器当成直达应用。
internal fun matchesAppHost(host: String, declared: String): Boolean {
    if (declared.startsWith("*.")) {
        val suffix = declared.substring(1)
        return suffix.count { it == '.' } >= 2 && host.length > suffix.length &&
            host.endsWith(suffix, ignoreCase = true)
    }
    return declared.isNotBlank() && '*' !in declared && host.equals(declared, ignoreCase = true)
}
