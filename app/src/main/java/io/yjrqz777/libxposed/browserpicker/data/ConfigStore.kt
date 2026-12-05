package io.yjrqz777.libxposed.browserpicker.data

import android.content.Context
import android.content.SharedPreferences
import io.yjrqz777.libxposed.browserpicker.App

/**
 * 统一双写存储：写入时同步落盘到 RemotePreferences 与本地镜像，
 * 读取时优先读 RemotePreferences，冷启动服务尚未绑定时无缝回退本地镜像，
 * 避免悬浮窗冷启动瞬间读不到主界面已配置的隐藏浏览器与排序。
 */
object ConfigStore {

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

    fun getBoolean(context: Context, key: String, defaultValue: Boolean): Boolean {
        val remote = remotePrefsOrNull()
        val local = localPrefs(context)
        if (remote != null && remote.contains(key)) {
            val value = remote.getBoolean(key, defaultValue)
            if (!local.contains(key) || local.getBoolean(key, defaultValue) != value) {
                local.edit().putBoolean(key, value).apply()
            }
            return value
        }
        return local.getBoolean(key, defaultValue)
    }

    fun putBoolean(context: Context, key: String, value: Boolean) {
        localPrefs(context).edit().putBoolean(key, value).apply()
        remotePrefsOrNull()?.edit()?.putBoolean(key, value)?.apply()
    }

    fun getString(context: Context, key: String, defaultValue: String = ""): String {
        val remote = remotePrefsOrNull()
        val local = localPrefs(context)
        if (remote != null && remote.contains(key)) {
            val value = remote.getString(key, defaultValue) ?: defaultValue
            if (!local.contains(key) || local.getString(key, defaultValue) != value) {
                local.edit().putString(key, value).apply()
            }
            return value
        }
        return local.getString(key, defaultValue) ?: defaultValue
    }

    fun putString(context: Context, key: String, value: String) {
        localPrefs(context).edit().putString(key, value).apply()
        remotePrefsOrNull()?.edit()?.putString(key, value)?.apply()
    }

    fun getStringSet(context: Context, key: String): Set<String> {
        val remote = remotePrefsOrNull()
        val local = localPrefs(context)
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
        localPrefs(context).edit().putStringSet(key, HashSet(values)).apply()
        remotePrefsOrNull()?.edit()?.putStringSet(key, HashSet(values))?.apply()
    }

    fun syncOnServiceBound(context: Context) {
        val remote = remotePrefsOrNull() ?: return
        val local = localPrefs(context)
        val remoteAll = runCatching { remote.all }.getOrNull().orEmpty()
        val localAll = local.all

        if (remoteAll.isEmpty() && localAll.isNotEmpty()) {
            copyAll(localAll, remote.edit())
        } else if (remoteAll.isNotEmpty()) {
            copyAll(remoteAll, local.edit())
        }
    }

    @Suppress("UNCHECKED_CAST")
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
        editor.apply()
    }
}
