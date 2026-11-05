"""Seats: bar stool, café chairs, booth and leather sofas, corridor bench,
studio desk chair. Seats collide like any furniture (ruling R18): sitting is an
interaction from a 4-adjacent walkable tile, the map `seat` object sits on it."""

from __future__ import annotations

from ..grid import Canvas
from .base import Prop, part, place


def bar_stool() -> Canvas:
    d = part(16, 20)
    d.rect(0, 0, 15, 4, "WOOD_10", cut=2)
    d.hline(2, 13, 1, "TAN_3")
    for x in (3, 12):
        d.vline(x, 5, 19, "WOOD_7")
    d.hline(3, 12, 13, "WOOD_7")  # foot ring
    return place(d, 32, 32)


def cafe_chair() -> Canvas:
    """Side view, facing right (back rest on the left)."""
    d = part(12, 15)
    d.rect(0, 0, 2, 9, "WOOD_7")
    d.rect(0, 5, 11, 9, "WOOD_9")
    d.hline(3, 11, 5, "WOOD_10")
    d.vline(1, 10, 14, "WOOD_5")
    d.vline(10, 10, 14, "WOOD_5")
    return place(d, 32, 32, x=12)


def sofa(width: int, base: str, shade: str, light: str, blanket_x: tuple[int, int]) -> Canvas:
    """Sofa facing the room: arms, two seat cushions, front skirt, blanket."""
    d = part(width, 34)
    w = width
    d.rect(0, 4, w - 1, 30, shade, cut=2)  # body
    d.rect(6, 4, w - 7, 17, base, cut=1)  # seat cushions
    d.vline(6 + (w - 12) // 2, 4, 17, shade)
    d.hline(8, w - 9, 5, light)
    d.hline(8, w - 9, 6, light)
    d.rect(0, 0, 5, 30, base, cut=2)  # arms
    d.rect(w - 6, 0, w - 1, 30, base, cut=2)
    d.rect(2, 18, w - 3, 30, shade)  # front skirt
    d.hline(2, w - 3, 18, light)
    d.hline(2, w - 3, 19, light)
    bx0, bx1 = blanket_x  # knitted blanket with a chevron pattern
    d.rect(bx0, 6, bx1, 26, "GREY_5")
    for y in range(8, 26, 6):
        for x in range(bx0 + 3, bx1 - 2, 6):
            d.px(x, y, "GREY_9")
            d.px(x + 1, y + 1, "GREY_9")
            d.px(x + 2, y, "GREY_9")
    for x in (4, w - 7):  # feet
        d.rect(x, 31, x + 2, 33, "GREY_1")
    return d


def booth_sofa() -> Canvas:
    return place(sofa(92, "BURGUNDY_5", "BURGUNDY_3", "BURGUNDY_6", (30, 60)), 96, 64)


def leather_sofa() -> Canvas:
    return place(sofa(62, "TAN_3", "TAN_2", "TAN_4", (30, 52)), 64, 64)


def corridor_bench() -> Canvas:
    d = part(56, 16)
    d.rect(0, 0, 55, 4, "WOOD_9")
    d.rect(0, 0, 55, 1, "WOOD_10")
    d.rect(0, 5, 55, 8, "BURGUNDY_5")
    for x in (3, 51):
        d.rect(x, 9, x + 1, 15, "WOOD_5")
    return place(d, 64, 32)


def desk_chair() -> Canvas:
    """Studio stool seen from behind (the sitter faces the desk)."""
    d = part(14, 17)
    d.rect(0, 0, 13, 5, "GREY_1", cut=2)
    d.rect(2, 1, 11, 2, "GREY_5")
    d.rect(5, 6, 6, 15, "GREY_9")
    d.hline(1, 12, 16, "GREY_9")
    return place(d, 32, 32)


BAR_STOOL = Prop("bar-stool", bar_stool, collides=True, seat_facing="up", seat_y=13)
CAFE_CHAIR_RIGHT = Prop(
    "cafe-chair-facing-right", cafe_chair, collides=True, seat_facing="right", seat_y=22
)
CAFE_CHAIR_LEFT = Prop(
    "cafe-chair-facing-left",
    lambda: cafe_chair().flipped(),
    collides=True,
    seat_facing="left",
    seat_y=22,
)
BOOTH_SOFA = Prop("booth-sofa", booth_sofa, collides=True, seat_facing="down", seat_y=48)
CORRIDOR_BENCH = Prop(
    "corridor-bench", corridor_bench, collides=True, seat_facing="down", seat_y=19
)
LEATHER_SOFA = Prop("leather-sofa", leather_sofa, collides=True, seat_facing="down", seat_y=48)
DESK_CHAIR = Prop("desk-chair", desk_chair, collides=True, seat_facing="up", seat_y=16)
