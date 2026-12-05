# BrowserPicker LSPosed 模块开发计划

> 目标设备：小米 15（HyperOS 4）  
> 目标工程：`io.yjrqz777.libxposed.browserpicker`（基于 `libxposed` 现代 API 模板）

---

## 1. 需求背景与目标

在手机安装多个浏览器（如 Chrome、Edge、Firefox、Via、小米浏览器等）的场景下，Android 及 HyperOS 默认会将点击的网页链接直接交由**默认浏览器**打开，且部分系统应用或第三方应用甚至会硬编码直接拉起特定浏览器或使用 Custom Tabs。

本模块旨在通过 **LSPosed（Hook `system_server`）+ 模块内置轻量选择器** 的方式，实现：
1. **全局接管网页链接跳转**：点击链接时不再直接进入默认浏览器，而是弹出可控的浏览器选择面板。
2. **高度可定制**：支持隐藏不想显示的浏览器、查看/复制链接、按来源 App 或域名配置自动规则。
3. **HyperOS 4 深度兼容**：解决小米系统自带应用绕过默认浏览器、Custom Tabs 强制指定浏览器以及应用双开等场景。

---

## 2. 真机环境实测与工程现状评估

### 2.1 小米 15 真机 ADB 实测结果（已完成）

| 检测项 | 实测结果 | 结论与影响 |
| :--- | :--- | :--- |
| 设备型号 | `24129PN74C`（`dada`，小米 15） | — |
| 系统版本 | **HyperOS 4.0**（`OS4.0.4.0.XOCCNXM`），**Android 17（API 37）** | 与工程 `compileSdk = 37` / `targetSdk = 37` 完全匹配 |
| LSPosed 版本 | `org.lsposed.manager` **v2.0.2（7668）**，`targetSdk = 37` | 原生支持现代 `libxposed` API 101/102 与热重载，无需降级至旧版 API 82 |
| 当前默认浏览器 | `android.app.role.BROWSER` -> `com.android.chrome` | `query-activities` 默认仅返回 Chrome，验证了需在选择器中按 `MATCH_ALL` 扫描 |
| 已安装浏览器 | `com.android.chrome`（Chrome）、`com.android.browser`（小米浏览器）、`mark.via`（Via）、`com.quark.browser`（夸克） | 具备典型多浏览器测试条件 |
| 多用户 / 双开 | `User 0`（机主）+ `User 999`（`XSpace` 应用双开，运行中） | 后续必须覆盖 User 999 双开应用的跨用户跳转兼容 |
| 关联模块冲突提示 | 已安装 `via.fuckcustomtab.frisk` | 本模块的 Custom Tabs 拦截功能需提供独立开关，避免与现有模块冲突 |
| `services.jar` Hook 点探查 | 已从真机 `/system/framework/services.jar`（`classes4.dex`）确认 `ActivityStartInterceptor` 未混淆且结构完整 | **无需盲猜签名**，可直接按下方 4.1 节精确签名实现 |

### 2.2 当前工程待调整项

| 检查项 | 当前状态 | 后续调整 |
| :--- | :--- | :--- |
| 构建配置 | AGP `9.2.1`，`compileSdk = 37`，`minSdk = 26`，Java 21 | 与真机 API 37 一致，后续按需添加轻量 UI 依赖 |
| Xposed API | `libxposed:api:102.0.0`、`libxposed:service:102.0.0`（`minApiVersion=101`, `targetApiVersion=102`） | 与真机 LSPosed 2.0.2 匹配 |
| 包名不一致 | `app/build.gradle.kts` 中 `namespace` 为 `io.yjrqz777.libxposed.browserpicker`，但源码包名仍为 `io.github.libxposed.example` | 统一迁移为 `io.yjrqz777.libxposed.browserpicker`，删除冗余的 `ModuleMain.java` |
| 作用域配置 | `scope.list` 当前为 `com.android.settings` | 修改为系统框架作用域（`system`） |

---

## 3. 核心架构与技术方案选型

### 3.1 方案对比

