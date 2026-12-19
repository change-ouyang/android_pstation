package com.pstation.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pstation.app.data.ApkInstaller
import com.pstation.app.data.History
import com.pstation.app.data.IllustInfo
import com.pstation.app.data.PageRef
import com.pstation.app.data.PixivApi
import com.pstation.app.data.PixivLinks
import com.pstation.app.data.PixivSource
import com.pstation.app.data.UpdateChecker
import com.pstation.app.dl.SaveToGallery
import com.pstation.app.util.IdParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class UiState(
    val input: String = "",
    val ext: String = "jpg",
    val loading: Boolean = false,
    val pages: List<PageRef> = emptyList(),
    val illust: IllustInfo? = null,
    val currentId: Long = 0L,
    val history: List<Long> = emptyList(),
    val saving: Boolean = false,
    val savedCount: Int = 0,
    val message: String? = null,
    // ---- 检查更新 ----
    val updateChecking: Boolean = false,
    val updateLatest: String = "",
    val updateProgress: Int = -1,
)

class PixivViewModel(app: Application) : AndroidViewModel(app) {

    private val history = History(app)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var lastClip: String = ""
    private var queryJob: Job? = null
    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            val ids = withContext(Dispatchers.IO) { history.ids() }
            _state.update { it.copy(history = ids) }
        }
        // 冷启动自动查一次更新：有新版才弹框，已是最新 / 查不到都不打扰
        checkUpdate(silent = true)
    }

    fun onInput(value: String) {
        if (value.isEmpty()) {
            // 清空输入时把上一次的解析结果一并收掉，别让下面的网格/信息卡残留在那；
            // 同时取消还在跑的解析，否则它返回后会把清空的界面又填满
            queryJob?.cancel()
            _state.update {
                it.copy(
                    input = "",
                    pages = emptyList(),
                    illust = null,
                    currentId = 0L,
                    savedCount = 0,
                    message = null,
                    loading = false,
                )
            }
        } else {
            _state.update { it.copy(input = value) }
        }
    }

    fun setExt(ext: String) {
        if (_state.value.saving) return
        _state.update { it.copy(ext = ext) }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun onClipboard(text: String) {
        if (text.isBlank() || text == lastClip) return
        lastClip = text
        if (!IdParser.isPixivLike(text)) return
        val id = IdParser.parse(text) ?: return
        _state.update {
            it.copy(
                input = text.trim().take(300),
                message = "识别到 pixiv 链接（#$id），点“解析并预览”",
            )
        }
    }

    fun query(refresh: Boolean = false) {
        val raw = _state.value.input
        val id = IdParser.parse(raw)
        if (id == null) {
            _state.update { it.copy(message = "没认出作品ID，粘贴 pixiv 链接或直接输入数字") }
            return
        }

        // 主动刷新：丢掉结果缓存，并给图片 URL 换一批缓存 key，绕开镜像的旧图；
        // 同时把内容正确的自建镜像提到第一位
        if (refresh) {
            PixivSource.clearCache()
            PixivSource.forceRefresh()
        } else {
            PixivSource.resetPreference()
        }

        // 连续触发（深链、连点）时只保留最后一次，避免旧结果覆盖新结果
        queryJob?.cancel()

        val ext = _state.value.ext
        val explicitPage = IdParser.parsePage(raw)

        _state.update {
            it.copy(
                loading = true,
                pages = emptyList(),
                illust = null,
                currentId = id,
                savedCount = 0,
            )
        }

        queryJob = viewModelScope.launch {
            val info = PixivApi.illust(id)

            // 版本锚点：优先用官方 updateDate（作者改图就自动换 URL，旧缓存作废）；
            // 拿不到官方信息（没代理 / 被 WAF 挡）时退到「当天」，保证最多只旧一天。
            val ver = info?.version?.takeIf { it.isNotBlank() } ?: dayTag()

            val pages = if (explicitPage != null) {
                listOfNotNull(PixivSource.resolve(id, explicitPage, ext, ver))
            } else {
                PixivSource.pagesOf(id, ext, pageCount = info?.pageCount ?: 0, version = ver)
            }

            val hist = withContext(Dispatchers.IO) { history.add(id) }

            _state.update {
                it.copy(
                    loading = false,
                    illust = info,
                    pages = pages,
                    history = hist,
                    message = if (pages.isEmpty()) {
                        "三个镜像都没拿到这张图，换个格式（jpg / png / gif）再试"
                    } else {
                        null
                    },
                )
            }
        }
    }

    fun saveAll() {
        val snapshot = _state.value
        if (snapshot.pages.isEmpty() || snapshot.saving) return

        val ctx = getApplication<Application>()
        val ext = snapshot.ext
        _state.update { it.copy(saving = true, savedCount = 0) }

        saveJob = viewModelScope.launch {
            var ok = 0
            snapshot.pages.forEachIndexed { index, page ->
                val name = "pixiv_${snapshot.currentId}_p${index + 1}_${System.currentTimeMillis()}.$ext"
                val uri = SaveToGallery.save(ctx, page.url, name, mimeOf(ext))
                if (uri != null) {
                    ok++
                    _state.update { it.copy(savedCount = ok) }
                }
            }
            _state.update {
                it.copy(
                    saving = false,
                    message = if (ok == 0) failureHint() else "已保存 $ok 张到相册 / Pictures/PStation",
                )
            }
        }
    }

    fun saveOne(page: PageRef) {
        val snapshot = _state.value
        if (snapshot.saving) return

        val ctx = getApplication<Application>()
        val ext = snapshot.ext
        _state.update { it.copy(saving = true) }

        saveJob = viewModelScope.launch {
            val name = "pixiv_${snapshot.currentId}_p${page.page}_${System.currentTimeMillis()}.$ext"
            val uri = SaveToGallery.save(ctx, page.url, name, mimeOf(ext))
            _state.update {
                it.copy(
                    saving = false,
                    message = if (uri == null) failureHint() else "已保存",
                )
            }
        }
    }

    fun clearHistory() {
        val empty = history.clear()
        _state.update { it.copy(history = empty, message = "历史已清空") }
    }

    fun removeHistory(id: Long) {
        val rest = history.remove(id)
        _state.update { it.copy(history = rest) }
    }

    // ---------------------------------------------------------------- 检查更新

    private var latestRelease: UpdateChecker.Latest? = null

    fun checkUpdate(silent: Boolean = false) {
        if (_state.value.updateChecking) return
        _state.update { it.copy(updateChecking = true, updateLatest = "") }

        viewModelScope.launch {
            val latest = UpdateChecker.check()
            val current = BuildConfig.VERSION_CODE

            when {
                latest == null -> {
                    latestRelease = null
                    _state.update {
                        it.copy(
                            updateChecking = false,
                            // 自动检查失败不出声，手动检查才提示
                            message = if (silent) it.message else "检查更新失败，检查网络后重试",
                        )
                    }
                }
                latest.versionCode <= current -> {
                    latestRelease = null
                    _state.update {
                        it.copy(
                            updateChecking = false,
                            message = if (silent) it.message
                            else "已是最新版本 v${BuildConfig.VERSION_NAME}",
                        )
                    }
                }
                else -> {
                    latestRelease = latest
                    _state.update {
                        it.copy(
                            updateChecking = false,
                            updateLatest = latest.versionName,
                            updateProgress = -1,
                        )
                    }
                }
            }
        }
    }

    fun downloadUpdate() {
        val latest = latestRelease ?: return
        if (_state.value.updateProgress in 0..99) return

        _state.update { it.copy(updateProgress = 0, message = null) }

        viewModelScope.launch {
            val app = getApplication<Application>()
            val dest = File(app.cacheDir, "update/PStation-${latest.versionName}.apk")

            val ok = UpdateChecker.download(latest.apkUrl, dest) { pct ->
                _state.update { it.copy(updateProgress = pct) }
            }

            if (!ok) {
                _state.update { it.copy(updateProgress = -1, message = "下载失败，检查网络后重试") }
                return@launch
            }

            _state.update { it.copy(updateProgress = 100) }
            val started = ApkInstaller.install(app, dest)
            _state.update {
                it.copy(
                    message = if (started) null else "唤起安装器失败，请允许「安装未知应用」后重试",
                    updateLatest = if (started) "" else it.updateLatest,
                    updateProgress = -1,
                )
            }
        }
    }

    fun dismissUpdate() {
        latestRelease = null
        _state.update { it.copy(updateLatest = "", updateProgress = -1) }
    }

    /** 点作者名：跳 pixiv App 的作者主页，没装就开浏览器 */
    fun openAuthor(userId: Long) {
        if (userId <= 0L) return
        val ok = PixivLinks.openUser(getApplication(), userId)
        if (!ok) {
            _state.update { it.copy(message = "没找到能打开作者主页的应用") }
        }
    }

    /** 保存失败时把「没权限」和「网络挂了」分开说，别让用户瞎试 */
    private fun failureHint(): String {
        val ctx = getApplication<Application>()
        return if (SaveToGallery.hasStoragePermission(ctx)) {
            "保存失败：网络没拉下来，换张或稍后再试"
        } else {
            "保存失败：Android 9 及以下需要存储权限，去设置里给一下"
        }
    }

    private fun mimeOf(ext: String): String = when (ext.lowercase()) {
        "png" -> "image/png"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }

    /** 拿不到官方 updateDate 时的兜底版本戳：一天换一次，最多旧一天 */
    private fun dayTag(): String =
        java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
}