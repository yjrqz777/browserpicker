package io.yjrqz777.libxposed.browserpicker.ui.settings

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.WindowInsets
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import io.github.libxposed.service.XposedService
import io.yjrqz777.libxposed.browserpicker.App
import io.yjrqz777.libxposed.browserpicker.R
import io.yjrqz777.libxposed.browserpicker.data.AppRule
import io.yjrqz777.libxposed.browserpicker.data.BrowserInfo
import io.yjrqz777.libxposed.browserpicker.data.BrowserScanner
import io.yjrqz777.libxposed.browserpicker.data.ConfigStore
import io.yjrqz777.libxposed.browserpicker.data.DomainRule
import io.yjrqz777.libxposed.browserpicker.data.InterceptLogStore
import io.yjrqz777.libxposed.browserpicker.data.PrefsKeys
import io.yjrqz777.libxposed.browserpicker.data.RuleAction
import io.yjrqz777.libxposed.browserpicker.data.RuleCodec
import io.yjrqz777.libxposed.browserpicker.databinding.ActivityMainBinding
import io.yjrqz777.libxposed.browserpicker.databinding.ItemLogBinding
import io.yjrqz777.libxposed.browserpicker.databinding.ItemManageBrowserBinding
import io.yjrqz777.libxposed.browserpicker.databinding.ItemRuleBinding
import io.yjrqz777.libxposed.browserpicker.ui.picker.PickerActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@SuppressLint("SetTextI18n")
class MainActivity : Activity(), App.ServiceStateListener {

