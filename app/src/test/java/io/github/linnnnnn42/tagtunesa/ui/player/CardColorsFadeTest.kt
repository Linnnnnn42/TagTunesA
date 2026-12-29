package io.github.linnnnnn42.tagtunesa.ui.player

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.domain.PlayerColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** That the cards' colors go straight from one song's to the next one's. */
@RunWith(AndroidJUnit4::class)
// The same sandbox as CommentsHeadingTest, which holds the frames back too.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    qualifiers = "w900dp-h891dp-420dpi",
    instrumentedPackages = ["io.github.linnnnnn42.tagtunesa.commentsheading"],
)
class CardColorsFadeTest {
    init {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private data class Cover(val background: Color, val title: Color) {
        val colors = PlayerColors(background.toArgb(), title.toArgb(), title.toArgb())
        val cards = PlayerPalette(background, title, title).cards()
    }

    private var cover by mutableStateOf(Cover(Color(0xFF16161A), Color.White))
    private val seen = mutableListOf<Pair<PlayerPalette, CardColors>>()

    private fun frames(count: Int) = repeat(count) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }

    @Test
    fun `they never turn back on the way`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            val palette = animatedPlayerPalette(cover.colors, Color.Gray)
            val cards = animatedCardColors(palette)
            SideEffect { seen += palette to cards }
        }
        frames(4)
        val dark = cover
        val light = Cover(Color(0xFFF8F6F2), Color(0xFF0B1E5B))
        val orange = Cover(Color(0xFFE07A1F), Color.Black)
        for (next in listOf(light, dark, orange, light, orange, dark)) {
            val last = cover
            seen.clear()
            cover = next
            frames(60)
            assertTrue("it fades: ${seen.size}", seen.size > 20)
            assertEquals("the player is there", next.background.toArgb(), seen.last().first.background.toArgb())
            assertEquals("and so are the cards", next.cards, seen.last().second)
            for ((what, color) in listOf<Pair<String, (CardColors) -> Color>>("card" to { it.container }, "text" to { it.content }, "secondary text" to { it.muted })) {
                val way = seen.map { color(it.second).luminance() }
                val steps = way.zipWithNext { a, b -> b - a }
                assertTrue("$what from $last to $next: $way", steps.all { it >= -0.001f } || steps.all { it <= 0.001f })
            }
        }
    }
}
