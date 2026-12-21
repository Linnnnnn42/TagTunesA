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
 * The colours of the text winter chart. The paper and the ink follow light and dark mode (in dark
 * mode the paper is a dim warm grey, never a glaring white sheet, and the ink is light); the
 * strokes fill with a traditional vermilion (朱砂) in both.
 */
internal class XiaohanPalette(
    /** The paper in the middle of the page, and toward its edges. */
    val paper: Color,
    val paperEdge: Color,
    /** The fibres of the paper's texture, where it has one. */
    val fibre: Color,
    /** Ink: the outlines and the frame. */
    val ink: Color,
    /** The filling colour. */
    val vermilion: Color,
) {
    companion object {
        val Light = XiaohanPalette(
            paper = Color(0xFFF4EDE0),
            paperEdge = Color(0xFFE7DCC8),
            fibre = Color(0xFFD9CBB2),
            ink = Color(0xFF2A2420),
            vermilion = Color(0xFFC9402E),
        )
        val Dark = XiaohanPalette(
            paper = Color(0xFF221F1C),
            paperEdge = Color(0xFF181614),
            fibre = Color(0xFF2E2A26),
            ink = Color(0xFFD9CFC0),
            vermilion = Color(0xFFD04E39),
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
internal fun DrawScope.drawXiaohanPaper(palette: XiaohanPalette, texture: Brush?) =
    drawXiaohanGround(palette.paper, palette.paperEdge, texture)

/** A fixed pseudo-random number in 0..1 for [i] and [j]: the same every time. */
internal fun fixedNoise(i: Int, j: Int = 0): Float {
    var h = i * 374761393 + j * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return (h and 0xFFFFFF) / 16777216f
}

/** [a] to [b] by [t]. */
internal fun mix(a: Color, b: Color, t: Float): Color = lerp(a, b, t)

/**
 * The colours of the plum chart, painted in the fine-brush (工笔) manner on silk: outlines in thin
 * even lines, the bark washed in ochre ink (赭墨) with malachite moss dots (石绿), and petals in
 * white (白粉) until they're coloured, the colour deepest at the base (分染 from the base), their
 * curled rims a shade deeper. Silk and lines follow light and dark mode; the reds don't.
 */
internal class PlumPalette(
    val silk: Color,
    val silkEdge: Color,
    val thread: Color,
    /** The outlines of the branch and white petals. */
    val line: Color,
    val bark: Color,
    val barkShade: Color,
    val barkLight: Color,
    /** Young shoots, still green under the ochre. */
    val shoot: Color,
    val moss: Color,
    /** Uncoloured petals: their faces and their curled rims. */
    val blank: Color,
    val blankRim: Color,
    /** Coloured petals: deep at the base, vermilion, light toward the tip; the rims; the lines. */
    val petalBase: Color,
    val petal: Color,
    val petalTip: Color,
    val petalRim: Color,
    val petalLine: Color,
    /** The pale green heart, the filaments and the yellow anthers. */
    val heart: Color,
    val filament: Color,
    val anther: Color,
) {
    companion object {
        val Light = PlumPalette(
            silk = Color(0xFFEFE5CF),
            silkEdge = Color(0xFFDFD0B3),
            thread = Color(0xFFCDBB98),
            line = Color(0xFF3A2F28),
            bark = Color(0xFF8C7660),
            barkShade = Color(0xFF5B4A3C),
            barkLight = Color(0xFFB9A389),
            shoot = Color(0xFF8E8C5A),
            moss = Color(0xFF5E8E6B),
            blank = Color(0xFFFBF8F1),
            blankRim = Color(0xFFE8E0D2),
            petalBase = Color(0xFFA0263A),
            petal = Color(0xFFC9402E),
            petalTip = Color(0xFFE5826A),
            petalRim = Color(0xFF8A2330),
            petalLine = Color(0xFF74202A),
            heart = Color(0xFFBAC48C),
            filament = Color(0xFF6E5E50),
            anther = Color(0xFFD8981C),
        )
        val Dark = PlumPalette(
            silk = Color(0xFF25211D),
            silkEdge = Color(0xFF1A1714),
            thread = Color(0xFF332D27),
            line = Color(0xFFD6CBBB),
            bark = Color(0xFF6E5D4D),
            barkShade = Color(0xFF4A3D33),
            barkLight = Color(0xFF907D69),
            shoot = Color(0xFF777A50),
            moss = Color(0xFF6C9F7A),
            blank = Color(0xFF34302B),
            blankRim = Color(0xFF2A2622),
            petalBase = Color(0xFFA42E3C),
            petal = Color(0xFFD04E39),
            petalTip = Color(0xFFE6866C),
            petalRim = Color(0xFF8E2A31),
            petalLine = Color(0xFFF2B4A2),
            heart = Color(0xFF8D9A63),
            filament = Color(0xFFBDB2A2),
            anther = Color(0xFFE4AE3A),
        )

        fun of(dark: Boolean) = if (dark) Dark else Light
    }
}

/**
 * Silk's texture (绢), drawn by an AGSL shader on Android 13 and later: a fine plain weave with
 * the odd thicker thread and a faint cloudiness, fixed, so a page looks the same each time.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class SilkTexture(palette: PlumPalette, density: Float) {
    private val shader = RuntimeShader(SILK_AGSL).apply {
        setColorUniform("thread", palette.thread.toArgb())
        setFloatUniform("density", density)
    }
    val brush: Brush = ShaderBrush(shader)

    private companion object {
        const val SILK_AGSL = """
            layout(color) uniform half4 thread;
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
            half4 main(float2 xy) {
                float2 p = xy / density;
                // Warp and weft, each thread a little uneven.
                float warp = sin(p.x * 2.4 + noise(float2(p.x * 0.4, p.y * 0.05)) * 2.5) * 0.5 + 0.5;
                float weft = sin(p.y * 2.4 + noise(float2(p.x * 0.05, p.y * 0.4)) * 2.5) * 0.5 + 0.5;
                float weave = warp * weft;
                float slub = smoothstep(0.82, 0.97, noise(float2(p.x * 0.025, p.y * 1.1)))
                    + smoothstep(0.86, 0.98, noise(float2(p.x * 1.1, p.y * 0.025) + 40.0));
                float cloud = noise(p * 0.01) * 0.6 + noise(p * 0.04) * 0.4;
                float a = weave * 0.08 + slub * 0.16 + (cloud - 0.5) * 0.4;
                return thread * half(clamp(a, 0.0, 1.0));
            }
        """
    }
}

/** A ground of [base], darker toward the edges ([edge]), then the [texture] where there is one. */
internal fun DrawScope.drawXiaohanGround(base: Color, edge: Color, texture: Brush?) {
    drawRect(base)
    drawRect(
        Brush.radialGradient(
            0.55f to Color.Transparent,
            1f to edge,
            center = Offset(size.width / 2, size.height / 2),
            radius = max(size.width, size.height) * 0.72f,
        ),
    )
    if (texture != null) drawRect(texture)
}