    private var xposedService: XposedService? = null
    private lateinit var binding: ActivityMainBinding
    private var updatingSwitches = false
    private var scannedBrowsers: List<BrowserInfo> = emptyList()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    private val scopeCallback = object : XposedService.OnScopeEventListener {
        override fun onScopeRequestApproved(approved: List<String>) {
            runOnUiThread {
                Toast.makeText(
                    this@MainActivity,
                    "作用域已授权: $approved",
                    Toast.LENGTH_SHORT
                ).show()
                refreshServiceStatus(xposedService)
            }
        }

        override fun onScopeRequestFailed(message: String) {
            runOnUiThread {
                Toast.makeText(
                    this@MainActivity,
                    "作用域申请失败: $message",
                    Toast.LENGTH_SHORT
                ).show()
                refreshServiceStatus(xposedService)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupWindowInsets()
        binding.statusTitle.text = getString(R.string.status_loading)
        binding.statusBadge.text = "连接中"
        bindListeners()
        refreshAllSections()
    }

    override fun onStart() {
        super.onStart()
        App.addServiceStateListener(this, true)
    }

    override fun onResume() {
        super.onResume()
        refreshDomainRulesSection()
        refreshLogsSection()
    }

    override fun onStop() {
        App.removeServiceStateListener(this)
        super.onStop()
    }

    override fun onServiceStateChanged(service: XposedService?) {
        xposedService = service
        runOnUiThread {
            refreshServiceStatus(service)
            refreshAllSections()
        }
    }

    @Suppress("DEPRECATION")
    private fun setupWindowInsets() {
        val baseStart = binding.contentContainer.paddingStart
        val baseTop = binding.contentContainer.paddingTop
        val baseEnd = binding.contentContainer.paddingEnd
        val baseBottom = binding.contentContainer.paddingBottom

        binding.rootScroll.setOnApplyWindowInsetsListener { _, insets ->
            val topInset: Int
            val bottomInset: Int
            val leftInset: Int
            val rightInset: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                topInset = bars.top
                bottomInset = bars.bottom
                leftInset = bars.left
                rightInset = bars.right
            } else {
                topInset = insets.systemWindowInsetTop
                bottomInset = insets.systemWindowInsetBottom
                leftInset = insets.systemWindowInsetLeft
                rightInset = insets.systemWindowInsetRight
            }
            binding.contentContainer.setPaddingRelative(
                baseStart + leftInset,
                baseTop + topInset,
                baseEnd + rightInset,
                baseBottom + bottomInset
            )
            insets
        }
        binding.rootScroll.requestApplyInsets()
    }

    private fun bindListeners() {
        binding.btnRequestScope.setOnClickListener {
            val service = xposedService
            if (service == null) {
                Toast.makeText(this, "请先在 LSPosed 中启用模块", Toast.LENGTH_SHORT).show()
            } else {
                service.requestScope(listOf("system"), scopeCallback)
            }
        }

        binding.btnHotReload.setOnClickListener {
            val service = xposedService ?: return@setOnClickListener
            if (service.apiVersion < 102) return@setOnClickListener
            val targets = service.runningTargets
            if (targets.isEmpty()) {
                Toast.makeText(this, "当前没有运行中的目标进程", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            for (target in targets) {
                service.hotReloadModule(target, null) { proc, result ->
                    runOnUiThread {
                        Toast.makeText(
                            this@MainActivity,
                            "热重载 ${proc.processName}: $result",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }

        binding.btnPreviewPicker.setOnClickListener {
            val previewIntent = Intent(this, PickerActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse("https://example.com/article?utm_source=preview&id=42")
                putExtra(PrefsKeys.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(PrefsKeys.EXTRA_ORIGINAL_TARGET_PACKAGE, "com.android.chrome")
                putExtra(PrefsKeys.EXTRA_DECISION_REASON, "local_preview")
            }
            startActivity(previewIntent)
        }

        binding.rowModuleEnabled.setOnClickListener { binding.switchModuleEnabled.toggle() }
        binding.rowCustomTabs.setOnClickListener { binding.switchCustomTabs.toggle() }
        binding.rowStripCustomTabs.setOnClickListener { binding.switchStripCustomTabs.toggle() }
        binding.rowInAppWebview.setOnClickListener { binding.switchInAppWebview.toggle() }
        binding.rowCleanTracking.setOnClickListener { binding.switchCleanTracking.toggle() }
        binding.rowPortalBrowser.setOnClickListener { showPortalBrowserDialog() }

        binding.switchModuleEnabled.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            saveBooleanPref(PrefsKeys.KEY_MODULE_ENABLED, isChecked)
        }

        binding.switchCustomTabs.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            saveBooleanPref(PrefsKeys.KEY_INTERCEPT_CUSTOM_TABS, isChecked)
        }

        binding.switchStripCustomTabs.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            saveBooleanPref(PrefsKeys.KEY_STRIP_CUSTOM_TABS_EXTRAS, isChecked)
        }

        binding.switchInAppWebview.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            saveBooleanPref(PrefsKeys.KEY_INTERCEPT_IN_APP_WEBVIEW, isChecked)
        }

        binding.switchCleanTracking.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            saveBooleanPref(PrefsKeys.KEY_CLEAN_TRACKING_PARAMS, isChecked)
        }

        binding.btnRescanBrowsers.setOnClickListener {
            refreshBrowsersSection()
            Toast.makeText(this, "已刷新浏览器列表 (${scannedBrowsers.size})", Toast.LENGTH_SHORT).show()
        }

        binding.btnAddAppRule.setOnClickListener {
            showAddRuleDialog(isDomain = false)
        }

        binding.btnAddDomainRule.setOnClickListener {
            showAddRuleDialog(isDomain = true)
        }

        binding.btnRefreshLogs.setOnClickListener {
            refreshLogsSection()
        }

        binding.btnClearLogs.setOnClickListener {
            InterceptLogStore.clear(this)
            refreshLogsSection()
            Toast.makeText(this, "已清空拦截日志", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshAllSections() {
        loadSwitchesIntoUi()
        refreshBrowsersSection()
        refreshPortalBrowserSummary()
        refreshAppRulesSection()
        refreshDomainRulesSection()
        refreshLogsSection()
    }

    private fun refreshServiceStatus(service: XposedService?) {
        if (service == null) {
            binding.statusCard.setBackgroundResource(R.drawable.bg_status_inactive)
            binding.statusTitle.setTextColor(getColor(R.color.status_inactive_accent))
            binding.statusTitle.text = "模块未激活"
            binding.statusBadge.setBackgroundResource(R.drawable.bg_badge_inactive)
            binding.statusBadge.setTextColor(getColor(R.color.status_inactive_accent))
            binding.statusBadge.text = "未连接"
            binding.statusDetail.text = "请在 LSPosed 中启用本模块并勾选系统框架，当前修改仅保存于本地配置"
            binding.btnHotReload.isEnabled = false
            binding.btnHotReload.alpha = 0.45f
            return
        }

        val scopeList = service.scope
        val hasSystemScope = scopeList.contains("system") || scopeList.contains("android")
        if (hasSystemScope) {
            binding.statusCard.setBackgroundResource(R.drawable.bg_status_active)
            binding.statusTitle.setTextColor(getColor(R.color.status_active_accent))
            binding.statusTitle.text = getString(R.string.status_active)
            binding.statusBadge.setBackgroundResource(R.drawable.bg_badge_active)
            binding.statusBadge.setTextColor(getColor(R.color.status_active_accent))
            binding.statusBadge.text = "system 已就绪"
        } else {
            binding.statusCard.setBackgroundResource(R.drawable.bg_status_inactive)
            binding.statusTitle.setTextColor(getColor(R.color.status_inactive_accent))
            binding.statusTitle.text = "已激活 · 待授权作用域"
            binding.statusBadge.setBackgroundResource(R.drawable.bg_badge_inactive)
            binding.statusBadge.setTextColor(getColor(R.color.status_inactive_accent))
            binding.statusBadge.text = "缺少 system"
        }

        val targetsText = if (service.apiVersion >= 102) {
            service.runningTargets.joinToString(", ") { it.processName }.ifEmpty { "无" }
        } else {
            "API < 102"
        }
        binding.statusDetail.text = buildString {
            appendLine("框架：${service.frameworkName} ${service.frameworkVersion}（API ${service.apiVersion}）")
            appendLine("作用域：${scopeList.ifEmpty { listOf("未勾选") }.joinToString(", ")}")
            append("目标进程：$targetsText")
        }

        val canHotReload = service.apiVersion >= 102
        binding.btnHotReload.isEnabled = canHotReload
        binding.btnHotReload.alpha = if (canHotReload) 1f else 0.45f
    }

    private fun loadSwitchesIntoUi() {
        updatingSwitches = true
        binding.switchModuleEnabled.isChecked = ConfigStore.getBoolean(
            this,
            PrefsKeys.KEY_MODULE_ENABLED,
            PrefsKeys.DEFAULT_MODULE_ENABLED
        )
        binding.switchCustomTabs.isChecked = ConfigStore.getBoolean(
            this,
            PrefsKeys.KEY_INTERCEPT_CUSTOM_TABS,
            PrefsKeys.DEFAULT_INTERCEPT_CUSTOM_TABS
        )
        binding.switchStripCustomTabs.isChecked = ConfigStore.getBoolean(
            this,
            PrefsKeys.KEY_STRIP_CUSTOM_TABS_EXTRAS,
            PrefsKeys.DEFAULT_STRIP_CUSTOM_TABS_EXTRAS
        )
        binding.switchInAppWebview.isChecked = ConfigStore.getBoolean(
            this,
            PrefsKeys.KEY_INTERCEPT_IN_APP_WEBVIEW,
            PrefsKeys.DEFAULT_INTERCEPT_IN_APP_WEBVIEW
        )
        binding.switchCleanTracking.isChecked = ConfigStore.getBoolean(
            this,
            PrefsKeys.KEY_CLEAN_TRACKING_PARAMS,
            PrefsKeys.DEFAULT_CLEAN_TRACKING_PARAMS
        )
        updatingSwitches = false
    }

    private fun refreshBrowsersSection() {
        scannedBrowsers = BrowserScanner.syncKnownBrowsers(this)
        val hidden = ConfigStore.getStringSet(this, PrefsKeys.KEY_HIDDEN_BROWSERS).toMutableSet()

        val visibleCount = scannedBrowsers.count { it.packageName !in hidden }
        binding.browserCountBadge.text = "共 ${scannedBrowsers.size} 个，悬浮窗已开启 $visibleCount 个（开关控制是否显示）"
        binding.browserManageContainer.removeAllViews()
        if (scannedBrowsers.isEmpty()) {
            binding.browserManageContainer.addView(createEmptyHint("未扫描到已安装浏览器"))
            return
        }

        val inflater = LayoutInflater.from(this)
        scannedBrowsers.forEachIndexed { index, browser ->
            if (index > 0) {
                binding.browserManageContainer.addView(createDivider())
            }
            val item = ItemManageBrowserBinding.inflate(inflater, binding.browserManageContainer, false)
            item.manageBrowserLabel.text = browser.label
            item.manageBrowserPkg.text = browser.packageName
            if (browser.icon != null) {
                item.manageBrowserIcon.setImageDrawable(browser.icon)
            } else {
                item.manageBrowserIcon.setImageResource(android.R.drawable.sym_def_app_icon)
            }

            item.btnMoveUp.isEnabled = index > 0
            item.btnMoveUp.alpha = if (index > 0) 1f else 0.35f
            item.btnMoveDown.isEnabled = index < scannedBrowsers.lastIndex
            item.btnMoveDown.alpha = if (index < scannedBrowsers.lastIndex) 1f else 0.35f
            item.btnMoveUp.setOnClickListener {
                moveBrowser(index, index - 1)
            }
            item.btnMoveDown.setOnClickListener {
                moveBrowser(index, index + 1)
            }

            item.switchVisible.setOnCheckedChangeListener(null)
            item.switchVisible.isChecked = browser.packageName !in hidden
            item.switchVisible.setOnCheckedChangeListener { _, isVisible ->
                val latestHidden = ConfigStore.getStringSet(this, PrefsKeys.KEY_HIDDEN_BROWSERS).toMutableSet()
                if (isVisible) {
                    latestHidden.remove(browser.packageName)
                } else {
                    latestHidden.add(browser.packageName)
                }
                ConfigStore.putStringSet(this, PrefsKeys.KEY_HIDDEN_BROWSERS, latestHidden)
                val nowVisible = scannedBrowsers.count { it.packageName !in latestHidden }
                binding.browserCountBadge.text = "共 ${scannedBrowsers.size} 个，悬浮窗已开启 $nowVisible 个（开关控制是否显示）"
            }

            binding.browserManageContainer.addView(item.root)
        }
    }

    private fun moveBrowser(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in scannedBrowsers.indices || toIndex !in scannedBrowsers.indices) return
        val mutable = scannedBrowsers.map { it.packageName }.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        ConfigStore.putString(this, PrefsKeys.KEY_BROWSER_ORDER, RuleCodec.encodeOrder(mutable))
        refreshBrowsersSection()
    }

    private fun refreshAppRulesSection() {
        val rules = RuleCodec.decodeAppRules(ConfigStore.getString(this, PrefsKeys.KEY_APP_RULES, ""))
        binding.appRulesContainer.removeAllViews()
        if (rules.isEmpty()) {
            binding.appRulesContainer.addView(createEmptyHint("暂无来源 App 规则"))
            return
        }
        val inflater = LayoutInflater.from(this)
        rules.forEachIndexed { index, rule ->
            if (index > 0) {
                binding.appRulesContainer.addView(createDivider())
            }
            val item = ItemRuleBinding.inflate(inflater, binding.appRulesContainer, false)
            item.ruleTitle.text = rule.callerPackage
            item.ruleDetail.text = formatRuleAction(rule.action, rule.targetBrowser)
            item.btnDeleteRule.setOnClickListener {
                val updated = rules.filterNot { it.callerPackage == rule.callerPackage }
                ConfigStore.putString(this, PrefsKeys.KEY_APP_RULES, RuleCodec.encodeAppRules(updated))
                refreshAppRulesSection()
            }
            binding.appRulesContainer.addView(item.root)
        }
    }

    private fun refreshDomainRulesSection() {
        val rules = RuleCodec.decodeDomainRules(ConfigStore.getString(this, PrefsKeys.KEY_DOMAIN_RULES, ""))
        binding.domainRulesContainer.removeAllViews()
        if (rules.isEmpty()) {
            binding.domainRulesContainer.addView(createEmptyHint("暂无域名规则"))
            return
        }
        val inflater = LayoutInflater.from(this)
        rules.forEachIndexed { index, rule ->
            if (index > 0) {
                binding.domainRulesContainer.addView(createDivider())
            }
            val item = ItemRuleBinding.inflate(inflater, binding.domainRulesContainer, false)
            item.ruleTitle.text = rule.pattern
            item.ruleDetail.text = formatRuleAction(rule.action, rule.targetBrowser)
            item.btnDeleteRule.setOnClickListener {
                val updated = rules.filterNot { it.pattern.equals(rule.pattern, ignoreCase = true) }
                ConfigStore.putString(this, PrefsKeys.KEY_DOMAIN_RULES, RuleCodec.encodeDomainRules(updated))
                refreshDomainRulesSection()
            }
            binding.domainRulesContainer.addView(item.root)
        }
    }

    private fun refreshLogsSection() {
        val logs = InterceptLogStore.list(this)
        binding.logsContainer.removeAllViews()
        if (logs.isEmpty()) {
            binding.logsContainer.addView(createEmptyHint("暂无拦截记录"))
            return
        }
        val inflater = LayoutInflater.from(this)
        logs.forEachIndexed { index, entry ->
            if (index > 0) {
                binding.logsContainer.addView(createDivider())
            }
            val item = ItemLogBinding.inflate(inflater, binding.logsContainer, false)
            val timeStr = timeFormat.format(Date(entry.timestampMs))
            item.logHeader.text = "$timeStr · ${entry.callingPackage} -> ${entry.selectedBrowser}"
            item.logUrl.text = entry.url
            val extraTags = buildList {
                add("原目标: ${entry.originalTargetPackage}")
                if (entry.isCustomTab) add("Custom Tab")
                if (entry.sourceUserId != 0) add("User ${entry.sourceUserId}")
                if (entry.note.isNotEmpty()) add(entry.note)
            }
            item.logMeta.text = extraTags.joinToString(" · ")
            item.root.setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("url", entry.url))
                Toast.makeText(this, "已复制该条日志链接", Toast.LENGTH_SHORT).show()
            }
            binding.logsContainer.addView(item.root)
        }
    }

    private fun showAddRuleDialog(isDomain: Boolean) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }

        val input = EditText(this).apply {
            hint = if (isDomain) "域名或通配符，例如 *.github.com" else "来源 App 包名，例如 com.tencent.mm"
        }
        container.addView(input)

        val actionLabels = listOf("指定浏览器直达", "始终弹出选择面板", "直接放行（不拦截）")
        val actionValues = listOf(RuleAction.DIRECT, RuleAction.ASK, RuleAction.BYPASS)
        val actionSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, actionLabels)
        }
        container.addView(actionSpinner)

