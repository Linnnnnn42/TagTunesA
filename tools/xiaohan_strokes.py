# /// script
# dependencies = ["fonttools"]
# ///
"""The outlines and strokes of the text 九九消寒图 (nine-nines winter chart): 亭前垂柳珍重待春風, nine
characters of nine strokes each in their traditional forms, coloured in one stroke at a time.

The outlines are taken from the font here, not on the phone: some phones make the text of every
app bolder (a system font weight setting), and bolder outlines no longer fit the strokes.

A font only has whole-character outlines, so each stroke is given here by hand over the glyphs of
tools/tagi_xiaohan.otf (tools/xiaohan_font.py):
  - a mask, a polygon around the stroke's ink. The stroke is the glyph's outline inside it. Masks
    of crossing strokes overlap where they cross; elsewhere a mask holds only its own stroke.
  - a spine, the line the brush moves along, from where the stroke starts to where it ends. The
    colour soaks into the stroke along it.
Coordinates are in font units (1000 to the em) with y pointing down from the ascender line, so
(0, 0) is the top left of the character's em box and (1000, 1000) its bottom right; the baseline
is at y = 880. Strokes are listed in standard stroke order.

Writes the data to app/src/main/java/.../ui/screens/XiaohanStrokes.kt. With --sheet DIR it also
draws check sheets there: every stroke coloured on its own over its character, and each
character's strokes filled in order, with ink no stroke claims in magenta. Run from the repo root:
    uv run tools/xiaohan_strokes.py [--sheet DIR]
"""
import os
import struct
import sys
import zlib

from fontTools.pens.recordingPen import RecordingPen
from fontTools.ttLib import TTFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT = os.path.join(ROOT, "tools", "tagi_xiaohan.otf")
OUT = os.path.join(ROOT, "app", "src", "main", "java", "io", "github", "linnnnnn42", "tagtunesa",
                   "ui", "screens", "XiaohanStrokes.kt")
ASCENDER = 880  # The y of the em box's top in font units (y up), where the data's y = 0 is.

# Half the width of the brush that soaks a stroke along its spine, in font units, when a stroke
# doesn't give its own: wide enough to cover a stroke and its serif, narrow enough not to reach
# far into the stroke's own later segments at a corner.
BRUSH = 95


def S(mask, spine, brush=BRUSH):
    return {"mask": mask, "spine": spine, "brush": brush}


