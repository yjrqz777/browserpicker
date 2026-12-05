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

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/img/效果图.jpg" width="250" alt="点开链接弹出浏览器选择悬浮窗" /><br />
      <sub>点开链接弹出轻量选择悬浮窗</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/img/本页面的两个悬浮窗可以拦截.png" width="250" alt="系统打开链接菜单同样被接管" /><br />
      <sub>系统的「打开链接」菜单同样被接管</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/img/主页设置.jpg" width="250" alt="主页设置" /><br />
      <sub>主页：模块状态、核心开关、浏览器与规则管理</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/img/传送门设置.jpg" width="250" alt="传送门设置" /><br />
      <sub>传送门：独立策略与带图标的直达浏览器</sub>
    </td>
  </tr>
</table>

---

## 功能特性

| 能力 | 说明 |
| :--- | :--- |
| **全局接管跳转** | Hook `system_server` 中的 `ActivityStartInterceptor`，隐式链接、显式指定浏览器的跳转、App 内置网页都能拦到 |
| **居中悬浮窗** | 紧凑小窗展示真实浏览器图标，点一下即走；点空白或右上角关闭即取消 |
| **链接处理** | 一键复制、清理追踪参数（`utm_*`、`spm`、`fbclid` 等）、手动编辑、勾选「记住此域名」生成直达规则 |
| **按原方式放行** | 通过 `system_server` 一次性令牌原位回放原始跳转，微信多开场景也不会再弹双开选择框 |
| **浏览器管理** | 开关决定哪些浏览器进悬浮窗；开启的自动排前、关闭的自动沉底，组内可调顺序 |
| **规则引擎** | 来源 App 规则、域名规则（支持 `*.github.com` 通配符），均为「直达 / 询问 / 放行」三选一 |
| **传送门专属策略** | 独立页面单独设置传送门链接行为：弹窗、不拦截或直达指定浏览器 |
| **拦截日志** | 独立标签页，最多保留 50 条，点击单条可复制链接，便于排查漏拦与误拦 |

## 界面说明

主界面由**顶部标题栏 + 内容区 + 底部导航**组成，底部导航分三栏：

- **主页**：模块状态、核心设置、浏览器管理、来源 App 规则、域名规则
- **传送门**：小米传送门当前策略、基础模式、带图标的直达浏览器列表
- **日志**：最近拦截记录与清空、刷新

顶部右侧的 **关于** 按钮可查看版本号、项目地址与开源协议。

拦截后弹出的小悬浮窗包含：

| 元素 | 作用 |
| :--- | :--- |
| 顶部标签 | 显示来源 App、是否内置网页 / Custom Tab、双开用户 |
| 链接栏 | 点击可编辑链接 |
| 复制 / 清理 | 复制到剪贴板；去除常见追踪参数 |
| 图标网格 | 已开启显示的浏览器，点击即用该浏览器打开 |
| 记住此域名 | 勾选后再点浏览器，会自动生成该域名的直达规则 |
| 放行（按原方式） | 完全按原本的方式放行，不改目标浏览器 |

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

**第四步：确认状态。** 打开模块 App，主页状态卡片显示绿色「模块已激活」，且目标进程里出现 `system`，即注入成功。

> ⚠️ 每次改动 Hook 相关代码后，都需要重新安装并重启手机才会生效；只改界面或开关配置则不需要重启。

## 规则优先级

拦截判定按以下顺序执行，命中即停止：

1. 总开关关闭，或不是 `http` / `https` 链接：原样放行
2. 本模块自身派发的跳转、浏览器内部自跳：放行，用于防死循环
3. 内置网页开关关闭，或目标是普通 App（App Links，如 B 站、淘宝）：放行
4. Custom Tabs 开关关闭时的 Custom Tabs 跳转：放行
5. 小米传送门专属策略：按配置直达、放行或弹窗
6. 来源 App 规则：直达、询问或放行
7. 域名规则：精确域名优先于通配符
8. 以上都没命中：默认弹出选择悬浮窗

## 构建与测试

编译 Debug 包：

```
.\gradlew assembleDebug
```

安装到已连接设备：

```
.\gradlew installDebug
```

运行纯逻辑单元测试（拦截判定、规则编解码、排序、放行令牌）：

```
.\gradlew testDebugUnitTest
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
- 微信等 App 的私有内置网页只能通过「按原方式放行」回到原界面，无法由模块直接指定浏览器打开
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
