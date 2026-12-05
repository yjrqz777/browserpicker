package io.github.yjrqz777.browserpicker.ui.settings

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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import io.github.libxposed.service.XposedService
import io.github.yjrqz777.browserpicker.App
import io.github.yjrqz777.browserpicker.R
import io.github.yjrqz777.browserpicker.data.AppRule
import io.github.yjrqz777.browserpicker.data.BrowserInfo
import io.github.yjrqz777.browserpicker.data.BrowserOrdering
import io.github.yjrqz777.browserpicker.data.BrowserScanner
import io.github.yjrqz777.browserpicker.data.ConfigStore
import io.github.yjrqz777.browserpicker.data.DomainRule
import io.github.yjrqz777.browserpicker.data.InterceptLogStore
import io.github.yjrqz777.browserpicker.data.PrefsKeys
import io.github.yjrqz777.browserpicker.data.RuleAction
import io.github.yjrqz777.browserpicker.data.RuleCodec
import io.github.yjrqz777.browserpicker.databinding.ActivityMainBinding
import io.github.yjrqz777.browserpicker.databinding.ItemLogBinding
import io.github.yjrqz777.browserpicker.databinding.ItemManageBrowserBinding
import io.github.yjrqz777.browserpicker.databinding.ItemPortalBrowserBinding
import io.github.yjrqz777.browserpicker.databinding.ItemRuleBinding
import io.github.yjrqz777.browserpicker.ui.picker.PickerActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@SuppressLint("SetTextI18n")
class MainActivity : Activity(), App.ServiceStateListener {

    private enum class Tab { HOME, PORTAL, LOGS }

    companion object {
        const val PROJECT_URL = "https://github.com/yjrqz777/browserpicker"
        const val LICENSE_URL = "https://www.apache.org/licenses/LICENSE-2.0"
        const val AUTHOR_NAME = "YJRQZ777"
    }

