package io.github.yjrqz777.browserpicker.ui.picker

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.WindowInsets
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import io.github.yjrqz777.browserpicker.R
import io.github.yjrqz777.browserpicker.data.BrowserInfo
import io.github.yjrqz777.browserpicker.data.BrowserOrdering
import io.github.yjrqz777.browserpicker.data.BrowserScanner
import io.github.yjrqz777.browserpicker.data.ConfigStore
import io.github.yjrqz777.browserpicker.data.DomainRule
import io.github.yjrqz777.browserpicker.data.InterceptLogEntry
import io.github.yjrqz777.browserpicker.data.InterceptLogStore
import io.github.yjrqz777.browserpicker.data.LinkApp
import io.github.yjrqz777.browserpicker.data.PrefsKeys
import io.github.yjrqz777.browserpicker.data.RuleAction
import io.github.yjrqz777.browserpicker.data.RuleCodec
import io.github.yjrqz777.browserpicker.data.UrlCleaner
import io.github.yjrqz777.browserpicker.databinding.ActivityPickerBinding
import io.github.yjrqz777.browserpicker.databinding.ItemBrowserBinding
import io.github.yjrqz777.browserpicker.databinding.ItemLinkAppBinding
import io.github.yjrqz777.browserpicker.ui.ThemedActivity
import io.github.yjrqz777.browserpicker.ui.settings.MainActivity
import java.util.concurrent.Future

@SuppressLint("SetTextI18n")
class PickerActivity : ThemedActivity() {

    private lateinit var binding: ActivityPickerBinding
    private var scanTask: Future<*>? = null
    private var linkTask: Future<*>? = null
    private var currentUrl: String = ""
    private var callingPackageName: String = ""
    private var originalTargetPackage: String = ""
    private var originalTargetActivity: String = ""
    private var bypassToken: String = ""
    private var isCustomTab: Boolean = false
    private var isInAppWebView: Boolean = false
    private var sourceUserId: Int = 0
    private var decisionReason: String = ""
    private enum class PendingResume { PROFILE, REPLAY }

    private var pendingResume: PendingResume? = null
    private val resumeConfirm = Runnable {
        if (pendingResume == PendingResume.REPLAY && !isFinishing && !isDestroyed) {
            completeResume("user_bypass_replay")
        }
    }
    private val resumeTimeout = Runnable {
        if (pendingResume != null && !isFinishing && !isDestroyed) {
            resumeFailed()
        }
    }

