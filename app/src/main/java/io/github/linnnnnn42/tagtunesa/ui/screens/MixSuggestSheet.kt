package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.PresetResult
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.MixCard
import io.github.linnnnnn42.tagtunesa.ui.MixSuggestState
import io.github.linnnnnn42.tagtunesa.ui.MixSuggestViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.TagRuleChip
import java.util.Locale

/** What can be done with a suggested combination. */
class MixSuggestActions(
    /** Sets the Mix tab's filter to the combination. */
    val onListen: (name: String, rule: Map<Long, TagFilterState>) -> Unit,
    val onSave: (name: String, rule: Map<Long, TagFilterState>, onResult: (PresetResult) -> Unit) -> Unit,
    /** The name of the preset whose rule is exactly this, if any. */
    val savedAs: (rule: Map<Long, TagFilterState>) -> String?,
    val onOpenSettings: () -> Unit,
)

/**
 * Tagi suggests combinations of the user's tags to listen to, over the Mix tab: an optional
 * request, then three combinations with their tags, why they fit and how many songs they give.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MixSuggestSheet(
    viewModel: MixSuggestViewModel,
    actions: MixSuggestActions,
    onDismiss: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    // Some tag is on a song in the library: otherwise there is nothing to combine (null: not
    // known yet, so the hint doesn't flash up while the library is read).
    val canSuggest by viewModel.canSuggest.collectAsStateWithLifecycle()
    val hasTags = canSuggest != false
    val hidden by viewModel.hiddenExamples.collectAsStateWithLifecycle()
    val language = LocalConfiguration.current.locales[0].getDisplayLanguage(Locale.ENGLISH)
    val focus = LocalFocusManager.current
    val hasKey = settings.apiKey.isNotBlank()
    // The same request again gives other combinations.
    val again = state.answered && query.trim() == state.request
    val canAsk = hasKey && canSuggest == true && !state.running
    // The card being saved, by its place in the list and its name (the suggestions outlive a
    // rotation; a new batch arriving meanwhile closes the dialog rather than save another one).
    var savingIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var savingName by rememberSaveable { mutableStateOf("") }

    fun ask() {
        focus.clearFocus()
        if (canAsk) viewModel.ask(language)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.mix_suggest_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.mix_suggest_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            when {
                // The settings open under the sheet, so it closes first.
                !hasKey -> NoKeyCard {
                    onDismiss()
                    actions.onOpenSettings()
                }
                !hasTags -> Hint(stringResource(R.string.mix_suggest_no_tags))
                else -> {
                    OutlinedTextField(
                        value = query,
                        onValueChange = viewModel::setQuery,
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.mix_suggest_placeholder)) },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(onClick = { viewModel.setQuery("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.mix_suggest_clear))
                                }
                            }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { ask() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = ::ask,
                        enabled = canAsk,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Icon(
                            if (again) Icons.Rounded.Cached else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(if (again) R.string.mix_suggest_more else R.string.mix_suggest_ask))
                    }
                    if (hidden > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            pluralStringResource(R.plurals.mix_suggest_hidden, hidden, hidden),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Results(
                        state = state,
                        cards = cards,
                        savedAs = actions.savedAs,
                        onListen = { card ->
                            onDismiss()
                            actions.onListen(card.name, card.rule)
                        },
                        onSave = {
                            savingIndex = cards.indexOf(it).takeIf { i -> i >= 0 }
                            savingName = it.name
                        },
                    )
                }
            }
        }
    }

    savingIndex?.let(cards::getOrNull)?.takeIf { it.name == savingName }?.let { card ->
        PresetNameDialog(
            title = stringResource(R.string.playing_save_preset),
            confirmLabel = stringResource(R.string.alert_save),
            initial = card.name,
            onConfirm = { name, onResult -> actions.onSave(name, card.rule, onResult) },
            onDismiss = { savingIndex = null },
        )
    }
}

@Composable
private fun Results(
    state: MixSuggestState,
    cards: List<MixCard>,
    savedAs: (Map<Long, TagFilterState>) -> String?,
    onListen: (MixCard) -> Unit,
    onSave: (MixCard) -> Unit,
) {
    val running = state.running
    val error = state.error
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (running) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.mix_suggest_running),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (error != null) ErrorLine(error)
        // From the answer itself: the cards are worked out again each time the sheet opens.
        val found = state.suggestions.size
        if (state.answered && !running && error == null && found < state.asked) {
            Text(
                if (found == 0) {
                    stringResource(R.string.mix_suggest_none)
                } else {
                    pluralStringResource(R.plurals.mix_suggest_fewer, found, found)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        cards.forEach { card ->
            SuggestionCard(card, savedAs(card.rule), onListen = { onListen(card) }, onSave = { onSave(card) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionCard(card: MixCard, savedAs: String?, onListen: () -> Unit, onSave: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        card.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // Saved under another name (renamed while saving, or an existing preset).
                    if (savedAs != null && savedAs != card.name.trim()) {
                        Text(
                            stringResource(R.string.mix_suggest_preset_name, savedAs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    pluralStringResource(R.plurals.songs_count, card.songCount, card.songCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                card.tags.forEach { TagRuleChip(it.name, it.state, it.isGroup) }
            }
            if (card.reason.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    card.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = onListen, enabled = card.songCount > 0) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.mix_suggest_listen))
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onSave, enabled = savedAs == null) {
                    Icon(
                        if (savedAs == null) Icons.Rounded.BookmarkAdd else Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(
                        stringResource(if (savedAs == null) R.string.mix_suggest_save else R.string.mix_suggest_saved),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
