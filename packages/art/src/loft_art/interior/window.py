"""Night window (64x64, wall-mounted): city skyline, lit windows, moon."""

from __future__ import annotations

import random

from ..grid import Canvas
from ..outline import outline

W, H = 64, 64
X0, Y0, X1, Y1 = 8, 2, 55, 61  # window rectangle, frame included
_LIGHTS = ("WARM_LIGHT", "AMBER", "SKY_PALE")


def night_window() -> Canvas:
    rnd = random.Random(7)
    c = Canvas(W, H)
    c.rect(X0, Y0, X1, Y1, "DOOR_FRAME")
    ix0, iy0, ix1, iy1 = X0 + 2, Y0 + 2, X1 - 2, Y1 - 2
    c.rect(ix0, iy0, ix1, iy1, "NIGHT_1")
    x = ix0
    while x < ix1:
        bw, bh = rnd.randint(4, 9), rnd.randint(8, iy1 - iy0 - 12)
        x1 = min(x + bw, ix1)
        top = iy1 - bh
        c.rect(x, top, x1, iy1, "NIGHT_2")
        for _ in range(bw * bh // 10):
            c.px(rnd.randint(x, x1), rnd.randint(top + 1, iy1 - 1), rnd.choice(_LIGHTS))
        x += bw + 1
    c.rect(ix1 - 9, iy0 + 3, ix1 - 5, iy0 + 7, "MOON", cut=1)
    for mx in (ix0 + (ix1 - ix0) // 3, ix0 + 2 * (ix1 - ix0) // 3):
        c.vline(mx, iy0, iy1, "DOOR_FRAME")
    c.hline(X0 - 1, X1 + 1, Y1, "WOOD_7")  # sill
    return outline(c)