    private companion object {
        const val PROFILE_RESUME_TIMEOUT_MS = 2_000L
        const val REPLAY_RESUME_TIMEOUT_MS = 3_000L
        const val REPLAY_CONFIRM_DELAY_MS = 1_000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val replayIntent = intent
        if (replayIntent?.action == PrefsKeys.ACTION_REPLAY_BYPASS) {
            handleReplayFallback(replayIntent)
            return
        }

        val incomingUrl = extractIncomingUrl(intent)
        if (incomingUrl == null || !UrlCleaner.isWebUrl(incomingUrl)) {
            Toast.makeText(this, "未检测到有效的网页链接", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        callingPackageName = intent.getStringExtra(PrefsKeys.EXTRA_CALLING_PACKAGE).orEmpty()
        originalTargetPackage = intent.getStringExtra(PrefsKeys.EXTRA_ORIGINAL_TARGET_PACKAGE).orEmpty()
        originalTargetActivity = intent.getStringExtra(PrefsKeys.EXTRA_ORIGINAL_TARGET_ACTIVITY).orEmpty()
        bypassToken = intent.getStringExtra(PrefsKeys.EXTRA_BYPASS_TOKEN).orEmpty()
        isCustomTab = intent.getBooleanExtra(PrefsKeys.EXTRA_IS_CUSTOM_TAB, false)
        isInAppWebView = intent.getBooleanExtra(PrefsKeys.EXTRA_IS_IN_APP_WEBVIEW, false)
        sourceUserId = intent.getIntExtra(PrefsKeys.EXTRA_SOURCE_USER_ID, 0)
        decisionReason = intent.getStringExtra(PrefsKeys.EXTRA_DECISION_REASON).orEmpty()

        val autoClean = ConfigStore.getBoolean(
            this,
            PrefsKeys.KEY_CLEAN_TRACKING_PARAMS,
            PrefsKeys.DEFAULT_CLEAN_TRACKING_PARAMS
        )
        val cleaned = if (autoClean) UrlCleaner.cleanTrackingParams(incomingUrl) else incomingUrl
        currentUrl = savedInstanceState?.getString("url") ?: cleaned
        val autoCleaned = autoClean && cleaned != incomingUrl && currentUrl == cleaned
        if (savedInstanceState == null && decisionReason == PrefsKeys.REASON_DOMAIN_APP) {
            val preferred = rememberedApp()
            if (preferred != null) {
                // 完成路径匹配后才显示选择窗，避免成功直达时闪一下弹窗。
                val dim = window.attributes.dimAmount
                window.setDimAmount(0f)
                linkTask = BrowserScanner.scanLinkAppsAsync(this, currentUrl, preferred) { apps ->
                    if (isFinishing || isDestroyed) return@scanLinkAppsAsync
                    val app = apps.firstOrNull { it.packageName == preferred }
                    if (app != null && rememberedApp() == preferred && openLinkApp(app, remember = false)) {
                        return@scanLinkAppsAsync
                    }
                    window.setDimAmount(dim)
                    showPicker(autoCleaned)
                }
                return
            }
        }
        showPicker(autoCleaned)
    }

    private fun rememberedApp(): String? {
        // 目标包只从用户自己的精确域名规则读取，不接受 Intent 指定。
        if (!ConfigStore.getBoolean(this, PrefsKeys.KEY_MODULE_ENABLED, PrefsKeys.DEFAULT_MODULE_ENABLED)) return null
        val host = UrlCleaner.extractHost(currentUrl) ?: return null
        val rules = RuleCodec.decodeDomainRules(ConfigStore.getString(this, PrefsKeys.KEY_DOMAIN_RULES))
        return DomainRule.bestMatch(rules, host)?.preferredApp(host, callingPackageName)
    }

    /**
     * 回放请求落到选择窗，说明 system_server 未能接管（令牌失效、恢复失败或 Hook 不可用）。
     * 按本地降级链尝试打开，并只按实际结果记录规则与日志。
     */
    private fun handleReplayFallback(replayIntent: Intent) {
        val fallbackUrl = extractIncomingUrl(replayIntent)
        if (fallbackUrl == null || !UrlCleaner.isWebUrl(fallbackUrl)) {
            Toast.makeText(this, "放行请求已失效，请重新点击链接", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        currentUrl = fallbackUrl
        callingPackageName = replayIntent.getStringExtra(PrefsKeys.EXTRA_CALLING_PACKAGE).orEmpty()
        originalTargetPackage = replayIntent.getStringExtra(PrefsKeys.EXTRA_ORIGINAL_TARGET_PACKAGE).orEmpty()
        originalTargetActivity = replayIntent.getStringExtra(PrefsKeys.EXTRA_ORIGINAL_TARGET_ACTIVITY).orEmpty()
        isCustomTab = replayIntent.getBooleanExtra(PrefsKeys.EXTRA_IS_CUSTOM_TAB, false)
        sourceUserId = replayIntent.getIntExtra(PrefsKeys.EXTRA_SOURCE_USER_ID, 0)
        val remember = replayIntent.getBooleanExtra(PrefsKeys.EXTRA_REMEMBER_DOMAIN, false)
        val launched = launchLocalFallback()
        completeBypass(launched, "user_bypass_local", remember)
        if (!launched) finish()
    }

    private fun showPicker(autoCleaned: Boolean) {
        binding = ActivityPickerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sizePicker()
        setupHeaderAndActions(autoCleaned)
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::cancelPicker
            )
        }
        scanTask = BrowserScanner.scanAsync(this, visibleOnly = true) { browsers ->
            if (!isDestroyed && !isFinishing) populateBrowsers(browsers)
        }
    }

    private fun sizePicker() {
        binding.pickerSheet.clipToOutline = true
        val config = resources.configuration
        if (config.screenWidthDp < 360 || config.fontScale > 1.2f) {
            binding.urlBar.orientation = LinearLayout.VERTICAL
            binding.pickerUrl.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val margin = binding.root.paddingLeft
        val maxWidth = (360 * resources.displayMetrics.density).toInt()
        binding.root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(margin + bars.left, margin + bars.top, margin + bars.right, margin + bars.bottom)
            }
            insets
        }
        binding.root.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            val width = (view.width - view.paddingLeft - view.paddingRight).coerceIn(1, maxWidth)
            val params = binding.pickerSheet.layoutParams
            if (params.width != width) {
                params.width = width
                binding.pickerSheet.layoutParams = params
            }
        }
    }

