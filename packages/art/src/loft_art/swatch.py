"""Palette swatch: every palette color as a 4x4 cell, 32 per row, in palette
order. A visual index of the palette, written by ``loft-art preview``
(``palette.png`` in the preview output); the web does not use it."""

from __future__ import annotations

from . import palette
from .grid import TILE, Canvas
from .sheet import png_bytes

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


def swatch_png() -> bytes:
    return png_bytes(swatch())
