package io.github.yjrqz777.browserpicker.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

enum class RuleAction {
    ASK,
    DIRECT,
    BYPASS,
    OPEN_APP;

    companion object {
        fun fromString(raw: String?): RuleAction {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ASK
        }
    }
}

data class AppRule(
    val callerPackage: String,
    val action: RuleAction,
    val targetBrowser: String? = null
) {
    fun normalized(): AppRule = copy(
        callerPackage = callerPackage.trim(),
        targetBrowser = targetBrowser?.trim()?.ifEmpty { null }
    )
}

data class DomainRule(
    val pattern: String,
    val action: RuleAction,
    val targetBrowser: String? = null
) {
    fun normalized(): DomainRule = copy(
        pattern = normalizeDomainPattern(pattern),
        targetBrowser = targetBrowser?.trim()?.ifEmpty { null }
    )

    /** 应用选择只对当前精确主机生效，应用自己回退到浏览器时不再转回应用。 */
    fun preferredApp(host: String?, caller: String?): String? {
        if (action != RuleAction.OPEN_APP || pattern != normalizeHost(host)) return null
        return targetBrowser?.takeUnless { it.isBlank() || it == caller }
    }

    fun matches(host: String?): Boolean {
        val normalizedHost = normalizeHost(host) ?: return false
        val normalizedPattern = normalizeDomainPattern(pattern)
        if (normalizedPattern.isEmpty()) return false
        return if (normalizedPattern.startsWith("*.")) {
            val suffix = normalizedPattern.substring(2)
            suffix.isNotEmpty() && (normalizedHost == suffix || normalizedHost.endsWith(".$suffix"))
        } else {
            normalizedHost == normalizedPattern
        }
    }

    fun specificityScore(): Int {
        val normalizedPattern = normalizeDomainPattern(pattern)
        return if (normalizedPattern.startsWith("*.")) {
            normalizedPattern.length - 2
        } else {
            10_000 + normalizedPattern.length
        }
    }

    companion object {
        fun forSelection(
            url: String, action: RuleAction, targetPackage: String?, remember: Boolean, launched: Boolean
        ): DomainRule? {
            if (!remember || !launched || !UrlCleaner.isWebUrl(url)) return null
            val host = UrlCleaner.extractHost(url) ?: return null
            return when (action) {
                RuleAction.OPEN_APP, RuleAction.DIRECT ->
                    if (targetPackage.isNullOrBlank()) null else DomainRule(host, action, targetPackage)
                RuleAction.BYPASS -> DomainRule(host, action)
                RuleAction.ASK -> null
            }
        }

        fun bestMatch(rules: List<DomainRule>, host: String?): DomainRule? {
            val normalized = normalizeHost(host) ?: return null
            return rules.asSequence().filter { it.matches(normalized) }
                .maxByOrNull { it.specificityScore() }
        }

        fun replace(rules: List<DomainRule>, rule: DomainRule): List<DomainRule> {
            val replacement = rule.normalized()
            return listOf(replacement) + rules.filterNot {
                normalizeDomainPattern(it.pattern) == replacement.pattern
            }
        }

        fun normalizeHost(host: String?): String? {
            val trimmed = host?.trim()?.trimEnd('.')?.lowercase(Locale.ROOT)
            return if (trimmed.isNullOrEmpty()) null else trimmed
        }

        fun normalizeDomainPattern(pattern: String): String {
            val authority = pattern.trim().lowercase(Locale.ROOT)
                .removePrefix("https://").removePrefix("http://")
                .substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
            val host = when {
                authority.startsWith("[") -> authority.substringAfter('[').substringBefore(']')
                authority.count { it == ':' } > 1 -> authority
                else -> authority.substringBefore(':')
            }
            return host.trimEnd('.')
        }

        fun isValidPattern(pattern: String): Boolean {
            val host = normalizeDomainPattern(pattern).removePrefix("*.")
            if (host.isBlank() || host.length > 253 || '*' in host) return false
            if (':' in host) {
                return runCatching { java.net.URI("http://[$host]").host != null }.getOrDefault(false)
            }
            return host.split('.').all { label ->
                label.length in 1..63 && !label.startsWith('-') && !label.endsWith('-') &&
                    label.all { it.isLetterOrDigit() || it == '-' || it == '_' }
            }
        }
    }
}

