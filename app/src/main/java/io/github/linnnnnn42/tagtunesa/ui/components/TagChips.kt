package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.TagResult
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.TagWithCount
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.AppTags
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.FilterTag

/**
 * Tag button of the Playing-tab filter. A tap cycles neutral -> include -> require -> exclude;
 * a long press ([onLongClick]) requires an unused tag and resets any other.
 * The state is conveyed by icon and style, not by color alone. A group tag ([isGroup]) keeps a
 * tertiary border and a group icon in every state, like groups in the Tags tab. One of the app's
 * own tags ([appTag]) leads with its icon, as an artist does ([isArtist]); not all of those tags can
 * be required.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TriStateTagChip(
    name: String,
    state: TagFilterState,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    isGroup: Boolean = false,
    appTag: AppTag? = null,
    isArtist: Boolean = false,
) {
    val icon = leadingIcon(appTag, isArtist)
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val (container, content, stateIcon) = tagStateStyle(state)
    val border = when {
        isGroup -> BorderStroke(1.5.dp, colors.tertiary)
        state == TagFilterState.Neutral -> BorderStroke(1.dp, colors.outlineVariant)
        else -> null
    }
    val description = tagStateDescription(spokenTagName(name, isGroup, isArtist), state)
    val longClickLabel = tagLongPressLabel(state, appTag)
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        border = border,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .combinedClickable(
                    role = Role.Button,
                    onClick = onClick,
                    onLongClickLabel = longClickLabel,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    },
                )
                .semantics { contentDescription = description }
                .padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    // The accent on the plain chip; on a filled chip, the chip's own content color.
                    tint = if (state == TagFilterState.Neutral) colors.primary else content,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Icon(stateIcon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (state == TagFilterState.Neutral) FontWeight.Medium else FontWeight.Bold,
                textDecoration = if (state == TagFilterState.Exclude) TextDecoration.LineThrough else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (isGroup) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Rounded.Category,
                    contentDescription = null,
                    // Purple on the plain chip; on a filled chip, the chip's own content color.
                    tint = if (state == TagFilterState.Neutral) colors.tertiary else content,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/**
 * The artists among the buttons of a filter: those in use. One that a tap took out of it stays until the user leaves
 * the page, so that a tap too many is easily made up for; with [clear] those go too. See [rememberFilterArtists].
 */
@Stable
class FilterArtists internal constructor() {
    private val touched = mutableStateSetOf<Long>()

    internal fun touch(artist: FilterTag) {
        touched += artist.id
    }

    fun clear() = touched.clear()

    internal fun shown(artists: List<FilterTag>): List<FilterTag> =
        artists.filter { it.state != TagFilterState.Neutral || it.id in touched }
}

/** For as long as the page is there, or until it is for another filter ([key]). */
@Composable
fun rememberFilterArtists(key: Any? = null): FilterArtists = remember(key) { FilterArtists() }

/**
 * The tag buttons of a filter, the Mix tab's or a preset's rule: the app's own tags ([appTags])
 * with the button to pick artists ([onPickArtists]) and those of the [artists] that are to show, then the
 * user's [tags], or a note when there are none.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagFilterChips(
    appTags: List<FilterTag>,
    artists: List<FilterTag>,
    filterArtists: FilterArtists,
    tags: List<FilterTag>,
    onPickArtists: () -> Unit,
    onCycle: (FilterTag) -> Unit,
    onLongPress: (FilterTag) -> Unit,
) {
    @Composable
    fun chip(tag: FilterTag) = TriStateTagChip(
        name = tag.label(),
        state = tag.state,
        isGroup = tag.isGroup,
        appTag = tag.app,
        isArtist = tag.isArtist,
        onClick = {
            if (tag.isArtist) filterArtists.touch(tag)
            onCycle(tag)
        },
        onLongClick = {
            if (tag.isArtist) filterArtists.touch(tag)
            onLongPress(tag)
        },
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            appTags.forEach { chip(it) }
            PickArtistsChip(onPickArtists)
            filterArtists.shown(artists).forEach { artist -> key(artist.id) { chip(artist) } }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 10.dp),
        )
        if (tags.isEmpty()) {
            Text(
                text = stringResource(R.string.songs_edit_tags_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tags.forEach { chip(it) }
            }
        }
    }
}

/**
 * Among the tag buttons of a filter, but no tag: it opens the list to pick artists from. Clickable the way
 * [TriStateTagChip] is: a [Surface] with an `onClick` takes up 48 dp and would sit lower than the chips beside it.
 */
