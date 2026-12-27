<p align="center">
  <img src="docs/browserpicker.svg" width="128" height="128" alt="BrowserPicker" />
</p>

<h1 align="center">BrowserPicker</h1>

<p align="center">点开网页链接时，先让你挑浏览器。</p>

<p align="center">
  <a href="https://github.com/yjrqz777/browserpicker"><img src="https://img.shields.io/badge/LSPosed-API%20101%20%2F%20102-6E56CF" alt="LSPosed" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-JVM%2021-7F52FF" alt="Kotlin" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-blue" alt="License" /></a>
</p>

<p align="center">
  <b>遇到 Bug 或有任何问题？请到 <a href="https://github.com/yjrqz777/browserpicker/issues">Issues</a> 反馈</b>
</p>

---

**BrowserPicker** 是一个基于 LSPosed 的网页链接拦截与浏览器选择器模块。手机里装了多个浏览器时，点开网页链接不再被强制丢给默认浏览器，而是弹出一个轻量的居中选择悬浮窗，让你当场挑一个打开，并可按来源 App、域名与小米传送门配置自动规则。

已在小米 15（HyperOS 4 / Android 17 / API 37）实机验证。

## 目录

- [效果展示](#效果展示)
- [功能特性](#功能特性)
- [界面说明](#界面说明)
- [运行环境](#运行环境)
- [安装与激活](#安装与激活)
- [规则优先级](#规则优先级)
- [构建与测试](#构建与测试)
- [调试](#调试)
- [目录结构](#目录结构)
- [已知限制](#已知限制)
- [文档](#文档)
- [许可证](#许可证)

---

## 效果展示

以下是 BrowserPicker 1.1.0 的真机截图。普通网页可直接选择浏览器；遇到已安装应用支持的链接，还可以跳过浏览器，直接用对应应用打开。

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/img/picker-web.png" width="340" alt="普通网页的浏览器选择窗" /><br />
      <sub>普通网页：选择浏览器，或记住该域名的打开方式</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/img/picker-app.png" width="340" alt="视频链接选择窗，浏览器上方显示直接用哔哩哔哩打开" /><br />
      <sub>应用直达：直接打开哔哩哔哩，也可继续选择浏览器</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/img/settings-home.png" width="340" alt="主页的模块状态、主题切换按钮和核心设置" /><br />
      <sub>主页：查看模块状态，调整拦截设置</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/img/settings-portal.png" width="340" alt="小米传送门的打开方式和直达浏览器列表" /><br />
      <sub>小米传送门：单独设置链接的打开方式</sub>
    </td>
  </tr>
</table>

---

## 功能特性

**当前版本：1.2.0**。本版本新增记住应用直达、拦截总开关、双开应用放行，以及统一的二级弹窗样式。详见[变更记录](docs/CHANGELOG.md)。

| 能力 | 说明 |
| :--- | :--- |
| **全局接管跳转** | Hook `system_server` 中的 `ActivityStartInterceptor`，隐式链接、显式指定浏览器的跳转、App 内置网页都能拦到 |
| **居中悬浮窗** | 紧凑小窗展示真实浏览器图标，点一下即走；点空白或右上角关闭即取消 |
| **链接处理** | 一键复制、清理追踪参数（`utm_*`、`spm`、`fbclid` 等）、手动编辑、勾选「记住此域名」生成直达规则 |
| **按原方式放行** | 尽量保留原应用的跳转请求；双开场景由系统按原用户恢复，不在主账户重拼私有链接 |
| **浏览器管理** | 默认显示识别出的浏览器，可调整顺序；其他能处理网页链接的应用可在「查看已隐藏的应用」中开启 |
| **规则引擎** | 来源 App 和域名可配置浏览器直达、询问或放行。域名支持 `*.github.com` 通配符，应用直达只记住精确主机名 |
| **传送门专属策略** | 独立页面单独设置传送门链接行为：弹窗、不拦截或直达指定浏览器 |
| **拦截日志** | 独立标签页，最多保留 50 条，点击单条可复制链接，便于排查漏拦与误拦 |

## 界面说明

主界面由**顶部标题栏 + 内容区 + 底部导航**组成，底部导航分三栏：

- **主页**：模块状态、拦截总开关、核心设置、浏览器管理、来源 App 规则、域名规则
- **传送门**：小米传送门当前策略、基础模式、带图标的直达浏览器列表
- **日志**：最近拦截记录与清空、刷新

主页顶部状态卡片中的 **拦截总开关** 控制所有新请求，包括应用内网页、Custom Tabs、小米传送门和自动直达规则。关闭后由系统和原应用处理链接，配置不会被删除，手动预览仍可用。若显示等待同步，需要连接框架后才会生效。

点击顶部 **关于** 左侧的图标，依次切换 **跟随系统（半明半暗的圆，默认）→ 浅色（太阳）→ 深色（月亮）→ 跟随系统**。图标显示当前模式，长按可查看模式名称。设置页、对话框和浏览器选择窗共用同一模式，选择后立即生效并保存在本机。

添加规则、删除/清空确认和编辑链接等二级弹窗沿用页面的圆角卡片风格，标题、输入框、按钮和选项随浅色/深色模式切换。规则弹窗的打开方式以带说明的单选项呈现，选择「直接打开」时再选择目标浏览器；小屏或字体放大时内容可滚动，软键盘弹出时自动调整高度。

顶部右侧的 **关于** 按钮可查看版本号、项目地址与开源协议。系统返回手势可回到之前的标签页。切换标签时页面会沿导航方向滑动并淡入，底部按钮的按压反馈与选中背景使用相同圆角。切换外观时保留当前页面，关闭系统动画后直接切换。

浏览器管理会先查询能处理 HTTP 或 HTTPS 的应用，再结合内置浏览器列表、系统声明的浏览器类别和默认处理器筛选。其他能处理网页链接的应用默认隐藏，可手动开启。隐藏已识别的浏览器只影响选择窗，仍可用于直达规则。

拦截后弹出的小悬浮窗包含：

| 元素 | 作用 |
| :--- | :--- |
| 标题下方 | 显示来源 App、是否内置网页 / Custom Tab、双开用户 |
| 链接栏 | 点击可编辑链接 |
| 复制 / 清理 | 复制到剪贴板；去除常见追踪参数 |
| 直接用应用打开 | 已安装的应用声明支持当前链接时显示直达按钮，默认仅本次生效 |
| 图标网格 | 已开启显示的浏览器，按可用宽度和字体大小居中排列，每行最多五个 |
| 记住此域名 | 勾选后点击应用、浏览器或按原方式打开，分别记住该主机名的应用直达、浏览器直达或放行规则 |
| 放行（按原方式） | 完全按原本的方式放行，不改目标浏览器 |

例如，勾选「记住此域名」再点击「直接用哔哩哔哩打开」后，下次遇到同一主机名下受支持的链接，会尝试直接打开该应用。应用已卸载、隐藏或不支持新路径时，仍显示选择窗。可在主页的「域名规则」删除或替换该选择。

编辑或清理链接后，选择窗会重新匹配应用。匹配只查询本机的链接处理声明，不联网展开短链。`b23.tv` 和 `www.bilibili.com` 需分别记住。必须先经网页跳转或执行脚本才能识别的链接，仍可选择浏览器打开。

## 运行环境

| 项目 | 要求 |
| :--- | :--- |
| 系统 | Android 8.0（API 26）及以上，已在 HyperOS 4（Android 17）验证 |
| 框架 | LSPosed，支持 `libxposed` API 101 / 102（已在 LSPosed 2.2.2 验证） |
| 作用域 | **只需勾选「系统框架」（`system`）**，不需要勾选任何其他 App |
| 构建 | JDK 21、AGP 9.2.1、`compileSdk = 37` |

## 安装与激活

**第一步：安装 APK。** Android Studio 部署时建议关闭部署优化，或直接用命令行安装：

```
.\gradlew installDebug
```

**第二步：启用模块。** 打开 LSPosed 管理器，启用 `BrowserPicker`，作用域只勾选 **系统框架**。

**第三步：重启手机。** 模块挂钩点在 `system_server` 启动阶段，不重启不会真正生效。

**第四步：确认状态。** 打开模块 App，主页状态卡片显示「模块已激活」和绿色「已授权」，表示系统框架作用域已授权。支持查看目标进程的框架还应显示 `system`。实际拦截效果需打开网页链接确认。

> ⚠️ 每次改动 Hook 相关代码后，都需要重新安装并重启手机才会生效；只改界面或开关配置则不需要重启。

## 规则优先级

拦截判定按以下顺序执行，命中即停止：

1. 总开关关闭，或不是 `http` / `https` 链接：原样放行
2. 本模块自身派发的跳转、浏览器内部自跳：放行，用于防死循环
3. 内置网页开关关闭，或目标是普通 App（App Links，如 B 站、淘宝）：放行
4. Custom Tabs 开关关闭时的 Custom Tabs 跳转：放行
5. 小米传送门配置为直达或跟随系统时优先执行，选择每次询问时继续检查通用规则
6. 来源 App 配置为放行时直接放行
7. 域名规则优先匹配精确域名，其次选择最具体的通配符
8. 来源 App 的直达或询问规则
9. 以上都没命中时弹出选择悬浮窗

## 构建与测试

在 Android Studio 中同步 Gradle 后构建 Release APK，或运行 `.\gradlew.bat :app:assembleRelease`。文件名自动跟随 `versionName`，例如 `BrowserPicker-v1.2.0.apk`。默认输出目录为 `app/build/outputs/apk/release/`。Debug 和预览包仍为 `app-debug.apk`。

编译 Debug 包：

```
.\gradlew assembleDebug
```

普通 Debug 包与正式版使用相同包名。仅在确认可以覆盖现有安装时，才使用以下命令安装到已连接设备：

```
.\gradlew installDebug
```

手机已有不同签名的正式版时，可以并行安装 **BrowserPicker 预览**。它使用独立包名和本地配置，不含 Xposed 入口，适合验证界面与选择窗。验证系统拦截时仍需使用正常构建并激活模块。

```
.\gradlew installDebug -PuiPreview=true
```

运行单元测试和 Android Lint：

```
.\gradlew testDebugUnitTest lintDebug
```

## 调试

模块在系统进程里的日志统一使用 TAG `BrowserPicker`：

```
adb logcat -s BrowserPicker:V
```

- **Android Studio 看日志**：Logcat 窗口过滤 `tag:BrowserPicker`，框架注入日志过滤 `tag:LSPosed-Bridge`
- **可断点调试**：模块 App 自身代码（悬浮窗、主界面），用 `Run -> Attach Debugger to Android Process` 附加
- **不可断点调试**：`SystemServerHook`、`PendingBypassStore` 运行在 `system_server` 进程，该进程不可调试，只能看日志

## 目录结构

```text
app/src/main/
├── AndroidManifest.xml
├── java/io/github/yjrqz777/browserpicker/
│   ├── App.kt
│   ├── data/                  数据与规则、浏览器扫描、配置双写、日志存储
│   ├── xposed/                Hook 入口、拦截判定、系统服务 Hook、放行令牌
│   └── ui/                    主界面（三栏 + 关于）与悬浮窗选择器
├── res/drawable/              界面图标与启动图标前景
├── res/mipmap-anydpi-v26/     自适应启动图标
└── resources/META-INF/xposed/ 模块元数据与作用域
```

## 已知限制

- 模块依赖 `system_server` 的方法签名，系统大版本更新后可能需要重新适配 Hook 点；匹配失败时会安全退出并在主界面提示
- 双开应用的选择窗依赖 Android 10 及以上系统提供的一次性恢复请求。无法创建时，模块让原应用继续处理。请求过期、发送失败或发送后 2 秒内选择窗仍在前台时，会提示返回重试或选择浏览器。离开选择窗也不能保证微信已完成扫码后的操作
- 如果 QQ 邮箱等 App 在当前页面内部直接加载网页、完全不发起新的页面跳转，系统层面无法感知，需要在 App 内设置成「用浏览器打开链接」
- Release 构建已通过 `proguard-rules.pro` 保留 Xposed 入口与模型类，自行修改混淆规则时需注意不要让入口类被裁剪

## 文档

| 文档 | 内容 |
| :--- | :--- |
| [docs/PLAN.md](docs/PLAN.md) | 项目整体开发计划与真机环境评估 |
| [docs/PLAN_V2.md](docs/PLAN_V2.md) | V2 迭代方案（三栏导航、传送门页、自动排序、放行机制） |
| [docs/CHANGELOG.md](docs/CHANGELOG.md) | 按阶段记录的全部变更 |
| [docs/browserpicker.svg](docs/browserpicker.svg) | 应用图标设计源文件 |
| [docs/img](docs/img) | 界面与效果截图素材 |

## 许可证

本项目采用 [Apache License 2.0](LICENSE) 开源协议。
