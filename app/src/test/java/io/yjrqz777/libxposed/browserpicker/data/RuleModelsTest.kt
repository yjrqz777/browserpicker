package io.yjrqz777.libxposed.browserpicker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleModelsTest {

    @Test
    fun encodesAndDecodesRulesRoundTrip() {
        val appRules = listOf(
            AppRule("com.tencent.mm", RuleAction.ASK),
            AppRule("com.coolapk.market", RuleAction.DIRECT, "mark.via"),
            AppRule("com.eg.android.AlipayGphone", RuleAction.BYPASS)
        )
        val encodedApps = RuleCodec.encodeAppRules(appRules)
        assertEquals(appRules, RuleCodec.decodeAppRules(encodedApps))

        val domainRules = listOf(
            DomainRule("*.github.com", RuleAction.DIRECT, "com.android.chrome"),
            DomainRule("example.org", RuleAction.BYPASS)
        )
        val encodedDomains = RuleCodec.encodeDomainRules(domainRules)
        assertEquals(domainRules, RuleCodec.decodeDomainRules(encodedDomains))
    }

    @Test
    fun matchesWildcardAndExactDomains() {
        val wildcard = DomainRule("*.github.com", RuleAction.DIRECT, "mark.via")
        assertTrue(wildcard.matches("github.com"))
        assertTrue(wildcard.matches("api.github.com"))
        assertTrue(wildcard.matches("a.b.github.com"))
        assertFalse(wildcard.matches("notgithub.com"))

        val exact = DomainRule("https://Example.COM/path", RuleAction.ASK)
        assertTrue(exact.matches("example.com"))
        assertFalse(exact.matches("sub.example.com"))
    }

    @Test
    fun cleansCommonTrackingParamsAndPreservesFragment() {
        val dirty = "https://example.com/post?id=42&utm_source=wechat&utm_medium=social&spm=1001&keep=1#section"
        val cleaned = UrlCleaner.cleanTrackingParams(dirty)
        assertEquals("https://example.com/post?id=42&keep=1#section", cleaned)

        val onlyTracking = "https://example.com/post?fbclid=xyz&gclid=abc#top"
        assertEquals("https://example.com/post#top", UrlCleaner.cleanTrackingParams(onlyTracking))
    }

    @Test
    fun detectsAndUnwrapsRedirectWrapperUrls() {
        val qqMailBare = "https://wx.mail.qq.com/xmspamcheck/xmsafejump"
        assertTrue(UrlCleaner.isRedirectWrapperUrl(qqMailBare))

        val qqMailWrapped = "https://wx.mail.qq.com/xmspamcheck/xmsafejump?url=https%3A%2F%2Fgithub.com%2Fsettings%2Fsecurity-log"
        assertEquals(
            "https://github.com/settings/security-log",
            UrlCleaner.unwrapRedirectUrl(qqMailWrapped)
        )

        val normal = "https://github.com/contact"
        assertFalse(UrlCleaner.isRedirectWrapperUrl(normal))
        assertEquals(normal, UrlCleaner.unwrapRedirectUrl(normal))
    }
}
