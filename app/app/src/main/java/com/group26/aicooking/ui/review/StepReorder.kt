package com.group26.aicooking.ui.review

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.group26.aicooking.R

internal fun stepListKey(id: String) = "step:$id"

internal class StepReorder(private val list: LazyListState, private val move: (String, String) -> Unit) {
    var draggedId by mutableStateOf<String?>(null)
        private set
    private var top by mutableFloatStateOf(0f)
    private var pendingIndex: Int? = null

    fun start(id: String) {
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == stepListKey(id) } ?: return
        top = item.offset.toFloat()
        pendingIndex = null
        draggedId = id
    }

    fun dragBy(pixels: Float) {
        if (draggedId == null) return
        top += pixels
        moveIfCrossed()
    }

    fun finish() {
        draggedId = null
        pendingIndex = null
    }

    fun itemOffset(id: String): Modifier = if (draggedId == id) Modifier.zIndex(1f).graphicsLayer {
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == stepListKey(id) }
        translationY = if (item == null) 0f else top - item.offset
        shadowElevation = 6.dp.toPx()
    } else Modifier

    fun scrollDirection(edge: Float): Float {
        val viewport = list.layoutInfo
        val start = viewport.viewportStartOffset + edge
        val end = viewport.viewportEndOffset - edge
        return when {
            top < start -> ((top - start) / edge).coerceIn(-1f, 0f)
            top > end -> ((top - end) / edge).coerceIn(0f, 1f)
            else -> 0f
        }
    }

    fun moveIfCrossed() {
        val id = draggedId ?: return
        val visible = list.layoutInfo.visibleItemsInfo
        val dragged = visible.firstOrNull { it.key == stepListKey(id) } ?: return
        if (pendingIndex?.let { it != dragged.index } == true) return
        val center = top + dragged.size / 2f
        val targets = visible.filter { it.index != dragged.index && (it.key as? String)?.startsWith("step:") == true }
        val target = if (top > dragged.offset) targets.lastOrNull {
            it.index > dragged.index && center >= it.offset + it.size / 2f
        } else targets.firstOrNull {
            it.index < dragged.index && center <= it.offset + it.size / 2f
        }
        if (target != null) {
            pendingIndex = target.index
            move(id, (target.key as String).removePrefix("step:"))
        }
    }
}

@Composable
internal fun rememberStepReorder(list: LazyListState, onMove: (String, String) -> Unit): StepReorder {
    val move by rememberUpdatedState(onMove)
    val reorder = remember(list) { StepReorder(list) { id, target -> move(id, target) } }
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    val speed = with(LocalDensity.current) { 540.dp.toPx() }
    LaunchedEffect(reorder.draggedId, edge, speed) {
        val id = reorder.draggedId ?: return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (reorder.draggedId == id) {
            val now = withFrameNanos { it }
            val elapsed = (now - previous).coerceAtMost(32_000_000L) / 1_000_000_000f
            val delta = speed * elapsed * reorder.scrollDirection(edge)
            if (delta != 0f) list.scrollBy(delta)
            reorder.moveIfCrossed()
            previous = now
        }
    }
    return reorder
}

@Composable
internal fun StepReorderHandle(id: String, number: Int, previousId: String?, nextId: String?, enabled: Boolean,
    reorder: StepReorder, onMove: (String, String) -> Unit) {
    if (previousId == null && nextId == null) return
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton({ menu = true }, Modifier.size(48.dp).testTag("reorder-$id").then(
            if (!enabled) Modifier else Modifier.pointerInput(reorder, id) {
                detectDragGestures(
                    onDragStart = { reorder.start(id) },
                    onDragCancel = reorder::finish,
                    onDragEnd = reorder::finish,
                    onDrag = { change, amount ->
                        change.consume()
                        reorder.dragBy(amount.y)
                    })
            }),
            enabled = enabled) {
            Icon(Icons.Default.Menu, stringResource(R.string.review_reorder_step, number),
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = menu && enabled, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.personal_up)) }, enabled = previousId != null,
                onClick = { menu = false; previousId?.let { onMove(id, it) } })
            DropdownMenuItem(text = { Text(stringResource(R.string.personal_down)) }, enabled = nextId != null,
                onClick = { menu = false; nextId?.let { onMove(id, it) } })
        }
    }
}
