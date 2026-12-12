package io.github.yjrqz777.browserpicker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkAppTest {
    @Test
    fun packageHintsAreLimitedToMatchingHosts() {
        assertEquals("tv.danmaku.bili", linkPackageHint("b23.tv"))
        assertEquals("tv.danmaku.bili", linkPackageHint("www.bilibili.com"))
        assertNull(linkPackageHint("www.bilibili.com.example.org"))
        assertNull(linkPackageHint("notb23.tv"))
    }

    @Test
    fun exactHostDoesNotAcceptOtherDomains() {
        assertTrue(matchesAppHost("B23.TV", "b23.tv"))
        assertFalse(matchesAppHost("b23.tv.example.org", "b23.tv"))
        assertFalse(matchesAppHost("other.b23.tv", "b23.tv"))
    }

    @Test
    fun wildcardRequiresASubdomainBoundary() {
        assertTrue(matchesAppHost("www.bilibili.com", "*.bilibili.com"))
        assertTrue(matchesAppHost("a.b.example.org", "*.example.org"))
        assertFalse(matchesAppHost("bilibili.com", "*.bilibili.com"))
        assertFalse(matchesAppHost("notbilibili.com", "*.bilibili.com"))
    }

    @Test
    fun genericHandlersAreNotDirectTargets() {
        for (authority in listOf("", "*", "*.com", "*example.com")) {
            assertFalse(matchesAppHost("www.example.com", authority))
        }
    }
}
