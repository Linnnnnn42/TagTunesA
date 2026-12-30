package io.github.linnnnnn42.tagtunesa.ui.screens

import android.app.Application
import android.app.Dialog
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.writeSettings
import io.github.linnnnnn42.tagtunesa.domain.ArtistNames
import io.github.linnnnnn42.tagtunesa.domain.Likeness
import io.github.linnnnnn42.tagtunesa.domain.SearchField
import io.github.linnnnnn42.tagtunesa.domain.SongCandidates
import io.github.linnnnnn42.tagtunesa.domain.SongSearch
import io.github.linnnnnn42.tagtunesa.plugins.PlatformSong
import io.github.linnnnnn42.tagtunesa.ui.ArtistNamesViewModel
import io.github.linnnnnn42.tagtunesa.ui.DuplicatesViewModel
import io.github.linnnnnn42.tagtunesa.ui.SongsViewModel
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import java.time.Duration
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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

/** The page for artist names and the sheet over it, in a real (Robolectric) window, with what goes by the names. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A sandbox of its own, as ZenSetupTest has.
@Config(
    application = Application::class,
    qualifiers = "w411dp-h1800dp-420dpi",
    instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.artistnames"],
)
class ArtistNamesPageTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val container = AppContainer(app)
    private val activity by lazy { Robolectric.buildActivity(ComponentActivity::class.java).setup().get() }
    private var open by mutableStateOf<String?>(null)

    @After
    fun tearDown() {
        writeSettings { container.settings.updateArtistNames { ArtistNames.Automatic } }
        container.appScope.cancel()
        container.database.close()
    }

    @Test
    fun aNameIsJoinedAndSplitAgain() {
        val artists = listOf("VISUAL ARTS / Key", "Lia&VISUAL ARTS / Key", "Key", "接个吻，开一枪&CLARE", "周杰伦")
        runBlocking {
            container.database.songDao().upsert(
                artists.mapIndexed { i, artist ->
                    Song(id = i + 1L, uri = "content://$i", title = "Song", artist = artist, durationMs = 200_000, path = "/m/$i.mp3", inMusicDir = true)
                },
            )
            // Found when the first song was still by two.
            val found = listOf("by one of them" to "Key", "by both" to "VISUAL ARTS/Key").map { (id, artist) ->
                val raw = JSONObject(mapOf("id" to id, "title" to "Song", "artist" to artist, "duration" to 200))
                PlatformSong(id, "Song", artist, "", 200_000, null, "", raw.toString())
            }
            withTimeout(15_000) { while (container.settings.matchOrderVersion() < SongCandidates.ORDER_VERSION) delay(5) }
            assertTrue(container.matches.propose(container.matches.sought(1)!!, "P", "w", found.map { it to Likeness.Possible }))
        }
        fun firstFound() = runBlocking { container.matches.proposal(1)!!.itemId }
        val names = ArtistNamesViewModel(container.artistNames, container.settings, container.library.songs, container.appScope)
        val search = SongsViewModel(container, container.library.songs)
        val duplicates = DuplicatesViewModel(container)
        search.search(SongSearch.quoted("Key"), SearchField.Artist)
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                ArtistNamesPage(names, onOpen = { open = it })
                // Looked for only while someone is looking.
                duplicates.state.collectAsStateWithLifecycle()
                open?.let { text ->
                    ArtistSplitSheet(
                        text, names.names.collectAsStateWithLifecycle().value,
                        onSave = { names.set(text, it) },
                        onRestoreAutomatic = { names.restoreAutomatic(text) },
                        onDismiss = { open = null },
                    )
                }
            }
        }
        fun found() = search.results.value.map { it.id }.toSet()
        fun copies() = duplicates.state.value?.groups?.map { it.group.ids }?.toSet()
        waitFor("Not sure · 2")
        waitUntil("Key is an artist of three") { found() == setOf(1L, 2L, 3L) }
        waitUntil("they are copies") { copies() == setOf(setOf(1L, 2L, 3L)) }

        press("Lia&VISUAL ARTS / Key")
        waitFor("3 artists")
        assertFalse(shows("Back to automatic"))
        press("/")
        waitFor("2 artists")
        assertEquals("not before it is saved", ArtistNames.Automatic, names.names.value)
        press("Save")
        waitFor("Set by you · 1")
        waitUntil("the sheet is closed") { dialog() == null }
        assertTrue(shows("No names to check"))
        waitUntil("Key is an artist of one") { found() == setOf(3L) }
        waitUntil("only two are copies") { copies() == setOf(setOf(1L, 2L)) }
        waitUntil("what was found is in order again") { firstFound() == "by both" }

        press("VISUAL ARTS / Key")
        waitFor("1 artist")
        press("Back to automatic")
        waitFor("Not sure · 2")
        waitUntil("the sheet is closed") { dialog() == null }
        waitUntil("Key is an artist of three") { found() == setOf(1L, 2L, 3L) }

        // As it is without a separator.
        open = "周杰伦"
        waitFor("There is no separator in this name")
        assertFalse(shows("Save"))
    }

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
}
