package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.ui.MatchViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.PlayingBars

/** Playing the library's songs while their matches are checked, on the page and in its sheet. */
internal class MatchListening(
    private val viewModel: MatchViewModel,
    val currentSongId: Long?,
    val isPlaying: Boolean,
    private val onPlay: (List<Song>, Int) -> Unit,
    private val onPlayPause: () -> Unit,
) {
    /** Plays the song and what follows it in its group, or pauses it or goes on if it is the current one. */
    fun toggle(songId: Long) = if (songId == currentSongId) onPlayPause() else viewModel.playFrom(songId, onPlay)
}

/** For the library's song [songId]; it has the moving bars while that plays. All of it has the [tint], if there is one. */
@Composable
internal fun ListenButton(songId: Long, title: String, listening: MatchListening, modifier: Modifier = Modifier, tint: Color? = null) {
    val isCurrent = songId == listening.currentSongId
    val isPlaying = isCurrent && listening.isPlaying
    val label = stringResource(if (isPlaying) R.string.match_pause else R.string.match_play, title)
    IconButton(onClick = { listening.toggle(songId) }, modifier = modifier.size(48.dp).semantics { contentDescription = label }) {
        val highlight = tint ?: MaterialTheme.colorScheme.primary
        if (isPlaying) {
            PlayingBars(playing = true, color = highlight, modifier = Modifier.size(20.dp))
        } else {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = if (isCurrent) highlight else tint ?: MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