CHARACTERS = [
    ("亭", [
        S([(385, 15), (575, 15), (575, 165), (385, 165)], [(410, 40), (480, 100), (500, 150)], 80),
        S([(30, 160), (800, 160), (850, 85), (990, 175), (990, 215), (30, 215)], [(45, 186), (955, 186)]),
        S([(205, 215), (314, 215), (314, 500), (205, 500)], [(262, 232), (262, 478)]),
        S([(314, 212), (830, 212), (830, 495), (680, 495), (680, 300), (314, 300)],
          [(318, 283), (733, 283), (733, 468)]),
        S([(314, 395), (686, 395), (686, 445), (314, 445)], [(313, 416), (685, 416)], 60),
        S([(20, 440), (178, 440), (178, 700), (20, 700)], [(150, 455), (110, 560), (80, 650)], 80),
        S([(178, 495), (815, 495), (870, 445), (1000, 545), (830, 672), (722, 672), (722, 632),
           (660, 632), (660, 560), (178, 560)], [(180, 522), (895, 522), (770, 640)]),
        S([(180, 620), (722, 620), (722, 672), (180, 672)], [(195, 646), (720, 646)], 60),
        S([(440, 672), (570, 672), (570, 980), (260, 980), (260, 830), (440, 830)],
          [(505, 662), (505, 920), (285, 853)]),
    ]),
    ("前", [
        S([(225, 25), (435, 25), (435, 215), (225, 215)], [(255, 45), (330, 110), (365, 185)], 80),
        S([(630, 20), (820, 70), (615, 227), (545, 227)], [(720, 50), (585, 222)], 80),
        S([(25, 227), (797, 227), (855, 140), (1000, 235), (1000, 268), (25, 268)], [(40, 243), (955, 243)]),
        S([(105, 300), (211, 300), (211, 720), (200, 800), (175, 850), (140, 900), (85, 950), (55, 995),
           (15, 975), (105, 600)],
          [(167, 325), (165, 600), (48, 955)]),
        S([(211, 300), (530, 300), (530, 980), (260, 980), (260, 830), (371, 830), (371, 395),
           (211, 395)], [(213, 373), (418, 373), (415, 905), (285, 860)]),
        S([(211, 395), (371, 395), (371, 560), (211, 560)], [(212, 523), (370, 523)], 60),
        S([(209, 600), (371, 600), (371, 720), (209, 720)], [(210, 683), (370, 683)], 90),
        S([(560, 300), (700, 300), (700, 800), (560, 800)], [(617, 352), (617, 785)]),
        S([(745, 290), (930, 290), (930, 985), (610, 985), (610, 830), (745, 830)],
          [(825, 325), (825, 905), (640, 862)]),
    ]),
    # The traditional form, the middle horizontal broken by the centre vertical: nine strokes.
    ("垂", [
        S([(95, 145), (765, 22), (890, 140), (546, 160), (449, 169), (100, 195)],
          [(800, 75), (480, 150), (110, 175)], 80),
        S([(40, 280), (800, 280), (860, 200), (990, 300), (990, 330), (40, 330)], [(70, 301), (940, 301)]),
        S([(60, 478), (318, 478), (360, 415), (445, 505), (445, 525), (60, 525)], [(80, 501), (430, 501)]),
        S([(550, 478), (812, 478), (856, 415), (950, 505), (950, 525), (550, 525)], [(566, 501), (930, 501)]),
        S([(195, 330), (330, 330), (330, 690), (195, 690)], [(251, 343), (251, 665)]),
        S([(665, 330), (800, 330), (800, 680), (665, 680)], [(722, 343), (722, 655)]),
        S([(95, 705), (733, 705), (786, 635), (895, 735), (895, 755), (95, 755)], [(115, 730), (870, 730)]),
        S([(440, 172), (449, 169), (546, 160), (556, 160), (556, 895), (440, 895)],
          [(497, 165), (497, 888)]),
        S([(30, 880), (788, 880), (849, 800), (990, 905), (990, 930), (30, 930)], [(55, 904), (955, 904)]),
    ]),
    ("柳", [
        S([(15, 270), (253, 270), (297, 200), (368, 275), (368, 318), (15, 318)], [(32, 294), (362, 294)]),
        S([(156, 20), (290, 20), (290, 375), (244, 375), (244, 975), (156, 975)], [(200, 38), (200, 955)]),
        S([(0, 318), (156, 318), (156, 560), (60, 760), (0, 740)], [(150, 312), (95, 520), (32, 722)], 80),
        S([(244, 375), (360, 375), (360, 600), (244, 600)], [(250, 390), (290, 470), (300, 540)], 70),
        S([(420, 120), (550, 30), (700, 105), (660, 130), (454, 190), (420, 170)], [(620, 75), (440, 155)], 70),
        S([(369, 100), (455, 100), (455, 560), (540, 540), (536, 628), (395, 752), (318, 765), (318, 640),
           (369, 600)], [(411, 120), (411, 620), (360, 700), (525, 595)], 80),
        S([(533, 195), (650, 195), (650, 560), (625, 690), (595, 770), (560, 840), (510, 900), (440, 955),
           (350, 995), (300, 960), (398, 758), (520, 632), (525, 560)], [(572, 210), (572, 550), (480, 800), (325, 955)], 80),
        S([(752, 70), (990, 70), (990, 800), (760, 800), (760, 640), (842, 640), (842, 170), (752, 170)],
          [(753, 148), (886, 148), (886, 690), (770, 662)]),
        S([(660, 85), (752, 85), (752, 975), (660, 975)], [(711, 100), (711, 955)]),
    ]),
    ("珍", [
        S([(25, 125), (274, 125), (329, 55), (440, 150), (440, 175), (25, 175)], [(40, 150), (420, 150)]),
        S([(30, 400), (278, 400), (324, 330), (400, 400), (400, 445), (30, 445)], [(45, 423), (365, 423)]),
        S([(160, 160), (262, 160), (262, 679), (160, 712)], [(210, 165), (210, 690)]),
        S([(5, 745), (160, 712), (262, 676), (425, 612), (435, 645), (80, 885), (10, 880)],
          [(40, 805), (420, 630)], 80),
        S([(575, 15), (745, 60), (705, 130), (640, 200), (585, 290), (530, 360), (420, 460), (360, 520),
           (310, 490), (395, 410), (460, 250)], [(650, 55), (520, 280), (330, 492)], 90),
        S([(745, 55), (1000, 365), (995, 400), (915, 490), (870, 470), (840, 420), (785, 350), (740, 280),
           (700, 200), (690, 120)],
          [(690, 95), (830, 300), (955, 430)], 80),
        S([(640, 285), (780, 350), (720, 420), (640, 480), (560, 530), (470, 580), (420, 605), (380, 580)], [(720, 330), (560, 470), (396, 578)], 70),
        S([(725, 430), (865, 495), (790, 580), (700, 650), (600, 710), (480, 770), (410, 790), (370, 750)], [(800, 480), (600, 640), (392, 752)], 70),
        S([(835, 580), (975, 650), (880, 760), (780, 830), (650, 900), (500, 955), (380, 990), (300, 975),
           (295, 950)], [(900, 630), (650, 830), (318, 955)], 70),
    ]),
    ("重", [
        S([(95, 130), (760, 20), (880, 128), (560, 152), (447, 162), (100, 188)],
          [(790, 70), (460, 140), (118, 158)], 80),
        S([(40, 232), (786, 232), (843, 160), (970, 255), (970, 280), (40, 280)], [(60, 254), (940, 254)]),
        S([(150, 300), (261, 300), (261, 720), (150, 720)], [(213, 328), (213, 695)]),
        S([(261, 290), (890, 290), (890, 710), (735, 710), (735, 392), (261, 392)],
          [(262, 375), (783, 375), (783, 685)]),
        S([(261, 470), (735, 470), (735, 540), (261, 540)], [(262, 505), (734, 505)], 60),
        S([(261, 600), (735, 600), (735, 675), (261, 675)], [(262, 639), (734, 639)], 60),
        S([(440, 150), (555, 140), (555, 905), (440, 905)], [(496, 150), (496, 895)]),
        S([(100, 748), (742, 748), (798, 680), (915, 775), (915, 795), (100, 795)], [(120, 772), (890, 772)]),
        S([(25, 890), (791, 890), (852, 812), (985, 915), (985, 940), (25, 940)], [(45, 915), (955, 915)]),
    ]),
    ("待", [
        S([(220, 25), (370, 90), (320, 135), (50, 335), (15, 315)], [(300, 75), (160, 200), (38, 315)], 80),
        S([(225, 230), (380, 300), (250, 430), (163, 505), (50, 630), (5, 605)],
          [(300, 270), (170, 430), (32, 600)], 70),
        S([(250, 430), (300, 435), (262, 470), (262, 975), (150, 975), (150, 515), (163, 505)],
          [(210, 470), (210, 955)]),
        S([(320, 200), (801, 200), (856, 128), (975, 225), (975, 245), (320, 245)], [(345, 222), (945, 222)]),
        S([(565, 25), (715, 25), (715, 391), (565, 391)], [(623, 45), (623, 390)]),
        S([(360, 385), (779, 385), (832, 315), (945, 410), (945, 430), (360, 430)], [(380, 406), (920, 406)]),
        S([(305, 548), (823, 548), (876, 478), (990, 575), (990, 598), (305, 598)], [(330, 570), (960, 570)]),
        S([(685, 435), (840, 440), (840, 990), (505, 990), (505, 840), (685, 840)],
          [(745, 458), (745, 910), (530, 868)]),
        S([(385, 600), (625, 600), (625, 810), (385, 810)], [(410, 618), (490, 690), (535, 785)], 80),
    ]),
    ("春", [
        S([(75, 152), (761, 152), (818, 80), (940, 180), (940, 200), (75, 200)], [(95, 175), (915, 175)]),
        S([(120, 282), (710, 282), (764, 213), (880, 305), (880, 328), (120, 328)], [(140, 305), (855, 305)]),
        S([(30, 416), (796, 416), (856, 340), (985, 440), (985, 456), (30, 456)], [(50, 439), (955, 439)]),
        S([(385, 20), (590, 50), (535, 100), (515, 160), (490, 250), (395, 445), (311, 540), (258, 600), (50, 745),
           (10, 720), (250, 470), (330, 320), (370, 160)], [(480, 45), (430, 250), (300, 480), (35, 720)], 80),
        S([(640, 456), (700, 456), (990, 598), (990, 628), (905, 725), (800, 650), (749, 598), (680, 515), (645, 500)],
          [(662, 460), (800, 560), (955, 655)], 80),
        S([(240, 610), (258, 600), (311, 540), (330, 518), (357, 518), (357, 975), (240, 975)], [(307, 560), (307, 955)]),
        S([(357, 530), (634, 530), (680, 515), (749, 598), (760, 600), (760, 975), (641, 975), (641, 592),
           (357, 592)], [(358, 576), (692, 576), (692, 950)]),
        S([(357, 700), (641, 700), (641, 755), (357, 755)], [(358, 727), (640, 727)], 60),
        S([(357, 860), (641, 860), (641, 912), (357, 912)], [(358, 885), (640, 885)], 60),
    ]),
    ("風", [
        S([(125, 60), (236, 90), (236, 400), (232, 500), (224, 600), (208, 700), (186, 800), (160, 870),
           (110, 940), (70, 990), (10, 970), (125, 400)],
          [(188, 92), (186, 400), (170, 600), (140, 750), (95, 870), (38, 955)], 80),
        S([(236, 40), (810, 40), (990, 140), (990, 990), (860, 990), (830, 930), (805, 870), (785, 800), (765, 700), (752, 600),
           (745, 400), (740, 158), (236, 158)],
          [(238, 130), (830, 128), (812, 300), (815, 600), (840, 750), (880, 880), (940, 945), (965, 880),
           (962, 690)], 85),
        S([(250, 235), (608, 235), (653, 168), (750, 255), (750, 282), (250, 282)], [(265, 256), (730, 256)]),
        S([(275, 345), (362, 345), (362, 710), (275, 710)], [(324, 362), (324, 690)]),
        S([(362, 340), (745, 340), (745, 688), (621, 688), (621, 425), (362, 425)],
          [(363, 406), (660, 406), (660, 665)]),
        S([(362, 585), (621, 585), (621, 650), (362, 650)], [(363, 616), (620, 616)], 60),
        S([(440, 260), (545, 260), (545, 802), (440, 806)], [(491, 272), (491, 800)]),
        S([(190, 795), (662, 788), (672, 830), (280, 945), (190, 945)], [(232, 880), (450, 840), (665, 815)], 80),
        S([(588, 682), (763, 682), (780, 760), (796, 830), (805, 870), (800, 965), (640, 965), (668, 830),
           (648, 795)],
          [(612, 700), (660, 800), (715, 920)], 95),
    ]),
]


