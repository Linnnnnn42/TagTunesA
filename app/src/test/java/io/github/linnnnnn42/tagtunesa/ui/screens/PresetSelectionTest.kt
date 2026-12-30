package io.github.linnnnnn42.tagtunesa.ui.screens

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.TagTunesApp
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.ui.ArtistsViewModel
import io.github.linnnnnn42.tagtunesa.ui.PresetCard
import io.github.linnnnnn42.tagtunesa.ui.components.SongSelectionTools
import io.github.linnnnnn42.tagtunesa.ui.rememberStatesWhileOpen
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** Songs picked on a preset's page. Its sandbox is its own, see `ZenSetupTest`. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-420dpi", instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.presetselection"])
class PresetSelectionTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private val songs = (1L..6L).map { Song(id = it, uri = "content://$it", path = "/Music/$it.mp3", title = "Song $it.") }
    private var tabShows by mutableStateOf(true)
    private var openId by mutableStateOf<Long?>(1L)
    private var shown by mutableStateOf(songs)
    private var backs = 0

    private fun pass(ms: Long) = repeat((ms / 16).toInt().coerceAtLeast(1)) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        composeRoot().measureAndLayoutForTest()
    }

    private fun composeRoot(): ViewRootForTest {
        fun find(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))!!
    }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return all(composeRoot().semanticsOwner.unmergedRootSemanticsNode)
    }

    private fun has(text: String) = nodes().any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true ||
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(text) == true
    }

    /** Taps or long-presses what has [text] or stands around it. */
    private fun press(text: String, long: Boolean = false) {
        val action = if (long) SemanticsActions.OnLongClick else SemanticsActions.OnClick
        val at = nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true ||
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(text) == true
        }
        generateSequence(at) { it.parent }.first { it.config.getOrNull(action) != null }.config[action].action!!()
        pass(100)
    }

    // One test for them all: Compose's dispatcher keeps to the frame clock of the first.
    @Test
    fun songsArePickedOnAPresetsPage() {
        val artists = ArtistsViewModel(ApplicationProvider.getApplicationContext<TagTunesApp>().container, SavedStateHandle())
        val tools = SongSelectionTools(MutableStateFlow(songs), onDelete = {}, isDeleteBusy = MutableStateFlow(false), tagsSheet = { _, _, _ -> })
        val actions = PresetDetailActions(
            onBack = { backs++ }, onPlay = { _, _ -> }, onPlayAll = {}, onEditTags = {}, onCycle = {}, onLongPress = {},
            onMoveArtist = { _, _ -> }, onClearRule = {}, onPinned = {}, onRename = { _, _ -> }, onDelete = {},
        )
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                val states = rememberStatesWhileOpen(openId)
                val id = openId
                if (tabShows && id != null) {
                    states.SaveableStateProvider(id) {
                        PresetDetailScreen(
                            preset = PresetCard(id, "Preset $id", "P", emptyMap(), emptyList(), shown, null, false),
                            tags = emptyList(),
                            artists = emptyList(),
                            artistsViewModel = artists,
                            currentSongId = null,
                            isPlaying = false,
                            bottomInset = 0.dp,
                            editRule = false,
                            selectionTools = tools,
                            actions = actions,
                        )
                    }
                }
            }
        }
        pass(300)
        assertTrue(has("6 songs"))

        press("Song 2.", long = true)
        press("Song 3.")
        assertTrue(has("2 selected"))
        assertFalse("its own buttons make way", has("6 songs"))

        // Another rule takes song 2 out of the list, not out of what is picked.
        shown = songs.drop(2)
        pass(300)
        assertFalse(has("Song 2."))
        assertTrue(has("2 selected"))
        press("Select all")
        assertTrue(has("5 selected"))

        // A look at another tab
        tabShows = false
        pass(100)
        tabShows = true
        pass(300)
        assertTrue(has("5 selected"))

        // Either way back leaves the selection first.
        activity.onBackPressedDispatcher.onBackPressed()
        pass(100)
        assertTrue(has("4 songs"))
        assertEquals(0, backs)
        press("Song 3.", long = true)
        press("Back")
        assertTrue(has("4 songs"))
        assertEquals(0, backs)
        press("Back")
        assertEquals(1, backs)

        // Another preset has none, nor has this one when it is opened again.
        press("Song 3.", long = true)
        openId = 2
        pass(300)
        assertTrue(has("4 songs"))
        openId = 1
        pass(300)
        assertTrue(has("4 songs"))
        press("Song 3.", long = true)
        openId = null
        pass(100)
        openId = 1
        pass(300)
        assertTrue(has("4 songs"))
    }
}
