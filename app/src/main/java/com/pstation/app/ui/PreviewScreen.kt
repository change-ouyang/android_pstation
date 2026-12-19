@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pstation.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.pstation.app.data.PageRef

/**
 * 全屏预览：左右滑动翻页 + 双指缩放 + 放大后拖动 + 单张保存。
 *
 * 两个关键点：
 * 1. 放大时必须立刻把 Pager 关掉，否则 Pager 会抢走横向拖动；状态在手势里同步回调，不走异步 Effect。
 * 2. 拖动要按缩放后的可视范围夹住偏移，否则图片被拖出视窗，看起来像「拖不动」。
 */
@Composable
fun PreviewOverlay(
    pages: List<PageRef>,
    startIndex: Int,
    saving: Boolean,
    onClose: () -> Unit,
    onSave: (PageRef) -> Unit,
    onRefresh: () -> Unit,
) {
    if (pages.isEmpty()) return

    val pagerState = rememberPagerState(
        initialPage = startIndex.coerceIn(0, pages.lastIndex),
    ) { pages.size }

    var zoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pages.size) {
        val last = pages.lastIndex
        if (last >= 0 && pagerState.currentPage > last) {
            pagerState.scrollToPage(last)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        zoomed = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            ZoomableImage(
                url = pages[index].url,
                onZoomChange = { isZoomed ->
                    if (index == pagerState.currentPage) zoomed = isZoomed
                },
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // 镜像偶尔会给旧缓存，发现图不对时点这里重新回源
            IconButton(onClick = onRefresh) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = "重新加载原图",
                    tint = Color.White,
                )
            }
            IconButton(
                onClick = { pages.getOrNull(pagerState.currentPage)?.let(onSave) },
                enabled = !saving,
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Icon(
                        Icons.Default.Download,
                        contentDescription = "保存这一张",
                        tint = Color.White,
                    )
                }
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
            }
        }

        Text(
            text = "${pagerState.currentPage + 1} / ${pages.size}",
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(24.dp),
        )
    }
}

@Composable
private fun ZoomableImage(url: String, onZoomChange: (Boolean) -> Unit) {
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }

    DisposableEffect(url) {
        onDispose { onZoomChange(false) }
    }

    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offset.x,
                translationY = offset.y,
            )
            .pointerInput(url) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }

                        // 单指且未放大 → 不消费，交给 Pager 翻页
                        if (pressed > 1 || scale > 1.01f) {
                            val next = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                            val pan = event.calculatePan()

                            scale = next
                            offset = if (next <= 1.01f) {
                                Offset.Zero
                            } else {
                                // 放大后最多拖到图片边缘：视野内可平移的范围 = 容器 × (scale - 1) / 2
                                val maxX = size.width * (next - 1f) / 2f
                                val maxY = size.height * (next - 1f) / 2f
                                Offset(
                                    (offset.x + pan.x).coerceIn(-maxX, maxX),
                                    (offset.y + pan.y).coerceIn(-maxY, maxY),
                                )
                            }

                            // 同一帧就通知出去，Pager 立刻禁用，避免下一段拖动被它抢走
                            onZoomChange(next > 1.01f)

                            event.changes.forEach { it.consume() }
                        }

                        if (event.changes.none { it.pressed }) break
                    }
                }
            },
    )
}