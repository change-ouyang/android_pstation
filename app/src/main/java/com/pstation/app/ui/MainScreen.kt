package com.pstation.app.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.pstation.app.PixivViewModel
import com.pstation.app.UiState
import com.pstation.app.data.IllustInfo
import com.pstation.app.data.PageRef

private val EXTS = listOf("jpg", "png", "gif")

@Composable
fun MainScreen(vm: PixivViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var previewAt by remember { mutableStateOf<Int?>(null) }

    // 换作品时把旧预览关掉，别拿旧索引去看新列表
    LaunchedEffect(state.currentId) {
        previewAt = null
    }

    LaunchedEffect(state.message) {
        val msg = state.message
        if (msg != null) {
            snackbar.showSnackbar(msg)
            vm.consumeMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Header()
            Spacer(Modifier.height(14.dp))
            InputBlock(state, vm)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = vm::query,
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
                InfoCard(info)
            }

            Spacer(Modifier.height(12.dp))
            Body(state, vm) { index -> previewAt = index }

            BottomBar(state, vm)
        }
    }

    previewAt?.let { at ->
        PreviewOverlay(
            pages = state.pages,
            startIndex = at,
            onClose = { previewAt = null },
            onSave = vm::saveOne,
        )
    }
}

@Composable
private fun Header() {
    Column {
        Text(
            text = "P站看图",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "作品 ID → 高清原图 · 三镜像自动切换 · 免登录",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InputBlock(state: UiState, vm: PixivViewModel) {
    OutlinedTextField(
        value = state.input,
        onValueChange = vm::onInput,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text("作品ID / pixiv 链接") },
        placeholder = { Text("82775556 或 artworks/82775556") },
        trailingIcon = {
            if (state.input.isNotEmpty()) {
                IconButton(onClick = { vm.onInput("") }) {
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
                onClick = { vm.setExt(ext) },
                label = { Text(ext) },
                enabled = !state.saving,
            )
        }
    }
}

@Composable
private fun InfoCard(info: IllustInfo) {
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
            Text(
                text = buildString {
                    append(info.user.ifBlank { "未知作者" })
                    if (info.pageCount > 0) append(" · ${info.pageCount} 页")
                    if (info.date.isNotBlank()) append(" · ${info.date}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
private fun ColumnScope.Body(state: UiState, vm: PixivViewModel, onOpen: (Int) -> Unit) {
    if (state.pages.isEmpty()) {
        EmptyState(state, vm, Modifier.weight(1f))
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
            Box(
                modifier = Modifier
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onOpen(index) },
            ) {
                AsyncImage(
                    model = page.url,
                    contentDescription = "第 ${index + 1} 页",
                    contentScale = ContentScale.Crop,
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
private fun EmptyState(state: UiState, vm: PixivViewModel, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 24.dp),
        ) {
            Text(
                text = if (state.loading) "正在探测镜像…" else "输入作品ID，立刻拿到原图",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (state.history.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "最近查过",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.history.take(12)) { id ->
                        AssistChip(
                            onClick = {
                                vm.onInput(id.toString())
                                vm.query()
                            },
                            label = { Text(id.toString()) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomBar(state: UiState, vm: PixivViewModel) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = vm::saveAll,
            enabled = state.pages.isNotEmpty() && !state.saving,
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