package io.github.yjrqz777.browserpicker.xposed

import java.util.UUID

/** 恢复时核对系统提供的调用者和目标用户，不能只按包名匹配主应用与分身。 */
internal data class ProfileStart(val caller: String, val uid: Int, val userId: Int, val identifier: String?) {
    fun matches(packageName: String?, callingUid: Int, targetUser: Int): Boolean =
        caller == packageName && uid == callingUid && userId == targetUser
}

/**
 * `system_server` 侧一次性放行令牌存储。
 *
 * 主用户暂存完整的原始请求，由选择窗回传令牌。双开请求交由系统的 IntentSender
 * 保存，这里只记录重入时需要核对的身份和原 identifier。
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

    private data class Entry<T>(val payload: T, val createdAtMs: Long)

    private val lock = Any()
    private val records = LinkedHashMap<String, Entry<T>>()

    fun put(payload: T): String = synchronized(lock) {
        purgeExpiredLocked()
        val timestamp = now()
        val token = UUID.randomUUID().toString()
        records[token] = Entry(payload, timestamp)
        while (records.size > maxEntries) {
            val oldestToken = records.keys.firstOrNull() ?: break
            records.remove(oldestToken)
        }
        token
    }

    /**
     * 取出并删除令牌对应的原始请求；过期或不存在时返回 null。
     */
    fun take(token: String, matches: (T) -> Boolean = { true }): T? = synchronized(lock) {
        purgeExpiredLocked()
        val entry = records[token] ?: return null
        if (!matches(entry.payload)) return null
        records.remove(token)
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
        records.entries.removeAll { current - it.value.createdAtMs >= ttlMs }
    }
}
