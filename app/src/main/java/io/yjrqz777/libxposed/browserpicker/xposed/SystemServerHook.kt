package io.yjrqz777.libxposed.browserpicker.xposed

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.os.Process
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.yjrqz777.libxposed.browserpicker.data.PrefsKeys
import io.yjrqz777.libxposed.browserpicker.data.UrlCleaner
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Locale

class SystemServerHook(
    private val module: XposedModule,
    private val configCache: HookConfigCache
) {
    companion object {
        private const val TAG = BrowserPickerModule.TAG
        private const val TARGET_CLASS = "com.android.server.wm.ActivityStartInterceptor"
        private const val BROWSER_PROBE_INTERVAL_MS = 60_000L
    }

    private var hookHandle: XposedInterface.HookHandle? = null

    private var fIntent: Field? = null
    private var fRInfo: Field? = null
    private var fAInfo: Field? = null
    private var fCallingPackage: Field? = null
    private var fCallingUid: Field? = null
    private var fCallingPid: Field? = null
    private var fRealCallingUid: Field? = null
    private var fRealCallingPid: Field? = null
    private var fResolvedType: Field? = null
    private var fUserId: Field? = null
    private var fStartFlags: Field? = null
    private var fSupervisor: Field? = null
    private var fServiceContext: Field? = null

    @Volatile
    private var mResolveIntent: Method? = null

    @Volatile
    private var mResolveActivity: Method? = null

    @Volatile
    private var lastBrowserProbeMs: Long = 0L

    @Volatile
    private var probedBrowsers: Set<String> = emptySet()

    fun install(classLoader: ClassLoader): Boolean {
        return try {
            val interceptorClass = Class.forName(TARGET_CLASS, false, classLoader)
            cacheFields(interceptorClass)
            val interceptMethod = findInterceptMethod(interceptorClass)
            if (interceptMethod == null) {
                module.log(
                    Log.ERROR,
                    TAG,
                    "Unable to locate ActivityStartInterceptor.intercept method; hook skipped safely"
                )
                return false
            }

            module.log(
                Log.INFO,
                TAG,
                "Hooking ${interceptorClass.name}.${interceptMethod.name}(${interceptMethod.parameterTypes.joinToString { it.simpleName }})"
            )

            hookHandle = module.hook(interceptMethod).intercept { chain ->
                val alreadyIntercepted = (chain.proceed() as? Boolean) ?: false
                if (alreadyIntercepted) {
                    return@intercept true
                }

                try {
                    val instance = chain.thisObject ?: return@intercept false
                    handleIntercept(instance)
                } catch (t: Throwable) {
                    module.log(Log.ERROR, TAG, "Unhandled error in intercept hook, allowing original intent", t)
                    false
                }
            }
            true
        } catch (t: Throwable) {
            module.log(Log.ERROR, TAG, "Failed to install SystemServerHook", t)
            false
        }
    }

    fun uninstall() {
        runCatching { hookHandle?.unhook() }
        hookHandle = null
    }

    private fun handleIntercept(instance: Any): Boolean {
        val origIntent = fIntent?.get(instance) as? Intent ?: return false
        val origRInfo = fRInfo?.get(instance) as? ResolveInfo
        val origAInfo = fAInfo?.get(instance) as? ActivityInfo
        val callingPackage = fCallingPackage?.get(instance) as? String
        val userId = (fUserId?.get(instance) as? Int) ?: 0

        val targetPackage = origAInfo?.packageName
            ?: origRInfo?.activityInfo?.packageName
            ?: origIntent.`package`
            ?: origIntent.component?.packageName

        val targetActivityName = origAInfo?.name
            ?: origRInfo?.activityInfo?.name
            ?: origIntent.component?.className

        val baseConfig = configCache.snapshot
        val mergedConfig = maybeMergeProbedBrowsers(instance, baseConfig)

        var url = origIntent.dataString?.let { UrlCleaner.unwrapRedirectUrl(it) }
        var scheme = url?.let { UrlCleaner.extractScheme(it) } ?: origIntent.scheme
        var host = url?.let { UrlCleaner.extractHost(it) } ?: runCatching { origIntent.data?.host }.getOrNull()
        var isInAppWebView = false
        val isSystemResolver = isSystemResolverTarget(targetPackage, targetActivityName)

        val isSelfNonBrowser = !callingPackage.isNullOrBlank() &&
            callingPackage == targetPackage &&
            callingPackage !in mergedConfig.knownBrowsers

        if (isSelfNonBrowser && mergedConfig.interceptInAppWebView && isInAppWebViewActivity(targetActivityName)) {
            val webUrl = extractBestHttpUrl(origIntent, origIntent.dataString)
            if (!webUrl.isNullOrBlank()) {
                url = webUrl
                scheme = UrlCleaner.extractScheme(webUrl)
                host = UrlCleaner.extractHost(webUrl)
                isInAppWebView = true
            }
        }

        val isCustomTab = detectCustomTab(origIntent)

        val request = InterceptRequest(
            action = origIntent.action,
            url = url,
            scheme = scheme,
            host = host,
            callingPackage = callingPackage,
            targetPackage = targetPackage,
            isCustomTab = isCustomTab,
            isInAppWebView = isInAppWebView,
            isSystemResolver = isSystemResolver,
            userId = userId
        )

        return when (val decision = InterceptDecision.decide(request, mergedConfig)) {
            is DecisionResult.Allow -> false
            is DecisionResult.RedirectDirect -> applyDirectRedirect(
                instance = instance,
                origIntent = origIntent,
                effectiveUrl = url.orEmpty(),
                rebuildFreshIntent = isInAppWebView || isSystemResolver,
                userId = userId,
                cleanTracking = mergedConfig.cleanTrackingParams,
                decision = decision
            )

            is DecisionResult.RedirectToPicker -> applyPickerRedirect(
                instance = instance,
                origIntent = origIntent,
                url = url.orEmpty(),
                callingPackage = callingPackage.orEmpty(),
                targetPackage = targetPackage.orEmpty(),
                targetActivityName = targetActivityName.orEmpty(),
                isCustomTab = isCustomTab,
                isInAppWebView = isInAppWebView,
                userId = userId,
                reason = decision.reason
            )
        }
    }

    private fun applyDirectRedirect(
        instance: Any,
        origIntent: Intent,
        effectiveUrl: String,
        rebuildFreshIntent: Boolean,
        userId: Int,
        cleanTracking: Boolean,
        decision: DecisionResult.RedirectDirect
    ): Boolean {
        val finalUrl = if (cleanTracking && effectiveUrl.isNotBlank()) {
            UrlCleaner.cleanTrackingParams(effectiveUrl)
        } else {
            effectiveUrl
        }

        val directIntent = if (rebuildFreshIntent) {
            Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                setPackage(decision.targetBrowser)
            }
        } else {
            Intent(origIntent).apply {
                component = null
                setPackage(decision.targetBrowser)
                if (finalUrl.isNotBlank() && finalUrl != dataString) {
                    data = Uri.parse(finalUrl)
                }
                if (decision.stripCustomTabs) {
                    stripCustomTabExtras(this)
                }
            }
        }

        val applied = rewriteAndResolve(
            instance = instance,
            newIntent = directIntent,
            preferredUserId = userId,
            fallbackToOwnerUser = userId != 0
        )
        if (applied) {
            module.log(
                Log.INFO,
                TAG,
                "Direct redirect (${decision.reason}) -> ${decision.targetBrowser}, user=$userId"
            )
        } else {
            module.log(
                Log.WARN,
                TAG,
                "Direct redirect resolution failed for ${decision.targetBrowser}, falling back to original"
            )
        }
        return applied
    }

    private fun applyPickerRedirect(
        instance: Any,
        origIntent: Intent,
        url: String,
        callingPackage: String,
        targetPackage: String,
        targetActivityName: String,
        isCustomTab: Boolean,
        isInAppWebView: Boolean,
        userId: Int,
        reason: String
    ): Boolean {
        val pickerIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            component = ComponentName(PrefsKeys.MODULE_PACKAGE, PrefsKeys.PICKER_ACTIVITY_CLASS)
            putExtra(PrefsKeys.EXTRA_ORIGINAL_URL, url)
            putExtra(PrefsKeys.EXTRA_CALLING_PACKAGE, callingPackage)
            putExtra(PrefsKeys.EXTRA_ORIGINAL_TARGET_PACKAGE, targetPackage)
            putExtra(PrefsKeys.EXTRA_ORIGINAL_TARGET_ACTIVITY, targetActivityName)
            putExtra(PrefsKeys.EXTRA_IS_CUSTOM_TAB, isCustomTab)
            putExtra(PrefsKeys.EXTRA_IS_IN_APP_WEBVIEW, isInAppWebView)
            putExtra(PrefsKeys.EXTRA_SOURCE_USER_ID, userId)
            putExtra(PrefsKeys.EXTRA_DECISION_REASON, reason)
            runCatching {
                putExtra(PrefsKeys.EXTRA_ORIGINAL_INTENT, Intent(origIntent))
            }
        }

        val applied = rewriteAndResolve(
            instance = instance,
            newIntent = pickerIntent,
            preferredUserId = userId,
            fallbackToOwnerUser = userId != 0
        )
        if (applied) {
            module.log(
                Log.INFO,
                TAG,
                "Intercepted ($reason): caller=$callingPackage, target=$targetPackage, customTab=$isCustomTab, inAppWebView=$isInAppWebView, user=$userId"
            )
        } else {
            module.log(
                Log.WARN,
                TAG,
                "Failed to resolve PickerActivity for user=$userId, allowing original intent"
            )
        }
        return applied
    }

    private fun isSystemResolverTarget(targetPackage: String?, activityName: String?): Boolean {
        if (!targetPackage.isNullOrBlank() && targetPackage in PrefsKeys.SYSTEM_RESOLVER_PACKAGES) {
            return true
        }
        if (!activityName.isNullOrBlank()) {
            val lower = activityName.lowercase(Locale.ROOT)
            if (PrefsKeys.SYSTEM_RESOLVER_ACTIVITY_KEYWORDS.any { lower.contains(it) }) {
                return true
            }
        }
        return false
    }

    private fun isInAppWebViewActivity(activityName: String?): Boolean {
        if (activityName.isNullOrBlank()) return false
        val lower = activityName.lowercase(Locale.ROOT)
        return PrefsKeys.IN_APP_WEBVIEW_ACTIVITY_KEYWORDS.any { keyword ->
            lower.contains(keyword)
        }
    }

    private fun extractBestHttpUrl(intent: Intent, dataString: String?): String? {
        val candidates = LinkedHashSet<String>()
        if (isHttpUrl(dataString)) {
            candidates.add(UrlCleaner.unwrapRedirectUrl(dataString!!.trim()))
        }
        runCatching {
            val extras = intent.extras ?: return@runCatching
            for (key in PrefsKeys.URL_EXTRA_CANDIDATE_KEYS) {
                val candidate = extras.getString(key)?.trim()
                if (isHttpUrl(candidate)) {
                    candidates.add(UrlCleaner.unwrapRedirectUrl(candidate!!))
                }
            }
            for (key in extras.keySet()) {
                val value = runCatching { extras.getString(key) }.getOrNull()?.trim()
                if (isHttpUrl(value)) {
                    candidates.add(UrlCleaner.unwrapRedirectUrl(value!!))
                }
            }
        }
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { !UrlCleaner.isRedirectWrapperUrl(it) }
            ?: candidates.first()
    }

    private fun isHttpUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val trimmed = raw.trim()
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
    }

    private fun rewriteAndResolve(
        instance: Any,
        newIntent: Intent,
        preferredUserId: Int,
        fallbackToOwnerUser: Boolean
    ): Boolean {
        val supervisor = fSupervisor?.get(instance) ?: return false
        ensureSupervisorMethods(supervisor.javaClass)
        val resolveIntentMethod = mResolveIntent ?: return false
        val resolveActivityMethod = mResolveActivity ?: return false

        val realCallingUid = (fRealCallingUid?.get(instance) as? Int)
            ?: (fCallingUid?.get(instance) as? Int)
            ?: 0
        val realCallingPid = (fRealCallingPid?.get(instance) as? Int)
            ?: (fCallingPid?.get(instance) as? Int)
            ?: 0
        val startFlags = (fStartFlags?.get(instance) as? Int) ?: 0

        var effectiveUserId = preferredUserId
        var resolvedInfo = resolveIntentWithFallback(
            resolveIntentMethod,
            supervisor,
            newIntent,
            effectiveUserId,
            realCallingUid,
            realCallingPid
        )
        if (resolvedInfo == null && fallbackToOwnerUser && effectiveUserId != 0) {
            effectiveUserId = 0
            resolvedInfo = resolveIntentWithFallback(
                resolveIntentMethod,
                supervisor,
                newIntent,
                effectiveUserId,
                realCallingUid,
                realCallingPid
            )
        }
        if (resolvedInfo == null) return false

        val resolvedActivity = invokeResolveActivity(
            resolveActivityMethod,
            supervisor,
            newIntent,
            resolvedInfo,
            startFlags
        ) ?: return false

        fIntent?.set(instance, newIntent)
        fCallingPid?.set(instance, realCallingPid)
        fCallingUid?.set(instance, realCallingUid)
        fResolvedType?.set(instance, null)
        fRInfo?.set(instance, resolvedInfo)
        fAInfo?.set(instance, resolvedActivity)
        if (effectiveUserId != preferredUserId) {
            fUserId?.set(instance, effectiveUserId)
        }
        return true
    }

    private fun resolveIntentWithFallback(
        method: Method,
        supervisor: Any,
        intent: Intent,
        userId: Int,
        callingUid: Int,
        callingPid: Int
    ): ResolveInfo? {
        val direct = invokeResolveIntent(method, supervisor, intent, userId, callingUid, callingPid)
        if (direct != null) return direct
        if (callingUid != Process.SYSTEM_UID) {
            return invokeResolveIntent(
                method,
                supervisor,
                intent,
                userId,
                Process.SYSTEM_UID,
                Process.myPid()
            )
        }
        return null
    }

    private fun invokeResolveIntent(
        method: Method,
        supervisor: Any,
        intent: Intent,
        userId: Int,
        callingUid: Int,
        callingPid: Int
    ): ResolveInfo? {
        return runCatching {
            val result = when (method.parameterCount) {
                6 -> method.invoke(supervisor, intent, null, userId, 0, callingUid, callingPid)
                5 -> method.invoke(supervisor, intent, null, userId, 0, callingUid)
                else -> null
            }
            result as? ResolveInfo
        }.getOrNull()
    }

    private fun invokeResolveActivity(
        method: Method,
        supervisor: Any,
        intent: Intent,
        rInfo: ResolveInfo,
        startFlags: Int
    ): ActivityInfo? {
        return runCatching {
            val result = when (method.parameterCount) {
                4 -> method.invoke(supervisor, intent, rInfo, startFlags, null)
                3 -> method.invoke(supervisor, intent, rInfo, startFlags)
                else -> null
            }
            result as? ActivityInfo
        }.getOrNull()
    }

    private fun ensureSupervisorMethods(supervisorClass: Class<*>) {
        if (mResolveIntent == null) {
            mResolveIntent = findMethodInHierarchy(supervisorClass) { method ->
                method.name == "resolveIntent" &&
                    ResolveInfo::class.java.isAssignableFrom(method.returnType) &&
                    method.parameterCount in 5..6 &&
                    method.parameterTypes[0] == Intent::class.java &&
                    method.parameterTypes[1] == String::class.java &&
                    method.parameterTypes[2] == Int::class.javaPrimitiveType
            }
        }
        if (mResolveActivity == null) {
            mResolveActivity = findMethodInHierarchy(supervisorClass) { method ->
                method.name == "resolveActivity" &&
                    ActivityInfo::class.java.isAssignableFrom(method.returnType) &&
                    method.parameterCount in 3..4 &&
                    method.parameterTypes[0] == Intent::class.java &&
                    method.parameterTypes[1] == ResolveInfo::class.java &&
                    method.parameterTypes[2] == Int::class.javaPrimitiveType
            }
        }
    }

    private fun findInterceptMethod(clazz: Class<*>): Method? {
        val candidates = clazz.declaredMethods.filter { method ->
            method.name == "intercept" &&
                method.returnType == Boolean::class.javaPrimitiveType &&
                method.parameterCount >= 10 &&
                method.parameterTypes[0] == Intent::class.java &&
                method.parameterTypes[1] == ResolveInfo::class.java &&
                method.parameterTypes[2] == ActivityInfo::class.java
        }
        return candidates.maxByOrNull { it.parameterCount }?.apply {
            isAccessible = true
        }
    }

    private fun cacheFields(clazz: Class<*>) {
        fIntent = findFieldInHierarchy(clazz, "mIntent")
        fRInfo = findFieldInHierarchy(clazz, "mRInfo")
        fAInfo = findFieldInHierarchy(clazz, "mAInfo")
        fCallingPackage = findFieldInHierarchy(clazz, "mCallingPackage")
        fCallingUid = findFieldInHierarchy(clazz, "mCallingUid")
        fCallingPid = findFieldInHierarchy(clazz, "mCallingPid")
        fRealCallingUid = findFieldInHierarchy(clazz, "mRealCallingUid")
        fRealCallingPid = findFieldInHierarchy(clazz, "mRealCallingPid")
        fResolvedType = findFieldInHierarchy(clazz, "mResolvedType")
        fUserId = findFieldInHierarchy(clazz, "mUserId")
        fStartFlags = findFieldInHierarchy(clazz, "mStartFlags")
        fSupervisor = findFieldInHierarchy(clazz, "mSupervisor")
        fServiceContext = findFieldInHierarchy(clazz, "mServiceContext")
    }

    private fun findFieldInHierarchy(clazz: Class<*>, name: String): Field? {
        var current: Class<*>? = clazz
        while (current != null) {
            runCatching {
                val field = current.getDeclaredField(name)
                field.isAccessible = true
                return field
            }
            current = current.superclass
        }
        return null
    }

    private fun findMethodInHierarchy(
        clazz: Class<*>,
        predicate: (Method) -> Boolean
    ): Method? {
        var current: Class<*>? = clazz
        while (current != null) {
            val found = current.declaredMethods.firstOrNull(predicate)
            if (found != null) {
                found.isAccessible = true
                return found
            }
            current = current.superclass
        }
        return null
    }

    private fun detectCustomTab(intent: Intent): Boolean {
        return runCatching {
            intent.hasExtra("android.support.customtabs.extra.SESSION") ||
                intent.hasExtra("androidx.browser.customtabs.extra.SESSION")
        }.getOrDefault(false)
    }

    private fun stripCustomTabExtras(intent: Intent) {
        runCatching {
            for (key in PrefsKeys.CUSTOM_TABS_EXTRA_KEYS) {
                intent.removeExtra(key)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun maybeMergeProbedBrowsers(
        instance: Any,
        config: HookConfigSnapshot
    ): HookConfigSnapshot {
        val now = System.currentTimeMillis()
        if (now - lastBrowserProbeMs >= BROWSER_PROBE_INTERVAL_MS) {
            lastBrowserProbeMs = now
            val context = fServiceContext?.get(instance) as? Context
            if (context != null) {
                runCatching {
                    val pm = context.packageManager
                    val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
                        addCategory(Intent.CATEGORY_BROWSABLE)
                    }
                    val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.queryIntentActivities(
                            probeIntent,
                            PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
                        )
                    } else {
                        pm.queryIntentActivities(probeIntent, PackageManager.MATCH_ALL)
                    }
                    val found = list.mapNotNull { it.activityInfo?.packageName }
                        .filter { it != PrefsKeys.MODULE_PACKAGE && it != "android" }
                        .toSet()
                    if (found.isNotEmpty()) {
                        probedBrowsers = found
                    }
                }
            }
        }
        return if (probedBrowsers.isEmpty()) {
            config
        } else {
            config.copy(knownBrowsers = config.knownBrowsers + probedBrowsers)
        }
    }
}
