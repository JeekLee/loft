"""Elevator (64x64, wall-mounted): closed steel doors, floor indicator with
an amber light, pink call button. Stands on the two lower wall rows."""

from __future__ import annotations

from ..grid import Canvas
from ..outline import outline

W, H = 64, 64


def elevator() -> Canvas:
    c = Canvas(W, H)
    c.rect(1, 1, W - 2, H - 1, "GREY_6")  # frame
    c.hline(1, W - 2, 1, "GREY_7")
    c.rect(10, 4, W - 11, 8, "INK")  # floor indicator
    c.rect(W // 2 - 3, 6, W // 2 + 2, 6, "AMBER")
    c.rect(6, 11, W // 2 - 1, H - 1, "GREY_10")  # left door
    c.rect(W // 2, 11, W - 7, H - 1, "GREY_9")  # right door
    c.vline(7, 12, H - 1, "GREY_11")
    c.vline(W // 2 - 1, 11, H - 1, "GREY_5")  # seam
    c.hline(6, W - 7, 10, "GREY_5")
    c.rect(W - 5, 34, W - 4, 37, "PINK")  # call button
    return outline(c)