@Composable
private fun PickArtistsChip(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(50),
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onClick)
                .padding(start = 10.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(ArtistIcon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.artists), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, maxLines = 1)
            Spacer(Modifier.width(2.dp))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}

/** The icon that sets a chip apart from that of a tag of the user's. */
private fun leadingIcon(appTag: AppTag?, isArtist: Boolean): ImageVector? = appTag?.icon ?: ArtistIcon.takeIf { isArtist }

/** What a chip is read out as: a tag, a group and an artist may have the same name. */
@Composable
private fun spokenTagName(name: String, isGroup: Boolean, isArtist: Boolean): String = when {
    isGroup -> stringResource(R.string.tag_group_name, name)
    isArtist -> stringResource(R.string.tag_artist_name, name)
    else -> name
}

/** How a tag or an artist called [name] in a filter state is read out. */
@Composable
internal fun tagStateDescription(name: String, state: TagFilterState): String = when (state) {
    TagFilterState.Neutral -> stringResource(R.string.tag_state_neutral, name)
    TagFilterState.Include -> stringResource(R.string.tag_state_include, name)
    TagFilterState.Require -> stringResource(R.string.tag_state_require, name)
    TagFilterState.Exclude -> stringResource(R.string.tag_state_exclude, name)
}

/** What a long press does to a tag in [state]; null when that is what a tap does. */
@Composable
internal fun tagLongPressLabel(state: TagFilterState, appTag: AppTag? = null): String? = when {
    state != TagFilterState.Neutral -> stringResource(R.string.tag_state_reset)
    AppTags.canRequire(appTag) -> stringResource(R.string.tag_state_to_require)
    // An unused app tag that can't be required.
    else -> null
}

/** Container color, content color and icon of a tag in a filter state. */
@Composable
internal fun tagStateStyle(state: TagFilterState): Triple<Color, Color, ImageVector> {
    val colors = MaterialTheme.colorScheme
    return when (state) {
        TagFilterState.Neutral -> Triple(colors.surfaceContainerLow, colors.onSurface, Icons.Rounded.Add)
        TagFilterState.Include -> Triple(colors.primary, colors.onPrimary, Icons.Rounded.Check)
        TagFilterState.Require -> Triple(colors.secondary, colors.onSecondary, Icons.Rounded.FilterAlt)
        TagFilterState.Exclude -> Triple(colors.errorContainer, colors.onErrorContainer, Icons.Rounded.Remove)
    }
}

/**
 * A small read-only tag of a preset's rule, styled like [TriStateTagChip] in the same state, so
 * the rule reads at a glance: included, required, excluded.
 */
