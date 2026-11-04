"""Lamp bodies only — glow is a ``light`` map object, never drawn."""

from __future__ import annotations

from ..grid import Canvas
from .base import Prop, part, place


def pendant_flower() -> Canvas:
    d = part(19, 22)
    d.vline(9, 0, 10, "GREY_2")
    for cx, cy in ((9, 14), (5, 16), (13, 16), (7, 19), (11, 19), (9, 17)):
        d.rect(cx - 3, cy - 2, cx + 3, cy + 2, "PAPER_WARM", cut=2)
    d.rect(7, 15, 11, 18, "LAMP_WHITE")
    return place(d, 32, 32, top=0)


def pendant_dome() -> Canvas:
    d = part(15, 18)
    d.vline(7, 0, 9, "GREY_2")
    d.rect(1, 10, 13, 17, "LAMP_YELLOW", cut=4)
    d.hline(3, 11, 16, "LAMP_WHITE")
    d.hline(3, 11, 17, "LAMP_WHITE")
    return place(d, 32, 32, top=0)


def rail_light() -> Canvas:
    """Ceiling track with four spot heads."""
    w = 126
    d = part(w, 8)
    d.hline(0, w - 1, 0, "GREY_1")
    d.hline(0, w - 1, 1, "GREY_1")
    for x in range(10, w - 8, 35):
        d.rect(x, 2, x + 5, 6, "GREY_1", cut=1)
        d.rect(x + 1, 6, x + 4, 7, "LAMP_GLOW")
    return place(d, 128, 32, top=1)


def floor_lamp() -> Canvas:
    d = part(12, 53)
    d.rect(0, 0, 11, 7, "PAPER_WARM", cut=2)
    d.hline(1, 10, 6, "TAN_5")
    d.hline(1, 10, 7, "TAN_5")
    d.rect(5, 8, 6, 50, "GREY_3")
    d.rect(1, 51, 10, 52, "GREY_3")
    return place(d, 32, 64)


def mood_lamp() -> Canvas:
    """Small RGB cube lamp on the floor (studio corner)."""
    d = part(8, 8)
    d.rect(1, 0, 6, 5, "MAGENTA", cut=1)
    d.hline(2, 4, 1, "PINK_PALE")
    d.rect(0, 6, 7, 7, "GREY_1")
    return place(d, 32, 32)


PENDANT_FLOWER = Prop(
    "pendant-flower",
    pendant_flower,
    collides=False,
    kind="wall-decor",
    wall_mounted=True,
    ceiling=True,
)
PENDANT_DOME = Prop(
    "pendant-dome", pendant_dome, collides=False, kind="wall-decor", wall_mounted=True, ceiling=True
)
RAIL_LIGHT = Prop(
    "rail-light", rail_light, collides=False, kind="wall-decor", wall_mounted=True, ceiling=True
)
FLOOR_LAMP = Prop("floor-lamp", floor_lamp, collides=True)
MOOD_LAMP = Prop("mood-lamp", mood_lamp, collides=False)
