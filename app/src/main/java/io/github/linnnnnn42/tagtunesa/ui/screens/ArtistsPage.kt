package io.github.linnnnnn42.tagtunesa.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.ArtistRow
import io.github.linnnnnn42.tagtunesa.ui.ArtistsViewModel
import io.github.linnnnnn42.tagtunesa.ui.components.ArtistIcon
import io.github.linnnnnn42.tagtunesa.ui.components.scrollToTop
import io.github.linnnnnn42.tagtunesa.ui.components.steadyStatusBarsPadding
import kotlinx.coroutines.launch

/** All artists of the library. A tap on one opens a panel, see [ArtistPanelSheet]; [mixStates] is the Mix tab's filter. */
@Composable
internal fun ArtistsPage(
    viewModel: ArtistsViewModel,
    mixStates: Map<Long, TagFilterState>,
    bottomInset: Dp,
    onBack: () -> Unit,
    onViewSongs: (name: String) -> Unit,
    onAddToMix: (name: String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val ids by viewModel.storedIds.collectAsStateWithLifecycle()
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf(ArtistSheet.Panel) }
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    val likely by viewModel.likely.collectAsStateWithLifecycle()
    var likelyOpen by rememberSaveable { mutableStateOf(false) }
    // After the page's own, so that it comes first.
    BackHandler(enabled = likelyOpen) { likelyOpen = false }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val count = rows?.list?.size
            ArtistsHeader(
                title = stringResource(R.string.artists),
                subtitle = count?.let { pluralStringResource(R.plurals.artist_split_count, it, it) }.orEmpty(),
                listState = listState,
                onBack = onBack,
            ) {
                ArtistOrderButton(rows?.order, viewModel::setOrder)
            }
            ArtistList(
                // The row above them is there from the start, instead of pushing them down a moment later.
                rows = rows.takeIf { likely != null },
                onClick = {
                    focus.clearFocus()
                    openKey = it.key
                    sheet = ArtistSheet.Panel
                },
                bottomInset = bottomInset,
                listState = listState,
                unfolds = true,
                top = {
                    likely?.takeIf { !it.isEmpty }?.let {
                        LikelyArtistsRow(
                            groupCount = it.groups.size,
                            onOpen = {
                                focus.clearFocus()
                                // Not for a second tap while the page slides in.
                                if (!likelyOpen) viewModel.openLikely()
                                likelyOpen = true
                            },
                        )
                    }
                },
            )
        }
    }
    AnimatedVisibility(
        visible = likelyOpen,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut(),
    ) {
        LikelyArtistsPage(viewModel, bottomInset, onBack = { likelyOpen = false })
    }

    // Gone from the library while a sheet was open: it closes.
    val open = remember(rows, openKey) { openKey?.let { key -> rows?.list?.firstOrNull { it.hasKey(key) } } }
    // Shown by another name now: the one before may be taken out next, and be another artist.
    LaunchedEffect(open?.key) { open?.let { openKey = it.key } }
    if (open != null && sheet == ArtistSheet.Panel) {
        val state = ids[open.key]?.let(mixStates::get)
        ArtistPanelSheet(
            artist = open,
            inMix = state == TagFilterState.Include || state == TagFilterState.Require,
            onViewSongs = {
                openKey = null
                onViewSongs(open.name)
            },
            onAddToMix = {
                openKey = null
                onAddToMix(open.name)
            },
            onNames = { sheet = ArtistSheet.Names },
            onDismiss = { openKey = null },
        )
    }
    if (open != null && sheet != ArtistSheet.Panel) {
        ArtistNamesSheet(
            artist = open,
            onShowAs = viewModel::showAs,
            onTakeOut = viewModel::takeOut,
            onAdd = { sheet = ArtistSheet.Add },
            onDismiss = { openKey = null },
        )
    }
    val all = rows
    if (open != null && all != null && sheet == ArtistSheet.Add) {
        AddArtistNamesSheet(
            artist = open,
            rows = all,
            likely = viewModel::likelySame,
            onAdd = {
                viewModel.putUnder(open, it)
                sheet = ArtistSheet.Names
            },
            onDismiss = { sheet = ArtistSheet.Names },
        )
    }
}

/** What is above the artists and above those that may be the same. A double tap goes to the top of the list. */
@Composable
internal fun ArtistsHeader(
    title: String,
    subtitle: String,
    listState: LazyListState,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            // Back to the top, as on a tab's header. The buttons keep their taps to themselves.
            .pointerInput(listState) {
                detectTapGestures(onDoubleTap = { scope.launch { listState.scrollToTop() } })
            }
            .steadyStatusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
        }
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
    }
}

/** What is open of an artist: the panel, their names, or on top of those the sheet to add some. */
private enum class ArtistSheet { Panel, Names, Add }

/** What a tap on an artist opens, like the panel of a tag ([TagPanelSheet]). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArtistPanelSheet(
    artist: ArtistRow,
    /** The Mix tab's filter has the artist already, and not to leave their songs out. */
    inMix: Boolean,
    onViewSongs: () -> Unit,
    onAddToMix: () -> Unit,
    onNames: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                // Starts above what is in the containers.
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(artist.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        artistDetails(artist),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(16.dp))
                Box(
                    Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(ArtistIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            ActionList(
                listOf(
                    TagAction(Icons.Rounded.LibraryMusic, R.string.artist_view_songs, R.string.artist_view_songs_desc, onViewSongs),
                    TagAction(
                        Icons.AutoMirrored.Rounded.QueueMusic,
                        R.string.artist_add_to_mix,
                        if (inMix) R.string.artist_in_mix else R.string.artist_add_to_mix_desc,
                        onAddToMix.takeIf { !inMix },
                    ),
                    TagAction(Icons.Rounded.Badge, R.string.artist_aliases_entry, R.string.artist_aliases_entry_desc, onNames),
                ),
            )
        }
    }
}
