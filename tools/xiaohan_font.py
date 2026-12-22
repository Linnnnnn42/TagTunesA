# /// script
# dependencies = ["fonttools"]
# ///
"""Builds tools/tagi_xiaohan.otf, the font whose outlines the text 九九消寒图 (nine-nines winter chart)
of Zen mode draws its nine characters with. The app doesn't ship the font: tools/xiaohan_strokes.py
writes the outlines into its code, so they look the same on every phone.

It is a subset of Source Han Serif TW SemiBold (SIL Open Font License 1.1 with the Reserved Font
Name "Source", see licenses/OFL-TagiXiaohan.txt) down to the nine characters in GLYPHS, renamed
"TagiXiaohan" as the licence asks of a modified version. Its copyright and licence entries are
kept, and the full licence text goes into the font's licence entry, so every copy carries it.

The traditional (TW) forms matter: each character has nine strokes in them (垂 included, whose
middle horizontal is broken by the centre vertical), which is the point of the chart. The stroke
regions in tools/xiaohan_strokes.py are drawn over these outlines, so rerun that script and its check
after rebuilding from another version of the font.

Get SourceHanSerifTW-SemiBold.otf from https://github.com/adobe-fonts/source-han-serif (branch
release, SubsetOTF/TW/) and run, from the repo root, with uv (which fetches fontTools):
    uv run tools/xiaohan_font.py path/to/SourceHanSerifTW-SemiBold.otf
"""
import os
import sys

from fontTools import subset
from fontTools.ttLib import TTFont

# The chart's phrase, "the willow by the pavilion waits patiently for the spring breeze".
GLYPHS = "亭前垂柳珍重待春風"

FAMILY = "TagiXiaohan"
STYLE = "SemiBold"
POSTSCRIPT = "TagiXiaohan-SemiBold"

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "tools", "tagi_xiaohan.otf")
LICENSE = os.path.join(ROOT, "licenses", "OFL-TagiXiaohan.txt")

# Name table entries kept from the source as they are: copyright, version, manufacturer,
# designers, description, vendor URL, licence URL. The names are replaced; the "Source"
# trademark notice and the typographic family names are left out with the Source name.
KEPT_NAMES = [0, 5, 8, 9, 10, 11, 14]


def build(source: str) -> None:
    options = subset.Options()
    options.layout_features = []  # Plain advances: no kerning or substitutions.
    options.name_IDs = KEPT_NAMES
    options.name_languages = ["*"]
    options.drop_tables += ["BASE", "VORG", "vhea", "vmtx", "DSIG"]  # No vertical writing.
    options.hinting = False
    options.desubroutinize = True
    options.recalc_bounds = True
    font = subset.load_font(source, options)
    subsetter = subset.Subsetter(options)
    subsetter.populate(unicodes=[ord(c) for c in GLYPHS])
    subsetter.subset(font)

    rename(font)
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
    # The names inside the CFF outlines too, so "Source" is gone from every font name.
    cff = font["CFF "].cff
    cff.fontNames = [POSTSCRIPT]
    top = cff.topDictIndex[0]
    top.FullName = f"{FAMILY} {STYLE}"
    top.FamilyName = FAMILY
    if hasattr(top, "FDArray"):
        for i, fd in enumerate(top.FDArray):
            fd.FontName = f"{POSTSCRIPT}-{i}"


def check(path: str) -> None:
    font = TTFont(path)
    cmap = font.getBestCmap()
    missing = [c for c in GLYPHS if ord(c) not in cmap]
    if missing:
        sys.exit(f"Missing from the subset: {missing!r}")
    names = " ".join(str(n) for n in font["name"].names if n.nameID != 13)
    cff = font["CFF "].cff
    if "Source" in names.replace("Reserved Font Name 'Source'", "") or "Source" in cff.fontNames[0]:
        sys.exit("The subset still carries the Source name")
    print(f"{os.path.relpath(path, ROOT)}: {os.path.getsize(path)} bytes, "
          f"{len(font.getGlyphOrder())} glyphs, characters {''.join(chr(u) for u in sorted(cmap))!r}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    build(sys.argv[1])
