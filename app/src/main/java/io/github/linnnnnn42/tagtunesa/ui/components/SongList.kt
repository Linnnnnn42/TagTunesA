package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song

/**
 * A request to bring [songId] into view in a [SongList] and flash its row. [nonce] tells two
 * requests for the same song apart.
 */
data class LocateRequest(val songId: Long, val nonce: Long = System.nanoTime())

/**
 * Song list. Swipe a row left and let go to open the song's panel ([onEditTags]). A long press on a row starts
 * picking songs with that one ([selection]); without a selection it opens the panel too.
 *
 * A [locate] request waits until its song is in [songs], scrolls the row to the middle of the
 * list, flashes it and then calls [onLocated].
 */
@Composable
fun SongList(
    songs: List<Song>,
    currentSongId: Long?,
    isPlaying: Boolean,
    onPlay: (index: Int) -> Unit,
    onEditTags: (Song) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    header: (@Composable () -> Unit)? = null,
    empty: @Composable () -> Unit = { EmptyState(stringResource(R.string.general_no_songs_found)) },
    locate: LocateRequest? = null,
    onLocated: () -> Unit = {},
    selection: SongSelection? = null,
) {
    var flash by remember { mutableStateOf<LocateRequest?>(null) }
    val firstSong = if (header != null) 1 else 0
    LaunchedEffect(locate, songs) {
        val request = locate ?: return@LaunchedEffect
        val index = songs.indexOfFirst { it.id == request.songId }
        if (index < 0) return@LaunchedEffect // not there yet (a search being cleared): wait
        state.centerItem(firstSong + index)
        flash = request
        onLocated()
    }
    LaunchedEffect(flash) {
        if (flash != null) {
            delay(FLASH_MS)
            flash = null
        }
    }

    LazyColumn(modifier = modifier, state = state, contentPadding = contentPadding) {
        if (header != null) item(key = "header", contentType = "header") { header() }
        if (songs.isEmpty()) {
            item(key = "empty", contentType = "empty") { empty() }
        }
        itemsIndexed(songs, key = { _, song -> song.id }, contentType = { _, _ -> "song" }) { index, song ->
            // Read here on its own, so that only the rows that change are composed again.
            val isPicked = selection != null && remember(selection, song.id) { derivedStateOf { selection.isPicked(song.id) } }.value
            Column(Modifier.animateItem()) {
                SongListItem(
                    song = song,
                    isCurrent = song.id == currentSongId,
                    flash = flash?.takeIf { it.songId == song.id }?.nonce,
                    isPlaying = isPlaying,
                    onClick = { onPlay(index) },
                    onEditTags = { onEditTags(song) },
                    selecting = selection?.isOn == true,
                    isPicked = isPicked,
                    onTogglePicked = { selection?.toggle(song) },
                    onStartSelection = selection?.let { { it.start(song) } },
                )
                if (index < songs.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 84.dp, end = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongListItem(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onEditTags: () -> Unit,
    modifier: Modifier = Modifier,
    /** Changes to a new value to flash the row; null when it isn't flashing. */
    flash: Long? = null,
    /** Songs are being picked: a tap is for [onTogglePicked], and the panel can't be opened. */
    selecting: Boolean = false,
    isPicked: Boolean = false,
    onTogglePicked: () -> Unit = {},
    /** What a long press does; null for it to open the panel. */
    onStartSelection: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val highlight = MaterialTheme.colorScheme.primary
    val moreLabel = stringResource(R.string.songs_more)
    val selectLabel = stringResource(R.string.songs_select)
    // Two soft pulses of the highlight, so the eye finds a located row.
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(flash) {
        if (flash == null) {
            pulse.snapTo(0f)
            return@LaunchedEffect
        }
        repeat(2) {
            pulse.animateTo(1f, tween(FLASH_MS.toInt() / 4))
            pulse.animateTo(0f, tween(FLASH_MS.toInt() / 4))
        }
    }

    SwipeToOpen(onOpen = onEditTags, modifier = modifier, enabled = !selecting) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .background(
                    when {
                        isPicked -> MaterialTheme.colorScheme.secondaryContainer
                        isCurrent -> highlight.copy(alpha = 0.08f)
                        else -> MaterialTheme.colorScheme.surface
                    },
                )
                .drawBehind { if (pulse.value > 0f) drawRect(highlight.copy(alpha = 0.22f * pulse.value)) }
                .then(
                    if (selecting) {
                        Modifier.toggleable(value = isPicked, role = Role.Checkbox, onValueChange = { onTogglePicked() })
                    } else {
                        Modifier
                            .combinedClickable(
                                onClick = onClick,
                                onLongClick = onStartSelection ?: {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onEditTags()
                                },
                                onLongClickLabel = if (onStartSelection != null) selectLabel else moreLabel,
                            )
                            .semantics { customActions = listOf(CustomAccessibilityAction(moreLabel) { onEditTags(); true }) }
                    },
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(path = song.coverPath, modifier = Modifier.size(52.dp))
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    // Tighter than the style's, to keep the subtitle close.
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCurrent) highlight else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isCurrent) {
                        // As tall as the subtitle's letters.
                        PlayingBars(playing = isPlaying, color = highlight, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = songSubtitle(song.artist, song.album, stringResource(R.string.player_empty_artist)),
                        style = MaterialTheme.typography.bodySmall,
                        // 13 to the title's 16 sp, about the proportion of the player's queue (12 to 15).
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selecting) {
                Spacer(Modifier.width(12.dp))
                Checkbox(checked = isPicked, onCheckedChange = null)
            }
        }
    }
}

/** "artist · album", or the artist alone without an album; [unknownArtist] stands in for no artist. */
internal fun songSubtitle(artist: String?, album: String?, unknownArtist: String): String =
    listOfNotNull(artist ?: unknownArtist, album?.takeIf { it.isNotBlank() }).joinToString(" · ")

private const val FLASH_MS = 1_200L

/**
 * Scrolls item [index] to the middle of the part of the list that isn't covered by its bottom
 * padding. A long way off it jumps most of the way first, so the animation stays short.
 */
private suspend fun LazyListState.centerItem(index: Int) {
    snapshotFlow { layoutInfo.viewportSize.height }.first { it > 0 }
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) {
        val first = firstVisibleItemIndex
        if (abs(first - index) > JUMP_ITEMS) {
            scrollToItem((if (index > first) index - JUMP_ITEMS else index + JUMP_ITEMS).coerceAtLeast(0))
        }
        animateScrollToItem(index)
    }
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val middle = (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding) / 2f
    animateScrollBy(item.offset + item.size / 2f - middle)
}

private const val JUMP_ITEMS = 12
