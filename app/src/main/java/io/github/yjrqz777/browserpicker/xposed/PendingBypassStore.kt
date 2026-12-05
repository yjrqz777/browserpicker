package io.github.yjrqz777.browserpicker.xposed

/**
 * `system_server` 侧一次性放行令牌存储。
 *
 * 拦截网页跳转时，把完整的原始请求（含原 Intent、解析结果与原调用者身份）暂存在
 * `system_server` 内存中，只把一个令牌交给模块界面。用户点击「按原方式放行」后，
 * 模块把令牌回传给 `system_server`，由系统进程原位恢复原始跳转，
 * 从而绕开跨进程重放私有 Activity 与双开用户选择框。
 *
 * 纯 Kotlin 实现（不含 Android 依赖），便于单元测试校验过期、容量与一次性消费行为。
 */
class PendingBypassStore<T>(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val now: () -> Long = { System.currentTimeMillis() }
) {

    companion object {
        const val DEFAULT_MAX_ENTRIES = 16
        const val DEFAULT_TTL_MS = 60_000L
    }

    private data class Entry<T>(
        val token: String,
        val payload: T,
        val createdAtMs: Long
    )

    private val lock = Any()
    private val records = LinkedHashMap<String, Entry<T>>()
    private var counter = 0L

    fun put(payload: T): String = synchronized(lock) {
        purgeExpiredLocked()
        counter += 1
        val timestamp = now()
        val token = "bp-$counter-$timestamp"
        records[token] = Entry(token, payload, timestamp)
        while (records.size > maxEntries) {
            val oldestToken = records.keys.firstOrNull() ?: break
            records.remove(oldestToken)
        }
        token
    }

    /**
     * 取出并删除令牌对应的原始请求；过期或不存在时返回 null。
     */
    fun take(token: String): T? = synchronized(lock) {
        purgeExpiredLocked()
        val entry = records.remove(token) ?: return null
        if (now() - entry.createdAtMs > ttlMs) return null
        entry.payload
    }

    fun size(): Int = synchronized(lock) {
        purgeExpiredLocked()
        records.size
    }

    fun clear() {
        synchronized(lock) { records.clear() }
    }

    private fun purgeExpiredLocked() {
        val current = now()
        val expired = records.values
            .filter { current - it.createdAtMs > ttlMs }
            .map { it.token }
        for (token in expired) {
            records.remove(token)
        }
    }
}
