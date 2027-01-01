<div align="center">

<img src="docs/images/logo.png" width="112" alt="红果 Mini logo">

# 红果 Mini

**轻量化的原生 Android 短剧客户端，播放链路可独立自动更新。**

基于 Kotlin、Jetpack Compose 与 Media3 构建。<br>
问题及需求反馈请提交 issue。

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](#源码构建) [![UI](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4)](#功能一览) [![License](https://img.shields.io/badge/License-GPL--3.0--only-blue)](LICENSE)

[界面预览](#界面预览) · [功能一览](#功能一览) · [上游项目](#上游项目) · [源码构建](#源码构建) · [许可证与致谢](#许可证与致谢)

</div>

## 项目简介

红果 Mini 是一个面向手机和平板的原生 Android 短剧客户端，支持 Android 8.0 / API 26 及以上。功能实现较为完整，覆盖找剧、追剧、播放、离线缓存、账号同步与更新维护等日常使用场景。它主要具备三个特点：

- **功能完整**：首页推荐、发现榜单、上新日历与预约、分类筛选与搜索、详情与剧评、横竖屏播放、弹幕评论、片单管理、账号同步、观看统计等功能均已具备。
- **平板适配**：为平板界面做了布局适配，支持横屏分栏、自适应多列与内容限宽。
- **播放链路热更新**：界面、播放器、片单、设置与更新由 Compose 客户端负责；账号、签名、取源、下载、预约、云端同步和播放链路由内置的 lvguo-core 提供。当上游接口、签名或取源策略变化时，应用可从官方 lvguo-core 更新通道下载单个 `liblvguo_core.so` 热更包，重启后即可生效，无需重新发布或安装新的 APK。热更包会校验版本、ABI、大小与 SHA-256，并在连续启动失败时自动回退到内置基线。

## 界面预览

### 手机界面预览

<table>
  <tr>
    <td colspan="2" align="center"><img src="docs/images/home.jpg" width="210" alt="首页"><br><sub>首页</sub></td>
    <td colspan="2" align="center"><img src="docs/images/binge.jpg" width="210" alt="刷剧页"><br><sub>刷剧</sub></td>
    <td colspan="2" align="center"><img src="docs/images/discover.jpg" width="210" alt="发现页"><br><sub>发现 · 榜单</sub></td>
  </tr>
  <tr>
    <td colspan="3" align="center"><img src="docs/images/detail-landscape.jpg" width="420" alt="横屏详情页"><br><sub>横屏详情 · 多季切换</sub></td>
    <td colspan="3" align="center"><img src="docs/images/calendar-landscape.jpg" width="420" alt="横屏上新日历"><br><sub>横屏上新日历</sub></td>
  </tr>
  <tr>
    <td colspan="6" align="center"><img src="docs/images/player-landscape.jpg" width="860" alt="横屏播放页"><br><sub>横屏播放 · 完整控制栏</sub></td>
  </tr>
</table>

### 平板界面预览

<table>
  <tr>
    <td colspan="3" align="center"><img src="docs/images/tablet-home.jpg" width="420" alt="平板首页"><br><sub>平板 · 首页</sub></td>
    <td colspan="3" align="center"><img src="docs/images/tablet-category-filter.jpg" width="420" alt="平板分类筛选页"><br><sub>平板 · 分类筛选（精选题材）</sub></td>
  </tr>
  <tr>
    <td colspan="3" align="center"><img src="docs/images/tablet-detail-reviews.jpg" width="420" alt="平板详情剧评"><br><sub>平板 · 详情与剧评</sub></td>
    <td colspan="3" align="center"><img src="docs/images/tablet-library.jpg" width="420" alt="平板片单概览"><br><sub>平板 · 片单概览</sub></td>
  </tr>
</table>

## 上游项目

红果 Mini 基于两个上游项目构建：

| 上游项目 | 作用 |
| --- | --- |
| [OOIUa/hongguo-android](https://github.com/OOIUa/hongguo-android) | Android 前端基线：Jetpack Compose 界面、播放器、片单、设置与更新 |
| [Amor5207/lvguo-core](https://github.com/Amor5207/lvguo-core) | 协议与媒体核心：账号、签名、取源、下载、预约、云端数据与 Core 热更新 |

如有 Android TV 需求，建议使用 [Amor5207/lvguo-core](https://github.com/Amor5207/lvguo-core)。

此外，部分协议与实现参考了 hongguo-web、hongguo-drama、hongguoTV 等上游项目，完整来源与许可证记录见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 功能一览

### 首页与刷剧

- 首页提供推荐、真人剧、漫剧频道，包含继续观看、榜单、搜索与观看历史入口。
- 推荐内容采用双列瀑布流卡片展示。
- 「刷剧」页以沉浸式视频流呈现，顶部可选体裁（全部、漫剧、真人剧、AI剧）和播放单（推荐、热榜、新剧），默认「全部 + 推荐」；支持上下滑动切换剧集、试看、连播、评论、选集与进入详情；顺向视频自动铺满，逆向视频跟随播放画幅与氛围背景设置。

### 发现、日历与预约

- 发现页展示漫剧、AI剧、真人剧榜单，支持下滑加载更多。
- 上新日历支持今日上新、近 7 天与近 14 天。
- 「即将上线」提供官方预约榜与我的预约，支持本机预约、取消预约与上线提醒。

### 分类筛选与搜索

- 分类筛选支持两种方式，并可随时切换：「精选题材」将原始分类重新排列组合成更易用的题材组合，降低多条件筛选成本；「精细主题/设定/背景」保留细粒度条件。同时支持漫剧、AI剧、真人剧及排序等筛选。
- 搜索支持联想、热门搜剧榜、最近搜索与结果列表。

### 详情与剧评

- 详情展示剧集简介、更新频率、连载状态、热度与收藏数据，支持追更、相关作品与按季归并的出品方作品；相关作品和出品方作品自动按季合并并去重。
- 支持多季切换与待上线季预约；详情页点击其它季只切换到该季详情，不会自动开始播放。
- 支持查看剧评、评分与回复，登录后可发表剧评；剧评评分使用四档徽章展示。
- 详情加载提供骨架占位与缓存预览，并精简了详情接口请求，缩短等待时间。

### 播放

- 支持竖屏与横屏播放、上划下一集、下划上一集，选集按 30 集分段；手动换集和自动连播均做防闪处理。
- 支持播放画幅设置：顺向与逆向视频可分别选择「完整画幅」或「优化裁切」；逆向优化裁切提供居中裁切与偏移。
- 支持氛围背景：仅对逆向视频留边区域启用，模糊内容跟随当前可见裁切画面，并支持开关控制。
- 支持 0.5×–3× 无级倍速、长按临时加速、手势控制、进度预览、亮度与音量调节、清屏播放。
- 支持自动连播、下一集与推荐预加载、画中画、后台播放、睡眠定时。
- 支持官方弹幕与弹幕设置、本集评论、DLNA 投屏。
- 支持离线缓存，可暂停、继续、重试、删除，并支持仅 Wi-Fi 与并发设置。

### 片单、账号与我的

- 片单包含概览、追更、收藏、历史，可调整频道顺序；收藏与历史合并展示本机与当前账号数据。
- 我的页包含继续观看、我的收藏、观看历史、我的预约、观看统计、下载管理、软件设置与关于。
- 支持扫码登录、手机号验证码登录与游客模式，可保存一个账号并随时切换。
- 云端历史、收藏、预约与观看进度自动同步；本机游客记录与账号数据相互隔离。
- 观看统计展示今日、本周、近 730 天观看时长、连续观看天数与近 16 周热力图。

### 外观、横屏与平板

- 支持浅色、深色与跟随系统外观，刷剧页始终保持深色。
- 支持主题色切换：默认绿色，可切换为红色；应用内图标、控件与播放器面板随主题色适配，Logo 固定为红果绿叶配色。
- 底栏支持液态玻璃与经典样式。
- 为平板界面做了适配，支持横屏分栏、自适应多列与内容限宽。
- 支持全场景横屏：横屏时自动切换为分栏布局与侧边导航，播放页提供独立的全屏控制层。

### 更新

- 应用内更新支持检查、下载与校验，提供直连与加速线路。
- Core 支持自动热更新，重启后生效，异常时自动回退。

## 技术架构

- 语言与界面：Kotlin、Jetpack Compose、Material 3。
- 播放：Android Media3 / ExoPlayer，支持渐进播放、缓存、画中画与后台音频；自定义画幅布局支持顺向/逆向裁切、偏移与留边氛围背景。
- 协议与媒体核心：预编译 `liblvguo_core.so`（Release 仅打包 `arm64-v8a`），通过 JNI 桥调用；Core 不参与 Gradle 编译，仓库不包含 Core 源码，基线版本见 `app/src/main/assets/core_version.txt`。
- 最低系统：Android 8.0 / API 26；编译与目标 SDK 36。
- 更新：应用更新走 GitHub Releases 与 `update.json`；Core 更新走官方 lvguo-core 更新通道，只下载单个动态库。
- 本机收藏、观看历史、追剧、预约、观看统计与播放偏好保存在应用私有目录；账号云端数据由 lvguo-core 同步。

## 源码构建

### 环境准备

- JDK 17 或 21。
- Android SDK Platform 36，通过 `ANDROID_HOME` 或本机 `local.properties` 中的 `sdk.dir` 指定 SDK 位置。
- 仓库已包含 Gradle Wrapper；首次构建需要联网下载 Gradle 与依赖。也可使用 Android Studio 打开项目。

```bash
git clone https://github.com/heyvye/hongguo-mini.git
cd hongguo-mini
```

Windows / PowerShell：

```powershell
.\gradlew.bat :app:assembleDebug
```

Linux / macOS：

```bash
chmod +x gradlew
./gradlew :app:assembleDebug
```

构建产物位于 `app/build/outputs/apk/debug/app-debug.apk`。Core 已随仓库提供预编译动态库，构建 App 不需要 Rust 工具链；如需替换 Core，更新 `app/src/main/jniLibs/<abi>/liblvguo_core.so` 与 `app/src/main/assets/core_version.txt` 即可。

> 覆盖安装需使用同一签名。卸载或清除应用数据会删除本机记录。

### 项目结构

```text
app/src/main/
├── java/                    # Compose 界面、账号、Core 调用与工具类
├── jniLibs/                 # 预编译 liblvguo_core.so
├── assets/core_version.txt  # 内置 Core 版本号
└── res/                     # 图标、主题与资源
scripts/                     # 发布准备与构建辅助脚本
docs/                        # 文档与图片
```

## 许可证与致谢

本应用按 **GPL-3.0-only** 分发。主要上游项目：

- [OOIUa/hongguo-android](https://github.com/OOIUa/hongguo-android)：Android 前端基线。
- [Amor5207/lvguo-core](https://github.com/Amor5207/lvguo-core)：协议与媒体核心；本项目通过 [heyvye/lvguo-core](https://github.com/heyvye/lvguo-core) 跟进。

其他协议与实现参考（hongguo-web、hongguo-drama、hongguoTV 等）及完整许可证文本见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 与 [LICENSE](LICENSE)。发布 APK 时应同时提供该版本对应的完整源码与构建文件。

## Star History

<a href="https://www.star-history.com/#heyvye/hongguo-mini&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=heyvye/hongguo-mini&type=Date&theme=dark" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=heyvye/hongguo-mini&type=Date" />
    <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=heyvye/hongguo-mini&type=Date" />
  </picture>
</a>
