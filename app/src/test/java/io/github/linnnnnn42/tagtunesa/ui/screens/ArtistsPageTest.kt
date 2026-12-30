package io.github.linnnnnn42.tagtunesa.ui.screens

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.writeSettings
import io.github.linnnnnn42.tagtunesa.domain.ArtistIds
import io.github.linnnnnn42.tagtunesa.domain.TagFilterState
import io.github.linnnnnn42.tagtunesa.ui.ArtistsViewModel
import io.github.linnnnnn42.tagtunesa.ui.FilterTag
import io.github.linnnnnn42.tagtunesa.ui.appFilterTags
import io.github.linnnnnn42.tagtunesa.ui.components.TagFilterChips
import io.github.linnnnnn42.tagtunesa.ui.components.rememberFilterArtists
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** The artists' page and their button among the tags of a filter, in a real (Robolectric) window. Its sandbox is its own, see `ZenSetupTest`. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    qualifiers = "w411dp-h891dp-420dpi",
    instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.artistspage"],
)
class ArtistsPageTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    @Test
    fun theArtistsButtonIsInLineWithTheChips() {
        var fontScale by mutableFloatStateOf(1f)
        val artists = (0L..5L).map { FilterTag(ArtistIds.FIRST - it, "Artist $it", TagFilterState.Include) }
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    TagFilterChips(appFilterTags { null }, artists, rememberFilterArtists(), emptyList(), {}, {}, {})
                }
            }
        }
        for (scale in listOf(1f, 1.3f, 2f)) {
            fontScale = scale
            pass(5)
            val chips = nodes().filter { SemanticsActions.OnClick in it.config }.map { it.boundsInRoot }
            assertEquals(3 + 1 + artists.size, chips.size)
            assertEquals("one height at $scale", 1, chips.map { it.height }.toSet().size)
            // Rows as far apart as the chips are from each other: none takes up more than it shows.
            val tops = chips.map { it.top }.toSet().sorted()
            assertTrue("the artists take more lines", tops.size > 1)
            val gap = 8 * activity.resources.displayMetrics.density
            tops.zipWithNext { a, b -> assertEquals("rows at $scale", chips[0].height + gap, b - a, 1.5f) }
            val button = button("Artists")
            assertTrue("with a chip beside it at $scale", chips.any { it != button && it.top == button.top })
        }
    }

    @Test
    fun aDoubleTapOnTheHeaderGoesToTheTopAndKeepsTheSearch() {
        val container = AppContainer(ApplicationProvider.getApplicationContext<Application>())
        runBlocking {
            container.database.songDao().upsert(
                (1..90L).map { Song(id = it, uri = "content://$it", title = "Song", artist = "Artist ${100 + it}", path = "/m/$it.mp3", inMusicDir = true) },
            )
        }
        val viewModel = ArtistsViewModel(container, SavedStateHandle())
        var backs = 0
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                ArtistsPage(viewModel, emptyMap(), 0.dp, onBack = { backs++ }, onViewSongs = {}, onAddToMix = {})
            }
        }
        try {
            pass(1)
            waitUntil("the artists") { shows("Artist 101") }
            nodes().first { SemanticsActions.SetText in it.config }.config[SemanticsActions.SetText].action!!(AnnotatedString("artist 1"))
            pass(10)
            nodes().first { SemanticsActions.ScrollToIndex in it.config }.config[SemanticsActions.ScrollToIndex].action!!(70)
            waitUntil("further down") { !shows("Artist 101") }

            val title = nodes().first { textOf(it) == "Artists" }.boundsInRoot
            tap(title.center)
            pass(40)
            assertTrue("one tap does nothing", !shows("Artist 101"))
            // Beside the title, and at the very top of the strip.
            tap(Offset(title.right + title.width, 2f))
            pass(3)
            tap(Offset(title.right + title.width, 2f))
            waitUntil("the top") { shows("Artist 101") }
            assertTrue("the search stays", nodes().any { it.config.getOrNull(SemanticsProperties.EditableText)?.text == "artist 1" })

            tap(button("Back").center)
            assertEquals("a button answers at once", 1, backs)
        } finally {
            viewModel.viewModelScope.cancel()
            container.appScope.cancel()
            container.database.close()
        }
    }

    @Test
    fun anArtistUnfoldsToShowTheNamesUnderIt() {
        val container = AppContainer(ApplicationProvider.getApplicationContext<Application>())
        runBlocking {
            container.database.songDao().upsert(
                listOf("Parent", "Alias", "Other").mapIndexed { i, artist ->
                    Song(id = i + 1L, uri = "content://$i", title = "Song", artist = artist, path = "/m/$i.mp3", inMusicDir = true)
                },
            )
            container.artists.putUnder("Parent", listOf("Alias"))
        }
        val viewModel = ArtistsViewModel(container, SavedStateHandle())
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                ArtistsPage(viewModel, emptyMap(), 0.dp, onBack = {}, onViewSongs = {}, onAddToMix = {})
            }
        }
        try {
            pass(1)
            waitUntil("the artists") { shows("Parent") && shows("Other") }
            assertTrue("counted once", shows("2 artists"))
            assertTrue(!shows("Alias"))
            assertTrue("nothing to unfold", !shows("Expand Other"))
            tap(button("Expand Parent").center)
            waitUntil("its other name") { shows("Alias") && shows("Collapse Parent") }
            pass(40)
            tap(button("Collapse Parent").center)
            waitUntil("folded again") { !shows("Alias") }

            // A search tells by which name it found the artist.
            nodes().first { SemanticsActions.SetText in it.config }.config[SemanticsActions.SetText].action!!(AnnotatedString("alias"))
            waitUntil("found") { shows("Parent") && shows("Alias") && !shows("Other") }
        } finally {
            // Compose's dispatcher is that of the next test too, and mustn't be left waiting for a frame.
            pass(40)
            viewModel.viewModelScope.cancel()
            container.appScope.cancel()
            container.database.close()
        }
    }

    @Test
    fun theGroupsThatMayBeOneArtistAreBehindARowOnTop() {
        val container = AppContainer(ApplicationProvider.getApplicationContext<Application>())
        runBlocking {
            // More than fit on the screen: the row is at the very top, and the list stays where it is.
            val names = listOf("Ann", "Ann", "Ann (Zoe)", "Zoe") + (1..60).map { "Artist ${100 + it}" }
            container.database.songDao().upsert(
                names.mapIndexed { i, artist ->
                    Song(id = i + 1L, uri = "content://$i", title = "Song", artist = artist, path = "/m/$i.mp3", inMusicDir = true)
                },
            )
        }
        val viewModel = ArtistsViewModel(container, SavedStateHandle())
        var backs = 0
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                ArtistsPage(viewModel, emptyMap(), 0.dp, onBack = { backs++ }, onViewSongs = {}, onAddToMix = {})
            }
        }
        try {
            pass(1)
            val row = "May be the same artist · 1 group"
            waitUntil("the artists") { shows("Ann") }
            assertTrue("with them from the start", shows(row))
            val search = nodes().first { SemanticsActions.SetText in it.config }.config[SemanticsActions.SetText].action!!
            search(AnnotatedString("ann"))
            waitUntil("no row in a search") { !shows(row) && shows("Ann") }
            search(AnnotatedString(""))
            waitUntil("the row again") { shows(row) }

            tap(button(row).center)
            waitUntil("the group") { shows("Merge") && shows("Merge Zoe") }
            pass(40)
            fun isShown(name: String) = generateSequence(nodes().last { textOf(it) == name }) { it.parent }
                .first { SemanticsProperties.Selected in it.config }.config[SemanticsProperties.Selected]
            assertTrue(isShown("Ann") && !isShown("Zoe"))
            tap(nodes().last { textOf(it) == "Zoe" }.boundsInRoot.center)
            waitUntil("the other name") { isShown("Zoe") && !isShown("Ann") }
            tap(button("Merge Ann (Zoe)").center)
            tap(button("Merge Ann").center)
            waitUntil("one is left") { SemanticsProperties.Disabled in nodeOf("Merge").config }
            tap(button("Merge Ann").center)
            waitUntil("two") { SemanticsProperties.Disabled !in nodeOf("Merge").config }

            tap(button("Ignore").center)
            waitUntil("ignored") { shows("1 group ignored") && shows("No artists here that may be the same") }
            activity.onBackPressedDispatcher.onBackPressed()
            waitUntil("back at the artists") { !shows("1 group ignored") }
            assertEquals("only this page is closed", 0, backs)
            assertTrue("no number, but still a way there", shows("May be the same artist") && !shows(row))
        } finally {
            writeSettings { container.settings.updateNotSameArtists { emptySet() } }
            // As above, and the page shows the group again.
            pass(40)
            viewModel.viewModelScope.cancel()
            container.appScope.cancel()
            container.database.close()
        }
    }

    /** What a tap on [text] does something with. */
    private fun nodeOf(text: String): SemanticsNode =
        generateSequence(nodes().first { textOf(it) == text }) { it.parent }.first { SemanticsActions.OnClick in it.config }

    private fun tap(at: Offset) {
        val down = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.x, at.y, 0)
            root().dispatchTouchEvent(event)
            event.recycle()
            pass(1)
        }
    }

    private fun pass(frames: Int) = repeat(frames) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        composeRoot().measureAndLayoutForTest()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Still waiting: $what; there is ${nodes().mapNotNull(::textOf)}" }
            pass(1)
            Thread.sleep(1)
        }
    }

    private fun root(): View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

    private fun composeRoot(): ViewRootForTest {
        fun find(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(root())!!
    }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return all(composeRoot().semanticsOwner.unmergedRootSemanticsNode)
    }

    private fun textOf(node: SemanticsNode): String? = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
        ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    private fun shows(text: String) = nodes().any { textOf(it) == text }

    private fun button(text: String): Rect = nodeOf(text).boundsInRoot
}
