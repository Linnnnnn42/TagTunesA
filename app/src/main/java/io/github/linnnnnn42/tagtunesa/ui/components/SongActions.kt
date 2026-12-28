package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R

/** What can be done with a song besides playing and tagging it: matching it with a platform, and editing it in Lyrico. */
internal object SongActions {
    val MatchIcon: ImageVector get() = Icons.Rounded.TravelExplore
    val LyricoIcon: ImageVector get() = Icons.Rounded.EditNote

    /** Of the match icon without a match. */
    const val UNMATCHED_ALPHA = 0.5f

    /** Of what can't be used now, though a tap says why. */
    const val GREYED_ALPHA = 0.38f

    /** For screen readers: where the song is matched, as [platform] says. */
    @Composable
    fun matchState(platform: String?): String =
        if (platform == null) stringResource(R.string.match_song_none) else stringResource(R.string.match_song_on, platform)

    /** For screen readers: null when there is nothing to say about it. */
    @Composable
    fun lyricoState(isInstalled: Boolean): String? = if (isInstalled) null else stringResource(R.string.lyrico_not_installed)
}

/** Opens what the song is on platforms: dim until it is matched, then bright with a small check. */
@Composable
internal fun MatchIconButton(
    /** The platform it is matched on, or null. */
    platform: String?,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isMatched = platform != null
    ActionIconButton(stringResource(R.string.match_song), SongActions.matchState(platform), onClick, modifier) {
        val tint = if (isMatched) color else color.copy(alpha = color.alpha * SongActions.UNMATCHED_ALPHA)
        Box {
            Icon(SongActions.MatchIcon, contentDescription = null, tint = tint, modifier = if (isMatched) Modifier.cutForCheck() else Modifier)
            if (isMatched) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(CheckOffset, CheckOffset)
                        .size(CheckSize),
                )
            }
        }
    }
}

/** Opens the song in Lyrico; greyed when that isn't installed, which [onClick] then says. */
@Composable
internal fun LyricoIconButton(isInstalled: Boolean, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ActionIconButton(stringResource(R.string.lyrico_edit), SongActions.lyricoState(isInstalled), onClick, modifier) {
        Icon(
            SongActions.LyricoIcon,
            contentDescription = null,
            tint = if (isInstalled) color else color.copy(alpha = color.alpha * SongActions.GREYED_ALPHA),
        )
    }
}

/** An icon alone, so a long press shows its [name]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionIconButton(name: String, state: String?, onClick: () -> Unit, modifier: Modifier, icon: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(name) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.semantics {
                contentDescription = name
                if (state != null) stateDescription = state
            },
            content = icon,
        )
    }
}

private val CheckSize = 14.dp
private val CheckOffset = 3.dp

/** Leaves the icon out around the check at its corner, so that the two stay apart on any background. */
private fun Modifier.cutForCheck(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val center = CheckOffset.toPx() - CheckSize.toPx() / 2
        drawCircle(
            Color.Black,
            radius = CheckSize.toPx() / 2 + 1.dp.toPx(),
            center = Offset(size.width + center, size.height + center),
            blendMode = BlendMode.Clear,
        )
    }
