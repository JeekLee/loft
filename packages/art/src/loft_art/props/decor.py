"""Small decor: pig figure, coffee machine, potted plant, wire basket,
air conditioner, bass trap."""

from __future__ import annotations

import functools

from ..grid import Canvas
from .base import Prop, part, place


def pig() -> Canvas:
    d = part(22, 15)
    d.rect(1, 3, 18, 11, "PIG", cut=3)
    d.rect(15, 4, 20, 9, "PIG", cut=2)
    d.rect(19, 6, 21, 8, "PIG_SHADE")  # snout
    for x in (3, 7, 12, 16):
        d.rect(x, 12, x + 1, 14, "PIG_SHADE")
    d.px(17, 5, "INK")
    d.rect(4, 1, 6, 2, "PIG_SHADE")  # ear
    return place(d, 32, 32)


def coffee_machine() -> Canvas:
    d = part(22, 18)
    d.fill("GREY_11")
    d.rect(2, 2, 19, 6, "GREY_4")
    for x in (4, 13):
        d.rect(x, 9, x + 3, 13, "GREY_2")
    d.hline(0, 21, 17, "GREY_9")
    d.px(17, 3, "MINT")
    return place(d, 32, 32)


@functools.cache
def potted_plant() -> Canvas:
    """Shared by the LP bar and studio tilesets; cached, so drawn once per
    process (treat the returned canvas as read-only)."""
    c = part(32, 32)
    c.rect(11, 23, 20, 30, "POT_1", cut=1)
    c.rect(11, 23, 20, 24, "POT_2")
    for cx, cy, r in ((16, 13, 6), (11, 16, 4), (21, 16, 4), (16, 7, 3)):
        for y in range(cy - r, cy + r + 1):
            for x in range(cx - r, cx + r + 1):
                if (x - cx) ** 2 + (y - cy) ** 2 <= r * r:
                    leaf = "LEAF_1" if (x - cx) + (y - cy) > r // 2 else "LEAF_2"
                    c.px(x, y, leaf)
    return place(c, 32, 32, x=0, top=0)


def wire_basket() -> Canvas:
    d = part(16, 12)
    for y in range(0, 12, 3):
        d.hline(0, 15, y, "GREY_2")
    d.hline(0, 15, 11, "GREY_2")
    for x in range(0, 16, 3):
        d.vline(x, 0, 11, "GREY_2")
    d.vline(15, 0, 11, "GREY_2")
    d.rect(1, 1, 14, 2, "BONE")  # papers / sleeves inside
    return place(d, 32, 32)


def air_conditioner() -> Canvas:
    d = part(40, 14)
    d.rect(0, 0, 39, 13, "GREY_14", cut=1)
    d.rect(2, 9, 37, 10, "GREY_11")
    d.px(35, 3, "LED_GREEN")
    return place(d, 64, 32)


def bass_trap() -> Canvas:
    d = part(14, 40)
    d.fill("DUSK_3")
    for y in range(2, 38, 4):
        d.rect(2, y, 11, y + 1, "WALL_PLUM_1")
    return place(d, 32, 64)


PIG = Prop("pig", pig, collides=False, kind="wall-decor", wall_mounted=True)
COFFEE_MACHINE = Prop(
    "coffee-machine", coffee_machine, collides=False, kind="wall-decor", wall_mounted=True
)
POTTED_PLANT = Prop("potted-plant", potted_plant, collides=True)
WIRE_BASKET = Prop("wire-basket", wire_basket, collides=True)
AIR_CONDITIONER = Prop(
    "air-conditioner", air_conditioner, collides=False, kind="wall-decor", wall_mounted=True
)
BASS_TRAP = Prop("bass-trap", bass_trap, collides=True)