    override fun onPause() {
        super.onPause()
        when (pendingResume) {
            PendingResume.PROFILE -> completeResume("profile_resume_sent")
            PendingResume.REPLAY -> if (isFinishing || isChangingConfigurations) {
                clearPendingResume()
            } else {
                // 新的 Intent 也可能先触发 onPause。等一小段时间确认不是回放落回本窗，onNewIntent 会取消。
                binding.root.removeCallbacks(resumeConfirm)
                binding.root.postDelayed(resumeConfirm, REPLAY_CONFIRM_DELAY_MS)
            }
            null -> Unit
        }
    }

    override fun onStop() {
        super.onStop()
        if (pendingResume == PendingResume.REPLAY) {
            completeResume("user_bypass_replay")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action != PrefsKeys.ACTION_REPLAY_BYPASS) return
        if (pendingResume == PendingResume.REPLAY) {
            // 回放未被系统接管，已由本窗接住：改走本地降级链，不能当作成功。
            clearPendingResume()
            setWaitingForResume(false)
            completeBypass(launchLocalFallback(), "user_bypass_local")
        } else {
            // 选择窗重建后才收到回放落回，同样按本地降级处理。
            handleReplayFallback(intent)
        }
    }

    private fun clearPendingResume() {
        pendingResume = null
        binding.root.removeCallbacks(resumeConfirm)
        binding.root.removeCallbacks(resumeTimeout)
    }

    private fun completeResume(reason: String) {
        clearPendingResume()
        if (!isFinishing && !isChangingConfigurations) {
            completeBypass(true, reason)
        }
    }

    override fun onDestroy() {
        scanTask?.cancel(false)
        linkTask?.cancel(false)
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("url", currentUrl)
        super.onSaveInstanceState(outState)
    }

    // Android 13+ uses OnBackInvokedDispatcher in onCreate.
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Used on Android 12 and below")
    override fun onBackPressed() = cancelPicker()

    private fun cancelPicker() {
        if (isFinishing) return
        recordCancelLog()
        finish()
    }

    private fun extractIncomingUrl(intent: Intent?): String? {
        if (intent == null) return null
        val extraUrl = intent.getStringExtra(PrefsKeys.EXTRA_ORIGINAL_URL)
        if (!extraUrl.isNullOrBlank()) return extraUrl.trim()
        val dataString = intent.dataString
        if (!dataString.isNullOrBlank()) return dataString.trim()
        return null
    }