# ---- Kotlin -------------------------------------------------------------------------------------

def floats(points) -> str:
    return ", ".join(f"{x}f, {y}f" for x, y in points)


def outline(font: TTFont, char: str) -> str:
    """The glyph's outline as SVG path data, in the data's coordinates (y down)."""
    pen = RecordingPen()
    font.getGlyphSet()[font.getBestCmap()[ord(char)]].draw(pen)
    letters = {"moveTo": "M", "lineTo": "L", "curveTo": "C", "closePath": "Z"}
    return "".join(letters[op] + " ".join(f"{x:g},{ASCENDER - y:g}" for x, y in args) for op, args in pen.value)


def write_kotlin() -> None:
    font = TTFont(FONT)
    lines = [
        "package io.github.linnnnnn42.tagtunesa.ui.screens",
        "",
        "// Generated by tools/xiaohan_strokes.py from tools/tagi_xiaohan.otf and the stroke data there; edit",
        "// that and rerun. The outlines are Source Han Serif's, see licenses/OFL-TagiXiaohan.txt.",
        "",
        "/**",
        " * One stroke of a character of the text nine-nines winter chart, in font units with y down",
        " * from the em box's top: the [mask] polygon around its ink (x, y pairs), the [spine] the",
        " * colour soaks along, and the half [brush] width it soaks with.",
        " */",
        "internal class XiaohanStroke(val mask: FloatArray, val spine: FloatArray, val brush: Float)",
        "",
        "/** The outlines of the chart's nine characters, in the order they're coloured, as SVG path data. */",
        "internal val XiaohanOutlines: List<String> = listOf(",
        *(line for c, _ in CHARACTERS for line in (f"    // {c}", f'    "{outline(font, c)}",')),
        ")",
        "",
        "/** Each character's nine strokes, in stroke order. */",
        "internal val XiaohanStrokes: List<List<XiaohanStroke>> = listOf(",
    ]
    for char, strokes in CHARACTERS:
        lines.append(f"    listOf( // {char}")
        for s in strokes:
            lines.append("        XiaohanStroke(")
            lines.append(f"            floatArrayOf({floats(s['mask'])}),")
            lines.append(f"            floatArrayOf({floats(s['spine'])}),")
            lines.append(f"            {s['brush']}f,")
            lines.append("        ),")
        lines.append("    ),")
    lines.append(")")
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    print(f"Wrote {os.path.relpath(OUT, ROOT)}")


