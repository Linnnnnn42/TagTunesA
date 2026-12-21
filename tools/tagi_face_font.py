"""Builds app/src/main/res/font/tagi_face.otf, the font the kaomoji Tagi draws its face, z's and
notes in, so they look the same on every phone instead of depending on the system font.

It is a subset of Noto Sans CJK SC Bold (SIL Open Font License 1.1, see
licenses/OFL-TagiFace.txt) down to the few characters in GLYPHS, renamed "TagiFace" so the
modified font doesn't carry the Noto name. Its copyright and licence entries are kept, and the
full licence text goes into the font's licence entry, so every copy carries it.

Needs fontTools (pip install fonttools). Get NotoSansCJKsc-Bold.otf from
https://github.com/notofonts/noto-cjk (Sans/OTF/SimplifiedChinese/) and run, from the repo root:
    python tools/tagi_face_font.py path/to/NotoSansCJKsc-Bold.otf

When Tagi's kaomoji gain a character (ui/components/TagiKaomoji.kt), add it to GLYPHS and rerun.
"""
import os
import sys

from fontTools import subset
from fontTools.ttLib import TTFont

# Every character TagiKaomoji.kt draws: the faces' eyes and mouths, the space between them, the
# shut eye, the sleeping z and the music note.
GLYPHS = "|_>▽<－z♪ "

FAMILY = "TagiFace"
STYLE = "Bold"
POSTSCRIPT = "TagiFace-Bold"

# Vertical metrics, in font units (1000 to the em). The line is as tall as Roboto's (about 1.17 em,
# what stock Android lays this text out with), and centered on the eye "|" so the face sits in the
# middle of Tagi's body. Every glyph's ink fits inside it.
ASCENT = 870
DESCENT = 302

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app", "src", "main", "res", "font", "tagi_face.otf")
LICENSE = os.path.join(ROOT, "licenses", "OFL-TagiFace.txt")

# Name table entries kept from the source as they are: copyright, version, manufacturer,
# designer, description, designer URL, licence URL. The names are replaced; the Noto trademark
# notice and the Noto URL are left out with the Noto name.
KEPT_NAMES = [0, 5, 8, 9, 10, 12, 14]


def build(source: str) -> None:
    options = subset.Options()
    options.layout_features = []  # Plain advances: no kerning or substitutions.
    options.name_IDs = KEPT_NAMES
    options.name_languages = ["*"]
    options.drop_tables += ["BASE", "VORG", "vhea", "vmtx"]  # Vertical writing isn't used.
    options.hinting = False
    options.desubroutinize = True
    options.recalc_bounds = True
    font = subset.load_font(source, options)
    subsetter = subset.Subsetter(options)
    subsetter.populate(unicodes=[ord(c) for c in GLYPHS])
    subsetter.subset(font)

    rename(font)
    set_metrics(font)
    with open(LICENSE, encoding="utf-8") as f:
        set_name(font, 13, f.read().strip())

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    subset.save_font(font, OUT, options)
    check(OUT)


def set_name(font: TTFont, name_id: int, text: str) -> None:
    name = font["name"]
    name.removeNames(nameID=name_id)
    name.setName(text, name_id, 3, 1, 0x409)  # Windows, Unicode BMP, English (US).


def rename(font: TTFont) -> None:
    set_name(font, 1, FAMILY)
    set_name(font, 2, STYLE)
    set_name(font, 3, f"{font['head'].fontRevision:.3f};TagTunes;{POSTSCRIPT}")
    set_name(font, 4, f"{FAMILY} {STYLE}")
    set_name(font, 6, POSTSCRIPT)
    # The names inside the CFF outlines too, so "Noto" is gone from every font name.
    cff = font["CFF "].cff
    cff.fontNames = [POSTSCRIPT]
    top = cff.topDictIndex[0]
    top.FullName = f"{FAMILY} {STYLE}"
    top.FamilyName = FAMILY
    if hasattr(top, "FDArray"):
        for i, fd in enumerate(top.FDArray):
            fd.FontName = f"{POSTSCRIPT}-{i}"


def set_metrics(font: TTFont) -> None:
    hhea, os2 = font["hhea"], font["OS/2"]
    hhea.ascent, hhea.descent, hhea.lineGap = ASCENT, -DESCENT, 0
    os2.sTypoAscender, os2.sTypoDescender, os2.sTypoLineGap = ASCENT, -DESCENT, 0
    os2.version = max(os2.version, 4)
    os2.fsSelection |= 1 << 7  # USE_TYPO_METRICS: the same metrics whichever a renderer reads.
    # Windows clips to these, so they cover every glyph's ink.
    y_min, y_max = ink(font)
    os2.usWinAscent = max(ASCENT, y_max)
    os2.usWinDescent = max(DESCENT, -y_min)


def ink(font: TTFont) -> tuple[int, int]:
    """The lowest and highest ink of every glyph."""
    from fontTools.pens.boundsPen import BoundsPen

    glyphs = font.getGlyphSet()
    pen = BoundsPen(glyphs)
    for name in font.getGlyphOrder():
        glyphs[name].draw(pen)
    return round(pen.bounds[1]), round(pen.bounds[3])


def check(path: str) -> None:
    font = TTFont(path)
    cmap = font.getBestCmap()
    missing = [c for c in GLYPHS if ord(c) not in cmap]
    if missing:
        sys.exit(f"Missing from the subset: {missing!r}")
    y_min, y_max = ink(font)
    if y_max > ASCENT or y_min < -DESCENT:
        print(f"Warning: ink ({y_min}..{y_max}) goes outside the line (-{DESCENT}..{ASCENT})")
    print(f"{os.path.relpath(path, ROOT)}: {os.path.getsize(path)} bytes, "
          f"{len(font.getGlyphOrder())} glyphs, characters {''.join(chr(u) for u in sorted(cmap))!r}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    build(sys.argv[1])
