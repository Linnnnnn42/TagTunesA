package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.max

/**
 * The colours of the nine-nines winter charts. The paper and the ink follow light and dark mode
 * (in dark mode the paper is a dim warm grey, never a glaring white sheet, and the ink is light);
 * the colour that fills the petals and strokes is a traditional vermilion (朱砂) in both.
 */
internal class XiaohanPalette(
    /** The paper in the middle of the page, and toward its edges. */
    val paper: Color,
    val paperEdge: Color,
    /** The fibres of the paper's texture, where it has one. */
    val fibre: Color,
    /** Ink: the branch, outlines, stamens. */
    val ink: Color,
    /** Unfilled petals and strokes: a little paler than the paper, like untouched white plum. */
    val blank: Color,
    /** The filling colour, its watery light tone and its deep tone (edges, outlines). */
    val vermilion: Color,
    val vermilionLight: Color,
    val vermilionDeep: Color,
) {
    companion object {
        val Light = XiaohanPalette(
            paper = Color(0xFFF4EDE0),
            paperEdge = Color(0xFFE7DCC8),
            fibre = Color(0xFFD9CBB2),
            ink = Color(0xFF2A2420),
            blank = Color(0xFFF9F5EC),
            vermilion = Color(0xFFC43A2A),
            vermilionLight = Color(0xFFE48A72),
            vermilionDeep = Color(0xFF8C1F1A),
        )
        val Dark = XiaohanPalette(
            paper = Color(0xFF221F1C),
            paperEdge = Color(0xFF181614),
            fibre = Color(0xFF2E2A26),
            ink = Color(0xFFD9CFC0),
            blank = Color(0xFF2B2824),
            vermilion = Color(0xFFCC4632),
            vermilionLight = Color(0xFFB04A3A),
            vermilionDeep = Color(0xFFE88A72),
        )

        fun of(dark: Boolean) = if (dark) Dark else Light
    }
}

/**
 * Rice paper's texture, drawn by an AGSL shader on Android 13 and later: long faint fibres over a
 * fine grain, fixed (the same at every frame), so a page looks the same each time. Below 13
 * there's no texture; the paper is a plain wash, darker toward the edges.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class PaperTexture(palette: XiaohanPalette, density: Float) {
    private val shader = RuntimeShader(PAPER_AGSL).apply {
        setColorUniform("fibre", palette.fibre.toArgb())
        setFloatUniform("density", density)
    }
    val brush: Brush = ShaderBrush(shader)

    private companion object {
        // Value noise from a fixed hash. Fibres are noise stretched along a direction that
        // itself wanders slowly across the sheet, cut to thin streaks, so they curve; under them
        // a fine grain and a faint cloudiness. All of it only tints the paper slightly.
        const val PAPER_AGSL = """
            layout(color) uniform half4 fibre;
            uniform float density;

            float hash(float2 p) {
                float3 q = fract(float3(p.xyx) * 0.1031);
                q += dot(q, q.yzx + 33.33);
                return fract((q.x + q.y) * q.z);
            }
            float noise(float2 p) {
                float2 i = floor(p);
                float2 f = fract(p);
                float2 u = f * f * (3.0 - 2.0 * f);
                return mix(mix(hash(i), hash(i + float2(1, 0)), u.x),
                           mix(hash(i + float2(0, 1)), hash(i + float2(1, 1)), u.x), u.y);
            }
            float fibres(float2 p, float seed) {
                float angle = noise(p * 0.004 + seed) * 6.2832;
                float c = cos(angle);
                float s = sin(angle);
                float2 q = float2(c * p.x + s * p.y, -s * p.x + c * p.y);
                float n = noise(float2(q.x * 0.045, q.y * 1.4) + seed * 17.0);
                return smoothstep(0.84, 0.97, n) * noise(q * 0.02 + seed);
            }
            half4 main(float2 xy) {
                float2 p = xy / density;
                float f = max(fibres(p, 0.0), fibres(p + 113.0, 5.0));
                float grain = noise(p * 1.7) - 0.5;
                float cloud = noise(p * 0.012) * 0.6 + noise(p * 0.05) * 0.4;
                float a = f * 0.5 + grain * 0.12 + (cloud - 0.5) * 0.35;
                return fibre * half(clamp(a, 0.0, 1.0));
            }
        """
    }
}

/** The paper: a wash darker toward the edges, then the texture where there is one. */
internal fun DrawScope.drawXiaohanPaper(palette: XiaohanPalette, texture: Brush?) {
    drawRect(palette.paper)
    drawRect(
        Brush.radialGradient(
            0.55f to Color.Transparent,
            1f to palette.paperEdge,
            center = Offset(size.width / 2, size.height / 2),
            radius = max(size.width, size.height) * 0.72f,
        ),
    )
    if (texture != null) drawRect(texture)
}

/** A fixed pseudo-random number in 0..1 for [i] and [j]: the same every time. */
internal fun fixedNoise(i: Int, j: Int = 0): Float {
    var h = i * 374761393 + j * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return (h and 0xFFFFFF) / 16777216f
}

/** [a] to [b] by [t]. */
internal fun mix(a: Color, b: Color, t: Float): Color = lerp(a, b, t)
