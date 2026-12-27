package io.github.yjrqz777.browserpicker.xposed

import io.github.yjrqz777.browserpicker.data.DomainRule
import io.github.yjrqz777.browserpicker.data.PrefsKeys
import io.github.yjrqz777.browserpicker.data.RuleAction
import io.github.yjrqz777.browserpicker.data.UrlCleaner
import java.util.Locale

data class InterceptRequest(
    val action: String?,
    val url: String?,
    val scheme: String? = null,
    val host: String? = null,
    val callingPackage: String? = null,
    val targetPackage: String? = null,
    val isCustomTab: Boolean = false,
    val isInAppWebView: Boolean = false,
    val isSystemResolver: Boolean = false,
    val userId: Int = 0
)

sealed class DecisionResult {
    data class Allow(val reason: String) : DecisionResult()
    data class RedirectDirect(
        val targetBrowser: String,
        val stripCustomTabs: Boolean,
        val reason: String
    ) : DecisionResult()

    data class RedirectToPicker(val reason: String) : DecisionResult()
}

object InterceptDecision {
    const val ACTION_VIEW = "android.intent.action.VIEW"

    fun decide(request: InterceptRequest, config: HookConfigSnapshot): DecisionResult {
        if (!config.moduleEnabled) {
            return DecisionResult.Allow("module_disabled")
        }

        if (request.isInAppWebView) {
            if (!config.interceptInAppWebView) {
                return DecisionResult.Allow("in_app_webview_disabled")
            }
            if (request.action != null && request.action != ACTION_VIEW) {
                return DecisionResult.Allow("non_view_action")
            }
        } else {
            if (request.action != ACTION_VIEW) {
                return DecisionResult.Allow("non_view_action")
            }
        }

        val url = request.url?.trim().orEmpty()
        if (url.isEmpty()) {
            return DecisionResult.Allow("empty_url")
        }

        val scheme = (request.scheme ?: UrlCleaner.extractScheme(url))?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            return DecisionResult.Allow("non_http_scheme")
        }

        val caller = request.callingPackage?.trim().orEmpty()
        val target = request.targetPackage?.trim().orEmpty()

        if (caller == PrefsKeys.MODULE_PACKAGE) {
            return DecisionResult.Allow("self_dispatch")
        }

        if (target == PrefsKeys.MODULE_PACKAGE) {
            return DecisionResult.Allow("target_is_module")
        }

        if (target.isEmpty()) {
            return DecisionResult.Allow("unknown_target")
        }

        if (caller.isNotEmpty() && caller in config.bypassCallers) {
            return DecisionResult.Allow("bypass_caller")
        }

        if (request.isInAppWebView) {
            if (caller in config.knownBrowsers) {
                return DecisionResult.Allow("browser_self_navigation")
            }
        } else if (request.isSystemResolver) {
            if (caller in config.knownBrowsers) {
                return DecisionResult.Allow("browser_self_navigation")
            }
        } else {
            if (caller.isNotEmpty() && caller == target) {
                return DecisionResult.Allow("browser_self_navigation")
            }
            if (target !in config.knownBrowsers) {
                return DecisionResult.Allow("non_browser_target")
            }
            if (request.isCustomTab && !config.interceptCustomTabs) {
                return DecisionResult.Allow("custom_tabs_disabled")
            }
        }

        val forceRewrite = request.isInAppWebView || request.isSystemResolver

        if (caller in PrefsKeys.PORTAL_PACKAGES && config.portalBrowser.isNotBlank()) {
            return if (config.portalBrowser == PrefsKeys.PORTAL_ACTION_BYPASS) {
                DecisionResult.Allow("portal_rule_bypass")
            } else {
                resolveDirectDecision(
                    desiredBrowser = config.portalBrowser,
                    currentTarget = target,
                    isCustomTab = request.isCustomTab,
                    stripCustomTabs = config.stripCustomTabsExtras,
                    forceRewrite = forceRewrite,
                    directReason = "portal_rule_direct",
                    sameTargetReason = "portal_rule_already_target"
                )
            }
        }

        val appRule = if (caller.isNotEmpty()) {
            config.appRules.firstOrNull { it.callerPackage == caller }
        } else {
            null
        }

        if (appRule?.action == RuleAction.BYPASS) {
            return DecisionResult.Allow("app_rule_bypass")
        }

        val host = request.host ?: UrlCleaner.extractHost(url)
        val domainRule = DomainRule.bestMatch(config.domainRules, host)

        if (domainRule != null) {
            return when (domainRule.action) {
                RuleAction.BYPASS -> DecisionResult.Allow("domain_rule_bypass")
                RuleAction.ASK -> DecisionResult.RedirectToPicker("domain_rule_ask")
                // 普通应用可能只支持部分路径。由选择窗进程重新检查完整链接，不能当浏览器强制跳转。
                RuleAction.OPEN_APP -> when {
                    caller == domainRule.targetBrowser -> DecisionResult.Allow("link_app_self_navigation")
                    domainRule.preferredApp(host, caller) == null -> DecisionResult.RedirectToPicker("direct_rule_missing_target")
                    else -> DecisionResult.RedirectToPicker(PrefsKeys.REASON_DOMAIN_APP)
                }
                RuleAction.DIRECT -> resolveDirectDecision(
                    desiredBrowser = domainRule.targetBrowser,
                    currentTarget = target,
                    isCustomTab = request.isCustomTab,
                    stripCustomTabs = config.stripCustomTabsExtras,
                    forceRewrite = forceRewrite,
                    directReason = "domain_rule_direct",
                    sameTargetReason = "domain_rule_already_target"
                )
            }
        }

        if (appRule != null) {
            return when (appRule.action) {
                RuleAction.BYPASS -> DecisionResult.Allow("app_rule_bypass")
                RuleAction.ASK, RuleAction.OPEN_APP -> DecisionResult.RedirectToPicker("app_rule_ask")
                RuleAction.DIRECT -> resolveDirectDecision(
                    desiredBrowser = appRule.targetBrowser,
                    currentTarget = target,
                    isCustomTab = request.isCustomTab,
                    stripCustomTabs = config.stripCustomTabsExtras,
                    forceRewrite = forceRewrite,
                    directReason = "app_rule_direct",
                    sameTargetReason = "app_rule_already_target"
                )
            }
        }

        val defaultReason = when {
            request.isInAppWebView -> "in_app_webview_intercept"
            request.isSystemResolver -> "system_resolver_intercept"
            else -> "default_browser_intercept"
        }
        return DecisionResult.RedirectToPicker(defaultReason)
    }

    private fun resolveDirectDecision(
        desiredBrowser: String?,
        currentTarget: String,
        isCustomTab: Boolean,
        stripCustomTabs: Boolean,
        forceRewrite: Boolean,
        directReason: String,
        sameTargetReason: String
    ): DecisionResult {
        val browser = desiredBrowser?.trim().orEmpty()
        if (browser.isEmpty()) {
            return DecisionResult.RedirectToPicker("direct_rule_missing_target")
        }
        val shouldStrip = isCustomTab && stripCustomTabs
        if (!forceRewrite && browser == currentTarget && !shouldStrip) {
            return DecisionResult.Allow(sameTargetReason)
        }
        return DecisionResult.RedirectDirect(
            targetBrowser = browser,
            stripCustomTabs = shouldStrip,
            reason = directReason
        )
    }
}
