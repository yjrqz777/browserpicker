package io.yjrqz777.libxposed.browserpicker.ui.picker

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
import android.widget.Toast
import io.yjrqz777.libxposed.browserpicker.App
import io.yjrqz777.libxposed.browserpicker.R
import io.yjrqz777.libxposed.browserpicker.data.BrowserInfo
import io.yjrqz777.libxposed.browserpicker.data.BrowserScanner
import io.yjrqz777.libxposed.browserpicker.data.DomainRule
import io.yjrqz777.libxposed.browserpicker.data.InterceptLogEntry
import io.yjrqz777.libxposed.browserpicker.data.InterceptLogStore
import io.yjrqz777.libxposed.browserpicker.data.PrefsKeys
import io.yjrqz777.libxposed.browserpicker.data.RuleAction
import io.yjrqz777.libxposed.browserpicker.data.RuleCodec
import io.yjrqz777.libxposed.browserpicker.data.UrlCleaner
import io.yjrqz777.libxposed.browserpicker.databinding.ActivityPickerBinding
import io.yjrqz777.libxposed.browserpicker.databinding.ItemBrowserBinding

@SuppressLint("SetTextI18n")
class PickerActivity : Activity() {

    private lateinit var binding: ActivityPickerBinding
    private var currentUrl: String = ""
    private var callingPackageName: String = ""
    private var originalTargetPackage: String = ""
    private var isCustomTab: Boolean = false
    private var sourceUserId: Int = 0
    private var decisionReason: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val incomingUrl = extractIncomingUrl(intent)
        if (incomingUrl.isNullOrBlank()) {
            Toast.makeText(this, "未检测到有效的网页链接", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        callingPackageName = intent.getStringExtra(PrefsKeys.EXTRA_CALLING_PACKAGE).orEmpty()
        originalTargetPackage = intent.getStringExtra(PrefsKeys.EXTRA_ORIGINAL_TARGET_PACKAGE).orEmpty()
        isCustomTab = intent.getBooleanExtra(PrefsKeys.EXTRA_IS_CUSTOM_TAB, false)
        sourceUserId = intent.getIntExtra(PrefsKeys.EXTRA_SOURCE_USER_ID, 0)
        decisionReason = intent.getStringExtra(PrefsKeys.EXTRA_DECISION_REASON).orEmpty()

        val prefs = App.getConfigPreferences(this)
        val autoClean = prefs.getBoolean(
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
        if (callingPackageName.isNotEmpty()) {
            val callerLabel = resolveAppLabel(callingPackageName)
            metaParts.add("来源: $callerLabel")
        }
        if (originalTargetPackage.isNotEmpty()) {
            metaParts.add("原目标: ${resolveAppLabel(originalTargetPackage)}")
        }
        if (isCustomTab) {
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
            val defaultStrip = App.getConfigPreferences(this).getBoolean(
                PrefsKeys.KEY_STRIP_CUSTOM_TABS_EXTRAS,
                PrefsKeys.DEFAULT_STRIP_CUSTOM_TABS_EXTRAS
            )
            binding.checkStripCustomTab.visibility = View.VISIBLE
            binding.checkStripCustomTab.text = "以普通标签页打开（剥离 Custom Tabs 参数）"
            binding.checkStripCustomTab.isChecked = defaultStrip
        }

        binding.btnCopyUrl.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("url", currentUrl))
            Toast.makeText(this, "链接已复制到剪贴板", Toast.LENGTH_SHORT).show()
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

        binding.btnEditUrl.setOnClickListener {
            showEditUrlDialog()
        }
    }

    private fun updateUrlDisplay() {
        binding.pickerUrl.text = currentUrl
        val host = UrlCleaner.extractHost(currentUrl)
        if (!host.isNullOrEmpty()) {
            binding.checkRememberDomain.visibility = View.VISIBLE
            binding.checkRememberDomain.text = "记住此域名 ($host) 的浏览器选择"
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
        binding.browserListContainer.removeAllViews()

        if (browsers.isEmpty()) {
            binding.pickerHint.visibility = View.VISIBLE
            binding.pickerHint.text = "未扫描到可用的浏览器应用"
            return
        }

        val inflater = LayoutInflater.from(this)
        for (browser in browsers) {
            val itemBinding = ItemBrowserBinding.inflate(inflater, binding.browserListContainer, false)
            itemBinding.browserLabel.text = browser.label
            itemBinding.browserPackage.text = browser.packageName
            if (browser.icon != null) {
                itemBinding.browserIcon.setImageDrawable(browser.icon)
            } else {
                itemBinding.browserIcon.setImageResource(android.R.drawable.sym_def_app_icon)
            }
            itemBinding.root.setOnClickListener {
                onBrowserSelected(browser)
            }
            binding.browserListContainer.addView(itemBinding.root)
        }
    }

    private fun onBrowserSelected(browser: BrowserInfo) {
        if (binding.checkRememberDomain.isChecked) {
            val host = UrlCleaner.extractHost(currentUrl)
            if (!host.isNullOrEmpty()) {
                saveDomainRule(host, browser.packageName)
            }
        }
        if (isCustomTab) {
            App.getConfigPreferences(this)
                .edit()
                .putBoolean(
                    PrefsKeys.KEY_STRIP_CUSTOM_TABS_EXTRAS,
                    binding.checkStripCustomTab.isChecked
                )
                .apply()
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

    private fun saveDomainRule(host: String, browserPackage: String) {
        val prefs = App.getConfigPreferences(this)
        val existing = RuleCodec.decodeDomainRules(prefs.getString(PrefsKeys.KEY_DOMAIN_RULES, ""))
            .filterNot { it.pattern.equals(host, ignoreCase = true) }
            .toMutableList()
        existing.add(0, DomainRule(pattern = host, action = RuleAction.DIRECT, targetBrowser = browserPackage))
        prefs.edit()
            .putString(PrefsKeys.KEY_DOMAIN_RULES, RuleCodec.encodeDomainRules(existing))
            .apply()
        Toast.makeText(this, "已记住域名 $host 的浏览器规则", Toast.LENGTH_SHORT).show()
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
