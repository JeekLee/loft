"""Small wall decor (each 32x32, wall-mounted, no collision): sconce fixture
(its glow is a ``light`` map object, never painted), album frames (palette
swaps), music-note decal, blank floor sign plate (the engine draws "2F")."""

from __future__ import annotations

from ..grid import Canvas
from ..outline import outline
from ..recolor import recolor

ALBUM_COLORS = {
    "pink": "PINK",
    "blue": "SKY",
    "yellow": "WARM_LIGHT",
    "violet": "VIOLET",
    "mint": "MINT",
}


def sconce() -> Canvas:
    c = Canvas(32, 32)
    c.rect(12, 3, 19, 9, "LAMP_GLOW", cut=2)
    c.rect(14, 10, 17, 12, "WOOD_7")
    return outline(c)


def album_frame(color: str = "pink") -> Canvas:
    c = Canvas(32, 32)
    c.rect(3, 3, 28, 28, "WOOD_9")
    c.rect(5, 5, 26, 26, "PINK")
    c.rect(11, 11, 20, 20, "INK", cut=3)
    c.rect(15, 15, 16, 16, "PINK")
    sprite = outline(c, "OUTLINE_WARM")
    if color != "pink":
        sprite = recolor(sprite, {"PINK": ALBUM_COLORS[color]})
    return sprite


def music_note() -> Canvas:
    c = Canvas(32, 32)
    c.vline(17, 9, 18, "PINK")
    c.rect(17, 9, 20, 10, "PINK")
    c.rect(14, 15, 17, 18, "PINK", cut=1)
    return outline(c)


def floor_sign() -> Canvas:
    c = Canvas(32, 32)
    c.rect(5, 9, 26, 22, "VIOLET", cut=1)
    return outline(c)
