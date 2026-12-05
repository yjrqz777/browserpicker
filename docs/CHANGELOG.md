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
