package io.github.yjrqz777.browserpicker.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class ConfigStoreTest {
    @Test
    fun reconnectUploadsOfflineChangesWithoutOverwritingOtherRemoteSettings() {
        val local = MemoryPrefs()
        val remote = MemoryPrefs()
        val rules = RuleCodec.encodeDomainRules(listOf(DomainRule("example.org", RuleAction.OPEN_APP, "app.video")))
        ConfigStore.stage(local.prefs, PrefsKeys.KEY_MODULE_ENABLED, false)
        ConfigStore.stage(local.prefs, PrefsKeys.KEY_DOMAIN_RULES, rules)
        remote.data[PrefsKeys.KEY_MODULE_ENABLED] = true
        remote.data[PrefsKeys.KEY_DOMAIN_RULES] = ""
        remote.data[PrefsKeys.KEY_INTERCEPT_CUSTOM_TABS] = true

        ConfigStore.sync(local.prefs, remote.prefs)

        assertEquals(false, remote.data[PrefsKeys.KEY_MODULE_ENABLED])
        assertEquals(rules, remote.data[PrefsKeys.KEY_DOMAIN_RULES])
        assertEquals(true, local.data[PrefsKeys.KEY_INTERCEPT_CUSTOM_TABS])
        assertEquals(3, remote.data.size)
        remote.data[PrefsKeys.KEY_MODULE_ENABLED] = true
        ConfigStore.sync(local.prefs, remote.prefs)
        assertEquals(true, local.data[PrefsKeys.KEY_MODULE_ENABLED])
    }

    @Test
    fun failedRemoteWriteIsRetriedOnNextBind() {
        val local = MemoryPrefs()
        val remote = MemoryPrefs()
        ConfigStore.stage(local.prefs, PrefsKeys.KEY_MODULE_ENABLED, false)
        remote.data[PrefsKeys.KEY_MODULE_ENABLED] = true
        remote.acceptWrites = false
        ConfigStore.sync(local.prefs, remote.prefs)
        assertEquals(false, local.data[PrefsKeys.KEY_MODULE_ENABLED])
        remote.acceptWrites = true
        ConfigStore.sync(local.prefs, remote.prefs)
        assertEquals(false, remote.data[PrefsKeys.KEY_MODULE_ENABLED])
    }

    // JVM 测试仅模拟同步过程用到的 SharedPreferences 方法。
    private class MemoryPrefs {
        val data = mutableMapOf<String, Any>()
        var acceptWrites = true
        val prefs = proxy<SharedPreferences> { _, method, args ->
            when (method) {
                "getAll" -> data.toMap()
                "getStringSet" -> data[args[0]] ?: args[1]
                "edit" -> editor()
                else -> error(method)
            }
        }

        private fun editor(): SharedPreferences.Editor {
            val changes = mutableMapOf<String, Any>()
            return proxy { editor, method, args ->
                when (method) {
                    "putStringSet", "putBoolean", "putString" -> {
                        changes[args[0] as String] = args[1]
                        editor
                    }
                    "apply", "commit" -> {
                        if (acceptWrites) data.putAll(changes)
                        acceptWrites
                    }
                    else -> error(method)
                }
            }
        }

        private inline fun <reified T> proxy(crossinline call: (Any, String, Array<out Any>) -> Any): T =
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { obj, method, args ->
                call(obj, method.name, args.orEmpty())
            } as T
    }
}
