package io.yjrqz777.libxposed.browserpicker.xposed

import android.content.SharedPreferences
import io.yjrqz777.libxposed.browserpicker.data.AppRule
import io.yjrqz777.libxposed.browserpicker.data.DomainRule
import io.yjrqz777.libxposed.browserpicker.data.PrefsKeys
import io.yjrqz777.libxposed.browserpicker.data.RuleCodec

data class HookConfigSnapshot(
    val moduleEnabled: Boolean = PrefsKeys.DEFAULT_MODULE_ENABLED,
    val interceptCustomTabs: Boolean = PrefsKeys.DEFAULT_INTERCEPT_CUSTOM_TABS,
    val stripCustomTabsExtras: Boolean = PrefsKeys.DEFAULT_STRIP_CUSTOM_TABS_EXTRAS,
    val interceptInAppWebView: Boolean = PrefsKeys.DEFAULT_INTERCEPT_IN_APP_WEBVIEW,
    val portalBrowser: String = PrefsKeys.PORTAL_ACTION_ASK,
    val cleanTrackingParams: Boolean = PrefsKeys.DEFAULT_CLEAN_TRACKING_PARAMS,
    val knownBrowsers: Set<String> = PrefsKeys.BUILTIN_KNOWN_BROWSERS,
    val appRules: List<AppRule> = emptyList(),
    val domainRules: List<DomainRule> = emptyList(),
    val bypassCallers: Set<String> = PrefsKeys.DEFAULT_BYPASS_CALLERS
)

class HookConfigCache(
    private val prefs: SharedPreferences,
    private val onUpdated: ((HookConfigSnapshot) -> Unit)? = null
) {
    @Volatile
    var snapshot: HookConfigSnapshot = readSnapshot(prefs)
        private set

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPrefs, _ ->
        val updated = readSnapshot(sharedPrefs)
        snapshot = updated
        onUpdated?.invoke(updated)
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun reload() {
        val updated = readSnapshot(prefs)
        snapshot = updated
        onUpdated?.invoke(updated)
    }

    fun release() {
        runCatching {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    companion object {
        fun readSnapshot(prefs: SharedPreferences): HookConfigSnapshot {
            val moduleEnabled = runCatching {
                prefs.getBoolean(PrefsKeys.KEY_MODULE_ENABLED, PrefsKeys.DEFAULT_MODULE_ENABLED)
            }.getOrDefault(PrefsKeys.DEFAULT_MODULE_ENABLED)

            val interceptCustomTabs = runCatching {
                prefs.getBoolean(
                    PrefsKeys.KEY_INTERCEPT_CUSTOM_TABS,
                    PrefsKeys.DEFAULT_INTERCEPT_CUSTOM_TABS
                )
            }.getOrDefault(PrefsKeys.DEFAULT_INTERCEPT_CUSTOM_TABS)

            val stripCustomTabsExtras = runCatching {
                prefs.getBoolean(
                    PrefsKeys.KEY_STRIP_CUSTOM_TABS_EXTRAS,
                    PrefsKeys.DEFAULT_STRIP_CUSTOM_TABS_EXTRAS
                )
            }.getOrDefault(PrefsKeys.DEFAULT_STRIP_CUSTOM_TABS_EXTRAS)

            val interceptInAppWebView = runCatching {
                prefs.getBoolean(
                    PrefsKeys.KEY_INTERCEPT_IN_APP_WEBVIEW,
                    PrefsKeys.DEFAULT_INTERCEPT_IN_APP_WEBVIEW
                )
            }.getOrDefault(PrefsKeys.DEFAULT_INTERCEPT_IN_APP_WEBVIEW)

            val portalBrowser = runCatching {
                prefs.getString(PrefsKeys.KEY_PORTAL_BROWSER, PrefsKeys.PORTAL_ACTION_ASK)
            }.getOrNull().orEmpty().trim()

            val cleanTrackingParams = runCatching {
                prefs.getBoolean(
                    PrefsKeys.KEY_CLEAN_TRACKING_PARAMS,
                    PrefsKeys.DEFAULT_CLEAN_TRACKING_PARAMS
                )
            }.getOrDefault(PrefsKeys.DEFAULT_CLEAN_TRACKING_PARAMS)

            val syncedBrowsers = runCatching {
                prefs.getStringSet(PrefsKeys.KEY_KNOWN_BROWSERS, null)?.toSet().orEmpty()
            }.getOrDefault(emptySet())

            val customBypass = runCatching {
                prefs.getStringSet(PrefsKeys.KEY_BYPASS_CALLERS, null)?.toSet()
            }.getOrNull()

            val appRulesRaw = runCatching {
                prefs.getString(PrefsKeys.KEY_APP_RULES, "")
            }.getOrNull()

            val domainRulesRaw = runCatching {
                prefs.getString(PrefsKeys.KEY_DOMAIN_RULES, "")
            }.getOrNull()

            return HookConfigSnapshot(
                moduleEnabled = moduleEnabled,
                interceptCustomTabs = interceptCustomTabs,
                stripCustomTabsExtras = stripCustomTabsExtras,
                interceptInAppWebView = interceptInAppWebView,
                portalBrowser = portalBrowser,
                cleanTrackingParams = cleanTrackingParams,
                knownBrowsers = PrefsKeys.BUILTIN_KNOWN_BROWSERS + syncedBrowsers,
                appRules = RuleCodec.decodeAppRules(appRulesRaw),
                domainRules = RuleCodec.decodeDomainRules(domainRulesRaw),
                bypassCallers = customBypass ?: PrefsKeys.DEFAULT_BYPASS_CALLERS
            )
        }
    }
}