object RuleCodec {
    private const val FIELD_SEP = "\t"
    private const val LINE_SEP = "\n"

    fun encodeAppRules(rules: List<AppRule>): String {
        return rules
            .map { it.normalized() }
            .filter { it.callerPackage.isNotEmpty() }
            .joinToString(LINE_SEP) { rule ->
                listOf(
                    sanitizeField(rule.callerPackage),
                    rule.action.name,
                    sanitizeField(rule.targetBrowser.orEmpty())
                ).joinToString(FIELD_SEP)
            }
    }

    fun decodeAppRules(raw: String?): List<AppRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val parts = line.split(FIELD_SEP)
                val pkg = parts.getOrNull(0)?.trim().orEmpty()
                if (pkg.isEmpty()) return@mapNotNull null
                val action = RuleAction.fromString(parts.getOrNull(1))
                val target = parts.getOrNull(2)?.trim()?.ifEmpty { null }
                AppRule(callerPackage = pkg, action = action, targetBrowser = target)
            }
            .toList()
    }

    fun encodeDomainRules(rules: List<DomainRule>): String {
        return rules
            .map { it.normalized() }
            .filter { it.pattern.isNotEmpty() }
            .joinToString(LINE_SEP) { rule ->
                listOf(
                    sanitizeField(rule.pattern),
                    rule.action.name,
                    sanitizeField(rule.targetBrowser.orEmpty())
                ).joinToString(FIELD_SEP)
            }
    }

    fun decodeDomainRules(raw: String?): List<DomainRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val parts = line.split(FIELD_SEP)
                val pattern = DomainRule.normalizeDomainPattern(parts.getOrNull(0).orEmpty())
                if (pattern.isEmpty()) return@mapNotNull null
                val action = RuleAction.fromString(parts.getOrNull(1))
                val target = parts.getOrNull(2)?.trim()?.ifEmpty { null }
                DomainRule(pattern = pattern, action = action, targetBrowser = target)
            }
            .toList()
    }

    fun encodeOrder(packages: List<String>): String {
        return packages
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(",")
    }

    fun decodeOrder(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    private fun sanitizeField(value: String): String {
        return value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
    }
}

object UrlCleaner {
    private val TRACKING_PREFIXES = listOf(
        "utm_",
        "hmb_",
        "pk_",
        "mtm_"
    )

    private val TRACKING_EXACT_KEYS = setOf(
        "spm",
        "spm_id_from",
        "fbclid",
        "gclid",
        "dclid",
        "gbraid",
        "wbraid",
        "msclkid",
        "twclid",
        "igshid",
        "igsh",
        "mc_cid",
        "mc_eid",
        "ref_src",
        "vd_source",
        "share_source",
        "share_medium",
        "share_plat",
        "share_session_id",
        "share_tag",
        "si",
        "_hsenc",
        "_hsmi",
        "mkt_tok",
        "srsltid"
    )

    fun extractHost(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val schemeIdx = rawUrl.indexOf("://")
        if (schemeIdx < 0) return null
        val afterScheme = rawUrl.substring(schemeIdx + 3)
        val endIdx = afterScheme.indexOfAny(charArrayOf('/', '?', '#')).let {
            if (it >= 0) it else afterScheme.length
        }
        var authority = afterScheme.substring(0, endIdx)
        val atIdx = authority.lastIndexOf('@')
        if (atIdx >= 0) authority = authority.substring(atIdx + 1)
        if (authority.startsWith("[")) {
            val closeBracket = authority.indexOf(']')
            if (closeBracket > 0) return authority.substring(1, closeBracket).lowercase(Locale.ROOT)
        }
        val portIdx = authority.indexOf(':')
        if (portIdx >= 0) authority = authority.substring(0, portIdx)
        return DomainRule.normalizeHost(authority)
    }

    fun isWebUrl(url: String): Boolean {
        if (!url.startsWith("https://", true) && !url.startsWith("http://", true)) return false
        val host = extractHost(url) ?: return false
        return host.none { it.isWhitespace() || it.isISOControl() || it == '\\' || it == '*' }
    }

    fun extractScheme(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val colonIdx = rawUrl.indexOf(':')
        if (colonIdx <= 0) return null
        return rawUrl.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
    }

