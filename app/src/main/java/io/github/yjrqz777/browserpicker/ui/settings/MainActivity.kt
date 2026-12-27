package io.github.yjrqz777.browserpicker.ui.settings

import android.animation.ValueAnimator
import android.annotation.SuppressLint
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
import android.view.animation.DecelerateInterpolator
import android.widget.ArrayAdapter
import android.widget.LinearLayout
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
import io.github.yjrqz777.browserpicker.databinding.DialogConfirmBinding
import io.github.yjrqz777.browserpicker.databinding.DialogRuleEditBinding
import io.github.yjrqz777.browserpicker.databinding.ItemLogBinding
import io.github.yjrqz777.browserpicker.databinding.ItemManageBrowserBinding
import io.github.yjrqz777.browserpicker.databinding.ItemPortalBrowserBinding
import io.github.yjrqz777.browserpicker.databinding.ItemRuleBinding
import io.github.yjrqz777.browserpicker.databinding.PageAboutBinding
import io.github.yjrqz777.browserpicker.databinding.PageLogsBinding
import io.github.yjrqz777.browserpicker.databinding.PagePortalBinding
import io.github.yjrqz777.browserpicker.ui.AppDialog
import io.github.yjrqz777.browserpicker.ui.ThemeMode
import io.github.yjrqz777.browserpicker.ui.ThemedActivity
import io.github.yjrqz777.browserpicker.ui.picker.PickerActivity
import java.text.SimpleDateFormat
import java.util.concurrent.Future
import java.util.Date
import java.util.Locale

@SuppressLint("SetTextI18n")
class MainActivity : ThemedActivity(), App.ServiceStateListener {

    private enum class Tab { HOME, PORTAL, LOGS }

    companion object {
        const val PROJECT_URL = "https://github.com/yjrqz777/browserpicker"
        const val LICENSE_URL = "https://www.apache.org/licenses/LICENSE-2.0"
        const val AUTHOR_NAME = "YJRQZ777"
    }

    private var xposedService: XposedService? = null
    private lateinit var binding: ActivityMainBinding
    private var scanTask: Future<*>? = null
    private var browsersLoaded = false
    private var showHidden = false
    private var returningFromPreview = false
    private val about by lazy {
        val page = PageAboutBinding.inflate(layoutInflater, binding.pageContainer, true)
        page.rowProjectUrl.setOnClickListener { openExternalUrl(PROJECT_URL) }
        page.rowProjectUrl.setOnLongClickListener {
            copyToClipboard(PROJECT_URL, "项目地址已复制")
            true
        }
        page.rowLicense.setOnClickListener { openExternalUrl(LICENSE_URL) }
        page.rowLicense.setOnLongClickListener {
            copyToClipboard(LICENSE_URL, "开源协议链接已复制")
            true
        }
        page
    }
    private val portal by lazy {
        val page = PagePortalBinding.inflate(layoutInflater, binding.pageContainer, true)
        page.portalModeAskRow.setOnClickListener {
            ConfigStore.putString(this, PrefsKeys.KEY_PORTAL_BROWSER, PrefsKeys.PORTAL_ACTION_ASK)
            refreshPortalPage()
        }
        page.portalModeBypassRow.setOnClickListener {
            ConfigStore.putString(this, PrefsKeys.KEY_PORTAL_BROWSER, PrefsKeys.PORTAL_ACTION_BYPASS)
            refreshPortalPage()
        }
        page
    }
    private val history by lazy {
        val page = PageLogsBinding.inflate(layoutInflater, binding.pageContainer, true)
        page.btnRefreshLogs.setOnClickListener { refreshLogsSection() }
        page.btnClearLogs.setOnClickListener {
            confirmRemoval("清空所有拦截记录？", R.string.btn_clear) {
                InterceptLogStore.clear(this)
                refreshLogsSection()
            }
        }
        page
    }

