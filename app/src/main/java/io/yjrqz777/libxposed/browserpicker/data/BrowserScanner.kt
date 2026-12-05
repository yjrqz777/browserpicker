package io.yjrqz777.libxposed.browserpicker.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import io.yjrqz777.libxposed.browserpicker.App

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
        val prefs = App.getConfigPreferences(context)
        val hidden = prefs.getStringSet(PrefsKeys.KEY_HIDDEN_BROWSERS, emptySet()).orEmpty()
        val order = RuleCodec.decodeOrder(prefs.getString(PrefsKeys.KEY_BROWSER_ORDER, ""))
        val all = scanAllBrowsers(context, customOrder = order, loadIcons = loadIcons)
        val visible = all.filterNot { it.packageName in hidden }
        return visible.ifEmpty { all }
    }

    fun syncKnownBrowsers(context: Context): List<BrowserInfo> {
        val prefs = App.getConfigPreferences(context)
        val order = RuleCodec.decodeOrder(prefs.getString(PrefsKeys.KEY_BROWSER_ORDER, ""))
        val all = scanAllBrowsers(context, customOrder = order, loadIcons = true)
        val pkgSet = all.map { it.packageName }.toSet()
        if (pkgSet.isNotEmpty()) {
            prefs.edit().putStringSet(PrefsKeys.KEY_KNOWN_BROWSERS, pkgSet).apply()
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
