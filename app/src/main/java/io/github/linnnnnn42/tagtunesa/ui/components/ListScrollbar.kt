package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * A thin scrollbar for a lazy list of rows about the same height: shows how long the list is
 * and where in it the user is. It appears while the list scrolls and fades out shortly after.
 * Only an indicator; it can't be dragged. Place it over the list's right edge, as tall as the list.
 */
@Composable
fun ListScrollbar(state: LazyListState, color: Color, modifier: Modifier = Modifier) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collectLatest { scrolling ->
            if (scrolling) {
                shown.animateTo(1f, tween(150))
            } else {
                delay(800)
                shown.animateTo(0f, tween(300))
            }
        }
    }
    // Reads the scroll position only while drawing, so scrolling never recomposes.
    Canvas(modifier.fillMaxHeight().width(4.dp)) {
        val alpha = shown.value
        if (alpha == 0f) return@Canvas
        val info = state.layoutInfo
        val visible = info.visibleItemsInfo
        if (info.totalItemsCount == 0 || visible.isEmpty()) return@Canvas
        val rowHeight = visible.sumOf { it.size }.toFloat() / visible.size
        val viewport = info.viewportSize.height.toFloat()
        val content = rowHeight * info.totalItemsCount + info.beforeContentPadding + info.afterContentPadding
        if (content <= viewport) return@Canvas
        val scrolled = state.firstVisibleItemIndex * rowHeight + state.firstVisibleItemScrollOffset
        val fraction = (scrolled / (content - viewport)).coerceIn(0f, 1f)
        val thumb = (viewport / content * size.height).coerceIn(24.dp.toPx(), size.height)
        drawRoundRect(
            color = color.copy(alpha = color.alpha * alpha),
            topLeft = Offset(0f, fraction * (size.height - thumb)),
            size = Size(size.width, thumb),
            cornerRadius = CornerRadius(size.width / 2),
        )
    }
}
