package io.github.linnnnnn42.tagtunesa.ui.screens

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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

/** The text chart's ground: rice paper, with the chart's frame in [safe] once that is known. */
internal fun textGround(dark: Boolean, density: Float, safe: Rect?): DrawScope.() -> Unit {
    val palette = XiaohanPalette.of(dark)
    val texture = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) PaperTexture(palette, density).brush else null
    return {
        drawXiaohanGround(palette.paper, palette.paperEdge, texture)
        if (safe != null) drawXiaohanFrame(safe, palette)
    }
}

/** The plum chart's ground: silk. */
internal fun plumGround(dark: Boolean, density: Float): DrawScope.() -> Unit {
    val palette = PlumPalette.of(dark)
    val texture = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SilkTexture(palette, density).brush else null
    return { drawXiaohanGround(palette.silk, palette.silkEdge, texture) }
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

/**
 * The colours of the plum chart, painted in the fine-brush (工笔) manner on silk. The petals are
 * white (白粉) until they're coloured, then washed from the base (分染): rouge (胭脂) at the claw,
 * vermilion (朱砂) over the face, fading to pale at the edge; where a petal rolls over, its back
 * shows paler and cooler. The lines are hair-thin in light ink, a deep red on coloured petals.
 * Silk, ink and whites follow light and dark mode; the reds hardly change.
 */
internal class PlumPalette(
    val silk: Color,
    val silkEdge: Color,
    val thread: Color,
    /** The branch: its outlines, its bark strokes, and its washes from old wood to green shoots. */
    val line: Color,
    val barkLine: Color,
    val bark: Color,
    val barkShade: Color,
    /** Where a dry brush skipped on the bark. */
    val bare: Color,
    val shoot: Color,
    val moss: Color,
    /** White petals: the face, its wash at the base, veins, the rim's shade, the rim, the line. */
    val white: Color,
    val whiteBase: Color,
    val whiteVein: Color,
    val whiteShade: Color,
    val whiteRim: Color,
    val whiteRimEdge: Color,
    val whiteLine: Color,
    /** Coloured petals: the edge, the face, the base, then as for the white ones. */
    val redTip: Color,
    val red: Color,
    val redBase: Color,
    val redVein: Color,
    val redShade: Color,
    val redRim: Color,
    val redRimEdge: Color,
    val redLine: Color,
    /** Buds: the blush from their base, and the sepals. */
    val budBlush: Color,
    val sepal: Color,
    /** The shade under the inner petals. */
    val under: Color,
    /** The pale green heart, the filaments (on white petals, on red) and the yellow anthers. */
    val heart: Color,
    val whiteFilament: Color,
    val redFilament: Color,
    val anther: Color,
    val antherDeep: Color,
) {
    companion object {
        val Light = PlumPalette(
            silk = Color(0xFFEFE5CF),
            silkEdge = Color(0xFFDFD0B3),
            thread = Color(0xFFCDBB98),
            line = Color(0xD93A2F28),
            barkLine = Color(0xFF3A2F28),
            bark = Color(0xFF8C7660),
            barkShade = Color(0xFF5B4A3C),
            bare = Color(0x80EFE5CF),
            shoot = Color(0xFF93985C),
            moss = Color(0xD95A8A68),
            white = Color(0xFFFDFAF3),
            whiteBase = Color(0xFFC9CBA6),
            whiteVein = Color(0x339A8F78),
            whiteShade = Color(0x0CB59C8E),
            whiteRim = Color(0xFFF6F1EA),
            whiteRimEdge = Color(0x66CFC3BC),
            whiteLine = Color(0xB3776A5E),
            redTip = Color(0xFFF3B5A2),
            red = Color(0xFFC9402E),
            redBase = Color(0xFF9A1F36),
            redVein = Color(0x3D8A1B2C),
            redShade = Color(0x0D8E1230),
            redRim = Color(0xFFF6CDC2),
            redRimEdge = Color(0x99D9786C),
            redLine = Color(0xC08E2430),
            budBlush = Color(0xFFDC7F74),
            sepal = Color(0xFF85503F),
            under = Color(0x067A4A40),
            heart = Color(0xFFC3CB8C),
            whiteFilament = Color(0xB39A9468),
            redFilament = Color(0xD9F7DDB4),
            anther = Color(0xFFE2A72A),
            antherDeep = Color(0xFFC07E16),
        )
        val Dark = PlumPalette(
            silk = Color(0xFF25211D),
            silkEdge = Color(0xFF1A1714),
            thread = Color(0xFF332D27),
            line = Color(0x99B8A893),
            barkLine = Color(0xFF231B16),
            bark = Color(0xFF6E5D4D),
            barkShade = Color(0xFF4A3D33),
            bare = Color(0x66A8937C),
            shoot = Color(0xFF777A50),
            moss = Color(0xD95F8F6C),
            white = Color(0xFFC4BBAE),
            whiteBase = Color(0xFF7F7B60),
            whiteVein = Color(0x33524838),
            whiteShade = Color(0x0C5A463C),
            whiteRim = Color(0xFFCCC4BA),
            whiteRimEdge = Color(0x736E645C),
            whiteLine = Color(0xB3403429),
            redTip = Color(0xFFD08672),
            red = Color(0xFFC24432),
            redBase = Color(0xFF8A1D31),
            redVein = Color(0x3D6E1424),
            redShade = Color(0x0D5C0A20),
            redRim = Color(0xFFD9A294),
            redRimEdge = Color(0x99B2564B),
            redLine = Color(0xC0641525),
            budBlush = Color(0xFFB05A50),
            sepal = Color(0xFF70412F),
            under = Color(0x073A2620),
            heart = Color(0xFF9DA373),
            whiteFilament = Color(0xCC5E5936),
            redFilament = Color(0xD9F0D2A4),
            anther = Color(0xFFE8B23C),
            antherDeep = Color(0xFFC88A22),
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
private fun DrawScope.drawXiaohanGround(base: Color, edge: Color, texture: Brush?) {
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
