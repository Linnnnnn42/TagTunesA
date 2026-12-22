package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.Xiaohan
import io.github.linnnnnn42.tagtunesa.domain.XiaohanState
import io.github.linnnnnn42.tagtunesa.playback.ZenService
import io.github.linnnnnn42.tagtunesa.playback.ZenState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/*
 * The nine-nines winter charts as pages of a running Zen session. Working out a chart's shapes and
 * painting them takes far longer than a frame, so it's done ahead, off the main thread: what never
 * changes, and each blossom or character both before any colour and fully coloured, become images.
 * All that is painted as the phase goes by is the one blossom or character being coloured.
 */

/** What a chart is painted for: a page of [size], what of it is [safe] to paint what matters in, and dark or light. */
internal data class XiaohanPageSpec(val size: Size, val safe: Rect, val density: Float, val dark: Boolean) {
    /** This, or null where [safe] is too small for a picture (a very low window): its ground stays bare then. */
    fun orNullIfTooSmall(): XiaohanPageSpec? = takeIf { min(safe.width, safe.height) >= MIN_SAFE * density }

    private companion object {
        /** In dp: the frame's margins and a little to show between them. */
        const val MIN_SAFE = 120f
    }
}

/**
 * The spec of a page of [size] with [safe] kept clear, in the theme; null for a page not laid out
 * yet, or too small.
 */
@Composable
internal fun rememberXiaohanPageSpec(size: IntSize, safe: PaddingValues): XiaohanPageSpec? {
    if (size.width == 0 || size.height == 0) return null
    val direction = LocalLayoutDirection.current
    val area = with(LocalDensity.current) {
        Rect(
            safe.calculateLeftPadding(direction).toPx(),
            safe.calculateTopPadding().toPx(),
            size.width - safe.calculateRightPadding(direction).toPx(),
            size.height - safe.calculateBottomPadding().toPx(),
        )
    }
    return XiaohanPageSpec(size.toSize(), area, LocalDensity.current.density, xiaohanDark()).orNullIfTooSmall()
}

/** Whether the charts are painted for dark mode. */
@Composable
internal fun xiaohanDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Paints a chart for one page. All but its ground: paper or silk, which the page lays under it. */
internal interface XiaohanPainter {
    /** Whether it paints anything besides the nine groups, with [drawStill]. */
    val hasStill: Boolean

    /** What never changes, under the groups. */
    fun DrawScope.drawStill() {}

    /** Where [group] (a blossom or a character) is on the page. */
    fun area(group: Int): Rect

    /** [group] as it is at [state]. */
    fun DrawScope.drawGroup(group: Int, state: XiaohanState)
}

/** A chart painted ahead for one page, see [paint]. */
internal class XiaohanPicture private constructor(
    private val painter: XiaohanPainter,
    private val still: ImageBitmap?,
    private val groups: List<Group>,
) {
    /** A blossom or character in its [area]: before any colour, and fully coloured. */
    private class Group(val area: IntRect, val blank: ImageBitmap, val full: ImageBitmap)

    /** Where [group] is on the page, in whole pixels. */
    fun area(group: Int): IntRect = groups[group].area

    /** Draws the chart at [state]; [drawColouring] draws the group being coloured, if one is. */
    fun DrawScope.drawChart(
        state: XiaohanState,
        drawColouring: DrawScope.(group: Int, state: XiaohanState) -> Unit = { group, state -> drawGroup(group, state) },
    ) {
        still?.let { drawImage(it) }
        groups.forEachIndexed { i, group ->
            when {
                state.filled >= (i + 1) * Xiaohan.PER_GROUP -> drawImage(group.full, group.area.topLeft.toOffset())
                state.filled + state.depth <= i * Xiaohan.PER_GROUP -> drawImage(group.blank, group.area.topLeft.toOffset())
                else -> drawColouring(i, state)
            }
        }
    }

    /** Paints [group] at [state] afresh. */
    fun DrawScope.drawGroup(group: Int, state: XiaohanState) = with(painter) { drawGroup(group, state) }

    companion object {
        /** Paints a chart with the painter from [painterFor], a few parts at a time, off the main thread. */
        suspend fun paint(spec: XiaohanPageSpec, painterFor: (XiaohanPageSpec) -> XiaohanPainter): XiaohanPicture =
            withContext(painting) {
                val painter = painterFor(spec)
                val density = Density(spec.density)
                val page = IntRect(0, 0, ceil(spec.size.width).toInt(), ceil(spec.size.height).toInt())
                val still = async { if (painter.hasStill) image(page, density) { with(painter) { drawStill() } } else null }
                val groups = List(Xiaohan.GROUPS) { i ->
                    async {
                        val area = painter.area(i).let {
                            IntRect(floor(it.left).toInt(), floor(it.top).toInt(), ceil(it.right).toInt(), ceil(it.bottom).toInt())
                        }
                        val blank = image(area, density) { with(painter) { drawGroup(i, BLANK) } }
                        ensureActive()
                        Group(area, blank, image(area, density) { with(painter) { drawGroup(i, FULL) } })
                    }
                }.awaitAll()
                XiaohanPicture(painter, still.await(), groups)
            }

        /** What [draw] draws on the page in [area], as an image. */
        private fun image(area: IntRect, density: Density, draw: DrawScope.() -> Unit): ImageBitmap {
            val image = ImageBitmap(area.width, area.height)
            CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), area.size.toSize()) {
                translate(-area.left.toFloat(), -area.top.toFloat()) { draw() }
            }
            image.prepareToDraw()
            return image
        }

        /** Shared by the charts. Not on every core: the page is animating meanwhile. */
        private val painting = Dispatchers.Default.limitedParallelism(3)
        private val BLANK = Xiaohan.at(0f)
        private val FULL = Xiaohan.at(1f)
    }
}

