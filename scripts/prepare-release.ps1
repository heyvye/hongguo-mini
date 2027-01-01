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
## 红果 Mini v1.0.2

### 更新内容

#### 平板与横屏适配

- 平板界面新增自适应布局，支持横屏分栏、自适应多列与内容限宽；首页、发现榜单、分类筛选、详情与剧评、片单、上新日历、搜索、下载管理、账号及设置等页面针对大屏重新排版。
- 剧集详情页在平板横屏下采用左右分栏；底部导航与侧边导航适配大屏。
- 优化手机横屏刷剧隐藏简介时的底部布局，试播与热度标签贴近标题显示。

#### 筛选与发现

- 分类筛选新增「精选题材」模式，将原始分类重新组合为题材向栏目，降低多条件筛选成本；可随时与「精细主题 / 设定 / 背景」模式切换，并保留体裁、排序等公共筛选条件。
- 发现页榜单封面标题支持两行显示，避免长剧名被过早截断。
- 优化分类筛选、发现榜单、上新日历与片单在平板上的分栏和多列展示。

#### 刷剧

- 刷剧顶部新增体裁（全部、漫剧、真人剧、AI剧）与播放单（推荐、热榜、新剧）选择，默认「全部 + 推荐」，并会记住上次选择。
- 推荐播放单结合观看历史与冷却记录减少近期重复内容；热榜、新剧播放单采用更宽松的避让规则。
- 顶部选项改为无衬底加粗白字；体裁与播放单弹窗改用倍速弹窗风格，宽度收紧、四周边距统一，选中态更清晰。

#### 播放与选集

- 修复部分情况下正式播放页黑屏的问题，恢复画面正常显示。
- 优化播放页选集弹窗：移除分段标签，改为连续选集网格并自动定位当前集；标题和当前集信息固定在顶部，手机每行 6 集、平板每行 10 集。

### 说明

- 更新不会影响已登录账号、收藏、观看记录与缓存。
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
