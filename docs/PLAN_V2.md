# BrowserPicker V2 迭代开发计划

> 目标工程：`io.github.yjrqz777.browserpicker`  
> 目标设备：小米 15（HyperOS 4 / Android 17 / API 37，含 User 0 主用户与 User 999 应用双开）  
> 基线提交：`b997501`

---

## 1. 迭代目标总览

本轮迭代聚焦 4 项核心改进：
1. **底部页面切换栏架构**：重构主界面为「主页 / 传送门 / 日志」三栏底部导航，将小米传送门设置与拦截日志独立成专属页面。
2. **小米传送门设置 UI 升级**：弃用纯文字弹窗单选，改为带真实浏览器图标、应用名、包名与清晰选中态的卡片式列表（与主页视觉统一）。
3. **主页浏览器自动分组排序**：开启的浏览器自动排在前面、关闭的自动沉到后面，组内保留自定义排序。
4. **修复微信多开场景「按原方式放行」失效**：从根因解决放行时先弹双开微信选择框、选完无反应的问题，升级为 `system_server` 侧「一次性令牌原位回放」机制。

---

## 2. 详细技术方案设计

### 2.1 需求 1：底部页面切换栏（主页 / 传送门 / 日志）

#### 页面结构划分
保留纯原生轻量 View 架构（零额外第三方依赖，确保冷启动速度与日夜间主题一致），将 `MainActivity` 改造为「顶部固定标题栏 + 中间可切换页面容器 + 底部固定导航栏」：

| 底部标签 | 页面内容 | 核心交互 |
| :--- | :--- | :--- |
| **主页** | 模块状态卡片、核心拦截开关、浏览器管理卡片、来源 App 规则卡片、域名规则卡片 | 查看激活与作用域状态、切换全局开关、管理浏览器顺序/显示与规则 |
| **传送门** | 传送门功能说明卡片、动作模式选择、带图标的专属浏览器卡片列表、已识别传送门包名说明 | 一键切换「弹出悬浮窗 / 不拦截 / 指定浏览器直达」，实时同步 `system_server` |
| **日志** | 顶部统计与刷新/清空工具栏、独立长列表日志区（上限由 20 条扩容至 50 条） | 查看拦截明细（来源 App、原目标、选中结果、是否双开/内置网页），点击复制链接 |

#### 视觉与适配细节
- **底部栏样式**：高度约 `60dp`（内容区）+ 自动叠加 `WindowInsets` 底部手势栏安全区高度，顶部 `1dp` 分割线；3 个标签分别配轻量原生 Vector Drawable 图标与文字，选中项采用强调色胶囊高亮，切换无闪烁。
- **顶部安全区**：保留 Android 17 Edge-to-Edge 适配，顶部 `WindowInsets` 作用于顶部标题栏，底部 `WindowInsets` 作用于底部导航栏，避免内容被状态栏或小白条遮挡。
- **切换状态保持**：使用同一 Activity 内 3 个页面容器显隐切换（或轻量子视图切换），切换 Tab 时各页滚动位置保留且零重建开销；切换到「日志」页时自动刷新最新记录，切换到「传送门」页时自动同步最新浏览器列表与排序。

---

### 2.2 需求 2：小米传送门专属页 UI（带浏览器图标）

#### 界面设计（对齐主页浏览器管理风格）
1. **顶部状态/说明卡片**：
   - 显示当前传送门策略摘要（例如「当前策略：直达 Via」「当前策略：弹出选择悬浮窗」「当前策略：不拦截」）。
   - 说明无需在 LSPosed 额外勾选传送门，仅勾选系统框架即可全局接管；展示当前匹配的传送门相关包名（`com.miui.contentextension`、`com.xiaomi.contentextension`、`com.xiaomi.aiasst.vision`）。
2. **默认动作卡片（2 个基础模式）**：
   - **弹出选择悬浮窗（默认）**：点击传送门「打开链接」时跳过系统选择框，直接弹本模块小悬浮窗。
   - **不拦截（走系统默认）**：对传送门发出的链接原样放行。
   - 每行配备左侧图标、主副标题与右侧清晰选中指示器（高亮圆点/勾选标记）。
