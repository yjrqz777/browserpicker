package io.yjrqz777.libxposed.browserpicker.xposed

import io.yjrqz777.libxposed.browserpicker.data.DomainRule
import io.yjrqz777.libxposed.browserpicker.data.PrefsKeys
import io.yjrqz777.libxposed.browserpicker.data.RuleAction
import io.yjrqz777.libxposed.browserpicker.data.UrlCleaner
import java.util.Locale

data class InterceptRequest(
    val action: String?,
    val url: String?,
    val scheme: String? = null,
    val host: String? = null,
    val callingPackage: String? = null,
    val targetPackage: String? = null,
    val isCustomTab: Boolean = false,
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

        if (request.action != ACTION_VIEW) {
            return DecisionResult.Allow("non_view_action")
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

        if (caller.isNotEmpty() && caller == target) {
            return DecisionResult.Allow("browser_self_navigation")
        }

        if (caller.isNotEmpty() && caller in config.bypassCallers) {
            return DecisionResult.Allow("bypass_caller")
        }

        if (target !in config.knownBrowsers) {
            return DecisionResult.Allow("non_browser_target")
        }

        if (request.isCustomTab && !config.interceptCustomTabs) {
            return DecisionResult.Allow("custom_tabs_disabled")
        }

        val appRule = if (caller.isNotEmpty()) {
            config.appRules.firstOrNull { it.callerPackage == caller }
        } else {
            null
        }

        if (appRule?.action == RuleAction.BYPASS) {
            return DecisionResult.Allow("app_rule_bypass")
        }

        val host = DomainRule.normalizeHost(request.host ?: UrlCleaner.extractHost(url))
        val domainRule = if (host != null) {
            config.domainRules
                .filter { it.matches(host) }
                .maxByOrNull { it.specificityScore() }
        } else {
            null
        }

        if (domainRule != null) {
            return when (domainRule.action) {
                RuleAction.BYPASS -> DecisionResult.Allow("domain_rule_bypass")
                RuleAction.ASK -> DecisionResult.RedirectToPicker("domain_rule_ask")
                RuleAction.DIRECT -> resolveDirectDecision(
                    desiredBrowser = domainRule.targetBrowser,
                    currentTarget = target,
                    isCustomTab = request.isCustomTab,
                    stripCustomTabs = config.stripCustomTabsExtras,
                    directReason = "domain_rule_direct",
                    sameTargetReason = "domain_rule_already_target"
                )
            }
        }

        if (appRule != null) {
            return when (appRule.action) {
                RuleAction.BYPASS -> DecisionResult.Allow("app_rule_bypass")
                RuleAction.ASK -> DecisionResult.RedirectToPicker("app_rule_ask")
                RuleAction.DIRECT -> resolveDirectDecision(
                    desiredBrowser = appRule.targetBrowser,
                    currentTarget = target,
                    isCustomTab = request.isCustomTab,
                    stripCustomTabs = config.stripCustomTabsExtras,
                    directReason = "app_rule_direct",
                    sameTargetReason = "app_rule_already_target"
                )
            }
        }

        return DecisionResult.RedirectToPicker("default_browser_intercept")
    }

    private fun resolveDirectDecision(
        desiredBrowser: String?,
        currentTarget: String,
        isCustomTab: Boolean,
        stripCustomTabs: Boolean,
        directReason: String,
        sameTargetReason: String
    ): DecisionResult {
        val browser = desiredBrowser?.trim().orEmpty()
        if (browser.isEmpty()) {
            return DecisionResult.RedirectToPicker("direct_rule_missing_target")
        }
        val shouldStrip = isCustomTab && stripCustomTabs
        if (browser == currentTarget && !shouldStrip) {
            return DecisionResult.Allow(sameTargetReason)
        }
        return DecisionResult.RedirectDirect(
            targetBrowser = browser,
            stripCustomTabs = shouldStrip,
            reason = directReason
        )
    }
}
