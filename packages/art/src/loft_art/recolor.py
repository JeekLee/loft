"""Palette swap: map palette colors to palette colors (variants)."""

from __future__ import annotations

from collections.abc import Mapping

from PIL import Image

from . import palette
from .grid import Canvas
from .palette import Ramp


def recolor(source: Canvas | Image.Image, mapping: Mapping[str, str]) -> Canvas:
    """Return a copy with every pixel of color ``k`` replaced by ``mapping[k]``.

    Replacement is simultaneous (``{A: B, B: A}`` swaps). Unmapped colors and
    transparency are kept. Unknown names or out-of-palette input pixels raise
    PaletteError.
    """
    table = {palette.rgba(src): palette.rgba(dst) for src, dst in mapping.items()}
    canvas = source.copy() if isinstance(source, Canvas) else Canvas.from_image(source, grid=False)
    im = canvas.image()  # validates every pixel
    im.putdata([table.get(px, px) if px[3] else px for px in palette.pixels(im)])
    return Canvas.from_image(im, grid=False)


def ramp_map(src: Ramp, dst: Ramp) -> dict[str, str]:
    """Pair two ramps shade-by-shade for ``recolor``. Missing light shades
    map to the base."""
    out = {src.shade: dst.shade, src.base: dst.base}
    if src.light is not None:
        out[src.light] = dst.light if dst.light is not None else dst.base
    return out
