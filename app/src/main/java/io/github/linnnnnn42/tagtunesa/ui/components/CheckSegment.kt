package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** One of several things to tick in a dialog, in a list in segments: its [title], and under it what there is to say of it. */
@Composable
internal fun CheckSegment(
    title: String,
    isTicked: Boolean,
    onTick: (Boolean) -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    details: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    // Dialogs are lighter or darker than the page; this is the color of the page.
    Surface(shape = segmentShape(isFirst, isLast), color = colors.surface, contentColor = colors.onSurface, modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .toggleable(value = isTicked, role = Role.Checkbox, onValueChange = onTick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // The row carries the toggle.
            Checkbox(checked = isTicked, onCheckedChange = null)
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { details() }
            }
        }
    }
}