/**
 * The chart for [spec], painted off the main thread with the painter from [painterFor] once it is
 * [wanted], and kept from then on; null until it's ready.
 */
@Composable
internal fun rememberXiaohanPicture(
    spec: XiaohanPageSpec?,
    wanted: Boolean,
    painterFor: (XiaohanPageSpec) -> XiaohanPainter,
): XiaohanPicture? {
    var painted by remember { mutableStateOf<Pair<XiaohanPageSpec, XiaohanPicture>?>(null) }
    // Once wanted, it's finished even if the page is swiped away from meanwhile.
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(wanted) { if (wanted) started = true }
    LaunchedEffect(spec, started) {
        if (started && spec != null && painted?.first != spec) painted = spec to XiaohanPicture.paint(spec, painterFor)
    }
    return painted?.takeIf { it.first == spec }?.second
}

/**
 * A winter chart as a style's page: nothing but the picture, over the whole screen, on the ground
 * [drawGround] draws. The [picture] fades in on it if it wasn't ready. Coloured the same in focus and
 * in a rest. Screen readers hear the phase and how much of it has gone.
 */
@Composable
internal fun ZenChartPage(
    session: ZenState,
    covered: Boolean,
    picture: XiaohanPicture?,
    drawGround: DrawScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown = rememberZenShown(session, units = Xiaohan.UNITS, running = !covered)
    val progress = shown.progress
    // Only a step that can be seen draws the page again: in a short phase progress moves every frame.
    val state = remember(progress) { derivedStateOf { Xiaohan.stepped(progress.value) } }
    // In whole percent: a screen reader needn't hear of every redraw.
    val percent by remember(progress) { derivedStateOf { (progress.value * 100).toInt() } }
    val description = stringResource(R.string.zen_chart_description, ZenService.statusLine(LocalContext.current, shown.state))
    val alpha = remember { Animatable(if (picture != null) 1f else 0f) }
    LaunchedEffect(picture != null) { if (picture != null) alpha.animateTo(1f, tween(FADE_IN_MS)) else alpha.snapTo(0f) }
    Box(
        modifier.semantics {
            contentDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo(percent / 100f, 0f..1f)
        },
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    // Its texture is worked out for every pixel: once is enough.
                    val ground = obtainGraphicsLayer().apply {
                        compositingStrategy = CompositingStrategy.Offscreen
                        record { drawGround() }
                    }
                    onDrawBehind { drawLayer(ground) }
                },
        )
        if (picture != null) {
            Spacer(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { this.alpha = alpha.value }
                    .drawWithCache {
                        // The group being coloured, painted again only when its colour has moved on.
                        val colouring = obtainGraphicsLayer().apply { compositingStrategy = CompositingStrategy.Offscreen }
                        var painted: XiaohanState? = null
                        onDrawBehind {
                            with(picture) {
                                drawChart(state.value) { group, now ->
                                    if (now != painted) {
                                        val area = area(group)
                                        colouring.topLeft = area.topLeft
                                        // The layer's own record, with the page's density: DrawScope's, the short
                                        // one, makes the scope its own density, and reading it never ends.
                                        colouring.record(this@drawWithCache, layoutDirection, area.size) {
                                            translate(-area.left.toFloat(), -area.top.toFloat()) { drawGroup(group, now) }
                                        }
                                        painted = now
                                    }
                                    drawLayer(colouring)
                                }
                            }
                        }
                    },
            )
        }
    }
}

private const val FADE_IN_MS = 400
