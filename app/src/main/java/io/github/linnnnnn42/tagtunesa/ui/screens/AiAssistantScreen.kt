package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.AiScope
import io.github.linnnnnn42.tagtunesa.domain.LoneSong
import io.github.linnnnnn42.tagtunesa.domain.TagFinding
import io.github.linnnnnn42.tagtunesa.ui.AiEvent
import io.github.linnnnnn42.tagtunesa.ui.AiViewModel
import io.github.linnnnnn42.tagtunesa.ui.ArtistsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.Tagi
import io.github.linnnnnn42.tagtunesa.ui.components.TagiMood
import io.github.linnnnnn42.tagtunesa.ui.components.LocalShownArtists
import io.github.linnnnnn42.tagtunesa.ui.components.LocalTagiElsewhere
import io.github.linnnnnn42.tagtunesa.ui.components.steadyStatusBarsPadding
import kotlinx.coroutines.launch

/**
 * AI tag helper: suggests tags for songs (reviewed, then merged into or replacing their tags) or
 * sorts songs into tags checked in the tag tree, and tidies up the tag library. When [initialSong]
 * is given it starts right away with that song; [initialTag] checks the tag (and its subtree) to
 * find songs for among all songs.
 */
@Composable
fun AiAssistantScreen(
    viewModel: AiViewModel,
    artistsViewModel: ArtistsViewModel,
    initialSong: Song?,
    initialTag: Long?,
    currentSong: Song?,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val resources = LocalResources.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val shownArtists = LocalShownArtists.current
    val snackbar = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var chosenScope by rememberSaveable(stateSaver = AiScopeSaver) {
        mutableStateOf(if (initialSong != null) AiScope(lone = LoneSong.This) else AiScope.Untagged)
    }
    // The choice outlives the song it is about: that isn't kept when the activity is made anew.
    fun AiScope.asItIsNow() = orDefault(hasThis = initialSong != null).shownAs(shownArtists)
    val scope = remember(chosenScope, initialSong != null, shownArtists) { chosenScope.asItIsNow() }
    var offerTagAll by rememberSaveable { mutableStateOf(false) }
    // Whether only the checked tags are to be put on songs, rather than any.
    var onlyChecked by rememberSaveable { mutableStateOf(false) }
    var checkedTags by rememberSaveable(stateSaver = CheckedTagsSaver) { mutableStateOf(emptySet<Long>()) }
    val hasKey = settings.apiKey.isNotBlank()

    // Whether initialTag was checked already, so that a rotation keeps what the user changed since.
    var initialTagChecked by rememberSaveable(initialTag) { mutableStateOf(false) }
    LaunchedEffect(initialTag) {
        // Picked from the tags page: ready to go, but started by the user, as it may be a big job.
        if (initialTag != null && !initialTagChecked) {
            initialTagChecked = true
            tab = 0
            chosenScope = AiScope.AllSongs
            onlyChecked = true
            val tags = viewModel.tags.value.associateBy { it.id }
            checkedTags = TagFinding.toggle(emptySet(), initialTag, viewModel.graph.value) { tags[it]?.isGroup == true }
        }
    }

    LaunchedEffect(initialSong?.id) {
        if (initialSong != null && hasKey) {
            tab = 0
            chosenScope = AiScope(lone = LoneSong.This)
            viewModel.suggestForSongs(listOf(initialSong))
        }
    }
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is AiEvent.SongsTagged -> {
                    val result = snackbar.showSnackbar(
                        resources.getQuantityString(R.plurals.ai_songs_tagged, event.count, event.count),
                        actionLabel = resources.getString(R.string.alert_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoSongs(event.previous)
                }

                is AiEvent.TagsAdded -> {
                    val result = snackbar.showSnackbar(
                        resources.getQuantityString(R.plurals.ai_songs_tagged, event.count, event.count),
                        actionLabel = resources.getString(R.string.alert_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoFound(event.deltas)
                }

                // Not waited for, so a quick run of long presses each replaces the last message.
                is AiEvent.ChangeDropped -> coroutineScope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val result = snackbar.showSnackbar(
                        resources.getString(
                            if (event.kept) R.string.ai_change_kept else R.string.ai_change_dropped,
                            event.tagName,
                        ),
                        actionLabel = resources.getString(R.string.alert_undo),
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.restoreChange(event.songId, event.tagId)
                }

                is AiEvent.LibraryEdited -> {
                    if (event.offerTagAll) offerTagAll = true
                    val result = snackbar.showSnackbar(
                        resources.getQuantityString(R.plurals.ai_library_edited, event.count, event.count),
                        actionLabel = resources.getString(R.string.alert_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        offerTagAll = false
                        viewModel.undoEdits(event.snapshot)
                    }
                }

                AiEvent.ApplyFailed -> snackbar.showSnackbar(resources.getString(R.string.ai_apply_failed))
            }
        }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .steadyStatusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.ai_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                }

                SingleChoiceSegmentedButtonRow(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    listOf(R.string.ai_tab_songs, R.string.ai_tab_library).forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = tab == index,
                            onClick = { tab = index },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                            label = { Text(stringResource(label)) },
                        )
                    }
                }

                if (!hasKey) {
                    NoKeyCard(onOpenSettings)
                }

                // Without a key the card above has the dozing Tagi, so the panes show icons instead.
                Box(Modifier.weight(1f)) {
                    CompositionLocalProvider(LocalTagiElsewhere provides !hasKey) {
                        if (tab == 0) {
                            SongsPane(
                                viewModel = viewModel,
                                artistsViewModel = artistsViewModel,
                                enabled = hasKey,
                                scope = scope,
                                onScope = { change -> chosenScope = change(chosenScope.asItIsNow()) },
                                onlyChecked = onlyChecked,
                                onOnlyChecked = { onlyChecked = it },
                                checkedTags = checkedTags,
                                onCheckedTags = { checkedTags = it },
                                initialSong = initialSong,
                                currentSong = currentSong,
                            )
                        } else {
                            LibraryPane(
                                viewModel = viewModel,
                                enabled = hasKey,
                                offerTagAll = offerTagAll,
                                onTagAll = {
                                    offerTagAll = false
                                    tab = 0
                                    chosenScope = AiScope.AllSongs
                                    onlyChecked = false
                                    checkedTags = emptySet()
                                    viewModel.suggestForSongs(viewModel.songs.value)
                                },
                            )
                        }
                    }
                }
            }
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 72.dp),
            )
        }
    }
}

@Composable
internal fun NoKeyCard(onOpenSettings: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Tagi(TagiMood.Sleepy, size = 24.dp)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.ai_no_key), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.ai_open_settings)) }
        }
    }
}

