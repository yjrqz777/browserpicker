package io.yjrqz777.libxposed.browserpicker.xposed

import io.yjrqz777.libxposed.browserpicker.data.AppRule
import io.yjrqz777.libxposed.browserpicker.data.DomainRule
import io.yjrqz777.libxposed.browserpicker.data.PrefsKeys
import io.yjrqz777.libxposed.browserpicker.data.RuleAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InterceptDecisionTest {

    private val defaultConfig = HookConfigSnapshot(
        moduleEnabled = true,
        interceptCustomTabs = false,
        stripCustomTabsExtras = true,
        knownBrowsers = setOf(
            "com.android.chrome",
            "com.android.browser",
            "mark.via",
            "com.quark.browser"
        )
    )

    @Test
    fun allowsWhenModuleDisabled() {
        val result = InterceptDecision.decide(
            InterceptRequest(
                action = InterceptDecision.ACTION_VIEW,
                url = "https://example.com",
                callingPackage = "com.tencent.mm",
                targetPackage = "com.android.chrome"
            ),
            defaultConfig.copy(moduleEnabled = false)
        )
        assertEquals(DecisionResult.Allow("module_disabled"), result)
    }

    @Test
    fun interceptsStandardBrowserLink() {
        val result = InterceptDecision.decide(
            InterceptRequest(
                action = InterceptDecision.ACTION_VIEW,
                url = "https://example.com/path",
                callingPackage = "com.tencent.mm",
                targetPackage = "com.android.chrome"
            ),
            defaultConfig
        )
        assertTrue(result is DecisionResult.RedirectToPicker)
    }

    @Test
    fun allowsNonBrowserAppLinks() {
        val result = InterceptDecision.decide(
            InterceptRequest(
                action = InterceptDecision.ACTION_VIEW,
                url = "https://b23.tv/abc",
                callingPackage = "com.tencent.mm",
                targetPackage = "tv.danmaku.bili"
            ),
            defaultConfig
        )
        assertEquals(DecisionResult.Allow("non_browser_target"), result)
    }

    @Test
    fun allowsNonHttpScheme() {
        val result = InterceptDecision.decide(
            InterceptRequest(
                action = InterceptDecision.ACTION_VIEW,
                url = "mailto:test@example.com",
                callingPackage = "com.tencent.mm",
                targetPackage = "com.android.chrome"
            ),
            defaultConfig
        )
        assertEquals(DecisionResult.Allow("non_http_scheme"), result)
    }

    @Test
    fun allowsSelfDispatchToPreventLoop() {
        val result = InterceptDecision.decide(
            InterceptRequest(
                action = InterceptDecision.ACTION_VIEW,
                url = "https://example.com",
                callingPackage = PrefsKeys.MODULE_PACKAGE,
                targetPackage = "com.android.chrome"
            ),
            defaultConfig
        )
        assertEquals(DecisionResult.Allow("self_dispatch"), result)
    }

    @Test
    fun allowsBrowserSelfNavigation() {
        val result = InterceptDecision.decide(
            InterceptRequest(
                action = InterceptDecision.ACTION_VIEW,
                url = "https://example.com",
                callingPackage = "com.android.chrome",
                targetPackage = "com.android.chrome"
            ),
            defaultConfig
        )
        assertEquals(DecisionResult.Allow("browser_self_navigation"), result)
    }

    @Test
    fun respectsCustomTabsSwitch() {
        val request = InterceptRequest(
            action = InterceptDecision.ACTION_VIEW,
            url = "https://example.com",
            callingPackage = "org.telegram.messenger",
            targetPackage = "com.android.chrome",
            isCustomTab = true
        )
        assertEquals(
            DecisionResult.Allow("custom_tabs_disabled"),
            InterceptDecision.decide(request, defaultConfig.copy(interceptCustomTabs = false))
        )
        assertTrue(
            InterceptDecision.decide(request, defaultConfig.copy(interceptCustomTabs = true))
                is DecisionResult.RedirectToPicker
        )
    }

    @Test
    fun appliesDomainRuleAndWildcardPriority() {
        val config = defaultConfig.copy(
            domainRules = listOf(
                DomainRule("*.github.com", RuleAction.DIRECT, "mark.via"),
                DomainRule("gist.github.com", RuleAction.DIRECT, "com.quark.browser")
            )
        )
        val wildcardResult = InterceptDecision.decide(
            InterceptRequest(
                action = InterceptDecision.ACTION_VIEW,
                url = "https://docs.github.com/en",
                callingPackage = "com.tencent.mm",
                targetPackage = "com.android.chrome"
            ),
            config
        )
        assertEquals(
            DecisionResult.RedirectDirect("mark.via", false, "domain_rule_direct"),
            wildcardResult
        )

        val exactResult = InterceptDecision.decide(
            InterceptRequest(
                action = InterceptDecision.ACTION_VIEW,
                url = "https://gist.github.com/user/123",
                callingPackage = "com.tencent.mm",
                targetPackage = "com.android.chrome"
            ),
            config
        )
        assertEquals(
            DecisionResult.RedirectDirect("com.quark.browser", false, "domain_rule_direct"),
            exactResult
        )
    }

    @Test
    fun appliesAppRuleBypassAndDirect() {
        val config = defaultConfig.copy(
            appRules = listOf(
                AppRule("com.eg.android.AlipayGphone", RuleAction.BYPASS),
                AppRule("com.coolapk.market", RuleAction.DIRECT, "mark.via")
            )
        )
        assertEquals(
            DecisionResult.Allow("app_rule_bypass"),
            InterceptDecision.decide(
                InterceptRequest(
                    action = InterceptDecision.ACTION_VIEW,
                    url = "https://example.com",
                    callingPackage = "com.eg.android.AlipayGphone",
                    targetPackage = "com.android.browser"
                ),
                config
            )
        )
        assertEquals(
            DecisionResult.RedirectDirect("mark.via", false, "app_rule_direct"),
            InterceptDecision.decide(
                InterceptRequest(
                    action = InterceptDecision.ACTION_VIEW,
                    url = "https://example.com",
                    callingPackage = "com.coolapk.market",
                    targetPackage = "com.android.chrome"
                ),
                config
            )
        )
    }

    @Test
    fun interceptsInAppWebViewFromNonBrowserAppWhenEnabled() {
        val request = InterceptRequest(
            action = null,
            url = "https://github.com/settings/security-log",
            callingPackage = "com.tencent.androidqqmail",
            targetPackage = "com.tencent.androidqqmail",
            isInAppWebView = true
        )
        assertEquals(
            DecisionResult.RedirectToPicker("in_app_webview_intercept"),
            InterceptDecision.decide(request, defaultConfig.copy(interceptInAppWebView = true))
        )
        assertEquals(
            DecisionResult.Allow("in_app_webview_disabled"),
            InterceptDecision.decide(request, defaultConfig.copy(interceptInAppWebView = false))
        )
    }

    @Test
    fun neverInterceptsBrowserOwnWebView() {
        val request = InterceptRequest(
            action = null,
            url = "https://example.com",
            callingPackage = "com.android.chrome",
            targetPackage = "com.android.chrome",
            isInAppWebView = true
        )
        assertEquals(
            DecisionResult.Allow("browser_self_navigation"),
            InterceptDecision.decide(request, defaultConfig.copy(interceptInAppWebView = true))
        )
    }

    @Test
    fun interceptsSystemResolverDirectly() {
        val request = InterceptRequest(
            action = InterceptDecision.ACTION_VIEW,
            url = "https://github.com/contact",
            callingPackage = "com.miui.contentextension",
            targetPackage = "android",
            isSystemResolver = true
        )
        assertEquals(
            DecisionResult.RedirectToPicker("system_resolver_intercept"),
            InterceptDecision.decide(request, defaultConfig)
        )
    }

    @Test
    fun appliesPortalDedicatedBrowserSetting() {
        val request = InterceptRequest(
            action = InterceptDecision.ACTION_VIEW,
            url = "https://github.com/contact",
            callingPackage = "com.miui.contentextension",
            targetPackage = "android",
            isSystemResolver = true
        )
        assertEquals(
            DecisionResult.RedirectDirect("mark.via", false, "portal_rule_direct"),
            InterceptDecision.decide(request, defaultConfig.copy(portalBrowser = "mark.via"))
        )
        assertEquals(
            DecisionResult.Allow("portal_rule_bypass"),
            InterceptDecision.decide(request, defaultConfig.copy(portalBrowser = PrefsKeys.PORTAL_ACTION_BYPASS))
        )
    }
}
