package io.github.linnnnnn42.tagtunesa.ui.screens

import android.app.Application
import android.app.Dialog
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.match.MatchScope
import io.github.linnnnnn42.tagtunesa.data.match.SongSearch
import io.github.linnnnnn42.tagtunesa.domain.Likeness
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PluginEngine
import io.github.linnnnnn42.tagtunesa.plugins.PluginLibrary
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginScript
import io.github.linnnnnn42.tagtunesa.ui.MatchViewModel
import io.github.linnnnnn42.tagtunesa.ui.SongMatchViewModel
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.time.Duration

/** The page for matching many songs, its dialogs, and putting plugins in order, in a real (Robolectric) window. */
@RunWith(AndroidJUnit4::class)
// Text is as wide as on a phone, not a pixel for each character.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A sandbox of its own, as ZenSetupTest has.
@Config(
    application = Application::class,
    qualifiers = "w411dp-h1800dp-420dpi",
    instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.matchpage"],
)
class MatchPageTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val container = AppContainer(app)
    private val activity by lazy { Robolectric.buildActivity(ComponentActivity::class.java).setup().get() }
    private var isOnPlugins by mutableStateOf(false)
    private var fontScale by mutableFloatStateOf(1f)
    private lateinit var match: MatchViewModel
    private lateinit var songMatch: SongMatchViewModel

    private val engine = object : PluginEngine {
        override suspend fun load(script: PluginScript) = """{"platform":"${script.source}","version":"1","methods":["search"]}"""
        override suspend fun call(script: PluginScript, method: PluginMethod, arguments: String, timeoutMs: Long) = "null"
        override fun unload(id: String) = Unit
        override fun close() = Unit
    }

    @After
    fun tearDown() {
        container.appScope.cancel()
        container.database.close()
    }

    private val longText = "A very long name that goes on ".repeat(8).trim()

    private fun item(id: String, title: String, artist: String = "by", album: String = "", seconds: Int? = 200): PlatformSong {
        val raw = JSONObject().put("id", id).put("title", title).put("artist", artist).put("album", album).put("alias", "Alias $id")
        return PlatformSong(id, title, artist, album, seconds?.let { it * 1000L }, null, "Alias $id", raw.putOpt("duration", seconds).toString())
    }

    private fun fill() = runBlocking {
        val library = PluginLibrary(File(app.filesDir, "plugins"))
        for (name in listOf("P", "Q", "R")) {
            val info = MusicPlugin.load(engine, PluginScript("x", name)).info
            library.put(name) { InstalledPlugin("id$name", info, hash = "1") }
        }
        container.database.songDao().upsert(
            (1L..5L).map {
                Song(id = it, uri = "content://$it", title = "Song $it", artist = "by", durationMs = 200_000, path = "/m/$it.mp3", inMusicDir = true,
                    album = "Album".takeIf { _ -> it == 2L })
            },
        )
        val matches = container.matches
        for ((id, likeness) in listOf(1L to Likeness.Certain, 2L to Likeness.Possible, 3L to Likeness.Other)) {
            val found = if (id != 2L) {
                listOf(item("p$id", "Found $id"))
            } else {
                listOf(item("p2", "Found 2", longText, "Its album", seconds = 205), item("long", longText, seconds = 202), item("none", "Endless", seconds = null))
            }
            assertTrue(matches.propose(matches.sought(id)!!, "P", "Song $id by", found.map { it to likeness }))
        }
        container.database.backupDao().insertMatches(listOf(SongMatch(4, "Gone", "4", "x", "", "", null, 1, "{}")))
    }

    private fun show() {
        match = MatchViewModel(container)
        // The plugins' process can't be started here.
        val search = { SongSearch({ container.plugins.current() }) { id -> MusicPlugin.load(engine, PluginScript(id, id.removePrefix("id"))) } }
        songMatch = SongMatchViewModel(container.matches, { container.plugins.state }, container.library.renumbered, search)
        val list = LazyListState()
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                if (isOnPlugins) {
                    PluginsPage(container.plugins, true, {}, list, {}, {}, {})
                } else {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                        MatchPage(match, songMatch::openProposal, {})
                    }
                    val open by songMatch.song.collectAsStateWithLifecycle()
                    open?.let { MatchSheet(it, songMatch) {} }
                }
            }
        }
    }

    // --- Tools

    private fun frame() {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        roots().forEach { it.measureAndLayoutForTest() }
        Thread.sleep(1)
    }

    private fun pass(frames: Int) = repeat(frames) { frame() }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Still waiting: $what; there is ${nodes().mapNotNull(::textOf)}" }
            frame()
        }
    }

    private fun content(): View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
    private fun dialog(): Dialog? = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }

    /** Of the page, and the dialog over it. */
    private fun roots(): List<ViewRootForTest> {
        fun find(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return listOfNotNull(find(content()), dialog()?.window?.decorView?.let(::find))
    }

    private fun nodesIn(root: ViewRootForTest): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return all(root.semanticsOwner.unmergedRootSemanticsNode)
    }

    private fun nodes(): List<SemanticsNode> = roots().flatMap(::nodesIn)

    private fun textOf(node: SemanticsNode): String? = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
        ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    private fun shows(text: String) = nodes().any { textOf(it) == text }
    private fun waitFor(text: String) = waitUntil("\"$text\"") { shows(text) }
    private fun find(text: String) = nodes().last { textOf(it) == text }

    private fun row(text: String) = generateSequence(find(text)) { it.parent }.first { SemanticsActions.OnClick in it.config }

    private fun press(text: String) {
        waitFor(text)
        row(text).config[SemanticsActions.OnClick].action!!()
        pass(5)
    }

    private fun touch(action: Int, x: Float, y: Float, down: Long) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        content().dispatchTouchEvent(event)
        event.recycle()
    }

    // One test for both, for the reason ZenSetupTest has.
    @Test
    fun songsAreConfirmedAndPluginsPutInOrder() {
        fill()
        show()
        whatWasFoundIsConfirmed()
        aPlatformWithoutAPluginIsAskedAbout()
        aTagThatIsDeletedIsNoLongerChosen()
        isOnPlugins = true
        pluginsAreDraggedIntoOrder()
    }

    private fun whatWasFoundIsConfirmed() {
        waitFor("Certain · 1")
        listOf("Found 1", "Alias p1", "Not sure · 1", "Found 2", "Not found · 1", "Song 3", "1 song to match, 1 matched", "1 song ticked").forEach(::waitFor)
        assertFalse("it was matched before", shows("Song 4"))

        lengthsCanBeCompared(find("3:25"), "3:25, not the same length", row("Found 2"))
        val (artist, album) = listOf(longText, "Its album").map(::find)
        assertTrue("on lines of their own", album.boundsInRoot.top >= artist.boundsInRoot.bottom)
        assertEquals("one line, however long", album.boundsInRoot.height, artist.boundsInRoot.height)
        assertTrue("the library's song has its album too", shows("Album"))
        assertFalse("and no line without one", nodes().any { textOf(it)?.isBlank() == true })
        fontScale = 2f
        pass(5)
        lengthsCanBeCompared(find("3:25"), "3:25, not the same length", row("Found 2"))
        fontScale = 1f
        pass(5)

        // The one that isn't sure: chosen in its sheet.
        press("Song 2")
        waitFor("Results from P")
        waitFor("None of them")
        assertEquals("in the page and in the sheet", 2, nodes().count { textOf(it) == "Alias p2" })
        pass(20)
        fun inSheet(text: String) = nodesIn(roots().last()).filter { textOf(it) == text }
        val lengths = listOf("3:20", "3:25", "3:22", "--:--").map { inSheet(it).single() }
        lengths.forEach(::assertWhole)
        val end = lengths.map { it.boundsInRoot.right }.distinct().single()
        assertEquals(
            listOf("3:20", "3:25, not the same length", "3:22", "length unknown"),
            lengths.map { it.config[SemanticsProperties.ContentDescription].single() },
        )
        anotherPlatformCanBeSearched()
        press("Found 2")
        waitFor("2 songs ticked")

        // With one that is chosen, and so has a mark.
        press("Song 2")
        waitFor("Chosen")
        pass(20)
        val again = listOf("3:20", "3:25", "3:22", "--:--").map { inSheet(it).single() }
        assertEquals("under each other, and where they were", listOf(end), again.map { it.boundsInRoot.right }.distinct())
        press("Found 2")
        waitUntil("the sheet is closed") { songMatch.song.value == null }
        press("Confirm")
        waitUntil("they are stored") { runBlocking { container.matches.matchedIds() } == setOf(1L, 2L, 4L) }
        waitUntil("they are gone") { !shows("Found 1") && !shows("Found 2") }
        waitFor("1 song to match, 3 matched")
    }

    /** The platforms are there whether or not there are results. */
    private fun anotherPlatformCanBeSearched() {
        fun selected() = listOf("P", "Q", "R").filter { row(it).config[SemanticsProperties.Selected] }
        assertEquals(listOf("P"), selected())
        press("Q")
        waitFor("Nothing found on Q. Try another platform or other words.")
        assertEquals(listOf("Q"), selected())
        assertEquals(Role.RadioButton, row("Q").config[SemanticsProperties.Role])
        songMatch.openProposal(2)
        waitFor("Results from P")
        assertEquals(listOf("P"), selected())
        pass(20)
    }

    /** Of a [row] of the page: the [found] song's is all there, and right under that of the library's song. */
    private fun lengthsCanBeCompared(found: SemanticsNode, spoken: String, row: SemanticsNode) {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        val own = all(row).single { textOf(it) == "3:20" }
        listOf(own, found).forEach(::assertWhole)
        assertEquals(own.boundsInRoot.right, found.boundsInRoot.right)
        assertTrue(found.boundsInRoot.top > own.boundsInRoot.bottom)
        assertEquals(spoken, found.config[SemanticsProperties.ContentDescription].single())
    }

    private fun assertWhole(text: SemanticsNode) {
        val results = ArrayList<TextLayoutResult>()
        text.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val line = results.single()
        val name = "${textOf(text)}: ${line.getLineRight(0)} in ${text.boundsInRoot}"
        assertEquals(name, 1, line.lineCount)
        assertTrue(name, line.getLineRight(0) > 20 && line.getLineRight(0) <= text.boundsInRoot.width + 1)
    }

    private fun aPlatformWithoutAPluginIsAskedAbout() {
        press("1 song is from \"Gone\", which has no plugin")
        waitFor("Which plugin for the songs of \"Gone\"?")
        assertTrue(listOf("P", "Q", "R").all(::shows))
        press("Cancel")
        waitUntil("it is closed") { match.question.value == null }

        press("Try all again")
        waitFor("Try again on which platform?")
        waitFor("1 song that wasn't found is searched for there. You confirm the result as usual.")
        fun chosen() = listOf("P", "Q", "R").filter { row(it).config[SemanticsProperties.Selected] }
        assertEquals("the first", listOf("P"), chosen())
        press("Q")
        assertEquals(listOf("Q"), chosen())
        press("Cancel")
        pass(20)

        press("All songs not matched yet")
        waitFor("Which songs?")
        press("Cancel")
        pass(20)
    }

    private fun aTagThatIsDeletedIsNoLongerChosen() {
        val id = runBlocking { container.database.tagDao().insertTag(Tag(name = "Calm")) }
        match.setScope(MatchScope.Tagged(id))
        waitFor("Songs tagged \"Calm\" not matched yet")
        waitFor("0 songs to match, 3 matched")
        runBlocking { container.tags.deleteTags(listOf(id)) }
        waitFor("All songs not matched yet")
        waitFor("1 song to match, 3 matched")
        assertEquals(MatchScope.All, match.scope.value)
    }

    private fun order() = container.plugins.state.value!!.plugins.map { it.platform }

    private fun pluginsAreDraggedIntoOrder() {
        listOf("P", "Q", "R").forEach(::waitFor)
        pass(40)
        val density = activity.resources.displayMetrics.density
        val x = (16 + 4 + 24) * density
        val from = find("P").boundsInRoot.center.y
        val to = find("R").boundsInRoot.center.y
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, x, from, down)
        for (i in 1..20) {
            frame()
            touch(MotionEvent.ACTION_MOVE, x, from + (to - from) * i / 20, down)
        }
        pass(40)
        assertEquals("nothing is stored before it is let go", listOf("P", "Q", "R"), order())
        val tops = listOf("Q", "R", "P").map { find(it).boundsInRoot.top }
        assertEquals("the others have made room", tops.sorted(), tops)
        // Less the way a finger has to go before it counts as dragging.
        assertEquals("it is under the finger", to, find("P").boundsInRoot.center.y, 18 * density)
        touch(MotionEvent.ACTION_UP, x, to, down)
        waitUntil("it is stored") { order() == listOf("Q", "R", "P") }
        pass(60)
        val rows = listOf("Q", "R", "P").map { find(it).boundsInRoot.top }
        assertEquals("evenly", rows[1] - rows[0], rows[2] - rows[1], density)

        row("P").config[SemanticsActions.CustomActions].single { it.label == "Move up" }.action()
        waitUntil("it is stored") { order() == listOf("Q", "P", "R") }
    }
}
