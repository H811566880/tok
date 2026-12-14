# Toki

<img src="https://raw.githubusercontent.com/H811566880/tok/main/docs/assets/toki.svg" align="right" width="96" height="96" alt="Toki 图标">

Toki 是一个面向 Android 官方版 TikTok 的 LSPosed 模块，可自定义推荐内容、播放操作、页面布局和媒体保存方式。

[![构建](https://github.com/H811566880/tok/actions/workflows/build.yml/badge.svg)](https://github.com/H811566880/tok/actions/workflows/build.yml)
[![许可证：MIT](https://img.shields.io/badge/License-MIT-blue.svg)](https://github.com/H811566880/tok/blob/main/LICENSE)
[![Android 9+](https://img.shields.io/badge/Android-9%2B-3DDC84.svg)](#使用条件)

[English](README.md) · **简体中文**

[本仓库发布页](https://github.com/H811566880/tok/releases) · [构建记录](https://github.com/H811566880/tok/actions/workflows/build.yml) · [更新日志](CHANGELOG.md) · [问题反馈](https://github.com/H811566880/tok/issues)

[H811566880/tok](https://github.com/H811566880/tok) 基于 [MeiYongAI/Toki](https://github.com/MeiYongAI/Toki) 开发。以下说明对应 `main` 分支的源码和界面，功能可用性取决于具体的 TikTok 构建与模块适配结果。

> **Toki 1.1（versionCode 62）** 沿用公开的 AOSP 测试证书，任何人都可以使用对应密钥签名。请只从本仓库下载预编译 APK，安装前将文件的 SHA-256 校验和与对应发布页或构建日志中的值逐一核对。

> **AI 生成声明：** 本模块使用 AI 生成的代码进行开发，可能存在错误。
> 请在使用前了解变更并充分测试，不要将其视为可靠性保证。
>
> **隐藏应用列表（HMA）：** 请勿向 TikTok 隐藏 Toki。Toki 不提供 HMA 兼容性支持，
> 详情见[常见问题](#常见问题)。

## 目录

- [安装](#安装)
- [使用](#使用)
- [主要功能](#主要功能)
- [常见问题](#常见问题)
- [开发](#开发)
- [参与贡献](#参与贡献)
- [支持开发](#支持开发)
- [免责声明](#免责声明)
- [许可证](#许可证)

## 安装

### 使用条件

- Android 9（API 28）及以上，已安装支持 **libxposed API 102** 的 LSPosed。
- 作用域选择官方 TikTok 包 `com.zhiliaoapp.musically` 或 `com.ss.android.ugc.trill`。不支持 TikTok Central 等第三方修改版。

### TikTok 安卓 APK

- [从 APKPure 下载 TikTok 48.2.4 安卓版最新版本 APK](https://apkpure.com/cn/tiktok-app/com.zhiliaoapp.musically/download) —— 第三方下载渠道。下载后请核对包名、版本号和构建指纹；本项目不运营也不背书该下载服务。48.2.4 已通过指定样本的 DEX 检查，待真机验收。

| TikTok 版本 | 功能差异 |
| --- | --- |
| **48.2.4** | 符号目录、进度时间、设置入口和宫格手势已通过[云端回归](https://github.com/H811566880/tok/actions/runs/49399021939)，待真机验收。 |
| **48.2.3** | 匹配目标构建指纹后，可从 TikTok 设置进入 Toki，使用宫格手势。开启「自动连播增强」后，模块会尝试自动启动连播。 |
| **48.1.3、48.0.4、48.0.2** | 首页列出的较早版本。请从 Toki 应用配置，不提供上述内嵌入口和宫格手势。开启连播增强后，还需长按视频，在 TikTok 菜单中打开自动连播。 |

同版本号的不同渠道包也可能有不同的代码指纹。进度时间、设置入口和宫格手势检查覆盖 48.0.2、48.0.4、48.1.3、48.2.1、48.2.3 和 48.2.4 的指定样本。具体功能请查看「首页 → 功能状态」。

### 启用模块

1. 查看[本仓库发布页](https://github.com/H811566880/tok/releases)是否有可用 APK，或按[开发说明](#开发)自行构建并签名。切换签名之前先导出配置。
2. 安装 Toki，在 LSPosed 中启用模块并勾选已安装的 TikTok。
3. 打开 Toki，检查首页激活状态，再到「功能」打开所需开关。
4. 强行停止并重新打开 TikTok。若能使用内置或缓存的适配结果，可能无需查找。若出现方法查找窗口，等待成功后关闭提示，再次强行停止并重新打开 TikTok。

## 使用

- 修改设置后按「功能状态」提示重启 TikTok。顶部的快捷重启需要 Root 授权，无法使用时可在系统应用信息页手动强行停止后重新打开。
- 功能状态区分已请求的配置与当前会话的实际状态。首次开启功能或更改地区、倍速、视频显示设置后可能需要重启。部分已加载的过滤和清屏设置可以即时更新。
- 在首页导出配置作为备份。确认导入后会覆盖现有功能配置。隐藏 Toki 桌面图标后，可从 LSPosed 打开模块。

## 主要功能

| 分类 | 可用设置 |
| --- | --- |
| 地区与设备 | 在 TikTok 内模拟地区和 SIM 卡。语言、时区和 GPS 坐标可分别跟随地区预设或自定义。 |
| 信息流 | 跨视频列表过滤广告，包含作者主页。在推荐页过滤直播、图文、AI 标记内容、话题和创作者推荐卡片，按关键词、作者、播放量、点赞量或时长筛选，阻止弱网时插入离线视频。 |
| 播放 | 记忆倍速、编辑倍速菜单、播放时自动清屏、增强连播、后台音频、长视频时长提醒。可选择居中或全屏显示，隐藏状态栏及系统导航条。 |
| 播放进度 | 短视频也可常显进度条。显示已播放时间和总时长，调整时间文字的颜色、大小、位置与透明度，单独设置进度条透明度。 |
| 宫格手势（请查看功能状态） | 四宫格和九宫格分别保存每格的长按、双击操作。可保留默认行为、禁用、播放或暂停、切换上下一条、开关清屏、打开评论、收藏或取消收藏、分享、下载媒体或打开模块设置。 |
| 作者与作品 | 显示作者地区旗帜及国家代码、发布时间与地区。支持颜色、彩虹文字、透明度和预览。右侧点赞、评论、收藏、分享计数可显示完整数字。 |
| 页面布局 | 分别隐藏顶栏、底栏和视频页控件，调整顶部、底部、左侧和右侧透明度。可隐藏导航标签、互动按钮、作者和文案、音乐、特效标签、搜索推荐、奖励、活动、商品广告卡、图文提示、快捷消息、调查、底部横幅及停止连播按钮等。 |
| 下载与音频 | 从长按或分享菜单保存时优先使用无水印视频源。视频和图片可分别指定 `Movies`、`Pictures` 或 `DCIM` 下的目录。可尝试恢复受限音频。 |
| 字幕、评论与私信 | 在长按菜单显示字幕和翻译入口，一键翻译评论，复制评论原文或译文的纯文本。私信可自动翻译整段对话或仅翻译收到的消息。 |
| 模块管理 | Material 3 界面，支持跟随系统或选择 57 种界面语言，提供激活与版本信息、功能诊断、配置导入导出、桌面图标管理和快捷重启。 |

当前分支已移除续火花和相关发信功能，升级后会忽略旧开关。私信翻译仍可单独设置。

## 常见问题

### 方法查找完成后如何生效

查找成功后，点击「知道了」关闭提示，再手动强行停止 TikTok 并重新打开，以应用保存的结果。
如果方法查找失败，请在 Toki 查看功能诊断并[反馈问题](#参与贡献)。

### 扫描窗口出现前 TikTok 就闪退

如果使用了隐藏应用列表（HMA），请检查是否向 TikTok 隐藏了 Toki
（`io.github.meiyongai.toki`）。已有旧实现的用户日志确认，隐藏 Toki 后，
扫描窗口初始化时查询不到模块包并引发闪退。当前源码已修改相关资源加载路径，
但受影响设备及其 HMA 配置尚未完成实机验证。

请取消对 TikTok 隐藏 Toki 的规则，或停用 TikTok 的 HMA 隐藏规则，
然后强行停止 TikTok 并重新打开。**Toki 不提供 HMA 兼容性支持，
使用时请勿向 TikTok 隐藏 Toki。**

如果仍然闪退，请在[错误报告](#参与贡献)中补充 HMA 版本，
并附上同一次启动的 LSPosed 日志和崩溃日志。

### 修改设置后没有效果

检查 Toki 是否已启用、LSPosed 作用域是否勾选了正确的 TikTok 包，
以及 Toki 中对应功能是否开启。按功能状态页提示重启；
如果适配失败，反馈时请注明 TikTok 版本和下载渠道。

## 开发

本分支使用[本仓库构建工作流](.github/workflows/build.yml)。[上游模块目录](https://github.com/Xposed-Modules-Repo/io.github.meiyongai.toki)和[上游发布同步说明](docs/releasing.md)属于原项目的分发流程。

### 开发环境

| 组件 | 版本或要求 |
| --- | --- |
| IDE | Android Studio，或 Android SDK 命令行工具 |
| Gradle 运行环境 | JDK 21；Java 源码与目标级别为 17 |
| Android SDK | Platform 37（`platforms;android-37.0`）、Build Tools 37.0.0 |
| 构建插件 | Android Gradle Plugin 9.4.0；Kotlin Compose 插件 2.2.10 |
| Gradle | 9.7.1，项目已提供 Wrapper |
| 应用 SDK 级别 | `compileSdk = 37`、`targetSdk = 35`、`minSdk = 28` |

依赖从 Google Maven 和 Maven Central 获取，Gradle 插件还使用 Gradle Plugin Portal。
在本机将 `JAVA_HOME` 或 Android Studio 的 Gradle JDK 设置为 JDK 21，
通过 `ANDROID_HOME` 或本地 `local.properties` 指定 SDK。仓库不保存特定电脑的路径。

### 构建与测试

克隆仓库，并安装 CI 使用的 SDK 组件：

```bash
git clone https://github.com/H811566880/tok.git
cd tok
sdkmanager "platforms;android-37.0" "build-tools;37.0.0"
```

构建 Debug APK，并运行与 [CI](https://github.com/H811566880/tok/blob/main/.github/workflows/build.yml) 一致的检查任务：

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

Windows PowerShell 使用：

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

如需检查 Release 变体，用 Wrapper 运行 `:app:lintRelease`。
Release 构建启用 R8 和资源压缩。

| 构建类型 | APK 输出路径 |
| --- | --- |
| Debug | `app/build/outputs/apk/debug/app-debug.apk` |
| 未配置签名的 Release | `app/build/outputs/apk/release/app-release-unsigned.apk` |
| 已配置签名的 Release | `app/build/outputs/apk/release/app-release.apk` |

### Release 签名

将 [keystore.properties.example](https://github.com/H811566880/tok/blob/main/keystore/keystore.properties.example) 复制为
`keystore/keystore.properties`，填写自己的密钥路径、别名和凭据。
密钥路径相对于仓库根目录；没有该配置文件时，Release APK 不签名，签名后才能安装。

请私下备份并保护自己的密钥和 `keystore/keystore.properties`。
覆盖更新要求签名一致。本仓库 CI 使用公开的 AOSP 测试密钥，无法凭该证书确认发布者身份。请核对下载来源，正式分发请使用自己的私有签名密钥。

### 源码结构与适配机制

| 路径 | 用途 |
| --- | --- |
| `app/src/main/java/io/github/meiyongai/toki/` | 模块入口、Hook、配置与 Compose 界面 |
| `app/src/main/res/` | Android 资源与翻译 |
| `app/src/main/resources/META-INF/xposed/` | Xposed 模块入口、API 要求与作用域 |
| `app/src/main/resources/toki-host-rules.tsv` | 宿主代码指纹规则 |
| `app/src/test/java/io/github/meiyongai/toki/` | 单元测试及资源、布局测试 |

<details>
<summary>功能安装与方法查找行为</summary>

Toki 按启动配置选择功能，按需查找方法。地区、语言、时区、GPS、下载路径、状态栏和时长提醒不依赖符号扫描。无水印下载需要适配媒体选源方法。保存地区预设不会自动开启地区模拟。

模块按宿主 DEX 指纹选择适配规则，再检查所需类与方法。部分功能只为特定指纹启用，匹配失败时请查看功能状态。

</details>

## 参与贡献

请通过 [GitHub Issues](https://github.com/H811566880/tok/issues)
提交错误报告和功能建议，也可以加入[上游 Telegram 群组](https://t.me/toki_lsposed)交流。

反馈问题时，请提供：

- Toki 与 TikTok 版本，以及 TikTok 下载渠道。
- Android 版本、设备型号和 LSPosed 版本。
- 复现步骤、相关设置、预期结果与实际结果。
- 方法查找是否完成、功能状态及相关 LSPosed 日志；闪退时提供同一次启动的崩溃日志。

分享日志或截图前请移除个人信息，按 Issue 模板填写，不上传 TikTok APK 或宿主反编译源码。

欢迎提交 Pull Request。请说明要解决的问题、修改后的行为和验证方式。
提交前运行单元测试和 Lint；涉及文档所述行为时同步更新中英文 README，
不要提交构建产物、本机 SDK 路径或签名凭据。

## 支持开发

如果希望支持上游作者 MeiYongAI，可以通过 [Ko-fi](https://ko-fi.com/meiyongai)
或[支付宝](https://github.com/H811566880/tok/blob/main/app/src/main/res/drawable-nodpi/alipay.jpg)支持开发，
也可在 Toki 首页的「支持开发」中找到赞助入口。赞助完全自愿。

<details>
<summary>USDT · TRC20 / Tron</summary>

`TXoTeZLpbQdn4wZF51858bC3zCwS822HbB`

仅使用 TRC20（Tron）网络，转账前请核对地址与网络。

</details>

## 免责声明

Toki 是独立项目，与 TikTok 或字节跳动不存在隶属或背书关系。
本模块会修改应用行为，按现状提供，不保证兼容性、稳定性或账号安全。
使用风险由用户自行承担，请遵守适用法律及平台条款。
尊重创作者权益，仅在获得许可后下载或再利用内容。

## 许可证

Copyright © 2026 MeiYongAI。本项目采用 [MIT 许可证](https://github.com/H811566880/tok/blob/main/LICENSE)，
依赖许可与致谢见[第三方声明](https://github.com/H811566880/tok/blob/main/THIRD_PARTY_NOTICES.md)。
