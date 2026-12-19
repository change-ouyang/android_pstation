package com.pstation.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.pstation.app.BuildConfig
import kotlinx.coroutines.launch
import com.pstation.app.PixivViewModel
import com.pstation.app.UiState
import com.pstation.app.data.IllustInfo
import com.pstation.app.data.PageRef

private val EXTS = listOf("jpg", "png", "gif")

/**
 * 页面回调集合。
 * 把 UI 从 ViewModel 上摘下来，Compose Preview 才能不依赖 Application 直接渲染。
 */
@Immutable
data class MainActions(
    val onInput: (String) -> Unit = {},
    val onExt: (String) -> Unit = {},
    val onQuery: () -> Unit = {},
    val onSaveAll: () -> Unit = {},
    val onSaveOne: (PageRef) -> Unit = {},
    val onHistoryPick: (Long) -> Unit = {},
    val onHistoryRemove: (Long) -> Unit = {},
    val onHistoryClear: () -> Unit = {},
    val onDownloadUpdate: () -> Unit = {},
    val onDismissUpdate: () -> Unit = {},
    val onOpenAuthor: (Long) -> Unit = {},
)

@Composable
fun MainScreen(vm: PixivViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var previewAt by remember { mutableStateOf<Int?>(null) }

    val context = LocalContext.current

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        vm.consumeMessage()
        // 预览层是全屏黑底，Snackbar 会被盖住看不见；预览打开时改用 Toast
        if (previewAt != null) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        } else {
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(msg)
            }
        }
    }

    // 换作品时把旧预览关掉，别拿旧索引去看新列表
    LaunchedEffect(state.currentId) {
        previewAt = null
    }

    // 返回键先关预览，而不是把 Activity 顶掉。
    // 放在 MainScreen 里而不是 Content 里，避免 Compose Preview 渲染时没有
    // OnBackPressedDispatcherOwner 而报错。
    if (previewAt != null) {
        BackHandler { previewAt = null }
    }

    val actions = remember(vm) {
        MainActions(
            onInput = vm::onInput,
            onExt = vm::setExt,
            onQuery = { vm.query() },
            onSaveAll = vm::saveAll,
            onSaveOne = vm::saveOne,
            onHistoryPick = { id -> vm.onInput(id.toString()) },
            onHistoryRemove = vm::removeHistory,
            onHistoryClear = vm::clearHistory,
            onDownloadUpdate = vm::downloadUpdate,
            onDismissUpdate = vm::dismissUpdate,
            onOpenAuthor = vm::openAuthor,
        )
    }

    MainScreenContent(
        state = state,
        snackbarHostState = snackbar,
        actions = actions,
        previewIndex = previewAt,
        onOpenPreview = { previewAt = it },
        onClosePreview = { previewAt = null },
    )
}