    private fun setupHeaderAndActions(autoCleaned: Boolean) {
        binding.pickerScrim.setOnClickListener { cancelPicker() }
        binding.btnCancel.setOnClickListener { cancelPicker() }

        val metaParts = mutableListOf<String>()
        if (decisionReason == "local_preview") metaParts.add("预览")
        if (callingPackageName.isNotEmpty() && callingPackageName != packageName) {
            metaParts.add(resolveAppLabel(callingPackageName))
        }
        if (isInAppWebView) {
            metaParts.add("内置网页")
        } else if (isCustomTab) {
            metaParts.add("Custom Tab")
        }
        if (sourceUserId != 0) {
            metaParts.add("User $sourceUserId")
        }
        if (metaParts.isNotEmpty()) {
            binding.pickerMeta.visibility = View.VISIBLE
            binding.pickerMeta.text = metaParts.joinToString(" · ")
        }

        updateUrlDisplay()

        if (autoCleaned) {
            binding.pickerHint.visibility = View.VISIBLE
            binding.pickerHint.text = "已自动清理链接中的追踪参数"
        }

        if (isCustomTab) {
            val defaultStrip = ConfigStore.getBoolean(
                this,
                PrefsKeys.KEY_STRIP_CUSTOM_TABS_EXTRAS,
                PrefsKeys.DEFAULT_STRIP_CUSTOM_TABS_EXTRAS
            )
            binding.checkStripCustomTab.visibility = View.VISIBLE
            binding.checkStripCustomTab.text = "直达规则剥离 Custom Tabs 参数"
            binding.checkStripCustomTab.isChecked = defaultStrip
        }

        binding.pickerUrl.setOnClickListener {
            showEditUrlDialog()
        }

        binding.btnCopyUrl.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("url", currentUrl))
            Toast.makeText(this, "链接已复制", Toast.LENGTH_SHORT).show()
        }

        binding.btnCleanUrl.setOnClickListener {
            val cleaned = UrlCleaner.cleanTrackingParams(currentUrl)
            if (cleaned == currentUrl) {
                Toast.makeText(this, "未发现常见追踪参数", Toast.LENGTH_SHORT).show()
            } else {
                currentUrl = cleaned
                updateUrlDisplay()
                binding.pickerHint.visibility = View.VISIBLE
                binding.pickerHint.text = "已清理追踪参数"
            }
        }

        binding.btnOpenSettings.setOnClickListener {
            if (pendingResume != null) return@setOnClickListener
            startActivity(Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            finish()
        }

        val targetHint = when {
            originalTargetPackage.isBlank() || originalTargetPackage in PrefsKeys.SYSTEM_RESOLVER_PACKAGES -> "系统默认"
            sourceUserId != 0 -> "${resolveAppLabel(originalTargetPackage)} · 双开"
            else -> resolveAppLabel(originalTargetPackage)
        }
        binding.btnBypassOriginal.text = "按原方式打开 · $targetHint"
        binding.btnBypassOriginal.setOnClickListener {
            onBypassOriginal()
        }
    }

    private fun updateUrlDisplay() {
        refreshLinkApps()
        binding.pickerUrl.text = currentUrl
        binding.pickerUrl.contentDescription = "编辑链接，$currentUrl"
        val host = UrlCleaner.extractHost(currentUrl)
        if (!host.isNullOrEmpty()) {
            binding.checkRememberDomain.visibility = View.VISIBLE
            binding.checkRememberDomain.text = "记住此域名 ($host)"
        } else {
            binding.checkRememberDomain.visibility = View.GONE
            binding.checkRememberDomain.isChecked = false
        }
    }

    private fun refreshLinkApps() {
        val url = currentUrl
        val container = binding.linkApps
        linkTask?.cancel(false)
        container.removeAllViews()
        container.visibility = View.GONE
        linkTask = BrowserScanner.scanLinkAppsAsync(this, url) { apps ->
            if (isFinishing || isDestroyed || url != currentUrl) return@scanLinkAppsAsync
            container.removeAllViews()
            for (app in apps) {
                val button = ItemLinkAppBinding.inflate(layoutInflater, container, true).root
                button.text = getString(R.string.open_link_app, app.label)
                button.tooltipText = app.packageName
                val size = (28 * resources.displayMetrics.density).toInt()
                app.icon?.setBounds(0, 0, size, size)
                button.setCompoundDrawablesRelative(app.icon, null, null, null)
                button.setOnClickListener { openLinkApp(app, binding.checkRememberDomain.isChecked) }
            }
            container.visibility = if (apps.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun openLinkApp(app: LinkApp, remember: Boolean): Boolean {
        if (pendingResume != null) return false
        val target = Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl).normalizeScheme())
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setClassName(app.packageName, app.activityName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching { startActivity(target) }.isSuccess
        if (!launched) {
            Toast.makeText(this, getString(R.string.open_link_app_failed, app.label), Toast.LENGTH_SHORT).show()
        }
        rememberSelection(RuleAction.OPEN_APP, app.packageName, launched, remember)
        recordLaunch(app.packageName, launched, "link_app")
        return launched
    }

    private fun showEditUrlDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 5
            setText(currentUrl)
            setSelection(currentUrl.length)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.btn_edit_url)
            .setView(input)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_confirm, null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val edited = input.text.toString().trim()
            if (!UrlCleaner.isWebUrl(edited)) {
                input.setError(getString(R.string.invalid_url))
                return@setOnClickListener
            }
            if (UrlCleaner.extractHost(edited) != UrlCleaner.extractHost(currentUrl)) {
                binding.checkRememberDomain.isChecked = false
            }
            if (currentUrl != edited) binding.pickerHint.visibility = View.GONE
            currentUrl = edited
            updateUrlDisplay()
            dialog.dismiss()
        }
    }

    private fun populateBrowsers(browsers: List<BrowserInfo>) {
        if (browsers.isEmpty()) {
            binding.browserStatus.setText(R.string.no_browser)
            binding.btnOpenSettings.visibility = View.VISIBLE
            return
        }
        binding.browserStatus.visibility = View.GONE
        binding.browserGridContainer.visibility = View.VISIBLE
        val grid = binding.browserGridContainer
        grid.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft && right > left) {
                renderGrid(browsers, right - left)
            }
        }
        if (grid.width > 0) renderGrid(browsers, grid.width)
    }

    private fun renderGrid(browsers: List<BrowserInfo>, width: Int) {
        val density = resources.displayMetrics.density
        val fontScale = resources.configuration.fontScale.coerceAtLeast(1f)
        val maxColumns = BrowserOrdering.gridColumns(width / density, fontScale)
        val sizes = BrowserOrdering.gridRowSizes(browsers.size, maxColumns)
        val cellWidth = minOf(width / sizes.first(), (72 * density * fontScale).toInt())
        binding.browserGridContainer.removeAllViews()
        val iterator = browsers.iterator()
        for (size in sizes) {
            val row = LinearLayout(this)
            binding.browserGridContainer.addView(row, cellWidth * size, LinearLayout.LayoutParams.WRAP_CONTENT)
            repeat(size) {
                val browser = iterator.next()
                val item = ItemBrowserBinding.inflate(layoutInflater, row, true)
                item.browserLabel.text = browser.label
                if (browser.icon != null) {
                    item.browserIcon.setImageDrawable(browser.icon)
                } else {
                    item.browserIcon.setImageResource(android.R.drawable.sym_def_app_icon)
                }
                item.root.setOnClickListener { onBrowserSelected(browser) }
            }
        }
    }

    private fun onBrowserSelected(browser: BrowserInfo) {
        if (pendingResume != null) return
        val launched = launchBrowser(browser)
        rememberSelection(RuleAction.DIRECT, browser.packageName, launched)
        if (launched && isCustomTab) {
            ConfigStore.putBoolean(
                this,
                PrefsKeys.KEY_STRIP_CUSTOM_TABS_EXTRAS,
                binding.checkStripCustomTab.isChecked
            )
        }

        recordLaunch(browser.packageName, launched, decisionReason.ifEmpty { "picker_launch" })
    }

    private fun recordLaunch(targetPackage: String, launched: Boolean, reason: String, failure: String = "launch_failed") {
        InterceptLogStore.append(
            this,
            InterceptLogEntry(
                timestampMs = System.currentTimeMillis(),
                callingPackage = callingPackageName.ifEmpty { "manual" },
                originalTargetPackage = originalTargetPackage.ifEmpty { "unknown" },
                selectedBrowser = targetPackage,
                url = currentUrl,
                isCustomTab = isCustomTab,
                sourceUserId = sourceUserId,
                note = if (launched) reason else failure
            )
        )
        if (launched) finish()
    }

    private fun launchBrowser(browser: BrowserInfo): Boolean {
        val uri = Uri.parse(currentUrl)
        val explicitIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            setClassName(browser.packageName, browser.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val firstTry = runCatching {
            startActivity(explicitIntent)
        }
        if (firstTry.isSuccess) return true

        val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            setPackage(browser.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val secondTry = runCatching {
            startActivity(fallbackIntent)
        }
        if (secondTry.isFailure) {
            Toast.makeText(
                this,
                "无法启动 ${browser.label}: ${secondTry.exceptionOrNull()?.message ?: "未知错误"}",
                Toast.LENGTH_SHORT
            ).show()
            return false
        }
        return true
    }

    private fun onBypassOriginal() {
        if (sourceUserId != 0 || intent.hasExtra(PrefsKeys.EXTRA_PROFILE_SENDER)) {
            // 发送未抛异常不等于发生了页面切换。等待选择窗离开前台，不在主用户重拼链接。
            if (resumeProfileStart()) {
                waitForResume(PendingResume.PROFILE, PROFILE_RESUME_TIMEOUT_MS)
            } else {
                resumeFailed()
            }
            return
        }
        if (sendReplayRequest()) {
            // 系统接管成功时原页面会覆盖选择窗；令牌失效时回放回到本窗 onNewIntent。
            waitForResume(PendingResume.REPLAY, REPLAY_RESUME_TIMEOUT_MS)
        } else {
            completeBypass(launchLocalFallback(), "user_bypass_local")
        }
    }

    private fun completeBypass(
        launched: Boolean,
        reason: String,
        remember: Boolean = binding.checkRememberDomain.isChecked
    ) {
        rememberSelection(RuleAction.BYPASS, null, launched, remember)
        recordLaunch("bypass:${originalTargetPackage.ifEmpty { "system" }}", launched, reason, "bypass_failed")
    }

    private fun waitForResume(mode: PendingResume, timeoutMs: Long) {
        pendingResume = mode
        setWaitingForResume(true)
        binding.root.postDelayed(resumeTimeout, timeoutMs)
    }

    private fun resumeFailed() {
        clearPendingResume()
        setWaitingForResume(false)
        completeBypass(false, "bypass_failed")
    }

    private fun setWaitingForResume(waiting: Boolean) {
        // 等待期间固定点击时的域名和勾选状态。一次性请求无法再次发送。
        binding.pickerUrl.isEnabled = !waiting
        binding.btnCleanUrl.isEnabled = !waiting
        binding.checkRememberDomain.isEnabled = !waiting
        binding.btnBypassOriginal.isEnabled = false
        binding.btnBypassOriginal.setText(if (waiting) R.string.profile_resuming else R.string.profile_resume_failed)
    }

    @Suppress("DEPRECATION")
    private fun resumeProfileStart(): Boolean {
        return runCatching {
            val deadline = intent.getLongExtra(PrefsKeys.EXTRA_PROFILE_DEADLINE, 0L)
            if (SystemClock.elapsedRealtime() >= deadline || !hasWindowFocus()) return@runCatching false
            val sender = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(PrefsKeys.EXTRA_PROFILE_SENDER, IntentSender::class.java)
            } else {
                intent.getParcelableExtra<IntentSender>(PrefsKeys.EXTRA_PROFILE_SENDER)
            } ?: return@runCatching false
            if (callingPackageName.isBlank() || sender.creatorPackage != callingPackageName) {
                return@runCatching false
            }
            val options = if (Build.VERSION.SDK_INT >= 34) {
                val mode = if (Build.VERSION.SDK_INT >= 36) {
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                } else {
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                }
                ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle()
            } else null
            startIntentSender(sender, null, 0, 0, 0, options)
            true
        }.getOrDefault(false)
    }

    /**
     * 同一用户的一次性回放请求，双开场景不走这条路径。
     * 不带 NEW_TASK 并使用 CLEAR_TOP/SINGLE_TOP：系统未接管时由本窗 onNewIntent 接住并改走本地降级，
     * 若本窗已不在栈顶则由带完整状态的新实例处理。
     */
    private fun sendReplayRequest(): Boolean {
        if (bypassToken.isBlank()) return false
        val replayIntent = Intent(PrefsKeys.ACTION_REPLAY_BYPASS).apply {
            setClass(this@PickerActivity, PickerActivity::class.java)
            putExtra(PrefsKeys.EXTRA_BYPASS_TOKEN, bypassToken)
            putExtra(PrefsKeys.EXTRA_ORIGINAL_URL, currentUrl)
            putExtra(PrefsKeys.EXTRA_CALLING_PACKAGE, callingPackageName)
            putExtra(PrefsKeys.EXTRA_ORIGINAL_TARGET_PACKAGE, originalTargetPackage)
            putExtra(PrefsKeys.EXTRA_ORIGINAL_TARGET_ACTIVITY, originalTargetActivity)
            putExtra(PrefsKeys.EXTRA_IS_CUSTOM_TAB, isCustomTab)
            putExtra(PrefsKeys.EXTRA_SOURCE_USER_ID, sourceUserId)
            putExtra(PrefsKeys.EXTRA_REMEMBER_DOMAIN, binding.checkRememberDomain.isChecked)
            addFlags(
                Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        return runCatching { startActivity(replayIntent) }.isSuccess
    }

    /**
     * 无令牌或回放不可用时的本地降级放行（原组件 -> 原包名 -> 系统默认）。
     */
    private fun launchLocalFallback(): Boolean {
        val uri = Uri.parse(currentUrl)
        if (originalTargetPackage.isNotBlank() &&
            originalTargetPackage !in PrefsKeys.SYSTEM_RESOLVER_PACKAGES &&
            originalTargetActivity.isNotBlank()
        ) {
            val componentIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setClassName(originalTargetPackage, originalTargetActivity)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { startActivity(componentIntent) }.isSuccess) {
                return true
            }
        }

        if (originalTargetPackage.isNotBlank() &&
            originalTargetPackage !in PrefsKeys.SYSTEM_RESOLVER_PACKAGES
        ) {
            val pkgIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                setPackage(originalTargetPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { startActivity(pkgIntent) }.isSuccess) {
                return true
            }
        }

        val systemIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallbackResult = runCatching { startActivity(systemIntent) }
        if (fallbackResult.isFailure) {
            Toast.makeText(
                this,
                "按原方式放行失败: ${fallbackResult.exceptionOrNull()?.message ?: "未知错误"}",
                Toast.LENGTH_SHORT
            ).show()
            return false
        }
        return true
    }

    private fun rememberSelection(
        action: RuleAction,
        targetPackage: String?,
        launched: Boolean,
        remember: Boolean = binding.checkRememberDomain.isChecked
    ) {
        val rule = DomainRule.forSelection(currentUrl, action, targetPackage, remember, launched) ?: return
        ConfigStore.saveDomainRule(this, rule)
        val host = rule.pattern
        val tip = when {
            packageName == PrefsKeys.MODULE_PACKAGE && ConfigStore.isPending(this, PrefsKeys.KEY_DOMAIN_RULES) ->
                "已在本机保存 $host，等待同步到框架"
            action == RuleAction.BYPASS -> "已记住域名 $host 自动放行"
            action == RuleAction.OPEN_APP -> "已记住域名 $host 的应用"
            else -> "已记住域名 $host 的浏览器规则"
        }
        Toast.makeText(this, tip, Toast.LENGTH_SHORT).show()
    }

    private fun recordCancelLog() {
        InterceptLogStore.append(
            this,
            InterceptLogEntry(
                timestampMs = System.currentTimeMillis(),
                callingPackage = callingPackageName.ifEmpty { "manual" },
                originalTargetPackage = originalTargetPackage.ifEmpty { "unknown" },
                selectedBrowser = "cancelled",
                url = currentUrl,
                isCustomTab = isCustomTab,
                sourceUserId = sourceUserId,
                note = "user_cancelled"
            )
        )
    }

    private fun resolveAppLabel(pkg: String): String {
        return runCatching {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrDefault(pkg)
    }
}
