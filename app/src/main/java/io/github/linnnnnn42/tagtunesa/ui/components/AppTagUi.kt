package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LabelOff
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.ui.FilterTag

/** The icon that sets one of the app's own tags apart from the user's, wherever it shows. */
val AppTag.icon: ImageVector
    get() = when (this) {
        AppTag.Untagged -> Icons.Rounded.LabelOff
        AppTag.AllSongs -> Icons.Rounded.LibraryMusic
        AppTag.HiddenFromTagi -> Icons.Rounded.VisibilityOff
    }

/** The icon of artists, wherever one shows beside tags. */
val ArtistIcon: ImageVector get() = Icons.Rounded.Person

/** The icon a filter tag leads with, which sets it apart from a tag of the user's. */
val FilterTag.icon: ImageVector? get() = app?.icon ?: ArtistIcon.takeIf { isArtist }

/** Its name in the app's language; never stored, so it follows a change of language. */
@get:StringRes
val AppTag.nameRes: Int
    get() = when (this) {
        AppTag.Untagged -> R.string.app_tag_untagged
        AppTag.AllSongs -> R.string.app_tag_all_songs
        AppTag.HiddenFromTagi -> R.string.app_tag_hidden_from_tagi
    }

@Composable
fun AppTag.label(): String = stringResource(nameRes)

/** The name to show for a filter tag: the user's, or the app's own in the app's language. */
@Composable
fun FilterTag.label(): String = app?.label() ?: name
