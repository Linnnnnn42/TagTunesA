package io.github.linnnnnn42.tagtunesa.ui.player

import android.content.ClipData
import android.os.Build
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.LyricWords
import io.github.linnnnnn42.tagtunesa.domain.SongSearch
import kotlinx.coroutines.launch

/**
 * "Big bang" on a lyric line: the line (and its translations) split into words to pick from, to
 * search the lyrics of all songs for them or to copy them.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LyricsBigBangSheet(
    lines: List<String>,
    palette: PlayerPalette,
    onSearch: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val pieces = remember(lines) { lines.map { LyricWords.split(it) } }
    // Picked words as (line, piece) indices.
    var picked by remember(lines) { mutableStateOf(emptySet<Pair<Int, Int>>()) }
    val phrases = pieces.flatMapIndexed { line, linePieces ->
        LyricWords.phrases(linePieces, picked.filter { it.first == line }.mapTo(HashSet()) { it.second })
    }
    val query = SongSearch.queryOf(phrases)

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    fun close() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    // Colored like the player, so picking words doesn't break the mood.
    MaterialTheme(colorScheme = palette.dialogColorScheme(MaterialTheme.colorScheme)) {
        val colors = MaterialTheme.colorScheme
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            ) {
                pieces.forEachIndexed { line, linePieces ->
                    if (line > 0) Spacer(Modifier.height(16.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        linePieces.forEachIndexed { i, piece ->
                            if (!piece.isWord) return@forEachIndexed
                            val key = line to i
                            val on = key in picked
                            Surface(
                                selected = on,
                                onClick = { picked = if (on) picked - key else picked + key },
                                shape = RoundedCornerShape(8.dp),
                                color = if (on) colors.primary else colors.surfaceContainerHighest,
                                contentColor = if (on) colors.onPrimary else colors.onSurface,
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
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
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
                    ) {
                        Text(stringResource(R.string.bigbang_search))
                    }
                }
            }
        }
    }
}
