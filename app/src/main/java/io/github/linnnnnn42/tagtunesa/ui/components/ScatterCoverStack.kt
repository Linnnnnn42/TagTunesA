package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.linnnnnn42.tagtunesa.domain.CoverScatter

private val StackShape = RoundedCornerShape(14.dp)

/**
 * Covers piled up like records on a table, the first on top, each a little turned. With
 * [progress] away from 0 they scatter (see [CoverScatter]): up for positive values, down for
 * negative ones, [flyDistance] being how far they get at ±1. [progress] is read while drawing
 * only, so a moving stack doesn't recompose. Without covers a single placeholder lies there.
 */
@Composable
fun ScatterCoverStack(
    covers: List<String>,
    seed: Long,
    progress: () -> Float,
    coverSize: Dp,
    flyDistance: Dp,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val loadSizePx = with(density) { coverSize.roundToPx() }
    val shown: List<String?> = covers.ifEmpty { listOf(null) }
    val count = shown.size
    Box(modifier.size(coverSize), contentAlignment = Alignment.Center) {
        shown.forEachIndexed { index, path ->
            key(path ?: "", index) {
                CoverArt(
                    path = path,
                    corner = 14.dp,
                    decorative = true,
                    loadSizePx = loadSizePx,
                    modifier = Modifier
                        .zIndex((count - index).toFloat())
                        .graphicsLayer {
                            val pose = CoverScatter.pose(index, count, progress(), seed)
                            val distance = flyDistance.toPx()
                            translationX = pose.x * distance
                            translationY = pose.y * distance
                            rotationZ = pose.rotation
                            alpha = pose.alpha
                            shape = StackShape
                            clip = true
                            shadowElevation = (if (index == 0) 10.dp else 4.dp).toPx() * pose.alpha
                        }
                        .size(coverSize),
                )
            }
        }
    }
}