@Composable
fun TagRuleChip(
    name: String,
    state: TagFilterState,
    isGroup: Boolean,
    modifier: Modifier = Modifier,
    appTag: AppTag? = null,
    isArtist: Boolean = false,
) {
    val icon = leadingIcon(appTag, isArtist)
    val (container, content, stateIcon) = tagStateStyle(state)
    val description = tagStateDescription(spokenTagName(name, isGroup, isArtist), state)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .let { if (isGroup) it.border(1.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(50)) else it }
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(start = 7.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(3.dp))
        }
        Icon(stateIcon, contentDescription = null, tint = content, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            fontWeight = FontWeight.Bold,
            textDecoration = if (state == TagFilterState.Exclude) TextDecoration.LineThrough else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A chip that attaches / detaches a tag to a song, colored for the player background, or links two
 * tags in the hierarchy.
 *
 * [inherited] marks a tag the song already belongs to through one of its sub-tags; tapping it
 * still attaches the tag directly. For several songs at once, [partly] marks one that only some of them
 * have, and says how many for screen readers. A group tag ([isGroup]) has the border and icon it has in
 * [TriStateTagChip], grayed out while the chip is disabled. [icon] shows while the tag isn't
 * attached; one of the app's own tags has its own, see [AttachAppTagChip].
 */
@Composable
fun AttachTagChip(
    name: String,
    attached: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    inherited: Boolean = false,
    partly: String? = null,
    isGroup: Boolean = false,
    icon: ImageVector? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    onAccent: Color = MaterialTheme.colorScheme.onPrimary,
    idleContent: Color = MaterialTheme.colorScheme.onSurface,
) {
    val groupColor = MaterialTheme.colorScheme.tertiary
    val isHalf = inherited || partly != null
    val spokenName = if (isGroup) stringResource(R.string.tag_group_name, name) else name
    FilterChip(
        selected = attached,
        onClick = onClick,
        enabled = enabled,
        label = {
            if (isGroup) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Rounded.Category,
                        contentDescription = null,
                        // Purple on the plain chip; on a filled or disabled one, the label's color.
                        tint = if (enabled && !attached) groupColor else LocalContentColor.current,
                        modifier = Modifier.size(14.dp),
                    )
                }
            } else {
                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        leadingIcon = when {
            attached -> {
                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
            }
            partly != null -> {
                { Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
            }
            inherited -> {
                { Icon(Icons.Rounded.AccountTree, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
            }
            icon != null -> {
                { Icon(icon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
            }
            else -> null
        },
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = if (isHalf) accent.copy(alpha = 0.16f) else Color.Transparent,
            labelColor = idleContent,
            iconColor = idleContent,
            selectedContainerColor = accent,
            selectedLabelColor = onAccent,
            selectedLeadingIconColor = onAccent,
        ),
        border = if (isGroup) {
            FilterChipDefaults.filterChipBorder(
                enabled = enabled,
                selected = attached,
                borderColor = groupColor,
                selectedBorderColor = groupColor,
                borderWidth = 1.5.dp,
                selectedBorderWidth = 1.5.dp,
            )
        } else {
            FilterChipDefaults.filterChipBorder(
                enabled = enabled,
                selected = attached,
                borderColor = if (isHalf) accent.copy(alpha = 0.6f) else idleContent.copy(alpha = 0.45f),
                selectedBorderColor = accent,
            )
        },
        modifier = modifier
            .let { if (isGroup) it.semantics { contentDescription = spokenName } else it }
            .let {
                if (isHalf && !attached) {
                    val description = partly ?: stringResource(R.string.tag_inherited, name)
                    it.semantics { stateDescription = description }
                } else {
                    it
                }
            },
    )
}

/** [AttachTagChip] for a tag of the app's own that songs can be given, with its icon and name. */
@Composable
fun AttachAppTagChip(
    tag: AppTag,
    attached: Boolean,
    onClick: () -> Unit,
    accent: Color = MaterialTheme.colorScheme.primary,
    onAccent: Color = MaterialTheme.colorScheme.onPrimary,
    idleContent: Color = MaterialTheme.colorScheme.onSurface,
) = AttachTagChip(
    name = tag.label(),
    attached = attached,
    onClick = onClick,
    icon = tag.icon,
    accent = accent,
    onAccent = onAccent,
    idleContent = idleContent,
)

/** Makes a new tag, after the chips of those there are. */
@Composable
internal fun NewTagChip(onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(stringResource(R.string.tags_new_title)) },
        leadingIcon = {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
        },
        shape = RoundedCornerShape(50),
        // As strong as that of the tags beside it.
        border = AssistChipDefaults.assistChipBorder(
            enabled = true,
            borderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
        ),
    )
}

/** Bottom sheet to edit the tags of any song without playing it (swipe a song left). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SongTagsSheet(
    song: Song,
    /** The plain tags to pick from, sectioned by group (see [tagChipSections]). */
    sections: List<TagChipSection>,
    attachedIds: Set<Long>,
    inheritedIds: Set<Long>,
    onToggle: (tagId: Long, attach: Boolean) -> Unit,
    onCreateTag: (name: String, onResult: (TagResult) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    /** Opens the AI tag helper for this song; null hides the button. */
    onAiSuggest: (() -> Unit)? = null,
    /** The platform the song is matched on, or null. */
    matchedOn: String?,
    /** Opens what the song is on platforms. */
    onMatch: () -> Unit,
    /** Whether Lyrico is installed; its button is greyed when it isn't. */
    hasLyrico: Boolean,
    /** Opens the song in Lyrico to edit its tags, lyrics and cover, or says that it isn't installed. */
    onEditInLyrico: () -> Unit,
    /** Opens how this artist tag, the song's, is split into artists. */
    onArtist: (String) -> Unit,
    /** Whether songs can be deleted on this version of Android; without it nothing is said of it. */
    canTrash: Boolean,
    /** Has the system ask whether to move the song to its trash; null while that has to wait. */
    onTrash: (() -> Unit)?,
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    if (creating) {
        // Group tags can't be put on songs, so the dialog only makes plain tags here.
        NewTagDialog(
            allowGroup = false,
            note = stringResource(R.string.tags_new_attach_note),
            onCreate = { name, _, onResult -> onCreateTag(name, onResult) },
            onDismiss = { creating = false },
        )
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                // Starts above what is in the containers.
                modifier = Modifier.padding(start = 28.dp, end = 24.dp, bottom = 12.dp),
            ) {
                CoverArt(song.coverPath, Modifier.size(56.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SongArtistLine(song, onArtist)
                }
                MatchIconButton(matchedOn, MaterialTheme.colorScheme.primary, onMatch)
                LyricoIconButton(hasLyrico, MaterialTheme.colorScheme.primary, onEditInLyrico)
            }
            // Takes what the rest leaves, so that many tags scroll rather than push the container below out.
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 40.dp)) {
                    Text(
                        stringResource(R.string.songs_edit_tags),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    if (onAiSuggest != null && sections.isNotEmpty()) {
                        TextButton(onClick = onAiSuggest) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.ai_suggest_for_song))
                        }
                    }
                }
                Spacer(Modifier.padding(top = 4.dp))
                if (sections.isEmpty()) {
                    Text(
                        stringResource(R.string.songs_edit_tags_empty_new),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                SectionedTagChips(
                    sections = sections,
                    // The space below scrolls with the tags, so that they are only cut off by the container's edge.
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
                    leading = {
                        val hidden = AppTag.HiddenFromTagi.id in attachedIds
                        AttachAppTagChip(AppTag.HiddenFromTagi, hidden, onClick = { onToggle(AppTag.HiddenFromTagi.id, !hidden) })
                    },
                    trailing = { NewTagChip(onClick = { creating = true }) },
                ) { tag ->
                    val attached = tag.id in attachedIds
                    AttachTagChip(
                        name = tag.name,
                        attached = attached,
                        inherited = tag.id in inheritedIds,
                        onClick = { onToggle(tag.id, !attached) },
                    )
                }
            }
            if (canTrash) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp),
                ) {
                    PanelAction(
                        Icons.Rounded.Delete,
                        stringResource(R.string.duplicates_trash),
                        stringResource(R.string.song_trash_desc),
                        onTrash,
                    )
                }
            }
        }
    }
}