| 方案 | 原理 | 优点 | 缺点 |
| :--- | :--- | :--- | :--- |
| **方案 A：伪装默认浏览器（无 Hook）** | 将本 App 注册为普通浏览器并设为系统默认 | 无需 Root/LSPosed，最安全 | 无法拦截系统应用硬编码跳转小米浏览器；无法拦截 Custom Tabs 显式指定包名；容易被部分国产 App 绕过 |
| **方案 B：仅 Hook 强制弹出系统原生选择器** | Hook PMS 屏蔽默认浏览器，强迫弹出系统 `ResolverActivity` | 无需自绘弹窗 UI | HyperOS 原生弹窗定制性差，容易误触“设为默认”，且无法实现域名/来源 App 规则、复制链接等增强功能 |
| **方案 C（推荐）：`system_server` 拦截 + 自研 `PickerActivity`** | 在 `system_server` 启动 Activity 链路拦截跳转至浏览器的 Intent，重定向到本模块的透明选择弹窗，选中后再显式放行 | 覆盖面最全（含隐式跳转、硬编码显式跳转、Custom Tabs）；交互极快；支持规则引擎与自定义排序/隐藏 | 需要适配 HyperOS 4 的 `system_server` 方法签名，需做好异常兜底防重启 |

**最终选用：方案 C（`system_server` 拦截 + 自研 `PickerActivity`）**，同时保留可配置开关，支持随时一键关闭拦截恢复系统默认行为。

### 3.2 整体工作流

```text
[任意 App 点击链接]
        │
        ▼ startActivity(Intent)
┌──────────────────────────────────────────────────────────┐
│ system_server (LSPosed Hook: ActivityStartInterceptor)   │
│                                                          │
│ 1. 模块总开关是否开启？ ──否──▶ 原样放行                  │
│ 2. 是否为本模块二次派发 / 浏览器内部自跳？ ──是──▶ 放行    │
│ 3. Scheme 是否为 http/https？ ──否──▶ 放行                │
│ 4. 目标是否为浏览器 / Custom Tabs？ ──否──▶ 放行(保留AppLinks)│
│ 5. 命中“自动规则”(来源App/域名)？                         │
│    ├── 命中直达规则 ──▶ 直接改写目标为指定浏览器并放行      │
│    └── 未命中/需询问 ──▶ 改写 Intent 指向本模块 PickerActivity│
└──────────────────────────────────────────────────────────┘
        │
        ▼
┌──────────────────────────────────────────────────────────┐
│ BrowserPicker 模块 App (PickerActivity 透明底部弹窗)      │
│ - 展示 URL（支持复制 / 清理追踪参数）                      │
│ - 列出已安装且未隐藏的浏览器                               │
│ - 用户点击目标浏览器（可选：记住此域名/此来源App规则）      │
└──────────────────────────────────────────────────────────┘
        │
        ▼ 构造显式 Intent (target = 选中浏览器, 附带放行标记)
[目标浏览器打开网页]
```

---

## 4. HyperOS 4 关键技术细节设计

### 4.1 为什么选择 Hook `ActivityStartInterceptor`（而非 `PackageManagerService.resolveIntent`）

1. **性能与稳定性极佳**：`resolveIntent` 在系统运行期间每秒会被调用成百上千次（查询图标、检测组件、判断能力等），贸然篡改容易导致系统卡顿或破坏 `PickerActivity` 自己查询浏览器列表的能力。而 `ActivityStartInterceptor.intercept(...)` 仅在**真正启动 Activity 时**触发。
2. **天然保留 App Links**：在 `ActivityStartInterceptor.intercept` 执行时，系统已经完成了初步解析，可以直接读取 `mRInfo` / `mAInfo` 得知“系统原本打算用哪个包打开”。
   - 如果 `https://b23.tv/...` 解析为 B 站客户端，因为目标不是浏览器，模块天然放行，不破坏正常 App 跳转。
   - 如果解析结果为某个已安装的浏览器（无论是系统默认浏览器，还是小米应用显式指定的 `com.android.browser`，还是 Custom Tabs 指定的 Chrome），则精准命中拦截！
3. **统一覆盖隐式与显式跳转**：既能拦截标准隐式链接，也能拦截显式指定 `package` 为浏览器的跳转。

#### 实测锁定的 HyperOS 4（Android 17 / API 37）精确签名

