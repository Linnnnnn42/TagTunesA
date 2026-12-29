package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Between the containers under each other that make up a list: see [segmentShape]. */
internal val SegmentGap = 2.dp

/** Of one of several containers under each other, [SegmentGap] apart, that make up a list. */
internal fun segmentShape(isFirst: Boolean, isLast: Boolean): Shape {
    val top = if (isFirst) 16.dp else 4.dp
    val bottom = if (isLast) 16.dp else 4.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}
