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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import io.github.linnnnnn42.tagtunesa.data.PresetView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.PresetResult
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.PresetIndex
import io.github.linnnnnn42.tagtunesa.domain.TagCovers
import io.github.linnnnnn42.tagtunesa.domain.TagNameError
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.PresetsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.AlphabetIndexBar
import io.github.linnnnnn42.tagtunesa.ui.components.ScatterCoverStack
import io.github.linnnnnn42.tagtunesa.ui.components.TabHeader
import io.github.linnnnnn42.tagtunesa.ui.components.TagRuleChip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** With fewer presets than this, the A to Z bar would only take room: they're a swipe away. */
private const val INDEX_MIN_PRESETS = 8

/** Tags of a rule shown on a preset's page; the rest are counted. */
private const val RULE_TAGS_SHOWN = 6

private const val COVERS_PER_STACK = 4

/**
 * Which preset is shown, and the move to another one. While moving, [page] leaves and [target]
 * comes in, [progress] of the way (0 to 1). Moves are driven by a swipe or animated (a jump from
 * the A to Z bar goes straight to its preset, whatever lies between).
 */
@Stable
class PresetCarouselState {
    var page by mutableIntStateOf(0)
        private set
    var target by mutableIntStateOf(0)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    private var job: Job? = null

    /** The presets [page] counts in, to follow the one shown when they change; not state. */
    private var pagesOf: List<PresetCard>? = null

    /**
     * Called while composing with the presets as they are now: when their order changed (one was
     * pinned, say), the preset shown stays shown, without a frame of whatever took its place.
     */
    fun follow(presets: List<PresetCard>) {
        val before = pagesOf
        if (presets === before) return
        pagesOf = presets
        if (before == null || target != page) return
        val id = before.getOrNull(page)?.id ?: return
        val index = presets.indexOfFirst { it.id == id }
        if (index >= 0 && index != page) {
            page = index
            target = index
        }
    }

    /** Forgets the presets [page] was counted in, as it means nothing while the list is shown. */
    fun forget() {
        pagesOf = null
    }

    /** The preset mostly in view. */
    val shownPage: Int get() = if (progress >= 0.5f) target else page

    /**
     * How far preset [index] is out of view: 0 shown, toward 1 leaving upward (or gone up),
     * toward -1 below (coming up, or leaving downward when going back).
     */
    fun offsetOf(index: Int): Float {
        if (target == page) return if (index == page) 0f else 1f
        val direction = sign((target - page).toFloat())
        return when (index) {
            page -> progress * direction
            target -> (progress - 1f) * direction
            else -> 1f
        }
    }

    fun snapTo(index: Int) {
        job?.cancel()
        page = index
        target = index
        progress = 0f
    }

    /** Runs a move, stopping the one under way. */
    fun launch(scope: CoroutineScope, move: suspend PresetCarouselState.() -> Unit) {
        job?.cancel()
        job = scope.launch { move() }
    }

    fun stop() {
        job?.cancel()
    }

    suspend fun animateTo(index: Int) {
        if (target != page) {
            if (progress >= 0.5f) {
                // The arriving preset is mostly in: let it land, quickly, and go on from it.
                animateProgress(1f, tween(((1f - progress) * 260).toInt().coerceAtLeast(1)))
                settle()
            } else if (index != page) {
                // It's barely in view yet: the new one takes its place.
                target = index
            }
        }
        if (index == page) {
            animateProgress(0f, tween((progress * 320).toInt().coerceAtLeast(1)))
            target = page
            return
        }
        target = index
        animateProgress(1f, tween(560, easing = FastOutSlowInEasing))
        settle()
    }

    /** A swipe moved by [pages] (positive toward the next preset) of [count] presets. */
    fun dragBy(pages: Float, count: Int) {
        val direction = if (target == page) 0f else sign((target - page).toFloat())
        val position = progress * direction + pages
        val newDirection = sign(position).toInt()
        if (newDirection == 0) {
            target = page
            progress = 0f
            return
        }
        val next = if (newDirection != direction.toInt()) page + newDirection else target
        if (next !in 0 until count) {
            target = page
            progress = 0f
            return
        }
        target = next
        progress = abs(position).coerceAtMost(1f)
        if (progress >= 1f) settle()
    }

