package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * A flat chevron drawn like a drag handle, over a panel at the foot of a [RisingSheet]: points up
 * while the panel is folded away and bends down once it is shown. Drawn faintly in [color];
 * [label] says what a tap does.
 */
@Composable
internal fun MoreChevron(open: Boolean, color: Color, label: String, enabled: Boolean, onClick: () -> Unit) {
    val bend by animateFloatAsState(if (open) 1f else -1f, label = "moreChevron")
    val faint = color.copy(alpha = 0.35f)
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(width = 64.dp, height = 32.dp)
            .semantics { contentDescription = label },
    ) {
        Canvas(Modifier.size(width = 36.dp, height = 12.dp)) {
            val stroke = 4.dp.toPx()
            val rise = 3.dp.toPx() * bend
            val midY = size.height / 2
            val half = stroke / 2
            val path = Path().apply {
                moveTo(half, midY - rise)
                lineTo(size.width / 2, midY + rise)
                lineTo(size.width - half, midY - rise)
            }
            drawPath(path, faint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
