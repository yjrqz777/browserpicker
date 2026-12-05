package io.yjrqz777.libxposed.browserpicker.data

import java.util.Locale

enum class RuleAction {
    ASK,
    DIRECT,
    BYPASS;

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
        fun normalizeHost(host: String?): String? {
            val trimmed = host?.trim()?.trimEnd('.')?.lowercase(Locale.ROOT)
            return if (trimmed.isNullOrEmpty()) null else trimmed
        }

        fun normalizeDomainPattern(pattern: String): String {
            var p = pattern.trim().lowercase(Locale.ROOT)
            if (p.startsWith("http://")) p = p.removePrefix("http://")
            if (p.startsWith("https://")) p = p.removePrefix("https://")
            val slashIdx = p.indexOf('/')
            if (slashIdx >= 0) p = p.substring(0, slashIdx)
            val colonIdx = p.indexOf(':')
            if (colonIdx >= 0) p = p.substring(0, colonIdx)
            return p.trimEnd('.')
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
            if (pair.isEmpty()) return@filter false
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
}
