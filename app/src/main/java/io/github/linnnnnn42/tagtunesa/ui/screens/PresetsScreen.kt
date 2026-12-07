package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import io.github.linnnnnn42.tagtunesa.data.PresetView
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.PresetResult
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.PresetIndex
import io.github.linnnnnn42.tagtunesa.domain.TagNameError
import io.github.linnnnnn42.tagtunesa.ui.PresetsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.AlphabetIndexBar
import io.github.linnnnnn42.tagtunesa.ui.components.NameDialog
import io.github.linnnnnn42.tagtunesa.ui.components.TabHeader
import kotlinx.coroutines.launch

/** With fewer presets than this, the A to Z bar would only take room: they're a swipe away. */
private const val INDEX_MIN_PRESETS = 8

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
    zenRunning: Boolean = false,
    onZen: () -> Unit = {},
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
                // Zen mode; highlighted while a session runs, to go back to it.
                val zenIcon = @Composable {
                    Icon(Icons.Rounded.SelfImprovement, contentDescription = stringResource(R.string.zen_title))
                }
                if (zenRunning) {
                    FilledTonalIconButton(onClick = onZen, content = zenIcon)
                } else {
                    IconButton(
                        onClick = onZen,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                        content = zenIcon,
                    )
                }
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
    var error by remember { mutableStateOf<String?>(null) }
    NameDialog(
        icon = Icons.Rounded.Layers,
        title = title,
        confirmLabel = confirmLabel,
        initial = initial,
        placeholder = stringResource(R.string.presets_name_placeholder),
        error = error,
        onClearError = { error = null },
        onConfirm = { name ->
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
        },
        onDismiss = onDismiss,
    )
}
