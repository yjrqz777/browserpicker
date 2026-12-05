package io.github.yjrqz777.browserpicker.ui.picker

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.GridLayout
import android.widget.Toast
import io.github.yjrqz777.browserpicker.R
import io.github.yjrqz777.browserpicker.data.BrowserInfo
import io.github.yjrqz777.browserpicker.data.BrowserScanner
import io.github.yjrqz777.browserpicker.data.ConfigStore
import io.github.yjrqz777.browserpicker.data.DomainRule
import io.github.yjrqz777.browserpicker.data.InterceptLogEntry
import io.github.yjrqz777.browserpicker.data.InterceptLogStore
import io.github.yjrqz777.browserpicker.data.PrefsKeys
import io.github.yjrqz777.browserpicker.data.RuleAction
import io.github.yjrqz777.browserpicker.data.RuleCodec
import io.github.yjrqz777.browserpicker.data.UrlCleaner
import io.github.yjrqz777.browserpicker.databinding.ActivityPickerBinding
import io.github.yjrqz777.browserpicker.databinding.ItemBrowserBinding
import io.github.yjrqz777.browserpicker.ui.settings.MainActivity

@SuppressLint("SetTextI18n")
class PickerActivity : Activity() {

    private lateinit var binding: ActivityPickerBinding
    private var currentUrl: String = ""
    private var callingPackageName: String = ""
    private var originalTargetPackage: String = ""
    private var originalTargetActivity: String = ""
    private var bypassToken: String = ""
    private var isCustomTab: Boolean = false
    private var isInAppWebView: Boolean = false
    private var sourceUserId: Int = 0
    private var decisionReason: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (intent?.action == PrefsKeys.ACTION_REPLAY_BYPASS) {
            Toast.makeText(this, "放行请求已失效，请重新点击链接", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val incomingUrl = extractIncomingUrl(intent)
        if (incomingUrl.isNullOrBlank()) {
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
        currentUrl = cleaned

        binding = ActivityPickerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupHeaderAndActions(autoCleaned = autoClean && cleaned != incomingUrl)
        populateBrowsers()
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
        binding.pickerScrim.setOnClickListener {
            recordCancelLog()
            finish()
        }
        binding.btnCancel.setOnClickListener {
            recordCancelLog()
            finish()
        }

        val metaParts = mutableListOf<String>()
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
            binding.pickerFooterDivider.visibility = View.VISIBLE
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
        binding.btnBypassOriginal.text = "放行（按原方式：$targetHint）"
        binding.btnBypassOriginal.setOnClickListener {
            onBypassOriginal()
        }
    }

    private fun updateUrlDisplay() {
        binding.pickerUrl.text = currentUrl
        val host = UrlCleaner.extractHost(currentUrl)
        if (!host.isNullOrEmpty()) {
            binding.pickerFooterDivider.visibility = View.VISIBLE
            binding.checkRememberDomain.visibility = View.VISIBLE
            binding.checkRememberDomain.text = "记住此域名 ($host)"
        } else {
            binding.checkRememberDomain.visibility = View.GONE
            binding.checkRememberDomain.isChecked = false
        }
    }

    private fun showEditUrlDialog() {
        val input = EditText(this).apply {
            setText(currentUrl)
            setSelection(currentUrl.length)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.btn_edit_url)
            .setView(input)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_confirm) { _, _ ->
                val edited = input.text?.toString()?.trim().orEmpty()
                if (edited.startsWith("http://", ignoreCase = true) ||
                    edited.startsWith("https://", ignoreCase = true)
                ) {
                    currentUrl = edited
                    updateUrlDisplay()
                } else {
                    Toast.makeText(this, "请输入以 http:// 或 https:// 开头的链接", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun populateBrowsers() {
        val browsers = BrowserScanner.scanVisibleBrowsers(this, loadIcons = true)
        binding.browserGridContainer.removeAllViews()

        if (browsers.isEmpty()) {
            binding.pickerHint.visibility = View.VISIBLE
            binding.pickerHint.text = "当前没有开启要在悬浮窗显示的浏览器"
            binding.btnOpenSettings.visibility = View.VISIBLE
            return
        }

        binding.btnOpenSettings.visibility = View.GONE
        val columns = browsers.size.coerceIn(1, 4)
        binding.browserGridContainer.columnCount = columns

        val inflater = LayoutInflater.from(this)
        for (browser in browsers) {
            val itemBinding = ItemBrowserBinding.inflate(inflater, binding.browserGridContainer, false)
            itemBinding.browserLabel.text = browser.label
            if (browser.icon != null) {
                itemBinding.browserIcon.setImageDrawable(browser.icon)
            } else {
                itemBinding.browserIcon.setImageResource(android.R.drawable.sym_def_app_icon)
            }
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            }
            itemBinding.root.layoutParams = params
            itemBinding.root.setOnClickListener {
                onBrowserSelected(browser)
            }
            binding.browserGridContainer.addView(itemBinding.root)
        }
    }

    private fun onBrowserSelected(browser: BrowserInfo) {
        if (binding.checkRememberDomain.isChecked) {
            val host = UrlCleaner.extractHost(currentUrl)
            if (!host.isNullOrEmpty()) {
                saveDomainRule(host, RuleAction.DIRECT, browser.packageName)
            }
        }
        if (isCustomTab) {
            ConfigStore.putBoolean(
                this,
                PrefsKeys.KEY_STRIP_CUSTOM_TABS_EXTRAS,
                binding.checkStripCustomTab.isChecked
            )
        }

        val launched = launchBrowser(browser)
        InterceptLogStore.append(
            this,
            InterceptLogEntry(
                timestampMs = System.currentTimeMillis(),
                callingPackage = callingPackageName.ifEmpty { "manual" },
                originalTargetPackage = originalTargetPackage.ifEmpty { "unknown" },
                selectedBrowser = browser.packageName,
                url = currentUrl,
                isCustomTab = isCustomTab,
                sourceUserId = sourceUserId,
                note = if (launched) {
                    decisionReason.ifEmpty { "picker_launch" }
                } else {
                    "launch_failed"
                }
            )
        )
        finish()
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
        if (binding.checkRememberDomain.isChecked) {
            val host = UrlCleaner.extractHost(currentUrl)
            if (!host.isNullOrEmpty()) {
                saveDomainRule(host, RuleAction.BYPASS, null)
            }
        }

        val replayed = replayViaSystemServer()
        val launched = replayed || launchLocalFallback()
        InterceptLogStore.append(
            this,
            InterceptLogEntry(
                timestampMs = System.currentTimeMillis(),
                callingPackage = callingPackageName.ifEmpty { "manual" },
                originalTargetPackage = originalTargetPackage.ifEmpty { "unknown" },
                selectedBrowser = "bypass:${originalTargetPackage.ifEmpty { "system" }}",
                url = currentUrl,
                isCustomTab = isCustomTab,
                sourceUserId = sourceUserId,
                note = when {
                    replayed -> "user_bypass_replay"
                    launched -> "user_bypass_local"
                    else -> "bypass_failed"
                }
            )
        )
        finish()
    }

    /**
     * 把一次性令牌回传给 `system_server`，由系统进程原位恢复原始跳转。
     * 这是唯一能正确处理「微信多开」「第三方私有内置网页」的放行路径。
     */
    private fun replayViaSystemServer(): Boolean {
        if (bypassToken.isBlank()) return false
        val replayIntent = Intent(PrefsKeys.ACTION_REPLAY_BYPASS).apply {
            setClass(this@PickerActivity, PickerActivity::class.java)
            putExtra(PrefsKeys.EXTRA_BYPASS_TOKEN, bypassToken)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        val result = runCatching { startActivity(replayIntent) }
        if (result.isFailure) {
            Toast.makeText(
                this,
                "回放原始跳转失败: ${result.exceptionOrNull()?.message ?: "未知错误"}",
                Toast.LENGTH_SHORT
            ).show()
            return false
        }
        return true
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

    private fun saveDomainRule(
        host: String,
        action: RuleAction = RuleAction.DIRECT,
        browserPackage: String? = null
    ) {
        val existing = RuleCodec.decodeDomainRules(ConfigStore.getString(this, PrefsKeys.KEY_DOMAIN_RULES, ""))
            .filterNot { it.pattern.equals(host, ignoreCase = true) }
            .toMutableList()
        existing.add(0, DomainRule(pattern = host, action = action, targetBrowser = browserPackage))
        ConfigStore.putString(this, PrefsKeys.KEY_DOMAIN_RULES, RuleCodec.encodeDomainRules(existing))
        val tip = if (action == RuleAction.BYPASS) {
            "已记住域名 $host 自动放行"
        } else {
            "已记住域名 $host 的浏览器规则"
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
