"""Patterned rugs (studio desk rug and booth rug). Underlays: drawn under
avatars, walkable, no outline (the border is part of the pattern)."""

from __future__ import annotations

from ..grid import Canvas
from .base import Prop

NAVY, RED, CREAM, PURPLE = "NIGHT_3", "BURGUNDY_5", "TAN_5", "ACOUSTIC_1"


def rug(c: Canvas, x0: int, y0: int, w: int, h: int) -> None:
    """Oriental rug: red/cream border, diamond rings, scattered cream motifs.
    Integer math only, so it is exact on every machine."""
    for y in range(h):
        for x in range(w):
            e = min(x, y, w - 1 - x, h - 1 - y)
            if e < 2:
                col = RED
            elif e < 4:
                col = CREAM if (x + y) % 2 else RED
            elif e < 6:
                col = NAVY
            else:
                # |cx| + |cy| with cx, cy in [-1, 1], scaled by w*h
                v = abs(2 * x - w) * h + abs(2 * y - h) * w
                col = PURPLE if (v * 6 // (w * h)) % 2 else NAVY
                if (x // 4 + y // 4) % 5 == 0 and (x + y) % 2 == 0:
                    col = CREAM
            c.px(x0 + x, y0 + y, col)


def rug_large() -> Canvas:
    """96x48 like the mockup, lying on the bottom edge of a 3x2 canvas."""
    c = Canvas(96, 64)
    rug(c, 0, 16, 96, 48)
    return c


def rug_small() -> Canvas:
    c = Canvas(64, 32)
    rug(c, 8, 0, 48, 32)
    return c


RUG_LARGE = Prop("rug-large", rug_large, collides=False, footprint_h=2, underlay=True)
RUG_SMALL = Prop("rug-small", rug_small, collides=False, underlay=True)
