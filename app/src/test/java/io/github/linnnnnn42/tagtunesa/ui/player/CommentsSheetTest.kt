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
import org.junit.Assert.assertNull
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
    private val viewModel = CommentsViewModel(CommentRepository(db), emptyFlow())
    private val song = Song(id = 1, uri = "content://1", title = "A song")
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
        viewModel.open(song)
        pass(1_000)
        dialog = ShadowDialog.getLatestDialog()
        pass(500)
    }

    /** Time passing, a frame at a time. The database works on threads of its own, so some of it is real. */
    private fun pass(ms: Long) = repeat((ms / 16).toInt()) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        Thread.sleep(1)
        composeRoot()?.measureAndLayoutForTest()
    }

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

    private fun press(text: String) {
        generateSequence(find(text)) { it.parent }.first { it.config.getOrNull(SemanticsActions.OnClick) != null }
            .config[SemanticsActions.OnClick].action!!()
        pass(800)
    }

    private fun focusInput() {
        input().config[SemanticsActions.RequestFocus].action!!()
        pass(1_000)
    }

    private fun back() {
        (dialog as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        pass(1_000)
    }

    private fun keyboard(height: Int) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
            .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
            .build()
        ViewCompat.dispatchApplyWindowInsets(decor(), insets)
        pass(1_000)
    }

    private fun assertInputAbove(limit: Int) {
        assertTrue("${top(input())}..${bottom(input())} above $limit", bottom(input()) <= limit)
        assertTrue("as high as a line", input().size.height > 40 * decor().resources.displayMetrics.density)
        assertTrue(top(input()) > 0)
        assertTrue("near the bottom", bottom(input()) > limit - 60 * decor().resources.displayMetrics.density)
    }

    // One test for both, for the reason above.
    @Test
    fun theInputStaysInSight() {
        runBlocking { db.songDao().upsert(listOf(song)) }
        show()
        upright()
        RuntimeEnvironment.setQualifiers("w891dp-h411dp-land")
        show()
        sideways()
    }

    private fun upright() {
        val height = height()
        assertTrue(shows("Nothing written on this song yet. Leave the first comment!"))
        assertTrue("half open", top(find("A song")) > height * 0.45f)
        assertInputAbove(height)

        // Writing pulls it up, and the keyboard pushes the input, not the title.
        focusInput()
        assertTrue("pulled up", top(find("A song")) < height * 0.2f)
        assertInputAbove(height)
        keyboard(900)
        assertInputAbove(height - 900)
        assertTrue(top(find("A song")) in 0f..height * 0.2f)

        viewModel.draftOf(1).field.setTextAndPlaceCursorAtEnd("Mine")
        pass(100)
        press("Post")
        assertTrue(shows("Mine") && shows("Me"))
        assertFalse(shows("Nothing written on this song yet. Leave the first comment!"))
        keyboard(0)

        // From its full height it closes at once, not by way of half.
        back()
        assertNull(viewModel.song.value)

        open()
        assertTrue(shows("Mine"))
        assertTrue(top(find("A song")) > height * 0.45f)
        back()
        assertNull(viewModel.song.value)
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
        viewModel.draftOf(1).field.setTextAndPlaceCursorAtEnd("one\ntwo\nthree\nfour")
        pass(300)
        assertInputAbove(height - keyboard)
        back()
        assertNull(viewModel.song.value)
        assertEquals("one\ntwo\nthree\nfour", viewModel.draftOf(1).field.text.toString())
    }
}
