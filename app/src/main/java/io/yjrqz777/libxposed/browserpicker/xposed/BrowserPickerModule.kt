package io.yjrqz777.libxposed.browserpicker.xposed

import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import io.yjrqz777.libxposed.browserpicker.data.PrefsKeys

class BrowserPickerModule : XposedModule() {

    companion object {
        const val TAG = "BrowserPicker"
    }

    private var configCache: HookConfigCache? = null
    private var systemServerHook: SystemServerHook? = null

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        log(
            Log.INFO,
            TAG,
            "onModuleLoaded: process=${param.processName}, framework=$frameworkName($frameworkVersionCode), api=$apiVersion"
        )
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        log(Log.INFO, TAG, "onSystemServerStarting: classLoader=${param.classLoader}")
        runCatching {
            val prefs = getRemotePreferences(PrefsKeys.PREFS_GROUP)
            val cache = HookConfigCache(prefs) { updated ->
                log(
                    Log.INFO,
                    TAG,
                    "Config reloaded: enabled=${updated.moduleEnabled}, customTabs=${updated.interceptCustomTabs}, browsers=${updated.knownBrowsers.size}, appRules=${updated.appRules.size}, domainRules=${updated.domainRules.size}"
                )
            }
            configCache = cache

            val hook = SystemServerHook(this, cache)
            val installed = hook.install(param.classLoader)
            systemServerHook = if (installed) hook else null
            log(Log.INFO, TAG, "SystemServerHook installed=$installed")
        }.onFailure { throwable ->
            log(Log.ERROR, TAG, "Failed to initialize BrowserPicker in system_server", throwable)
        }
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        log(Log.INFO, TAG, "onHotReloading: releasing hooks and config cache")
        systemServerHook?.uninstall()
        systemServerHook = null
        configCache?.release()
        configCache = null
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        log(
            Log.INFO,
            TAG,
            "onHotReloaded: process=${param.processName}, oldHooks=${param.oldHookHandles.size}"
        )
        param.oldHookHandles.forEach { handle ->
            runCatching { handle.unhook() }
        }
    }
}
