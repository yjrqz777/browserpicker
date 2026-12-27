# 变更记录（CHANGELOG）

本文档按照 `docs/PLAN.md` 的分阶段实施路线图，记录 BrowserPicker 项目的全部代码与配置变更。

---

## 1.2.0（2026-12-27，versionCode 3）

### 规则增强、放行确认与二级弹窗

- **记住应用**：勾选「记住此域名」后点击应用直达，会保存独立的精确域名规则。下次重新匹配完整链接，应用不可用时回到选择窗，避免应用与浏览器循环跳转。
- **拦截总开关**：将原网页拦截开关移至主页顶部，复用原有开关值。关闭后跳过新请求的链接解析和所有拦截策略。框架未连接时保留本地修改，重连时只补交待同步项和远端缺失项。
- **双开应用放行**：由系统保留一次性原始启动请求，恢复时核对来源包、UID 和目标用户。无法保留原用户时直接放行，发送失败或超时则保留选择窗并提示。不再对外暴露选择窗组件，调试时从主页点击「预览选择窗」。
- **按原方式放行确认**：主用户回放不再把 Intent 发出当作成功。系统未接管（令牌失效、恢复失败或 Hook 不可用）时由选择窗接住并改走本地降级，只按实际结果记录日志与域名规则；超时未确认时保留选择窗并提示。
- **二级弹窗适配**：添加规则、删除/清空确认和编辑链接弹窗改为与页面一致的圆角卡片样式，统一标题、输入框、按钮和深浅色配色。添加规则弹窗将动作下拉改为带说明的单选项，浏览器下拉框及弹出列表同步适配主题；小屏或字体放大时弹窗内容可滚动，并随软键盘调整高度。
- **构建**：Release APK 按 `BrowserPicker-v<versionName>.apk` 命名，Debug 和预览包文件名不变。
- **验证**：Debug 单元测试 50 项通过，Lint 报告 0 个错误、7 条警告。本轮未连接真机，新增弹窗外观和系统拦截放行改动尚未在真机复验。

## 1.1.0（2026-12-12，versionCode 2）

### 选择窗应用直达与紧凑排列

- **应用直达**：根据当前网页链接查询已安装应用，过滤通用网页处理器和隐藏项，按包名去重。编辑或清理链接后刷新候选。点击直达只打开本次链接，不修改域名规则；启动失败时仍可选择浏览器。
- **紧凑排列**：浏览器图标从 42dp 调整至 36dp，缩小行间距。按实际宽度与系统字体大小排布，每行最多五个，较短的行居中显示。
- **回归测试**：覆盖具体域名、子域名边界、通用匹配排除及不同宽度和字号下的列数。
- **真机验证**：独立预览包通过 42 项单元测试，Lint 报告 0 个错误、7 条警告。ADB 验证普通测试网页未显示直达按钮，`b23.tv` 短链和哔哩哔哩视频链接均显示按钮；点击视频链接的直达按钮后进入应用详情页。五个浏览器在测试设备上同排显示。未验证正式模块的系统拦截。

### 浏览器识别、选择窗与主题切换

