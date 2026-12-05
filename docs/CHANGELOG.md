# 变更记录（CHANGELOG）

本文档按照 `docs/PLAN.md` 的分阶段实施路线图，记录 BrowserPicker 项目的全部代码与配置变更。

---

## 阶段 1：工程整理与配置通道搭建

### 变更内容
- **包名与工程标识统一**
  - `settings.gradle.kts`：项目名称修改为 `BrowserPicker`。
  - `app/build.gradle.kts`：`namespace` 与 `applicationId` 统一调整为 `io.yjrqz777.libxposed.browserpicker`，版本号设为 `1.0.0`，补充 `testImplementation(libs.junit)` 用于后续纯逻辑单元测试。
  - `gradle/libs.versions.toml`：新增 JUnit 4.13.2 依赖声明。
- **LSPosed 模块元数据调整**
  - `app/src/main/resources/META-INF/xposed/java_init.list`：入口类指向 `io.yjrqz777.libxposed.browserpicker.xposed.BrowserPickerModule`。
  - `app/src/main/resources/META-INF/xposed/scope.list`：作用域由 `com.android.settings` 改为 `system`（系统框架）。
- **清单与基础资源完善**
  - `app/src/main/AndroidManifest.xml`：补充 `<queries>` 以支持 Android 11 至 17 查询全部 `http`/`https` 浏览器；声明 `ui.settings.MainActivity` 与透明弹窗 `ui.picker.PickerActivity`。
  - 新增 `strings.xml`、`styles.xml`（含 `values-v29/styles.xml` 夜间主题适配）以及轻量原生卡片/底部弹窗 XML Drawable。
- **清理旧模板源码**
  - 删除 `io.github.libxposed.example` 目录下的 `App.kt`、`MainActivity.kt`、`ModuleMain.java`、`ModuleMainKt.kt`。
- **配置通道与数据模型搭建**
  - 新增 `App.kt`、`data/PrefsKeys.kt`、`data/BrowserInfo.kt`、`data/RuleModels.kt`（规则模型、纯 Kotlin 编解码与追踪参数清理工具）、`xposed/HookConfigCache.kt`（`system_server` 内存配置缓存与实时监听）、基础版 `xposed/BrowserPickerModule.kt` 与 `ui/settings/MainActivity.kt`。

---

## 阶段 2：`PickerActivity` 透明底部弹窗与浏览器扫描

### 变更内容
- **浏览器扫描器（`data/BrowserScanner.kt`）**
  - 通过 `PackageManager.MATCH_ALL` 扫描支持 `http`/`https` 的 `ACTION_VIEW` + `CATEGORY_BROWSABLE` 浏览器组件，兼容 Android 13 及以上 `ResolveInfoFlags`。
  - 自动过滤模块自身与系统解析器（如 `ResolverActivity`），支持自定义排序、隐藏过滤及向 `RemotePreferences` 同步已安装浏览器列表（`known_browsers`）。
- **本地拦截日志存储（`data/InterceptLogStore.kt`）**
  - 新增环形日志缓冲区，保存最近 20 条经 `PickerActivity` 处理或取消的链接记录（含来源 App、原目标浏览器、选中浏览器、URL、是否 Custom Tab、来源 `userId`）。
- **透明底部选择弹窗（`ui/picker/PickerActivity.kt`、`activity_picker.xml`、`item_browser.xml`）**
  - 使用原生轻量 View 实现透明蒙层底部弹窗，确保毫秒级冷启动，点击外部或返回按钮即可取消。
  - 支持展示来源 App、原目标浏览器、Custom Tab 及双开用户（`User 999` 等）标签。
  - 提供一键复制链接、一键清理常见追踪参数、手动编辑链接与勾选「记住此域名」快捷保存域名直达规则。
  - 支持直接通过 `adb shell am start -n io.yjrqz777.libxposed.browserpicker/.ui.picker.PickerActivity -a android.intent.action.VIEW -d "https://example.com"` 独立拉起联调。
