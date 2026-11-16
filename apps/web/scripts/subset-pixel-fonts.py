# /// script
# requires-python = ">=3.12"
# dependencies = ["fonttools==4.60.1", "brotli==1.2.1"]
# ///
"""Split the Galmuri pixel fonts into a primary and a secondary woff2 per family (TD-003, ruling D1).

Run from apps/web after changing i18n strings, canvas text or the galmuri package:

    uv run scripts/subset-pixel-fonts.py          # writes src/app/fonts/*
    uv run scripts/subset-pixel-fonts.py --check  # exits 1 if the committed files are stale

The web build never runs this (no Python in the build); `test/pixel-fonts.test.ts` checks the committed files.

Lossless split: the primary file holds ASCII, Hangul compatibility jamo, the 2,350 KS X 1001 Hangul syllables,
every character of the configured sources (i18n strings, canvas text modules) and every glyph that takes part in
kerning (and Phaser's metrics test string); the secondary file holds every other code point of the original cmap. Glyph outlines and metrics are
copied unchanged (verified below). Galmuri declares the Reserved Font Name "Galmuri" (dist/galmuri.css), so the
subsets are renamed (LoftPixel11 / LoftPixel9, CSS "Loft Pixel 11" / "Loft Pixel 9"); see src/app/fonts/NOTICE.md.
"""

from __future__ import annotations

import argparse
import fnmatch
import hashlib
import io
import json
import sys
from pathlib import Path

import fontTools
from fontTools import subset
from fontTools.ttLib import TTFont

WEB = Path(__file__).resolve().parent.parent
OUT = WEB / "src" / "app" / "fonts"
CONFIG = OUT / "subset.config.json"
RENAMED_IDS = {1, 3, 4, 6, 16, 21}
FORBIDDEN_NAMES = ("galmuri", "갈무리")


def ksx1001_hangul() -> set[int]:
    """The 2,350 precomposed syllables of KS X 1001 (EUC-KR rows 0xB0-0xC8, cells 0xA1-0xFE)."""
    out = {ord(bytes([lead, trail]).decode("euc-kr")) for lead in range(0xB0, 0xC9) for trail in range(0xA1, 0xFF)}
    assert len(out) == 2350
    return out


def source_chars(config: dict) -> set[int]:
    chars: set[int] = set()
    excludes = [pattern.split("/")[-1] for pattern in config["excludeSources"]]
    files = 0
    for pattern in config["sources"]:
        for path in sorted(WEB.glob(pattern)):
            if any(fnmatch.fnmatch(path.name, exclude) for exclude in excludes):
                continue
            files += 1
            chars |= {ord(ch) for ch in path.read_text(encoding="utf-8")}
    assert files > 0, "no source files matched"
    return chars


def kerned_codepoints(font: TTFont) -> set[int]:
    """Code points of every glyph in a GPOS pair: keeping them in one file keeps every kerning pair."""
    if "GPOS" not in font:
        return set()
    glyphs: set[str] = set()
    for lookup in font["GPOS"].table.LookupList.Lookup:
        for table in lookup.SubTable:
            table = table.ExtSubTable if lookup.LookupType == 9 else table
            if table.LookupType != 2:
                continue
            glyphs |= set(table.Coverage.glyphs)
            if table.Format == 1:
                glyphs |= {record.SecondGlyph for pair in table.PairSet for record in pair.PairValueRecord}
            else:
                glyphs |= set(table.ClassDef2.classDefs)
    return {cp for cp, glyph in font.getBestCmap().items() if glyph in glyphs}


def make_subset(source: Path, unicodes: set[int]) -> TTFont:
    font = TTFont(source, recalcTimestamp=False)
    options = subset.Options()
    options.layout_features = ["*"]
    options.name_IDs = ["*"]
    options.name_languages = ["*"]
    options.glyph_names = True
    options.notdef_outline = True
    options.recommended_glyphs = True
    options.hinting = True
    options.prune_unicode_ranges = False
    options.prune_codepage_ranges = False
    options.recalc_timestamp = False
    options.flavor = "woff2"
    subsetter = subset.Subsetter(options)
    subsetter.populate(unicodes=sorted(unicodes))
    subsetter.subset(font)
    # Layout closure keeps glyphs that GSUB can reach (e.g. `vert` alternates) and with them their cmap entries; the
    # glyphs stay for shaping, but only the planned code points map here so the two files' ranges stay disjoint.
    for table in font["cmap"].tables:
        table.cmap = {cp: glyph for cp, glyph in table.cmap.items() if cp in unicodes}
    return font


def rename(font: TTFont, name: str, part: str, version: str) -> None:
    values = {1: name, 3: f"{version};LOFT;{name}-Regular-{part}", 4: f"{name} Regular", 6: f"{name}-Regular",
              16: name, 21: name}
    table = font["name"]
    for record in table.names:
        if record.nameID in RENAMED_IDS:
            record.string = values[record.nameID]
    for record in table.names:
        text = record.toUnicode().lower()
        assert not any(word in text for word in FORBIDDEN_NAMES), f"name {record.nameID} still says {text!r}"


def outline(font: TTFont, glyph_name: str) -> tuple:
    glyph = font["glyf"][glyph_name]
    coordinates, end_points, flags = glyph.getCoordinates(font["glyf"])
    program = glyph.program.getBytecode() if hasattr(glyph, "program") else b""
    return (list(coordinates), list(end_points), bytes(flags), program, font["hmtx"][glyph_name])


