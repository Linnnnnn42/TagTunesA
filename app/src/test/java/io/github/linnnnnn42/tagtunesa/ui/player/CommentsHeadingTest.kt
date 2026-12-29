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
import io.github.linnnnnn42.tagtunesa.data.db.SongComment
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

    private data class Case(val width: Int, val font: Float, val song: String? = null, val platforms: List<String>, val hasPart: Boolean = true)

    /** A comment of the user, or one of a platform by [user]. */
    private data class Row(val width: Int, val font: Float, val user: String? = null)

    private var case by mutableStateOf(Case(360, 1f, platforms = listOf("P")))
    private lateinit var activity: ComponentActivity

    private var row by mutableStateOf(Row(360, 1f))

    private fun show(content: @Composable () -> Unit = { key(case) { Box(Modifier.width(case.width.dp)) { Heading(case.song, shown(case), {}, {}) } } }) {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, case.font), content = content)
            }
        }
    }

    private fun shown(case: Case): ShownComments {
        val platforms = case.platforms.map { CommentPlatform(it, it) }
        val comments = if (case.hasPart) listOf(KeyedComment("1", PlatformComment("", "x", null, null, null, null, emptyList()))) else emptyList()
        return ShownComments(platform = PlatformComments(platforms, platforms.firstOrNull(), 1, comments, PlatformComments.Progress.End))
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
        val switch = nodes().singleOrNull { SemanticsProperties.ToggleableState in it.config }
        val name = nodes().singleOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription) != null }
        assertEquals("$case", case.hasPart, switch != null)
        assertEquals("$case", case.platforms.isNotEmpty(), name != null)
        val text = mutableListOf<TextLayoutResult>().also { title.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
        if (case.song == null) assertEquals("$case: the title is on one line", 1, text.lineCount)
        for (line in 0 until text.lineCount - 1) {
            val end = text.getLineEnd(line)
            assertTrue("$case: no word is broken", !text.layoutInput.text[end - 1].isLetter() || !text.layoutInput.text[end].isLowerCase())
        }
        if (switch != null) {
            val label = mutableListOf<TextLayoutResult>()
            val texts = generateSequence(listOf(switch)) { all -> all.flatMap { it.children }.ifEmpty { null } }.flatten()
            texts.firstNotNullOf { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) }.action!!(label)
            assertTrue("$case: the switch is whole", !label.single().isLineEllipsized(0))
        }
        val ends = listOfNotNull(switch, name)
        for (part in ends + title) assertTrue("$case: ${left(part)}..${right(part)}", left(part) >= 0 && right(part) <= dp(case.width + 0.5f))
        for ((a, b) in ends.zipWithNext()) assertTrue("$case: next to each other", right(a) <= left(b))
        if (name != null) assertTrue("$case: something of the name", name.size.width >= dp(if (case.platforms[0].length > 1) 48f else 4f))
        if (ends.isEmpty()) return 1
        assertEquals("$case: at the end", dp(case.width.toFloat()), right(ends.last()), 1f)
        if (right(title) <= left(ends[0])) return 1
        assertTrue("$case: under it", ends.all { top(it) >= bottom(title) - 1 })
        return 2
    }

    private fun checkAll() {
        // Upright on a narrow and a usual phone, and half of one on its side.
        for (width in listOf(312, 363, 390)) for (font in listOf(1f, 1.3f, 2f)) {
            for (platforms in listOf(listOf("P"), listOf(long), listOf("P", long), listOf(long, "P"), listOf("某某音乐", "P"))) {
                for (song in listOf(null, "A song with a rather long title by somebody", "很长很长很长很长很长很长很长很长的歌名")) {
                    val rows = rows(Case(width, font, song, platforms))
                    if (font == 1f) assertEquals("$width $platforms $song: on one row", 1, rows)
                    rows(Case(width, font, song, platforms, hasPart = false))
                }
            }
            rows(Case(width, font, platforms = emptyList()))
            assertEquals(1, rows(Case(width, font, platforms = emptyList(), hasPart = false)))
        }
    }

    @Test
    fun `everything fits`() {
        show()
        checkAll()
        RuntimeEnvironment.setQualifiers("+zh-rCN")
        show()
        assertEquals("只看我的", activity.getString(R.string.comments_only_mine))
        checkAll()
    }

    @Composable
    private fun Comment(row: Row) {
        // As on the page: away from the edges, as the menu's button reaches over the end, and as high as it likes.
        Box(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).padding(horizontal = 24.dp).width(row.width.dp)) {
            if (row.user == null) {
                OwnComment(SongComment(1, 1, text, 1_700_000_000_000), {}, {}, menuOverhang = 12.dp)
            } else {
                val reply = PlatformComment(row.user, text, null, 12_345, 1_700_000_000_000, null, emptyList())
                PlatformCommentRow(reply.copy(replies = listOf(reply, reply, reply)))
            }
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
        val start = dp(24f)
        val end = dp(24f + row.width)
        val bodies = texts { it == text }
        assertEquals("$row", if (row.user == null) 1 else 3, bodies.size)
        for ((i, body) in bodies.withIndex()) {
            assertEquals("$row: from the start", start + (if (i > 0) dp(16f) else 0f), left(body), 1f)
            assertTrue("$row: to the end, ${right(body)} of $end", right(body) <= end + 1 && right(body) > end - dp(16.5f * row.font))
        }
        val folds = texts { it == "展开" }
        assertEquals("$row", bodies.size, folds.size)
        val replies = texts { it == "展开 1 条回复" }
        assertEquals("$row", if (row.user == null) 0 else 1, replies.size)
        for (label in folds + replies) {
            val button = checkNotNull(label.parent)
            assertTrue("$row: ${left(button)}", bodies.any { abs(left(it) - left(button)) <= 1 })
            assertTrue("$row: around it", left(label) - left(button) >= dp(12f) - 1)
            assertEquals("$row: as much on both sides", left(label) - left(button), right(button) - right(label), 1.5f)
            assertTrue("$row: ${button.touchBoundsInRoot}", button.touchBoundsInRoot.height >= dp(48f) - 1 && button.touchBoundsInRoot.width >= dp(58f) - 1)
        }
        if (row.user == null) {
            val icon = nodes().single { it.config.getOrNull(SemanticsProperties.ContentDescription) != null }
            val touch = checkNotNull(icon.parent).touchBoundsInRoot
            assertEquals("$row: $touch", dp(48f), touch.width, 1f)
            assertEquals("$row: $touch", dp(48f), touch.height, 1f)
            assertEquals("$row: as far as it may", end + dp(12f), touch.right, 1f)
            assertTrue("$row: within the comment", touch.top >= -1)
            val me = texts { it == "我" }.single()
            assertEquals("$row: on the line", (top(me) + bottom(me)) / 2, (touch.top + touch.bottom) / 2, 1f)
        } else {
            val likes = nodes().filter { it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { said -> "1.2万" in said } == true }
            val names = texts { it == row.user }
            assertEquals("$row", listOf(3, 3), listOf(likes.size, names.size))
            for ((like, name) in likes.zip(names)) {
                assertEquals("$row: at the end", end, right(like), 1f)
                assertTrue("$row: ${left(name)}..${right(name)} next to ${left(like)}", right(name) <= left(like) && name.size.width > dp(12f))
                assertEquals("$row: on the line", (top(name) + bottom(name)) / 2, (top(like) + bottom(like)) / 2, 1.5f)
            }
        }
        return top(bodies[0])
    }

    @Test
    fun `a comment is as wide as there is room for`() {
        RuntimeEnvironment.setQualifiers("+zh-rCN")
        show { key(row) { Comment(row) } }
        for (width in listOf(312, 363)) for (font in listOf(1f, 1.3f, 2f)) {
            val own = textTop(Row(width, font))
            val other = textTop(Row(width, font, "某人"))
            // With the largest font the time is under any name that has likes beside it.
            if (font < 2f) assertEquals("$width $font: all alike", own, other, 1f)
            assertTrue("the time is under it", textTop(Row(width, font, "很长的名字".repeat(12))) > own)
        }
    }

    @Test
    fun `numbers are short in the way of the language`() {
        assertEquals("999", shortNumber(999, Locale.ENGLISH))
        assertEquals("12K", shortNumber(12_345, Locale.ENGLISH))
        assertEquals("1.2万", shortNumber(12_345, Locale.SIMPLIFIED_CHINESE))
    }
}
