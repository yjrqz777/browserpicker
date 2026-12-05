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
            configCache = HookConfigCache(prefs) { updated ->
                log(
                    Log.INFO,
                    TAG,
                    "Config updated: enabled=${updated.moduleEnabled}, customTabs=${updated.interceptCustomTabs}, browsers=${updated.knownBrowsers.size}"
                )
            }
            val current = configCache?.snapshot
            log(
                Log.INFO,
                TAG,
                "RemotePreferences ready: enabled=${current?.moduleEnabled}, knownBrowsers=${current?.knownBrowsers?.size}"
            )
        }.onFailure { throwable ->
            log(Log.ERROR, TAG, "Failed to initialize RemotePreferences in system_server", throwable)
        }
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        log(Log.INFO, TAG, "onHotReloading: releasing config cache")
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