已从真机 `/system/framework/services.jar`（`classes4.dex`）反编译核验：
- **目标类**：`com.android.server.wm.ActivityStartInterceptor`
- **Hook 方法**（11 参数重载，10 参数重载会转发到此方法）：
  ```text
  intercept(
      Intent, ResolveInfo, ActivityInfo, String,
      Task, TaskFragment, int, int,
      ActivityOptions, TaskDisplayArea, boolean
  ): boolean
  ```
- **已验证可用实例字段**：`mIntent`、`mRInfo`、`mAInfo`、`mCallingPackage`、`mCallingUid`、`mCallingPid`、`mRealCallingUid`、`mRealCallingPid`、`mResolvedType`、`mUserId`、`mStartFlags`、`mSupervisor`、`mService`、`mServiceContext`。
- **标准改写与重解析范式**（对照同类中 `interceptHarmfulAppIfNeeded` 的真实字节码）：
  ```text
  1. 先调用 chain.proceed()，若返回 true（已被系统应用锁/有害应用等拦截），直接返回 true 不干扰系统逻辑。
  2. 若命中本模块拦截规则：
     - mIntent = pickerIntent
     - mCallingPid = mRealCallingPid
     - mCallingUid = mRealCallingUid
     - mResolvedType = null
     - mRInfo = mSupervisor.resolveIntent(mIntent, null, pickerUserId, 0, mRealCallingUid, mRealCallingPid)
       // 签名: (Intent, String, int, int, int, int) -> ResolveInfo
     - mAInfo = mSupervisor.resolveActivity(mIntent, mRInfo, mStartFlags, null)
       // 签名: (Intent, ResolveInfo, int, ProfilerInfo) -> ActivityInfo
     - 返回 true
  ```

### 4.2 防死循环机制（关键）

必须严格防止“选择浏览器后再次被拦截”或“浏览器内部打开新页面被拦截”：
- **本模块派发放行**：在 `system_server` 中校验 `callingPackage == "io.yjrqz777.libxposed.browserpicker"`（由系统服务端校验调用者身份，不可伪造），直接放行。
- **浏览器内部自跳放行**：当 `callingPackage == targetPackage`（例如 Chrome 内部打开标签页、设置页、登录回调等）时直接放行。
- **特殊场景白名单**：如 OAuth 授权回调、系统 WebView 组件、支付跳转等可配置来源包名放行。

### 4.3 跨进程配置同步

利用 `libxposed` 原生提供的 `RemotePreferences`：
- App 端通过 `XposedService.getRemotePreferences("config")` 读写总开关、隐藏浏览器列表、Custom Tabs 策略、来源 App 规则、域名规则。
- `system_server` 端通过 `XposedModule.getRemotePreferences("config")` 读取，并注册 `OnSharedPreferenceChangeListener` 实时更新内存缓存。
- **优势**：修改配置即时生效，**无需重启手机**，且无 SELinux 文件权限问题。

### 4.4 HyperOS 4 专项适配点

- **方法签名动态探测**：HyperOS 4 可能在 `com.android.server.wm.ActivityStartInterceptor` 或 `ActivityStarter` 中增减参数，或通过 `ActivityStarterStub` / `MiuiActivityStarter` 注入小米自定义逻辑。Hook 初始化时不写死单一精确签名，而是通过反射按方法名与关键参数类型定位，并输出详细调试日志。
- **应用双开（UserId = 999）**：在拦截改写 Intent 时需正确记录并处理原 `mUserId`，避免双开微信/QQ 中点击链接启动失败或找不到主用户浏览器。
- **Custom Tabs 兼容**：检测 Intent 是否包含 `android.support.customtabs.extra.SESSION`。支持两种模式：
  - 关闭 Custom Tabs 拦截（保持原样）；
  - 开启拦截：允许弹窗选择任意浏览器打开，若目标浏览器不支持或用户选择“以普通标签页打开”，自动剥离 Custom Tabs 相关 Extras。
- **安全与防变砖设计**：
  - 所有 Hook 回调最外层强制 `try { ... } catch (t: Throwable)`，一旦发生任何异常立刻记录日志并放行原流程，绝不抛出未捕获异常导致 `system_server` 崩溃重启。
  - 若反射找不到目标类/方法，安全退出 Hook 注册并在状态页反馈给用户。

