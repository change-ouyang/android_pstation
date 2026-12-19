# 扫描 Cloudflare 段里国内直连较快的 IP，输出可直接填进 App 的列表
#
# 背景：同样一张 1.7MB 的图，CF 不同 IP 段在国内速度能差几百倍
#   （104.21/172.67 段常见 25KB/s ~ 37B/s；162.159 段实测 450-937KB/s）
# IP 段归属长期稳定，但「哪个 IP 在你那条线路上快」会随时间/运营商变化，
# 所以需要时可以重跑这个脚本更新 candidates。
#
# 用法：.\tools\scan-cf-ips.ps1 -Host img.schoolday.cc.cd -Path /82775556.jpg

param(
    [string]$HostName = "img.schoolday.cc.cd",
    [string]$Path = "/82775556.jpg",
    [int]$Seconds = 8,
    [int]$Top = 5
)

$ErrorActionPreference = "Continue"

# 162.158.0.0/15 = 162.158.0.0 - 162.159.255.255，取第三段常见值扫一遍
$candidates = foreach ($third in 128..159) { "162.159.$third.1" }

Write-Host "扫描 $($candidates.Count) 个候选 IP（每个限时 ${Seconds}s）..." -ForegroundColor Cyan

$results = foreach ($ip in $candidates) {
    $out = curl.exe --noproxy "*" --resolve "${HostName}:443:$ip" -sS -o NUL `
        --max-time $Seconds -w "%{http_code}|%{size_download}|%{speed_download}" `
        "https://$HostName$Path" 2>&1
    $p = "$out".Split("|")
    $code = if ($p.Count -ge 1) { $p[0] } else { "000" }
    $bytes = if ($p.Count -ge 2) { [double]$p[1] } else { 0 }
    $speed = if ($p.Count -ge 3) { [double]$p[2] } else { 0 }

    [pscustomobject]@{
        IP      = $ip
        Code    = $code
        GotKB   = [math]::Round($bytes / 1KB, 0)
        SpeedKB = [math]::Round($speed / 1KB, 1)
    }
}

$usable = $results | Where-Object { $_.Code -eq "200" -and $_.SpeedKB -gt 50 } |
    Sort-Object SpeedKB -Descending

Write-Host ""
Write-Host "按速度排序（前 $Top 个）：" -ForegroundColor Green
$usable | Select-Object -First $Top | Format-Table -AutoSize | Out-String | Write-Host

$top = ($usable | Select-Object -First $Top | ForEach-Object { $_.IP })
Write-Host "填进 PreferredDns.kt 的数组：" -ForegroundColor Yellow
$top | ForEach-Object { Write-Host ('    "' + $_ + '",') }

if ($top.Count -eq 0) {
    Write-Host "没有可用 IP：这条线路可能对 CF 整段都不友好，考虑换网络/代理。" -ForegroundColor Red
}