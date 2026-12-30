package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.PresetIndex
import io.github.linnnnnn42.tagtunesa.domain.TagCovers
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.CoverArt
import io.github.linnnnnn42.tagtunesa.ui.components.CoverStack
import io.github.linnnnnn42.tagtunesa.ui.components.TagRuleChip
import io.github.linnnnnn42.tagtunesa.ui.components.icon
import io.github.linnnnnn42.tagtunesa.ui.components.label

private val RowCoverSize = 52.dp
private val SwipeThreshold = 96.dp
private const val ROW_COVERS = 3
private const val ROW_RULE_TAGS = 4

/** The rows of the presets list: each letter's heading, then its presets (see [PresetIndex]). */
internal class PresetRows private constructor(val rows: List<Row>) {
    sealed interface Row {
        val key: String

        data class Header(val letter: String) : Row {
            override val key get() = "letter:$letter"
        }

        data class Item(val preset: PresetCard) : Row {
            override val key get() = "preset:${preset.id}"
        }
    }

    private val headers: Map<String, Int> =
        rows.withIndex().filter { it.value is Row.Header }.associate { (it.value as Row.Header).letter to it.index }

    /** The row to scroll to for a preset: its letter's heading when it's the first under it. */
    fun rowOf(presetId: Long?): Int? {
        val index = rows.indexOfFirst { it is Row.Item && it.preset.id == presetId }.takeIf { it >= 0 } ?: return null
        return if (rows.getOrNull(index - 1) is Row.Header) index - 1 else index
    }

    fun headerOf(letter: String): Int? = headers[letter]

    /** The first preset at or after row [index]. */
    fun presetAtOrAfter(index: Int): Long? =
        rows.drop(index).firstNotNullOfOrNull { (it as? Row.Item)?.preset?.id }

    companion object {
        /** [presets] must be sorted by letter, as the view model gives them. */
        fun of(presets: List<PresetCard>): PresetRows = PresetRows(
            buildList {
                var letter: String? = null
                for (preset in presets) {
                    if (preset.letter != letter) {
                        letter = preset.letter
                        add(Row.Header(preset.letter))
                    }
                    add(Row.Item(preset))
                }
            },
        )
    }
}

/** All presets in a list under their letters, the pinned ones first. */
@Composable
internal fun PresetList(
    rows: PresetRows,
    state: LazyListState,
    coverSeed: Long,
    contentPadding: PaddingValues,
    onOpen: (Long) -> Unit,
    onPlay: (List<Song>) -> Unit,
    onPinned: (id: Long, pinned: Boolean) -> Unit,
) {
    LazyColumn(state = state, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        itemsIndexed(rows.rows, key = { _, row -> row.key }, contentType = { _, row -> row::class }) { index, row ->
            when (row) {
                is PresetRows.Row.Header -> LetterHeader(row.letter, Modifier.animateItem())
                is PresetRows.Row.Item -> SwipeToPin(
                    pinned = row.preset.pinned,
                    onToggle = { onPinned(row.preset.id, !row.preset.pinned) },
                    // A pinned or unpinned preset glides to its new place.
                    modifier = Modifier.animateItem(),
                ) {
                    PresetRow(
                        preset = row.preset,
                        coverSeed = coverSeed,
                        // Neighbouring stacks don't all turn their covers at once.
                        phaseMs = (index % 7) * 450L,
                        paused = { state.isScrollInProgress },
                        onOpen = { onOpen(row.preset.id) },
                        onPlay = { onPlay(row.preset.songs) },
                    )
                }
            }
        }
    }
}

/**
 * A row that pins its preset, or unpins it, when swiped right past [SwipeThreshold]: the pin
 * shows up behind it as it slides, lights up with a tick once letting go would do it, and the
 * row springs back either way.
 */
