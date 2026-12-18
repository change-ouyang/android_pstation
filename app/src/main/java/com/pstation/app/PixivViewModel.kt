package com.pstation.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pstation.app.data.History
import com.pstation.app.data.IllustInfo
import com.pstation.app.data.PageRef
import com.pstation.app.data.PixivApi
import com.pstation.app.data.PixivSource
import com.pstation.app.dl.SaveToGallery
import com.pstation.app.util.IdParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
)

class PixivViewModel(app: Application) : AndroidViewModel(app) {

    private val history = History(app)

    private val _state = MutableStateFlow(UiState(history = history.ids()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var lastClip: String = ""

    fun onInput(value: String) {
        _state.update { it.copy(input = value) }
    }

    fun setExt(ext: String) {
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

    fun query() {
        val raw = _state.value.input
        val id = IdParser.parse(raw)
        if (id == null) {
            _state.update { it.copy(message = "没认出作品ID，粘贴 pixiv 链接或直接输入数字") }
            return
        }
        if (_state.value.loading) return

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

        viewModelScope.launch {
            val info = PixivApi.illust(id)

            val pages = if (explicitPage != null) {
                listOfNotNull(PixivSource.resolve(id, explicitPage, ext))
            } else {
                PixivSource.pagesOf(id, ext)
            }

            val hist = history.add(id)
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

        viewModelScope.launch {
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
                    message = if (ok == 0) {
                        "保存失败，检查网络后重试"
                    } else {
                        "已保存 $ok 张到相册 / Pictures/PStation"
                    },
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

        viewModelScope.launch {
            val name = "pixiv_${snapshot.currentId}_p${page.page}_${System.currentTimeMillis()}.$ext"
            val uri = SaveToGallery.save(ctx, page.url, name, mimeOf(ext))
            _state.update {
                it.copy(
                    saving = false,
                    message = if (uri == null) "这一张没存下来，换个镜像再试" else "第 ${page.page} 页已存进相册",
                )
            }
        }
    }

    fun clearHistory() {
        val empty = history.clear()
        _state.update { it.copy(history = empty, message = "历史已清空") }
    }

    private fun mimeOf(ext: String): String = when (ext.lowercase()) {
        "png" -> "image/png"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }
}