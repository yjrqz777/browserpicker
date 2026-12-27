package io.github.yjrqz777.browserpicker.data

import android.content.Context
import android.content.SharedPreferences
import io.github.yjrqz777.browserpicker.App

/**
 * 本地镜像和待同步标记一起更新。框架断开或尚未绑定时，不能用旧的远端值覆盖本机编辑。
 */
object ConfigStore {
    private const val PENDING_KEYS = "_local_pending_keys"

    private fun localPrefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(
            PrefsKeys.LOCAL_FALLBACK_PREFS,
            Context.MODE_PRIVATE
        )
    }

    private fun remotePrefsOrNull(): SharedPreferences? {
        return runCatching {
            App.xposedService?.getRemotePreferences(PrefsKeys.PREFS_GROUP)
        }.getOrNull()
    }

    private fun pendingKeys(local: SharedPreferences): Set<String> =
        local.getStringSet(PENDING_KEYS, emptySet()).orEmpty()

    fun isPending(context: Context, key: String): Boolean = key in pendingKeys(localPrefs(context))

    @Synchronized
    fun getBoolean(context: Context, key: String, defaultValue: Boolean): Boolean {
        val local = localPrefs(context)
        val remote = if (key in pendingKeys(local)) null else remotePrefsOrNull()
        if (remote != null && remote.contains(key)) {
            val value = remote.getBoolean(key, defaultValue)
            if (!local.contains(key) || local.getBoolean(key, defaultValue) != value) {
                local.edit().putBoolean(key, value).apply()
            }
            return value
        }
        return local.getBoolean(key, defaultValue)
    }

    fun putBoolean(context: Context, key: String, value: Boolean) = put(context, key, value)

    @Synchronized
    fun getString(context: Context, key: String, defaultValue: String = ""): String {
        val local = localPrefs(context)
        val remote = if (key in pendingKeys(local)) null else remotePrefsOrNull()
        if (remote != null && remote.contains(key)) {
            val value = remote.getString(key, defaultValue) ?: defaultValue
            if (!local.contains(key) || local.getString(key, defaultValue) != value) {
                local.edit().putString(key, value).apply()
            }
            return value
        }
        return local.getString(key, defaultValue) ?: defaultValue
    }

    fun putString(context: Context, key: String, value: String) = put(context, key, value)

    @Synchronized
    fun saveDomainRule(context: Context, rule: DomainRule) {
        val existing = RuleCodec.decodeDomainRules(getString(context, PrefsKeys.KEY_DOMAIN_RULES))
        val updated = DomainRule.replace(existing, rule)
        putString(context, PrefsKeys.KEY_DOMAIN_RULES, RuleCodec.encodeDomainRules(updated))
    }

    @Synchronized
    fun getStringSet(context: Context, key: String): Set<String> {
        val local = localPrefs(context)
        val remote = if (key in pendingKeys(local)) null else remotePrefsOrNull()
        if (remote != null && remote.contains(key)) {
            val value = remote.getStringSet(key, emptySet()).orEmpty().toSet()
            val localVal = local.getStringSet(key, emptySet()).orEmpty().toSet()
            if (!local.contains(key) || localVal != value) {
                local.edit().putStringSet(key, HashSet(value)).apply()
            }
            return value
        }
        return local.getStringSet(key, emptySet()).orEmpty().toSet()
    }

    fun putStringSet(context: Context, key: String, values: Set<String>) {
        put(context, key, HashSet(values))
    }

    @Synchronized
    private fun put(context: Context, key: String, value: Any) {
        val local = localPrefs(context)
        stage(local, key, value)
        val remote = remotePrefsOrNull() ?: return
        val pending = pendingKeys(local)
        upload(local, remote, local.all.filterKeys { it in pending })
    }

    internal fun stage(local: SharedPreferences, key: String, value: Any) {
        val pending = pendingKeys(local) + key
        val editor = local.edit().putStringSet(PENDING_KEYS, pending)
        copyAll(mapOf(key to value), editor)
        editor.apply()
    }

    @Synchronized
    fun syncOnServiceBound(context: Context) {
        val remote = remotePrefsOrNull() ?: return
        sync(localPrefs(context), remote)
    }

    internal fun sync(local: SharedPreferences, remote: SharedPreferences) {
        val remoteAll = runCatching { remote.all }.getOrNull() ?: return
        val pending = pendingKeys(local)
        val outgoing = local.all.filterKeys { it != PENDING_KEYS && (it in pending || it !in remoteAll) }
        val incoming = remoteAll.filterKeys { it != PENDING_KEYS && it !in pending }
        val editor = local.edit()
        copyAll(incoming, editor)
        editor.apply()
        upload(local, remote, outgoing)
    }

    private fun upload(local: SharedPreferences, remote: SharedPreferences, values: Map<String, *>) {
        if (values.isEmpty()) return
        // libxposed 的 apply() 不返回框架写入结果。仅在远程提交确认后移除本机标记。
        val written = runCatching {
            val editor = remote.edit()
            copyAll(values, editor)
            editor.commit()
        }.getOrDefault(false)
        if (written) {
            local.edit().putStringSet(PENDING_KEYS, pendingKeys(local) - values.keys).apply()
        }
    }

    private fun copyAll(source: Map<String, *>, editor: SharedPreferences.Editor) {
        for ((key, value) in source) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> {
                    val stringSet = value.filterIsInstance<String>().toHashSet()
                    editor.putStringSet(key, stringSet)
                }
            }
        }
    }
}
