package io.github.yjrqz777.browserpicker.data

/** 浏览器即使从选择窗隐藏，仍是拦截目标。普通链接处理应用仅在用户主动开启后参与。 */
data class BrowserSelection(
    val hidden: Set<String>,
    val extras: Set<String>
) {
    fun isBrowser(pkg: String, recognized: Boolean) = recognized || pkg in extras

    fun isVisible(pkg: String, recognized: Boolean) = pkg !in hidden && isBrowser(pkg, recognized)

    fun withVisibility(pkg: String, recognized: Boolean, visible: Boolean) = BrowserSelection(
        hidden = if (visible) hidden - pkg else hidden + pkg,
        extras = if (visible && !recognized) extras + pkg else extras - pkg
    )
}
