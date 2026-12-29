package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
 *
 * With a [label] that and the length are on the first line, and the title has the next to itself.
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
    /** Of the lines under the title. */
    detailStyle: TextStyle = MaterialTheme.typography.bodySmall,
    label: (@Composable () -> Unit)? = null,
) {
    @Composable
    fun Title(modifier: Modifier) = Text(
        title,
        style = titleStyle,
        maxLines = titleLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.then(if (isHeading) Modifier.semantics { heading() } else Modifier),
    )

    val length = durationMs?.takeIf { it > 0 }
    Column(modifier.fillMaxWidth()) {
        if (label == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Title(Modifier.weight(1f).alignByBaseline())
                Length(length, comparedMs, Modifier.alignByBaseline())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { label() }
                Length(length, comparedMs, Modifier)
            }
            Title(Modifier.padding(top = 8.dp))
        }
        // Each on a line of its own, so that a long one leaves the others alone. The alias may be all that tells
        // the song from another version.
        listOf(alias, artist, album).forEach { if (!it.isNullOrBlank()) Detail(it, detailStyle) }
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
private fun Detail(text: String, style: TextStyle) {
    Text(
        text,
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
