package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import io.github.linnnnnn42.tagtunesa.domain.XiaohanChart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Which winter chart a page shows, and one spreading over the other after a switch (see [show]). The
 * chart below is whole all the while, so nothing gets darker or flashes on the way.
 */
@Stable
internal class XiaohanSwitch(chart: XiaohanChart) {
    /** The chart that fills the page. */
    var below by mutableStateOf(chart)
        private set

    /** The one spreading over it, if one is. */
    var above by mutableStateOf<XiaohanChart?>(null)
        private set

    /** How, and how far, it spreads. */
    var spread: InkSpread? = null
        private set
    val progress = Animatable(0f)

    /** The last touch that switched, for the next chart to spread from; null for a switch without one. */
    var touched: Offset? = null

    /**
     * Goes over to [chart]: once it is [ready], it spreads as [spreadFrom] tells for the last touch, or
     * is there at once if not [animated]. If the page is on the way to the other one, it turns round
     * where it is. Cancelled, it stays there, for the next call to go on.
     */
    suspend fun show(chart: XiaohanChart, animated: Boolean, ready: () -> Boolean, spreadFrom: (Offset?) -> InkSpread) {
        if (chart == below) {
            if (above != null) progress.animateTo(0f, tween((SPREAD_MS * progress.value).roundToInt(), easing = SOAKING))
            above = null
            return
        }
        if (above == null) {
            snapshotFlow(ready).first { it }
            if (!animated) {
                below = chart
                return
            }
            val from = touched
            spread = withContext(Dispatchers.Default) { spreadFrom(from) }
            progress.snapTo(0f)
            above = chart
        }
        progress.animateTo(1f, tween((SPREAD_MS * (1 - progress.value)).roundToInt(), easing = SOAKING))
        below = chart
        above = null
    }

    private companion object {
        const val SPREAD_MS = 800

        /** Quick at first, then ever slower, as ink soaks. */
        val SOAKING = CubicBezierEasing(0.3f, 0.2f, 0.4f, 1f)
    }
}
