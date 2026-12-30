package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.ArtistOrder
import io.github.linnnnnn42.tagtunesa.domain.PresetIndex
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.ArtistNameRow
import io.github.linnnnnn42.tagtunesa.ui.ArtistRow
import io.github.linnnnnn42.tagtunesa.ui.ArtistRows
import io.github.linnnnnn42.tagtunesa.ui.ArtistsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.AlphabetIndexBar
import io.github.linnnnnn42.tagtunesa.ui.components.ArtistIcon
import io.github.linnnnnn42.tagtunesa.ui.components.EmptyState
import io.github.linnnnnn42.tagtunesa.ui.components.SegmentGap
import io.github.linnnnnn42.tagtunesa.ui.components.segmentShape
import io.github.linnnnnn42.tagtunesa.ui.components.tagLongPressLabel
import io.github.linnnnnn42.tagtunesa.ui.components.tagStateDescription
import io.github.linnnnnn42.tagtunesa.ui.components.tagStateStyle
import kotlinx.coroutines.launch

/** The letters of the bar beside the artists: those of the presets without the pinned ones' star. */
private val ArtistLetters = PresetIndex.LETTERS - PresetIndex.PINNED

/** For sets of [ArtistRow.key]s. */
internal val ArtistKeysSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })

/**
 * All artists with a search box above them, and the A to Z bar when they are sorted that way. [rows] is null while
 * they are being worked out. With [stateOf] each one shows its state in a filter, which taps and long presses change.
 * With [unfolds] an artist with several names can be unfolded to show the others. [top] is above them all while no
 * search is on; it may be empty at times.
 */
@Composable
internal fun ArtistList(
    rows: ArtistRows?,
    onClick: (ArtistRow) -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    onLongClick: ((ArtistRow) -> Unit)? = null,
    stateOf: ((ArtistRow) -> TagFilterState)? = null,
    unfolds: Boolean = false,
    top: (@Composable () -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var unfolded by rememberSaveable(stateSaver = ArtistKeysSaver) { mutableStateOf(emptySet<String>()) }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    Column(modifier) {
        ArtistSearchField(query, onChange = { query = it }, onSearch = { focus.clearFocus() })
        if (rows == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        val shown = remember(rows, query) { rows.find(query) }

        // Another order or search starts from the top. What was shown is saved, as coming back to the list is neither.
        val showing = "${rows.order} ${query.trim()}"
        var last by rememberSaveable { mutableStateOf(showing) }
        LaunchedEffect(showing) {
            if (last != showing) {
                last = showing
                listState.scrollToItem(0)
            }
        }
        val showIndex = rows.order == ArtistOrder.Name && query.isBlank() && shown.isNotEmpty()
        val shownTop = top.takeIf { query.isBlank() }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = if (showIndex) 32.dp else 16.dp,
                    top = 4.dp,
                    bottom = bottomInset + 16.dp,
                ),
            ) {
                // Also with nothing in it: what comes into it later is seen then, and not above the edge of the list.
                if (shownTop != null) item(key = "top") { shownTop() }
                if (shown.isEmpty()) {
                    item(key = "nothing") {
                        if (query.isBlank()) {
                            EmptyState(stringResource(R.string.artists_none), icon = ArtistIcon)
                        } else {
                            EmptyState(stringResource(R.string.artist_names_not_found), icon = Icons.Rounded.SearchOff)
                        }
                    }
                }
                itemsIndexed(shown, key = { _, row -> "a ${row.key}" }, contentType = { _, _ -> "artist" }) { i, row ->
                    ArtistListRow(
                        row = row,
                        isFirst = i == 0,
                        isLast = i == shown.lastIndex,
                        state = stateOf?.invoke(row),
                        onClick = { onClick(row) },
                        onLongClick = onLongClick?.let { { it(row) } },
                        foundBy = remember(row, query) { row.aliasFoundBy(query) },
                        isUnfolded = row.key in unfolded,
                        onUnfold = if (unfolds && row.names.isNotEmpty()) {
                            { unfolded = if (it) unfolded + row.key else unfolded - row.key }
                        } else {
                            null
                        },
                    )
                }
            }
            if (showIndex) {
                val letters = remember(shown) { shown.map { it.letter } }
                val resources = LocalResources.current
                AlphabetIndexBar(
                    letters = ArtistLetters,
                    available = remember(letters) { letters.toSet() },
                    onLetter = { letter ->
                        val before = if (shownTop == null) 0 else 1
                        PresetIndex.pageFor(letter, letters)?.let { scope.launch { listState.scrollToItem(before + it) } }
                    },
                    description = stringResource(R.string.presets_index),
                    actionLabel = { resources.getString(R.string.presets_index_jump, it) },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(top = 8.dp, bottom = bottomInset, end = 2.dp),
                )
            }
        }
    }
}

