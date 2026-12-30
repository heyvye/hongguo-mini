param(
    [string]$Apk = 'app/build/outputs/apk/release/app-release.apk',
    [string]$OutputDirectory = '../dist',
    [string]$Repository = 'heyvye/hongguo-mini'
)
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot -Parent
Push-Location $project
try {
    $apkPath = (Resolve-Path -LiteralPath $Apk).Path
    $sdk = $env:ANDROID_HOME
    if (-not $sdk) { throw 'Set ANDROID_HOME to the Android SDK directory.' }
    $buildTools = Join-Path $sdk 'build-tools/36.0.0'
    # Build Tools ship aapt.exe / apksigner.bat on Windows and aapt / apksigner on macOS and Linux.
    $onWindows = $PSVersionTable.PSEdition -eq 'Desktop' -or $IsWindows
    $aapt = Join-Path $buildTools ($(if ($onWindows) { 'aapt.exe' } else { 'aapt' }))
    $apksigner = Join-Path $buildTools ($(if ($onWindows) { 'apksigner.bat' } else { 'apksigner' }))
    $badging = (& $aapt dump badging $apkPath) -join "`n"
    if ($LASTEXITCODE -ne 0) { throw 'Cannot inspect APK.' }
    if ($badging -notmatch "package: name='com.heyvye.hgmini' versionCode='(\d+)' versionName='([^']+)'") {
        throw 'Unexpected application ID or APK metadata.'
    }
    $code = [long]$Matches[1]
    $version = $Matches[2]
    if ($badging -match '(?m)^application-debuggable') {
        throw 'Refusing to publish a debuggable APK. Use the distribution Release build.'
    }
    if ($version -cnotmatch '^\d+\.\d+\.\d+(\.\d+)?(-beta\.[1-9][0-9]*)?$') {
        throw 'Use a numeric release version or add a suffix such as -beta.1.'
    }
    if ($badging -notmatch "sdkVersion:'(\d+)'") { throw 'Missing minSdk.' }
    $minimum = [int]$Matches[1]
    $signature = (& $apksigner verify --print-certs $apkPath) -join "`n"
    if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
    $expected = (Get-Content release-signing.sha256 -Raw).Trim().ToLowerInvariant()
    if ($signature -notmatch 'Signer #1 certificate SHA-256 digest: ([0-9a-fA-F]{64})' -or $Matches[1].ToLowerInvariant() -ne $expected) {
        throw 'Signing certificate differs from the existing installation.'
    }
    & git diff --exit-code HEAD --quiet
    if ($LASTEXITCODE -ne 0) { throw 'Commit source changes before preparing the matching source archive.' }
    $untracked = & git ls-files --others --exclude-standard
    if ($untracked) { throw 'Untracked source files must be reviewed and committed first.' }
    $null = New-Item -ItemType Directory -Force -Path $OutputDirectory
    $output = (Resolve-Path -LiteralPath $OutputDirectory).Path
    $apkName = "hongguo-mini-$version.apk"
    $sourceName = "hongguo-mini-$version-source.zip"
    Copy-Item -LiteralPath $apkPath -Destination (Join-Path $output $apkName)
    & git archive --format=zip "--prefix=hongguo-mini-$version/" "--output=$(Join-Path $output $sourceName)" HEAD
    if ($LASTEXITCODE -ne 0) { throw 'Source archive failed.' }
    $manifest = [ordered]@{
        schemaVersion = 1
        applicationId = 'com.heyvye.hgmini'
        versionCode = $code
        versionName = $version
        apkUrl = "https://github.com/$Repository/releases/download/v$version/$apkName"
        sha256 = (Get-FileHash -LiteralPath (Join-Path $output $apkName) -Algorithm SHA256).Hash.ToLowerInvariant()
        sizeBytes = (Get-Item -LiteralPath (Join-Path $output $apkName)).Length
        minSdk = $minimum
        notes = @'
## 红果 Mini v1.0.0

首个正式版本。面向 Android 手机的统一界面，支持全场景横屏、离线缓存、账号同步与播放链路热更新。

### 主要更新

- **首页与刷剧**：推荐、真人剧、漫剧频道，双列瀑布流卡片；刷剧沉浸式视频流支持试看、连播、评论、选集与进入详情。
- **发现与预约**：榜单、分类筛选、搜索、上新日历、即将上线与预约提醒。
- **详情与剧评**：详情页骨架加载与缓存预览；相关作品、出品方作品按季合并去重；多季切换只切换详情不自动播放；剧评、评分四档徽章与回复。
- **详情返回**：从详情页进入相关剧或其他季的详情后，可返回一次原剧并恢复原浏览位置与展开状态，再返回则回到进入原剧前的页面，不形成无限返回链。
- **播放画幅**：顺向默认完整画幅、逆向默认优化裁切；支持双指捏合在两态间切换并同步记住设置；逆向视频留边支持氛围背景。
- **播放体验**：手动换集与自动连播防闪；竖屏顺向裁切时弹幕起点贴近状态栏；竖屏底部导航横条随控制栏显隐，可选「竖屏随控制栏隐藏状态栏」。
- **播放控制**：0.5×–3× 倍速、长按加速、手势调节、清屏播放、自动连播、下一集与推荐预加载、画中画、后台播放、睡眠定时。
- **弹幕与投屏**：官方弹幕与弹幕设置、本集评论、DLNA 投屏。
- **离线与账号**：离线缓存支持暂停、继续、重试、删除、仅 Wi-Fi 与并发设置；扫码/手机号登录、游客模式、云端历史收藏预约与进度同步。
- **外观**：浅色/深色/跟随系统；默认绿色可切换红色主题色；红果绿叶 Logo；液态玻璃底栏与经典底栏；全场景横屏分栏与侧边导航。
- **更新**：应用内更新支持直连与加速线路；内置 lvguo-core 支持热更新，异常自动回退。

### 安装说明

- 支持 Android 8.0 / API 26 及以上。
- Release APK 面向 `arm64-v8a`。
- 覆盖安装需使用同一签名；卸载或清除应用数据会删除本机记录。
- 完整功能说明与界面截图见项目 README。
'@
        publishedAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
    }
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    [IO.File]::WriteAllText((Join-Path $output 'update.json'), ($manifest | ConvertTo-Json -Depth 4) + "`n", $utf8)
    $sums = foreach ($name in @($apkName, $sourceName, 'update.json')) {
        $hash = (Get-FileHash -LiteralPath (Join-Path $output $name) -Algorithm SHA256).Hash.ToLowerInvariant()
        "$hash  $name"
    }
    [IO.File]::WriteAllText((Join-Path $output "SHA256SUMS-$version.txt"), ($sums -join "`n") + "`n", $utf8)
    [pscustomobject]$manifest | Select-Object versionCode, versionName, sizeBytes, sha256
    Write-Output "Release assets prepared in $output"
} finally { Pop-Location }