@Composable
fun MainScreenContent(
    state: UiState,
    snackbarHostState: SnackbarHostState,
    actions: MainActions,
    previewIndex: Int?,
    onOpenPreview: (Int) -> Unit,
    onClosePreview: () -> Unit,
) {
    var showHistory by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Header(onOpenHistory = { showHistory = true })
            Spacer(Modifier.height(14.dp))
            InputBlock(state, actions.onInput, actions.onExt)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = actions.onQuery,
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (state.loading) "解析中…" else "解析并预览")
            }

            state.illust?.let { info ->
                Spacer(Modifier.height(12.dp))
                InfoCard(info, actions.onOpenAuthor)
            }

            // 元信息拿不到时给一句明确说明，省得以为是解析失败
            if (state.illust == null && state.pages.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "标题 / 作者 / 标签需要访问 pixiv.net，当前网络拿不到，不影响看图与下载",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))
            Body(state, actions, onOpenPreview)

            // 有结果才出现「全部保存」；没搜索时整块隐藏
            if (state.pages.isNotEmpty()) {
                BottomBar(state, actions.onSaveAll)
            }
        }
    }

    if (showHistory) {
        HistoryDialog(
            history = state.history,
            onPick = { id ->
                actions.onHistoryPick(id)
                showHistory = false
            },
            onRemove = actions.onHistoryRemove,
            onClear = actions.onHistoryClear,
            onDismiss = { showHistory = false },
        )
    }

    // 检查更新：发现新版本 → 确认下载；下载中 → 进度
    if (state.updateLatest.isNotEmpty()) {
        if (state.updateProgress in 0..99) {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("正在下载 v${state.updateLatest}") },
                text = {
                    Column {
                        LinearProgressIndicator(
                            progress = { state.updateProgress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "${state.updateProgress}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = { },
            )
        } else {
            AlertDialog(
                onDismissRequest = actions.onDismissUpdate,
                title = { Text("发现新版本 v${state.updateLatest}") },
                text = {
                    Text(
                        text = "当前 v${BuildConfig.VERSION_NAME}，下载完成后会直接唤起系统安装器。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                confirmButton = {
                    TextButton(onClick = actions.onDownloadUpdate) { Text("下载并安装") }
                },
                dismissButton = {
                    TextButton(onClick = actions.onDismissUpdate) { Text("以后再说") }
                },
            )
        }
    }

    // 索引越界（重新解析后页数变少）就别硬开，直接当没打开
    previewIndex?.takeIf { it in state.pages.indices }?.let { at ->
        PreviewOverlay(
            pages = state.pages,
            startIndex = at,
            saving = state.saving,
            onClose = onClosePreview,
            onSave = actions.onSaveOne,
        )
    }
}

@Composable
private fun Header(onOpenHistory: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "P站看图",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "作品 ID → 高清原图 · v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onOpenHistory) {
            Text("历史")
        }
    }
}

@Composable
private fun InputBlock(
    state: UiState,
    onInput: (String) -> Unit,
    onExt: (String) -> Unit,
) {
    OutlinedTextField(
        value = state.input,
        onValueChange = onInput,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text("请输入id") },
        trailingIcon = {
            if (state.input.isNotEmpty()) {
                IconButton(onClick = { onInput("") }) {
                    Icon(Icons.Default.Clear, contentDescription = "清空")
                }
            }
        },
    )
    Row(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EXTS.forEach { ext ->
            FilterChip(
                selected = state.ext == ext,
                onClick = { onExt(ext) },
                label = { Text(ext) },
                enabled = !state.saving,
            )
        }
    }
}