/**
 * One artist in a card of them all. With a [state] it looks as a tag button in that state does. [foundBy] is the
 * other name that a search found it by. With [onUnfold] there is a button to show all its other names.
 */
@Composable
private fun ArtistListRow(
    row: ArtistRow,
    isFirst: Boolean,
    isLast: Boolean,
    state: TagFilterState?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    foundBy: String?,
    isUnfolded: Boolean,
    onUnfold: ((Boolean) -> Unit)?,
) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val style = state?.let { tagStateStyle(it) }
    val isUsed = state != null && state != TagFilterState.Neutral
    val count = pluralStringResource(R.plurals.songs_count, row.songCount, row.songCount)
    val description = state?.let { tagStateDescription(row.name, it) + ", " + count }
    val quiet = if (style != null && isUsed) style.second else colors.onSurfaceVariant
    Surface(
        shape = segmentShape(isFirst, isLast),
        color = if (style != null && isUsed) style.first else colors.surfaceContainer,
        contentColor = if (style != null && isUsed) style.second else colors.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (isLast) 0.dp else SegmentGap),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .combinedClickable(
                        role = Role.Button,
                        onClickLabel = if (state == null) stringResource(R.string.tag_panel_open) else null,
                        onClick = onClick,
                        onLongClickLabel = if (state != null && onLongClick != null) tagLongPressLabel(state) else null,
                        onLongClick = onLongClick?.let {
                            {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                it()
                            }
                        },
                    )
                    .semantics { if (description != null) contentDescription = description }
                    .padding(start = 16.dp, end = if (onUnfold != null) 4.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (style != null) {
                    Icon(style.third, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                }
                Column(
                    Modifier
                        .weight(1f)
                        .padding(vertical = 14.dp),
                ) {
                    Text(
                        row.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isUsed) FontWeight.Bold else null,
                        textDecoration = if (state == TagFilterState.Exclude) TextDecoration.LineThrough else null,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (foundBy != null && !(isUnfolded && onUnfold != null)) {
                        Text(foundBy, style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(count, style = MaterialTheme.typography.bodySmall, color = quiet)
                if (onUnfold != null) {
                    val turn by animateFloatAsState(if (isUnfolded) 180f else 0f, label = "unfold")
                    IconButton(onClick = { onUnfold(!isUnfolded) }) {
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = stringResource(if (isUnfolded) R.string.tags_collapse else R.string.tags_expand, row.name),
                            tint = quiet,
                            modifier = Modifier.graphicsLayer { rotationZ = turn },
                        )
                    }
                }
            }
            if (onUnfold != null) {
                AnimatedVisibility(isUnfolded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        row.aliases.forEach { AliasLine(it, onClick) }
                    }
                }
            }
        }
    }
}

/** One of the names under an artist. A tap on it is one on the artist. */
@Composable
private fun AliasLine(alias: ArtistNameRow, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.tag_panel_open), onClick = onClick)
            // The counts are below that of the artist, which has the button beside it.
            .padding(start = 32.dp, end = 52.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            alias.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            pluralStringResource(R.plurals.songs_count, alias.songCount, alias.songCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun ArtistSearchField(query: String, onChange: (String) -> Unit, onSearch: () -> Unit) {
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text(stringResource(R.string.artists_search)) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.search_clear))
                }
            }
        } else {
            null
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** The button that chooses the order of the artists. */
@Composable
internal fun ArtistOrderButton(order: ArtistOrder?, onOrder: (ArtistOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                Icons.AutoMirrored.Rounded.Sort,
                contentDescription = stringResource(R.string.songs_sort_by),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.songs_sort_by),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            listOf(ArtistOrder.SongCount to R.string.artists_order_count, ArtistOrder.Name to R.string.artists_order_name).forEach { (choice, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    trailingIcon = if (order == choice) {
                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onOrder(choice)
                    },
                )
            }
        }
    }
}

/**
 * Picks artists for a filter whose [states] are given by tag and artist id. A tap moves an artist on through the
 * states as it does a tag button, and so does a [onMove] with `long`. A filter that doesn't store its artists has
 * no ids for them, and gives their states by [stateOf] instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistPickerSheet(
    viewModel: ArtistsViewModel,
    states: Map<Long, TagFilterState>,
    onMove: (name: String, long: Boolean) -> Unit,
    onDismiss: () -> Unit,
    stateOf: ((ArtistRow) -> TagFilterState)? = null,
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val ids by viewModel.storedIds.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                // The same height whatever is found.
                .fillMaxHeight()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier.padding(start = 28.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.artists_pick), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.artists_pick_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ArtistOrderButton(rows?.order, viewModel::setOrder)
            }
            ArtistList(
                rows = rows,
                onClick = { onMove(it.name, false) },
                onLongClick = { onMove(it.name, true) },
                stateOf = stateOf ?: { row -> ids[row.key]?.let(states::get) ?: TagFilterState.Neutral },
            )
        }
    }
}
