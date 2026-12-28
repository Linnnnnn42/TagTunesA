package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AppTag
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.ui.components.AttachAppTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.AttachTagChip
import io.github.linnnnnn42.tagtunesa.ui.components.SectionedTagChips
import io.github.linnnnnn42.tagtunesa.ui.components.TagChipSection

private val SidePageMaxWidth = 640.dp

/** The height over which a side page's content fades out as it scrolls up under the header. */
internal val HeaderFadeHeight = 24.dp

/**
 * Content scrolling up under the header fades out rather than being cut off. At rest nothing is
 * faded: the content starts [HeaderFadeHeight] down.
 */
internal fun Modifier.headerFade(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = HeaderFadeHeight.toPx()),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * The player's side pages, the play queue and the song's tags, under a shared header like the
 * floating player's: the cover, title and play button land in it (see [PlayerContent]).
 */
@Composable
internal fun SidePages(
    song: Song?,
    playback: PlaybackState,
    lyrics: Lyrics,
    /** Sweep the header's lyric line word by word, see [LyricsStyle.lineWordByWord]. */
    lineWordByWord: Boolean,
    palette: PlayerPalette,
    anchors: MorphAnchors,
    /** The pager's position and how far it is from the main page, see [PlayerContent]. */
    position: () -> Float,
    progress: () -> Float,
    /** Sideways the pages keep to a readable width in the middle, clear of the camera cutout. */
    landscape: Boolean,
    queueShown: Boolean,
    tagsShown: Boolean,
    queue: PlayQueue,
    ai: PlayerAi?,
    tagSections: List<TagChipSection>,
    attachedTagIds: Set<Long>,
    inheritedTagIds: Set<Long>,
    onNewTag: () -> Unit,
    actions: FullPlayerActions,
) {
    val hasSong = song != null
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (landscape) Modifier.safeDrawingPadding() else Modifier.statusBarsPadding().navigationBarsPadding())
            .wrapContentWidth()
            .widthIn(max = SidePageMaxWidth)
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(TopBarHeight))
        // Header like the floating player's; the cover, title and play button land here.
        Row(
            Modifier
                .fillMaxWidth()
                .height(68.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(52.dp).anchor(anchors) { anchors.tagsCover = it })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = song?.title ?: stringResource(R.string.player_empty_title),
                    fontSize = HEADER_TITLE_SP.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .fillMaxWidth()
                        .anchor(anchors) { anchors.tagsTitle = it }
                        .graphicsLayer { alpha = 0f },
                )
                val lyricFade = Modifier.graphicsLayer { alpha = ((progress() - 0.5f) * 2f).coerceIn(0f, 1f) }
                val line = currentSyncedLine(lyrics, playback.positionMs)
                val sweep = remember(line, lineWordByWord) { headerLineSweep(line?.takeIf { lineWordByWord }) }
                if (sweep != null) {
                    KaraokeLine(
                        line = sweep,
                        // Only while a side page is shown: the header is hidden on the main page.
                        clock = rememberSteadyPlaybackClock(playback.positionMs, playback.isPlaying, enabled = queueShown || tagsShown),
                        color = palette.sweepLit,
                        dimColor = palette.sweepDim,
                        style = LocalTextStyle.current.merge(
                            TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                        ),
                        maxLines = 1,
                        modifier = lyricFade,
                    )
                } else {
                    Text(
                        text = currentLyricLine(lyrics, playback.positionMs),
                        color = palette.lyrics,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = lyricFade.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(44.dp).anchor(anchors) { anchors.tagsPlay = it })
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (queueShown && hasSong) {
                QueueList(
                    queue = queue,
                    playing = playback.isPlaying,
                    palette = palette,
                    onPlayAt = actions.onPlayAt,
                    modifier = Modifier
                        .fillMaxSize()
                        .queueFade(position),
                )
            }
            if (tagsShown && hasSong) {
                TagsPage(ai, playback.isPlaying, tagSections, attachedTagIds, inheritedTagIds, palette, position, onNewTag, actions)
            }
        }
    }
}

/** The song's tags to attach or detach, with the AI's suggestion on top. */
@Composable
private fun TagsPage(
    ai: PlayerAi?,
    playing: Boolean,
    tagSections: List<TagChipSection>,
    attachedTagIds: Set<Long>,
    inheritedTagIds: Set<Long>,
    palette: PlayerPalette,
    position: () -> Float,
    onNewTag: () -> Unit,
    actions: FullPlayerActions,
) {
    Column(
        Modifier
            .fillMaxSize()
            .tagsFade(position)
            .headerFade()
            .verticalScroll(rememberScrollState())
            .padding(top = HeaderFadeHeight, bottom = 24.dp),
    ) {
        if (ai != null) {
            val tagNames = remember(tagSections) {
                tagSections.flatMap { it.tags }.associate { it.id to it.name }
            }
            PlayerAiSuggestions(ai, playing, attachedTagIds, tagNames, palette, Modifier.padding(bottom = 8.dp))
        }
        SectionedTagChips(
            sections = tagSections,
            modifier = Modifier.fillMaxWidth(),
            titleColor = palette.title.copy(alpha = 0.7f),
            centered = true,
            leading = {
                AssistChip(
                    onClick = onNewTag,
                    label = { Text(stringResource(R.string.tags_new_title)) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                    },
                    shape = RoundedCornerShape(50),
                    colors = AssistChipDefaults.assistChipColors(
                        labelColor = palette.title,
                        leadingIconContentColor = palette.title,
                    ),
                    border = AssistChipDefaults.assistChipBorder(
                        enabled = true,
                        borderColor = palette.title.copy(alpha = 0.45f),
                    ),
                )
                AttachAppTagChip(
                    tag = AppTag.HiddenFromTagi,
                    attached = AppTag.HiddenFromTagi.id in attachedTagIds,
                    onClick = { actions.onToggleTag(AppTag.HiddenFromTagi.id) },
                    accent = palette.title,
                    onAccent = palette.onTitle,
                    idleContent = palette.title,
                )
            },
        ) { tag ->
            AttachTagChip(
                name = tag.name,
                attached = tag.id in attachedTagIds,
                inherited = tag.id in inheritedTagIds,
                onClick = { actions.onToggleTag(tag.id) },
                accent = palette.title,
                onAccent = palette.onTitle,
                idleContent = palette.title,
            )
        }
    }
}
