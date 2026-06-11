package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun <T> DragAndDropList(
    items: List<T>,
    onMove: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    lazyListState: LazyListState = rememberLazyListState(),
    itemContent: @Composable (T, Boolean) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var initiallySelectedElementY by remember { mutableStateOf(0f) }
    var currentElementY by remember { mutableStateOf(0f) }
    var scrollJob by remember { mutableStateOf<Job?>(null) }

    fun checkAndSwap(fingerY: Float) {
        val dragged = draggedIndex ?: return
        val layoutInfo = lazyListState.layoutInfo
        val itemInfo = layoutInfo.visibleItemsInfo.find { it.index == dragged } ?: return

        val currentItemY = itemInfo.offset.toFloat()
        val currentItemHeight = itemInfo.size.toFloat()
        val absoluteFingerY = currentItemY + fingerY

        val targetItem = layoutInfo.visibleItemsInfo.find { other ->
            other.index != dragged &&
            absoluteFingerY >= other.offset.toFloat() &&
            absoluteFingerY <= (other.offset.toFloat() + other.size.toFloat())
        }

        if (targetItem != null) {
            onMove(dragged, targetItem.index)
            draggedIndex = targetItem.index
        }
    }

    LazyColumn(
        state = lazyListState,
        modifier = modifier
            .pointerInput(items) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        val layoutInfo = lazyListState.layoutInfo
                        val clickedItem = layoutInfo.visibleItemsInfo.find { item ->
                            offset.y.toInt() in item.offset..(item.offset + item.size)
                        }
                        if (clickedItem != null) {
                            draggedIndex = clickedItem.index
                            initiallySelectedElementY = clickedItem.offset.toFloat()
                            currentElementY = clickedItem.offset.toFloat()
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragOffset += dragAmount
                        currentElementY += dragAmount.y

                        // Reorder check
                        checkAndSwap(dragOffset.y)

                        // Handle automatic scrolling during drag near list edges
                        val totalHeight = lazyListState.layoutInfo.viewportEndOffset / 6f
                        if (change.position.y < totalHeight) {
                            if (scrollJob == null || !scrollJob!!.isActive) {
                                scrollJob = coroutineScope.launch {
                                    lazyListState.animateScrollBy(-currentItemHeight(lazyListState, draggedIndex))
                                }
                            }
                        } else if (change.position.y > lazyListState.layoutInfo.viewportEndOffset - totalHeight) {
                            if (scrollJob == null || !scrollJob!!.isActive) {
                                scrollJob = coroutineScope.launch {
                                    lazyListState.animateScrollBy(currentItemHeight(lazyListState, draggedIndex))
                                }
                            }
                        }
                    },
                    onDragEnd = {
                        draggedIndex = null
                        dragOffset = Offset.Zero
                        scrollJob?.cancel()
                    },
                    onDragCancel = {
                        draggedIndex = null
                        dragOffset = Offset.Zero
                        scrollJob?.cancel()
                    }
                )
            }
    ) {
        itemsIndexed(items, key = { _, item -> item.hashCode() }) { index, item ->
            val isDragging = index == draggedIndex
            val scale by animateFloatAsState(if (isDragging) 1.04f else 1.0f, label = "drag_scale")
            val elevation by animateDpAsState(if (isDragging) 8.dp else 2.dp, label = "drag_elevation")

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        if (isDragging) {
                            translationY = dragOffset.y
                        }
                        scaleX = scale
                        scaleY = scale
                    }
                    .zIndex(if (isDragging) 1f else 0f)
                    .padding(vertical = 4.dp),
            ) {
                itemContent(item, isDragging)
            }
        }
    }
}

private fun currentItemHeight(state: LazyListState, index: Int?): Float {
    if (index == null) return 50f
    return state.layoutInfo.visibleItemsInfo.find { it.index == index }?.size?.toFloat() ?: 50f
}

private suspend fun LazyListState.animateScrollBy(value: Float) {
    scroll {
        scrollBy(value)
    }
}
