<div align="center">

<img src="docs/images/logo.png" width="112" alt="红果 Mini logo">

# 红果 Mini

**轻量化的原生 Android 短剧客户端，播放链路可独立自动更新。**

基于 Kotlin、Jetpack Compose 与 Media3 构建。<br>
问题及需求反馈请提交 issue。

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](#源码构建) [![UI](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4)](#功能一览) [![License](https://img.shields.io/badge/License-GPL--3.0--only-blue)](LICENSE)

[界面预览](#界面预览) · [功能一览](#功能一览) · [两个上游项目](#两个上游项目) · [源码构建](#源码构建) · [许可证与致谢](#许可证与致谢)

</div>

## 项目简介

红果 Mini 是一个面向手机的原生 Android 短剧客户端，支持 Android 8.0 / API 26 及以上。它把 Android 前端与 lvguo-core 协议/媒体核心融合在一起：界面、播放器、片单、设置与更新由 Compose 客户端负责；账号、签名、取源、下载、预约、云端同步和播放链路全部由内置的 lvguo-core 提供。

**核心特点：无需更新软件主体，就能跟进播放链路修复。** 当上游播放接口、签名或取源策略变化时，应用只需从官方 lvguo-core 更新通道下载单个 `liblvguo_core.so` 热更包，重启后即可生效，不必重新发布或安装新的 APK。热更包会校验版本、ABI、大小与 SHA-256，并在连续启动失败时自动回退到内置基线。

当前源码版本为 **1.0.0**（versionCode 1），内置 Core 版本 **1.5.2**；Release 包面向手机提供 `arm64-v8a`，源码保留 `arm64-v8a` 与 `armeabi-v7a` 两种架构的 Core 库。

## 界面预览

<table>
  <tr>
    <td align="center"><img src="docs/images/home.jpg" width="230" alt="竖屏首页"><br><sub>竖屏首页</sub></td>
    <td align="center"><img src="docs/images/binge.jpg" width="230" alt="刷剧页"><br><sub>刷剧页</sub></td>
  </tr>
</table>

<table>
  <tr>
    <td align="center"><img src="docs/images/detail-landscape.jpg" width="420" alt="横屏多季详情页"><br><sub>横屏详情页 · 多季切换</sub></td>
    <td align="center"><img src="docs/images/calendar-landscape.jpg" width="420" alt="横屏上新日历"><br><sub>横屏上新日历</sub></td>
  </tr>
  <tr>
    <td colspan="2" align="center"><img src="docs/images/player-landscape.jpg" width="860" alt="横屏播放页（显示控制栏）"><br><sub>横屏播放页 · 完整控制栏</sub></td>
  </tr>
</table>

## 两个上游项目

红果 Mini 不是从零实现，而是融合了两个上游项目：

| 上游项目 | 作用 |
| --- | --- |
| [OOIUa/hongguo-android](https://github.com/OOIUa/hongguo-android) | Android 前端基线：Jetpack Compose 界面、播放器、片单、设置与更新 |
| [Amor5207/lvguo-core](https://github.com/Amor5207/lvguo-core) | 协议与媒体核心：账号、签名、取源、下载、预约、云端数据与 Core 热更新 |

此外，部分协议与实现参考了 hongguo-web、hongguo-drama、hongguoTV 等上游项目，完整来源与许可证记录见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 功能一览

### 首页与刷剧

- 统一内容卡片布局，推荐区使用双列瀑布流错位卡片。
- 首页频道：推荐（猜你想看）、真人剧、漫剧；支持继续观看、榜单、搜索与观看历史入口。
- 「刷剧」页为沉浸暗场视频流，上下滑动切换剧集，支持试看、连播、评论、选集与详情。
- 推荐流按频道记录近期曝光，只统计前台实际显示的卡片，减少重复推荐。

### 发现与榜单

- 发现页按漫剧、AI剧、真人剧切换榜单；前三名使用领奖台样式，第 4 名起在封面底部渐变上显示白色序号。
- 快捷入口：上新日历、分类筛选。
- 榜单卡片展示封面、剧名、集数与热度；支持下滑加载更多。

### 上新日历与预约

- 今日上新、近 7 天、近 14 天；默认体裁为漫剧。
- 首推卡片复用分类卡片样式，封面左上角显示「近期首推」角标。
- 「即将上线」提供官方预约榜与我的预约；「我的预约」的待上线和已上线卡片统一复用预约榜卡片样式，待上线卡片在信息位显示「1月15日」这样的纯日期，卡片按钮统一为「取消预约」，不显示播放键；支持本机预约、取消预约与上线提醒。

### 分类筛选与搜索

- 分类筛选页支持漫剧 / AI剧 / 真人剧，以及题材、排序等筛选条件（选项由 core 下发）；卡片固定高度，标题 2 行时简介 1 行，播放按钮与搜索页一致。
- 搜索联想、热门搜剧榜、最近搜索与结果列表；搜索结果卡片保持独立样式，不强行与分类筛选页统一。

### 详情与剧评

- 剧集信息、更新频率、更新至 X 集、连载状态；连载剧追剧行显示「连载中 · 更新频率」。
- 剧评使用真实用户头像，日期与赞数在用户名下，评分圆在右侧与头像对齐，正文在头像下方顶左。
- 相关作品、多季切换与待上线季预约。

### 播放

- 竖屏 / 横屏播放，上划下一集、下划上一集，选集面板按 30 集分段。
- 0.5×–3× 无级倍速，长按临时 2× 加速，长按下滑锁定倍速。
- 双击暂停 / 继续，竖屏长按横滑预览进度，横屏可配置手势；底部进度条拖动时画面实时更新。
- 画面比例（原始比例 / 等比铺满 / 拉伸填充）、亮度与音量调节、清屏播放。
- 自动连播、下一集预加载、推荐预加载、画中画、后台播放（息屏听剧）、睡眠定时。
- 官方弹幕与弹幕设置（屏占比、字号、不透明度、文字效果、移动速度、屏蔽词）。
- 本集评论：查看评论列表与发表评论，登录后可发表。
- 电视投屏（DLNA）：同一局域网内投屏到电视，支持暂停、进度、选集与连播。
- 离线缓存：由 lvguo-core 多线程下载器负责，支持暂停 / 继续 / 重试 / 删除、仅 Wi-Fi 与并发设置；当前仅支持 MP4。

### 片单与我的

- 片单分为概览、追更、收藏、历史，可调整频道顺序；收藏与历史合并展示本机与当前账号数据。
- 我的：继续观看、我的收藏、观看历史、我的预约、观看统计、下载管理、软件设置、关于软件。
- 观看统计：今日、本周、近 730 天观看时长与连续观看天数，近 16 周热力图；横屏为完整左右两栏。

### 账号与同步

- 支持扫码登录与手机号验证码登录。
- 切换游客：不退出登录、不删除已保存账号，切到本地游客数据；游客态在账号页 / 账号设置页显示已保存账号卡片，一键免密切回。
- App 端只保留一个已保存账号：登录新账号后自动清理其它账号槽位；退出账号会退出当前账号并移除该槽位，本机游客记录保留。
- 云端历史、收藏、预约与观看进度通过 lvguo-core 同步；播放中每 5 秒上报，暂停、切集、退出时立即补报，失败由 core 保留并重试。
- 账号与游客数据按 owner 隔离，切换时递增会话代次，避免旧账号异步任务串数据。

### 外观与横屏

- 统一手机界面，不再提供 TV 模式；所有设备使用同一套布局。
- 外观模式：浅色、深色、跟随系统；刷剧画面始终保持深色。
- 底栏默认液态玻璃（Android 12 及以上支持模糊与折射），已保存的经典样式继续保留。
- **支持全场景横屏使用**：首页、刷剧、发现榜单、分类筛选、搜索、上新日历、片单、观看统计、详情、播放与设置等页面均适配横屏，自动切换为左右分栏与左侧导航栏；播放页横屏使用独立的全屏控制层。

### 更新

- 应用内更新：手动 / 启动检查，支持直连与三条加速线路；下载后校验大小、SHA-256、版本与签名。
- Core 引擎更新：启动时自动检查，关于软件页可手动检查；下载完成后弹出「Core 已更新」，可选择「立即重启」或「稍后」；关于软件页也会显示「vX 已下载，点此重启生效」。
- Core 热更只替换单个 `liblvguo_core.so`，校验版本、ABI、大小与 SHA-256；热更版本必须高于内置基线，连续启动失败两次自动回退基线。

## 界面与交互

底部导航为「首页 / 刷剧 / 发现 / 片单 / 我的」，搜索从首页搜索栏或刷剧页进入独立页面。

- 首页默认打开推荐，可切换真人剧、漫剧；推荐区为双列瀑布流卡片。
- 刷剧页为沉浸暗场，上下滑动切换剧集，右侧提供评论、选集、详情等入口。
- 发现页为榜单页，顶部可切换漫剧 / AI剧 / 真人剧，并提供上新日历与分类筛选入口。
- 片单页包含概览、追更、收藏、历史四个频道，可拖动调整顺序。
- 我的页集中展示账号、继续观看、收藏、历史、预约、观看统计、下载、设置与关于。

支持全场景横屏使用：横屏时底部导航变为左侧导航栏，页面按左右分栏展示；播放页横屏使用独立的全屏控制层。

## 账号与数据

- 本机收藏、观看历史、追剧、预约、观看统计与播放偏好保存在应用私有目录，无需广泛文件访问权限。
- 账号会话、云端历史、收藏、预约与进度由 lvguo-core 管理；账号与游客数据相互隔离。
- 切换游客不会退出登录或删除已保存账号；游客态可一键免密切回。App 端只保留一个已保存账号，登录新账号时自动清理其它槽位。
- 退出账号会退出当前账号并移除该槽位，本机游客记录保留。
- 本机旧记录不会自动上传；登录后新增收藏写入账号，取消收藏会同时移除本机和当前账号中对应的记录。

## 技术架构

- 语言与界面：Kotlin、Jetpack Compose、Material 3。
- 播放：Android Media3 / ExoPlayer，支持渐进播放、缓存、画中画与后台音频。
- 协议与媒体核心：预编译 `liblvguo_core.so`（当前 1.5.2，源码含 `arm64-v8a` / `armeabi-v7a`，Release 仅打包 `arm64-v8a`），通过 JNI 桥调用；Core 不参与 Gradle 编译。
- 最低系统：Android 8.0 / API 26；编译与目标 SDK 36。
- 更新：应用更新走 GitHub Releases 与 `update.json`；Core 更新走官方 lvguo-core 更新通道，只下载单个动态库。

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
├── jniLibs/                 # 预编译 liblvguo_core.so（arm64-v8a / armeabi-v7a）
├── assets/core_version.txt  # 内置 Core 版本号
└── res/                     # 图标、主题与资源
scripts/                     # 发布与上游构建脚本
docs/                        # 文档与图片
```

## 已知限制

- 内容源依赖网络与上游可用性；播放链路修复可通过 Core 热更跟进，但界面与功能更新仍需安装新的 APK。
- 账号登录、云端同步、预约等结果以 lvguo-core 返回为准，可能受上游接口或风控变化影响。
- 离线缓存当前仅支持 MP4。
- 应用统一使用手机界面，不再提供 TV 模式。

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
