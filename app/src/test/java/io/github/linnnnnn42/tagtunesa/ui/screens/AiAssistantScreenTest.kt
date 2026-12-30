package io.github.linnnnnn42.tagtunesa.ui.screens

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.ai.FakeDeepSeek
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.db.TagParent
import io.github.linnnnnn42.tagtunesa.data.writeSettings
import io.github.linnnnnn42.tagtunesa.ui.AiEditState
import io.github.linnnnnn42.tagtunesa.ui.AiViewModel
import io.github.linnnnnn42.tagtunesa.ui.ArtistsViewModel
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** Choosing songs and tags on the assistant's page, in a real (Robolectric) window. Its sandbox is its own, see `ZenSetupTest`. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    // Tall enough for all cards, as a lazy list only has what is on screen.
    qualifiers = "w411dp-h2000dp-420dpi",
    instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.aiassistant"],
)
class AiAssistantScreenTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private val server = FakeDeepSeek()
    private val container = AppContainer(ApplicationProvider.getApplicationContext<Application>(), server.client)
    private val songs = (1L..5L).map { Song(id = it, uri = "content://$it", title = "Song $it", path = "/m/$it.mp3", inMusicDir = true) }
    private lateinit var viewModel: AiViewModel
    private lateinit var artists: ArtistsViewModel
    private var rock = 0L

    @Before
    fun setUp() {
        writeSettings { container.settings.setAiApiKey("test") }
        runBlocking {
            container.database.songDao().upsert(songs)
            rock = container.database.tagDao().insertTag(Tag(name = "Rock"))
            container.database.tagDao().insertTag(Tag(name = "Live"))
            container.tags.setTagOnSongs(rock, listOf(1L, 2L), attached = true)
        }
        viewModel = AiViewModel(container, flowOf(songs))
        artists = ArtistsViewModel(container, SavedStateHandle())
        waitUntil("the library") {
            viewModel.songs.value.size == 5 && viewModel.tags.value.size == 2 && rock in viewModel.graph.value &&
                viewModel.songIdsByTag.value.isNotEmpty() && viewModel.settings.value.apiKey == "test"
        }
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        artists.viewModelScope.cancel()
        writeSettings { container.settings.setAiApiKey("") }
        container.appScope.cancel()
        container.database.close()
        server.close()
    }

    private class Opened(val id: Int, val tag: Long?, val playing: Song?, val song: Song?)

    private var opened by mutableStateOf<Opened?>(null)
    private var pages = 0

    /** Opens the page anew. */
    private fun open(tag: Long? = null, playing: Song? = null, song: Song? = null) {
        opened = Opened(++pages, tag, playing, song)
        pass(5)
    }

    /** Makes the page anew from what it saved, without the song it was opened for, as `AppNavigation` does. */
    private fun restore() {
        val page = opened!!
        opened = null
        pass(5)
        opened = Opened(page.id, page.tag, page.playing, song = null)
        pass(5)
    }

    // One test for them all: Compose's dispatcher keeps to the frame clock of the first.
    @Test
    fun songsAndTagsAreChosen() {
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                val holder = rememberSaveableStateHolder()
                val page = opened ?: return@TagTunesTheme
                holder.SaveableStateProvider(page.id) {
                    AiAssistantScreen(viewModel, artists, page.song, page.tag, page.playing, onBack = {}, onOpenSettings = {})
                }
            }
        }
        theDefaultIsUntaggedSongsAndAllTags()
        fromTheTagsPageAllSongsAreChosenAndTheTagIsTicked()
        thePlayingSongIsPickedAlone()
        theSongItWasOpenedForMayBeGone()
        allSongsAreTaggedAfterTidyingUp()
        aGroupsNameChecksAllOfIt()
    }

    private fun aGroupsNameChecksAllOfIt() {
        // Language (group): Chinese, with Cantonese under it, and English.
        val language = runBlocking {
            val dao = container.database.tagDao()
            val language = dao.insertTag(Tag(name = "Language", isGroup = true))
            val chinese = dao.insertTag(Tag(name = "Chinese"))
            dao.insertTagEdge(TagParent(language, chinese))
            dao.insertTagEdge(TagParent(chinese, dao.insertTag(Tag(name = "Cantonese"))))
            dao.insertTagEdge(TagParent(language, dao.insertTag(Tag(name = "English"))))
            language
        }
        waitUntil("the group") {
            viewModel.tags.value.count { it.name in setOf("Language", "Chinese", "Cantonese", "English") } == 4 &&
                viewModel.graph.value.descendants(language).size == 3
        }
        fun checked() = listOf("Chinese", "Cantonese", "English", "Rock").filter(::isChecked)

        open(tag = language)
        waitUntil("the tags") { shows("Tap a group's name to check all of it.") && checked().size == 3 && canStart() }
        assertEquals(listOf("Chinese", "Cantonese", "English"), checked())
        assertEquals(ToggleableState.On, ticked("Language"))
        assertTrue(nodes().any { it.config.getOrNull(SemanticsProperties.ToggleableState) != null && SemanticsProperties.Heading in it.config })

        click("Chinese", ::isTagChip)
        waitUntil("one unchecked alone") { checked() == listOf("Cantonese", "English") }
        assertEquals(ToggleableState.Indeterminate, ticked("Language"))
        clickGroup("Language")
        waitUntil("the rest too") { checked().size == 3 && ticked("Language") == ToggleableState.On }
        clickGroup("Language")
        waitUntil("none") { checked().isEmpty() && ticked("Language") == ToggleableState.Off && shows("Check the tags to apply first.") }

        click("Chinese", ::isTagChip)
        waitUntil("the tag and those under it") { checked() == listOf("Chinese", "Cantonese") }
        assertEquals(ToggleableState.Indeterminate, ticked("Language"))
    }

    private fun clickGroup(name: String) = click(name) { SemanticsProperties.ToggleableState in it.config }

    /** A chip of the tags to apply, rather than one that chooses songs. */
    private fun isTagChip(node: SemanticsNode) = SemanticsProperties.Selected in node.config

    private fun isChecked(tag: String) = nodes().filter { textOf(it) == tag }
        .firstNotNullOf { node -> generateSequence(node) { it.parent }.firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.Selected) } }

    private fun theSongItWasOpenedForMayBeGone() {
        open(song = songs[2])
        waitUntil("the run") { viewModel.songRun.value.let { it.total == 1 && !it.running } }
        viewModel.clearSongs()
        waitUntil("the song") { shows("1 song chosen") }
        assertEquals(ToggleableState.On, ticked("This song: Song 3"))

        restore()
        waitUntil("the default") { shows("3 songs chosen") && canStart() }
        assertTrue(shows("Untagged, included"))
        assertFalse(shows("This song: Song 3"))
        click("Rock, not used")
        waitUntil("both") { shows("5 songs chosen") }

        // What else was chosen is kept.
        restore()
        waitUntil("both again") { shows("5 songs chosen") && shows("Rock, included") }
    }

    private fun allSongsAreTaggedAfterTidyingUp() {
        server.answer = {
            val creates = (1..5).map { JSONObject().put("op", "create").put("name", "New $it").put("group", false) }
            JSONObject().put("operations", JSONArray(creates))
        }
        open()
        viewModel.proposeEdits("Set up my tags", "English")
        waitUntil("the proposal") { (viewModel.edit.value as? AiEditState.Done)?.revising == false }
        viewModel.applyEdits()
        waitUntil("the new tags") { viewModel.tags.value.size == 7 }
        click("Tidy up tags")
        waitUntil("the offer") { shows("Tag all songs") }
        server.answer = { JSONObject() }
        click("Tag all songs")
        waitUntil("the run") { viewModel.songRun.value.let { it.total > 0 && !it.running } }
        assertEquals(5, viewModel.songRun.value.total)
        assertFalse("any tag may be suggested", viewModel.songRun.value.isTagRun)

        viewModel.clearSongs()
        waitUntil("all songs") { shows("5 songs chosen") && shows("All songs, included") && canStart() }
    }

    private fun fromTheTagsPageAllSongsAreChosenAndTheTagIsTicked() {
        open(tag = rock)
        waitUntil("the songs") { shows("5 songs chosen") && canStart() }
        assertTrue(shows("All songs, included"))
        assertTrue(shows("Untagged, not used"))
        assertTrue(isChecked("Rock"))
        assertFalse(isChecked("Live"))
        assertFalse("there is no group", shows("Tap a group's name to check all of it."))
        assertTrue(shows("Checks 3 songs that aren't under all the checked tags yet. Covers are not sent."))
        assertEquals("the user starts it", 0, viewModel.songRun.value.total)

        click("Rock", ::isTagChip)
        waitUntil("the reason") { shows("Check the tags to apply first.") }
        assertFalse(canStart())
    }

    private fun theDefaultIsUntaggedSongsAndAllTags() {
        open()
        waitUntil("the songs") { shows("3 songs chosen") && canStart() }
        assertTrue(shows("Untagged, included"))
        assertFalse("such songs are skipped anyway", nodes().any { textOf(it).orEmpty().startsWith("Hidden from Tagi") })
        assertFalse("no tags to check", nodes().any { textOf(it) == "Live" && generateSequence(it) { n -> n.parent }.any(::isTagChip) })

        // Excluded now, which alone chooses nothing.
        click("Untagged, included")
        waitUntil("the reason") { shows("Choose songs first: include or require a tag or an artist.") }
        assertFalse(canStart())
        click("Rock, not used")
        waitUntil("the songs of the tag") { shows("2 songs chosen") && canStart() }
    }

    private fun thePlayingSongIsPickedAlone() {
        open(playing = songs[0])
        waitUntil("the songs") { shows("3 songs chosen") }
        click("Now playing: Song 1")
        waitUntil("one song") { shows("1 song chosen") && shows("Untagged, not used") }
        assertEquals(ToggleableState.On, ticked("Now playing: Song 1"))

        click("Rock, not used")
        waitUntil("the songs of the tag") { shows("2 songs chosen") }
        assertEquals(ToggleableState.Off, ticked("Now playing: Song 1"))
    }

    private fun canStart() = node("Suggest").let { SemanticsActions.OnClick in it.config && SemanticsProperties.Disabled !in it.config }

    private fun ticked(text: String) = nodes().filter { textOf(it) == text }
        .firstNotNullOf { node -> generateSequence(node) { it.parent }.firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.ToggleableState) } }

    /** Taps what has this [text], or the part of it that is as [wanted]. */
    private fun click(text: String, wanted: (SemanticsNode) -> Boolean = { true }) {
        nodes().filter { textOf(it) == text }
            .firstNotNullOf { node -> generateSequence(node) { it.parent }.firstOrNull { SemanticsActions.OnClick in it.config }?.takeIf(wanted) }
            .config[SemanticsActions.OnClick].action!!()
    }

    /** What can be tapped and has this [text]. */
    private fun node(text: String): SemanticsNode =
        generateSequence(nodes().first { textOf(it) == text }) { it.parent }.first { SemanticsActions.OnClick in it.config }

    private fun pass(frames: Int) = repeat(frames) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        composeRoot()?.measureAndLayoutForTest()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Still waiting: $what; there is ${nodes().mapNotNull(::textOf)}" }
            pass(1)
            Thread.sleep(1)
        }
    }

    private fun composeRoot(): ViewRootForTest? {
        fun find(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(activity.findViewById(android.R.id.content))
    }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return composeRoot()?.let { all(it.semanticsOwner.unmergedRootSemanticsNode) }.orEmpty()
    }

    private fun textOf(node: SemanticsNode): String? = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
        ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    private fun shows(text: String) = nodes().any { textOf(it) == text }
}
