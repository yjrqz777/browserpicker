package io.github.yjrqz777.browserpicker.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingBypassStoreTest {

    @Test
    fun profileResumeIsBoundToOriginalCallerAndUserUntilConsumed() {
        val store = PendingBypassStore<ProfileStart>(now = { 0L })
        val request = ProfileStart("com.tencent.mm", 99910001, 999, "scan")
        val token = store.put(request)
        assertNull(store.take(token) { it.matches("com.tencent.mm", 10001, 999) })
        assertNull(store.take(token) { it.matches("com.tencent.mm", 99910001, 0) })
        assertNull(store.take(token) { it.matches("another.package", 99910001, 999) })
        assertEquals("scan", store.take(token) { it.matches("com.tencent.mm", 99910001, 999) }?.identifier)
        assertNull(store.take(token))
    }

    @Test
    fun simultaneousScansRemainDistinctAndExpireAtTheDeadline() {
        var time = 100L
        val store = PendingBypassStore<ProfileStart>(now = { time })
        val first = store.put(ProfileStart("com.tencent.mm", 99910001, 999, "first"))
        val second = store.put(ProfileStart("com.tencent.mm", 99910001, 999, "second"))
        assertEquals("second", store.take(second)?.identifier)
        time += PendingBypassStore.DEFAULT_TTL_MS
        assertNull(store.take(first))
    }

    @Test
    fun takeConsumesTokenOnlyOnce() {
        val store = PendingBypassStore<String>(now = { 1_000L })
        val token = store.put("original-request")
        assertEquals("original-request", store.take(token))
        assertNull(store.take(token))
        assertEquals(0, store.size())
    }

    @Test
    fun expiresRecordAfterTtl() {
        var currentTime = 0L
        val store = PendingBypassStore<String>(ttlMs = 1_000L, now = { currentTime })
        val token = store.put("payload")
        currentTime = 500L
        assertEquals("payload", store.take(token))

        val secondToken = store.put("payload-2")
        currentTime = 3_000L
        assertNull(store.take(secondToken))
    }

    @Test
    fun evictsOldestRecordWhenCapacityExceeded() {
        val store = PendingBypassStore<String>(maxEntries = 2, now = { 0L })
        val first = store.put("first")
        val second = store.put("second")
        val third = store.put("third")
        assertEquals(2, store.size())
        assertNull(store.take(first))
        assertEquals("second", store.take(second))
        assertEquals("third", store.take(third))
    }

    @Test
    fun unknownTokenReturnsNull() {
        val store = PendingBypassStore<String>(now = { 0L })
        assertNull(store.take("missing-token"))
    }

    @Test
    fun clearRemovesAllRecords() {
        val store = PendingBypassStore<String>(now = { 0L })
        store.put("a")
        store.put("b")
        store.clear()
        assertEquals(0, store.size())
    }
}