def verify(original: TTFont, parts: dict[str, set[int]], fonts: dict[str, TTFont]) -> None:
    source_cmap = original.getBestCmap()
    union: set[int] = set()
    for part, font in fonts.items():
        cmap = font.getBestCmap()
        extra, missing = set(cmap) - parts[part], parts[part] - set(cmap)
        assert not extra and not missing, f"{part}: cmap +{sorted(map(hex, extra))[:20]} -{sorted(map(hex, missing))[:20]}"
        assert not union & set(cmap), f"{part}: overlaps another file"
        union |= set(cmap)
        for cp, glyph in cmap.items():
            assert outline(font, glyph) == outline(original, source_cmap[cp]), f"{part}: U+{cp:04X} changed"
        for tag in ("head", "hhea", "OS/2"):
            for field in ("unitsPerEm", "ascent", "descent", "lineGap", "sTypoAscender", "sTypoDescender",
                          "sTypoLineGap", "usWinAscent", "usWinDescent"):
                if hasattr(original[tag], field):
                    assert getattr(font[tag], field) == getattr(original[tag], field), f"{part}: {tag}.{field}"
    assert union == set(source_cmap), "union of the parts differs from the original cmap"


# Han ideograph blocks (CJK Unified, Extension A, Compatibility): Galmuri covers them sparsely.
HAN_BLOCKS = ((0x3400, 0x4DBF), (0x4E00, 0x9FFF), (0xF900, 0xFAFF))


def is_han(cp: int) -> bool:
    return any(lo <= cp <= hi for lo, hi in HAN_BLOCKS)


def ranges(codepoints: set[int], bridgeable) -> str:
    """CSS unicode-range of `codepoints`, bridging a gap only when every code point in it is `bridgeable`."""
    out: list[str] = []
    ordered = sorted(codepoints)
    start = prev = ordered[0]
    for cp in [*ordered[1:], None]:
        if cp is not None and all(bridgeable(gap) for gap in range(prev + 1, cp)):
            prev = cp
            continue
        out.append(f"U+{start:X}" if start == prev else f"U+{start:X}-{prev:X}")
        if cp is not None:
            start = prev = cp
    return ", ".join(out)


def build(config: dict) -> dict[Path, bytes]:
    files: dict[Path, bytes] = {}
    wanted = source_chars(config) | (ksx1001_hangul() if config["primaryKsx1001Hangul"] else set())
    for r in config["primaryRanges"]:
        wanted |= set(range(int(r["from"], 16), int(r["to"], 16) + 1))
    for entry in config["primaryText"]:
        wanted |= {ord(ch) for ch in entry["text"]}
    css = ["/* Generated by scripts/subset-pixel-fonts.py from subset.config.json. Do not edit. */"]
    manifest = {"generator": f"scripts/subset-pixel-fonts.py (fonttools {fontTools.version})", "families": []}
    for family in config["families"]:
        source = WEB / "node_modules" / family["source"]
        original = TTFont(source, recalcTimestamp=False)
        cmap = set(original.getBestCmap())
        primary = (wanted | kerned_codepoints(original)) & cmap
        parts = {"primary": primary, "secondary": cmap - primary}
        # Ranges never cover the other file's glyphs or a character the app draws. The primary (always fetched
        # first) may also cover code points the font lacks; the secondary only Han ideographs it lacks, so a
        # missing symbol or emoji in user text never fetches the large secondary file for nothing.
        blocked = cmap | wanted
        bridges = {"primary": lambda cp: cp not in blocked,
                   "secondary": lambda cp: cp not in blocked and is_han(cp)}
        version = original["name"].getDebugName(3).split(";")[0]
        fonts: dict[str, TTFont] = {}
        entry = {"family": family["family"], "source": family["source"], "version": version,
                 "sourceSha256": hashlib.sha256(source.read_bytes()).hexdigest(), "codepoints": len(cmap), "files": []}
        for part, unicodes in parts.items():
            font = make_subset(source, unicodes)
            rename(font, family["name"], part, version)
            buffer = io.BytesIO()
            font.save(buffer)
            data = buffer.getvalue()
            fonts[part] = TTFont(io.BytesIO(data))
            file = f"{family['name']}.{part}.woff2"
            files[OUT / file] = data
            entry["files"].append({"file": file, "codepoints": len(unicodes), "bytes": len(data),
                                   "sha256": hashlib.sha256(data).hexdigest()})
            css += ["", "@font-face {", f'  font-family: "{family["family"]}";', "  font-style: normal;",
                    "  font-weight: 400;", "  font-display: swap;", f'  src: url("./{file}") format("woff2");',
                    f"  unicode-range: {ranges(unicodes, bridges[part])};", "}"]
        verify(original, parts, fonts)
        manifest["families"].append(entry)
    files[OUT / "loft-pixel.css"] = ("\n".join(css) + "\n").encode()
    files[OUT / "manifest.json"] = (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode()
    return files


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--check", action="store_true", help="fail if committed files differ from a fresh build")
    args = parser.parse_args()
    files = build(json.loads(CONFIG.read_text(encoding="utf-8")))
    stale = [path for path, data in files.items() if not path.exists() or path.read_bytes() != data]
    if args.check:
        for path in stale:
            print(f"stale: {path.relative_to(WEB)}", file=sys.stderr)
        return 1 if stale else 0
    for path in stale:
        path.write_bytes(files[path])
        print(f"wrote {path.relative_to(WEB)} ({len(files[path])} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
