param(
    [Parameter(Mandatory)][string]$ShizukuApk,
    [string]$AndroidSdk = $env:ANDROID_HOME
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$tools = Join-Path $AndroidSdk 'build-tools/35.0.0'
$app = Join-Path $root 'build/app/outputs/apk/release/app-arm64-v8a-release.apk'
$spec = Get-Content -LiteralPath (Join-Path $root 'pubspec.yaml') -Raw -Encoding utf8
if ($spec -notmatch '(?m)^version:\s*([\d.]+)\+(\d+)\s*$') { throw 'Missing version in pubspec.yaml' }
$version = $Matches[1]
$code = $Matches[2]

# Reject stale component-only APKs, debug signatures, and builds missing the embedded module.
$meta = & (Join-Path $tools 'aapt.exe') dump badging $app
$expected = "name='com.tgwgroup.MiRearScreenSwitcher.rearcharge' versionCode='$code' versionName='$version'"
if ($LASTEXITCODE -ne 0 -or !$meta[0].Contains($expected) -or $meta -notcontains "native-code: 'arm64-v8a'") {
    throw 'Unexpected app identity, version or ABI'
}
$cert = & (Join-Path $tools 'apksigner.bat') verify --print-certs $app
if ($LASTEXITCODE -ne 0 -or $cert -notcontains 'Signer #1 certificate SHA-256 digest: 9af64183368e618245d9525bbfbf963afed7061ffad4dadb47df8a41f4b3497d') {
    throw 'Release signature mismatch'
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$apkZip = [IO.Compression.ZipFile]::OpenRead($app)
try {
    foreach ($name in @('java_init.list', 'module.prop', 'scope.list')) {
        $path = "META-INF/xposed/$name"
        $entry = $apkZip.GetEntry($path)
        $source = Join-Path $root "android/lsp/src/main/resources/$path"
        if (!$entry) { throw "Missing $path" }
        $reader = [IO.StreamReader]::new($entry.Open())
        try {
            if ($reader.ReadToEnd() -cne [IO.File]::ReadAllText($source)) { throw "Outdated $path" }
        } finally { $reader.Dispose() }
    }
} finally { $apkZip.Dispose() }
$shizukuHash = (Get-FileHash -LiteralPath $ShizukuApk -Algorithm SHA256).Hash
if ($shizukuHash -ne '6E273AB0E991C4E79BC8B1BBB9B9DD739CCAC1A8712A541A214078886B7B790F') {
    throw 'Expected the unchanged Shizuku 13.6.0 APK'
}

# Build both artifacts from one fresh directory. Leave existing releases untouched.
$appHash = (Get-FileHash -LiteralPath $app -Algorithm SHA256).Hash
$out = Join-Path $root ('build/delivery/' + $version + '-' + [guid]::NewGuid().ToString('N'))
$folder = Join-Path $out '中文安装包'
$zip = Join-Path $out "背屏充电-RearCharge-$version-内置LSPosed-通用安装包.zip"
$mainName = "01-背屏充电-RearCharge-$version-通用主程序（内置LSPosed）-arm64.apk"
$toolName = '02-Shizuku-13.6.0-授权工具（仅Shizuku方案）.apk'
$guideName = '00-先看这里-安装包选择说明.txt'
New-Item -ItemType Directory -Path $folder -Force | Out-Null
Copy-Item -LiteralPath $app -Destination (Join-Path $folder $mainName)
Copy-Item -LiteralPath $ShizukuApk -Destination (Join-Path $folder $toolName)
$guide = @"
背屏充电 RearCharge $version（$code）· arm64

三种方式共用 01 主程序，选择一种即可。升级时请直接覆盖安装 01，保留原有设置。
本版已内置 RearCharge 模块。只有选择 Shizuku 方式时才需要 02。

Shizuku 用户　安装 01 和 02
如果手机已有可用的 Shizuku，只需安装 01。启动 Shizuku 后，打开背屏充电并申请 Shizuku 授权。

Root 用户　仅安装 01
在首页的「背屏控制方式」中选择「Root 直接授权」，申请权限后在 Root 管理器中确认。

LSPosed 用户　仅安装 01
手机需已有支持现代 Xposed API 101 的框架，并运行 Android 14 或更高版本。
1. 若之前用过独立模块「RearCharge · LSPosed」，先在管理器中停用旧模块。
2. 在 LSPosed 中启用「背屏充电」（英文名 Rear Charge），作用域只勾选「背屏中心」（com.xiaomi.subscreencenter）。
3. 重启手机。打开背屏充电，进入「背屏控制方式」，选择 LSPosed，点击「检查模块并切换」。已选用该方式时点「检查模块」。
4. 若没有响应，请确认模块名称和作用域。若提示系统不支持圆环连点保护，可改用 Shizuku 或 Root。

文件校验 SHA-256
$mainName
$appHash
$toolName
$shizukuHash
"@
Set-Content -LiteralPath (Join-Path $folder $guideName) -Value $guide -Encoding utf8
$expectedFiles = @{
    $mainName = $appHash
    $toolName = $shizukuHash
    $guideName = (Get-FileHash -LiteralPath (Join-Path $folder $guideName)).Hash
}
[IO.Compression.ZipFile]::CreateFromDirectory($folder, $zip, [IO.Compression.CompressionLevel]::Optimal,
    $false, [Text.Encoding]::UTF8)
$archive = [IO.Compression.ZipFile]::OpenRead($zip)
try {
    if ($archive.Entries.Count -ne $expectedFiles.Count) { throw 'Unexpected ZIP contents' }
    foreach ($name in $expectedFiles.Keys) {
        $entry = $archive.GetEntry($name)
        if (!$entry) { throw "Missing $name" }
        $stream = $entry.Open()
        try {
            if ((Get-FileHash -InputStream $stream).Hash -ne $expectedFiles[$name] -or
                (Get-FileHash -LiteralPath (Join-Path $folder $name)).Hash -ne $expectedFiles[$name]) {
                throw "File mismatch: $name"
            }
        } finally { $stream.Dispose() }
    }
} finally { $archive.Dispose() }
Write-Output $out
