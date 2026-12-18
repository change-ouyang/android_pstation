# 把 android_pstation 推到 GitHub，仓库默认私有。
#
# 用法一（有 PAT，一条命令建私有仓库并推送）：
#   .\tools\push-github.ps1 -Token ghp_xxxxxxxxxxxx
#
# 用法二（自己在网页上建好了私有仓库，只推送）：
#   .\tools\push-github.ps1 -RemoteUrl https://github.com/<你的账号>/android_pstation.git
#   第一次会弹 GitHub 登录窗口（Git Credential Manager），登录一次以后就不用再输。
#
# 可选：-RepoName 改仓库名，-Owner 改归属（组织），-Public 改成公开，-Proxy 指定代理。

param(
    [string]$Token = $env:GITHUB_TOKEN,
    [string]$Owner = "",
    [string]$RepoName = "android_pstation",
    [string]$RemoteUrl = "",
    [string]$Proxy = "",
    [switch]$Public
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

function Get-Proxy {
    if ($Proxy) { return $Proxy }
    try {
        $p = git config --get "http.https://github.com.proxy" 2>$null
        if ($LASTEXITCODE -eq 0 -and $p) { return $p.Trim() }
    } catch { }
    return $null
}

$proxy = Get-Proxy
if ($proxy) { Write-Host "使用代理: $proxy" }

function Invoke-GitHub {
    param([string]$Uri, [string]$Method = "Get", $Body = $null, [hashtable]$Headers)
    $args = @{
        Uri         = $Uri
        Method      = $Method
        Headers     = $Headers
        TimeoutSec  = 40
    }
    if ($Body) { $args.Body = $Body; $args.ContentType = "application/json" }
    if ($proxy) { $args.Proxy = $proxy }
    Invoke-RestMethod @args
}

if (-not $RemoteUrl) {
    if (-not $Token) {
        throw "没有 Token。要么传 -Token，要么自己在 GitHub 建好私有仓库后用 -RemoteUrl 推送。"
    }

    $headers = @{
        Authorization          = "Bearer $Token"
        Accept                 = "application/vnd.github+json"
        "User-Agent"           = "android_pstation-push"
        "X-GitHub-Api-Version" = "2022-11-28"
    }

    $me = Invoke-GitHub -Uri "https://api.github.com/user" -Headers $headers
    if (-not $Owner) { $Owner = $me.login }
    Write-Host "账号: $Owner"

    $payload = @{
        name        = $RepoName
        private     = (-not $Public)
        description = "P站看图 · pixiv 作品ID 直出原图（Compose + 三镜像探测）"
        has_issues  = $true
        has_wiki    = $false
    } | ConvertTo-Json

    try {
        $repo = Invoke-GitHub -Uri "https://api.github.com/user/repos" -Method Post -Headers $headers -Body $payload
        Write-Host "仓库已创建: $($repo.html_url)  private=$($repo.private)"
    } catch {
        $msg = $_.Exception.Message
        if ($msg -match "422") {
            Write-Host "仓库已存在，继续推送已有仓库"
            $repo = Invoke-GitHub -Uri "https://api.github.com/repos/$Owner/$RepoName" -Headers $headers
        } else {
            throw
        }
    }

    $RemoteUrl = "https://github.com/$Owner/$RepoName.git"
    $pushUrl = "https://x-access-token:$Token@github.com/$Owner/$RepoName.git"
} else {
    $pushUrl = $RemoteUrl
    Write-Host "推送到已有仓库: $RemoteUrl"
}

git remote remove origin 2>$null
git remote add origin $pushUrl

Write-Host "推送 main ..."
git push -u origin main
if ($LASTEXITCODE -ne 0) { throw "git push 失败（退出码 $LASTEXITCODE）" }

# 推送完成后把 remote 里的 token 摘掉，别留在 .git/config
if ($RemoteUrl -notmatch "x-access-token") {
    git remote set-url origin $RemoteUrl
}

Write-Host ""
Write-Host "完成: $RemoteUrl"
if ($Owner) { Write-Host "Actions: https://github.com/$Owner/$RepoName/actions" }