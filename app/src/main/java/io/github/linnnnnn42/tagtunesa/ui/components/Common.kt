package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import io.github.linnnnnn42.tagtunesa.R
import java.io.File

/** Album cover, or a music-note placeholder when the song has none. */
@Composable
fun CoverArt(
    path: String?,
    modifier: Modifier = Modifier,
    corner: Dp = 10.dp,
    placeholderTint: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
    placeholderBackground: Color = MaterialTheme.colorScheme.surfaceVariant,
    /** Hide the image from screen readers when the surrounding content already describes it. */
    decorative: Boolean = false,
    /**
     * Load the image this many pixels wide and high, whatever size it is laid out at. Otherwise it
     * loads at its size when first laid out and keeps that: a cover that loads small and then
     * grows (the player's, as it moves between pages) would stay blurry.
     */
    loadSizePx: Int? = null,
) {
    val shape = RoundedCornerShape(corner)
    if (path != null) {
        val context = LocalPlatformContext.current
        val model: Any = remember(path, loadSizePx) {
            if (loadSizePx == null) File(path) else ImageRequest.Builder(context).data(File(path)).size(loadSizePx).build()
        }
        AsyncImage(
            model = model,
            contentDescription = if (decorative) null else stringResource(R.string.player_cover),
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape),
        )
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(placeholderBackground),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = placeholderTint,
                modifier = Modifier.fillMaxSize(0.5f),
            )
        }
    }
}

/**
 * Large tab title with a big tilted, faded icon peeking from the right edge — the visual signature
 * of the original app's tab headers. Double-tapping it (status bar area included) calls
 * [onDoubleTap], which the tabs use to jump back to the top of their list. With [progress] a thin
 * progress line runs along its bottom edge, like the floating player's.
 */
@Composable
fun TabHeader(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onDoubleTap: (() -> Unit)? = null,
    progress: (() -> Float)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val primary = MaterialTheme.colorScheme.primary
    val currentOnDoubleTap by rememberUpdatedState(onDoubleTap)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { currentOnDoubleTap?.invoke() })
            }
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ),
            )
            .statusBarsPadding()
            .height(112.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = primary.copy(alpha = 0.18f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(132.dp)
                .offset(x = 28.dp, y = 10.dp)
                .rotate(-15f),
        )
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 24.dp, end = 120.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                color = primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            content = actions,
        )
        if (progress != null) {
            // Inset by the corner radius, so it runs along the straight part of the bottom edge.
            PlainProgressBar(
                progress = progress,
                trackColor = primary.copy(alpha = 0.15f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 28.dp)
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }
    }
}

/**
 * Scrolls to the first item. A long way down, it jumps most of the distance first so the
 * animation stays short.
 */
suspend fun LazyListState.scrollToTop() {
    if (firstVisibleItemIndex > 20) scrollToItem(20)
    animateScrollToItem(0)
}

/**
 * A plain progress bar: the filled part on its track, without Material's gap between the two or
 * the dot it draws at the end of the track.
 */
@Composable
fun PlainProgressBar(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    trackColor: Color = ProgressIndicatorDefaults.linearTrackColor,
) {
    LinearProgressIndicator(
        progress = progress,
        modifier = modifier,
        trackColor = trackColor,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** Small animated equalizer shown next to the song that is playing. */
@Composable
fun PlayingBars(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "bars")
    val phases = listOf(0, 180, 360).map { delay ->
        transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 520, delayMillis = delay),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar$delay",
        )
    }
    val heights = phases.map { if (playing) it.value else 0.3f }
    Canvas(modifier = modifier.size(16.dp)) {
        val barWidth = size.width / 5
        heights.forEachIndexed { i, fraction ->
            val h = size.height * fraction
            drawRoundRect(
                color = color,
                topLeft = Offset(x = barWidth * (i * 2), y = size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2),
            )
        }
    }
}

fun formatDuration(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0) / 1000)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.Rounded.MusicNote) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(56.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
