"""Back-bar bottle shelf, LP display shelf (wall) and the studio bookshelf."""

from __future__ import annotations

import random

from ..grid import Canvas
from .base import Prop, part, place

COVERS = ("PINK", "VIOLET", "AMBER", "MINT", "SKY", "PAPER_LILAC")


def back_shelf() -> Canvas:
    """Three planks of bottles, jars, cups and cans (seeded, so stable)."""
    d = part(90, 46)
    d.fill("WOOD_PANEL_DARK")
    rnd = random.Random(11)
    bottles = ("BOOK_GREEN", "BOOK_RUST", "BOOK_PURPLE", "GOLD_PALE", "WOOD_5")
    cans = ("PINK", "MINT", "AMBER")
    for y0 in (2, 16, 30):
        d.rect(1, y0 + 11, 88, y0 + 12, "WOOD_8")
        x = 2
        while x < 84:
            kind = rnd.choice(("jar", "bottle", "bottle", "cup", "can"))
            if kind == "jar":
                d.rect(x, y0 + 5, x + 4, y0 + 10, "BONE")
                d.hline(x, x + 4, y0 + 4, "GREY_6")
                x += 6
            elif kind == "bottle":
                col = rnd.choice(bottles)
                d.rect(x, y0 + 4, x + 2, y0 + 10, col)
                d.vline(x + 1, y0 + 2, y0 + 3, col)
                x += 4
            elif kind == "cup":
                d.rect(x, y0 + 8, x + 3, y0 + 10, "GREY_15")
                x += 5
            else:
                d.rect(x, y0 + 6, x + 3, y0 + 10, rnd.choice(cans))
                x += 5
    return place(d, 96, 64)


def lp_shelf() -> Canvas:
    """Wall rack of record sleeves in a colored grid (3 rows x 7)."""
    d = part(59, 30)
    d.fill("WOOD_3")
    for row in range(3):
        y0 = 2 + row * 9
        d.hline(1, 57, y0 + 7, "WOOD_6")
        for col in range(7):
            x = 3 + col * 8
            d.rect(x, y0, x + 6, y0 + 6, COVERS[(row + 2 * col) % len(COVERS)])
            d.rect(x + 2, y0 + 2, x + 4, y0 + 4, "GREY_1", cut=1)  # center hole
    return place(d, 64, 32)


def bookshelf() -> Canvas:
    """Studio shelf: books, a magazine, a vinyl crate, an audio interface."""
    d = part(28, 44)
    d.fill("WOOD_PANEL_DARK")
    for y0 in (2, 16, 30):
        d.rect(2, y0, 25, y0 + 11, "OUTLINE_WARM")
        d.hline(2, 25, y0 + 12, "WOOD_7")
    books = ("BOOK_RED", "BOOK_BLUE", "OUTFIT_MUSTARD", "LEAF_3", "BOOK_PURPLE", "PAPER")
    x = 3
    for i in range(12):
        bw = 2 + (i * 7) % 3
        bh = 7 + (i * 5) % 4
        d.rect(x, 13 - bh, x + bw - 1, 13, books[i % len(books)])
        x += bw + (1 if i % 4 == 3 else 0)
        if x > 22:
            break
    d.rect(4, 21, 12, 27, "RED_DEEP")  # magazine
    d.rect(15, 22, 24, 27, "GREY_1")  # vinyl crate
    for xx in range(16, 24, 2):
        d.vline(xx, 20, 21, "GREY_11")
    d.rect(4, 34, 12, 41, "GREY_4")  # audio interface
    d.rect(6, 36, 10, 39, "BOOK_GREEN")
    d.rect(15, 36, 24, 41, "DOORWOOD_1")  # boxes
    return place(d, 32, 64)


BACK_SHELF = Prop("back-shelf", back_shelf, collides=False, kind="wall-decor", wall_mounted=True)
LP_SHELF = Prop("lp-shelf", lp_shelf, collides=False, kind="wall-decor", wall_mounted=True)
BOOKSHELF = Prop("bookshelf", bookshelf, collides=True)
