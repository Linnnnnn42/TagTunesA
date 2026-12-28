package io.github.linnnnnn42.tagtunesa.ui.player

import android.app.Dialog
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.CommentRepository
import io.github.linnnnnn42.tagtunesa.data.db.AppDatabase
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.PlayerColors
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

/**
 * The comments' sheet in a real (Robolectric) window: its input has to stay on the screen, however far
 * the sheet is pulled up, and over the keyboard.
 */
@RunWith(AndroidJUnit4::class)
// A sandbox of its own, as ZenSetupTest has: Compose's main dispatcher keeps to the frame clock of the first class to use it.
@Config(qualifiers = "w411dp-h891dp-420dpi", instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.commentssheet"])
class CommentsSheetTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val viewModel = CommentsViewModel(CommentRepository(db), emptyFlow(), SavedStateHandle())
    private val song = Song(id = 1, uri = "content://1", title = "A song")
    private val nothing = "Nothing written on this song yet. Leave the first comment!"
    private var dialog: Dialog? = null

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        db.close()
    }

    private fun show() {
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get().setContent {
            TagTunesTheme(darkTheme = false) {
                val open by viewModel.song.collectAsStateWithLifecycle()
                val palette = animatedPlayerPalette(PlayerColors(), Color.DarkGray)
                open?.let { CommentsSheet(it, viewModel, palette) }
            }
        }
        open()
    }

    private fun open() {
        val before = ShadowDialog.getLatestDialog()
        dialog = null
        viewModel.open(song)
        waitUntil("a sheet") { ShadowDialog.getLatestDialog() !== before }
        dialog = ShadowDialog.getLatestDialog()
        waitUntil("the comments are read") { composeRoot() != null && viewModel.comments.value is CommentList.Loaded }
        settle()
    }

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

    private fun waitFor(text: String) = waitUntil("\"$text\"") { shows(text) }

    private fun decor(): View = checkNotNull(dialog?.window).decorView

    private fun composeRoot(): ViewRootForTest? {
        fun find(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return dialog?.window?.let { find(it.decorView) }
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
    private fun height() = checkNotNull(composeRoot()).semanticsOwner.unmergedRootSemanticsNode.size.height
    private fun dp(dp: Int) = dp * decor().resources.displayMetrics.density

    /** The button that [text] is on. One that is disabled can't be clicked, but says so. */
    private fun button(text: String) = generateSequence(find(text)) { it.parent }
        .first { SemanticsActions.OnClick in it.config || SemanticsProperties.Disabled in it.config }

    private fun isEnabled(text: String) = SemanticsProperties.Disabled !in button(text).config

    private fun press(text: String) {
        waitUntil("\"$text\" can be pressed") { shows(text) && isEnabled(text) }
        button(text).config[SemanticsActions.OnClick].action!!()
    }

    private fun type(text: String) = viewModel.draftOf(1).field.setTextAndPlaceCursorAtEnd(text)
    private fun typed() = viewModel.draftOf(1).field.text.toString()
    private fun comments() = (viewModel.comments.value as CommentList.Loaded).comments

    private fun focusInput() {
        input().config[SemanticsActions.RequestFocus].action!!()
        settle()
    }

    private fun back() {
        (dialog as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        waitUntil("the sheet is closed") { viewModel.song.value == null && dialog?.isShowing == false }
    }

    private fun keyboard(height: Int) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
            .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
            .build()
        ViewCompat.dispatchApplyWindowInsets(decor(), insets)
        settle()
    }

    private fun assertInputAbove(limit: Int) {
        assertTrue("${top(input())}..${bottom(input())} above $limit", bottom(input()) <= limit)
        assertTrue("as high as a line", input().size.height > dp(40))
        assertTrue(top(input()) > 0)
        assertTrue("near the bottom", bottom(input()) > limit - dp(60))
    }

    private fun assertPulledUp() = assertTrue("pulled up", top(find("A song")) in 0f..height() * 0.2f)

    // One test for both, for the reason above.
    @Test
    fun theInputStaysInSight() {
        runBlocking { db.songDao().upsert(listOf(song)) }
        show()
        upright()
        anEditIsTakenUpAgain()
        RuntimeEnvironment.setQualifiers("w891dp-h411dp-land")
        show()
        sideways()
    }

    private fun upright() {
        val height = height()
        waitFor(nothing)
        assertTrue("half open", top(find("A song")) > height * 0.45f)
        assertInputAbove(height)

        // Writing pulls it up, and the keyboard pushes the input, not the title.
        focusInput()
        assertPulledUp()
        assertInputAbove(height)
        keyboard(900)
        assertInputAbove(height - 900)
        assertPulledUp()

        type("Mine")
        press("Post")
        waitFor("Mine")
        assertTrue(shows("Me"))
        assertFalse(shows(nothing))
        keyboard(0)

        // From its full height it closes at once, not by way of half.
        back()
        open()
        waitFor("Mine")
        assertTrue("half open", top(find("A song")) > height * 0.45f)
        back()
    }

    private fun anEditIsTakenUpAgain() {
        type("half")
        open()
        viewModel.draftOf(1).edit(comments().single())
        settle()
        back()
        // The input has the focus from the start.
        open()
        waitFor("Editing a comment")
        assertPulledUp()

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
        back()
    }

    private fun sideways() {
        val height = height()
        assertTrue("a low window", height < 1_200)
        assertTrue("as high as it gets", top(find("A song")) < height * 0.35f)
        assertInputAbove(height)
        focusInput()
        val keyboard = height * 6 / 10
        keyboard(keyboard)
        assertInputAbove(height - keyboard)

        // There is hardly any list left, but what was deleted can be brought back.
        viewModel.delete(comments().single())
        waitFor("1 comment deleted")
        settle()
        val undo = button("Undo")
        assertTrue("high enough to tap: ${undo.size.height}", undo.size.height >= dp(48))
        assertTrue("in the sheet", top(undo) > 0)
        assertTrue("${bottom(undo)} above the input's ${top(input())}", bottom(undo) <= top(input()))
        assertInputAbove(height - keyboard)
        press("Undo")
        waitUntil("it is back") { comments().map { it.text } == listOf("MINE") }
        waitUntil("the message is gone") { !shows("Undo") }

        type("one\ntwo\nthree\nfour")
        settle()
        assertInputAbove(height - keyboard)
        back()
        assertEquals("one\ntwo\nthree\nfour", typed())
    }
}
