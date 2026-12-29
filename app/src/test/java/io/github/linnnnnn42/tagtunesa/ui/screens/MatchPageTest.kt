package io.github.linnnnnn42.tagtunesa.ui.screens

import android.app.Application
import android.app.Dialog
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongMatch
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.match.MatchScope
import io.github.linnnnnn42.tagtunesa.data.match.SongSearch
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.Likeness
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.plugins.PluginEngine
import io.github.linnnnnn42.tagtunesa.plugins.PluginLibrary
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginScript
import io.github.linnnnnn42.tagtunesa.plugins.SongOnPlatform
import io.github.linnnnnn42.tagtunesa.ui.MatchViewModel
import io.github.linnnnnn42.tagtunesa.ui.SongMatchViewModel
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    private var playing by mutableStateOf<Pair<Long, Boolean>?>(null)

    /** What was asked of the player: the queue and the song in it that plays first. */
    private val queues = ArrayList<Pair<List<Long>, Long>>()
    private var toggles = 0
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
        // The app puts what an earlier version found in order when it starts; what is made up here isn't in order.
        withTimeout(15_000) { while (container.settings.matchOrderVersion() < SongCandidates.ORDER_VERSION) delay(5) }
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
        val search = { SongSearch({ container.plugins.current() }, { ArtistNames.Automatic }) { id -> MusicPlugin.load(engine, PluginScript(id, id.removePrefix("id"))) } }
        songMatch = SongMatchViewModel(container.matches, { container.plugins.state }, container.library.renumbered, search, container.plugins::setPage)
        val list = LazyListState()
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                val listening = MatchListening(
                    match, playing?.first, playing?.second == true,
                    onPlay = { songs, index -> queues += songs.map { it.id } to songs[index].id },
                    onPlayPause = { toggles++ },
                )
                if (isOnPlugins) {
                    PluginsPage(container.plugins, true, {}, list, {}, {}, {}, {})
                } else {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                        MatchPage(match, listening, songMatch::openProposal, {})
                    }
                    val open by songMatch.song.collectAsStateWithLifecycle()
                    open?.let { MatchSheet(it, coverPath = null, songMatch, listening.takeIf { _ -> !it.isDirect }) {} }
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
    private fun dialog(): Dialog? = ShadowDialog.getShownDialogs().lastOrNull { it.isShowing }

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
        songsArePlayed()
        aPageIsAskedForOnce()
        whatWasFoundIsConfirmed()
        aPlatformWithoutAPluginIsAskedAbout()
        aTagThatIsDeletedIsNoLongerChosen()
        isOnPlugins = true
        pluginsAreDraggedIntoOrder()
        theButtonsOfAMatchFitWithALargeFont()
    }

    private fun songsArePlayed() {
        waitFor("Certain · 1")
        // Two more in a group of three, by title: 2, 6, 7.
        runBlocking {
            container.database.songDao().upsert(
                listOf(7L, 6L).map {
                    Song(id = it, uri = "content://$it", title = "Song $it", artist = "by", durationMs = 200_000, path = "/m/$it.mp3", inMusicDir = true)
                },
            )
            for (id in listOf(7L, 6L)) {
                val sought = container.matches.sought(id)!!
                assertTrue(container.matches.propose(sought, "P", "w", listOf(item("m$id", "More $id") to Likeness.Possible)))
            }
        }
        waitFor("Not sure · 3")
        waitUntil("the library has them") { match.state.value!!.unsure.map { it.line.songId } == listOf(2L, 6L, 7L) }
        val density = activity.resources.displayMetrics.density
        press("Play Song 6")
        waitUntil("it plays") { queues.isNotEmpty() }
        assertEquals(listOf(listOf(2L, 6L, 7L) to 6L), queues)
        assertNull("the sheet stays closed", songMatch.song.value)
        find("Play Song 6").size.let { assertTrue("$it", it.width >= 48 * density && it.height >= 48 * density) }

        playing = 6L to true
        press("Pause Song 6")
        playing = 6L to false
        press("Play Song 6")
        assertEquals("only paused and gone on with", 1 to 2, queues.size to toggles)

        // The same in the sheet of another song; the row opens it as before.
        press("Song 7")
        waitFor("Results from P")
        pass(20)
        assertEquals("on the page and in the sheet", 2, nodes().count { textOf(it) == "Play Song 7" })
        assertCanBeTouched("Play Song 7")
        press("Play Song 7")
        waitUntil("it plays") { queues.size == 2 }
        assertEquals(listOf(2L, 6L, 7L) to 7L, queues.last())
        assertEquals(7L, songMatch.song.value?.sought?.id)
        playing = 7L to true
        press("Pause Song 7")
        assertEquals(2 to 3, queues.size to toggles)
        songMatch.close()
        waitUntil("the sheet is closed") { dialog() == null }

        songMatch.openDirect(7)
        waitFor("Search words")
        pass(20)
        assertEquals("only on the page", 1, nodes().count { textOf(it) == "Pause Song 7" })
        songMatch.close()
        waitUntil("the sheet is closed") { dialog() == null }
        // Without a group any more it is played alone.
        runBlocking { container.database.songDao().deleteByIds(listOf(6L)) }
        playing = null
        waitFor("Not sure · 2")
        runBlocking { container.database.matchDao().deleteProposal(7) }
        waitFor("Not sure · 1")
        match.playFrom(7) { songs, index -> queues += songs.map { it.id } to songs[index].id }
        waitUntil("it plays") { queues.size == 3 }
        assertEquals(listOf(7L) to 7L, queues.last())
        runBlocking { container.database.songDao().deleteByIds(listOf(7L)) }
        waitFor("1 song to match, 1 matched")
    }

    private fun aPageIsAskedForOnce() {
        runBlocking {
            container.matches.set(4, SongOnPlatform("P", item("p-1234", "On P")))
            container.matches.remove(4, "Gone")
            container.matches.set(5, SongOnPlatform("P", item("p-5678", "Also on P")))
        }
        songMatch.openDirect(4)
        waitFor("Share link")
        pass(20)
        listOf("Open web page", "Share link", "Remove", "Change").forEach(::assertCanBeTouched)
        val lengths = nodesIn(roots().last()).filter { textOf(it) == "3:20" }.onEach(::assertWhole)
        assertEquals("the song's and that of its match", 2, lengths.size)
        assertEquals("under each other", 1, lengths.map { it.boundsInRoot.right }.distinct().size)
        val tops = listOf("Song 4", "Matched", "P", "On P", "Alias p-1234", "Remove").map { find(it).boundsInRoot.top }
        assertEquals("in this order", tops.sorted(), tops)
        press("Share link")
        waitFor("Paste a link to this song")
        // As when the app was ended while the link was copied: what is remembered is about this song only.
        songMatch.openDirect(5)
        waitFor("Also on P")
        pass(20)
        assertFalse(shows("Paste a link to this song"))
        songMatch.openDirect(4)
        waitFor("Paste a link to this song")
        fun paste(text: String) {
            nodes().last { SemanticsActions.SetText in it.config }.config[SemanticsActions.SetText].action!!(AnnotatedString(text))
            pass(5)
            press("Share")
        }
        paste("https://a.example/s/xY")
        waitFor("This song isn't in it. Open a short link in the browser first and copy the full address.")
        assertNull(shadowOf(activity).nextStartedActivity)
        paste("On P https://a.example/song/p-1234?me=1")
        waitUntil("the dialog is closed") { !shows("Paste a link to this song") }
        val shared = shadowOf(activity).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("On P - by\nhttps://a.example/song/p-1234", shared.getStringExtra(Intent.EXTRA_TEXT))

        waitUntil("it is known") { container.plugins.state.value!!.pageOf("P") != null }
        waitUntil("the sheet knows it") { songMatch.current.value!!.matches.single().page != null }
        press("Open web page")
        val opened = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW to "https://a.example/song/p-1234", opened.action to opened.dataString)
        songMatch.close()
        waitUntil("the sheet is closed") { dialog() == null }
        // As it was.
        runBlocking {
            for (id in listOf(4L, 5L)) container.matches.remove(id, "P")
            container.database.backupDao().insertMatches(listOf(SongMatch(4, "Gone", "4", "x", "", "", null, 1, "{}")))
        }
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

    private fun assertCanBeTouched(text: String) {
        val size = row(text).touchBoundsInRoot.size / activity.resources.displayMetrics.density
        assertTrue("$text: $size", size.width >= 47.9f && size.height >= 47.9f)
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

    private fun theButtonsOfAMatchFitWithALargeFont() {
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    MatchButtons(onPage = {}, onRemove = {}, onChange = {}, modifier = Modifier.width(296.dp))
                }
            }
        }
        waitFor("Change")
        fun icon() = find("Share link").boundsInRoot
        fun texts() = listOf("Remove", "Change").map(::find).onEach(::assertWhole).map { it.boundsInRoot }
        assertTrue("beside the icons", texts().all { it.left > icon().right && it.top < icon().bottom })
        fontScale = 2f
        pass(5)
        assertTrue("under them, as there is no room beside them", texts().all { it.top > icon().bottom })
        assertTrue(texts().last().right <= 296 * activity.resources.displayMetrics.density)
        fontScale = 1f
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
