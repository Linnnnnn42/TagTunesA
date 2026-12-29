package io.github.linnnnnn42.tagtunesa.ui.player

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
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

/** That the row over the comments has room for all that is on it, whatever the width, the font and the language. */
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

    private var case by mutableStateOf(Case(360, 1f, platforms = listOf("P")))
    private lateinit var activity: ComponentActivity

    private fun show() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            TagTunesTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, case.font)) {
                    key(case) { Box(Modifier.width(case.width.dp)) { Heading(case.song, shown(case), {}, {}) } }
                }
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

    @Test
    fun `numbers are short in the way of the language`() {
        assertEquals("999", shortNumber(999, Locale.ENGLISH))
        assertEquals("12K", shortNumber(12_345, Locale.ENGLISH))
        assertEquals("1.2万", shortNumber(12_345, Locale.SIMPLIFIED_CHINESE))
    }
}
