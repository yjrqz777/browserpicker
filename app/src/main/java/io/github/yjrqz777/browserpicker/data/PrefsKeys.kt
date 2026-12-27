package io.github.yjrqz777.browserpicker.data

object PrefsKeys {
    const val MODULE_PACKAGE = "io.github.yjrqz777.browserpicker"
    const val PICKER_ACTIVITY_CLASS = "io.github.yjrqz777.browserpicker.ui.picker.PickerActivity"

    const val PREFS_GROUP = "config"
    const val LOCAL_FALLBACK_PREFS = "browserpicker_local_config"
    const val LOCAL_LOG_PREFS = "browserpicker_logs"

    const val KEY_MODULE_ENABLED = "module_enabled"
    const val KEY_INTERCEPT_CUSTOM_TABS = "intercept_custom_tabs"
    const val KEY_STRIP_CUSTOM_TABS_EXTRAS = "strip_custom_tabs_extras"
    const val KEY_INTERCEPT_IN_APP_WEBVIEW = "intercept_in_app_webview"
    const val KEY_PORTAL_BROWSER = "portal_browser"
    const val KEY_CLEAN_TRACKING_PARAMS = "clean_tracking_params"
    const val KEY_HIDDEN_BROWSERS = "hidden_browsers"
    const val KEY_BROWSER_ORDER = "browser_order"
    const val KEY_EXTRA_BROWSERS = "extra_browsers"
    // 旧缓存包含所有声明网页链接的应用，不能继续用于判断浏览器。
    const val KEY_KNOWN_BROWSERS = "known_browsers_v2"
    const val KEY_APP_RULES = "app_rules"
    const val KEY_DOMAIN_RULES = "domain_rules"
    const val KEY_BYPASS_CALLERS = "bypass_callers"

    const val DEFAULT_MODULE_ENABLED = true
    const val DEFAULT_INTERCEPT_CUSTOM_TABS = false
    const val DEFAULT_STRIP_CUSTOM_TABS_EXTRAS = true
    const val DEFAULT_INTERCEPT_IN_APP_WEBVIEW = true
    const val DEFAULT_CLEAN_TRACKING_PARAMS = false

    const val PORTAL_ACTION_ASK = ""
    const val PORTAL_ACTION_BYPASS = "__BYPASS__"

    val PORTAL_PACKAGES: Set<String> = setOf(
        "com.miui.contentextension",
        "com.xiaomi.contentextension",
        "com.xiaomi.aiasst.vision"
    )

    val SYSTEM_RESOLVER_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.intentresolver",
        "com.miui.resolver",
        "com.xiaomi.resolver"
    )

    val SYSTEM_RESOLVER_ACTIVITY_KEYWORDS: List<String> = listOf(
        "resolveractivity",
        "chooseractivity"
    )

    const val ACTION_REPLAY_BYPASS = "io.github.yjrqz777.browserpicker.action.REPLAY_BYPASS"

    const val EXTRA_ORIGINAL_URL = "io.yjrqz777.browserpicker.extra.ORIGINAL_URL"
    const val EXTRA_CALLING_PACKAGE = "io.yjrqz777.browserpicker.extra.CALLING_PACKAGE"
    const val EXTRA_ORIGINAL_TARGET_PACKAGE = "io.yjrqz777.browserpicker.extra.ORIGINAL_TARGET_PACKAGE"
    const val EXTRA_ORIGINAL_TARGET_ACTIVITY = "io.yjrqz777.browserpicker.extra.ORIGINAL_TARGET_ACTIVITY"
    const val EXTRA_BYPASS_TOKEN = "io.yjrqz777.browserpicker.extra.BYPASS_TOKEN"
    const val EXTRA_REMEMBER_DOMAIN = "io.yjrqz777.browserpicker.extra.REMEMBER_DOMAIN"
    const val EXTRA_PROFILE_SENDER = "io.yjrqz777.browserpicker.extra.PROFILE_SENDER"
    const val EXTRA_PROFILE_DEADLINE = "io.yjrqz777.browserpicker.extra.PROFILE_DEADLINE"
    const val EXTRA_IS_CUSTOM_TAB = "io.yjrqz777.browserpicker.extra.IS_CUSTOM_TAB"
    const val EXTRA_IS_IN_APP_WEBVIEW = "io.yjrqz777.browserpicker.extra.IS_IN_APP_WEBVIEW"
    const val EXTRA_SOURCE_USER_ID = "io.yjrqz777.browserpicker.extra.SOURCE_USER_ID"
    const val EXTRA_DECISION_REASON = "io.yjrqz777.browserpicker.extra.DECISION_REASON"
    const val REASON_DOMAIN_APP = "domain_rule_app"

    val IN_APP_WEBVIEW_ACTIVITY_KEYWORDS: List<String> = listOf(
        "webview",
        "webbrowser",
        "inappbrowser",
        "browseractivity",
        "webactivity",
        "webpage",
        "innerbrowser",
        "qbrowser"
    )

    val URL_EXTRA_CANDIDATE_KEYS: List<String> = listOf(
        "url",
        "rawUrl",
        "raw_url",
        "web_url",
        "webUrl",
        "link",
        "target_url",
        "load_url",
        "EXTRA_URL",
        "mUrl",
        "original_url",
        "href",
        "uri",
        "page_url",
        "open_url"
    )

    val BUILTIN_KNOWN_BROWSERS: Set<String> = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.android.browser",
        "mark.via",
        "mark.via.gp",
        "com.quark.browser",
        "com.microsoft.emmx",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "com.brave.browser",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.vivaldi.browser",
        "com.duckduckgo.mobile.android",
        "com.UCMobile",
        "com.ucmobile.intl",
        "com.tencent.mtt",
        "com.kiwibrowser.browser",
        "com.mmbox.xbrowser",
        "com.mmbox.xbrowser.pro",
        "alook.browser",
        "info.plateaukao.einkbro",
        "com.sec.android.app.sbrowser",
        "com.heytap.browser",
        "com.vivo.browser",
        "com.huawei.browser",
        "com.hihonor.browser",
        "com.yandex.browser"
    )

    val DEFAULT_BYPASS_CALLERS: Set<String> = setOf(
        "com.google.android.webview",
        "com.android.webview",
        "com.miui.securitycenter"
    )

    val CUSTOM_TABS_EXTRA_KEYS: Set<String> = setOf(
        "android.support.customtabs.extra.SESSION",
        "androidx.browser.customtabs.extra.SESSION",
        "android.support.customtabs.extra.SESSION_ID",
        "android.support.customtabs.extra.TOOLBAR_COLOR",
        "android.support.customtabs.extra.SECONDARY_TOOLBAR_COLOR",
        "android.support.customtabs.extra.TITLE_VISIBILITY",
        "android.support.customtabs.extra.EXTRA_ENABLE_INSTANT_APPS",
        "android.support.customtabs.extra.SHARE_MENU_ITEM",
        "android.support.customtabs.extra.SHARE_STATE",
        "android.support.customtabs.extra.MENU_ITEMS",
        "android.support.customtabs.extra.ACTION_BUTTON_BUNDLE",
        "android.support.customtabs.extra.EXIT_ANIMATION_BUNDLE",
        "android.support.customtabs.extra.ENABLE_URLBAR_HIDING",
        "android.support.customtabs.extra.CLOSE_BUTTON_ICON",
        "androidx.browser.customtabs.extra.COLOR_SCHEME",
        "androidx.browser.customtabs.extra.NAVIGATION_BAR_COLOR",
        "androidx.browser.customtabs.extra.INITIAL_ACTIVITY_HEIGHT_PX"
    )
}
