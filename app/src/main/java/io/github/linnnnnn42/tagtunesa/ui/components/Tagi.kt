package io.github.linnnnnn42.tagtunesa.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.linnnnnn42.tagtunesa.R
import io.github.linnnnnn42.tagtunesa.data.TagiShape
import io.github.linnnnnn42.tagtunesa.data.TagiStyle
import kotlinx.coroutines.delay
import kotlin.random.Random

/** What Tagi, the AI helper's mascot, is feeling. Each mood has its own face and motion. */
enum class TagiMood {
    /** Waiting around; blinks now and then. */
    Idle,

    /** Working on a request; bobs and looks around. */
    Thinking,

    /** Something went well; hops. */
    Happy,

    /** Something went wrong; shakes. */
    Oops,

    /** Nothing to show. */
    Puzzled,

    /** Can't work yet (no API key); dozes. */
    Sleepy,
}

/** The look the user picked for Tagi in the settings. */
val LocalTagiStyle = compositionLocalOf { TagiStyle() }

/**
 * Tagi: a sideways tag in the theme's primary color, point to the right with a punched hole
 * near the tip, and a face. [size] is the height; it is a bit over twice as wide. Its mood is
 * only decoration: put the meaning in the text next to it.
 *
 * Design rule: only one Tagi is on screen at a time. A pane has one spot for it, and that Tagi
 * changes its mood rather than a second one showing up; other places use plain icons. The look
 * picker in the settings is the exception.
 */
@Composable
fun Tagi(mood: TagiMood, modifier: Modifier = Modifier, size: Dp = 40.dp, style: TagiStyle? = null) {
    // Without a fixed [style] Tagi shows the user's choice.
    val look = style ?: LocalTagiStyle.current
    when (look.shape) {
        TagiShape.Pixel -> PixelTagi(mood, look.motion, modifier, size)
        TagiShape.Kaomoji -> KaomojiTagi(mood, look.motion, modifier, size)
    }
}

/**
 * A playful verb ("Tasting…") that changes every few seconds while it is shown, like a spinner
 * label. Picks a different one each time.
 */
@Composable
fun rememberSpinnerVerb(): String {
    val verbs = stringArrayResource(R.array.tagi_spinner_verbs)
    var index by remember(verbs) { mutableIntStateOf(Random.nextInt(verbs.size)) }
    LaunchedEffect(verbs) {
        while (true) {
            delay(2_800)
            if (verbs.size > 1) {
                var next = index
                while (next == index) next = Random.nextInt(verbs.size)
                index = next
            }
        }
    }
    return verbs[index]
}

/** Tagi with a line of text beside it. */
@Composable
fun TagiStatus(mood: TagiMood, text: String, modifier: Modifier = Modifier, size: Dp = 28.dp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tagi(mood, size = size)
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (mood == TagiMood.Oops) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
