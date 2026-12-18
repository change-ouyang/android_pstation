# 搭建 android_pstation 的构建工具链（JDK17 + Gradle 8.7 + Android SDK 34）
$ErrorActionPreference = "Stop"
# 工具链放在项目同级目录，路径由脚本位置推导
$root = Split-Path -Parent $PSScriptRoot
$tc   = Join-Path (Split-Path -Parent $root) ".toolchain"
$sdk  = "$tc\android-sdk"
New-Item -ItemType Directory -Force -Path $tc, $sdk | Out-Null

function Log($m) { $ts = (Get-Date).ToString("HH:mm:ss"); Write-Host "[$ts] $m" }

# ---------- 1. JDK 17 ----------
$jdkDir = Get-ChildItem $tc -Directory -Filter "jdk-17*" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $jdkDir) {
    Log "downloading Temurin JDK 17 ..."
    curl.exe -L --retry 3 --retry-delay 2 -o "$tc\jdk17.zip" `
        "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse?project=jdk"
    Log "extracting jdk ..."
    Expand-Archive "$tc\jdk17.zip" -DestinationPath $tc -Force
    Remove-Item "$tc\jdk17.zip" -Force
    $jdkDir = Get-ChildItem $tc -Directory -Filter "jdk-17*" | Select-Object -First 1
}
$env:JAVA_HOME = $jdkDir.FullName
Log "JAVA_HOME = $env:JAVA_HOME"
& "$env:JAVA_HOME\bin\java.exe" -version 2>&1 | ForEach-Object { Log "  $_" }

# ---------- 2. Gradle 8.7 ----------
if (-not (Test-Path "$tc\gradle-8.7")) {
    Log "downloading Gradle 8.7 ..."
    curl.exe -L --retry 3 --retry-delay 2 -o "$tc\gradle-8.7-bin.zip" "https://services.gradle.org/distributions/gradle-8.7-bin.zip"
    Log "extracting gradle ..."
    Expand-Archive "$tc\gradle-8.7-bin.zip" -DestinationPath $tc -Force
    Remove-Item "$tc\gradle-8.7-bin.zip" -Force
}
Log "gradle = $tc\gradle-8.7\bin\gradle.bat"

# ---------- 3. Android cmdline-tools ----------
if (-not (Test-Path "$sdk\cmdline-tools\latest\bin\sdkmanager.bat")) {
    Log "downloading Android command line tools ..."
    curl.exe -L --retry 3 --retry-delay 2 -o "$tc\cmdline-tools.zip" `
        "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
    Log "extracting cmdline-tools ..."
    Expand-Archive "$tc\cmdline-tools.zip" -DestinationPath "$tc\ct-tmp" -Force
    New-Item -ItemType Directory -Force -Path "$sdk\cmdline-tools" | Out-Null
    Move-Item "$tc\ct-tmp\cmdline-tools" "$sdk\cmdline-tools\latest" -Force
    Remove-Item "$tc\ct-tmp" -Recurse -Force
    Remove-Item "$tc\cmdline-tools.zip" -Force
}

# ---------- 4. SDK packages ----------
$sdkmanager = "$sdk\cmdline-tools\latest\bin\sdkmanager.bat"
Log "accepting licenses ..."
$yes = ("y`n" * 40)
$yes | & $sdkmanager --sdk_root="$sdk" --licenses 2>&1 | Select-Object -Last 3 | ForEach-Object { Log "  $_" }

Log "installing platform-tools / platforms;android-34 / build-tools;34.0.0 ..."
& $sdkmanager --sdk_root="$sdk" "platform-tools" "platforms;android-34" "build-tools;34.0.0" 2>&1 |
    Select-Object -Last 8 | ForEach-Object { Log "  $_" }

Log "installed:"
Get-ChildItem "$sdk\platforms" -ErrorAction SilentlyContinue | ForEach-Object { Log "  platform $($_.Name)" }
Get-ChildItem "$sdk\build-tools" -ErrorAction SilentlyContinue | ForEach-Object { Log "  build-tools $($_.Name)" }

Log "TOOLCHAIN READY"