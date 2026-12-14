# Toki 1.1 · versionCode 62

## 简体中文

本版移除**自动续火花**，保留私信自动翻译及其他功能。

### 兼容性与升级

- 需要 Android 9 及以上、支持 libxposed API 102 的 LSPosed 和官方 TikTok。在作用域中勾选已安装的 `com.zhiliaoapp.musically` 或 `com.ss.android.ugc.trill`。
- 首页列出 **48.2.3、48.1.3、48.0.4、48.0.2**，适配以 APKPure 构建为准。同版本不同渠道的代码可能不同。48.2.1 有部分适配规则，未列入首页支持清单。
- **仅当 TikTok Global 48.2.3 的构建指纹匹配时**，才能从 TikTok 设置打开 Toki、使用分区手势，或仅打开模块开关就启动自动滚动。旧版还需在视频长按菜单中开启「自动滚动」。
- 升级或首次启用功能后，请强行停止并重新打开 TikTok。若出现方法查找提示，等查找成功后再重启一次。可在「功能状态」查看实际生效情况。

### 保留功能

- **分区手势**　四宫格和九宫格分别保存每格的长按、双击操作。可选播放或暂停、上一个或下一个视频、评论、收藏、分享、清屏、模块设置、下载媒体、使用默认手势或禁用。
- **播放与进度**　记忆倍速、自定义倍速菜单（0.1–3×）、自动滚动、长视频提醒、后台音频和播放时清屏。可常显进度条、清屏时保留进度条，并调整进度条透明度及已播时间／总时长的颜色、大小、位置和透明度。
- **显示与布局**　调整 TikTok DPI（75%–125%），选择居中或全屏沉浸显示，隐藏状态栏或沉浸模式下的底部手势条。可按区域调整透明度，逐项隐藏顶部和底部导航、侧边按钮、文案、特效推广标签、搜索建议、商品卡片及底部横幅等。
- **发布信息与互动**　显示作者地区、发布时间和地区信息，可预览文字颜色、彩虹效果与透明度。点赞、评论、收藏和分享可显示完整数字。
- **媒体与翻译**　从长按或分享菜单保存无水印视频，分别设置视频和图片目录。手势下载面板可选无水印视频、配乐、原声、单图或整组图片，取决于作品权限和可用资源。保留受限音乐播放、纯文本复制评论、视频与评论翻译，以及全会话或仅接收消息的私信自动翻译。
- **信息流过滤**　过滤广告、直播、图文、TikTok 标记的 AI 内容、推荐话题和推荐作者，阻止弱网时插入预加载视频。可按播放量、点赞数、时长范围或文案、标签、作者关键词筛选。
- **地区与管理**　使用预设或自定义 SIM 地区与运营商，语言、时区和 GPS 可跟随地区或独立设置。支持界面语言切换、配置导入导出、隐藏桌面图标、查看激活状态和快速重启 TikTok（需 root）。

<!-- 验证结果 -->

## English

This release removes **automatic Streak renewal**. Automatic DM translation and the other features remain available.

### Compatibility and upgrade

- Requires Android 9 or later, LSPosed with libxposed API 102, and the official TikTok app. Select the installed package in the module scope, either `com.zhiliaoapp.musically` or `com.ss.android.ugc.trill`.
- Toki lists **48.2.3, 48.1.3, 48.0.4 and 48.0.2** on its home screen. Compatibility targets APKPure builds. Other channels may ship different code under the same version number. Some rules cover 48.2.1, which is outside the listed versions.
- **Only a matching TikTok Global 48.2.3 build** supports the Toki shortcut in TikTok settings, grid gestures and starting auto scroll directly from the module switch. On earlier versions, also enable **Auto scroll** in the video’s long-press menu.
- After upgrading or enabling a feature for the first time, force-stop and reopen TikTok. If a method scan appears, restart TikTok again after it succeeds. Check Feature status to see which settings took effect.

### Retained features

- **Grid gestures** — The 2×2 and 3×3 grids save separate long-press and double-tap actions for each cell. Choose play/pause, previous or next video, comments, favorite, share, clear mode, module settings, media downloads, TikTok’s default action or no action.
- **Playback and progress** — Remember playback speed, customize the speed menu (0.1–3×), auto-scroll, set long-video alerts, play background audio and hide controls during playback. Keep the progress bar visible even in clear mode, adjust its opacity and style the elapsed/total time with color, size, position and opacity controls.
- **Display and layout** — Scale TikTok DPI (75%–125%), choose centered or fullscreen immersive playback, hide the status bar or hide the gesture bar in immersive mode. Adjust opacity by area and selectively hide navigation tabs, side buttons, captions, effect promotions, search suggestions, product cards and bottom banners.
- **Post details and counts** — Show creator region, publication time and region details. Preview text colors, rainbow effects and opacity. Display full counts for likes, comments, favorites and shares.
- **Media and translation** — Save watermark-free videos from the long-press or share menu and choose separate video and photo folders. The gesture download panel offers watermark-free video, soundtrack, original sound, individual photos or a whole gallery, depending on post permissions and available media. Other options include restricted music playback, plain-text comment copying, video and comment translation, and automatic translation of entire chats or incoming messages only.
- **Feed filters** — Hide ads, LIVE streams, photo posts, TikTok-labeled AI content, suggested topics and creators. Prevent preloaded videos from appearing on poor connections. Filter by view count, likes, duration or keywords in captions, tags and creator names.
- **Region and management** — Choose preset or custom SIM regions and carriers. Language, time zone and GPS can follow the region or use independent values. Switch interface languages, import or export settings, hide the launcher icon, check activation and restart TikTok with one tap (requires root).

<!-- Verification results -->
