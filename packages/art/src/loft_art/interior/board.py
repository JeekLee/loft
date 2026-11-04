"""Bulletin board (32x32, wall-mounted): cork with pinned notes."""

from __future__ import annotations

from ..grid import Canvas
from ..outline import outline

_NOTES = (
    (5, 7, 12, 15, "PAPER_LILAC"),
    (15, 7, 25, 13, "PAPER_YELLOW"),
    (7, 17, 14, 23, "SKY_PALE"),
    (17, 15, 25, 23, "PINK_PALE"),
)


def bulletin_board() -> Canvas:
    c = Canvas(32, 32)
    c.rect(1, 4, 30, 27, "WOOD_6")
    c.rect(3, 6, 28, 25, "TAN_3")
    for x0, y0, x1, y1, color in _NOTES:
        c.rect(x0, y0, x1, y1, color)
        c.px((x0 + x1) // 2, y0, "PINK")
        for y in range(y0 + 2, y1, 2):
            c.hline(x0 + 1, x1 - 2, y, "GREY_9")
    return outline(c, "OUTLINE_WARM")
