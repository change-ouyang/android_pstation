# android_pstation · P站看图

pixiv **作品 ID** → 能预览、能存相册的原图。免登录、无后端。

## 使用

1. 下载最新 APK：[Releases](https://github.com/change-ouyang/android_pstation/releases)（公开仓库，直接下载）
2. 填作品 ID，或粘贴 pixiv 作品链接；被汉字 / 表情 / 标点打散的数字会自动拼回，全角数字同样能认
3. 选格式 → 解析 → 点图看大图 → 保存到相册 `Pictures/PStation`

多图的页数自动探测；三个公共镜像 `pixiv.re` / `pixiv.cat` / `pixiv.nl` 并发探测，谁先出图用谁，命中后记忆。

## 构建

**push 不会自动打包**，代码先攒着；要出包时手动触发（Actions → Run workflow）：

| 输入项 | 作用 |
|---|---|
| `publish` 开 | 构建完发 Release（正常出包） |
| `publish` 关 | 只编译验证，不发版 |
| `release` 开 | 额外构建 release 包（需先配好签名文件） |

- Artifact：`PStation-1.0.N.apk`（保留 30 天）
- Release：发布同名 APK，只保留最新一版
- 版本号 = run number；用仓库内固定签名，可直接覆盖安装

## 改镜像

`app/build.gradle.kts` 里换掉第一个地址即可：

```kotlin
buildConfigField("String", "MIRRORS", "\"https://img.yourdomain.com,https://pixiv.re\"")
```

自建反代：`tools/pixiv-proxy-worker.js`（Cloudflare Worker，30 行）。

## 注意

- **国内网络不用挂代理**：`pixiv.re` 可直连（实测 1–3 秒出图），`pixiv.cat` / `pixiv.nl` 通常连不上，App 会「谁先回来用谁」不等慢的。作品信息卡走 `pixiv.net`，国内基本拿不到，只影响标题/作者显示，不影响看图下载。
- `i.pximg.net` 强制校验 `Referer: https://www.pixiv.net/`，`Http.kt` 与 `CoilSetup.kt` 已统一加头
- 包名 `com.pstation.app.debug` **不要改**，改了会被系统当成新应用，覆盖不了旧包
- 升 `targetSdk 35` 前先做 edge-to-edge insets 改造
- 界面预览：[docs/preview.html](docs/preview.html)，浏览器直接打开，输入 ID 真能拉图

## 结构

```
app/src/main/java/com/pstation/app/
├─ data/  Http / PixivSource（镜像探测）/ PixivApi / History
├─ dl/    SaveToGallery（MediaStore 写相册）
├─ ui/    MainScreen / PreviewScreen / Theme
└─ util/  IdParser / CoilSetup
```

单测在 `app/src/test/`（IdParser、PixivSource），CI 每次跟编译一起跑。