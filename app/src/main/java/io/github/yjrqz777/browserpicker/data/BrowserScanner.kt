package io.github.yjrqz777.browserpicker.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.Future

object BrowserScanner {

    private val EXCLUDED_PACKAGES = PrefsKeys.SYSTEM_RESOLVER_PACKAGES + setOf(
        PrefsKeys.MODULE_PACKAGE,
        "com.android.systemui"
    )

    private val worker = Executors.newSingleThreadExecutor()
    private val mainThread = Handler(Looper.getMainLooper())

    fun selection(context: Context) = BrowserSelection(
        hidden = ConfigStore.getStringSet(context, PrefsKeys.KEY_HIDDEN_BROWSERS),
        extras = ConfigStore.getStringSet(context, PrefsKeys.KEY_EXTRA_BROWSERS)
    )

    fun scanAsync(
        context: Context,
        visibleOnly: Boolean,
        onLoaded: (List<BrowserInfo>) -> Unit
    ): Future<*> {
        val app = context.applicationContext
        return worker.submit {
            val browsers = runCatching {
                val filter = if (visibleOnly) selection(app) else null
                val order = RuleCodec.decodeOrder(ConfigStore.getString(app, PrefsKeys.KEY_BROWSER_ORDER, ""))
                scanAllBrowsers(app, order, filter)
            }.getOrElse {
                android.util.Log.w("BrowserPicker", "Browser scan failed", it)
                emptyList()
            }
            mainThread.post { onLoaded(browsers) }
        }
    }

    internal fun scanLinkAppsAsync(
        context: Context,
        url: String,
        preferredPackage: String? = null,
        onLoaded: (List<LinkApp>) -> Unit
    ): Future<*> {
        val app = context.applicationContext
        return worker.submit {
            val apps = runCatching { findLinkApps(app, Uri.parse(url).normalizeScheme(), preferredPackage) }
                .getOrDefault(emptyList())
            mainThread.post { onLoaded(apps) }
        }
    }

    private fun findLinkApps(context: Context, uri: Uri, preferredPackage: String?): List<LinkApp> {
        val host = uri.host ?: return emptyList()
        if (uri.userInfo != null || uri.scheme !in setOf("http", "https")) return emptyList()
        val pm = context.packageManager
        val settings = selection(context)
        val excluded = EXCLUDED_PACKAGES + context.packageName + settings.hidden + settings.extras +
            PrefsKeys.BUILTIN_KNOWN_BROWSERS + BrowserDiscovery.declaredPackages(pm)
        val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        // 用户主动选择直达，不要求应用已经是系统默认处理器。
        val flags = PackageManager.MATCH_ALL or PackageManager.GET_RESOLVED_FILTER
        val candidates = queryActivitiesCompat(pm, intent, flags)
        val hint = preferredPackage ?: linkPackageHint(host)
        val extra = if (hint != null && hint !in excluded && candidates.none { it.activityInfo?.packageName == hint }) {
            queryActivitiesCompat(pm, Intent(intent).setPackage(hint), flags)
        } else emptyList()
        return (candidates + extra).asSequence().filter { info ->
            val activity = info.activityInfo ?: return@filter false
            val filter = info.filter ?: return@filter false
            if (!activity.exported || !activity.enabled || activity.packageName in excluded ||
                !activity.permission.isNullOrEmpty() || PrefsKeys.SYSTEM_RESOLVER_ACTIVITY_KEYWORDS.any {
                    activity.name.contains(it, ignoreCase = true)
                }
            ) return@filter false
            // 系统已按完整 URI（含路径）匹配，再核对命中的是具体域名，而不是裸 *。
            (0 until filter.countDataAuthorities()).any { index ->
                val authority = filter.getDataAuthority(index)
                matchesAppHost(host, authority.host) && authority.match(uri) >= 0
            }
        }.distinctBy { it.activityInfo.packageName }.map { info ->
            val activity = info.activityInfo
            val app = activity.applicationInfo
            val label = app.loadLabel(pm).toString().lineSequence().first().trim().ifBlank { activity.packageName }
            LinkApp(activity.packageName, activity.name, label, runCatching { app.loadIcon(pm) }.getOrNull())
        }.toList()
    }

    private fun scanAllBrowsers(
        context: Context,
        customOrder: List<String>,
        filter: BrowserSelection?
    ): List<BrowserInfo> {
        val pm = context.packageManager
        val recognized = PrefsKeys.BUILTIN_KNOWN_BROWSERS +
            runCatching { BrowserDiscovery.declaredPackages(pm) }.getOrDefault(emptySet())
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
                if (pkg in EXCLUDED_PACKAGES || filter?.isVisible(pkg, pkg in recognized) == false) continue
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
            val icon = runCatching { info.loadIcon(pm) }.getOrNull()
            BrowserInfo(
                packageName = pkg,
                activityName = activityInfo.name,
                label = label,
                recognized = pkg in recognized,
                icon = icon
            )
        }

        return sortWithHiddenGrouping(browsers, emptySet(), customOrder)
    }

    fun syncKnownBrowsers(context: Context, browsers: List<BrowserInfo>) {
        val selection = selection(context)
        val packages = browsers.filter { selection.isBrowser(it.packageName, it.recognized) }
            .mapTo(mutableSetOf()) { it.packageName }
        if (browsers.isNotEmpty() && packages != ConfigStore.getStringSet(context, PrefsKeys.KEY_KNOWN_BROWSERS)) {
            ConfigStore.putStringSet(context, PrefsKeys.KEY_KNOWN_BROWSERS, packages)
        }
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
        val sortedKeys = BrowserOrdering.sortKeysWithHiddenGrouping(
            keys = byKey.keys.toList(),
            hidden = hidden,
            customOrder = customOrder
        )
        return sortedKeys.mapNotNull { byKey[it] }
    }

    @Suppress("DEPRECATION")
    private fun queryActivitiesCompat(
        pm: PackageManager, intent: Intent, flags: Int = PackageManager.MATCH_ALL
    ): List<ResolveInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(flags.toLong())
                )
            } else {
                pm.queryIntentActivities(intent, flags)
            }
        }.getOrDefault(emptyList())
    }
}