    private var updatingSwitches = false
    private var scannedBrowsers: List<BrowserInfo> = emptyList()
    private var currentTab = Tab.HOME
    private var showingAbout = false
    private var visiblePage: View? = null
    private var pendingThemeTransition: ThemeTransition? = null

    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())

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
        bindThemeButton()
        bindListeners()
        showHidden = savedInstanceState?.getBoolean("showHidden") == true
        val savedTab = savedInstanceState?.getString("tab")
        currentTab = Tab.entries.firstOrNull { it.name == savedTab } ?: Tab.HOME
        selectTab(currentTab, refresh = false)
        if (savedInstanceState?.getBoolean("about") == true) showAboutPage()
        (lastNonConfigurationInstance as? ThemeTransition)?.play(this, binding.btnTheme)
    }

    override fun onRetainNonConfigurationInstance(): Any? = pendingThemeTransition

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("showHidden", showHidden)
        outState.putString("tab", currentTab.name)
        outState.putBoolean("about", showingAbout)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        App.addServiceStateListener(this, true)
        scanBrowsers()
    }

    override fun onResume() {
        super.onResume()
        // 透明选择窗覆盖主页时不会触发 onStop/onStart。
        if (returningFromPreview) {
            returningFromPreview = false
            refreshDomainRulesSection()
        }
    }

    override fun onStop() {
        returningFromPreview = false
        App.removeServiceStateListener(this)
        super.onStop()
    }

    override fun onDestroy() {
        scanTask?.cancel(false)
        super.onDestroy()
    }

    override fun onServiceStateChanged(service: XposedService?) {
        runOnUiThread {
            if (isDestroyed || isFinishing) return@runOnUiThread
            xposedService = service
            refreshServiceStatus(service)
            loadSwitchesIntoUi()
            if (browsersLoaded && service != null) BrowserScanner.syncKnownBrowsers(this, scannedBrowsers)
            if (!showingAbout) refreshCurrentPage()
        }
    }

    private fun scanBrowsers(manual: Boolean = false) {
        if (scanTask != null) return
        binding.btnRescanBrowsers.isEnabled = false
        binding.browserCountBadge.setText(R.string.scanning)
        scanTask = BrowserScanner.scanAsync(this, visibleOnly = false) { browsers ->
            if (isFinishing || isDestroyed) return@scanAsync
            scanTask = null
            scannedBrowsers = browsers
            browsersLoaded = true
            BrowserScanner.syncKnownBrowsers(this, browsers)
            binding.btnRescanBrowsers.isEnabled = true
            if (!showingAbout && currentTab != Tab.LOGS) refreshCurrentPage()
            if (manual) Toast.makeText(this, "浏览器列表已刷新", Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("DEPRECATION")
    private fun setupWindowInsets() {
        if (Build.VERSION.SDK_INT < 29 && resources.getBoolean(R.bool.light_bars)) {
            window.decorView.systemUiVisibility = window.decorView.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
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
            binding.pageContainer.setPadding(leftInset, 0, rightInset, 0)
            binding.bottomNav.setPaddingRelative(leftInset, 0, rightInset, bottomInset)
            insets
        }
        binding.rootContainer.requestApplyInsets()
    }

    private fun bindThemeButton() {
        val (icon, label) = when (themeMode) {
            ThemeMode.SYSTEM -> R.drawable.ic_theme_system to R.string.theme_system
            ThemeMode.LIGHT -> R.drawable.ic_theme_light to R.string.theme_light
            ThemeMode.DARK -> R.drawable.ic_theme_dark to R.string.theme_dark
        }
        binding.btnTheme.apply {
            setImageResource(icon)
            contentDescription = getString(R.string.theme_button_description, getString(label))
            tooltipText = contentDescription
            setOnClickListener {
                pendingThemeTransition = ThemeTransition.capture(binding.root)
                changeTheme(themeMode.next())
            }
        }
    }

    private fun bindListeners() {
        binding.navHome.setOnClickListener { selectTab(Tab.HOME) }
        binding.navPortal.setOnClickListener { selectTab(Tab.PORTAL) }
        binding.navLogs.setOnClickListener { selectTab(Tab.LOGS) }

        binding.btnAbout.setOnClickListener {
            if (showingAbout) closeAboutPage() else showAboutPage()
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
            returningFromPreview = true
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
            updateMasterSwitchHint()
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

        binding.btnRescanBrowsers.setOnClickListener { scanBrowsers(manual = true) }
        binding.btnAddAppRule.setOnClickListener { showAddRuleDialog(isDomain = false) }
        binding.btnAddDomainRule.setOnClickListener { showAddRuleDialog(isDomain = true) }
    }

    private fun confirmRemoval(title: String, action: Int, remove: () -> Unit) {
        val dialogBinding = DialogConfirmBinding.inflate(layoutInflater)
        dialogBinding.confirmTitle.text = title
        dialogBinding.btnDialogConfirm.setText(action)
        val dialog = AppDialog.show(this, dialogBinding.root)
        dialogBinding.btnDialogCancel.setOnClickListener { dialog.dismiss() }
        dialogBinding.btnDialogConfirm.setOnClickListener {
            dialog.dismiss()
            remove()
        }
    }

    private fun showPage(page: View, direction: Int) {
        val previous = visiblePage
        if (page === previous) return
        visiblePage = page
        val container = binding.pageContainer
        val animate = previous != null && container.isLaidOut && ValueAnimator.areAnimatorsEnabled()
        // 连续切换时立即收起更早的页面，不让旧动画隐藏刚刚返回的页面。
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            child.animate().cancel()
            child.animate().startDelay = 0L
            if (animate && child === previous) continue
            child.visibility = if (child === page) View.VISIBLE else View.GONE
            child.alpha = 1f
            child.translationX = 0f
        }
        if (!animate) return

        val sign = if (container.layoutDirection == View.LAYOUT_DIRECTION_RTL) -direction else direction
        val offset = sign * 20f * resources.displayMetrics.density
        page.bringToFront()
        val easing = DecelerateInterpolator()
        previous?.let { outgoing ->
            outgoing.animate().alpha(0f).translationX(-offset / 2f).setDuration(100L)
                .setInterpolator(easing)
                .withEndAction { outgoing.visibility = View.GONE }.start()
        }
        page.alpha = 0f
        page.translationX = offset
        page.animate().alpha(1f).translationX(0f).setDuration(180L)
            .setStartDelay(40L).setInterpolator(easing).start()
    }

    private fun selectTab(tab: Tab, refresh: Boolean = true) {
        val direction = if (showingAbout || tab.ordinal < currentTab.ordinal) -1 else 1
        currentTab = tab
        unregisterAboutBack?.invoke()
        unregisterAboutBack = null
        showingAbout = false
        binding.btnAbout.setText(R.string.btn_about)
        showPage(when (tab) {
            Tab.HOME -> binding.pageHomeScroll
            Tab.PORTAL -> portal.root
            Tab.LOGS -> history.root
        }, direction)

        binding.navHome.isSelected = tab == Tab.HOME
        binding.navPortal.isSelected = tab == Tab.PORTAL
        binding.navLogs.isSelected = tab == Tab.LOGS

        binding.topTitle.setText(when (tab) {
            Tab.HOME -> R.string.app_name
            Tab.PORTAL -> R.string.portal_title
            Tab.LOGS -> R.string.logs_title
        })
        if (refresh) refreshCurrentPage()
    }

    private fun refreshCurrentPage() {
        when (currentTab) {
            Tab.HOME -> {
                if (browsersLoaded) refreshBrowsersSection()
                refreshAppRulesSection()
                refreshDomainRulesSection()
            }
            Tab.PORTAL -> refreshPortalPage()
            Tab.LOGS -> refreshLogsSection()
        }
    }

    // ---------------- 关于页面 ----------------

    private var unregisterAboutBack: (() -> Unit)? = null

    // Android 13+ uses the callback registered only while About is visible.
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Used on Android 12 and below")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (showingAbout) closeAboutPage() else super.onBackPressed()
    }

    private fun showAboutPage() {
        showingAbout = true
        if (Build.VERSION.SDK_INT >= 33) {
            val aboutBackCallback = android.window.OnBackInvokedCallback { closeAboutPage() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, aboutBackCallback
            )
            unregisterAboutBack = { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(aboutBackCallback) }
        }
        showPage(about.root, direction = 1)
        binding.btnAbout.setText(R.string.btn_back)
        binding.topTitle.setText(R.string.about_subtitle)
        renderAboutInfo()
    }

    private fun closeAboutPage() = selectTab(currentTab)

    private fun renderAboutInfo() {
        about.aboutVersion.text = getString(R.string.about_version_format, currentVersionName())
        about.aboutAuthor.text = getString(R.string.about_author_format, AUTHOR_NAME)
        about.aboutProjectUrl.text = PROJECT_URL
        about.aboutLicense.setText(R.string.about_license_name)
    }

    @Suppress("DEPRECATION")
    private fun currentVersionName(): String {
        return runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().orEmpty().ifEmpty { "1.2.0" }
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

    private fun refreshServiceStatus(service: XposedService?) {
        val scope = service?.scope.orEmpty()
        val authorized = "system" in scope || "android" in scope
        val targets = if (service != null && service.apiVersion >= 102) service.runningTargets else emptyList()
        binding.btnRequestScope.visibility = if (service != null && !authorized) View.VISIBLE else View.GONE
        binding.btnHotReload.visibility = if (authorized && targets.isNotEmpty()) View.VISIBLE else View.GONE

        binding.statusBadge.setBackgroundResource(
            if (authorized) R.drawable.bg_badge_active else R.drawable.bg_badge_inactive
        )
        binding.statusBadge.setTextColor(
            getColor(if (authorized) R.color.status_active_accent else R.color.status_inactive_accent)
        )
        if (service == null) {
            if (packageName != PrefsKeys.MODULE_PACKAGE) {
                binding.statusTitle.text = "界面预览"
                binding.statusBadge.text = "独立配置"
                binding.statusDetail.text = "可以在这里测试浏览器排序和链接处理。设置只在预览版中生效。"
                return
            }
            binding.statusTitle.setText(R.string.status_inactive)
            binding.statusBadge.text = "未连接"
            binding.statusDetail.text = "在 LSPosed 中启用模块并勾选「系统框架」，然后重启设备。当前设置仅保存在本机。"
            return
        }
        binding.statusTitle.text = if (authorized) getString(R.string.status_active) else "待授权"
        binding.statusBadge.text = if (authorized) "已授权" else "未授权"
        binding.statusDetail.text = buildString {
            append("${service.frameworkName} ${service.frameworkVersion} · API ${service.apiVersion}")
            append("\n作用域：${scope.joinToString().ifBlank { "未勾选系统框架" }}")
            if (service.apiVersion >= 102) {
                append("\n目标进程：${targets.joinToString { it.processName }.ifEmpty { "无" }}")
            }
        }
    }

    private fun updateMasterSwitchHint() {
        binding.moduleEnabledHint.setText(when {
            packageName == PrefsKeys.MODULE_PACKAGE && ConfigStore.isPending(this, PrefsKeys.KEY_MODULE_ENABLED) ->
                R.string.intercept_pending
            binding.switchModuleEnabled.isChecked -> R.string.intercept_enabled
            else -> R.string.intercept_disabled
        })
    }

    private fun loadSwitchesIntoUi() {
        updatingSwitches = true
        binding.switchModuleEnabled.isChecked = ConfigStore.getBoolean(
            this,
            PrefsKeys.KEY_MODULE_ENABLED,
            PrefsKeys.DEFAULT_MODULE_ENABLED
        )
        updateMasterSwitchHint()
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

    private fun hiddenPackages(): Set<String> {
        val selection = BrowserScanner.selection(this)
        return scannedBrowsers.filterNot { selection.isVisible(it.packageName, it.recognized) }
            .mapTo(mutableSetOf()) { it.packageName }
    }

    private fun directTargets(): List<BrowserInfo> {
        val selection = BrowserScanner.selection(this)
        return scannedBrowsers.filter { selection.isBrowser(it.packageName, it.recognized) }
    }

    private fun refreshBrowsersSection() {
        val hidden = hiddenPackages()
        val order = RuleCodec.decodeOrder(ConfigStore.getString(this, PrefsKeys.KEY_BROWSER_ORDER, ""))
        val grouped = BrowserScanner.sortWithHiddenGrouping(scannedBrowsers, hidden, order)
        val (enabled, disabled) = grouped.partition { it.packageName !in hidden }
        binding.browserCountBadge.text = "选择窗显示 ${enabled.size} 个"
        val container = binding.browserManageContainer
        container.removeAllViews()
        if (scannedBrowsers.isEmpty()) {
            container.addView(createEmptyHint("未找到能打开网页的应用"))
            return
        }
        if (enabled.isEmpty()) container.addView(createEmptyHint("请从下方列表中开启要显示的应用"))
        fun addRows(group: List<BrowserInfo>, visible: Boolean) {
            group.forEachIndexed { index, browser ->
                if (index > 0) container.addView(createDivider())
                container.addView(createBrowserRow(browser, index, group.size, visible))
            }
        }
        addRows(enabled, true)
        if (disabled.isNotEmpty()) {
            val toggle = layoutInflater.inflate(R.layout.item_hidden_toggle, container, false) as TextView
            toggle.text = if (showHidden) "收起已隐藏的应用" else "查看已隐藏的应用（${disabled.size}）"
            toggle.setCompoundDrawablesRelativeWithIntrinsicBounds(
                0, 0, if (showHidden) R.drawable.ic_up else R.drawable.ic_down, 0
            )
            toggle.setOnClickListener {
                showHidden = !showHidden
                refreshBrowsersSection()
            }
            container.addView(toggle)
            if (showHidden) addRows(disabled, false)
        }
    }

    private fun createBrowserRow(
        browser: BrowserInfo,
        position: Int,
        groupSize: Int,
        orderable: Boolean
    ): View {
        val item = ItemManageBrowserBinding.inflate(layoutInflater, binding.browserManageContainer, false)
        item.btnMoveUp.contentDescription = getString(R.string.move_up, browser.label)
        item.btnMoveDown.contentDescription = getString(R.string.move_down, browser.label)
        item.switchVisible.contentDescription = getString(R.string.show_browser, browser.label)
        if (!orderable || groupSize == 1) {
            item.btnMoveUp.visibility = View.GONE
            item.btnMoveDown.visibility = View.GONE
        }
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
        }

        item.switchVisible.isSaveEnabled = false
        item.switchVisible.isChecked = orderable
        item.switchVisible.setOnCheckedChangeListener { _, isVisible ->
            onBrowserVisibilityChanged(browser, isVisible)
        }
        return item.root
    }

    private fun onBrowserVisibilityChanged(browser: BrowserInfo, visible: Boolean) {
        val previous = BrowserScanner.selection(this)
        val updated = previous.withVisibility(browser.packageName, browser.recognized, visible)
        if (previous.hidden != updated.hidden) {
            ConfigStore.putStringSet(this, PrefsKeys.KEY_HIDDEN_BROWSERS, updated.hidden)
        }
        if (previous.extras != updated.extras) {
            ConfigStore.putStringSet(this, PrefsKeys.KEY_EXTRA_BROWSERS, updated.extras)
            BrowserScanner.syncKnownBrowsers(this, scannedBrowsers)
        }
        if (visible) {
            val base = buildOrderBase()
            val promoted = BrowserOrdering.promoteToEnabledGroupEnd(
                packageNames = base,
                targetPackage = browser.packageName,
                hidden = hiddenPackages()
            )
            ConfigStore.putString(this, PrefsKeys.KEY_BROWSER_ORDER, RuleCodec.encodeOrder(promoted))
        }
        refreshBrowsersSection()
    }

    private fun moveEnabledBrowser(fromIndex: Int, toIndex: Int) {
        val hidden = hiddenPackages()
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
                confirmRemoval("删除规则「${item.ruleTitle.text}」？", R.string.delete) {
                    val updated = rules.filterNot { it.callerPackage == rule.callerPackage }
                    ConfigStore.putString(this, PrefsKeys.KEY_APP_RULES, RuleCodec.encodeAppRules(updated))
                    refreshAppRulesSection()
                }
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
                confirmRemoval("删除规则「${item.ruleTitle.text}」？", R.string.delete) {
                    val updated = rules.filterNot { it.pattern.equals(rule.pattern, ignoreCase = true) }
                    ConfigStore.putString(this, PrefsKeys.KEY_DOMAIN_RULES, RuleCodec.encodeDomainRules(updated))
                    refreshDomainRulesSection()
                }
            }
            binding.domainRulesContainer.addView(item.root)
        }
    }

    // ---------------- 传送门页面 ----------------

    private fun refreshPortalPage() {
        val current = ConfigStore.getString(this, PrefsKeys.KEY_PORTAL_BROWSER, PrefsKeys.PORTAL_ACTION_ASK)
        val askSelected = current.isBlank()
        val bypassSelected = current == PrefsKeys.PORTAL_ACTION_BYPASS

        portal.portalModeAskMark.isChecked = askSelected
        portal.portalModeAskRow.isSelected = askSelected
        portal.portalModeBypassMark.isChecked = bypassSelected
        portal.portalModeBypassRow.isSelected = bypassSelected

        val browserLabel = scannedBrowsers.firstOrNull { it.packageName == current }?.label
        when {
            askSelected -> {
                portal.portalSummaryTitle.text = "每次询问"
                portal.portalSummaryDetail.text =
                    "从传送门打开链接时，显示浏览器选择窗。"
            }
            bypassSelected -> {
                portal.portalSummaryTitle.text = "跟随系统"
                portal.portalSummaryDetail.text =
                    "由系统决定如何打开传送门链接。"
            }
            else -> {
                portal.portalSummaryTitle.text = "直达 ${browserLabel ?: current}"
                portal.portalSummaryDetail.text =
                    "传送门链接将直接在此浏览器中打开。"
            }
        }

        portal.portalPackagesDetail.text = PrefsKeys.PORTAL_PACKAGES
            .sorted()
            .joinToString("\n")

        val hidden = hiddenPackages()
        val order = RuleCodec.decodeOrder(ConfigStore.getString(this, PrefsKeys.KEY_BROWSER_ORDER, ""))
        val grouped = BrowserScanner.sortWithHiddenGrouping(directTargets(), hidden, order)

        portal.portalBrowserContainer.removeAllViews()
        if (grouped.isEmpty()) {
            val message = if (browsersLoaded) "未找到浏览器，可在主页开启其他应用" else getString(R.string.scanning)
            portal.portalBrowserContainer.addView(createEmptyHint(message))
            return
        }

        val inflater = LayoutInflater.from(this)
        grouped.forEachIndexed { index, browser ->
            if (index > 0) {
                portal.portalBrowserContainer.addView(createDivider())
            }
            val item = ItemPortalBrowserBinding.inflate(inflater, portal.portalBrowserContainer, false)
            item.portalBrowserLabel.text = browser.label
            item.portalBrowserPkg.text = browser.packageName
            if (browser.icon != null) {
                item.portalBrowserIcon.setImageDrawable(browser.icon)
            } else {
                item.portalBrowserIcon.setImageResource(android.R.drawable.sym_def_app_icon)
            }

            val selected = current == browser.packageName
            item.portalBrowserMark.isChecked = selected
            item.root.isSelected = selected
            item.portalBrowserLabel.setTextColor(
                getColor(if (selected) R.color.accent_primary else R.color.text_primary)
            )
            item.root.setOnClickListener {
                ConfigStore.putString(this, PrefsKeys.KEY_PORTAL_BROWSER, browser.packageName)
                refreshPortalPage()
            }
            portal.portalBrowserContainer.addView(item.root)
        }
    }

    // ---------------- 日志页面 ----------------

    private fun refreshLogsSection() {
        val logs = InterceptLogStore.list(this)
        history.btnClearLogs.isEnabled = logs.isNotEmpty()
        history.btnClearLogs.alpha = if (logs.isEmpty()) 0.45f else 1f
        history.logCountBadge.text = "${logs.size} / 50 条"
        history.logsContainer.removeAllViews()
        if (logs.isEmpty()) {
            history.logsContainer.addView(createEmptyHint("还没有记录。在选择窗中打开或取消链接后，可在这里查看记录并点按复制链接。"))
            return
        }
        val inflater = LayoutInflater.from(this)
        logs.forEachIndexed { index, entry ->
            if (index > 0) {
                history.logsContainer.addView(createDivider())
            }
            val item = ItemLogBinding.inflate(inflater, history.logsContainer, false)
            val timeStr = timeFormat.format(Date(entry.timestampMs))
            val target = when {
                entry.selectedBrowser == "cancelled" -> "已取消"
                entry.selectedBrowser.startsWith("bypass:") -> "按原方式打开"
                else -> entry.selectedBrowser
            }
            val source = if (entry.callingPackage == packageName) "预览" else entry.callingPackage
            item.logHeader.text = "$source → $target"
            item.logUrl.text = entry.url
            val extraTags = buildList {
                add(timeStr)
                add("原目标: ${entry.originalTargetPackage}")
                if (entry.isCustomTab) add("Custom Tab")
                if (entry.sourceUserId != 0) add("User ${entry.sourceUserId}")
                if (entry.note.isNotEmpty() && entry.note != "user_cancelled") add(entry.note)
            }
            item.logMeta.text = extraTags.joinToString(" · ")
            item.root.setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("url", entry.url))
                Toast.makeText(this, "已复制该条日志链接", Toast.LENGTH_SHORT).show()
            }
            history.logsContainer.addView(item.root)
        }
    }

    // ---------------- 规则弹窗与工具方法 ----------------

    private fun showAddRuleDialog(isDomain: Boolean) {
        val dialogBinding = DialogRuleEditBinding.inflate(layoutInflater)
        dialogBinding.dialogTitle.setText(if (isDomain) "添加域名规则" else "添加来源 App 规则")
        dialogBinding.dialogSubtitle.text = if (isDomain) {
            "命中该域名的网页链接将按所选方式处理"
        } else {
            "由该应用发起的网页跳转将按所选方式处理"
        }
        dialogBinding.ruleInput.hint = if (isDomain) "例如 *.github.com" else "例如 com.tencent.mm"

        val targets = directTargets()
        val labelCounts = targets.groupingBy { it.label }.eachCount()
        val browserLabels = targets.map { browser ->
            if (labelCounts.getValue(browser.label) > 1) {
                "${browser.label} (${browser.packageName})"
            } else browser.label
        }
        val browserAdapter = ArrayAdapter(
            this,
            R.layout.item_spinner,
            browserLabels.ifEmpty { listOf("无可用浏览器") }
        ).apply { setDropDownViewResource(R.layout.item_spinner_dropdown) }
        dialogBinding.browserSpinner.adapter = browserAdapter

        val updateBrowserSection = {
            dialogBinding.browserSection.visibility =
                if (dialogBinding.actionGroup.checkedRadioButtonId == R.id.action_direct_mark) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
        }
        dialogBinding.actionDirectRow.setOnClickListener {
            dialogBinding.actionGroup.check(R.id.action_direct_mark)
        }
        dialogBinding.actionAskRow.setOnClickListener {
            dialogBinding.actionGroup.check(R.id.action_ask_mark)
        }
        dialogBinding.actionBypassRow.setOnClickListener {
            dialogBinding.actionGroup.check(R.id.action_bypass_mark)
        }
        dialogBinding.actionGroup.setOnCheckedChangeListener { _, _ -> updateBrowserSection() }
        dialogBinding.actionGroup.check(R.id.action_direct_mark)

        val dialog = AppDialog.show(this, dialogBinding.root)
        dialogBinding.btnDialogCancel.setOnClickListener { dialog.dismiss() }
        dialogBinding.btnDialogConfirm.setOnClickListener {
            val rawKey = dialogBinding.ruleInput.text?.toString()?.trim().orEmpty()
            if (rawKey.isEmpty()) {
                dialogBinding.ruleInput.error = "请输入规则匹配内容"
                return@setOnClickListener
            }
            if (isDomain && !DomainRule.isValidPattern(rawKey)) {
                dialogBinding.ruleInput.error = "请输入例如 *.github.com"
                return@setOnClickListener
            }
            if (!isDomain && !rawKey.matches(Regex("[a-zA-Z][a-zA-Z0-9_]*(?:[.][a-zA-Z][a-zA-Z0-9_]*)*"))) {
                dialogBinding.ruleInput.error = "请输入有效的应用包名"
                return@setOnClickListener
            }
            val selectedAction = when (dialogBinding.actionGroup.checkedRadioButtonId) {
                R.id.action_ask_mark -> RuleAction.ASK
                R.id.action_bypass_mark -> RuleAction.BYPASS
                else -> RuleAction.DIRECT
            }
            val targetBrowser = if (selectedAction == RuleAction.DIRECT) {
                targets.getOrNull(dialogBinding.browserSpinner.selectedItemPosition)?.packageName
            } else {
                null
            }
            if (selectedAction == RuleAction.DIRECT && targetBrowser.isNullOrEmpty()) {
                Toast.makeText(this, "未找到可选浏览器", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (isDomain) {
                val normalized = DomainRule.normalizeDomainPattern(rawKey)
                ConfigStore.saveDomainRule(this, DomainRule(normalized, selectedAction, targetBrowser))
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
            dialog.dismiss()
        }
    }

    private fun saveBooleanPref(key: String, value: Boolean) {
        ConfigStore.putBoolean(this, key, value)
    }

    private fun formatRuleAction(action: RuleAction, targetBrowser: String?): String {
        return when (action) {
            RuleAction.ASK -> "动作: 始终询问"
            RuleAction.BYPASS -> "动作: 直接放行（不拦截）"
            RuleAction.OPEN_APP -> "动作: 用应用打开（${targetBrowser.orEmpty()}）"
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
