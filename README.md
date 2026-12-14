# Toki

<img src="https://raw.githubusercontent.com/H811566880/tok/main/docs/assets/toki.svg" align="right" width="96" height="96" alt="Toki icon">

Toki is an LSPosed module for the official TikTok Android app. Customize your feed, playback controls, page layout and media downloads.

[![Build](https://github.com/H811566880/tok/actions/workflows/build.yml/badge.svg)](https://github.com/H811566880/tok/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](https://github.com/H811566880/tok/blob/main/LICENSE)
[![Android 9+](https://img.shields.io/badge/Android-9%2B-3DDC84.svg)](#dependencies)

**English** · [简体中文](README.zh-CN.md)

[Releases](https://github.com/H811566880/tok/releases) · [Builds](https://github.com/H811566880/tok/actions/workflows/build.yml) · [Changelog](CHANGELOG.md) · [Issues](https://github.com/H811566880/tok/issues)

[H811566880/tok](https://github.com/H811566880/tok) is a fork of [MeiYongAI/Toki](https://github.com/MeiYongAI/Toki). This guide describes the source and settings on `main`. Availability depends on the exact TikTok build and which features Toki can adapt to it.

> **Toki 1.1 (versionCode 62)** continues to use the public AOSP test certificate. Anyone can sign with this key. Download prebuilt APKs only from this repository and compare the file’s SHA-256 checksum with the value in the corresponding release or build log before installing.

> **AI-generated project.** This module is developed with AI-generated code and
> may contain errors. Review changes and test carefully before relying on it.
>
> **Hide My Applist (HMA):** Do not hide Toki from TikTok. Toki does not provide
> HMA compatibility support. See [Troubleshooting](#troubleshooting).

## Table of contents

- [Install](#install)
- [Usage](#usage)
- [Features](#features)
- [Troubleshooting](#troubleshooting)
- [Development](#development)
- [Contributing](#contributing)
- [Support](#support)
- [Disclaimer](#disclaimer)
- [License](#license)

## Install

### Dependencies

- Android 9 (API 28) or newer with a working LSPosed installation supporting **libxposed API 102**.
- Select the official TikTok package `com.zhiliaoapp.musically` or `com.ss.android.ugc.trill` in the module scope. Modified clients such as TikTok Central are unsupported.

### TikTok Android APK

- [Download the latest TikTok 48.2.4 Android APK from APKPure](https://apkpure.com/cn/tiktok-app/com.zhiliaoapp.musically/download) — third-party source. Check the package, version and build fingerprint; this project does not operate or endorse the download service. 48.2.4 passed the pinned DEX checks. Device testing is pending.

| TikTok version | What to expect |
| --- | --- |
| **48.2.4** | [Cloud regression](https://github.com/H811566880/tok/actions/runs/49399021939) passed for the symbol catalog, clock, settings and grid gestures. Device testing is pending. |
| **48.2.3** | Matching builds offer a Toki entry in TikTok settings and grid gestures. Enhanced auto scroll tries to start scrolling automatically when enabled. |
| **48.1.3, 48.0.4, 48.0.2** | Earlier versions listed on Home. Use the Toki app to configure them. The embedded entry and grid gestures are unavailable. After enabling enhanced auto scroll, also long-press a video and enable Auto scroll in TikTok. |

Builds with the same version number can have different code fingerprints. The clock, settings and grid gesture checks cover pinned builds of 48.0.2, 48.0.4, 48.1.3, 48.2.1, 48.2.3 and 48.2.4. Check **Home → Feature status** for individual features.

### Enable the module

1. Check [this fork’s releases](https://github.com/H811566880/tok/releases) for an APK or [build and sign one](#development). Export your settings before switching signing keys.
2. Install Toki, enable it in LSPosed and select your TikTok package in the module scope.
3. Open Toki, check activation on Home and enable the options you want under Features.
4. Force-stop and reopen TikTok. Bundled or cached results can skip method discovery. If a discovery dialog appears, wait for success, dismiss it, then force-stop and reopen TikTok again.

## Usage

- Restart TikTok when prompted by Feature status. The toolbar restart button requires root access. You can also force-stop TikTok from Android’s app info page and reopen it.
- Feature status distinguishes your requested settings from those applied in the current session. New features and changes to region, speed or display may require a restart. Some active filters and clean-mode options can update immediately.
- Export a backup from Home. Confirming an import replaces your current feature settings. If you hide the launcher icon, open Toki from LSPosed.

## Features

| Area | Options |
| --- | --- |
| Region and device | Simulate region and SIM information within TikTok. Set language, time zone and GPS coordinates individually or follow the region preset. |
| Feed | Filter ads across video lists, including creator profiles. On For You, filter LIVE, photos, AI-labeled posts, suggested topics and creators. Filter by keyword, author, views, likes or duration and block offline video insertion on poor connections. |
| Playback | Remember speed, edit the speed menu, hide controls during playback, enhance auto scroll, enable background audio and set long-video alerts. Center videos or use fullscreen and hide the status and system navigation bars. |
| Progress | Keep the progress bar visible even on short videos. Show elapsed and total time, adjust text color, size, position and opacity, and set bar opacity separately. |
| Grid gestures (check feature status) | Save separate long-press and double-tap actions per cell in 2×2 and 3×3 grids. Keep or disable the default action, play/pause, skip forward/back, toggle clear mode, open comments, favorite/unfavorite, share, download media or open Toki settings. |
| Creators and posts | Show creator flags and country codes, publication time and region. Preview custom colors, rainbow text and opacity. Show full numbers for likes, comments, favorites and shares on the right. |
| Layout | Hide individual top, bottom and video-page controls and adjust top, bottom, left and right opacity. Options include tabs, interaction buttons, creator and caption text, music, effects, search suggestions, rewards, events, product and ad cards, photo hints, quick messages, surveys, banners and the stop auto-scroll button. |
| Downloads and audio | Prefer watermark-free video sources when saving from the long-press or share menu. Choose separate video and image folders under `Movies`, `Pictures` or `DCIM`. Try to restore restricted audio. |
| Captions, comments and messages | Show captions and translation in the long-press menu, translate comments in one tap and copy plain original or translated comment text. Automatically translate a whole chat or only incoming messages. |
| Management | Material 3 interface with system language or 57 language choices, activation and version details, feature diagnostics, settings import/export, launcher icon visibility and quick restart. |

This branch has removed streak maintenance and its message-sending features. Upgrades ignore the old switch. Direct message translation remains available separately.

## Troubleshooting

### How to apply method-discovery results

After discovery succeeds, dismiss the completion message, force-stop TikTok
and open it again to apply the saved results. If discovery fails, check Toki's
feature diagnostics and [report the problem](#contributing).

### TikTok crashes before the discovery dialog appears

If you use Hide My Applist (HMA), check whether it hides Toki
(`io.github.meiyongai.toki`) from TikTok. Logs from the previous implementation
confirmed a startup crash when the discovery dialog could not find the hidden
module package. The current source changes the resource-loading path, but the
affected devices and HMA configuration have not been verified with that change.

Remove Toki from the apps hidden from TikTok, or disable HMA's hiding rules for
TikTok, then force-stop TikTok and reopen it. **Toki does not provide HMA
compatibility support. Do not hide Toki from TikTok while using the module.**

If the crash persists, include your HMA version and the LSPosed and crash logs
from the same launch with your [bug report](#contributing).

### A setting has no effect

Check that Toki is enabled, the correct TikTok package is selected in LSPosed
and the relevant feature is enabled in Toki. Follow any restart instruction on
the feature status page. If adaptation fails, include the TikTok version and
download source in your report.

## Development

This fork uses [its own build workflow](.github/workflows/build.yml). The [upstream module catalog](https://github.com/Xposed-Modules-Repo/io.github.meiyongai.toki) and [release synchronization guide](docs/releasing.md) describe the original project’s distribution process.

### Environment

| Component | Version or requirement |
| --- | --- |
| IDE | Android Studio, or Android SDK command-line tools |
| Gradle runtime | JDK 21; Java source/target level is 17 |
| Android SDK | Platform 37 (`platforms;android-37.0`), Build Tools 37.0.0 |
| Build plugins | Android Gradle Plugin 9.4.0; Kotlin Compose plugin 2.2.10 |
| Gradle | 9.7.1, provided by the wrapper |
| App SDK levels | `compileSdk = 37`, `targetSdk = 35`, `minSdk = 28` |

Dependencies are resolved from Google Maven and Maven Central; Gradle plugins
also use the Gradle Plugin Portal. Set `JAVA_HOME` or Android Studio's Gradle
JDK to JDK 21, and configure the SDK through `ANDROID_HOME` or a local
`local.properties` file. Machine-specific paths stay outside version control.

### Build and test

Clone the repository and install the SDK packages used by CI:

```bash
git clone https://github.com/H811566880/tok.git
cd tok
sdkmanager "platforms;android-37.0" "build-tools;37.0.0"
```

Build a debug APK and run the same verification tasks as
[CI](https://github.com/H811566880/tok/blob/main/.github/workflows/build.yml):

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

In Windows PowerShell, use:

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

For release-specific lint checks, run `:app:lintRelease` with the wrapper.
Release builds enable R8 and resource shrinking.

| Build | APK output |
| --- | --- |
| Debug | `app/build/outputs/apk/debug/app-debug.apk` |
| Release without signing configuration | `app/build/outputs/apk/release/app-release-unsigned.apk` |
| Release with signing configuration | `app/build/outputs/apk/release/app-release.apk` |

### Sign a release

Copy [keystore.properties.example](https://github.com/H811566880/tok/blob/main/keystore/keystore.properties.example) to
`keystore/keystore.properties`, then supply your own keystore path, alias and
credentials. Keystore paths are relative to the repository root. Without this
file, the release APK is unsigned and must be signed before installation.

Keep your keystore and `keystore/keystore.properties` private and backed up.
Updates to the same installed app require the same signing key. This fork’s CI uses a public AOSP test key. The certificate cannot authenticate the publisher. Check where the APK came from and use a private signing key for distribution.

### Source layout and adaptation

| Path | Purpose |
| --- | --- |
| `app/src/main/java/io/github/meiyongai/toki/` | Module entry point, hooks, configuration and Compose UI |
| `app/src/main/res/` | Android resources and translations |
| `app/src/main/resources/META-INF/xposed/` | Xposed module entry, API requirements and scope |
| `app/src/main/resources/toki-host-rules.tsv` | Host-code fingerprint rules |
| `app/src/test/java/io/github/meiyongai/toki/` | Unit and resource/layout tests |

<details>
<summary>Feature installation and method-discovery behavior</summary>

Toki selects features at startup and discovers methods as needed. Region, language, time zone, GPS, download paths, status bar and duration alerts do not require symbol scanning. Watermark-free downloads require adaptation of media source selection. Saving a region preset does not enable region simulation.

Toki selects rules by host DEX fingerprint and checks the required classes and methods. Some features require a specific fingerprint. Check Feature status for adaptation failures.

</details>

## Contributing

Use [GitHub Issues](https://github.com/H811566880/tok/issues) for bug
reports and feature requests, or join the [upstream Telegram group](https://t.me/toki_lsposed)
for questions and discussion.

For a bug report, include:

- Toki and TikTok versions, plus the TikTok download source.
- Android version, device model and LSPosed version.
- Reproduction steps, relevant settings, and expected/actual behavior.
- Whether method discovery completed, feature status and relevant LSPosed logs.
  For crashes, include crash logs from the same launch.

Remove personal information before sharing logs or screenshots. Follow the
issue templates; do not upload TikTok APKs or decompiled host code.

Pull requests are welcome. Describe the problem, resulting behavior and how
you verified the change. Run unit tests and lint before submitting, update
both README translations when changing documented behavior, and keep generated
build files, local SDK paths and signing credentials out of commits.

## Support

If Toki is useful to you, you can support upstream author MeiYongAI through
[Ko-fi](https://ko-fi.com/meiyongai) or
[Alipay](https://github.com/H811566880/tok/blob/main/app/src/main/res/drawable-nodpi/alipay.jpg). These options are also
available in Toki under **Support Toki**. Donations are optional.

<details>
<summary>USDT · TRC20 / Tron</summary>

`TXoTeZLpbQdn4wZF51858bC3zCwS822HbB`

Use the TRC20 (Tron) network only. Verify the address and network before sending.

</details>

## Disclaimer

Toki is an independent project, not affiliated with or endorsed by TikTok or
ByteDance. It modifies app behavior and is provided **as is**, without warranties
of compatibility, reliability or account safety. Use it at your own risk and
follow applicable laws and platform terms. Respect creators' rights; download
or reuse content only with permission.

## License

Copyright © 2026 MeiYongAI. Licensed under the [MIT License](https://github.com/H811566880/tok/blob/main/LICENSE).
Dependency credits and licenses are listed in
[Third-party notices](https://github.com/H811566880/tok/blob/main/THIRD_PARTY_NOTICES.md).
