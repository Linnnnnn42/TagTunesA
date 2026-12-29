package io.github.linnnnnn42.tagtunesa.ui.player

import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.DisplayCutout
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import kotlin.math.max
import kotlin.math.min

/** How many points of an outline's shape its bounds are measured from. */
private const val OUTLINE_POINTS = 128

/**
 * The camera's hole a ring fits around, as the screen is turned now; null while there is none in the app's window
 * (see [cameraHole]). Follows the screen as it turns, also from one side to the other, which changes neither the
 * configuration nor the window's size.
 */
@Composable
internal fun rememberCamera(): State<CameraOnScreen?> {
    val view = LocalView.current
    val density = LocalDensity.current.density
    val reader = remember(view, density) { CameraReader(view, density) }
    DisposableEffect(reader) {
        reader.start()
        onDispose { reader.stop() }
    }
    return reader.camera
}

private class CameraReader(private val view: View, private val density: Float) {
    /** What the hole was last worked out from. */
    private data class Source(val cutout: DisplayCutout?, val rotation: Int, val screen: Size, val window: Rect)

    private var source: Source? = null
    val camera = mutableStateOf<CameraOnScreen?>(null)

    private val displays = view.context.getSystemService(DisplayManager::class.java)
    private val onLayout = ViewTreeObserver.OnGlobalLayoutListener { read() }
    private val onDisplay = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == view.display?.displayId) read()
        }
    }

    init {
        // At once, so that the ring isn't in the corner first.
        read()
    }

    fun start() {
        view.viewTreeObserver.addOnGlobalLayoutListener(onLayout)
        displays?.registerDisplayListener(onDisplay, Handler(Looper.getMainLooper()))
        read()
    }

    fun stop() {
        view.viewTreeObserver.removeOnGlobalLayoutListener(onLayout)
        displays?.unregisterDisplayListener(onDisplay)
    }

    private fun read() {
        // There are no cutouts before Android 9.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val display = view.display ?: return
        val size = Point()
        // Of the whole screen: the metrics of a window would be those of its part of a split one.
        @Suppress("DEPRECATION")
        display.getRealSize(size)
        val root = view.rootView
        val corner = IntArray(2).also(root::getLocationOnScreen)
        val at = Offset(corner[0].toFloat(), corner[1].toFloat())
        val now = Source(
            cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) display.cutout else root.rootWindowInsets?.displayCutout,
            rotation = display.rotation,
            screen = Size(size.x.toFloat(), size.y.toFloat()),
            window = Rect(at, Size(root.width.toFloat(), root.height.toFloat())),
        )
        if (now == source) return
        source = now
        camera.value = now.cutout?.let { found ->
            // Those of the window's own insets are in the window.
            val shift = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Offset.Zero else at
            val hole = found.onScreen(now, shift).cameraHole(density) ?: return@let null
            CameraOnScreen(hole, now.rotation, window = at)
                // On the other half of a split screen, say.
                .takeIf { now.window.contains(hole.center.turned(now.rotation, hole.screen)) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun DisplayCutout.onScreen(source: Source, shift: Offset) = ScreenCutout(
        screen = source.screen,
        rotation = source.rotation,
        // On the whole screen and turned with it, as the documentation has it.
        outline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) cutoutPath?.shapes().orEmpty() else emptyList(),
        bounds = boundingRects.map {
            Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()).translate(shift)
        },
        insets = Rect(safeInsetLeft.toFloat(), safeInsetTop.toFloat(), safeInsetRight.toFloat(), safeInsetBottom.toFloat()),
    )
}

/** The bounds of each shape in this path. Those the path itself tells also cover the points its curves are bent by. */
internal fun Path.shapes(): List<Rect> {
    val shapes = mutableListOf<Rect>()
    val measure = PathMeasure(this, true)
    val point = FloatArray(2)
    do {
        if (measure.length <= 0f) continue
        var bounds: Rect? = null
        for (i in 0 until OUTLINE_POINTS) {
            if (!measure.getPosTan(measure.length * i / OUTLINE_POINTS, point, null)) continue
            val (x, y) = point
            bounds = bounds?.let { Rect(min(it.left, x), min(it.top, y), max(it.right, x), max(it.bottom, y)) } ?: Rect(x, y, x, y)
        }
        bounds?.let { shapes += it }
    } while (measure.nextContour())
    return shapes
}
