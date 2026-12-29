package io.github.linnnnnn42.tagtunesa.ui.player

import android.content.res.Configuration
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * The page with the comments, in the player and in a real (Robolectric) window, turned to by finger: when a drag
 * is for the page and when for the comments on it, and what is on it whatever the platform answers.
 */
@RunWith(AndroidJUnit4::class)
// A sandbox of its own, as ZenSetupTest has: Compose's main dispatcher keeps to the frame clock of the first class to use it.
@Config(qualifiers = "w411dp-h891dp-420dpi", instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.commentspage"])
class CommentsPageTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private var savedState = SavedStateHandle()
    private val platforms = FakePlatforms(db)
    private var viewModel = CommentsViewModel(platforms.source, emptyFlow(), savedState)
    private val songs = listOf(1L to "A song", 2L to "Another", 3L to "A third", 4L to "A fourth")
        .map { (id, title) -> Song(id = id, uri = "content://$id", title = title) }
    private val nothing = "No comments yet"
    private val toPlaying = "Back to the comments on the playing song"
    private val match = "Match this song"
    private val lyrico = "Edit in Lyrico"

    private var controller: ActivityController<ComponentActivity>? = null
    private lateinit var activity: ComponentActivity
    private lateinit var saved: SaveableStateRegistry
    private var playing by mutableStateOf(songs[0])
    private var isTurned by mutableStateOf(false)
    private var isVisible by mutableStateOf(true)
    private val matchedOn = MutableStateFlow<String?>(null)
    private val done = mutableListOf<String>()

    @After
    fun tearDown() {
        controller?.close()
        viewModel.viewModelScope.cancel()
        db.close()
    }

    /** With what was [restored], the activity is one that was recreated. */
    private fun show(restored: Map<String, List<Any?>>? = null) {
        controller?.close()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).also {
            // As the app's own activity: no bar with a title, which would take its height from the player.
            it.get().setTheme(android.R.style.Theme_Material_Light_NoActionBar)
            activity = it.setup().get()
        }
        activity.enableEdgeToEdge()
        saved = SaveableStateRegistry(restored) { true }
        activity.setContent {
            val configuration = Configuration(LocalConfiguration.current)
            if (isTurned) configuration.orientation = Configuration.ORIENTATION_LANDSCAPE
            CompositionLocalProvider(LocalSaveableStateRegistry provides saved, LocalConfiguration provides configuration) {
                TagTunesTheme(darkTheme = false) {
                    FullPlayer(
                        visible = isVisible,
                        song = playing,
                        playback = PlaybackState(),
                        lyrics = Lyrics.None,
                        lyricsStyle = LyricsStyle(),
                        palette = PlayerPalette(Color.DarkGray, Color.White, Color.LightGray),
                        tagSections = emptyList(),
                        attachedTagIds = emptySet(),
                        inheritedTagIds = emptySet(),
                        queue = PlayQueue(),
                        comments = viewModel,
                        actions = FullPlayerActions(
                            onDismiss = {
                                done += "closed"
                                isVisible = false
                            },
                            onPlayPause = {}, onPrevious = {}, onNext = {}, onSeek = {}, onCycleRepeat = {}, onToggleShuffle = {},
                            onToggleTag = {}, onCreateTag = { _, _, _ -> },
                            onEditInLyrico = { done += "Lyrico ${it.id}" },
                            onMatch = { id, on -> done += "match $id" + on?.let { " on $it" }.orEmpty() },
                            matchedOn = { matchedOn },
                            onOpenPlugins = { done += "plugins" },
                        ),
                    )
                }
            }
        }
        waitUntil("it is on the screen") { composeRoot() != null && nodes().any { it.says("Play") } }
        settle()
    }

    // ---- Tools ---------------------------------------------------------------------------------

    private fun frame() {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        composeRoot()?.measureAndLayoutForTest()
    }

    /** The database works on threads of its own, in real time. */
    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            assertTrue("still waiting: $what", System.nanoTime() < end)
            frame()
            Thread.sleep(1)
        }
    }

    /** Until nothing has moved for a third of a second. */
    private fun settle() {
        fun places() = nodes().map { it.positionInRoot to it.size }
        var last = places()
        var still = 0
        waitUntil("everything is in its place") {
            val now = places()
            still = if (now == last) still + 1 else 0
            last = now
            still > 20
        }
    }

    private fun waitFor(text: String) {
        waitUntil("\"$text\"") { shows(text) }
        settle()
    }

    private fun content(): View? = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

    private fun composeRoot(): ViewRootForTest? {
        fun find(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return content()?.let(::find)
    }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return all(checkNotNull(composeRoot()).semanticsOwner.unmergedRootSemanticsNode)
    }

    private fun SemanticsNode.says(text: String) =
        config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true ||
            config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == text } == true

    private fun shows(text: String) = nodes().any { it.says(text) }
    private fun find(text: String) = checkNotNull(nodes().firstOrNull { it.says(text) }) { "No \"$text\"" }

    /** What the comments and their heading scroll in. */
    private fun list() = nodes().single { SemanticsActions.ScrollToIndex in it.config }

    private fun top(node: SemanticsNode) = node.positionInRoot.y
    private fun bottom(node: SemanticsNode) = node.positionInRoot.y + node.size.height
    private fun right(node: SemanticsNode) = node.positionInRoot.x + node.size.width
    private fun height() = checkNotNull(content()).height
    private fun width() = checkNotNull(content()).width
    private fun dp(dp: Int) = dp * activity.resources.displayMetrics.density

    /** The button that [text] is on. One that is disabled can't be clicked, but says so. */
    private fun button(text: String) = generateSequence(find(text)) { it.parent }
        .first { SemanticsActions.OnClick in it.config || SemanticsProperties.Disabled in it.config }

    private fun isEnabled(text: String) = SemanticsProperties.Disabled !in button(text).config
    private fun state(text: String) = button(text).config.getOrNull(SemanticsProperties.StateDescription)

    private fun press(text: String) {
        waitUntil("\"$text\" can be pressed") { shows(text) && isEnabled(text) }
        button(text).config[SemanticsActions.OnClick].action!!()
    }

    /** The one under the message for no comments; what it does can be at the top of the page too. */
    private fun pressLast(text: String) {
        val button = generateSequence(nodes().last { it.says(text) }) { it.parent }.first { SemanticsActions.OnClick in it.config }
        assertTrue("under the heading", top(button) > bottom(find("Comments")))
        button.config[SemanticsActions.OnClick].action!!()
    }

    private fun act(action: String) {
        val actions = nodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.CustomActions)?.takeIf { it.isNotEmpty() } }
        actions.single { it.label == action }.action()
        settle()
    }

    private fun comments() = viewModel.comments.value.comments

    /** One finger from [x], [y] by [dx], [dy], a frame at a time. It rests before it lifts unless the page is [flung], or goes on by [thenDy]. */
    private fun drag(x: Float, y: Float, dx: Float = 0f, dy: Float = 0f, flung: Boolean = false, thenDy: Float = 0f, isCancelled: Boolean = false, beforeLifting: () -> Unit = {}) {
        val down = SystemClock.uptimeMillis()
        fun touch(action: Int, part: Float, then: Float = 0f) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x + dx * part, y + dy * part + thenDy * then, 0)
            activity.dispatchTouchEvent(event)
            event.recycle()
            frame()
        }
        touch(MotionEvent.ACTION_DOWN, 0f)
        for (i in 1..20) touch(MotionEvent.ACTION_MOVE, i / 20f)
        if (!flung) repeat(15) { touch(MotionEvent.ACTION_MOVE, 1f) }
        if (thenDy != 0f) for (i in 1..20) touch(MotionEvent.ACTION_MOVE, 1f, then = i / 20f)
        beforeLifting()
        touch(if (isCancelled) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, 1f, then = 1f)
        settle()
    }

    /** From the controls at the foot of the main page. */
    private fun swipeUp() {
        drag(width() * 0.75f, height() * 0.9f, dy = -height() * 0.4f)
        val before = setOf(PlatformComments.Progress.Unknown, PlatformComments.Progress.Loading)
        waitUntil("the comments are read") { viewModel.song.value != null && viewModel.comments.value.progress !in before }
        settle()
    }

    private fun reopen() {
        isVisible = true
        waitFor("Play")
    }

    private fun back() {
        activity.onBackPressedDispatcher.onBackPressed()
        settle()
    }

    private fun assertOnMain() {
        settle()
        assertNull("no comments are open", viewModel.song.value)
        assertFalse(shows("Comments"))
        assertEquals("the player is still open", emptyList<String>(), done)
    }

    // ---- Tests ---------------------------------------------------------------------------------

    // One test for all, for the reason above. The first song is on P and the second on Q, which has nothing on any song.
    @Test
    fun theCommentsPage() {
        runBlocking { db.songDao().upsert(songs) }
        platforms.install("P", "Q")
        platforms.match(1, "P")
        platforms.match(2, "Q")
        for (platform in listOf("P", "Q")) platforms.answers[platform] = { FakePlatforms.page(isEnd = true) }
        show()
        aDragTurnsThePage()
        whatElseCanBeDone()
        theSongChanges()
        theCommentsScrollFirst()
        turningThePhone()
        theActivityIsRecreated()
        aPlatformsComments()
        RuntimeEnvironment.setQualifiers("w891dp-h411dp-land")
        show()
        sideways()
        RuntimeEnvironment.setQualifiers("w891dp-h200dp-land")
        show()
        aLowListLoadsNoMoreByItself()
    }

    private fun aDragTurnsThePage() {
        assertOnMain()
        val x = width() * 0.75f
        val y = height() * 0.9f
        drag(x, y, dy = -height() * 0.1f) { assertTrue("it follows the finger", viewModel.song.value != null && shows("Comments")) }
        assertOnMain()
        drag(x, y, dy = -height() * 0.12f, flung = true)
        waitFor(nothing)
        assertTrue("under the header", top(find("Comments")) > dp(100) && top(find("Comments")) < height() * 0.35f)
        drag(width() / 2f, height() / 2f, dx = -width() * 0.45f)
        drag(width() / 2f, height() / 2f, dx = width() * 0.45f)
        assertTrue("sideways there is nothing", shows(nothing))
        drag(width() / 2f, height() / 2f, dy = height() * 0.1f)
        assertTrue("let go too early", shows(nothing))
        drag(width() / 2f, height() / 2f, dy = height() * 0.4f)
        assertOnMain()

        // By the header, by the chevron, and for a screen reader.
        press("Show comments")
        waitFor(nothing)
        drag(width() / 2f, dp(60), dy = height() * 0.4f)
        assertOnMain()
        act("Show comments")
        waitFor(nothing)
        act("Back to the player")
        assertOnMain()

        // From a page at the side there is no way there.
        drag(width() * 0.9f, height() * 0.9f, dx = -width() * 0.7f)
        drag(x, y, dy = -height() * 0.4f)
        assertOnMain()
        back()
        assertOnMain()
        drag(x, y, dy = height() * 0.05f)
        assertOnMain()
        drag(x, height() * 0.3f, dy = height() * 0.4f)
        assertEquals("pulled down, the main page closes the player", listOf("closed"), done)
        done.clear()
        reopen()
        assertOnMain()

        // It looks at rest a while before the spring that opens it is.
        val place = top(find("Play"))
        isVisible = false
        waitUntil("it is closed") { !shows("Play") }
        isVisible = true
        waitUntil("it is nearly there") { shows("Play") && top(find("Play")) - place < dp(7) }
        assertTrue("but not quite", top(find("Play")) > place)
        drag(x, y, dy = -height() * 0.4f)
        waitFor(nothing)
        assertEquals("nothing is left of the way up", 0f, top(composeRoot()!!.semanticsOwner.unmergedRootSemanticsNode), 0f)
        back()
        assertOnMain()
        assertEquals(place, top(find("Play")), 1f)
    }

    private fun whatElseCanBeDone() {
        platforms.answers["P"] = { FakePlatforms.page("old", 40, isEnd = true) }
        swipeUp()
        assertTrue("down to the foot of the page", bottom(list()) > height() - dp(60))
        assertEquals("Not matched yet", state(match))
        assertTrue(shows("Match"))
        press(match)
        matchedOn.value = "A platform with a name that is far too long for half the width of a phone"
        waitFor(matchedOn.value!!)
        assertFalse(shows("Match"))
        assertEquals("Matched on ${matchedOn.value}", state(match))
        settle()
        assertEquals("on one line, as the other", button(match).size.height, button(lyrico).size.height)
        assertEquals("as wide", button(match).size.width.toFloat(), button(lyrico).size.width.toFloat(), 1f)
        assertEquals("Lyrico isn't installed", state(lyrico))
        press(lyrico)
        assertEquals("a tap is for it to say so", listOf("match 1", "Lyrico 1"), done)
        done.clear()
        matchedOn.value = null
    }

    private fun theSongChanges() {
        playing = songs[1]
        waitFor("Comments on “A song”")
        assertTrue(shows("old 1"))
        press(match)
        assertEquals("the buttons are for the song that plays", listOf("match 2"), done)
        done.clear()
        press(toPlaying)
        waitFor(nothing)
        settle()
        assertTrue(shows("Comments"))
        assertFalse(shows(toPlaying))
        playing = songs[0]
        waitFor(toPlaying)
        back()
        assertOnMain()
        swipeUp()
        assertTrue("anew it is the playing song's", shows("old 1"))
        assertFalse(shows(toPlaying))
    }

    private fun theCommentsScrollFirst() {
        val x = width() / 2f
        aScreenReaderScrolls()
        drag(x, height() * 0.7f, dy = -height() * 0.4f)
        assertFalse("the heading has gone up with the buttons", shows("Comments"))
        assertFalse(shows(match))
        drag(x, height() * 0.4f, dy = height() * 0.2f)
        assertTrue("a pull down only scrolls", viewModel.song.value != null)
        drag(x, height() * 0.4f, dy = height() * 0.3f)
        assertTrue("back at the top, and hardly pulled further", shows("Comments") && viewModel.song.value != null)
        drag(x, height() * 0.3f, dy = height() * 0.4f)
        assertOnMain()
        swipeUp()
    }

    /** That looks like a finger to nested scrolling, but nothing says when it is over. */
    private fun aScreenReaderScrolls() {
        val place = top(list())
        val x = width() / 2f
        fun scrollBack() {
            list().config[SemanticsActions.ScrollBy].action!!(0f, -height().toFloat())
            settle()
        }
        drag(x, height() * 0.6f, dy = -height() * 0.1f)
        val scrolled = top(find("Comments"))
        scrollBack()
        assertTrue("back at the top", top(find("Comments")) > scrolled)
        assertEquals("the page stays where it is", place, top(list()), 0f)
        scrollBack()
        assertEquals("also with nothing left to scroll", place, top(list()), 0f)
        // Nor does it take anything from the next pull, a short and fast one.
        drag(x, height() * 0.3f, dy = height() * 0.12f, flung = true)
        assertOnMain()
        swipeUp()
    }

    /** The first of the old comments in sight, below where the list fades out at its top. */
    private fun firstOld(): String {
        fun text(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.Text)?.first()?.text.orEmpty()
        val top = top(list()) + dp(24)
        return text(nodes().first { text(it).startsWith("old ") && top(it) >= top })
    }

    private fun turningThePhone() {
        drag(width() / 4f, height() * 0.7f, dy = -height() * 0.5f)
        val first = firstOld()
        isTurned = true
        settle()
        assertTrue("$first is still in sight", shows(first))
        assertTrue("on the left half", right(list()) < width() / 2f)
        isTurned = false
        settle()
        assertTrue("$first is still in sight", shows(first))
    }

    private fun theActivityIsRecreated() {
        playing = songs[1]
        waitFor(toPlaying)
        val first = firstOld()
        // Under the button at the top of the page: the new window has no status bar here.
        fun place() = top(find(first)) - top(find(toPlaying))
        val place = place()
        val asked = platforms.asked.size
        show(saved.performSave())
        assertEquals("$first is where it was", place, place(), 1f)
        assertEquals("nothing is read again", asked, platforms.asked.size)

        // The app was ended with it: the comments are read anew, and the page is there before them.
        val bundle = savedState.savedStateProvider().saveState()
        viewModel.viewModelScope.cancel()
        savedState = SavedStateHandle.createHandle(bundle, null)
        viewModel = CommentsViewModel(platforms.source, emptyFlow(), savedState)
        val gate = CompletableDeferred<Unit>()
        platforms.gates["P"] = gate
        show(saved.performSave())
        waitUntil("they are asked for") { platforms.asked.size == asked + 1 }
        assertTrue(shows(match) && shows("Loading comments"))
        gate.complete(Unit)
        waitFor("old 1")
        assertEquals("still those of the song it was opened for", 1L, viewModel.song.value?.id)
        assertTrue(shows(toPlaying) && shows("Comments on “A song”"))
        // Closed with them open, it opens on its main page.
        isVisible = false
        waitUntil("they are closed") { viewModel.song.value == null }
        playing = songs[0]
        reopen()
        assertOnMain()
    }

    private fun sideways() {
        val height = height()
        assertTrue("a low window", height < 1_200)
        assertOnMain()
        val play = top(find("Play"))
        assertFalse("only with the comments", shows(match))
        // Held a little before the lines for the pages are gone.
        drag(width() * 0.75f, height * 0.9f, dy = -height * 0.24f) {
            assertTrue("it stays below the lines: ${top(find("Comments"))}", shows("Comments") && top(find("Comments")) > dp(32 + 12))
        }
        assertOnMain()
        swipeUp()
        assertTrue(shows("again 1"))
        // The row of the heading is 48 dp high.
        assertTrue("no room for the top bar: ${top(find("Comments"))}", top(find("Comments")) < dp(12 + 24))
        playing = songs[1]
        waitFor(toPlaying)
        assertTrue("off the edge: ${top(button(toPlaying))}", top(button(toPlaying)) >= dp(4))
        assertTrue(top(button(toPlaying)) < dp(12))
        playing = songs[0]
        waitUntil("the button is gone") { !shows(toPlaying) }
        settle()
        assertTrue("in the cover's place", right(list()) < width() / 2f && bottom(list()) > height - dp(60))
        assertTrue("the play button has moved up for them", top(find("Play")) < play - dp(40))
        for (action in listOf(match, lyrico)) {
            assertTrue("under the play button", top(button(action)) >= bottom(find("Play").parent!!))
            assertTrue("on the screen", bottom(button(action)) <= height)
        }
        assertFalse("icons only", shows("Match"))
        assertEquals("Not matched yet", state(match))
        press(lyrico)
        assertEquals(listOf("Lyrico 1"), done)
        done.clear()
        drag(width() * 0.25f, height * 0.4f, dy = height * 0.4f)
        assertOnMain()
        assertEquals("the play button is back in its place", play, top(find("Play")), 1f)
    }

    private fun aPlatformsComments() {
        val first = "Match this song to see its comments"
        playing = songs[2]
        val plugins = platforms.state.value
        platforms.state.value = PluginsState()
        swipeUp()
        waitFor("No plugin can read comments on this song")
        assertFalse(shows(nothing) || shows(first))
        pressLast("Go to plugins")
        assertEquals(listOf("plugins"), done)
        done.clear()
        platforms.state.value = plugins
        waitFor(first)
        back()
        assertOnMain()
        platforms.asked.clear()
        platforms.answers.remove("Q")
        platforms.answers["P"] = { page ->
            when (page) {
                1 -> FakePlatforms.page(
                    FakePlatforms.comment(
                        "with replies", user = "",
                        more = ""","like":12345,"createAt":5,"replies":[${(1..4).joinToString { FakePlatforms.comment("reply $it", user = "R$it") }}]""",
                    ),
                    *(1..20).map { FakePlatforms.comment("p $it") }.toTypedArray(), isEnd = false,
                )

                2 -> FakePlatforms.page("second", 20, isEnd = false)
                else -> "nonsense"
            }
        }
        swipeUp()
        waitFor(first)
        assertFalse("who knows whether there are any", shows(nothing))
        assertFalse(shows("P"))
        pressLast(match)
        assertEquals("for the open song", listOf("match 3"), done)
        done.clear()
        platforms.match(3, "P")
        waitFor("with replies")
        assertTrue("whose they are", shows("Comments from P"))
        assertEquals(listOf("P s3 1"), platforms.asked)
        back()
        assertOnMain()

        drag(width() * 0.75f, height() * 0.9f, dy = -height() * 0.1f)
        assertOnMain()
        drag(width() * 0.75f, height() * 0.9f, dy = -height() * 0.7f) {
            waitUntil("they are all the way in") { viewModel.comments.value.progress == PlatformComments.Progress.Loading }
            repeat(20) { frame() }
            assertEquals("nothing is asked while it is held", 1, platforms.asked.size)
        }
        waitFor("with replies")
        assertEquals("and only one page, as there is enough to see", listOf("P s3 1", "P s3 1"), platforms.asked)

        assertTrue(shows("Platform user") && shows("12K likes"))
        assertTrue(shows("reply 2") && !shows("reply 3"))
        press("Show 2 more replies")
        waitFor("reply 4")

        // Down to the second page, and to the third, which fails.
        fun scroll() = drag(width() / 2f, height() * 0.7f, dy = -height() * 0.4f)
        repeat(4) { scroll() }
        waitUntil("the second page") { platforms.asked.last() == "P s3 2" }
        waitUntil("the end") { scroll(); shows("Couldn't load") }
        assertEquals("P s3 3", platforms.asked.last())
        val asked = platforms.asked.size
        scroll()
        assertEquals("it doesn't ask again by itself", asked, platforms.asked.size)
        platforms.answers["P"] = { FakePlatforms.page("last", 1, isEnd = true) }
        press("Retry")
        waitFor("last 1")
        assertFalse(shows("Couldn't load") || shows("Retry"))

        // Turning the phone recreates the activity, and nothing else.
        val items = comments()
        show(saved.performSave())
        assertTrue("where it was", shows("last 1"))
        assertEquals(items, comments())
        assertEquals(asked + 1, platforms.asked.size)

        back()
        platforms.answers["P"] = { FakePlatforms.page(isEnd = true) }
        swipeUp()
        waitFor(nothing)
        assertTrue("the platform is still named", shows("Comments from P"))
        platforms.match(3, "Q")
        waitFor("Switch platform")
        assertEquals("P", state("Switch platform"))
        viewModel.choosePlatform("id-Q")
        waitFor("Couldn't load")
        assertEquals("Q", state("Switch platform"))
        assertFalse(shows(nothing))
        back()
        assertOnMain()
        pulledAndPushedBack()

        // It has a match, on a platform without comments.
        platforms.match(4, "elsewhere")
        playing = songs[3]
        settle()
        swipeUp()
        waitFor("Match this song on P to see its comments")
        assertFalse(shows(first))
        pressLast(match)
        assertEquals(listOf("match 4 on P"), done)
        done.clear()
        back()
        playing = songs[0]
        settle()
    }

    /** However a drag on the page ends, the next time it is opened, by a tap, it loads. */
    private fun pulledAndPushedBack() {
        platforms.answers["P"] = { FakePlatforms.page("again", 3, isEnd = true) }
        swipeUp()
        waitFor("again 1")
        val x = width() / 2f
        val drags = listOf<() -> Unit>(
            { drag(x, height() * 0.4f, dy = height() * 0.1f, thenDy = -height() * 0.2f) },
            { drag(x, height() * 0.4f, dy = height() * 0.1f, isCancelled = true) },
        )
        for (drag in drags) {
            drag()
            assertTrue("still there", shows("again 1"))
            back()
            assertOnMain()
            press("Show comments")
            waitFor("again 1")
        }
        back()
        assertOnMain()
    }

    /** In a low window, where hardly more than what stands at the end is in sight: a page that comes goes before that. */
    private fun aLowListLoadsNoMoreByItself() {
        platforms.answers["P"] = { FakePlatforms.page("page $it", 20, isEnd = false) }
        platforms.asked.clear()
        swipeUp()
        waitFor("page 1 1")
        val gate = CompletableDeferred<Unit>()
        platforms.gates["P"] = gate
        fun toTheEnd() {
            // Straight there, as an animation would go on for a while and take what comes then along. Before the comments
            // stands the heading, and after them the end.
            val end = comments().size + 1
            list().config[SemanticsActions.ScrollToIndex].action!!(end)
            settle()
        }
        toTheEnd()
        waitUntil("the second page is asked for") { platforms.asked.size == 2 }
        toTheEnd()
        assertTrue(shows("Loading comments"))
        gate.complete(Unit)
        waitUntil("it is there") { comments().size >= 40 }
        settle()
        repeat(60) { frame() }
        assertEquals("the third waits for a finger", listOf("P s1 1", "P s1 2"), platforms.asked)
        assertTrue("the first new one is in sight", shows("page 2 1"))
        toTheEnd()
        waitUntil("the third page is asked for") { platforms.asked.size == 3 }
        back()
    }
}