# ---- Check sheets -------------------------------------------------------------------------------

def glyph_polygons(font: TTFont, char: str, steps: int = 10) -> list:
    """The glyph's contours flattened to polygons, in the data's coordinates (y down)."""
    glyphs = font.getGlyphSet()
    pen = RecordingPen()
    glyphs[font.getBestCmap()[ord(char)]].draw(pen)
    polys, cur, last = [], [], None

    def at(p):
        return p[0], ASCENDER - p[1]

    for op, args in pen.value:
        if op == "moveTo":
            cur = [at(args[0])]
            last = args[0]
        elif op == "lineTo":
            cur.append(at(args[0]))
            last = args[0]
        elif op == "curveTo":
            (p1, p2, p3), p0 = args, last
            for i in range(1, steps + 1):
                t = i / steps
                u = 1 - t
                cur.append(at((u * u * u * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t ** 3 * p3[0],
                               u * u * u * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t ** 3 * p3[1])))
            last = p3
        elif op in ("closePath", "endPath"):
            polys.append(cur)
    return polys


def fill(polys, size: int, scale: float) -> bytearray:
    """Nonzero fill of polygons, sampled at pixel centres: one byte per pixel, 1 inside."""
    edges = []
    for poly in polys:
        for i in range(len(poly)):
            (x0, y0), (x1, y1) = poly[i], poly[(i + 1) % len(poly)]
            x0, y0, x1, y1 = x0 * scale, y0 * scale, x1 * scale, y1 * scale
            if y0 == y1:
                continue
            d = 1 if y1 > y0 else -1
            if y0 > y1:
                x0, y0, x1, y1 = x1, y1, x0, y0
            edges.append((y0, y1, x0, (x1 - x0) / (y1 - y0), d))
    out = bytearray(size * size)
    for py in range(size):
        yc = py + 0.5
        xs = sorted((x0 + (yc - y0) * k, d) for y0, y1, x0, k, d in edges if y0 <= yc < y1)
        wind = 0
        for i in range(len(xs) - 1):
            wind += xs[i][1]
            if wind:
                for px in range(max(0, int(xs[i][0] + 0.5)), min(size, int(xs[i + 1][0] + 0.5))):
                    out[py * size + px] = 1
    return out


