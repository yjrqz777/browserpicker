package io.github.yjrqz777.browserpicker.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build

object BrowserScanner {

    private val EXCLUDED_PACKAGES = setOf(
        PrefsKeys.MODULE_PACKAGE,
        "android",
        "com.android.systemui",
        "com.miui.resolver",
        "com.xiaomi.resolver"
    )

    fun scanAllBrowsers(
        context: Context,
        customOrder: List<String> = emptyList(),
        loadIcons: Boolean = true
    ): List<BrowserInfo> {
        val pm = context.packageManager
        val discovered = LinkedHashMap<String, ResolveInfo>()

        val probeUrls = listOf("https://example.com", "http://example.com")
        for (url in probeUrls) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
            val list = queryActivitiesCompat(pm, intent)
            for (info in list) {
                val activityInfo = info.activityInfo ?: continue
                val pkg = activityInfo.packageName ?: continue
                if (!activityInfo.exported) continue
                if (pkg in EXCLUDED_PACKAGES) continue
                if (activityInfo.name.contains("ResolverActivity", ignoreCase = true)) continue
                discovered.putIfAbsent(pkg, info)
            }
        }

        val browsers = discovered.values.map { info ->
            val activityInfo = info.activityInfo
            val pkg = activityInfo.packageName
            val label = runCatching {
                info.loadLabel(pm)?.toString()?.trim()
            }.getOrNull().takeUnless { it.isNullOrEmpty() } ?: pkg
            val icon = if (loadIcons) {
                runCatching { info.loadIcon(pm) }.getOrNull()
            } else {
                null
            }
            BrowserInfo(
                packageName = pkg,
                activityName = activityInfo.name,
                label = label,
                icon = icon
            )
        }

        return applyOrder(browsers, customOrder)
    }

    fun scanVisibleBrowsers(context: Context, loadIcons: Boolean = true): List<BrowserInfo> {
        val hidden = ConfigStore.getStringSet(context, PrefsKeys.KEY_HIDDEN_BROWSERS)
        val order = RuleCodec.decodeOrder(ConfigStore.getString(context, PrefsKeys.KEY_BROWSER_ORDER, ""))
        val all = scanAllBrowsers(context, customOrder = order, loadIcons = loadIcons)
        return all.filterNot { it.packageName in hidden }
    }

    fun syncKnownBrowsers(context: Context): List<BrowserInfo> {
        val order = RuleCodec.decodeOrder(ConfigStore.getString(context, PrefsKeys.KEY_BROWSER_ORDER, ""))
        val all = scanAllBrowsers(context, customOrder = order, loadIcons = true)
        val pkgSet = all.map { it.packageName }.toSet()
        if (pkgSet.isNotEmpty()) {
            ConfigStore.putStringSet(context, PrefsKeys.KEY_KNOWN_BROWSERS, pkgSet)
        }
        return all
    }

    fun applyOrder(browsers: List<BrowserInfo>, customOrder: List<String>): List<BrowserInfo> {
        if (customOrder.isEmpty()) {
            return browsers.sortedBy { it.label.lowercase() }
        }
        val orderIndex = customOrder.withIndex().associate { (index, pkg) -> pkg to index }
        return browsers.sortedWith(
            compareBy<BrowserInfo> { orderIndex[it.packageName] ?: Int.MAX_VALUE }
                .thenBy { it.label.lowercase() }
        )
    }

    /**
     * 主页浏览器管理列表排序：已开启的浏览器始终排在前面，已隐藏的自动沉底；
     * 两组内部均按用户自定义顺序排列，未出现在自定义顺序中的按应用名升序。
     */
    fun sortWithHiddenGrouping(
        browsers: List<BrowserInfo>,
        hidden: Set<String>,
        customOrder: List<String>
    ): List<BrowserInfo> {
        if (browsers.isEmpty()) return emptyList()
        val byKey = browsers.associateBy { BrowserSortKey(it.packageName, it.label) }
        val sortedKeys = sortKeysWithHiddenGrouping(
            keys = browsers.map { BrowserSortKey(it.packageName, it.label) },
            hidden = hidden,
            customOrder = customOrder
        )
        return sortedKeys.mapNotNull { byKey[it] }
    }

    /**
     * 纯 Kotlin 分组排序实现，供单元测试直接校验。
     */
    fun sortKeysWithHiddenGrouping(
        keys: List<BrowserSortKey>,
        hidden: Set<String>,
        customOrder: List<String>
    ): List<BrowserSortKey> = BrowserOrdering.sortKeysWithHiddenGrouping(keys, hidden, customOrder)

    @Suppress("DEPRECATION")
    private fun queryActivitiesCompat(pm: PackageManager, intent: Intent): List<ResolveInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
                )
            } else {
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }
        }.getOrDefault(emptyList())
    }
}
