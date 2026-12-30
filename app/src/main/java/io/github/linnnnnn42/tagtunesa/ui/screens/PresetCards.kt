package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.TagCovers
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.ScatterCoverStack
import io.github.linnnnnn42.tagtunesa.ui.components.TagRuleChip
import io.github.linnnnnn42.tagtunesa.ui.components.icon
import io.github.linnnnnn42.tagtunesa.ui.components.label
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Tags of a rule shown on a preset's page; the rest are counted. */
private const val RULE_TAGS_SHOWN = 6

private const val COVERS_PER_STACK = 4

/** The presets one at a time, moved through by swiping (see [PresetCarouselState]). */
@Composable
internal fun PresetCards(
    presets: List<PresetCard>,
    carousel: PresetCarouselState,
    coverSeed: Long,
    bottomInset: Dp,
    onGoTo: (Int) -> Unit,
    onOpen: (Long) -> Unit,
    onPlay: (List<Song>) -> Unit,
    onCover: (presetId: Long, songId: Long) -> Unit,
    onPinned: (presetId: Long, pinned: Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val shownPage by remember { derivedStateOf { carousel.shownPage } }
    // A swipe's fling runs in this scope: leaving for the list mid-move would leave it halfway.
    DisposableEffect(carousel) {
        onDispose {
            carousel.snapTo(carousel.shownPage)
            carousel.forget()
        }
    }
    val nextLabel = stringResource(R.string.presets_next)
    val previousLabel = stringResource(R.string.presets_previous)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val coverSize = minOf(maxWidth * 0.58f, maxHeight * 0.36f, 260.dp)
        val flyDistance = maxHeight * 0.8f
        val count = presets.size
        Box(
            Modifier
                .fillMaxSize()
                .semantics {
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(nextLabel) { onGoTo(shownPage + 1); true }
                            .takeIf { shownPage < count - 1 },
                        CustomAccessibilityAction(previousLabel) { onGoTo(shownPage - 1); true }
                            .takeIf { shownPage > 0 },
                    )
                }
                .pointerInput(count) {
                    val height = size.height.toFloat().coerceAtLeast(1f)
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var overSlop = 0f
                        val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            overSlop = over
                        } ?: return@awaitEachGesture
                        carousel.stop()
                        val tracker = VelocityTracker()
                        tracker.addPointerInputChange(drag)
                        // Moving the finger up brings the next preset.
                        carousel.dragBy(-overSlop / height, count)
                        verticalDrag(drag.id) { change ->
                            tracker.addPointerInputChange(change)
                            carousel.dragBy(-change.positionChange().y / height, count)
                            change.consume()
                        }
                        val velocity = -tracker.calculateVelocity().y / height
                        carousel.launch(scope) { fling(velocity) }
                    }
                },
        ) {
            listOf(carousel.page, carousel.target).distinct().forEach { index ->
                val preset = presets.getOrNull(index) ?: return@forEach
                key(preset.id) {
                    PresetPage(
                        preset = preset,
                        coverSeed = coverSeed,
                        offset = { carousel.offsetOf(index) },
                        coverSize = coverSize,
                        flyDistance = flyDistance,
                        bottomInset = bottomInset,
                        onOpen = { onOpen(preset.id) },
                        onPlay = { onPlay(preset.songs) },
                        onCover = { onCover(preset.id, it) },
                        onPinned = { onPinned(preset.id, !preset.pinned) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetPage(
    preset: PresetCard,
    coverSeed: Long,
    offset: () -> Float,
    coverSize: Dp,
    flyDistance: Dp,
    bottomInset: Dp,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onCover: (songId: Long) -> Unit,
    onPinned: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // Read while drawing; only crossing the middle recomposes, to put the arriving page on top.
    val inFront by remember { derivedStateOf { abs(offset()) < 0.5f } }
    // Draws so far in this run: the covers under the top one change with each.
    var shuffles by rememberSaveable(preset.id) { mutableIntStateOf(0) }
    // The top cover just picked, until the saved preset comes back with it.
    var pickedTop by remember(preset.id) { mutableStateOf<Long?>(null) }
    val top = pickedTop ?: preset.coverSongId
    // The covers' own little scatter when tapped: out to 1, then the new ones in from -1.
    val swap = remember { Animatable(0f) }
    val stack = remember(preset.songs, top, shuffles) {
        TagCovers.stack(preset.songs, top, coverSeed + shuffles, preset.id, COVERS_PER_STACK)
    }
    val covers = remember(stack) { stack.mapNotNull { it.coverPath } }
    val stackSeed = coverSeed xor (preset.id * -0x61c8864680b583ebL) xor shuffles.toLong()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .zIndex(if (inFront) 1f else 0f)
            .fillMaxSize()
            .padding(start = 40.dp, end = 40.dp, bottom = bottomInset),
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(coverSize * 1.15f)
                .combinedClickable(
                    interactionSource = null,
                    indication = null,
                    onClickLabel = stringResource(R.string.presets_shuffle_covers),
                    // A long press pins the preset, or unpins it (with the usual long press tick).
                    onLongClickLabel = stringResource(if (preset.pinned) R.string.presets_unpin else R.string.presets_pin),
                    onLongClick = onPinned,
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    scope.launch {
                        swap.animateTo(1f, tween(300, easing = FastOutLinearInEasing))
                        // Another cover goes on top, and stays there: the preset's cover.
                        TagCovers.nextTop(preset.songs, stack.firstOrNull(), coverSeed + shuffles + 1, preset.id)?.let {
                            pickedTop = it.id
                            onCover(it.id)
                        }
                        shuffles++
                        swap.snapTo(-1f)
                        swap.animateTo(0f, tween(520, easing = LinearOutSlowInEasing))
                    }
                },
        ) {
            ScatterCoverStack(
                covers = covers,
                seed = stackSeed,
                progress = { offset() + swap.value },
                coverSize = coverSize,
                flyDistance = flyDistance,
            )
        }
        Spacer(Modifier.height(28.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                val out = offset()
                alpha = (1f - abs(out) * 1.6f).coerceIn(0f, 1f)
                translationY = -out * 56.dp.toPx()
            },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Pops in when the preset is pinned right here, by a long press on the covers.
                AnimatedVisibility(
                    visible = preset.pinned,
                    enter = expandHorizontally() + scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                    exit = shrinkHorizontally() + scaleOut() + fadeOut(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.PushPin,
                            contentDescription = stringResource(R.string.presets_pinned),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                }
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .semantics { heading() }
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClickLabel = stringResource(R.string.presets_open),
                            onClick = onOpen,
                        ),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = pluralStringResource(R.plurals.tags_song_count, preset.songs.size, preset.songs.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            RuleTags(preset)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onPlay, enabled = preset.songs.isNotEmpty()) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.presets_play))
                }
                FilledTonalButton(onClick = onOpen) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.presets_open))
                }
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

/** The tags of a preset's rule, the first few of them, styled by state. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleTags(preset: PresetCard) {
    if (preset.ruleTags.isEmpty()) {
        Text(
            stringResource(R.string.presets_rule_empty),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        preset.ruleTags.take(RULE_TAGS_SHOWN).forEach { TagRuleChip(it.label(), it.state, it.isGroup, icon = it.icon) }
        val more = preset.ruleTags.size - RULE_TAGS_SHOWN
        if (more > 0) {
            Text(
                stringResource(R.string.presets_rule_more, more),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}