    fun cleanTrackingParams(rawUrl: String): String {
        val hashIdx = rawUrl.indexOf('#')
        val withoutFragment = if (hashIdx >= 0) rawUrl.substring(0, hashIdx) else rawUrl
        val fragment = if (hashIdx >= 0) rawUrl.substring(hashIdx) else ""

        val queryIdx = withoutFragment.indexOf('?')
        if (queryIdx < 0) return rawUrl

        val base = withoutFragment.substring(0, queryIdx)
        val query = withoutFragment.substring(queryIdx + 1)
        if (query.isEmpty()) return rawUrl

        val keptParams = query.split('&').filter { pair ->
            if (pair.isEmpty()) return@filter true
            val eqIdx = pair.indexOf('=')
            val key = (if (eqIdx >= 0) pair.substring(0, eqIdx) else pair)
                .trim()
                .lowercase(Locale.ROOT)
            !isTrackingKey(key)
        }

        return if (keptParams.isEmpty()) {
            base + fragment
        } else {
            "$base?${keptParams.joinToString("&")}$fragment"
        }
    }

    private fun isTrackingKey(keyLower: String): Boolean {
        if (keyLower in TRACKING_EXACT_KEYS) return true
        return TRACKING_PREFIXES.any { prefix -> keyLower.startsWith(prefix) }
    }

    private val REDIRECT_WRAPPER_HOSTS = setOf(
        "wx.mail.qq.com",
        "mail.qq.com",
        "weixin110.qq.com",
        "c.pc.qq.com",
        "link.zhihu.com",
        "link.juejin.cn",
        "link.csdn.net",
        "weibo.cn"
    )

    private val REDIRECT_PATH_KEYWORDS = listOf(
        "xmsafejump",
        "xmspamcheck",
        "safejump",
        "safelink",
        "sinaurl",
        "middle",
        "redirect",
        "jump"
    )

    private val REDIRECT_PARAM_KEYS = listOf(
        "url",
        "target",
        "target_url",
        "jump_url",
        "redirect",
        "redirect_url",
        "u",
        "to",
        "link",
        "dest",
        "pfurl"
    )

    fun isRedirectWrapperUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val host = extractHost(rawUrl) ?: return false
        val lowerUrl = rawUrl.lowercase(Locale.ROOT)
        if (host in REDIRECT_WRAPPER_HOSTS) {
            return REDIRECT_PATH_KEYWORDS.any { lowerUrl.contains(it) } ||
                host == "link.zhihu.com" ||
                host == "link.juejin.cn" ||
                host == "link.csdn.net"
        }
        return false
    }

    fun unwrapRedirectUrl(rawUrl: String, maxDepth: Int = 2): String {
        var current = rawUrl.trim()
        repeat(maxDepth) {
            if (!isRedirectWrapperUrl(current)) return current
            val extracted = extractEmbeddedUrlFromQuery(current) ?: return current
            if (extracted == current) return current
            current = extracted
        }
        return current
    }

    private fun extractEmbeddedUrlFromQuery(rawUrl: String): String? {
        val hashIdx = rawUrl.indexOf('#')
        val withoutFragment = if (hashIdx >= 0) rawUrl.substring(0, hashIdx) else rawUrl
        val queryIdx = withoutFragment.indexOf('?')
        if (queryIdx < 0) return null
        val query = withoutFragment.substring(queryIdx + 1)
        if (query.isEmpty()) return null

        val params = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val key = pair.substring(0, eqIdx).trim().lowercase(Locale.ROOT)
            val rawVal = pair.substring(eqIdx + 1).trim()
            if (rawVal.isNotEmpty()) {
                params[key] = rawVal
            }
        }

        for (key in REDIRECT_PARAM_KEYS) {
            val rawVal = params[key] ?: continue
            val decoded = decodeUrlSafely(rawVal)
            if (decoded.startsWith("http://", ignoreCase = true) ||
                decoded.startsWith("https://", ignoreCase = true)
            ) {
                return decoded
            }
        }
        return null
    }

    private fun decodeUrlSafely(value: String): String {
        var result = value
        repeat(2) {
            // 已还原到网页链接时，继续解码会破坏查询值里的 %26、%2B 等转义。
            if (isWebUrl(result)) return result
            val decoded = runCatching {
                URLDecoder.decode(result, StandardCharsets.UTF_8.name())
            }.getOrDefault(result)
            if (decoded == result) return result
            result = decoded.trim()
        }
        return result
    }
}