def extended(spine, before, after):
    """The spine lengthened straight on by [before] at its start and [after] at its end."""
    def push(p, q, by):
        d = max(((p[0] - q[0]) ** 2 + (p[1] - q[1]) ** 2) ** 0.5, 1e-3)
        return p[0] + (p[0] - q[0]) / d * by, p[1] + (p[1] - q[1]) / d * by
    return [push(spine[0], spine[1], before)] + spine[1:-1] + [push(spine[-1], spine[-2], after)]


def distance(points, x, y) -> float:
    """From (x, y) to the polyline through points."""
    best = float("inf")
    for (x0, y0), (x1, y1) in zip(points, points[1:]):
        dx, dy = x1 - x0, y1 - y0
        t = max(0.0, min(1.0, ((x - x0) * dx + (y - y0) * dy) / max(dx * dx + dy * dy, 1e-9)))
        best = min(best, ((x0 + t * dx - x) ** 2 + (y0 + t * dy - y) ** 2) ** 0.5)
    return best


def write_png(path: str, width: int, height: int, rgb: bytearray) -> None:
    raw = b"".join(b"\x00" + bytes(rgb[y * width * 3:(y + 1) * width * 3]) for y in range(height))

    def chunk(kind, data):
        return (struct.pack(">I", len(data)) + kind + data
                + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF))

    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw, 6)) + chunk(b"IEND", b""))