    private var xposedService: XposedService? = null
    private lateinit var binding: ActivityMainBinding
    private var updatingSwitches = false
    private var scannedBrowsers: List<BrowserInfo> = emptyList()
    private var currentTab = Tab.HOME
    private var showingAbout = false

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
        selectTab(Tab.HOME)
    }

    override fun onStart() {
        super.onStart()
        App.addServiceStateListener(this, true)
    }

    override fun onResume() {
        super.onResume()
        when (currentTab) {
            Tab.HOME -> {
                refreshDomainRulesSection()
                refreshBrowsersSection()
            }
            Tab.PORTAL -> refreshPortalPage()
            Tab.LOGS -> refreshLogsSection()
        }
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
        val topBarStart = binding.topBar.paddingStart
        val topBarTop = binding.topBar.paddingTop
        val topBarEnd = binding.topBar.paddingEnd
        val topBarBottom = binding.topBar.paddingBottom

        binding.rootContainer.setOnApplyWindowInsetsListener { _, insets ->
            val leftInset: Int
            val topInset: Int
            val rightInset: Int
            val bottomInset: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                leftInset = bars.left
                topInset = bars.top
                rightInset = bars.right
                bottomInset = bars.bottom
            } else {
                leftInset = insets.systemWindowInsetLeft
                topInset = insets.systemWindowInsetTop
                rightInset = insets.systemWindowInsetRight
                bottomInset = insets.systemWindowInsetBottom
            }
            binding.topBar.setPaddingRelative(
                topBarStart + leftInset,
                topBarTop + topInset,
                topBarEnd + rightInset,
                topBarBottom
            )
            binding.bottomNav.setPaddingRelative(leftInset, 0, rightInset, bottomInset)
            insets
        }
        binding.rootContainer.requestApplyInsets()
    }

    private fun bindListeners() {
        binding.navHome.setOnClickListener { selectTab(Tab.HOME) }
        binding.navPortal.setOnClickListener { selectTab(Tab.PORTAL) }
        binding.navLogs.setOnClickListener { selectTab(Tab.LOGS) }

        binding.btnAbout.setOnClickListener {
            if (showingAbout) closeAboutPage() else showAboutPage()
        }
        binding.rowProjectUrl.setOnClickListener { openExternalUrl(PROJECT_URL) }
        binding.rowProjectUrl.setOnLongClickListener {
            copyToClipboard(PROJECT_URL, "项目地址已复制")
            true
        }
        binding.rowLicense.setOnClickListener { openExternalUrl(LICENSE_URL) }
        binding.rowLicense.setOnLongClickListener {
            copyToClipboard(LICENSE_URL, "开源协议链接已复制")
            true
        }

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

        binding.btnAddAppRule.setOnClickListener { showAddRuleDialog(isDomain = false) }
        binding.btnAddDomainRule.setOnClickListener { showAddRuleDialog(isDomain = true) }

        binding.portalModeAskRow.setOnClickListener {
            ConfigStore.putString(this, PrefsKeys.KEY_PORTAL_BROWSER, PrefsKeys.PORTAL_ACTION_ASK)
            refreshPortalPage()
        }
        binding.portalModeBypassRow.setOnClickListener {
            ConfigStore.putString(this, PrefsKeys.KEY_PORTAL_BROWSER, PrefsKeys.PORTAL_ACTION_BYPASS)
            refreshPortalPage()
        }

        binding.btnRefreshLogs.setOnClickListener { refreshLogsSection() }
        binding.btnClearLogs.setOnClickListener {
            InterceptLogStore.clear(this)
            refreshLogsSection()
            Toast.makeText(this, "已清空拦截日志", Toast.LENGTH_SHORT).show()
        }
    }

    private fun selectTab(tab: Tab) {
        currentTab = tab
        showingAbout = false
        binding.btnAbout.setText(R.string.btn_about)
        binding.pageAboutScroll.visibility = View.GONE
        binding.pageHomeScroll.visibility = if (tab == Tab.HOME) View.VISIBLE else View.GONE
        binding.pagePortalScroll.visibility = if (tab == Tab.PORTAL) View.VISIBLE else View.GONE
        binding.pageLogsScroll.visibility = if (tab == Tab.LOGS) View.VISIBLE else View.GONE

        val accent = getColor(R.color.accent_primary)
        val secondary = getColor(R.color.text_secondary)
        applyNavState(binding.navHome, binding.navHomeIcon, binding.navHomeLabel, tab == Tab.HOME, accent, secondary)
        applyNavState(binding.navPortal, binding.navPortalIcon, binding.navPortalLabel, tab == Tab.PORTAL, accent, secondary)
        applyNavState(binding.navLogs, binding.navLogsIcon, binding.navLogsLabel, tab == Tab.LOGS, accent, secondary)

        binding.topSubtitle.text = when (tab) {
            Tab.HOME -> "网页链接拦截与浏览器选择器"
            Tab.PORTAL -> "小米传送门专属浏览器策略"
            Tab.LOGS -> "最近拦截记录，最多保留 50 条"
        }

        when (tab) {
            Tab.HOME -> {
                refreshBrowsersSection()
                refreshAppRulesSection()
                refreshDomainRulesSection()
            }
            Tab.PORTAL -> {
                ensureBrowsersLoaded()
                refreshPortalPage()
            }
            Tab.LOGS -> refreshLogsSection()
        }
    }

    private fun applyNavState(
        container: View,
        icon: ImageView,
        label: TextView,
        selected: Boolean,
        accentColor: Int,
        secondaryColor: Int
    ) {
        container.setBackgroundResource(if (selected) R.drawable.bg_nav_pill else 0)
        icon.setColorFilter(if (selected) accentColor else secondaryColor)
        label.setTextColor(if (selected) accentColor else secondaryColor)
        label.alpha = if (selected) 1f else 0.85f
    }

    // ---------------- 关于页面 ----------------

    private fun showAboutPage() {
        showingAbout = true
        binding.pageHomeScroll.visibility = View.GONE
        binding.pagePortalScroll.visibility = View.GONE
        binding.pageLogsScroll.visibility = View.GONE
        binding.pageAboutScroll.visibility = View.VISIBLE
        binding.btnAbout.setText(R.string.btn_back)
        binding.topSubtitle.setText(R.string.about_subtitle)
        renderAboutInfo()
    }

    private fun closeAboutPage() {
        showingAbout = false
        binding.pageAboutScroll.visibility = View.GONE
        selectTab(currentTab)
    }

    private fun renderAboutInfo() {
        binding.aboutVersion.text = getString(R.string.about_version_format, currentVersionName())
        binding.aboutAuthor.text = getString(R.string.about_author_format, AUTHOR_NAME)
        binding.aboutProjectUrl.text = PROJECT_URL
        binding.aboutLicense.setText(R.string.about_license_name)
    }

    @Suppress("DEPRECATION")
    private fun currentVersionName(): String {
        return runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().orEmpty().ifEmpty { "1.0.0" }
    }

    private fun openExternalUrl(url: String) {
        val result = runCatching {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
        if (result.isFailure) {
            Toast.makeText(this, "无法打开链接：$url", Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyToClipboard(text: String, toastText: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("text", text))
        Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show()
    }

    private fun refreshAllSections() {
        loadSwitchesIntoUi()
        refreshBrowsersSection()
        refreshAppRulesSection()
        refreshDomainRulesSection()
        refreshPortalPage()
        refreshLogsSection()
    }

    private fun ensureBrowsersLoaded() {
        if (scannedBrowsers.isEmpty()) {
            scannedBrowsers = BrowserScanner.syncKnownBrowsers(this)
        }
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

    // ---------------- 主页：浏览器管理 ----------------

    private fun refreshBrowsersSection() {
        scannedBrowsers = BrowserScanner.syncKnownBrowsers(this)
        val hidden = ConfigStore.getStringSet(this, PrefsKeys.KEY_HIDDEN_BROWSERS)
        val order = RuleCodec.decodeOrder(ConfigStore.getString(this, PrefsKeys.KEY_BROWSER_ORDER, ""))
        val grouped = BrowserScanner.sortWithHiddenGrouping(scannedBrowsers, hidden, order)
        val enabled = grouped.filter { it.packageName !in hidden }
        val disabled = grouped.filter { it.packageName in hidden }

        binding.browserCountBadge.text =
            "共 ${scannedBrowsers.size} 个 · 悬浮窗已开启 ${enabled.size} 个"

        binding.browserManageContainer.removeAllViews()
        if (scannedBrowsers.isEmpty()) {
            binding.browserManageContainer.addView(createEmptyHint("未扫描到已安装浏览器"))
            return
        }

        val inflater = LayoutInflater.from(this)
        binding.browserManageContainer.addView(createSectionHeader("显示在悬浮窗 · ${enabled.size} 个"))
        if (enabled.isEmpty()) {
            binding.browserManageContainer.addView(createEmptyHint("全部浏览器均已关闭，悬浮窗将没有可选项"))
        } else {
            enabled.forEachIndexed { index, browser ->
                if (index > 0) {
                    binding.browserManageContainer.addView(createDivider())
                }
                binding.browserManageContainer.addView(
                    createBrowserRow(
                        inflater = inflater,
                        browser = browser,
                        hidden = hidden,
                        position = index,
                        groupSize = enabled.size,
                        orderable = true
                    )
                )
            }
        }

        if (disabled.isNotEmpty()) {
            binding.browserManageContainer.addView(createSectionHeader("已隐藏 · ${disabled.size} 个"))
            disabled.forEachIndexed { index, browser ->
                if (index > 0) {
                    binding.browserManageContainer.addView(createDivider())
                }
                binding.browserManageContainer.addView(
                    createBrowserRow(
                        inflater = inflater,
                        browser = browser,
                        hidden = hidden,
                        position = index,
                        groupSize = disabled.size,
                        orderable = false
                    )
                )
            }
        }
    }

    private fun createBrowserRow(
        inflater: LayoutInflater,
        browser: BrowserInfo,
        hidden: Set<String>,
        position: Int,
        groupSize: Int,
        orderable: Boolean
    ): View {
        val item = ItemManageBrowserBinding.inflate(inflater, binding.browserManageContainer, false)
        item.manageBrowserLabel.text = browser.label
        item.manageBrowserPkg.text = browser.packageName
        if (browser.icon != null) {
            item.manageBrowserIcon.setImageDrawable(browser.icon)
        } else {
            item.manageBrowserIcon.setImageResource(android.R.drawable.sym_def_app_icon)
        }

        val canMoveUp = orderable && position > 0
        val canMoveDown = orderable && position < groupSize - 1
        item.btnMoveUp.isEnabled = canMoveUp
        item.btnMoveUp.alpha = if (canMoveUp) 1f else 0.25f
        item.btnMoveDown.isEnabled = canMoveDown
        item.btnMoveDown.alpha = if (canMoveDown) 1f else 0.25f

        if (orderable) {
            item.btnMoveUp.setOnClickListener { moveEnabledBrowser(position, position - 1) }
            item.btnMoveDown.setOnClickListener { moveEnabledBrowser(position, position + 1) }
        } else {
            item.btnMoveUp.setOnClickListener(null)
            item.btnMoveDown.setOnClickListener(null)
        }

        item.switchVisible.setOnCheckedChangeListener(null)
        item.switchVisible.isChecked = browser.packageName !in hidden
        item.switchVisible.setOnCheckedChangeListener { _, isVisible ->
            onBrowserVisibilityChanged(browser, isVisible)
        }
        return item.root
    }

    private fun onBrowserVisibilityChanged(browser: BrowserInfo, visible: Boolean) {
        val latestHidden = ConfigStore.getStringSet(this, PrefsKeys.KEY_HIDDEN_BROWSERS).toMutableSet()
        if (visible) {
            latestHidden.remove(browser.packageName)
            ConfigStore.putStringSet(this, PrefsKeys.KEY_HIDDEN_BROWSERS, latestHidden)
            val base = buildOrderBase()
            val promoted = BrowserOrdering.promoteToEnabledGroupEnd(
                packageNames = base,
                targetPackage = browser.packageName,
                hidden = latestHidden
            )
            ConfigStore.putString(this, PrefsKeys.KEY_BROWSER_ORDER, RuleCodec.encodeOrder(promoted))
        } else {
            latestHidden.add(browser.packageName)
            ConfigStore.putStringSet(this, PrefsKeys.KEY_HIDDEN_BROWSERS, latestHidden)
        }
        refreshBrowsersSection()
    }

    private fun moveEnabledBrowser(fromIndex: Int, toIndex: Int) {
        val hidden = ConfigStore.getStringSet(this, PrefsKeys.KEY_HIDDEN_BROWSERS)
        val order = RuleCodec.decodeOrder(ConfigStore.getString(this, PrefsKeys.KEY_BROWSER_ORDER, ""))
        val enabled = BrowserScanner
            .sortWithHiddenGrouping(scannedBrowsers, hidden, order)
            .filter { it.packageName !in hidden }
        if (fromIndex !in enabled.indices || toIndex !in enabled.indices) return

        val base = buildOrderBase().toMutableList()
        val fromPkg = enabled[fromIndex].packageName
        val toPkg = enabled[toIndex].packageName
        val i1 = base.indexOf(fromPkg)
        val i2 = base.indexOf(toPkg)
        if (i1 < 0 || i2 < 0) return
        val temp = base[i1]
        base[i1] = base[i2]
        base[i2] = temp

        ConfigStore.putString(this, PrefsKeys.KEY_BROWSER_ORDER, RuleCodec.encodeOrder(base))
        refreshBrowsersSection()
    }

    private fun buildOrderBase(): List<String> {
        val stored = RuleCodec.decodeOrder(ConfigStore.getString(this, PrefsKeys.KEY_BROWSER_ORDER, ""))
        val allPackages = scannedBrowsers.map { it.packageName }
        val base = stored.filter { it in allPackages }.toMutableList()
        for (pkg in allPackages) {
            if (pkg !in base) base.add(pkg)
        }
        return base
    }

    // ---------------- 主页：规则列表 ----------------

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

    // ---------------- 传送门页面 ----------------

    private fun refreshPortalPage() {
        ensureBrowsersLoaded()
        val current = ConfigStore.getString(this, PrefsKeys.KEY_PORTAL_BROWSER, PrefsKeys.PORTAL_ACTION_ASK)
        val askSelected = current.isBlank()
        val bypassSelected = current == PrefsKeys.PORTAL_ACTION_BYPASS

        binding.portalModeAskMark.text = if (askSelected) "✓" else ""
        binding.portalModeBypassMark.text = if (bypassSelected) "✓" else ""

        val browserLabel = scannedBrowsers.firstOrNull { it.packageName == current }?.label
        when {
            askSelected -> {
                binding.portalSummaryTitle.text = "弹出选择悬浮窗"
                binding.portalSummaryDetail.text =
                    "长按内容或点击「打开链接」时，跳过系统自带选择面板，直接弹出本模块的浏览器选择悬浮窗。"
            }
            bypassSelected -> {
                binding.portalSummaryTitle.text = "不拦截（走系统默认）"
                binding.portalSummaryDetail.text =
                    "传送门发出的链接将被原样放行，交由系统默认浏览器或系统自带选择面板处理。"
            }
            else -> {
                binding.portalSummaryTitle.text = "直达 ${browserLabel ?: current}"
                binding.portalSummaryDetail.text =
                    "传送门发出的链接将直接使用该浏览器打开，不再弹出选择悬浮窗。"
            }
        }

        binding.portalPackagesDetail.text = PrefsKeys.PORTAL_PACKAGES
            .sorted()
            .joinToString("\n")

        val hidden = ConfigStore.getStringSet(this, PrefsKeys.KEY_HIDDEN_BROWSERS)
        val order = RuleCodec.decodeOrder(ConfigStore.getString(this, PrefsKeys.KEY_BROWSER_ORDER, ""))
        val grouped = BrowserScanner.sortWithHiddenGrouping(scannedBrowsers, hidden, order)

        binding.portalBrowserContainer.removeAllViews()
        if (grouped.isEmpty()) {
            binding.portalBrowserContainer.addView(createEmptyHint("未扫描到已安装浏览器"))
            return
        }

        val inflater = LayoutInflater.from(this)
        grouped.forEachIndexed { index, browser ->
            if (index > 0) {
                binding.portalBrowserContainer.addView(createDivider())
            }
            val item = ItemPortalBrowserBinding.inflate(inflater, binding.portalBrowserContainer, false)
            item.portalBrowserLabel.text = browser.label
            item.portalBrowserPkg.text = browser.packageName
            if (browser.icon != null) {
                item.portalBrowserIcon.setImageDrawable(browser.icon)
            } else {
                item.portalBrowserIcon.setImageResource(android.R.drawable.sym_def_app_icon)
            }

            val selected = current == browser.packageName
            item.portalBrowserMark.text = if (selected) "✓" else ""
            item.portalBrowserLabel.setTextColor(
                getColor(if (selected) R.color.accent_primary else R.color.text_primary)
            )
            item.root.setOnClickListener {
                ConfigStore.putString(this, PrefsKeys.KEY_PORTAL_BROWSER, browser.packageName)
                refreshPortalPage()
            }
            binding.portalBrowserContainer.addView(item.root)
        }
    }

    // ---------------- 日志页面 ----------------

    private fun refreshLogsSection() {
        val logs = InterceptLogStore.list(this)
        binding.logCountBadge.text = "共 ${logs.size} 条 · 点击单条可复制链接"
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

    // ---------------- 规则弹窗与工具方法 ----------------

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
                    val existing = RuleCodec.decodeDomainRules(
                        ConfigStore.getString(this, PrefsKeys.KEY_DOMAIN_RULES, "")
                    )
                        .filterNot { it.pattern.equals(normalized, ignoreCase = true) }
                        .toMutableList()
                    existing.add(0, DomainRule(normalized, selectedAction, targetBrowser))
                    ConfigStore.putString(
                        this,
                        PrefsKeys.KEY_DOMAIN_RULES,
                        RuleCodec.encodeDomainRules(existing)
                    )
                    refreshDomainRulesSection()
                } else {
                    val existing = RuleCodec.decodeAppRules(
                        ConfigStore.getString(this, PrefsKeys.KEY_APP_RULES, "")
                    )
                        .filterNot { it.callerPackage == rawKey }
                        .toMutableList()
                    existing.add(0, AppRule(rawKey, selectedAction, targetBrowser))
                    ConfigStore.putString(
                        this,
                        PrefsKeys.KEY_APP_RULES,
                        RuleCodec.encodeAppRules(existing)
                    )
                    refreshAppRulesSection()
                }
            }
            .show()
    }

    private fun saveBooleanPref(key: String, value: Boolean) {
        ConfigStore.putBoolean(this, key, value)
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
            val heightPx = resources.displayMetrics.density.toInt().coerceAtLeast(1)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                heightPx
            )
            setBackgroundColor(getColor(R.color.divider))
        }
    }

    private fun createSectionHeader(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 12f
            setTextColor(getColor(R.color.text_secondary))
            val padV = (6 * resources.displayMetrics.density).toInt()
            setPadding(0, padV, 0, padV / 2)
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
