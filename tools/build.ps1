# 一键出 debug APK
$ErrorActionPreference = "Stop"
# 路径全部由脚本位置推导，不写死本机绝对路径
$root = Split-Path -Parent $PSScriptRoot
$tc   = Join-Path (Split-Path -Parent $root) ".toolchain"

$jdk = Get-ChildItem $tc -Directory -Filter "jdk-17*" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $jdk) { throw "JDK 17 not found. Run tools\install-toolchain.ps1 first." }
$env:JAVA_HOME      = $jdk.FullName
$env:ANDROID_HOME   = "$tc\android-sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

$gradle = "$tc\gradle-8.7\bin\gradle.bat"
if (-not (Test-Path $gradle)) { throw "Gradle 8.7 not found. Run tools\install-toolchain.ps1 first." }

Write-Host "JAVA_HOME    = $env:JAVA_HOME"
Write-Host "ANDROID_HOME = $env:ANDROID_HOME"

& $gradle -p $root :app:assembleDebug --no-daemon --stacktrace
if ($LASTEXITCODE -ne 0) { throw "gradle build failed with code $LASTEXITCODE" }

$apk = "$root\app\build\outputs\apk\debug\app-debug.apk"
if (-not (Test-Path $apk)) { throw "apk not produced: $apk" }

New-Item -ItemType Directory -Force -Path "$root\dist" | Out-Null
$dest = "$root\dist\PStation-1.0.0-debug.apk"
Copy-Item $apk $dest -Force
Write-Host "APK => $dest ($([math]::Round((Get-Item $dest).Length / 1MB, 2)) MB)"