PALETTE = [(214, 48, 39), (31, 120, 180), (51, 160, 44), (255, 127, 0), (106, 61, 154),
           (0, 150, 150), (177, 89, 40), (230, 50, 160), (120, 120, 20)]


def sheets(directory: str) -> None:
    font = TTFont(FONT)
    os.makedirs(directory, exist_ok=True)
    big, small = 600, 150
    claims_rgb = bytearray([255] * (big * 3) * (big * 3) * 3)
    order_rgb = bytearray([255] * (small * 10) * (small * 9) * 3)
    problems = 0
    for ci, (char, strokes) in enumerate(CHARACTERS):
        assert len(strokes) == 9, char
        glyph = fill(glyph_polygons(font, char), big, big / 1000)
        masks = [fill([s["mask"]], big, big / 1000) for s in strokes]
        # Claims: each stroke in its colour, overlaps (crossings) darker, unclaimed ink magenta.
        ox, oy = (ci % 3) * big, (ci // 3) * big
        unclaimed = 0
        for i in range(big * big):
            x, y = i % big, i // big
            j = ((oy + y) * big * 3 + ox + x) * 3
            owners = [k for k in range(9) if masks[k][i]]
            if glyph[i]:
                if not owners:
                    claims_rgb[j:j + 3] = bytes((255, 0, 255))
                    unclaimed += 1
                else:
                    r, g, b = PALETTE[owners[0]]
                    f = 0.55 if len(owners) > 1 else 1.0
                    claims_rgb[j:j + 3] = bytes((int(r * f), int(g * f), int(b * f)))
            elif owners:
                claims_rgb[j:j + 3] = bytes((236, 236, 236))
        # The colour soaks along the spine, lengthened at both ends, with the brush's half width:
        # ink of a stroke farther from it than that would only show when the stroke is done.
        for k, st in enumerate(strokes):
            spine = extended(st["spine"], st["brush"] * 0.8, st["brush"] * 0.5)
            reach = st["brush"] * big / 1000
            pts = [(x * big / 1000, y * big / 1000) for x, y in spine]
            missed = sum(1 for i in range(big * big) if glyph[i] and masks[k][i]
                         and distance(pts, i % big + 0.5, i // big + 0.5) > reach)
            if missed:
                problems += 1
                print(f"{char} stroke {k + 1}: {missed} px beyond the brush's reach")
        if unclaimed:
            problems += 1
            where = sorted({(round((i % big) * 1000 / big, -1), round((i // big) * 1000 / big, -1))
                            for i in range(big * big) if glyph[i] and not any(m[i] for m in masks)})
            print(f"{char}: {unclaimed} px of ink belong to no stroke, around {where[:12]}")
        # Order: the character after each of its strokes, the new one in red, earlier ones grey.
        g_small = fill(glyph_polygons(font, char), small, small / 1000)
        m_small = [fill([s["mask"]], small, small / 1000) for s in strokes]
        for col in range(10):
            ox, oy = col * small, ci * small
            for i in range(small * small):
                x, y = i % small, i // small
                j = ((oy + y) * small * 10 + ox + x) * 3
                if not g_small[i]:
                    continue
                done = [k for k in range(min(col, 9)) if m_small[k][i]]
                if col and (col - 1) in done and done == [col - 1]:
                    claims = (200, 30, 30)
                elif col and (col - 1) in done:
                    claims = (240, 120, 120)
                elif done:
                    claims = (60, 60, 60)
                else:
                    claims = (215, 215, 215)
                order_rgb[j:j + 3] = bytes(claims)
    write_png(os.path.join(directory, "xiaohan_stroke_claims.png"), big * 3, big * 3, claims_rgb)
    write_png(os.path.join(directory, "xiaohan_stroke_order.png"), small * 10, small * 9, order_rgb)
    print(f"Wrote check sheets to {directory}" + (f", {problems} characters with unclaimed ink" if problems else ""))


if __name__ == "__main__":
    args = sys.argv[1:]
    write_kotlin()
    if args[:1] == ["--sheet"] and len(args) == 2:
        sheets(args[1])
    elif args:
        sys.exit(__doc__)
