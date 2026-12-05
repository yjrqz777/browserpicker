package io.yjrqz777.libxposed.browserpicker

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import io.yjrqz777.libxposed.browserpicker.data.ConfigStore
import io.yjrqz777.libxposed.browserpicker.data.PrefsKeys
import java.util.concurrent.CopyOnWriteArraySet

class App : Application(), XposedServiceHelper.OnServiceListener {

    companion object {
        @Volatile
        var xposedService: XposedService? = null
            private set

        private val serviceStateListeners = CopyOnWriteArraySet<ServiceStateListener>()

        private fun dispatchServiceState(
            listener: ServiceStateListener,
            service: XposedService?
        ) {
            if (serviceStateListeners.contains(listener)) {
                listener.onServiceStateChanged(service)
            }
        }

        fun addServiceStateListener(
            listener: ServiceStateListener,
            notifyImmediately: Boolean
        ) {
            serviceStateListeners.add(listener)
            if (notifyImmediately) {
                dispatchServiceState(listener, xposedService)
            }
        }

        fun removeServiceStateListener(listener: ServiceStateListener) {
            serviceStateListeners.remove(listener)
        }

        fun getConfigPreferences(context: Context): SharedPreferences {
            val remote = runCatching {
                xposedService?.getRemotePreferences(PrefsKeys.PREFS_GROUP)
            }.getOrNull()
            return remote ?: context.applicationContext.getSharedPreferences(
                PrefsKeys.LOCAL_FALLBACK_PREFS,
                Context.MODE_PRIVATE
            )
        }

        fun isRemoteConfigAvailable(): Boolean = xposedService != null
    }

    private fun notifyServiceStateChanged(service: XposedService?) {
        for (listener in serviceStateListeners) {
            dispatchServiceState(listener, service)
        }
    }

    override fun onCreate() {
        super.onCreate()
        XposedServiceHelper.registerListener(this)
    }

    interface ServiceStateListener {
        fun onServiceStateChanged(service: XposedService?)
    }

    override fun onServiceBind(service: XposedService) {
        xposedService = service
        ConfigStore.syncOnServiceBound(this)
        notifyServiceStateChanged(service)
    }

    override fun onServiceDied(service: XposedService) {
        xposedService = null
        notifyServiceStateChanged(null)
    }
}
