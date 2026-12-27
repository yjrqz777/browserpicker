package io.github.yjrqz777.browserpicker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleModelsTest {
    @Test
    fun remembersOnlyCheckedAndSuccessfullyOpenedAppForExactHost() {
        val url = "https://WWW.Example.org:443/video/123?share=yes"
        fun choice(checked: Boolean, launched: Boolean) =
            DomainRule.forSelection(url, RuleAction.OPEN_APP, "app.video", checked, launched)
        assertEquals(null, choice(false, true))
        assertEquals(null, choice(true, false))
        assertEquals(DomainRule("www.example.org", RuleAction.OPEN_APP, "app.video"), choice(true, true))
        assertEquals(null, DomainRule.forSelection(url, RuleAction.BYPASS, null, true, false))
        assertEquals(DomainRule("www.example.org", RuleAction.BYPASS),
            DomainRule.forSelection(url, RuleAction.BYPASS, null, true, true))
    }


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

    @Test
    fun normalizesPastedUrlsAndPreservesIpv6Rules() {
        assertEquals("example.com", DomainRule.normalizeDomainPattern("https://example.COM?x=1"))
        assertEquals("example.com", DomainRule.normalizeDomainPattern("example.com#intro"))
        val host = UrlCleaner.extractHost("https://[2001:db8::1]:443/a")!!
        val rule = DomainRule(host, RuleAction.ASK)
        assertEquals(listOf(rule), RuleCodec.decodeDomainRules(RuleCodec.encodeDomainRules(listOf(rule))))
        assertTrue(rule.matches("2001:db8::1"))
        assertFalse(rule.matches("2001:db8::2"))
        assertTrue(DomainRule.isValidPattern("*.例子.测试"))
        for (invalid in listOf("https://", "*.", "ex.*.com", "a..b", "bad host")) {
            assertFalse(DomainRule.isValidPattern(invalid))
        }
    }

    @Test
    fun pickerRequiresAWebLinkWithAHost() {
        assertTrue(UrlCleaner.isWebUrl("HTTPS://example.com/a"))
        assertFalse(UrlCleaner.isWebUrl("https:///missing"))
        assertFalse(UrlCleaner.isWebUrl("http://bad host"))
        assertFalse(UrlCleaner.isWebUrl("file:///test"))
    }

    @Test
    fun preservesQueryEncodingInsideRedirects() {
        val single = "https%3A%2F%2Fexample.com%2F%3Fq%3Da%2526b%252Bc"
        for (encoded in listOf(single, single.replace("%", "%25"))) {
            assertEquals(
                "https://example.com/?q=a%26b%2Bc",
                UrlCleaner.unwrapRedirectUrl("https://link.zhihu.com/?target=$encoded")
            )
        }
        val original = "https://example.com/?a=1&&b=2&"
        assertEquals(original, UrlCleaner.cleanTrackingParams(original))
    }
}
