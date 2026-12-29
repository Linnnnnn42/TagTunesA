package io.github.linnnnnn42.tagtunesa.ui.components

import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.linnnnnn42.tagtunesa.R

/**
 * What is hidden of a window's system bars. Several may ask at once (Zen mode's page and the player over it,
 * say): a bar is hidden while any of them wants it hidden, and only what changes is told to the window, so
 * a bar that one stops hiding as another begins to doesn't flash. Types are those of [WindowInsetsCompat.Type].
 */
@Stable
internal class HiddenBars(private val onHide: (types: Int) -> Unit, private val onShow: (types: Int) -> Unit) {
    private val wishes = mutableMapOf<Any, Int>()

    /** The bars hidden now. */
    var types by mutableIntStateOf(0)
        private set

    /** [who] wants these bars hidden from now on, and no others; 0 for none. */
    fun ask(who: Any, types: Int) {
        if (types == 0) wishes -= who else wishes[who] = types
        val before = this.types
        val now = wishes.values.fold(0) { all, one -> all or one }
        if (now == before) return
        this.types = now
        (now and before.inv()).let { if (it != 0) onHide(it) }
        (before and now.inv()).let { if (it != 0) onShow(it) }
    }

    companion object {
        /** The one of [window], kept with it. A swipe from the edge shows its bars for a moment. */
        fun of(window: Window): HiddenBars {
            val view = window.decorView
            (view.getTag(R.id.hidden_bars) as? HiddenBars)?.let { return it }
            val controller = WindowCompat.getInsetsController(window, view)
            return HiddenBars(
                onHide = {
                    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(it)
                },
                onShow = controller::show,
            ).also { view.setTag(R.id.hidden_bars, it) }
        }
    }
}

/** Hides these bars of the app's window ([WindowInsetsCompat.Type]; 0 for none) for as long as it is there, see [HiddenBars]. */
@Composable
internal fun HideBars(types: Int) {
    val window = LocalActivity.current?.window ?: return
    val bars = remember(window) { HiddenBars.of(window) }
    val who = remember { Any() }
    SideEffect { bars.ask(who, types) }
    DisposableEffect(bars) { onDispose { bars.ask(who, 0) } }
}

/** Hides the status bar while [hidden]; a swipe from the edge shows it for a moment. */
@Composable
internal fun HideStatusBar(hidden: Boolean) = HideBars(if (hidden) WindowInsetsCompat.Type.statusBars() else 0)

/**
 * In a dialog or a sheet: the bars hidden in the app's window stay hidden. Such a window has bars of its own,
 * and those of the one in front count. It never shows them again as it leaves: its window is on the way out then,
 * but still in front, and they would flash.
 */
@Composable
internal fun KeepBarsHidden() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val app = LocalActivity.current?.window ?: return
    val types = remember(app) { HiddenBars.of(app) }.types
    val bars = remember(window) { HiddenBars.of(window) }
    val who = remember { Any() }
    SideEffect { bars.ask(who, types) }
}

/** The status bar's height, whether it shows or not. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun steadyStatusBarHeight(): Dp =
    WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()

/**
 * Room for the status bar, whether it shows or not: for the pages under one that hides it (see
 * [HideStatusBar]), which would jump otherwise as it slides away from over them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Modifier.steadyStatusBarsPadding(): Modifier =
    windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
