package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.ShownArtists

/** What artists are shown as, see `AppContainer.shownArtists`. */
val LocalShownArtists = compositionLocalOf { ShownArtists.Plain }

/**
 * The song's artist line as it is shown. Pages about what the file itself says, as those that compare it with a
 * platform's, take the song's own instead.
 */
@Composable
internal fun shownArtist(song: Song): String? = LocalShownArtists.current.line(song)