@Composable
private fun SwipeToPin(
    pinned: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { SwipeThreshold.toPx() }
    val offset = remember { Animatable(0f) }
    // Where the finger has taken the row; past the threshold it follows only part of the way.
    val dragged = remember { floatArrayOf(0f) }
    var armed by remember { mutableStateOf(false) }
    val label = stringResource(if (pinned) R.string.presets_unpin else R.string.presets_pin)
    val armedScale by animateFloatAsState(
        targetValue = if (armed) 1.25f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "pin",
    )
    val background by animateColorAsState(
        if (armed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        label = "pinBackground",
    )
    val foreground =
        if (armed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val springBack = remember { spring<Float>(stiffness = Spring.StiffnessMediumLow) }
    // Whatever stopped the spring back, a row whose preset was just (un)pinned goes home.
    LaunchedEffect(pinned) { if (offset.value != 0f) offset.animateTo(0f, springBack) }

    Box(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = (offset.value / threshold).coerceIn(0f, 1f) }
                .background(background)
                .padding(start = 24.dp),
        ) {
            Icon(
                Icons.Rounded.PushPin,
                contentDescription = null,
                tint = foreground,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = armedScale
                        scaleY = armedScale
                        // Leans over when unpinning.
                        rotationZ = if (pinned) 45f else 0f
                    },
            )
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = foreground)
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .background(MaterialTheme.colorScheme.background)
                .semantics { customActions = listOf(CustomAccessibilityAction(label) { onToggle(); true }) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        dragged[0] = (dragged[0] + delta).coerceAtLeast(0f)
                        val raw = dragged[0]
                        val shown = if (raw <= threshold) raw else threshold + (raw - threshold) * 0.3f
                        // Undispatched: the move lands at once, so a move still queued when the finger lifts
                        // can't cancel the settling animation and leave it stuck halfway.
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { offset.snapTo(shown) }
                        val nowArmed = raw >= threshold
                        if (nowArmed != armed) {
                            armed = nowArmed
                            haptics.performHapticFeedback(
                                if (nowArmed) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick,
                            )
                        }
                    },
                    onDragStarted = {
                        offset.stop()
                        dragged[0] = offset.value
                    },
                    onDragStopped = {
                        val toggle = armed
                        armed = false
                        dragged[0] = 0f
                        // In the row's own scope: toggling changes this modifier, which would
                        // cancel the drag's coroutine and leave the row halfway.
                        scope.launch { offset.animateTo(0f, springBack) }
                        if (toggle) onToggle()
                    },
                ),
        ) {
            content()
        }
    }
}

@Composable
private fun LetterHeader(letter: String, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)
            .semantics(mergeDescendants = true) { heading() },
    ) {
        if (letter == PresetIndex.PINNED) {
            Icon(
                Icons.Rounded.PushPin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = if (letter == PresetIndex.PINNED) stringResource(R.string.presets_pinned) else letter,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun PresetRow(
    preset: PresetCard,
    coverSeed: Long,
    phaseMs: Long,
    paused: () -> Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    // The preset's own cover in front, as on its card.
    val covers = remember(preset.songs, preset.coverSongId) {
        TagCovers.stack(preset.songs, preset.coverSongId, coverSeed, preset.id, ROW_COVERS).mapNotNull { it.coverPath }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.presets_open), onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Box(Modifier.width(RowCoverSize + 32.dp), contentAlignment = Alignment.CenterEnd) {
            if (covers.isEmpty()) {
                CoverArt(path = null, decorative = true, modifier = Modifier.size(RowCoverSize))
            } else {
                CoverStack(covers = covers, coverSize = RowCoverSize, phaseMs = phaseMs, paused = paused)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (preset.pinned) {
                    Icon(
                        Icons.Rounded.PushPin,
                        contentDescription = stringResource(R.string.presets_pinned),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = pluralStringResource(R.plurals.tags_song_count, preset.songs.size, preset.songs.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (preset.ruleTags.isNotEmpty()) {
                // One line of the rule; what doesn't fit is cut off.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clipToBounds(),
                ) {
                    preset.ruleTags.take(ROW_RULE_TAGS).forEach {
                        TagRuleChip(it.label(), it.state, it.isGroup, icon = it.icon)
                    }
                }
            }
        }
        IconButton(onClick = onPlay, enabled = preset.songs.isNotEmpty()) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.presets_play))
        }
    }
}