@Composable
private fun InfoCard(info: IllustInfo, onOpenAuthor: (Long) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = info.title.ifBlank { "（标题拿不到）" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))

            // 作者名做成链接：点一下交给 pixiv App 的作者主页
            val canOpenAuthor = info.userId > 0L
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = info.user.ifBlank { "未知作者" },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (canOpenAuthor) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = if (canOpenAuthor) TextDecoration.Underline else null,
                    modifier = Modifier
                        .then(
                            if (canOpenAuthor) Modifier.clickable { onOpenAuthor(info.userId) }
                            else Modifier,
                        )
                        .padding(end = 6.dp),
                )
                Text(
                    text = buildString {
                        if (info.pageCount > 0) append("${info.pageCount} 页")
                        if (info.date.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(info.date)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (info.tags.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = info.tags.take(8).joinToString("  ") { "#$it" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.Body(
    state: UiState,
    actions: MainActions,
    onOpen: (Int) -> Unit,
) {
    if (state.pages.isEmpty()) {
        EmptyState(state, Modifier.weight(1f))
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(108.dp),
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(state.pages) { index, page ->
            // 格子比例跟着原图走：不再把竖图裁成方块，也不给横图留一大片黑边
            var ratio by remember(page.url) { mutableFloatStateOf(0.72f) }
            Box(
                modifier = Modifier
                    .aspectRatio(ratio)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onOpen(index) },
            ) {
                AsyncImage(
                    model = page.url,
                    contentDescription = "第 ${index + 1} 页",
                    contentScale = ContentScale.Fit,
                    onSuccess = { st ->
                        val s = st.painter.intrinsicSize
                        if (s.width > 1f && s.height > 1f) {
                            ratio = (s.width / s.height).coerceIn(0.6f, 1.4f)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                Text(
                    text = "${index + 1}",
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyState(
    state: UiState,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 24.dp),
        ) {
            Text(
                text = if (state.loading) "正在解析…" else "输入作品ID，立刻拿到原图",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** 历史记录弹窗：点条目回显到输入框，右侧垃圾桶删单条，底部「全部清除」 */
@Composable
private fun HistoryDialog(
    history: List<Long>,
    onPick: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("历史记录") },
        text = {
            if (history.isEmpty()) {
                Text(
                    text = "还没有搜索记录",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(history) { id ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = id.toString(),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onPick(id) }
                                    .padding(vertical = 12.dp),
                            )
                            IconButton(onClick = { onRemove(id) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "删除这条",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
        dismissButton = {
            TextButton(onClick = onClear, enabled = history.isNotEmpty()) {
                Text("全部清除")
            }
        },
    )
}

@Composable
private fun BottomBar(state: UiState, onSaveAll: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onSaveAll,
            // 防重入交给 ViewModel 的 saving 判断，这里只挡空列表，
            // 否则保存中的进度文字会跟着变成灰底低对比
            enabled = state.pages.isNotEmpty(),
            modifier = Modifier.weight(1f),
        ) {
            if (state.saving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(8.dp))
                Text("保存中 ${state.savedCount}/${state.pages.size}")
            } else {
                Text("全部保存（${state.pages.size} 张）")
            }
        }
    }
}

// ---------------------------------------------------------------- Preview
// Android Studio 右侧 Compose Preview 直接看，不用装机。
// 底色和 Theme.kt 的 background 对齐，改主题时顺手改这里。

private const val PREVIEW_BG = 0xFF0E1116L

@Preview(name = "结果页", widthDp = 392, heightDp = 846, showBackground = true, backgroundColor = PREVIEW_BG)
@Composable
private fun PreviewResult() {
    PStationTheme {
        MainScreenContent(
            state = UiState(
                input = "82775556",
                ext = "jpg",
                currentId = 82775556L,
                illust = IllustInfo(
                    id = 82775556L,
                    title = "フブキちゃん",
                    user = "霜風",
                    tags = listOf("フブキ", "白上フブキ", "ホロライブ", "Vtuber"),
                    pageCount = 6,
                    date = "2020-07-05",
                ),
                pages = List(6) { i ->
                    PageRef(i + 1, "https://pixiv.re/82775556-${i + 1}.jpg", "https://pixiv.re")
                },
                history = listOf(82775556L, 80000000L, 81000000L),
            ),
            snackbarHostState = remember { SnackbarHostState() },
            actions = MainActions(),
            previewIndex = null,
            onOpenPreview = {},
            onClosePreview = {},
        )
    }
}

@Preview(name = "空态", widthDp = 392, heightDp = 846, showBackground = true, backgroundColor = PREVIEW_BG)
@Composable
private fun PreviewEmpty() {
    PStationTheme {
        MainScreenContent(
            state = UiState(
                history = listOf(82775556L, 80000000L, 81000000L, 87000000L, 88000000L),
            ),
            snackbarHostState = remember { SnackbarHostState() },
            actions = MainActions(),
            previewIndex = null,
            onOpenPreview = {},
            onClosePreview = {},
        )
    }
}

@Preview(name = "全屏预览", widthDp = 392, heightDp = 846, showBackground = true, backgroundColor = PREVIEW_BG)
@Composable
private fun PreviewOverlayState() {
    PStationTheme {
        MainScreenContent(
            state = UiState(
                input = "82775556",
                ext = "jpg",
                currentId = 82775556L,
                pages = List(6) { i ->
                    PageRef(i + 1, "https://pixiv.re/82775556-${i + 1}.jpg", "https://pixiv.re")
                },
            ),
            snackbarHostState = remember { SnackbarHostState() },
            actions = MainActions(),
            previewIndex = 1,
            onOpenPreview = {},
            onClosePreview = {},
        )
    }
}