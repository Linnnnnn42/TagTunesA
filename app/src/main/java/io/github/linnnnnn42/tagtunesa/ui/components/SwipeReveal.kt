package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp

/** Width of the gradient that fades out what the overlaid buttons cover. */
private val OverlayFade = 32.dp

/**
 * A list row whose action buttons are hidden behind it: swipe the row left to reveal them,
 * swipe right (or set [revealed] to false) to hide them again. [revealed] is hoisted so a list can
 * keep only one row open, or open them all in an "edit mode".
 *
 * By default the row slides left to uncover the actions. With [overlay] the row stays put and the
 * actions slide in over its trailing edge instead — better for short rows whose leading content
 * (like a tag name) would otherwise be pushed off screen.
 *
 * [accessibilityActions] expose the hidden actions to screen readers without swiping.
 */
@Composable
fun SwipeRevealItem(
    revealed: Boolean,
    onRevealedChange: (Boolean) -> Unit,
    actions: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    swipeEnabled: Boolean = true,
    overlay: Boolean = false,
    overlayBackground: Color = MaterialTheme.colorScheme.surface,
    accessibilityActions: List<CustomAccessibilityAction> = emptyList(),
    content: @Composable () -> Unit,
) {
    var actionsWidth by remember { mutableIntStateOf(0) }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val settle = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

    LaunchedEffect(revealed, actionsWidth) {
        offset.animateTo(if (revealed) -actionsWidth.toFloat() else 0f, settle)
    }

    val actionsRow = @Composable { boxScope: androidx.compose.foundation.layout.BoxScope ->
        with(boxScope) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .onSizeChanged { actionsWidth = it.width }
                    .then(
                        if (overlay) {
                            // Slide in from the right edge, over the row's trailing content. A
                            // gradient ahead of the buttons fades out what they cover, so text
                            // under them dissolves instead of ending at a hard edge.
                            Modifier
                                .offset { IntOffset((actionsWidth + offset.value).roundToInt(), 0) }
                                .drawBehind {
                                    // Hidden, the fade would still lie over the row's trailing
                                    // edge, showing on a row whose background differs from the
                                    // overlay's (a selected one). Opaque while sliding, so what the
                                    // buttons cover stays covered.
                                    if (offset.value == 0f) return@drawBehind
                                    val fade = OverlayFade.toPx()
                                    drawRect(
                                        Brush.horizontalGradient(
                                            0f to overlayBackground.copy(alpha = 0f),
                                            1f to overlayBackground,
                                            startX = -fade,
                                            endX = 0f,
                                        ),
                                        topLeft = Offset(-fade, 0f),
                                        size = Size(fade, size.height),
                                    )
                                    drawRect(overlayBackground)
                                }
                        } else {
                            Modifier
                        },
                    )
                    .graphicsLayer {
                        alpha = if (actionsWidth == 0) 0f else (-offset.value / actionsWidth).coerceIn(0f, 1f)
                    },
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        if (!overlay) actionsRow(this)
        Box(
            modifier = Modifier
                .offset { IntOffset(if (overlay) 0 else offset.value.roundToInt(), 0) }
                .semantics { if (accessibilityActions.isNotEmpty()) customActions = accessibilityActions }
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = swipeEnabled,
                    state = rememberDraggableState { delta ->
                        // Undispatched: the move lands at once, so a move still queued when the finger lifts
                        // can't cancel the settling animation and leave it stuck halfway.
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            offset.snapTo((offset.value + delta).coerceIn(-actionsWidth.toFloat(), 0f))
                        }
                    },
                    onDragStopped = { velocity ->
                        val open = if (abs(velocity) > 600f) velocity < 0 else offset.value < -actionsWidth / 2f
                        onRevealedChange(open)
                        offset.animateTo(if (open) -actionsWidth.toFloat() else 0f, settle)
                    },
                ),
        ) {
            content()
        }
        if (overlay) actionsRow(this)
    }
}
