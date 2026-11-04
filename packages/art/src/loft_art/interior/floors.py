"""Floor tiles: wood planks, red carpet, carpet runner with gold edges, booth
floor. Every pattern repeats with a period dividing 32, so tiles tile
seamlessly; speckles come from a seeded ``random.Random``."""

from __future__ import annotations

import random

from ..grid import TILE, Canvas

PLANK = 8  # plank height in px
RUNNER_EDGE = 16  # first gold row/column of a runner edge, measured from the wood side
_LAST = TILE - 1


def wood(seed: int) -> Canvas:
    """Wood planks (corridor, studio): 4 planks per tile, joints staggered."""
    rnd = random.Random(1000 + seed)
    c = Canvas(TILE, TILE)
    c.fill("WOOD_8")
    for row in range(TILE // PLANK):
        y0 = row * PLANK
        c.hline(0, _LAST, y0, "WOOD_5")
        joint = (row * 11 + 5 + seed * 7) % TILE
        c.vline(joint, y0, y0 + PLANK - 1, "WOOD_5")
        for _ in range(3):
            gx, gy = rnd.randrange(TILE), y0 + rnd.randrange(2, PLANK - 1)
            color = "WOOD_9" if rnd.random() < 0.6 else "WOOD_6"
            for k in range(rnd.randrange(3, 7)):
                if gx + k < TILE and gx + k != joint:
                    c.px(gx + k, gy, color)
    return c


def paint_carpet(c: Canvas, x0: int, y0: int, x1: int, y1: int, seed: int) -> None:
    """Red LP-bar carpet weave over the inclusive rectangle (tile coords)."""
    rnd = random.Random(2000 + seed)
    for y in range(TILE):
        for x in range(TILE):
            speckle = rnd.random() < 0.03  # drawn for every pixel: same stream per seed
            if not (x0 <= x <= x1 and y0 <= y <= y1):
                continue
            color = "BURGUNDY_2" if (x * 3 + y * 5) % 8 == 0 else "BURGUNDY_3"
            c.px(x, y, "BURGUNDY_4" if speckle else color)


def carpet(seed: int) -> Canvas:
    c = Canvas(TILE, TILE)
    paint_carpet(c, 0, 0, _LAST, _LAST, seed)
    return c


def runner(
    *, top: bool = False, bottom: bool = False, left: bool = False, right: bool = False
) -> Canvas:
    """Carpet runner edge piece on wood planks. ``top`` means the runner's top
    edge runs through this tile (wood above, carpet below), and so on. The
    middle of a runner is plain ``carpet``."""
    c = wood(0)
    e = RUNNER_EDGE
    x0, x1 = (e, _LAST) if left else (0, _LAST)
    x0, x1 = (x0, _LAST - e) if right else (x0, x1)
    y0, y1 = (e, _LAST) if top else (0, _LAST)
    y0, y1 = (y0, _LAST - e) if bottom else (y0, y1)
    c.rect(x0, y0, x1, y1, "RUNNER_GOLD")
    paint_carpet(c, x0 + 2 * left, y0 + 2 * top, x1 - 2 * right, y1 - 2 * bottom, seed=0)
    return c


def booth(seed: int) -> Canvas:
    """Dark recording-booth carpet."""
    rnd = random.Random(3000 + seed)
    c = Canvas(TILE, TILE)
    for y in range(TILE):
        for x in range(TILE):
            fleck = rnd.random() < 0.02
            color = "GREY_4" if (x * 3 + y * 5) % 8 == 0 else "GREY_5"
            c.px(x, y, "GREY_6" if fleck else color)
    return c
