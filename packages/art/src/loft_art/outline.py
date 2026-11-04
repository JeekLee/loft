"""Automatic outlines.

An outline pixel is added only on a transparent pixel that is 4-neighbour
(up/down/left/right) adjacent to a filled pixel. One pass, inside the canvas,
never on diagonals, never over filled pixels. Leave a 1-px transparent margin
in the sprite where the outline must fit.
"""

from __future__ import annotations

from . import palette
from .grid import Canvas

_NEIGHBOURS = ((1, 0), (-1, 0), (0, 1), (0, -1))


def outline(canvas: Canvas, color: str = "OUTLINE") -> Canvas:
    """Return a copy of ``canvas`` with an outline in palette color ``color``."""
    palette.rgb(color)  # validate early
    out = canvas.copy()
    for y in range(canvas.height):
        for x in range(canvas.width):
            if canvas.is_filled(x, y):
                continue
            if any(canvas.is_filled(x + dx, y + dy) for dx, dy in _NEIGHBOURS):
                out.px(x, y, color)
    return out


def _luminance(name: str) -> float:
    r, g, b = palette.rgb(name)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def darkest(canvas: Canvas) -> str:
    """Darkest palette color used in ``canvas`` (ties: palette order), e.g. to
    outline a region in its own darkest shade."""
    used = canvas.colors()
    if not used:
        raise ValueError("canvas is empty")
    return min(used, key=_luminance)