---

## 5. 功能规划（分版本演进）

### V1.0（MVP — 最小可用版本）
- [x] 模块激活状态检测与总开关。
- [x] `system_server` 拦截所有跳往浏览器的 `http`/`https` 链接。
- [x] `PickerActivity` 透明底部选择弹窗：
  - 显示当前链接（支持一键复制）。
  - 展示已安装浏览器图标与名称，点击即打开。
- [x] 浏览器可见性管理（允许在主界面勾选隐藏不想出现在弹窗中的浏览器，例如小米浏览器）。
- [x] 防死循环逻辑 + 全量异常兜底。

### V1.1（规则引擎与进阶控制）
- [x] **Custom Tabs 接管开关**：支持将应用内 Custom Tabs 转为手动选择浏览器打开。
- [x] **来源 App 规则**：针对特定来源 App 设置“始终询问 / 指定浏览器 / 直接放行（不拦截）”。
- [x] **域名规则**：针对特定域名（支持通配符如 `*.github.com`）设置默认打开的浏览器，并支持在 `PickerActivity` 中一键勾选“记住此域名”。
- [x] **浏览器排序**：自定义弹窗中浏览器的展示顺序（常用置顶）。

### V1.2（HyperOS 4 深度优化与扩展）
- [x] URL 快捷处理：弹窗内支持编辑链接、一键清理常见追踪参数（`utm_*`、`spm`、`fbclid` 等）。
- [x] 应用双开（999 用户）跨用户链接跳转兼容优化（代码已实现回退主用户解析，待真机实测验证）。
- [x] 拦截日志查看器（最近 20 条被拦截/放行的链接记录，方便排查某些 App 为何没被拦截或被误拦截）。

---

## 6. 计划代码结构

包名统一为：`io.yjrqz777.libxposed.browserpicker`

```text
app/src/main/
├── AndroidManifest.xml                  # 声明 MainActivity、PickerActivity(透明主题)、QUERY_ALL_PACKAGES/queries
├── resources/META-INF/xposed/
│   ├── module.prop                      # 模块元数据（API 版本、热重载配置）
│   ├── java_init.list                   # 指向 xposed.BrowserPickerModule
│   └── scope.list                       # 系统框架作用域（system）
└── java/io/yjrqz777/libxposed/browserpicker/
    ├── App.kt                           # Application 与 XposedService 生命周期管理
    ├── data/
    │   ├── PrefsKeys.kt                 # RemotePreferences 键名与默认值常量
    │   ├── BrowserInfo.kt               # 浏览器数据模型
    │   ├── BrowserScanner.kt            # 查询设备已安装浏览器（过滤自身）
    │   └── RuleModels.kt                # 来源 App / 域名规则序列化与匹配
    ├── xposed/
    │   ├── BrowserPickerModule.kt       # XposedModule 入口（onSystemServerStarting）
    │   ├── SystemServerHook.kt          # ActivityStartInterceptor 反射查找与 Hook 注册
    │   ├── InterceptDecision.kt         # 纯 Kotlin 拦截判定器（与 Android 解耦，便于单测）
    │   └── HookConfigCache.kt           # system_server 内存配置缓存与 RemotePreferences 监听
    └── ui/
        ├── settings/
        │   └── MainActivity.kt          # 模块主界面：状态卡片、总开关、浏览器管理、规则管理入口
        └── picker/
            └── PickerActivity.kt        # 透明底部选择弹窗：URL 展示、浏览器列表、规则勾选、派发跳转
```

---

## 7. 分阶段实施路线图

### 阶段 0：真机环境核验与 `system_server` 探针（已完成主体探查）
1. [x] 确认小米 15（HyperOS 4.0.4.0 / Android 17 API 37）与 LSPosed 2.0.2（7668）完全支持 `libxposed` API 101/102。
2. [x] 导出并分析真机 `/system/framework/services.jar`，锁定 `ActivityStartInterceptor.intercept` 与 `ActivityTaskSupervisor.resolveIntent/resolveActivity` 精确签名。
3. [ ] 首次安装新包名并勾选“系统框架”重启一次，确认 `onSystemServerStarting` 日志与 `RemotePreferences` 通道正常。

