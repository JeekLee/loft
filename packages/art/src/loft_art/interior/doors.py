"""Doors (32x64, wall-mounted, on the two lower wall rows).

Studio doors carry a BLANK nameplate (the engine draws the studio name,
ruling R7) and come in three states, one sprite per state
(``doorState`` property):

- ``occupied``: warm wood, lit colored plate;
- ``locked``: warm wood, colored plate, brass padlock;
- ``empty``: dark wood, dark blank plate.

Plate colors are palette swaps of the violet master (violet, mint, amber,
pink). The hall's public studio doors have number plates 1 and 2. The glass
door is the studio's exit door (studio-scene mockup).
"""

from __future__ import annotations

from ..grid import Canvas
from ..outline import outline
from ..recolor import recolor

W, H = 32, 64
PLATE = (5, 6, 26, 13)  # x0, y0, x1, y1 of a studio nameplate
PLATE_CENTER = (15, 9)
PHOTO_RECT = (6, 18, 20, 20)  # x, y, width, height inside the one-pixel frame
PLATE_COLORS = ("violet", "mint", "amber", "pink", "sky", "orange", "leaf", "bone")
_PLATE_PALETTE = {
    "violet": "VIOLET",
    "mint": "MINT",
    "amber": "AMBER",
    "pink": "PINK",
    "sky": "SKY",
    "orange": "ORANGE",
    "leaf": "LEAF_3",
    "bone": "BONE",
}
DOOR_STATES = ("occupied", "locked", "empty")


def _leaf(c: Canvas, wood: str, panel: str, panel_y1: int) -> None:
    c.rect(0, 0, W - 1, H - 1, "DOOR_FRAME")
    c.rect(3, 3, W - 4, H - 1, wood)
    c.rect(5, 18, W - 6, panel_y1, panel)
    c.rect(W - 7, 40, W - 6, 41, "GOLD_PALE")  # handle


def studio_door(state: str, plate: str = "violet", *, customized: bool = True) -> Canvas:
    if state not in DOOR_STATES:
        raise ValueError(f"unknown door state {state!r}")
    c = Canvas(W, H)
    if state == "empty":
        _leaf(c, "DOORWOOD_1", "DOORWOOD_2", 38)
        c.rect(*PLATE, "GREY_4", cut=1)
        c.rect(PLATE[0] + 1, PLATE[1] + 1, PLATE[2] - 1, PLATE[3] - 1, "GREY_3")
        return outline(c)
    _leaf(c, "WOOD_7", "WOOD_8", 38)
    if customized:
        c.rect(5, 17, 26, 38, "OUTLINE")
        c.rect(6, 18, 25, 37, "WOOD_8")
    c.rect(*PLATE, "VIOLET", cut=1)
    if state == "locked":
        cx = W // 2
        c.rect(cx - 2, 41, cx + 1, 43, "GOLD")  # shackle
        c.rect(cx - 1, 42, cx, 43, "WOOD_7")
        c.rect(cx - 3, 44, cx + 2, 49, "GOLD")  # body
        c.px(cx - 1, 46, "WOOD_4")  # keyhole
        c.px(cx - 1, 47, "WOOD_4")
    sprite = outline(c)
    if plate != "violet":
        sprite = recolor(sprite, {"VIOLET": _PLATE_PALETTE[plate]})
    return sprite


def validate_photo_window(canvas: Canvas) -> None:
    """Refuse a filled door whose published photo area lacks its OUTLINE frame."""
    x, y, width, height = PHOTO_RECT
    for yy in range(y - 1, y + height + 1):
        for xx in range(x - 1, x + width + 1):
            if (xx in (x - 1, x + width) or yy in (y - 1, y + height)) and canvas.get(
                xx, yy
            ) != "OUTLINE":
                raise ValueError("door photo window frame must be one pixel of OUTLINE")


_DIGITS = {
    1: (".#.", "##.", ".#.", ".#.", "###"),
    2: ("##.", "..#", ".#.", "#..", "###"),
}


def public_studio_door(number: int) -> Canvas:
    """1F hall public studio door with its number plate."""
    c = Canvas(W, H)
    _leaf(c, "WOOD_7", "WOOD_8", 30)
    c.rect(5, 5, W - 6, 30, "WOOD_8")
    c.rect(W // 2 - 5, 7, W // 2 + 4, 15, "VIOLET", cut=1)
    for yy, row in enumerate(_DIGITS[number]):
        for xx, ch in enumerate(row):
            if ch == "#":
                c.px(W // 2 - 1 + xx, 9 + yy, "INK")
    return outline(c)


def glass_door() -> Canvas:
    """Studio exit door: white frame, glass with glints, a pinned calendar."""
    c = Canvas(W, H)
    top = 8
    c.rect(0, top, W - 1, H - 1, "GREY_14")
    c.rect(4, top + 4, W - 5, H - 1, "GLASS_2")
    for i in range(10):
        y = top + 26 - i * 2
        c.px(6 + i, y, "GLASS_4")
        c.px(7 + i, y, "GLASS_4")
    c.rect(W - 6, top + 26, W - 4, top + 29, "GREY_9")  # handle
    c.rect(8, top + 12, 18, top + 20, "GREY_15")  # calendar
    c.rect(8, top + 12, 18, top + 13, "RED")
    for y in (top + 15, top + 17):
        c.hline(10, 16, y, "GREY_11")
    return outline(c)