- **浏览器识别**：设置页与系统拦截逻辑共用浏览器类别和默认处理器检测，避免把所有能打开网页的应用都当成浏览器。用户可单独开启其他链接处理应用，隐藏已识别的浏览器不影响直达规则。
- **选择窗**：按可用宽度和字体大小调整浏览器排列并均衡各行数量；支持编辑、清理链接，修改域名后取消原先的记忆勾选。
- **外观**：将主页外观选项移至「关于」左侧。半明半暗圆、太阳、月亮分别表示跟随系统、浅色和深色。切换时保留当前页面，本机记住选择。
- **交互**：标签页和「关于」页增加滑动与淡入淡出过渡；修复底部导航按压反馈超出圆角背景的问题。
- **构建**：新增 `-PuiPreview=true` 独立调试包，可与正式版并存，不包含 Xposed 入口。构建和安装说明见 [README](../README.md#构建与测试)。
- **验证**：预览包通过 37 项单元测试；Lint 报告 0 个错误、7 条警告。ADB 真机检查了主题切换和冷启动恢复、连续切页以及三个导航按钮的按压圆角。未用预览包验证系统拦截。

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

---

## 阶段 3：`system_server` 核心拦截 Hook 与单元测试

### 变更内容
- **纯逻辑拦截判定器（`xposed/InterceptDecision.kt`）**
  - 完全与 Android Framework 解耦，按序执行：总开关检测、Action 与 `http`/`https` 校验、防死循环（本模块派发、浏览器自跳、白名单来源）、非浏览器目标（App Links）放行、Custom Tabs 独立开关、来源 App 规则与域名通配符规则匹配（精确域名优先于 `*.` 通配符）。
  - 支持三种决策：`Allow`（原样放行）、`RedirectDirect`（直接改写目标浏览器放行）与 `RedirectToPicker`（重定向至本模块透明弹窗）。
- **HyperOS 4 系统服务拦截器（`xposed/SystemServerHook.kt`、`xposed/BrowserPickerModule.kt`）**
  - 按真机实测结果对接 `com.android.server.wm.ActivityStartInterceptor.intercept`，优先 Hook 11 参数重载并具备按参数类型动态探测兼容能力。
  - 先放行原拦截链（不干扰系统应用锁/有害应用等逻辑），命中规则后通过 `ActivityTaskSupervisor.resolveIntent` / `resolveActivity` 重解析并回写字段。
  - 针对 Android 11 至 17 包可见性过滤增加 `Process.SYSTEM_UID` 解析兜底，针对 HyperOS 应用双开（`User 999`）增加自动回退主用户（`User 0`）解析兼容，并定时探测本机浏览器补充已知浏览器集合。
  - 全链路外层强制 `try-catch(Throwable)` 异常兜底，任何异常立刻记录日志并放行，防止 `system_server` 崩溃。
- **JUnit 4 单元测试（`InterceptDecisionTest.kt`、`RuleModelsTest.kt`）**
  - 覆盖总开关、普通网页链接、App Links 放行、非 HTTP 协议、防死循环、Custom Tabs 开关、域名通配符优先级、来源 App 规则、规则编解码与追踪参数清理逻辑。

---

## 阶段 4：进阶功能界面、Release 混淆保护与计划同步

### 变更内容
- **模块主界面完善（`ui/settings/MainActivity.kt`、`activity_main.xml`、`item_manage_browser.xml`、`item_rule.xml`、`item_log.xml`）**
  - 状态卡片新增「预览选择弹窗」按钮，可直接拉起 `PickerActivity` 本地预览。
  - 核心开关新增 Custom Tabs 接管开关（默认关闭以防与同类模块冲突）、直达规则自动剥离 Custom Tabs 参数开关与自动清理常见追踪参数开关。
  - 新增「已安装浏览器管理」模块：支持实时刷新扫描、同步 `known_browsers`、上移/下移排序与单个浏览器显示/隐藏开关。
  - 新增「来源 App 规则」与「域名规则」可视化增删管理，支持 `DIRECT` / `ASK` / `BYPASS` 三种动作。
  - 新增「最近拦截日志」查看器（最多 20 条，点击可复制链接，支持刷新与清空）。
- **Release 混淆规则加固（`app/proguard-rules.pro`）**
  - 显式 `-keep` 保护 `BrowserPickerModule`、`SystemServerHook`、`HookConfigCache`、`HookConfigSnapshot` 与 `data` 包下的规则模型类。
- **开发计划状态同步（`docs/PLAN.md`）**
  - 标记 V1.0 至 V1.2 代码实现完成项，保留真机装机与实机验证清单为待验证状态。

---

## UI 优化：主界面视觉与 Android 17 Edge-to-Edge 安全区适配

### 变更内容
- **修复顶部状态栏遮挡（Edge-to-Edge 适配）**
  - `styles.xml` 与 `values-v29/styles.xml`：`Theme.BrowserPicker` 切换为无默认 ActionBar 样式，彻底避免系统标题栏与状态卡片重叠。
  - `MainActivity.kt`：为根滚动容器接入 `WindowInsets` 监听（兼容 API 26 至 37），自动避让顶部状态栏/挖孔区与底部手势导航栏。
- **建立日夜间自适应色彩与卡片体系**
  - 新增 `values/colors.xml` 与 `values-night/colors.xml`，规范页面底色、卡片底色、分割线、主次文字及强调色。
  - 新增 `bg_status_active.xml`、`bg_status_inactive.xml`、`bg_badge_active.xml`、`bg_badge_inactive.xml`、`bg_btn_primary.xml`、`bg_btn_secondary.xml`、`bg_icon_btn.xml`，统一圆角卡片、状态强调色与按压波纹反馈。
- **重构主界面排版与交互细节**
  - `activity_main.xml`：新增大标题 Header；状态卡片按激活/未激活态自动切换柔和绿或琥珀色并展示胶囊徽标；核心开关升级为「主标题 + 副标题 + Switch」双行设置项并支持点击整行切换；各卡片列表项之间补充细分割线。
  - `item_manage_browser.xml`、`item_rule.xml`、`item_log.xml`：优化图标尺寸、文字层级对比度、紧凑圆角排序按钮（`↑`/`↓`）与红色删除操作样式。

---

## 功能迭代：居中小悬浮窗、浏览器显示开关同步与内置网页接管

### 变更内容
- **紧凑居中小悬浮窗（`PickerActivity.kt`、`activity_picker.xml`、`item_browser.xml`、`bg_floating_picker.xml`）**
  - 选择界面由底部大面板重构为紧凑居中浮动小窗（4 列自适应图标网格 + 顶部精简 URL 栏与复制/清理按钮），点击外部蒙层或右上角关闭按钮即走。
  - 若所有浏览器均被关闭显示，提示并提供快捷入口跳转主界面开启。
- **主界面浏览器显示开关严格同步（`ConfigStore.kt`、`App.kt`、`BrowserScanner.kt`、`MainActivity.kt`）**
  - 新增 `ConfigStore` 实现 `RemotePreferences` 与本地镜像双写同步，解决悬浮窗冷启动瞬间 `XposedService` 尚未异步就绪而回退读取空本地配置、导致已关闭浏览器仍出现的问题。
  - 严格按主界面开关决定悬浮窗中是否展示对应浏览器，并在浏览器管理卡片实时显示「悬浮窗已开启 N 个」。
- **应用内置 WebView 网页跳转拦截（`SystemServerHook.kt`、`InterceptDecision.kt`、`HookConfigCache.kt`、`PrefsKeys.kt`）**
  - 新增「接管应用内置网页」设置开关（默认开启），在 `system_server` 识别非浏览器 App（如 QQ 邮箱等）拉起内置 WebView Activity 且携带 `http`/`https` 链接（含 `data` 或常见 Extra 键）的跳转，重定向至小悬浮窗供选择浏览器打开。
  - 补充对应单元测试用例至 `InterceptDecisionTest.kt`。

---

## 功能迭代：中转链接解包、跳过系统选择面板与小米传送门专属浏览器

### 变更内容
- **QQ 邮箱等中转链接识别与解包（`RuleModels.kt`、`SystemServerHook.kt`）**
  - `UrlCleaner` 新增 `isRedirectWrapperUrl` 与 `unwrapRedirectUrl`，支持自动解包 `wx.mail.qq.com/xmspamcheck/xmsafejump`、`link.zhihu.com`、`weibo.cn/sinaurl` 等常见安全中转页中的真实外链。
  - `SystemServerHook.extractBestHttpUrl` 改为收集 Intent 中所有 `http`/`https` 候选并优先提取非中转真实目标链接。
- **跳过系统自带选择面板（`SystemServerHook.kt`、`InterceptDecision.kt`、`PrefsKeys.kt`）**
  - 识别目标为 `ResolverActivity` / `ChooserActivity` 且携带 `http`/`https` 链接的跳转（`isSystemResolver = true`），直接一步进入本模块悬浮窗或规则直达，不再先弹出系统自带选择框。
- **小米传送门专属浏览器设置（`PrefsKeys.kt`、`HookConfigCache.kt`、`InterceptDecision.kt`、`MainActivity.kt`、`activity_main.xml`）**
  - 识别小米传送门及识屏组件（`com.miui.contentextension`、`com.xiaomi.contentextension`、`com.xiaomi.aiasst.vision`）发起的网页跳转，在主界面「核心设置」新增「小米传送门专属浏览器」选项，支持单独设为弹出悬浮窗、直达指定浏览器或不拦截。
- **单元测试补充（`InterceptDecisionTest.kt`、`RuleModelsTest.kt`）**
  - 新增系统 Resolver 直接拦截、传送门专属浏览器直达/放行与中转链接解包测试。

---

## 功能迭代：悬浮窗新增「按原方式放行」按钮

### 变更内容
- **透传原始跳转意图（`PrefsKeys.kt`、`SystemServerHook.kt`）**
  - 拦截重定向至 `PickerActivity` 时，额外附带 `EXTRA_ORIGINAL_TARGET_ACTIVITY` 与原始 `Intent` 安全副本（`EXTRA_ORIGINAL_INTENT`）。
- **悬浮窗放行交互（`activity_picker.xml`、`PickerActivity.kt`）**
  - 悬浮窗底部新增「放行（按原方式：...）」按钮，点击后按原 Intent -> 原组件 -> 原目标包名 -> 系统默认方式的顺序无循环放行。
  - 若勾选了「记住此域名」再点击放行，将自动为该域名保存 `BYPASS`（自动放行）规则，并写入拦截日志。

---

## 工程重构：包名统一变更为 `io.github.yjrqz777.browserpicker`

### 变更内容
- `app/build.gradle.kts`：`namespace` 与 `applicationId` 修改为 `io.github.yjrqz777.browserpicker`。
- `app/proguard-rules.pro` 与 `app/src/main/resources/META-INF/xposed/java_init.list`：同步更新保留规则与 Xposed 入口类路径。
- `app/src/main/java` 与 `app/src/test/java`：全部源码与测试目录迁移至 `io/github/yjrqz777/browserpicker`，同步更新包声明、导包及 `PrefsKeys` 中的模块包名与 `PickerActivity` 类名常量。
- `docs/PLAN.md`：同步更新目标包名引用。

---

## V2-1：原位放行机制、浏览器分组排序与日志扩容

### 变更内容
- **`system_server` 一次性令牌原位回放（`xposed/PendingBypassStore.kt`、`xposed/SystemServerHook.kt`）**
  - 新增纯 Kotlin 的 `PendingBypassStore`：最大 16 条、单条 60 秒有效期、取出即删除的一次性令牌存储。
  - 拦截跳转时在 `system_server` 内存中暂存完整原始请求（原 `Intent`、`ResolveInfo`、`ActivityInfo`、调用者 UID/PID、`resolvedType`、`startFlags`、`userId`），仅向界面传递令牌。
  - 新增 `ACTION_REPLAY_BYPASS` 处理：仅接受本模块调用者，取出令牌后在系统进程内原位回写 `mIntent` / `mRInfo` / `mAInfo` / `mUserId` 等字段并直接放行，彻底绕开由模块进程重放微信私有内置网页时触发的双开选择框与权限失败。
  - 移除跨进程打包原始 `Intent` 的 `EXTRA_ORIGINAL_INTENT`，避免第三方自定义 `Parcelable` 反序列化异常。
- **悬浮窗放行按钮升级（`ui/picker/PickerActivity.kt`、`data/PrefsKeys.kt`）**
  - 「按原方式放行」改走令牌回放；无令牌或回放失败时保留「原组件 -> 原目标包名 -> 系统默认」本地降级链。
  - 双开场景按钮文案明确标注「· 双开」，并在令牌失效时给出可读提示。
- **主页浏览器分组排序（`data/BrowserOrdering.kt`、`data/BrowserScanner.kt`、`data/BrowserInfo.kt`）**
  - 新增 `BrowserSortKey` 与纯 Kotlin 的 `BrowserOrdering`：已开启浏览器始终在前、已隐藏自动沉底，组内保留自定义顺序与名称兜底排序。
  - 提供 `flattenOrderWithHiddenGrouping` 与 `promoteToEnabledGroupEnd`，为界面开关联动与顺序写回提供基础能力。
- **拦截日志扩容（`data/InterceptLogStore.kt`）**
  - 日志保留上限由 20 条提升至 50 条。
- **单元测试与混淆规则**
  - 新增 `PendingBypassStoreTest.kt`（一次性消费、过期、容量淘汰、清空）与 `BrowserOrderTest.kt`（分组、组内顺序、兜底排序、顺序提升）。
  - `proguard-rules.pro` 补充保留 `PendingBypassStore` 与 `SystemServerHook$BypassRecord`。

---

## V2-2：底部三栏导航、传送门带图标页与主页自动排序联动

### 变更内容
- **底部页面切换栏（`activity_main.xml`、`MainActivity.kt`）**
  - 主界面改为「顶部标题栏 + 页面内容区 + 底部导航栏」的固定框架，三栏为 **主页 / 传送门 / 日志**，切换时保留各页滚动位置且不重建视图。
  - 底部导航使用原生矢量图标与选中胶囊高亮，顶部与底部均接入 `WindowInsets` 安全区，适配 Android 17 Edge-to-Edge 与手势导航小白条。
  - 顶部副标题随当前标签切换，说明各页用途与日志容量。
- **小米传送门独立页面（`activity_main.xml`、`item_portal_browser.xml`、`MainActivity.kt`）**
  - 新增「当前策略」摘要卡片，实时展示「弹出选择悬浮窗 / 不拦截 / 直达某浏览器」。
  - 新增「基础模式」两项卡片式单选（弹出选择悬浮窗、不拦截走系统默认），选中项显示强调色对勾。
  - 新增「指定直达浏览器」列表：展示 **38dp 真实浏览器图标、应用名、包名与选中对勾**，顺序与主页一致（开启的在前、隐藏的沉底），点击整行即时生效。
  - 新增「已识别的传送门来源」说明卡片，列出匹配的包名。
- **主页浏览器自动排序联动（`MainActivity.kt`）**
  - 浏览器管理列表按分组渲染：**显示在悬浮窗（N 个）** 在前、**已隐藏（M 个）** 自动沉底，中间插入轻量分组标题。
  - 关闭开关时该浏览器立即沉入隐藏组；重新开启时自动上浮到开启组末尾并写回顺序。
  - `↑` / `↓` 排序按钮仅在开启组内生效，隐藏组按钮置灰禁用，避免跨组误操作。
- **日志独立页面（`activity_main.xml`、`MainActivity.kt`）**
  - 日志从主页卡片迁出为独立标签页，容量提示与条数统计独立展示，支持刷新与清空。
- **文档同步**
  - `docs/PLAN_V2.md` 追加实施状态说明。

---

## 应用图标

### 变更内容
- **图标资源（`drawable/ic_launcher_foreground.xml`、`mipmap-anydpi-v26/ic_launcher.xml`、`mipmap-anydpi-v26/ic_launcher_round.xml`）**
  - 依据 `docs/browserpicker.svg` 转换为 Android 矢量前景层：浏览器窗口、三色控制点、页面占位条与右下角双向选择箭头全部按原图坐标还原。
  - 采用自适应图标结构：背景使用纯色 `#2F7CF6`，前景内容整体缩放至 0.86 倍并居中，避免圆形遮罩裁掉窗口四角。
- **资源与清单**
  - `res/values/colors.xml` 新增 `ic_launcher_background`。
  - `AndroidManifest.xml` 的 `<application>` 增加 `android:icon` 与 `android:roundIcon`，并移除临时用于跳过图标检查的 `tools:ignore="MissingApplicationIcon"`。

---

## 顶部「关于」页面

### 变更内容
- **顶部入口（`activity_main.xml`、`MainActivity.kt`）**
  - 顶部标题栏右侧新增「关于」按钮，位于页面标题旁；点击后进入独立的关于页面，按钮同步变为「返回」。
  - 关于页展示时隐藏三栏内容但保留底部导航，返回后回到进入前的标签页。
- **关于页内容**
  - 应用图标、应用名与动态读取的版本号（来自 `PackageInfo`）。
  - 项目地址：`https://github.com/yjrqz777/browserpicker`，点击用浏览器打开，长按复制。
  - 开源协议：Apache License 2.0，点击打开协议原文，长按复制链接。
  - 模块用途说明与操作提示。
- **字符串资源（`res/values/strings.xml`）**
  - 新增关于页相关文案：按钮、标签、协议名、说明与版本格式。
- **作者信息**
  - 关于页在版本号下方新增「作者 YJRQZ777」，作者名常量集中在 `MainActivity.AUTHOR_NAME`。

---

## 发布签名配置与密钥保护

### 变更内容
- **正式签名配置（`app/build.gradle.kts`）**
  - 从 `local.properties` 读取 `RELEASE_STORE_FILE`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD` 四项配置。
  - 四项配置齐全时创建名为 `release` 的签名配置并用于 Release 构建；未配置时自动回退调试签名，保证本地仍可直接出包，不再写死调试签名。
- **密钥文件保护（`.gitignore`）**
  - 新增忽略规则：`*.jks`、`*.keystore`、`*.p12`、`/keystore/`、`/keys/`，避免签名文件被误提交。
