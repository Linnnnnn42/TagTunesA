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
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.ui.state.ToggleableState
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.CommentRepository
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.data.db.SongComment
import io.github.linnnnnn42.tagtunesa.domain.Lyrics
import io.github.linnnnnn42.tagtunesa.domain.PlayQueue
import io.github.linnnnnn42.tagtunesa.playback.PlaybackState
import io.github.linnnnnn42.tagtunesa.plugins.PluginsState
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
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
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

/**
 * The page with the comments, in the player and in a real (Robolectric) window, turned to by finger: when a drag
 * is for the page and when for the comments on it, and that the input stays on the screen, over the keyboard too.
 */
@RunWith(AndroidJUnit4::class)
// A sandbox of its own, as ZenSetupTest has: Compose's main dispatcher keeps to the frame clock of the first class to use it.
@Config(qualifiers = "w411dp-h891dp-420dpi", instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.commentspage"])
class CommentsPageTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val threads = Executors.newFixedThreadPool(2)
    private val waiting = ConcurrentLinkedQueue<Runnable>()

    /** While false, what is asked of the database waits. */
    @Volatile
    private var isReading = true

    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { if (isReading) threads.execute(it) else waiting += it }
        .build()
    private var savedState = SavedStateHandle()
    private val platforms = FakePlatforms(db)
    private var viewModel = CommentsViewModel(CommentRepository(db), platforms.source, emptyFlow(), savedState)
    private val songs = listOf(1L to "A song", 2L to "Another", 3L to "A third").map { (id, title) -> Song(id = id, uri = "content://$id", title = title) }
    private val nothing = "Nothing written on this song yet. Leave the first comment!"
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
        threads.shutdown()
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
    private fun input() = nodes().single { it.config.getOrNull(SemanticsActions.SetText) != null }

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

    private fun act(action: String) {
        val actions = nodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.CustomActions)?.takeIf { it.isNotEmpty() } }
        actions.single { it.label == action }.action()
        settle()
    }

    private fun type(text: String, song: Long = 1) = viewModel.draftOf(song).field.setTextAndPlaceCursorAtEnd(text)
    private fun typed(song: Long = 1) = viewModel.draftOf(song).field.text.toString()
    private fun comments() = (viewModel.comments.value.own as CommentList.Loaded).comments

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
        waitUntil("the comments are read") { viewModel.song.value != null && viewModel.comments.value.own != CommentList.Loading }
        settle()
    }

    private fun reopen() {
        isVisible = true
        waitFor("Play")
    }

    private fun focusInput() {
        input().config[SemanticsActions.RequestFocus].action!!()
        settle()
    }

    private fun isFocused() = input().config[SemanticsProperties.Focused]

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

    private fun keyboard(height: Int) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
            .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
            .build()
        ViewCompat.dispatchApplyWindowInsets(activity.window.decorView, insets)
        settle()
    }

    private fun assertInputAbove(limit: Int) {
        assertTrue("${top(input())}..${bottom(input())} above $limit", bottom(input()) <= limit)
        assertTrue("as high as a line", input().size.height > dp(40))
        assertTrue(top(input()) > 0)
        assertTrue("near the bottom", bottom(input()) > limit - dp(60))
    }

    // ---- Tests ---------------------------------------------------------------------------------

    // One test for all, for the reason above.
    @Test
    fun theCommentsPage() {
        runBlocking { db.songDao().upsert(songs) }
        show()
        aDragTurnsThePage()
        writing()
        anEditIsTakenUpAgain()
        whatElseCanBeDone()
        theSongChanges()
        theCommentsScrollFirst()
        turningThePhone()
        theActivityIsRecreated()
        aPlatformsComments()
        RuntimeEnvironment.setQualifiers("w891dp-h411dp-land")
        show()
        sideways()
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

    private fun writing() {
        swipeUp()
        assertInputAbove(height())
        focusInput()
        keyboard(900)
        assertInputAbove(height() - 900)
        assertTrue("the header stays", top(find("Comments")) > dp(100))
        type("Mine")
        press("Post")
        waitFor("Mine")
        assertTrue(shows("Me"))
        assertFalse(shows(nothing))

        // Back is for the keyboard first.
        focusInput()
        assertTrue(isFocused())
        back()
        assertTrue("still there", shows("Mine"))
        assertFalse(isFocused())
        keyboard(0)
        back()
        assertOnMain()
    }

    private fun anEditIsTakenUpAgain() {
        swipeUp()
        type("half")
        viewModel.draftOf(1).edit(comments().single())
        settle()
        assertTrue(isFocused())
        back()
        assertOnMain()
        // The input has the focus once the page is there.
        drag(width() * 0.75f, height() * 0.9f, dy = -height() * 0.4f) { assertFalse("not while it is pulled in", isFocused()) }
        waitFor("Editing a comment")
        waitUntil("it can be typed on") { isFocused() }

        type("MINE")
        press("Save")
        waitUntil("the edit is saved") { viewModel.draftOf(1).editing == null }
        waitFor("Post")
        // About a fifth of a second: when the second tap of a double tap comes.
        repeat(12) {
            assertFalse("the second tap on \"Save\" posts nothing", isEnabled("Post"))
            frame()
        }
        waitUntil("then it can be posted") { isEnabled("Post") }
        assertEquals("half", typed())
        assertEquals(listOf("MINE"), comments().map { it.text })
        type("")
        settle()
    }

    private fun whatElseCanBeDone() {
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
        type("for the first")
        playing = songs[1]
        waitFor("Comments on “A song”")
        assertTrue(shows("MINE"))
        press(match)
        assertEquals("the buttons are for the song that plays", listOf("match 2"), done)
        done.clear()
        press(toPlaying)
        waitFor(nothing)
        settle()
        assertTrue(shows("Comments"))
        assertFalse(shows(toPlaying))
        assertEquals("", typed(2))
        assertEquals("for the first", typed(1))
        playing = songs[0]
        waitFor(toPlaying)
        back()
        assertOnMain()
        swipeUp()
        assertTrue("anew it is the playing song's", shows("MINE"))
        assertFalse(shows(toPlaying))
        assertEquals("for the first", typed())
        type("")
    }

    private fun theCommentsScrollFirst() {
        runBlocking { for (i in 1L..40L) db.commentDao().insert(SongComment(songId = 1, text = "old $i", createdAt = i)) }
        waitUntil("they are read") { comments().size == 41 }
        settle()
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
        val place = top(input())
        val x = width() / 2f
        fun scrollBack() {
            val list = generateSequence(find("Comments")) { it.parent }.first { SemanticsActions.ScrollBy in it.config }
            list.config[SemanticsActions.ScrollBy].action!!(0f, -height().toFloat())
            settle()
        }
        drag(x, height() * 0.6f, dy = -height() * 0.1f)
        val scrolled = top(find("Comments"))
        scrollBack()
        assertTrue("back at the top", top(find("Comments")) > scrolled)
        assertEquals("the page stays where it is", place, top(input()), 0f)
        scrollBack()
        assertEquals("also with nothing left to scroll", place, top(input()), 0f)
        // Nor does it take anything from the next pull, a short and fast one.
        drag(x, height() * 0.3f, dy = height() * 0.12f, flung = true)
        assertOnMain()
        swipeUp()
    }

    /** The first of the old comments in sight, below where the list fades out at its top. */
    private fun firstOld(): String {
        fun text(node: SemanticsNode) = node.config.getOrNull(SemanticsProperties.Text)?.first()?.text.orEmpty()
        val old = nodes().filter { text(it).startsWith("old ") }
        val list = generateSequence(old.first()) { it.parent }.first { SemanticsActions.ScrollBy in it.config }
        return text(old.first { top(it) >= top(list) + dp(24) })
    }

    private fun turningThePhone() {
        type("a draft")
        drag(width() / 4f, height() * 0.7f, dy = -height() * 0.5f)
        val first = firstOld()
        isTurned = true
        settle()
        assertTrue("$first is still in sight", shows(first))
        assertTrue("on the left half", right(input()) < width() / 2f)
        assertEquals("a draft", typed())
        isTurned = false
        settle()
        assertTrue("$first is still in sight", shows(first))
        type("")
    }

    private fun theActivityIsRecreated() {
        playing = songs[1]
        waitFor(toPlaying.takeIf { shows(it) } ?: "Me")
        type("unsaved")
        val first = firstOld()
        // Under the button at the top of the page: the new window has no status bar here.
        fun place() = top(find(first)) - top(find(toPlaying))
        val place = place()
        // The app was ended with it: the comments are read anew.
        val bundle = savedState.savedStateProvider().saveState()
        viewModel.viewModelScope.cancel()
        savedState = SavedStateHandle.createHandle(bundle, null)
        isReading = false
        viewModel = CommentsViewModel(CommentRepository(db), platforms.source, emptyFlow(), savedState)
        show(saved.performSave())
        assertEquals("the page is there before them", CommentList.Loading, viewModel.comments.value.own)
        assertTrue(shows(match))
        isReading = true
        generateSequence { waiting.poll() }.forEach(threads::execute)
        waitFor(first)
        assertEquals("$first is where it was", place, place(), 1f)
        assertEquals("still those of the song it was opened for", 1L, viewModel.song.value?.id)
        waitFor(toPlaying)
        assertEquals("unsaved", typed())
        type("")
        // Closed with them open, it opens on its main page.
        isVisible = false
        waitUntil("they are closed") { viewModel.song.value == null }
        playing = songs[0]
        reopen()
        assertOnMain()
        db.openHelper.writableDatabase.execSQL("DELETE FROM song_comment WHERE text LIKE 'old %'")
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
        assertTrue(shows("MINE"))
        // The row of the heading is 48 dp high.
        assertTrue("no room for the top bar: ${top(find("Comments"))}", top(find("Comments")) < dp(12 + 24))
        playing = songs[1]
        waitFor(toPlaying)
        assertTrue("off the edge: ${top(button(toPlaying))}", top(button(toPlaying)) >= dp(4))
        assertTrue(top(button(toPlaying)) < dp(12))
        playing = songs[0]
        waitUntil("the button is gone") { !shows(toPlaying) }
        settle()
        assertInputAbove(height)
        assertTrue("in the cover's place", right(input()) < width() / 2f)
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

        focusInput()
        val title = top(find("A song"))
        val keyboard = height * 7 / 10
        keyboard(keyboard)
        assertInputAbove(height - keyboard)
        assertEquals("the other half doesn't make room for the keyboard", title, top(find("A song")))

        // There is hardly any list left, but what was deleted can be brought back.
        viewModel.delete(comments().single())
        waitFor("1 comment deleted")
        settle()
        val undo = button("Undo")
        assertTrue("high enough to tap: ${undo.size.height}", undo.size.height >= dp(48))
        assertTrue("on the page: ${top(undo)}", top(undo) >= 0)
        assertTrue("${bottom(undo)} above the input's ${top(input())}", bottom(undo) <= top(input()))
        assertInputAbove(height - keyboard)
        press("Undo")
        waitUntil("it is back") { comments().map { it.text } == listOf("MINE") }
        waitUntil("the message is gone") { !shows("Undo") }

        type("one\ntwo\nthree\nfour")
        settle()
        assertInputAbove(height - keyboard)
        back()
        keyboard(0)
        drag(width() * 0.25f, height * 0.4f, dy = height * 0.4f)
        assertOnMain()
        assertEquals("one\ntwo\nthree\nfour", typed())
        assertEquals("the play button is back in its place", play, top(find("Play")), 1f)
    }

    private fun isOn(text: String) = button(text).config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On

    private fun aPlatformsComments() {
        val first = "Match this song first"
        playing = songs[2]
        platforms.install("P", "Q")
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
        press(first)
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
            waitUntil("they are all the way in") { viewModel.comments.value.platform.progress == PlatformComments.Progress.Loading }
            repeat(20) { frame() }
            assertEquals("nothing is asked while it is held", 1, platforms.asked.size)
        }
        waitFor("with replies")
        assertEquals("and only one page, as there is enough to see", listOf("P s3 1", "P s3 1"), platforms.asked)

        assertTrue(shows("Platform user") && shows("12K likes"))
        assertTrue(shows("reply 2") && !shows("reply 3"))
        press("Show 2 more replies")
        waitFor("reply 4")
        type("Mine", song = 3)
        press("Post")
        waitFor("Mine")
        assertTrue("at the top", top(find("Mine")) < top(find("with replies")))
        assertFalse(isOn("Only mine"))
        press("Only mine")
        waitUntil("the others are gone") { !shows("with replies") }
        settle()
        assertTrue(isOn("Only mine") && shows("Mine"))
        press("Only mine")
        waitFor("with replies")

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
        val items = viewModel.comments.value.items
        show(saved.performSave())
        assertTrue("where it was", shows("last 1"))
        assertEquals(items, viewModel.comments.value.items)
        assertEquals(asked + 1, platforms.asked.size)

        back()
        platforms.answers["P"] = { FakePlatforms.page(isEnd = true) }
        runBlocking { db.commentDao().delete(db.commentDao().observe(3).first().single().id) }
        swipeUp()
        waitFor(nothing)
        assertTrue("the platform is still named", shows("Comments from P"))
        assertFalse("there is nothing to hide", shows("Only mine"))
        platforms.match(3, "Q")
        waitFor("Switch platform")
        assertEquals("P", state("Switch platform"))
        viewModel.choosePlatform("id-Q")
        waitFor("Couldn't load")
        assertEquals("Q", state("Switch platform"))
        assertFalse(shows(nothing))
        press("Only mine")
        waitFor("You haven't written anything on this song yet")
        back()
        assertOnMain()
        pulledAndPushedBack()

        // It has a match, on a platform without comments.
        platforms.match(2, "elsewhere")
        playing = songs[1]
        settle()
        swipeUp()
        waitFor("Match this song on P first")
        assertFalse(shows(first))
        press("Match this song on P first")
        assertEquals(listOf("match 2 on P"), done)
        done.clear()
        back()
        platforms.state.value = PluginsState()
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

    /** Over the keyboard, where only what stands at the end is in sight: a page that comes goes before that. */
    private fun aLowListLoadsNoMoreByItself() {
        platforms.install("P")
        platforms.answers["P"] = { FakePlatforms.page("page $it", 20, isEnd = false) }
        platforms.asked.clear()
        playing = songs[2]
        swipeUp()
        waitFor("page 1 1")
        focusInput()
        keyboard(height() * 7 / 10)
        val gate = CompletableDeferred<Unit>()
        platforms.gates["P"] = gate
        fun toTheEnd() {
            // Straight there, as an animation would go on for a while and take what comes then along. Before the comments
            // stands the heading, and after them the end.
            val end = viewModel.comments.value.items.size + 1
            nodes().first { SemanticsActions.ScrollToIndex in it.config }.config[SemanticsActions.ScrollToIndex].action!!(end)
            settle()
        }
        toTheEnd()
        waitUntil("the second page is asked for") { platforms.asked.size == 2 }
        toTheEnd()
        assertTrue(shows("Loading comments"))
        gate.complete(Unit)
        waitUntil("it is there") { viewModel.comments.value.items.size >= 40 }
        settle()
        repeat(60) { frame() }
        assertEquals("the third waits for a finger", listOf("P s3 1", "P s3 2"), platforms.asked)
        assertTrue("the first new one is in sight", shows("page 2 1"))
        toTheEnd()
        waitUntil("the third page is asked for") { platforms.asked.size == 3 }
        keyboard(0)
        back()
    }
}