    /** The swipe ended at [velocity] presets a second (positive toward the next one). */
    suspend fun fling(velocity: Float) {
        if (target == page) return
        val direction = sign((target - page).toFloat())
        val toward = velocity * direction
        val completes = if (abs(velocity) > 1.2f) toward > 0 else progress > 0.4f
        val spec = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        if (completes) {
            animateProgress(1f, spec, toward)
            settle()
        } else {
            animateProgress(0f, spec, toward)
            target = page
        }
    }

    private suspend fun animateProgress(
        to: Float,
        spec: androidx.compose.animation.core.AnimationSpec<Float>,
        velocity: Float = 0f,
    ) {
        animate(progress, to, velocity, spec) { value, _ -> progress = value }
    }

    private fun settle() {
        page = target
        progress = 0f
    }
}

/**
 * The Presets tab, in either [view]. As cards: one preset at a time, its covers piled up in the
 * middle, with its name, song count and rule below; swiping up or down, or the A to Z bar, moves
 * to another preset, the covers scattering upward as the next ones fly in from below (the other
 * way round going back), and a tap on the covers puts another on top. As a list: all of them under
 * their letters. Both keep the same preset in view when switching.
 */
@Composable
fun PresetsScreen(
    viewModel: PresetsViewModel,
    view: PresetView,
    bottomInset: Dp,
    onView: (PresetView) -> Unit,
    onOpen: (id: Long, editRule: Boolean) -> Unit,
    onPlay: (List<Song>) -> Unit,
) {
    val presets by viewModel.presets.collectAsStateWithLifecycle()
    val focus by viewModel.focus.collectAsStateWithLifecycle()
    val carousel = remember { PresetCarouselState() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var shownId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    // Before anything reads the carousel, so this pass already shows the right preset.
    if (view == PresetView.Cards) carousel.follow(presets)
    val shownPage by remember { derivedStateOf { carousel.shownPage } }
    val rows = remember(presets) { PresetRows.of(presets) }
    // Read by callbacks that outlive a composition (the A to Z bar keeps its first one around
    // while only the view changes), so they act on the view shown now.
    val currentView by rememberUpdatedState(view)
    val currentPresets by rememberUpdatedState(presets)
    val currentRows by rememberUpdatedState(rows)

    if (view == PresetView.Cards) {
        // Keep the same preset in view as the list changes (one renamed moves, others come and go).
        LaunchedEffect(presets, focus) {
            if (presets.isEmpty()) return@LaunchedEffect
            val index = presets.indexOfFirst { it.id == (focus ?: shownId) }
            when {
                index >= 0 && index != carousel.shownPage -> carousel.snapTo(index)
                index < 0 || carousel.page > presets.lastIndex || carousel.target > presets.lastIndex ->
                    carousel.snapTo(carousel.shownPage.coerceIn(0, presets.lastIndex))
            }
            if (focus != null) viewModel.focused()
        }
        LaunchedEffect(shownPage, presets) {
            presets.getOrNull(shownPage)?.let { shownId = it.id }
        }
    } else {
        // Coming to the list: start at the preset the cards showed, then follow the scrolling.
        LaunchedEffect(Unit) {
            currentRows.rowOf(shownId)?.let { listState.scrollToItem(it) }
            snapshotFlow { listState.firstVisibleItemIndex }.collect { first ->
                currentRows.presetAtOrAfter(first)?.let { shownId = it }
            }
        }
        LaunchedEffect(focus, rows) {
            val id = focus ?: return@LaunchedEffect
            val row = rows.rowOf(id) ?: return@LaunchedEffect
            listState.animateScrollToItem(row)
            viewModel.focused()
        }
    }

    fun goTo(index: Int) {
        if (currentView == PresetView.List) {
            val preset = currentPresets.getOrNull(index) ?: return
            currentRows.headerOf(preset.letter)?.let { scope.launch { listState.scrollToItem(it) } }
            return
        }
        // Letters without presets of their own lead to the same one: don't start over.
        if (index != carousel.target) carousel.launch(scope) { animateTo(index) }
    }

    Column(Modifier.fillMaxSize()) {
        TabHeader(
            title = stringResource(R.string.tab_presets),
            icon = Icons.Rounded.Layers,
            subtitle = pluralStringResource(R.plurals.presets_count, presets.size, presets.size),
            onDoubleTap = {
                if (view == PresetView.List) scope.launch { listState.animateScrollToItem(0) }
                else if (presets.isNotEmpty()) goTo(0)
            },
            actions = {
                if (presets.isNotEmpty()) {
                    val other = if (view == PresetView.Cards) PresetView.List else PresetView.Cards
                    IconButton(onClick = { onView(other) }) {
                        Icon(
                            if (other == PresetView.List) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.ViewCarousel,
                            contentDescription = stringResource(
                                if (other == PresetView.List) R.string.presets_show_list else R.string.presets_show_cards,
                            ),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(onClick = { creating = true }) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.presets_new),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            },
        )

        if (presets.isEmpty()) {
            PresetsEmpty(onCreate = { creating = true }, modifier = Modifier.weight(1f).padding(bottom = bottomInset))
        } else {
            val count = presets.size
            val showIndex = count >= INDEX_MIN_PRESETS
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
            ) {
                if (view == PresetView.Cards) {
                    PresetCards(
                        presets = presets,
                        carousel = carousel,
                        coverSeed = viewModel.coverSeed,
                        bottomInset = bottomInset,
                        onGoTo = ::goTo,
                        onOpen = { onOpen(it, false) },
                        onPlay = onPlay,
                        onCover = viewModel::setCover,
                        onPinned = { id, pinned -> viewModel.setPinned(id, pinned) },
                    )
                } else {
                    PresetList(
                        rows = rows,
                        state = listState,
                        coverSeed = viewModel.coverSeed,
                        contentPadding = PaddingValues(
                            top = 4.dp,
                            bottom = bottomInset + 16.dp,
                            end = if (showIndex) 24.dp else 0.dp,
                        ),
                        onOpen = { onOpen(it, false) },
                        onPlay = onPlay,
                        onPinned = { id, pinned -> viewModel.setPinned(id, pinned, follow = false) },
                    )
                }

                if (showIndex) {
                    val letters = remember(presets) { presets.map { it.letter } }
                    val resources = LocalResources.current
                    AlphabetIndexBar(
                        letters = PresetIndex.LETTERS,
                        available = remember(letters) { letters.toSet() },
                        onLetter = { letter -> PresetIndex.pageFor(letter, currentPresets.map { it.letter })?.let(::goTo) },
                        description = stringResource(R.string.presets_index),
                        actionLabel = { letter ->
                            if (letter == PresetIndex.PINNED) resources.getString(R.string.presets_pinned)
                            else resources.getString(R.string.presets_index_jump, letter)
                        },
                        icons = mapOf(PresetIndex.PINNED to Icons.Rounded.PushPin),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(top = 8.dp, bottom = bottomInset, end = 2.dp),
                    )
                }
            }
        }
    }

    if (creating) {
        PresetNameDialog(
            title = stringResource(R.string.presets_new),
            confirmLabel = stringResource(R.string.presets_create),
            initial = "",
            onConfirm = { name, onResult ->
                viewModel.create(name, emptyMap()) { result ->
                    onResult(result)
                    if (result is PresetResult.Created) onOpen(result.id, true)
                }
            },
            onDismiss = { creating = false },
        )
    }
}

/** The presets one at a time, moved through by swiping (see [PresetCarouselState]). */
@Composable
private fun PresetCards(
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
        preset.ruleTags.take(RULE_TAGS_SHOWN).forEach { TagRuleChip(it.name, it.state, it.isGroup) }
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

@Composable
private fun PresetsEmpty(onCreate: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(96.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        ) {
            Icon(
                Icons.Rounded.Layers,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(48.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.presets_empty_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.presets_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onCreate) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.presets_new))
        }
    }
}

/** Asks for a preset's name, to create or rename one; refused names show why. */
@Composable
fun PresetNameDialog(
    title: String,
    confirmLabel: String,
    initial: String,
    onConfirm: (name: String, onResult: (PresetResult) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val resources = LocalResources.current
    var name by rememberSaveable { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val submit = {
        onConfirm(name) { result ->
            if (result is PresetResult.Created) onDismiss()
            error = when (result) {
                is PresetResult.Created -> null
                is PresetResult.Invalid -> when (val e = result.error) {
                    TagNameError.Empty -> resources.getString(R.string.presets_error_empty)
                    TagNameError.AlreadyExists -> resources.getString(R.string.presets_error_exists)
                    is TagNameError.TooLong -> resources.getString(R.string.presets_error_too_long, e.limit)
                    TagNameError.ContainsEmoji -> resources.getString(R.string.presets_error_failed)
                }
                is PresetResult.Failed -> resources.getString(R.string.presets_error_failed)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Layers, contentDescription = null) },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    error = null
                },
                placeholder = { Text(stringResource(R.string.presets_name_placeholder)) },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        },
        confirmButton = { TextButton(onClick = submit) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.alert_cancel)) } },
    )
}
