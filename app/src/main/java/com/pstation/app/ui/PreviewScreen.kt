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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch

/**
 * 全屏预览：左右滑动翻页 + 双指缩放 + 放大后拖动 + 箭头点击翻页 + 单张保存。
 *
 * 缩放手势和翻页手势会抢事件，所以这里不整体拦截：
 * 只有「多指」或「已放大」时才消费触摸（缩放/平移），其余情况把手势让给 Pager 去翻页。
 */
@Composable
fun PreviewOverlay(
    pages: List<PageRef>,
    startIndex: Int,
    onClose: () -> Unit,
    onSave: (PageRef) -> Unit,
) {
    if (pages.isEmpty()) return

    val pagerState = rememberPagerState(
        initialPage = startIndex.coerceIn(0, pages.lastIndex),
    ) { pages.size }
    val scope = rememberCoroutineScope()

    // 列表变短（换作品/重新解析）时把页码收回来
    LaunchedEffect(pages.size) {
        val last = pages.lastIndex
        if (last >= 0 && pagerState.currentPage > last) {
            pagerState.scrollToPage(last)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            ZoomableImage(pages[index].url)
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = { pages.getOrNull(pagerState.currentPage)?.let(onSave) }) {
                Icon(Icons.Default.Download, contentDescription = "保存这一张", tint = Color.White)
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

        // 箭头留着给不习惯滑动的场景
        if (pagerState.currentPage > 0) {
            IconButton(
                onClick = {
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(48.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "上一页",
                    tint = Color.White,
                )
            }
        }
        if (pagerState.currentPage < pages.lastIndex) {
            IconButton(
                onClick = {
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(48.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "下一页",
                    tint = Color.White,
                )
            }
        }
    }
}

@Composable
private fun ZoomableImage(url: String) {
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }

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

                        // 单指且未放大 → 一个都不消费，事件继续冒泡给 Pager 翻页
                        if (pressed > 1 || scale > 1.01f) {
                            val next = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                            scale = next
                            offset = if (next <= 1.01f) Offset.Zero else offset + event.calculatePan()
                            event.changes.forEach { it.consume() }
                        }

                        if (event.changes.none { it.pressed }) break
                    }
                }
            },
    )
}