3. **指定直达浏览器卡片**：
   - 复用主页浏览器列表视觉规范：左侧 **38dp 真实浏览器图标** + 中间 **加粗应用名 & 灰色包名** + 右侧 **选中状态指示（单选框 / 已选中胶囊）**，行间 `1dp` 分割线。
   - 列表顺序与主页保持一致（开启的常用浏览器排在最前面），点击整行立即选中并高亮当前行，通过 `ConfigStore` 双写同步到 `RemotePreferences`，无需重启即时生效。

---

### 2.3 需求 3：主页浏览器管理自动排序（开启在前，关闭自动沉底）

#### 排序规则设计
抽离纯 Kotlin 排序工具（便于单元测试校验）：
1. **两级稳定分组**：
   - **第一组（悬浮窗已开启）**：`packageName !in hiddenBrowsers`，始终排在列表上半区。
   - **第二组（已隐藏）**：`packageName in hiddenBrowsers`，始终自动沉到列表下半区。
2. **组内顺序维护**：
   - 已开启组内严格按用户自定义 `KEY_BROWSER_ORDER` 排列，未出现在自定义序列中的新装浏览器按应用名升序排在开启组末尾。
   - 已关闭组内同样保持原有相对顺序稳定，不乱跳。
3. **开关切换时的自动重排行为**：
   - **关闭某个浏览器**：将该包名加入 `KEY_HIDDEN_BROWSERS`，立即重新分组渲染，该项自动沉至下方「已隐藏」分组。
   - **重新开启某个浏览器**：将该包名移出 `KEY_HIDDEN_BROWSERS`，并调整 `KEY_BROWSER_ORDER` 使其排入「已开启」分组末尾（确保位于当前所有开启项之后、所有关闭项之前），立即上浮到开启区并支持继续用 `↑`/`↓` 微调位置。
4. **视觉与按钮边界**：
   - 当同时存在开启项和关闭项时，在两组之间插入简洁的轻量分区提示行（例如「已显示在悬浮窗 · N 个」与「已隐藏 · M 个」）。
   - `↑`/`↓` 排序按钮仅作用于「已开启」分组内部（第一项禁用 `↑`，开启组最后一项禁用 `↓`），已关闭项隐藏或禁用 `↑`/`↓` 按钮，避免跨组误操作。

---

### 2.4 需求 4：微信多开「按原方式放行」失效根因与修复方案

