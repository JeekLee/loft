"""Automatic outlines.

An outline pixel is added only on a transparent pixel that is 4-neighbour
(up/down/left/right) adjacent to a filled pixel. One pass, inside the canvas,
never on diagonals, never over filled pixels. Leave a 1-px transparent margin
in the sprite where the outline must fit.
"""

from __future__ import annotations

from . import palette
from .grid import Canvas


def outline(canvas: Canvas, color: str = "OUTLINE") -> Canvas:
    """Return a copy of ``canvas`` with an outline in palette color ``color``."""
    palette.rgb(color)  # validate early
    out = canvas.copy()
    w, h = canvas.size
    alpha = canvas.image().getchannel("A").tobytes()  # one read, not w*h getpixel calls
    for y in range(h):
        row = y * w
        for x in range(w):
            if alpha[row + x]:
                continue
            if (
                (x + 1 < w and alpha[row + x + 1])
                or (x > 0 and alpha[row + x - 1])
                or (y + 1 < h and alpha[row + w + x])
                or (y > 0 and alpha[row - w + x])
            ):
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
