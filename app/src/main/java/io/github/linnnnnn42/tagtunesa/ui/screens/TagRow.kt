package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.TagTreeRow
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.ui.AppTagSummary
import io.github.linnnnnn42.tagtunesa.ui.components.ArtistIcon
import io.github.linnnnnn42.tagtunesa.ui.components.CoverStack
import io.github.linnnnnn42.tagtunesa.ui.components.icon
import io.github.linnnnnn42.tagtunesa.ui.components.label
import io.github.linnnnnn42.tagtunesa.ui.components.SwipeRevealItem

/** Horizontal step between a tag and its sub-tags. */
private val IndentStep = 28.dp
private val RowStartPadding = 12.dp
private val IconSize = 32.dp

/** A parent's folder icon collapses it, so it gets a full-size touch target. */
private val IconTouchTarget = 48.dp
private val CardCorner = 20.dp

/**
 * One row of a tag tree card. Each root tag and its sub-tags form one rounded card, like a folder
 * tree in a file manager; rows are separate list items, so the card is drawn piecewise.
 */
@Composable
internal fun TagRow(
    tag: TagWithCount,
    row: TagTreeRow,
    firstInCard: Boolean,
    lastInCard: Boolean,
    totalSongs: Int,
    childCount: Int,
    covers: List<String>,
    coverPhaseMs: Long,
    coversPaused: () -> Boolean,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    selecting: Boolean,
    selected: Boolean,
    onToggleSelected: () -> Unit,
    onStartSelection: () -> Unit,
    revealed: Boolean,
    onRevealedChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val renameLabel = stringResource(R.string.tags_rename)
    val deleteLabel = stringResource(R.string.alert_delete)
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    val shape = RoundedCornerShape(
        topStart = if (firstInCard) CardCorner else 0.dp,
        topEnd = if (firstInCard) CardCorner else 0.dp,
        bottomStart = if (lastInCard) CardCorner else 0.dp,
        bottomEnd = if (lastInCard) CardCorner else 0.dp,
    )
    SwipeRevealItem(
        revealed = revealed,
        onRevealedChange = onRevealedChange,
        swipeEnabled = !selecting,
        overlayBackground = cardColor,
        // The other actions are in the tag's panel, which a tap opens.
        accessibilityActions = listOf(
            CustomAccessibilityAction(renameLabel) { onRename(); true },
            CustomAccessibilityAction(deleteLabel) { onDelete(); true },
        ),
        actions = {
            IconButton(onClick = onRename) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = renameLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.padding(end = 4.dp)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = deleteLabel,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp),
                )
            }
        },
        modifier = modifier
            .padding(start = 12.dp, end = 12.dp, top = if (firstInCard) 10.dp else 0.dp)
            .clip(shape)
            .background(cardColor),
    ) {
        TagRowContent(
            tag = tag,
            row = row,
            totalSongs = totalSongs,
            childCount = childCount,
            covers = covers,
            coverPhaseMs = coverPhaseMs,
            coversPaused = coversPaused,
            collapsed = collapsed,
            onToggleCollapsed = onToggleCollapsed,
            selecting = selecting,
            selected = selected,
            onToggleSelected = onToggleSelected,
            onClick = onOpen,
            onLongClick = onStartSelection,
            actionsShown = revealed,
            lastInCard = lastInCard,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TagRowContent(
    tag: TagWithCount,
    row: TagTreeRow,
    totalSongs: Int,
    childCount: Int,
    covers: List<String>,
    coverPhaseMs: Long,
    coversPaused: () -> Boolean,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    selecting: Boolean,
    selected: Boolean,
    onToggleSelected: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    actionsShown: Boolean,
    lastInCard: Boolean,
) {
    // The layout never changes when the buttons come and go: they slide over the row, fading out
    // what they cover, so the name doesn't re-wrap (and flicker) on the way. Only the covers fade:
    // out at once, and back in once the buttons are gone.
    val coverAlpha by animateFloatAsState(
        if (actionsShown) 0f else 1f,
        animationSpec = if (actionsShown) tween(durationMillis = 180) else tween(durationMillis = 220, delayMillis = 320),
        label = "coverAlpha",
    )
    val isRoot = row.depth == 0
    val expandedFolder = row.hasChildren && !collapsed
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val toggleLabel = stringResource(if (collapsed) R.string.tags_expand else R.string.tags_collapse, tag.name)
    val openLabel = stringResource(R.string.tag_panel_open)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // The selection highlight covers the whole row, card padding included.
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            // Card padding stays outside the area the tree lines are drawn in, so that the icon
            // sits exactly in the middle of it and lines of neighbouring rows meet.
            .padding(top = if (isRoot) 4.dp else 0.dp, bottom = if (lastInCard) 4.dp else 0.dp)
            .drawTreeLines(row, expandedFolder, lineColor)
            .then(
                if (selecting) {
                    Modifier.toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggleSelected() })
                } else {
                    Modifier.combinedClickable(
                        onClickLabel = openLabel,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                },
            )
            .padding(start = RowStartPadding + IndentStep * row.depth, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val colors = MaterialTheme.colorScheme
        val (iconBackground, iconTint) = when {
            tag.isGroup -> colors.tertiaryContainer to colors.onTertiaryContainer
            isRoot -> colors.primaryContainer to colors.onPrimaryContainer
            else -> colors.secondaryContainer to colors.onSecondaryContainer
        }
        // A parent's folder icon collapses and expands its sub-tags; the rest of the row opens the panel.
        val folderToggle = row.hasChildren && !selecting
        Box(
            modifier = Modifier
                .then(
                    if (folderToggle) {
                        Modifier
                            .touchTarget(IconTouchTarget, IconSize)
                            .clip(CircleShape)
                            // Long press starts selection here too, as anywhere on the row.
                            .combinedClickable(
                                role = Role.Button,
                                onClickLabel = toggleLabel,
                                onClick = onToggleCollapsed,
                                onLongClick = onLongClick,
                            )
                            .semantics { contentDescription = toggleLabel }
                            .padding((IconTouchTarget - IconSize) / 2)
                    } else {
                        Modifier
                    },
                )
                .size(IconSize)
                .background(iconBackground, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when {
                    row.hasChildren && collapsed -> Icons.Rounded.Folder
                    row.hasChildren -> Icons.Rounded.FolderOpen
                    tag.isGroup -> Icons.Rounded.Category
                    else -> Icons.Rounded.Sell
                },
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tag.name,
                    style = if (isRoot) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (tag.isGroup) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.tags_group_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onTertiaryContainer,
                        maxLines = 1,
                        modifier = Modifier
                            .background(colors.tertiaryContainer, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            val details = listOfNotNull(
                pluralStringResource(R.plurals.tags_song_count, totalSongs, totalSongs),
                pluralStringResource(R.plurals.tags_child_count, childCount, childCount).takeIf { childCount > 0 },
            )
            Text(
                details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // The action buttons slide in over this area when the row is revealed.
        if (selecting) {
            Spacer(Modifier.width(12.dp))
            Checkbox(checked = selected, onCheckedChange = null)
        } else if (covers.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            CoverStack(
                covers,
                phaseMs = coverPhaseMs,
                paused = coversPaused,
                // Read while drawing only, so the fade doesn't recompose the row.
                modifier = Modifier.graphicsLayer { alpha = coverAlpha },
            )
        }
    }
}

/**
 * One of the app's own tags at the top of the Tags tab, in a card of their own like a tag tree's.
 * Read-only: no swipe actions or selection. A tap shows its songs, or opens the panel of a tag
 * that songs can be given ([AppTag.onSongs]). While the user's tags are being selected it is
 * dimmed and can't be tapped.
 */
@Composable
internal fun AppTagRow(
    summary: AppTagSummary,
    firstInCard: Boolean,
    coverPhaseMs: Long,
    coversPaused: () -> Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) = AppRow(
    icon = summary.tag.icon,
    title = summary.tag.label(),
    subtitle = pluralStringResource(R.plurals.tags_song_count, summary.songCount, summary.songCount),
    firstInCard = firstInCard,
    lastInCard = false,
    enabled = enabled,
    onClickLabel = stringResource(if (summary.tag.onSongs) R.string.tag_panel_open else R.string.tag_panel_view_songs),
    onOpen = onOpen,
    modifier = modifier,
) {
    if (summary.covers.isNotEmpty()) {
        Spacer(Modifier.width(12.dp))
        CoverStack(summary.covers, phaseMs = coverPhaseMs, paused = coversPaused)
    }
}

/** The way to the artists' page, under the app's own tags in their card. [count] is null while it isn't known. */
@Composable
internal fun ArtistsRow(count: Int?, firstInCard: Boolean, enabled: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) = AppRow(
    icon = ArtistIcon,
    title = stringResource(R.string.artists),
    subtitle = count?.let { pluralStringResource(R.plurals.artist_split_count, it, it) }.orEmpty(),
    firstInCard = firstInCard,
    lastInCard = true,
    enabled = enabled,
    onClickLabel = null,
    onOpen = onOpen,
    modifier = modifier,
) {
    Spacer(Modifier.width(12.dp))
    Icon(
        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(24.dp),
    )
}

/** A row of the card with what the app itself provides, with [trailing] at its end. */
@Composable
private fun AppRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    firstInCard: Boolean,
    lastInCard: Boolean,
    enabled: Boolean,
    onClickLabel: String?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(
        topStart = if (firstInCard) CardCorner else 0.dp,
        topEnd = if (firstInCard) CardCorner else 0.dp,
        bottomStart = if (lastInCard) CardCorner else 0.dp,
        bottomEnd = if (lastInCard) CardCorner else 0.dp,
    )
    Row(
        modifier = modifier
            .padding(start = 12.dp, end = 12.dp, top = if (firstInCard) 10.dp else 0.dp)
            .clip(shape)
            .background(colors.surfaceContainerLow)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = onClickLabel, onClick = onOpen)
            .graphicsLayer { alpha = if (enabled) 1f else 0.38f }
            .padding(top = if (firstInCard) 4.dp else 0.dp, bottom = if (lastInCard) 4.dp else 0.dp)
            .padding(start = RowStartPadding, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(IconSize)
                .background(colors.primaryContainer, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

/**
 * Lays out what follows at [target] (a square at least as big as [size]) but takes up only [size]
 * in the row, centred on it: a touch target that reaches past a small icon without moving it.
 */
private fun Modifier.touchTarget(target: Dp, size: Dp): Modifier = layout { measurable, _ ->
    val targetPx = target.roundToPx()
    val sizePx = size.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(targetPx, targetPx))
    layout(sizePx, sizePx) {
        val offset = (sizePx - targetPx) / 2
        placeable.place(offset, offset)
    }
}

/**
 * Draws file-manager style connector lines: a vertical line under every ancestor that has more
 * children below this row, an elbow into this row's icon, and a line down from the icon of an
 * expanded folder to its first child.
 */
private fun Modifier.drawTreeLines(row: TagTreeRow, expandedFolder: Boolean, color: Color): Modifier =
    drawBehind {
        val stroke = 1.5.dp.toPx()
        val start = RowStartPadding.toPx()
        val step = IndentStep.toPx()
        val half = IconSize.toPx() / 2
        val centerY = size.height / 2
        fun columnX(level: Int) = start + level * step + half

        for (level in 0 until row.depth) {
            val x = columnX(level)
            val childIsLast = row.lastFlags[level]
            if (level < row.depth - 1) {
                // Pass-through line for an ancestor with more children further down.
                if (!childIsLast) drawLine(color, Offset(x, 0f), Offset(x, size.height), stroke)
            } else {
                // Elbow into this row: a tee, or a corner for the last child.
                drawLine(color, Offset(x, 0f), Offset(x, if (childIsLast) centerY else size.height), stroke)
                drawLine(color, Offset(x, centerY), Offset(columnX(level + 1) - half, centerY), stroke)
            }
        }
        if (expandedFolder) {
            val x = columnX(row.depth)
            drawLine(color, Offset(x, centerY + half), Offset(x, size.height), stroke)
        }
    }
