package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A short line for each of the pages [names], the current page's long, as at the top of the full
 * player. [position] is the page shown, from 0, and follows the finger between two pages: the lines
 * stretch as the pages are swiped. [current] is the page settled on, for screen readers. Tap a line
 * to go to its page.
 */
@Composable
internal fun PageLines(
    names: List<String>,
    color: Color,
    position: () -> Float,
    current: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .semantics { names.getOrNull(current)?.let { stateDescription = it } }
            .padding(horizontal = 9.dp),
    ) {
        names.forEachIndexed { index, name ->
            Box(
                Modifier
                    .clickable(role = Role.Button, onClickLabel = name, interactionSource = null, indication = null) {
                        onSelect(index)
                    }
                    .padding(horizontal = 3.dp, vertical = 8.dp)
                    .layout { measurable, _ ->
                        val active = (1f - abs(position() - index)).coerceIn(0f, 1f)
                        val width = lerp(8.dp.toPx(), 24.dp.toPx(), active).roundToInt()
                        val height = 4.dp.roundToPx()
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout(width, height) { placeable.place(0, 0) }
                    }
                    .graphicsLayer {
                        val active = (1f - abs(position() - index)).coerceIn(0f, 1f)
                        alpha = lerp(0.3f, 0.75f, active)
                    }
                    .background(color, CircleShape),
            )
        }
    }
}