### 阶段 1：工程整理与配置通道搭建
1. 统一包名至 `io.yjrqz777.libxposed.browserpicker`，清理 Demo 遗留代码（删除 `ModuleMain.java` 等）。
2. 补齐 `AndroidManifest.xml` 中 `<queries>`（用于 Android 11+ 查询所有支持 `http`/`https` 的浏览器）。
3. 实现 `PrefsKeys`、`HookConfigCache` 与基础 `MainActivity`（显示激活状态、全局总开关、已扫描到的浏览器列表），验证 `RemotePreferences` 双向实时同步。

### 阶段 2：`PickerActivity` 实现与独立联调
1. 实现 `BrowserScanner` 扫描手机上所有浏览器，过滤自身包名。
2. 实现透明底部弹窗 `PickerActivity`（优先保证冷启动速度，轻量原生 View 或精简布局，做到点击后毫秒级弹出）。
3. 使用 `adb shell am start -n io.yjrqz777.libxposed.browserpicker/.ui.picker.PickerActivity -a android.intent.action.VIEW -d "https://example.com"` 独立测试选择跳转、复制链接与取消返回。

### 阶段 3：`system_server` 核心拦截 Hook 与实机联调
1. 编写纯逻辑 `InterceptDecision` 及对应 JUnit 单元测试（覆盖普通链接、App Links、浏览器内跳转、本模块派发、Custom Tabs、黑/白名单）。
2. 实现 `SystemServerHook`，对接 `ActivityStartInterceptor`，完成 Intent 改写与 `mRInfo`/`mAInfo` 重新解析。
3. 真机实测并排查 HyperOS 4 边界情况。

### 阶段 4：进阶功能与打磨
1. 补齐 Custom Tabs 拦截选项、来源 App 规则、域名规则与浏览器排序/隐藏。
2. 补充拦截日志记录功能，排查极端 App 场景（如小米应用双开、小米自带搜索/短信/备忘录等）。
3. 整理 Release 混淆规则（`proguard-rules.pro` 保护 Xposed 入口类不被混淆）。

---

## 8. 实机测试清单

完成核心功能后，在小米 15（HyperOS 4）上逐项验证：
- [ ] **常规三方 App**：微信 / QQ / Telegram / 酷安点击普通网页链接 -> 正常弹出选择面板并跳转至所选浏览器。
- [ ] **小米系统应用**：短信、备忘录、系统设置、桌面搜索点击链接 -> 验证能否拦截并避免被强拉小米浏览器。
- [ ] **Custom Tabs**：Twitter/X、Discord、Telegram 等使用 Custom Tabs 打开链接 -> 按设置决定是否接管。
- [ ] **App Links**：点击 B 站、淘宝、知乎等已关联 App 的链接 -> 正常直接打开对应 App，不被误拦。
- [ ] **防死循环**：在选中的浏览器内部点击新链接、打开新标签页 -> 直接正常浏览，不重复弹窗。
- [ ] **总开关与兜底**：关闭模块总开关后，点击链接立即恢复系统默认行为（无需重启）。
- [ ] **双开应用**：小米应用双开中点击链接 -> 正常弹窗并拉起目标浏览器。

---

## 9. 风险与回滚预案

1. **Hook `system_server` 导致卡开机 / 软重启**：
   - 预防：所有反射与拦截逻辑外层加 `try-catch(Throwable)`；阶段 0 先只打日志不改参数；支持总开关默认关闭或安全降级。
   - 回滚：若异常重启，可通过 LSPosed 安全模式 / Recovery 删除模块或禁用开关恢复。
2. **ProGuard 混淆导致模块无法加载**：
   - 在 `proguard-rules.pro` 中显式 `-keep` 模块入口类 `BrowserPickerModule` 及相关反射模型类。
3. **HyperOS 系统更新导致字段/方法签名变化**：
   - 使用按类型模糊匹配反射定位，匹配失败时自动降级放行并在模块主界面提示“当前系统版本暂未匹配 Hook 点”。