        val browserLabels = scannedBrowsers.map { "${it.label} (${it.packageName})" }
        val browserPackages = scannedBrowsers.map { it.packageName }
        val browserSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                browserLabels.ifEmpty { listOf("无可用浏览器") }
            )
        }
        container.addView(browserSpinner)

        actionSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                browserSpinner.visibility = if (actionValues[position] == RuleAction.DIRECT) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        AlertDialog.Builder(this)
            .setTitle(if (isDomain) "添加域名规则" else "添加来源 App 规则")
            .setView(container)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_confirm) { _, _ ->
                val rawKey = input.text?.toString()?.trim().orEmpty()
                if (rawKey.isEmpty()) {
                    Toast.makeText(this, "请输入规则匹配内容", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val selectedAction = actionValues[actionSpinner.selectedItemPosition]
                val targetBrowser = if (selectedAction == RuleAction.DIRECT) {
                    browserPackages.getOrNull(browserSpinner.selectedItemPosition)
                } else {
                    null
                }
                if (selectedAction == RuleAction.DIRECT && targetBrowser.isNullOrEmpty()) {
                    Toast.makeText(this, "未找到可选浏览器", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                if (isDomain) {
                    val normalized = DomainRule.normalizeDomainPattern(rawKey)
                    val existing = RuleCodec.decodeDomainRules(ConfigStore.getString(this, PrefsKeys.KEY_DOMAIN_RULES, ""))
                        .filterNot { it.pattern.equals(normalized, ignoreCase = true) }
                        .toMutableList()
                    existing.add(0, DomainRule(normalized, selectedAction, targetBrowser))
                    ConfigStore.putString(this, PrefsKeys.KEY_DOMAIN_RULES, RuleCodec.encodeDomainRules(existing))
                    refreshDomainRulesSection()
                } else {
                    val existing = RuleCodec.decodeAppRules(ConfigStore.getString(this, PrefsKeys.KEY_APP_RULES, ""))
                        .filterNot { it.callerPackage == rawKey }
                        .toMutableList()
                    existing.add(0, AppRule(rawKey, selectedAction, targetBrowser))
                    ConfigStore.putString(this, PrefsKeys.KEY_APP_RULES, RuleCodec.encodeAppRules(existing))
                    refreshAppRulesSection()
                }
            }
            .show()
    }

    private fun saveBooleanPref(key: String, value: Boolean) {
        ConfigStore.putBoolean(this, key, value)
    }

    private fun refreshPortalBrowserSummary() {
        val current = ConfigStore.getString(this, PrefsKeys.KEY_PORTAL_BROWSER, PrefsKeys.PORTAL_ACTION_ASK)
        val summary = when {
            current.isBlank() -> "当前：弹出选择悬浮窗（默认）"
            current == PrefsKeys.PORTAL_ACTION_BYPASS -> "当前：不拦截（走系统默认）"
            else -> {
                val label = scannedBrowsers.firstOrNull { it.packageName == current }?.label
                if (label != null) "当前：直达 $label ($current)" else "当前：直达 $current"
            }
        }
        binding.textPortalBrowserValue.text = summary
    }

    private fun showPortalBrowserDialog() {
        val labels = mutableListOf("弹出选择悬浮窗（默认）", "不拦截（走系统默认）")
        val values = mutableListOf(PrefsKeys.PORTAL_ACTION_ASK, PrefsKeys.PORTAL_ACTION_BYPASS)
        for (browser in scannedBrowsers) {
            labels.add("直达 ${browser.label} (${browser.packageName})")
            values.add(browser.packageName)
        }
        val current = ConfigStore.getString(this, PrefsKeys.KEY_PORTAL_BROWSER, PrefsKeys.PORTAL_ACTION_ASK)
        val checkedIndex = values.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("选择小米传送门专属浏览器")
            .setSingleChoiceItems(labels.toTypedArray(), checkedIndex) { dialog, which ->
                val selected = values[which]
                ConfigStore.putString(this, PrefsKeys.KEY_PORTAL_BROWSER, selected)
                refreshPortalBrowserSummary()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun formatRuleAction(action: RuleAction, targetBrowser: String?): String {
        return when (action) {
            RuleAction.ASK -> "动作: 始终询问"
            RuleAction.BYPASS -> "动作: 直接放行（不拦截）"
            RuleAction.DIRECT -> {
                val label = scannedBrowsers.firstOrNull { it.packageName == targetBrowser }?.label
                if (label != null) {
                    "动作: 直达 $label ($targetBrowser)"
                } else {
                    "动作: 直达 ${targetBrowser.orEmpty()}"
                }
            }
        }
    }

    private fun createDivider(): View {
        return View(this).apply {
            val heightPx = (resources.displayMetrics.density).toInt().coerceAtLeast(1)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                heightPx
            )
            setBackgroundColor(getColor(R.color.divider))
        }
    }

    private fun createEmptyHint(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(getColor(R.color.text_secondary))
            val padV = (8 * resources.displayMetrics.density).toInt()
            setPadding(0, padV, 0, padV)
        }
    }
}
