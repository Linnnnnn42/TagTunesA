package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Hides the status bar while [hidden]; a swipe from the edge shows it for a moment. */
@Composable
internal fun HideStatusBar(hidden: Boolean) {
    val window = LocalActivity.current?.window
    val view = LocalView.current
    DisposableEffect(hidden, window, view) {
        if (!hidden || window == null) return@DisposableEffect onDispose {}
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
        onDispose { controller.show(WindowInsetsCompat.Type.statusBars()) }
    }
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
