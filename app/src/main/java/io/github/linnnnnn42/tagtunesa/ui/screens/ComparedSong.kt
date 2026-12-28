package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.ui.components.formatDuration

/**
 * A song of the library or of a platform, laid out the same way so that two under each other can be
 * compared at a glance. The length is at the right end and always whole, whatever has to be cut for it: with
 * the title, it is what tells versions apart. One that is too far from [comparedMs], that of the library's
 * song, stands out.
 */
@Composable
internal fun ComparedSong(
    title: String,
    artist: String,
    album: String?,
    durationMs: Long?,
    modifier: Modifier = Modifier,
    /** What a platform adds to the title. */
    alias: String? = null,
    comparedMs: Long? = null,
    titleStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    titleLines: Int = 1,
    isHeading: Boolean = false,
) {
    Column(modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                title,
                style = titleStyle,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .alignByBaseline()
                    .then(if (isHeading) Modifier.semantics { heading() } else Modifier),
            )
            Length(durationMs?.takeIf { it > 0 }, comparedMs, Modifier.alignByBaseline())
        }
        // On its own line: it may be all that tells the song from another version.
        if (!alias.isNullOrBlank()) Small(alias)
        val more = listOfNotNull(artist, album).filter { it.isNotBlank() }
        if (more.isNotEmpty()) Small(more.joinToString(" · "), maxLines = 2)
    }
}

@Composable
private fun Length(durationMs: Long?, comparedMs: Long?, modifier: Modifier) {
    val isApart = SongCandidates.areLengthsApart(durationMs, comparedMs)
    val text = durationMs?.let(::formatDuration) ?: "--:--"
    val spoken = when {
        durationMs == null -> stringResource(R.string.match_length_unknown)
        isApart -> stringResource(R.string.match_length_differs, text)
        else -> text
    }
    Text(
        text,
        // The same style wherever it is, so that the digits of two are under each other.
        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
        color = if (isApart) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false,
        modifier = modifier.semantics { contentDescription = spoken },
    )
}

@Composable
private fun Small(text: String, maxLines: Int = 1) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}
