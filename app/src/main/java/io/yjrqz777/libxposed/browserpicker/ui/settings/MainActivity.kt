package io.yjrqz777.libxposed.browserpicker.ui.settings

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import io.github.libxposed.service.XposedService
import io.yjrqz777.libxposed.browserpicker.App
import io.yjrqz777.libxposed.browserpicker.R
import io.yjrqz777.libxposed.browserpicker.data.PrefsKeys
import io.yjrqz777.libxposed.browserpicker.databinding.ActivityMainBinding

@SuppressLint("SetTextI18n")
class MainActivity : Activity(), App.ServiceStateListener {

    private var xposedService: XposedService? = null
    private lateinit var binding: ActivityMainBinding
    private var updatingSwitch = false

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

        binding.statusTitle.text = getString(R.string.status_loading)
        binding.switchModuleEnabled.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitch) return@setOnCheckedChangeListener
            App.getConfigPreferences(this)
                .edit()
                .putBoolean(PrefsKeys.KEY_MODULE_ENABLED, isChecked)
                .apply()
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
        loadPrefsIntoUi()
    }

    override fun onStart() {
        super.onStart()
        App.addServiceStateListener(this, true)
    }

    override fun onStop() {
        App.removeServiceStateListener(this)
        super.onStop()
    }

    override fun onServiceStateChanged(service: XposedService?) {
        xposedService = service
        runOnUiThread {
            refreshServiceStatus(service)
            loadPrefsIntoUi()
        }
    }

    private fun refreshServiceStatus(service: XposedService?) {
        if (service == null) {
            binding.statusTitle.text = getString(R.string.status_inactive)
            binding.statusDetail.text = "RemotePreferences 未连接，当前修改仅保存在本地配置"
            binding.btnHotReload.isEnabled = false
            return
        }
        val scopeList = service.scope
        val hasSystemScope = scopeList.contains("system") || scopeList.contains("android")
        binding.statusTitle.text = getString(R.string.status_active)
        val targetsText = if (service.apiVersion >= 102) {
            service.runningTargets.joinToString(", ") { it.processName }.ifEmpty { "无" }
        } else {
            "API < 102"
        }
        binding.statusDetail.text = buildString {
            appendLine("框架: ${service.frameworkName} ${service.frameworkVersion} (API ${service.apiVersion})")
            appendLine("作用域: ${scopeList.ifEmpty { listOf("未勾选") }.joinToString(", ")}")
            appendLine("系统框架状态: ${if (hasSystemScope) "已覆盖 system" else "缺少 system 作用域"}")
            append("目标进程: $targetsText")
        }
        binding.btnHotReload.isEnabled = service.apiVersion >= 102
    }

    private fun loadPrefsIntoUi() {
        val prefs = App.getConfigPreferences(this)
        updatingSwitch = true
        binding.switchModuleEnabled.isChecked = prefs.getBoolean(
            PrefsKeys.KEY_MODULE_ENABLED,
            PrefsKeys.DEFAULT_MODULE_ENABLED
        )
        updatingSwitch = false
    }
}
