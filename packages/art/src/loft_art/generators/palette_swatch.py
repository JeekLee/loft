"""Palette swatch: every palette color as a 4x4 cell, 32 per row, in palette
order. A visual index of the palette (and the pipeline's smoke output)."""

from __future__ import annotations

from loft_art import palette
from loft_art.grid import TILE, Canvas
from loft_art.registry import Generator
from loft_art.sheet import png_bytes

PATH = "apps/web/public/assets/art/palette.png"
CELL = 4
PER_ROW = 32


def swatch() -> Canvas:
    rows = -(-len(palette.PALETTE) // PER_ROW)
    height = -(-rows * CELL // TILE) * TILE
    c = Canvas(PER_ROW * CELL, height)
    for i, s in enumerate(palette.PALETTE):
        x, y = (i % PER_ROW) * CELL, (i // PER_ROW) * CELL
        c.rect(x, y, x + CELL - 1, y + CELL - 1, s.name)
    return c


def build() -> dict[str, bytes]:
    return {PATH: png_bytes(swatch())}


GENERATORS = [Generator("palette-swatch", build)]
