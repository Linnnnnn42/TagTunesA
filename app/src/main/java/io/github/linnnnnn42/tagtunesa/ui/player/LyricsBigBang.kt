package io.github.linnnnnn42.tagtunesa.ui.player

import android.content.ClipData
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.LyricPiece
import io.github.linnnnnn42.tagtunesa.domain.LyricWords
import io.github.linnnnnn42.tagtunesa.domain.SongSearch
import io.github.linnnnnn42.tagtunesa.ui.components.KeepBarsHidden
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The lyrics to pick words from: each line's texts (the original, then its translations), and
 * the line that was long-pressed. Lines without text (instrumental breaks) are left out.
 */
internal class BigBangLyrics private constructor(val lines: List<List<String>>, val start: Int) {
    companion object {
        /** From all of a song's lines (each line's texts) and the long-pressed one; null when it has no text. */
        fun of(lines: List<List<String>>, pressed: Int): BigBangLyrics? {
            val texts = lines.map { line -> line.map { it.trim() }.filter { it.isNotEmpty() } }
            if (texts.getOrNull(pressed).isNullOrEmpty()) return null
            val kept = texts.withIndex().filter { it.value.isNotEmpty() }
            return BigBangLyrics(kept.map { it.value }, kept.indexOfFirst { it.index == pressed })
        }
    }
}

/** A word in the sheet: the piece [piece] of text [text] of line [line]. */
private data class WordKey(val line: Int, val text: Int, val piece: Int)

/**
 * "Big bang" on a lyric line: the line (and its translations) split into words to pick from, to
 * search the lyrics of all songs for them or to copy them. Words are picked by tapping them or
 * by sliding over them (sideways to start, so up and down still scroll the sheet). The lines
 * before and after can be added to it, one at a time.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LyricsBigBangSheet(
    lyrics: BigBangLyrics,
    palette: PlayerPalette,
    onSearch: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var from by remember(lyrics) { mutableIntStateOf(lyrics.start) }
    var to by remember(lyrics) { mutableIntStateOf(lyrics.start) }
    val pieces = remember(lyrics) { HashMap<Int, List<List<LyricPiece>>>() }
    fun piecesOf(line: Int) = pieces.getOrPut(line) { lyrics.lines[line].map { LyricWords.split(it) } }

    var picked by remember(lyrics) { mutableStateOf(emptySet<WordKey>()) }
    val shown = (from..to).associateWith { piecesOf(it) }
    // Every word shown, in reading order: a slide fills in the words it skipped over.
    val order = shown.flatMap { (line, texts) ->
        texts.flatMapIndexed { text, list -> list.indices.filter { list[it].isWord }.map { WordKey(line, text, it) } }
    }
    val phrases = shown.flatMap { (line, texts) ->
        texts.flatMapIndexed { text, list ->
            LyricWords.phrases(list, picked.filter { it.line == line && it.text == text }.mapTo(HashSet()) { it.piece })
        }
    }
    val query = SongSearch.queryOf(phrases)

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    fun close() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    // Where each word sits, for sliding over them.
    val chips = remember(lyrics) { HashMap<WordKey, LayoutCoordinates>() }
    var area by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentOrder by rememberUpdatedState(order)
    fun wordAt(position: Offset): WordKey? {
        val box = area?.takeIf { it.isAttached } ?: return null
        return chips.entries.firstOrNull { (key, chip) ->
            key in currentOrder && chip.isAttached && box.localBoundingBoxOf(chip).contains(position)
        }?.key
    }

    // Colored like the player, so picking words doesn't break the mood.
    MaterialTheme(colorScheme = palette.dialogColorScheme(MaterialTheme.colorScheme)) {
        val colors = MaterialTheme.colorScheme
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = colors.surface,
        ) {
            KeepBarsHidden()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .onPlaced { area = it }
                        .pointerInput(lyrics) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val first = wordAt(down.position) ?: return@awaitEachGesture
                                // Sideways from a word starts picking; up and down is left to the scroll.
                                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                                    ?: return@awaitEachGesture
                                // The first word decides: an unpicked one picks, a picked one unpicks.
                                val pick = first !in picked
                                var last = first
                                fun reach(key: WordKey) {
                                    val a = currentOrder.indexOf(last)
                                    val b = currentOrder.indexOf(key)
                                    val span = if (a < 0 || b < 0) listOf(key) else currentOrder.subList(minOf(a, b), maxOf(a, b) + 1)
                                    val next = if (pick) picked + span else picked - span.toSet()
                                    if (next != picked) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                    picked = next
                                    last = key
                                }
                                reach(first)
                                wordAt(start.position)?.let(::reach)
                                drag(start.id) { change ->
                                    change.consume()
                                    wordAt(change.position)?.takeIf { it != last }?.let(::reach)
                                }
                            }
                        }
                        .verticalScroll(scroll)
                        .padding(horizontal = 24.dp),
                ) {
                    if (from > 0) {
                        TextButton(onClick = { from-- }) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.bigbang_previous_line))
                        }
                    }
                    shown.entries.forEachIndexed { n, (line, texts) ->
                        if (n > 0) Spacer(Modifier.height(16.dp))
                        texts.forEachIndexed { text, list ->
                            if (text > 0) Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                list.forEachIndexed { i, piece ->
                                    if (!piece.isWord) return@forEachIndexed
                                    val key = WordKey(line, text, i)
                                    val on = key in picked
                                    Surface(
                                        selected = on,
                                        onClick = { picked = if (on) picked - key else picked + key },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (on) colors.primary else colors.surfaceContainerHighest,
                                        contentColor = if (on) colors.onPrimary else colors.onSurface,
                                        modifier = Modifier.onPlaced { chips[key] = it },
                                    ) {
                                        Text(
                                            piece.text,
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (to < lyrics.lines.lastIndex) {
                        TextButton(
                            onClick = {
                                val before = scroll.maxValue
                                to++
                                // Bring the added line into view once it's laid out.
                                scope.launch {
                                    withTimeoutOrNull(500) { snapshotFlow { scroll.maxValue }.first { it != before } }
                                    scroll.animateScrollTo(scroll.maxValue)
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.bigbang_next_line))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 24.dp)) {
                    // The query as the search box will show it, or a hint while nothing is picked.
                    Text(
                        query.ifEmpty { stringResource(R.string.bigbang_hint) },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        enabled = phrases.isNotEmpty(),
                        onClick = {
                            val text = phrases.joinToString(" ")
                            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("lyrics", text))) }
                            // From Android 13 the system shows what was copied itself.
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                Toast.makeText(context, R.string.bigbang_copied, Toast.LENGTH_SHORT).show()
                            }
                            close()
                        },
                    ) { Text(stringResource(R.string.bigbang_copy)) }
                    // The player closes for the results anyway: the sheet goes with it at once.
                    Button(
                        enabled = query.isNotEmpty(),
                        onClick = {
                            onDismiss()
                            onSearch(query)
                        },
                    ) { Text(stringResource(R.string.bigbang_search)) }
                }
            }
        }
    }
}
