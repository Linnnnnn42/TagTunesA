package io.github.linnnnnn42.tagtunesa.ui.screens

import android.app.Application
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.AppContainer
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.Tag
import io.github.linnnnnn42.tagtunesa.data.playlist.PlaylistImports
import io.github.linnnnnn42.tagtunesa.plugins.InstalledPlugin
import io.github.linnnnnn42.tagtunesa.plugins.MusicPlugin
import io.github.linnnnnn42.tagtunesa.plugins.PluginEngine
import io.github.linnnnnn42.tagtunesa.plugins.PluginMethod
import io.github.linnnnnn42.tagtunesa.plugins.PluginScript
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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
import java.time.Duration

/** Importing a playlist and updating it by hand, on both pages, in a real (Robolectric) window. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A sandbox of its own, as ZenSetupTest has.
@Config(
    application = Application::class,
    qualifiers = "w411dp-h1800dp-420dpi",
    instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.playlistspage"],
)
class PlaylistsPageTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val container = AppContainer(ApplicationProvider.getApplicationContext<Application>())
    private val db = container.database
    private val activity by lazy { Robolectric.buildActivity(ComponentActivity::class.java).setup().get() }
    private var isOnPreview by mutableStateOf(false)
    private val plugins = MutableStateFlow<PluginsState?>(PluginsState())
    private var answer = "[]"

    private val engine = object : PluginEngine {
        override suspend fun load(script: PluginScript) =
            """{"platform":"${script.source}","version":"1","methods":["importPlaylist"],"hints":{"importMusicSheet":["${hintOf(script.source)}"]}}"""
        override suspend fun call(script: PluginScript, method: PluginMethod, arguments: String, timeoutMs: Long) = answer
        override fun unload(id: String) = Unit
        override fun close() = Unit
    }

    private val imports = PlaylistImports(
        container.appScope, container.playlists, { plugins.value!! }, open = { MusicPlugin.load(engine, PluginScript(it, it)) },
    )

    @After
    fun tearDown() {
        container.appScope.cancel()
        db.close()
    }

    private fun show() = activity.setContent {
        TagTunesTheme(darkTheme = false) {
            if (isOnPreview) {
                val tags by container.tags.tags.collectAsStateWithLifecycle(emptyList())
                PlaylistPreviewPage(imports, tags, onDone = { isOnPreview = false })
            } else {
                PlaylistsPage(container.playlists, imports, plugins, onOpenPreview = { isOnPreview = true }, onOpenPlugins = {})
            }
        }
    }

    private fun items(vararg songs: Pair<Int, Int?>) = songs.joinToString(prefix = "[", postfix = "]") { (id, seconds) ->
        """{"id":"i$id","title":"Song $id","artist":"by"${seconds?.let { ",\"duration\":$it" }.orEmpty()}}"""
    }

    private fun tagged(name: String) = runBlocking {
        db.tagDao().getSongIdsOfTag(db.tagDao().getAllTags().single { it.name == name }.id).sorted()
    }

    // One test, for the reason ZenSetupTest has.
    @Test
    fun aPlaylistIsImportedAndUpdated() {
        runBlocking {
            db.songDao().upsert(
                (1L..4L).map { Song(id = it, uri = "content://$it", title = "Song $it", artist = "by", durationMs = 200_000, path = "/m/$it.mp3") },
            )
            db.tagDao().insertTag(Tag(name = "mood", isGroup = true))
        }
        show()
        waitFor("None of the plugins that are on can read playlists. Add or switch on one that can.")
        runBlocking {
            plugins.value = PluginsState(listOf(plugin("P")))
        }

        // Nothing comes of an empty one but the reason, and the link is still there.
        press("Import from a link")
        waitFor("Share it and copy the link")
        type("https://example.com/1")
        press("Read")
        waitFor("P: no songs were found")
        answer = items(1 to 200, 2 to 230, 3 to null, 9 to 200)
        // With another that can read them there is something to choose.
        plugins.value = PluginsState(listOf(plugin("Q"), plugin("P")))
        press("Import from a link")
        waitFor("https://example.com/1")
        waitFor("Paste the link you get by sharing the playlist")
        assertEquals(listOf("Automatic", "Q", "P"), chips())
        type("123")
        press("Read")
        waitFor("A number alone doesn't tell the platform. Choose one first.")
        press("P")
        waitFor("Share it and copy the link")
        waitUntil("the error is gone") { !shows("A number alone doesn't tell the platform. Choose one first.") }
        val songs = answer
        answer = "[]"
        press("Read")
        waitFor("P: no songs were found")
        press("Import from a link")
        waitFor("123")
        waitFor("Share it and copy the link")

        // Not of one that is gone meanwhile; and with one alone there is nothing to choose.
        plugins.value = PluginsState(listOf(plugin("P")))
        waitUntil("no choice") { chips().isEmpty() }
        waitFor("Share it and copy the link")
        answer = songs
        press("Read")
        waitFor("P · 4 songs: 1 certain, 2 not sure, 1 not in your library")
        waitFor("1 song gets the tag")

        // Left and come back to
        isOnPreview = false
        waitFor("A playlist isn't confirmed yet")
        press("Continue")

        press("Song 2 is this song")
        waitFor("2 songs get the tag")
        press("Select all")
        waitFor("3 songs get the tag")
        // Open the other one, and say that it isn't in the library.
        press("Song 2")
        waitFor("Which song in your library is it?")
        press("None of them")
        waitFor("2 songs get the tag")

        press("Choose a tag")
        type("mood")
        press("Use")
        waitFor("This is a group, which can't be put on songs")
        type("pop")
        press("Create")
        waitFor("New tag")
        assertEquals("nothing is changed before", 1, runBlocking { db.tagDao().getAllTags().size })
        press("Confirm")
        waitFor("P · 4 songs, 2 in your library")
        waitFor("2 songs got the tag pop")
        assertEquals(listOf(1L, 3L), tagged("pop"))

        answer = items(3 to null, 2 to 230, 4 to 200)
        press("Update")
        waitFor("No longer in the playlist · 1")
        waitFor("Get the tag · 1")
        assertFalse("what they said is remembered", nodes().any { textOf(it)?.startsWith("Not sure ·") == true })
        press("Take the tag off them")
        waitUntil("the switch is off") { !shows("1 song loses the tag") }
        press("Take the tag off them")
        waitFor("1 song loses the tag")
        press("Confirm")
        waitFor("1 song got the tag pop. 1 song lost the tag pop.")
        assertEquals(listOf(3L, 4L), tagged("pop"))

        // Taken off by hand it stays off, unless it is ticked.
        runBlocking { container.tags.setTagOnSong(3, db.tagDao().getAllTags().single { it.name == "pop" }.id, attached = false) }
        press("Update")
        waitFor("Taken off by you · 1")
        waitFor("Nothing to change")
        assertTrue(shows("Done") && !shows("Put the tag on Song 3 again"))
        press("Taken off by you · 1")
        press("Put the tag on Song 3 again")
        waitFor("1 song gets the tag")
        press("Put the tag on Song 3 again")
        waitFor("Nothing to change")
        press("Put the tag on Song 3 again")
        waitFor("1 song gets the tag")
        press("Confirm")
        waitFor("1 song got the tag pop")
        assertEquals(listOf(3L, 4L), tagged("pop"))

        press("Update")
        waitFor("Nothing to change")
        press("Done")
        press("Remove pop from the list")
        press("Remove")
        waitUntil("it is gone") { !shows("Update") }
        assertEquals(listOf(3L, 4L), tagged("pop"))
    }

    private fun hintOf(platform: String) = if (platform == "P") "Share it and copy the link" else "Look at $platform"

    private fun plugin(platform: String) = runBlocking {
        InstalledPlugin(platform, MusicPlugin.load(engine, PluginScript("x", platform)).info, hash = "1")
    }

    /** What there is to choose one of, and nothing else on the page is. */
    private fun chips() = nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }
        .mapNotNull { chip -> chip.children.firstNotNullOfOrNull(::textOf) ?: textOf(chip) }

    // --- Tools

    private fun frame() {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        roots().forEach { it.measureAndLayoutForTest() }
        Thread.sleep(1)
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Still waiting: $what; there is ${nodes().mapNotNull(::textOf)}" }
            frame()
        }
    }

    /** Of the page, and the dialog over it. */
    private fun roots(): List<ViewRootForTest> {
        fun find(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val dialog = ShadowDialog.getShownDialogs().lastOrNull { it.isShowing }
        return listOfNotNull(find(activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)), dialog?.window?.decorView?.let(::find))
    }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return roots().flatMap { all(it.semanticsOwner.unmergedRootSemanticsNode) }
    }

    private fun textOf(node: SemanticsNode): String? = node.config.getOrNull(SemanticsProperties.EditableText)?.text
        ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
        ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    private fun shows(text: String) = nodes().any { textOf(it) == text }
    private fun waitFor(text: String) = waitUntil("\"$text\"") { shows(text) }

    private fun press(text: String) {
        fun action() = nodes().lastOrNull { textOf(it) == text }
            ?.let { node -> generateSequence(node) { it.parent }.firstOrNull { SemanticsActions.OnClick in it.config } }
            ?.takeIf { SemanticsProperties.Disabled !in it.config }
        waitUntil("\"$text\" can be pressed") { action() != null }
        action()!!.config[SemanticsActions.OnClick].action!!()
        repeat(5) { frame() }
    }

    private fun type(text: String) {
        nodes().last { SemanticsActions.SetText in it.config }.config[SemanticsActions.SetText].action!!(AnnotatedString(text))
        repeat(5) { frame() }
    }
}
