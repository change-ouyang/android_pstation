# android_pstation · P站看图

把 **pixiv 作品 ID** 变成 **可预览、可保存的原图**。核心逻辑就是一句话：

```
https://pixiv.re/{id}.{ext}          # 单图
https://pixiv.re/{id}-{n}.{ext}      # 多图第 n 张，n 从 1 开始
```

三个公共镜像并发探测（`pixiv.re` / `pixiv.cat` / `pixiv.nl`），谁先返回 `image/*` 用谁。

---

## 1. 目录结构

```
android_pstation/
├─ settings.gradle.kts            Gradle 工程入口
├─ build.gradle.kts               插件版本（AGP 8.4.2 / Kotlin 1.9.24）
├─ gradle.properties
├─ local.properties               sdk.dir 指向本地 Android SDK
├─ docs/
│  ├─ preview.html                可交互界面预览（浏览器/手机直接打开）
│  └─ shot-result/empty/viewer.png  三张界面截图
├─ tools/
│  ├─ install-toolchain.ps1       本地装 JDK17 + Gradle 8.7 + Android SDK 34（可选）
│  ├─ build.ps1                   本地一键出 debug APK（可选）
│  └─ pixiv-proxy-worker.js       自建反代（Cloudflare Worker，可选）
├─ .github/workflows/android.yml  GitHub Actions：推上去就出 APK
└─ app/
   ├─ build.gradle.kts            Compose / OkHttp / Coil
   └─ src/main/
      ├─ AndroidManifest.xml
      ├─ res/values/{strings,themes,colors}.xml
      ├─ res/drawable/ic_launcher.xml + ic_launcher_foreground.xml
      ├─ res/mipmap-anydpi-v26/ic_launcher.xml（自适应图标）
      ├─ res/mipmap-mdpi/ic_launcher.xml（API 24-25 兜底）
      └─ java/com/pstation/app/
         ├─ PStationApp.kt                 Application + Coil 全局 ImageLoader
         ├─ MainActivity.kt               入口；剪贴板/深链识别
         ├─ PixivViewModel.kt             状态机：解析、探测、保存
         ├─ data/Http.kt                  OkHttp + Referer/UA 统一注入
         ├─ data/PixivSource.kt           镜像探测与多页发现
         ├─ data/PixivApi.kt              ajax/illust 元信息（标题/作者/标签）
         ├─ data/History.kt               最近查过的 ID
         ├─ dl/SaveToGallery.kt           MediaStore 存相册（Q+ 免权限）
         ├─ util/IdParser.kt              ID / 页码抽取
         ├─ util/CoilSetup.kt             给 Coil 也挂上 Referer
         └─ ui/                           MainScreen / PreviewScreen / Theme
```

## 2. 界面预览

两种看法，都不用装 APK：

- **浏览器 / 手机浏览器**：直接打开 [`docs/preview.html`](docs/preview.html)。它是和 `MainScreen.kt`、`PreviewScreen.kt` 一致的可交互网页复刻——输入框真能用，填作品 ID 会去 `pixiv.re` 拉图并探测多页。地址尾加 `#empty` 或 `#viewer` 可直达空态 / 全屏预览态。
- **Android Studio**：打开 `ui/MainScreen.kt` 底部工具栏切到 **Split / Design**，右侧能看到 `@Preview(name = "结果页")` 和 `@Preview(name = "空态")` 两个预览，改代码即时刷新。

现成截图（headless Chrome 渲染，1240×1010）：

![结果页](docs/shot-result.png)
![空态](docs/shot-empty.png)
![全屏预览](docs/shot-viewer.png)

## 3. 构建（GitHub Actions，推荐）

仓库：**https://github.com/change-ouyang/android_pstation**（私有）
Actions 页：https://github.com/change-ouyang/android_pstation/actions

换机器或新建仓库时：

```powershell
.\tools\push-github.ps1 -Token ghp_xxxxxxxx        # 有 PAT：自动建私有仓库并推送
.\tools\push-github.ps1 -RemoteUrl https://github.com/change-ouyang/android_pstation.git   # 仓库已存在：只推送
```

推进去即可，不用本机装任何东西：

```bash
cd E:\AI_Agent\android_pstation
git init -b main
git add .
git commit -m "feat: P站看图 android"
git remote add origin https://github.com/<你的用户名>/<仓库名>.git
git push -u origin main
```

推送后到仓库 **Actions → Build APK**，跑完在页面底部 **Artifacts** 下载 `PStation-debug.zip`，解压就是 `app-debug.apk`。

- 每次 push 到 `main` / `master` 自动构建
- 想在手机上直接装：用 `workflow_dispatch` 手动跑一次，或在 Release 里挂 artifact
- 想同时出正式包：在 **Settings → Secrets and variables → Actions** 配好
  `KEYSTORE_BASE64`（`base64 -w0 keystore.jks` 的结果）、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`，
  然后手动触发 workflow 并把 `release` 勾上

> CI 里为什么写死 Gradle 8.7：`ubuntu-latest` 镜像自带 Gradle 9.x，而 AGP 8.4.2 + Kotlin 1.9.24
> 在 Gradle 9 上会在配置阶段就失败。workflow 用 `gradle/actions/setup-gradle@v4` 显式装 8.7，
> 还有一步 `Guard gradle version` 兜底，版本不对会当场报错，方便一眼定位。
> 以后要升 AGP，先把这里一起升。

### 本机构建（可选）

```powershell
pwsh -ExecutionPolicy Bypass -File .\tools\install-toolchain.ps1   # 约 1.2GB
pwsh -ExecutionPolicy Bypass -File .\tools\build.ps1
# 产物：dist\PStation-1.0.0-debug.apk
```

## 4. 改镜像

`app/build.gradle.kts` 里的 `MIRRORS`，把自己搭的反代塞到第一位即可：

```kotlin
buildConfigField("String", "MIRRORS",
    "\"https://img.yourdomain.com,https://pixiv.re,https://pixiv.cat\"")
```

自建反代部署见 `tools/pixiv-proxy-worker.js`（Cloudflare Worker，30 行，白嫖额度够个人用）。

## 5. 已实现

- [x] 输入 ID / 粘贴 `artworks/xxx` 链接自动抽 ID
- [x] jpg / png / gif 三种格式
- [x] 多页自动探测（并发 HEAD 1..30）
- [x] 三镜像并发 fallback，命中后记忆
- [x] 作品信息卡（标题 / 作者 / 页数 / 日期 / 标签）
- [x] 网格缩略图 + 全屏预览（双指缩放、翻页）
- [x] 单张保存 / 全部保存到 `Pictures/PStation`
- [x] Android 10+ 免存储权限；9 及以下走公共目录 + MediaScanner
- [x] 复制 pixiv 链接回到 App 自动填框
- [x] `pstation://82775556` 与 `pixiv.net/artworks/*` 深链唤起
- [x] 最近 30 条查询历史

## 6. 待办（P1 / P2）

- [ ] 多 ID 批量队列（WorkManager 前台服务，锁屏也能下）
- [ ] 自建反代健康检查 + 测速面板
- [ ] 收藏夹 / 标签搜索
- [ ] 长图分块降采样（避免 OOM）
- [ ] 平板双栏、单手模式

## 7. 注意

`i.pximg.net` 强制校验 `Referer: https://www.pixiv.net/`，缺了就是 403 —— 这就是为什么 `Http.kt` 和 `CoilSetup.kt` 都在统一加头。自己写请求时别忘了。

应用图标/名称避免直接使用 “Pixiv” 商标，商店上架用「P站看图」这类中性名更安全。