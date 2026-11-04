"""Café table and the booth coffee table."""

from __future__ import annotations

from ..grid import Canvas
from .base import Prop, part, place


def cafe_table() -> Canvas:
    d = part(24, 16)
    d.rect(0, 0, 23, 8, "WOOD_9", cut=1)
    d.rect(1, 0, 22, 1, "WOOD_10")
    for x in (2, 20):
        d.rect(x, 9, x + 1, 15, "WOOD_5")
    d.rect(5, 2, 8, 5, "PAPER_WARM")  # cup
    d.rect(14, 2, 18, 4, "VIOLET")  # LP sleeve
    return place(d, 32, 32)


def coffee_table() -> Canvas:
    d = part(56, 14)
    d.rect(0, 0, 55, 9, "WOOD_7", cut=1)
    d.rect(1, 0, 54, 1, "WOOD_9")
    for x in (2, 52):
        d.rect(x, 10, x + 1, 13, "WOOD_4")
    d.rect(6, 2, 13, 6, "PAPER_LILAC")  # book
    d.rect(44, 3, 48, 6, "PINK", cut=1)  # snack bowl
    return place(d, 64, 32)


CAFE_TABLE = Prop("cafe-table", cafe_table, collides=True)
COFFEE_TABLE = Prop("coffee-table", coffee_table, collides=True)