#### 代码实查定位的真实根因
在当前 [PickerActivity.kt](<app/src/main/java/io/github/yjrqz777/browserpicker/ui/picker/PickerActivity.kt#L341-L393>) 中，`launchOriginalWay()` 直接在 `BrowserPicker`（`User 0` 外部进程）里调用 `startActivity(origIntent)` 重放被拦截的跳转，在微信多开场景触发了三重失败：
1. **触发 HyperOS XSpace 双开弹窗**：外部 App（`BrowserPicker`）启动同时安装在 `User 0` 和 `User 999` 的 `com.tencent.mm` 且未绑定用户时，系统双开组件会强行拦截并弹出「选择哪一个微信」。
2. **私有内置网页无法由外部进程启动**：微信内点击链接拉起的是内部 `WebViewUI`（非 exported 或校验调用者 UID/内部私有 Extra/Session）。`PickerActivity` 以非微信身份重放会触发 `SecurityException` 或被微信安全校验直接静默退出；且跨进程传递 `origIntent` 时微信自定义 Parcelable 可能丢失。
3. **降级策略无效且跨用户无权限**：重放失败后降级为 `Intent(ACTION_VIEW, uri).setPackage("com.tencent.mm")`，微信主入口并不把普通 `https://` 当网页打开，因此选完微信后无任何反应；同时 `PickerActivity` 跑在 `User 0`，无权限向 `User 999` 双开微信还原原始跳转。

#### 彻底修复架构：`system_server` 一次性令牌原位回放

```text
[微信 (User 0 或 User 999) 点击网页链接]
        │  origIntent (含全部私有 Extra) + origUid + origUserId
        ▼
┌──────────────────────────────────────────────────────────┐
│ SystemServerHook (system_server 内存)                    │
│ 1. 暂存完整原请求至 PendingBypassStore (生成 bypassToken) │
│    - origIntent (内存原对象，零跨进程序列化损耗)           │
│    - origRInfo / origAInfo / callingUid / callingPid     │
│    - callingPackage / resolvedType / startFlags / userId │
│ 2. 仅将标量信息 + bypassToken 传给 PickerActivity         │
└──────────────────────────────────────────────────────────┘
        │
        ▼  用户点击「放行（按原方式：微信）」
┌──────────────────────────────────────────────────────────┐
│ PickerActivity                                           │
│ 发送内部信号 ACTION_REPLAY_BYPASS + bypassToken           │
│ (目标指向本模块轻壳，不直接 startActivity 微信)            │
└──────────────────────────────────────────────────────────┘
        │  立刻进入 system_server ActivityStartInterceptor
        ▼
┌──────────────────────────────────────────────────────────┐
│ SystemServerHook 校验 callingPackage == MODULE_PACKAGE   │
│ 取出并一次性消费 PendingBypassRecord                      │
│                                                          │
│ ▸ 分支 A：原请求在主用户 (record.userId == currentUserId) │
│   原位恢复 mIntent / mRInfo / mAInfo / mCallingUid /      │
│   mCallingPid / mResolvedType，返回 true 直接无缝启动！   │
│                                                          │
│ ▸ 分支 B：原请求在双开用户 (record.userId == 999)         │
│   加入短时一次性放行白名单（防二次拦截），在 system_server │
│   通过目标 userId=999 精准拉起原 Intent（规避 XSpace 选   │
│   择框），同时结束占位跳转！                              │
└──────────────────────────────────────────────────────────┘
        │
        ▼
[直接回到对应微信（主微信或双开微信）的内置网页，不弹双开选择框]
```

#### 关键安全与稳定性设计
- **一次性令牌校验与防泄漏**：
  - 新增 `xposed/PendingBypassStore.kt`：最多缓存 16 条记录，单条 TTL 60 秒；取出即删除（一次性消费），超量按 LRU/最旧淘汰。
  - 仅在 `callingPackage == PrefsKeys.MODULE_PACKAGE` 时才响应 `ACTION_REPLAY_BYPASS`，杜绝第三方 App 冒用令牌。
- **不再跨进程传递原始 `Intent`**：
  - 移除 `EXTRA_ORIGINAL_INTENT` 的跨进程打包，消除第三方自定义 `Parcelable` 引发 `BadParcelableException` 的风险。
- **双开（User 999）精准回放细节**：
  - 针对 `record.userId != currentUserId` 的跨用户回放：
    - 优先尝试反射定位 `ActivityTaskManagerService` / `ActivityStartController` 或 `mServiceContext.startActivityAsUser(intent, UserHandle.of(record.userId))`（调用前先登记一条 3 秒有效期的「目标组件 + userId」一次性豁免标记，避免被自身 Hook 二次拦截；若 `origIntent` 需原调用者身份，检查真机 `ActivityStarter` 是否回读 `mInterceptor.mUserId`，或通过 `Binder.clearCallingIdentity()` 在系统身份下精确按 `UserHandle(999)` 派发）。
    - 占位跳转重定向到一个透明立即 `finish()` 的轻量回调（或由 `PickerActivity` 收到 `ACTION_REPLAY_BYPASS` 未被截获时直接降级兜底）。
- **放行按钮文案优化**：
  - 若 `sourceUserId != 0`，悬浮窗按钮清晰展示 `放行（按原方式：微信 · 双开）`，并在超时/失败时弹出可读提示后降级为系统默认方式打开。

---

## 3. 计划变更文件清单

### 新增文件
- `app/src/main/java/io/github/yjrqz777/browserpicker/xposed/PendingBypassStore.kt` — `system_server` 内存态原请求暂存与一次性令牌管理
- `app/src/main/res/layout/item_portal_browser.xml` — 小米传送门专属页带图标浏览器选择项布局
- `app/src/main/res/drawable/ic_nav_home.xml` — 底部导航「主页」矢量图标
- `app/src/main/res/drawable/ic_nav_portal.xml` — 底部导航「传送门」矢量图标
- `app/src/main/res/drawable/ic_nav_log.xml` — 底部导航「日志」矢量图标
- `app/src/main/res/drawable/bg_nav_pill.xml` — 底部导航选中态胶囊背景
- `app/src/main/res/drawable/bg_selected_card_row.xml` — 传送门选中浏览器项高亮背景
- `app/src/test/java/io/github/yjrqz777/browserpicker/data/BrowserOrderTest.kt` — 浏览器自动分组排序单测
- `app/src/test/java/io/github/yjrqz777/browserpicker/xposed/PendingBypassStoreTest.kt` — 放行令牌存储过期、容量上限与一次性消费单测

### 修改文件
- `app/src/main/java/io/github/yjrqz777/browserpicker/data/PrefsKeys.kt` — 新增 `ACTION_REPLAY_BYPASS`、`EXTRA_BYPASS_TOKEN`、移除旧的跨进程 `EXTRA_ORIGINAL_INTENT`
- `app/src/main/java/io/github/yjrqz777/browserpicker/data/BrowserScanner.kt` — 实现开启在前、关闭自动沉底的稳定分组排序方法
- `app/src/main/java/io/github/yjrqz777/browserpicker/data/InterceptLogStore.kt` — 日志上限扩容至 50 条
- `app/src/main/java/io/github/yjrqz777/browserpicker/xposed/SystemServerHook.kt` — 接入 `PendingBypassStore`、拦截并处理 `ACTION_REPLAY_BYPASS` 原位回放与 User 999 跨用户精准放行
- `app/src/main/java/io/github/yjrqz777/browserpicker/ui/picker/PickerActivity.kt` — 改用 `ACTION_REPLAY_BYPASS` + `bypassToken` 执行原位放行，优化双开文案与超时兜底
- `app/src/main/res/layout/activity_main.xml` — 重构为三栏内容区 + 底部页面切换栏，新增传送门专属页与日志独立页
- `app/src/main/java/io/github/yjrqz777/browserpicker/ui/settings/MainActivity.kt` — 实现底部 Tab 切换逻辑、传送门带图标列表交互、主页浏览器开关自动重排与分区展示
- `app/proguard-rules.pro` — 补充保留 `PendingBypassStore` 相关类
- `docs/CHANGELOG.md` — 记录 V2 迭代各阶段变更

---

## 4. 分阶段实施与 Git 提交计划

### 阶段 V2-1：核心数据逻辑与原位放行机制
1. 实现 `PendingBypassStore` 与对应单元测试。
2. 在 `SystemServerHook` 与 `PickerActivity` 中接入「一次性令牌原位回放 + 双开 User 999 精准放行」。
3. 在 `BrowserScanner` 中实现「开启在前、关闭自动沉底」的稳定分组排序与单元测试。
4. 更新 `docs/CHANGELOG.md` 并提交 Git。

### 阶段 V2-2：底部三栏导航、传送门带图标页与主页自动排序联动
1. 新增底部导航矢量图标与 `item_portal_browser.xml` 等资源。
2. 重构 `activity_main.xml` 与 `MainActivity.kt`：
   - 接入底部三栏切换（主页 / 传送门 / 日志）与安全区适配；
   - 实现「传送门」独立页（模式选项 + 带真实图标浏览器列表）；
   - 实现「主页」浏览器开关自动沉底/上浮与分组内排序；
   - 将「日志」独立为完整标签页并扩容至 50 条。
3. 同步更新 `proguard-rules.pro`、`docs/CHANGELOG.md` 并提交 Git。

---

## 5. 后续真机验证关注点（实施完成后）
- [ ] 主页 / 传送门 / 日志底部三栏切换流畅，深浅色模式与底部小白条无遮挡。
- [ ] 传送门页展示所有浏览器真实图标，点击切换后立即对小米传送门「打开链接」生效。
- [ ] 主页关闭任意浏览器自动沉到下方隐藏组，重新开启自动回到开启组且组内 `↑`/`↓` 排序正常。
- [ ] **主微信（User 0）** 点击链接弹悬浮窗 -> 点「放行（按原方式）」-> 不弹微信双开选择框，直接进主微信内置网页。
- [ ] **双开微信（User 999）** 点击链接弹悬浮窗 -> 点「放行（按原方式：微信 · 双开）」-> 不弹微信双开选择框，直接进双开微信内置网页。
- [ ] QQ 邮箱、普通默认浏览器场景下点「放行」均能正常按原方式打开，无死循环。

---

## 6. 实施状态

| 阶段 | 内容 | 状态 |
| :--- | :--- | :--- |
| V2-1 | `PendingBypassStore`、`system_server` 令牌原位回放、`PickerActivity` 令牌放行、浏览器分组排序、日志扩容 50 条、单元测试 | 已实现并提交 |
| V2-2 | 底部三栏导航（主页 / 传送门 / 日志）、传送门带图标页、主页开关自动排序联动、日志独立页 | 已实现并提交 |

> 上述代码改动均已写入工程并分阶段提交 Git；第 5 节的真机验证清单仍需在小米 15（HyperOS 4）上实测确认。
