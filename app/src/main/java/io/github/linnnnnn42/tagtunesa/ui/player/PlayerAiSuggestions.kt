package io.github.linnnnnn42.tagtunesa.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.ai.SongSuggestion
import io.github.linnnnnn42.tagtunesa.ui.components.Tagi
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import io.github.linnnnnn42.tagtunesa.ui.components.rememberSettledPlaying
import io.github.linnnnnn42.tagtunesa.ui.components.rememberSpinnerVerb
import io.github.linnnnnn42.tagtunesa.ui.screens.aiErrorMessage

/** The AI's view of the playing song, and what the full player can do with it. */
class PlayerAi(
    val state: SongSuggestion,
    /** Asks now (or again). */
    val onAsk: () -> Unit,
    /** Puts these tags on the song. */
    val onAccept: (Set<Long>) -> Unit,
)

/**
 * Above the song's tags: the tags the AI suggests that the song doesn't have yet, as dashed
 * chips to add one by one or all at once. While the AI is still thinking Tagi says so; before
 * anything was asked there is a button to ask.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerAiSuggestions(
    ai: PlayerAi,
    /** Music is playing: Tagi, when it has nothing to say, enjoys it instead of waiting. */
    playing: Boolean,
    attachedTagIds: Set<Long>,
    tagNames: Map<Long, String>,
    palette: PlayerPalette,
    modifier: Modifier = Modifier,
) {
    // Tagi wears the player's colors here.
    val scheme = MaterialTheme.colorScheme.copy(primary = palette.title, onPrimary = palette.onTitle)
    val text = palette.title.copy(alpha = 0.8f)
    // Not for a buffering blip: Tagi keeps dancing through it.
    val grooving = rememberSettledPlaying(playing)
    MaterialTheme(colorScheme = scheme) {
        AnimatedContent(
            targetState = ai.state,
            contentKey = { it::class },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "aiSuggestion",
            modifier = modifier.fillMaxWidth(),
        ) { state ->
            when (state) {
                SongSuggestion.None -> StatusRow(if (grooving) TagiMood.Grooving else TagiMood.Idle) {
                    TextButton(onClick = ai.onAsk) {
                        Text(stringResource(R.string.player_ai_ask), color = palette.title)
                    }
                }

                SongSuggestion.Loading -> StatusRow(TagiMood.Thinking) {
                    Text(rememberSpinnerVerb(), style = MaterialTheme.typography.bodyMedium, color = text)
                }

                // Its eyes shut, and nothing to tap: the song isn't asked about.
                SongSuggestion.Hidden -> StatusRow(TagiMood.Meditating) {
                    Text(
                        stringResource(R.string.player_ai_hidden),
                        style = MaterialTheme.typography.bodyMedium,
                        color = text,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }

                is SongSuggestion.Failed -> StatusRow(TagiMood.Oops) {
                    Text(
                        aiErrorMessage(state.error),
                        style = MaterialTheme.typography.bodyMedium,
                        color = text,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(onClick = ai.onAsk) { Text(stringResource(R.string.ai_retry), color = palette.title) }
                }

                is SongSuggestion.Ready -> {
                    val fresh = state.tagIds.filter { it !in attachedTagIds && it in tagNames }
                    if (fresh.isEmpty()) {
                        val nothing = state.tagIds.none { it in tagNames }
                        StatusRow(if (nothing) TagiMood.Puzzled else TagiMood.Happy) {
                            Text(
                                stringResource(if (nothing) R.string.player_ai_nothing else R.string.player_ai_all_attached),
                                style = MaterialTheme.typography.bodyMedium,
                                color = text,
                            )
                            AskAgainButton(ai.onAsk, palette)
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            StatusRow(TagiMood.Happy) {
                                Text(stringResource(R.string.player_ai_title), style = MaterialTheme.typography.bodyMedium, color = text)
                                AskAgainButton(ai.onAsk, palette)
                                TextButton(onClick = { ai.onAccept(fresh.toSet()) }) {
                                    Text(stringResource(R.string.player_ai_accept_all), color = palette.title)
                                }
                            }
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                fresh.forEach { id ->
                                    SuggestedTagChip(tagNames.getValue(id), palette.title) { ai.onAccept(setOf(id)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Tagi in [mood] followed by [content], centered. */
@Composable
private fun StatusRow(mood: TagiMood, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tagi(mood, size = 18.dp)
        Spacer(Modifier.width(10.dp))
        content()
    }
}

@Composable
private fun AskAgainButton(onClick: () -> Unit, palette: PlayerPalette) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(
            Icons.Rounded.Refresh,
            contentDescription = stringResource(R.string.player_ai_ask_again),
            tint = palette.title.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A suggested tag: a dashed outline, not a real chip yet. Tap to put it on the song. */
@Composable
private fun SuggestedTagChip(name: String, color: Color, onClick: () -> Unit) {
    val description = stringResource(R.string.player_ai_add_tag, name)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .drawBehind {
                val stroke = 1.5.dp.toPx()
                drawRoundRect(
                    color = color.copy(alpha = 0.6f),
                    topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(size.height / 2),
                    style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .heightIn(min = 32.dp)
            .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Add, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(name, style = MaterialTheme.typography.labelLarge, color = color, textAlign = TextAlign.Center)
    }
}
