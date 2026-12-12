package io.github.yjrqz777.browserpicker.data

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** 查询浏览器类别及系统默认处理器，避免将所有注册网页链接的应用视为浏览器。 */
object BrowserDiscovery {
    @Suppress("DEPRECATION")
    fun declaredPackages(pm: PackageManager): Set<String> {
        val category = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
        val packages = pm.queryIntentActivities(category, PackageManager.MATCH_ALL)
            .filter { it.activityInfo?.exported == true }
            .mapTo(mutableSetOf()) { it.activityInfo.packageName }
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://browserpicker.invalid/"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        pm.resolveActivity(web, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.let {
            if (it.exported && it.packageName !in PrefsKeys.SYSTEM_RESOLVER_PACKAGES &&
                !it.name.contains("ResolverActivity", ignoreCase = true)
            ) packages.add(it.packageName)
        }
        return packages
    }
}
