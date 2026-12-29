package io.github.linnnnnn42.tagtunesa.ui.player

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.plugins.PlatformComment
import io.github.linnnnnn42.tagtunesa.ui.theme.TagTunesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.Locale
import kotlin.math.abs

/** That the row over the comments and the comments have room for all that is in them, whatever the width, the font and the language. */
@RunWith(AndroidJUnit4::class)
// Text is as wide as on a phone, not a pixel for each character.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A sandbox of its own, as CommentsPageTest has.
@Config(
    application = Application::class,
    qualifiers = "w900dp-h891dp-420dpi",
    instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.commentsheading"],
)
class CommentsHeadingTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private val long = "A platform with a name that is far too long"

    private data class Case(val width: Int, val font: Float, val song: String? = null, val platforms: List<String>)

    /** A comment by [user]. */
    private data class Row(val width: Int, val font: Float, val user: String = "某人")

    private var case by mutableStateOf(Case(360, 1f, platforms = listOf("P")))
    private lateinit var activity: ComponentActivity

    private var row by mutableStateOf(Row(360, 1f))

    private fun show(content: @Composable () -> Unit = { key(case) { Box(Modifier.width(case.width.dp)) { Heading(case.song, shown(case), {}) } } }) {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, case.font), content = content)
            }
        }
    }

    private fun shown(case: Case): PlatformComments {
        val platforms = case.platforms.map { CommentPlatform(it, it) }
        return PlatformComments(platforms, platforms.firstOrNull(), 1, emptyList(), PlatformComments.Progress.End)
    }

    private fun frames() = repeat(4) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        root().measureAndLayoutForTest()
    }

    private fun root(): ViewRootForTest {
        fun find(view: View): ViewRootForTest? = view as? ViewRootForTest
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return checkNotNull(find(activity.findViewById(android.R.id.content)))
    }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return all(root().semanticsOwner.unmergedRootSemanticsNode)
    }

    private fun dp(dp: Float) = dp * activity.resources.displayMetrics.density
    private fun left(node: SemanticsNode) = node.positionInRoot.x
    private fun right(node: SemanticsNode) = node.positionInRoot.x + node.size.width
    private fun top(node: SemanticsNode) = node.positionInRoot.y
    private fun bottom(node: SemanticsNode) = node.positionInRoot.y + node.size.height

    /** Checks that it fits, and gives how many rows it takes. */
    private fun rows(case: Case): Int {
        this.case = case
        frames()
        val title = nodes().single { SemanticsProperties.Heading in it.config }
        val name = nodes().singleOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription) != null }
        assertEquals("$case", case.platforms.isNotEmpty(), name != null)
        val text = mutableListOf<TextLayoutResult>().also { title.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
        if (case.song == null) assertEquals("$case: the title is on one line", 1, text.lineCount)
        for (line in 0 until text.lineCount - 1) {
            val end = text.getLineEnd(line)
            assertTrue("$case: no word is broken", !text.layoutInput.text[end - 1].isLetter() || !text.layoutInput.text[end].isLowerCase())
        }
        for (part in listOfNotNull(title, name)) assertTrue("$case: ${left(part)}..${right(part)}", left(part) >= 0 && right(part) <= dp(case.width + 0.5f))
        if (name == null) return 1
        assertTrue("$case: something of the name", name.size.width >= dp(if (case.platforms[0].length > 1) 48f else 4f))
        assertEquals("$case: at the end", dp(case.width.toFloat()), right(name), 1f)
        if (right(title) <= left(name)) return 1
        assertTrue("$case: under it", top(name) >= bottom(title) - 1)
        return 2
    }

    private fun checkAll() {
        // Upright on a narrow and a usual phone, and half of one on its side.
        for (width in listOf(312, 363, 390)) for (font in listOf(1f, 1.3f, 2f)) {
            for (platforms in listOf(listOf("P"), listOf(long), listOf("P", long), listOf(long, "P"), listOf("某某音乐", "P"))) {
                for (song in listOf(null, "A song with a rather long title by somebody", "很长很长很长很长很长很长很长很长的歌名")) {
                    val rows = rows(Case(width, font, song, platforms))
                    if (font == 1f) assertEquals("$width $platforms $song: on one row", 1, rows)
                }
            }
            assertEquals(1, rows(Case(width, font, platforms = emptyList())))
        }
    }

    @Test
    fun `everything fits`() {
        show()
        checkAll()
        RuntimeEnvironment.setQualifiers("+zh-rCN")
        show()
        assertEquals("评论", activity.getString(R.string.comments_title))
        checkAll()
    }

    @Composable
    private fun Comment(row: Row) {
        // As on the page: away from the edges, and as high as it likes.
        Box(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).padding(horizontal = 24.dp).width(row.width.dp)) {
            val reply = PlatformComment(row.user, text, null, 12_345, 1_700_000_000_000, null, emptyList())
            CommentCard(reply.copy(replies = listOf(reply, reply, reply)), PlayerPalette(Color.DarkGray, Color.White, Color.LightGray).cards())
        }
    }

    /** Longer than what is shown of it at first, on lines as wide as there is room for. */
    private val text = "字".repeat(600)

    private fun texts(isIt: (String) -> Boolean) = nodes().filter { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { isIt(it.text) } == true }

    /** Checks a comment, and gives where its text begins, from the top. */
    private fun textTop(row: Row): Float {
        this.row = row
        case = case.copy(font = row.font)
        frames()
        // On a card, and the replies on a block in it.
        fun inset(i: Int) = dp(if (i > 0) 16f + 12f else 16f)
        fun start(i: Int) = dp(24f) + inset(i)
        fun end(i: Int) = dp(24f + row.width) - inset(i)
        val bodies = texts { it == text }
        assertEquals("$row", 3, bodies.size)
        for ((i, body) in bodies.withIndex()) {
            assertEquals("$row: from the start", start(i), left(body), 1.5f)
            assertTrue("$row: to the end, ${right(body)} of ${end(i)}", right(body) <= end(i) + 1.5f && right(body) > end(i) - dp(16.5f * row.font))
        }
        val folds = texts { it == "展开" }
        assertEquals("$row", bodies.size, folds.size)
        val replies = texts { it == "展开 1 条回复" }
        assertEquals("$row", 1, replies.size)
        for (label in folds + replies) {
            val button = checkNotNull(label.parent)
            assertTrue("$row: ${left(button)}", bodies.any { abs(left(it) - left(button)) <= 1 })
            assertTrue("$row: around it", left(label) - left(button) >= dp(12f) - 1)
            assertEquals("$row: as much on both sides", left(label) - left(button), right(button) - right(label), 1.5f)
            assertTrue("$row: ${button.touchBoundsInRoot}", button.touchBoundsInRoot.height >= dp(48f) - 1 && button.touchBoundsInRoot.width >= dp(58f) - 1)
        }
        // What is read of them, which isn't just the number.
        val likes = texts { "1.2万" in it && it != "1.2万" }
        val names = texts { it == row.user }
        val dates = texts { it.startsWith("2023年11月") }
        assertEquals("$row", listOf(3, 3, 3), listOf(likes.size, names.size, dates.size))
        for (i in names.indices) {
            val (like, name, date) = Triple(likes[i], names[i], dates[i])
            assertEquals("$row: at the end", end(i), right(like), 1.5f)
            assertTrue("$row: ${left(name)}..${right(name)} next to ${left(like)}", right(name) <= left(like) && name.size.width > dp(12f))
            assertEquals("$row: on the line", (top(name) + bottom(name)) / 2, (top(like) + bottom(like)) / 2, 1.5f)
            assertTrue("$row: under the name and over the text", top(date) >= bottom(name) - 1 && bottom(date) <= top(bodies[i]))
            assertTrue("$row: without the time", date.config[SemanticsProperties.Text].none { ':' in it.text })
        }
        return top(bodies[0])
    }

    @Test
    fun `a comment is as wide as there is room for`() {
        RuntimeEnvironment.setQualifiers("+zh-rCN")
        show { key(row) { Comment(row) } }
        for (width in listOf(312, 363)) for (font in listOf(1f, 1.3f, 2f)) {
            val short = textTop(Row(width, font))
            val long = textTop(Row(width, font, "很长的名字".repeat(12)))
            assertEquals("a long name stays on its line", short, long, 1f)
        }
    }

    @Test
    fun `numbers are short in the way of the language`() {
        assertEquals("999", shortNumber(999, Locale.ENGLISH))
        assertEquals("12K", shortNumber(12_345, Locale.ENGLISH))
        assertEquals("1.2万", shortNumber(12_345, Locale.SIMPLIFIED_CHINESE))
    }
}
