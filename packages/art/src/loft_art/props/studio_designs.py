"""M18 room signatures, drawn with the shared palette at native resolution."""

from ..grid import Canvas
from .base import Prop, part, place


def floor_speaker() -> Canvas:
    d = part(22, 47)
    d.rect(0, 0, 21, 46, "WOOD_3", cut=1)
    d.rect(3, 3, 18, 42, "GREY_1")
    for y, r in [(10, 4), (29, 7)]:
        d.rect(11 - r, y - r, 11 + r, y + r, "GREY_5", cut=3)
        d.rect(9, y - 2, 13, y + 2, "INK", cut=1)
    d.hline(3, 18, 44, "GOLD_PALE")
    return place(d, 32, 64)


def mixing_console() -> Canvas:
    d = part(94, 39)
    d.rect(0, 8, 93, 29, "GREY_3", cut=2)
    d.rect(0, 8, 4, 29, "WOOD_9")
    d.rect(89, 8, 93, 29, "WOOD_9")
    for x in range(8, 64, 7):
        d.rect(x, 10, x + 3, 13, "SKY")
        d.vline(x + 1, 17, 25, "GREY_9")
        d.rect(x, 20 + (x % 3), x + 3, 21 + (x % 3), "BONE")
    d.rect(66, 0, 86, 13, "GREY_5")
    d.rect(68, 2, 84, 11, "GLASS_1")
    for x in range(70, 83, 3):
        d.vline(x, 5 + (x % 4), 9, "LED_GREEN")
    for x in (4, 87):
        d.rect(x, 30, x + 2, 38, "GREY_9")
    return place(d, 96, 64)


def record_wall() -> Canvas:
    d = part(94, 48)
    d.rect(0, 0, 93, 47, "WOOD_3")
    for row in range(3):
        for col in range(8):
            x, y = 3 + 11 * col, 2 + 15 * row
            color = ("BURGUNDY_5", "MINT", "AMBER", "VIOLET", "SKY", "BONE", "PINK", "WOOD_9")[
                (col + row * 3) % 8
            ]
            d.rect(x, y, x + 8, y + 11, color)
            d.rect(x + 2, y + 3, x + 6, y + 7, "GREY_1", cut=1)
            d.px(x + 4, y + 5, "BONE")
        d.hline(1, 92, 14 + 15 * row, "WOOD_10")
    return place(d, 96, 64, top=4)


def dj_counter() -> Canvas:
    d = part(94, 30)
    d.rect(0, 10, 93, 29, "WOOD_3")
    d.rect(2, 16, 91, 26, "WOOD_7")
    for x in range(7, 90, 8):
        d.vline(x, 17, 25, "WOOD_5")
    d.rect(0, 7, 93, 12, "WOOD_10")
    for x in (7, 63):
        d.rect(x, 0, x + 24, 7, "GREY_5")
        d.rect(x + 3, 1, x + 13, 6, "INK", cut=2)
        d.px(x + 8, 3, "PINK")
        d.vline(x + 19, 1, 5, "GREY_13")
    d.rect(37, 1, 55, 7, "GREY_2")
    for x in range(39, 54, 4):
        d.vline(x, 2, 6, "GREY_9")
    return place(d, 96, 32)


def amplifier() -> Canvas:
    d = part(26, 29)
    d.rect(7, 0, 18, 2, "GREY_9")
    d.rect(0, 3, 25, 28, "GREY_2", cut=1)
    d.rect(2, 9, 23, 25, "GREY_5")
    for y in range(10, 25, 3):
        for x in range(3, 23, 3):
            d.px(x, y, "GREY_7")
    for x in (4, 9, 14, 20):
        d.px(x, 5, "GOLD_PALE")
    return place(d, 32, 32)


def drums() -> Canvas:
    d = part(62, 49)
    for x in (6, 52):
        d.vline(x, 7, 43, "GREY_9")
        d.hline(x - 4, x + 4, 44, "GREY_9")
        d.rect(x - 5, 4, x + 5, 7, "AMBER", cut=1)
    for x, y, w in [(13, 13, 14), (34, 13, 14), (20, 27, 24)]:
        d.rect(x, y, x + w, y + 17, "BURGUNDY_3", cut=3)
        d.rect(x + 2, y + 2, x + w - 2, y + 14, "BURGUNDY_5", cut=3)
        d.hline(x + 3, x + w - 3, y + 2, "GREY_13")
        d.rect(x + 5, y + 5, x + w - 5, y + 11, "GREY_2", cut=2)
    d.hline(12, 47, 47, "GREY_9")
    return place(d, 64, 64)


def stage() -> Canvas:
    d = part(126, 62)
    d.rect(0, 0, 125, 61, "WOOD_3")
    d.rect(1, 1, 124, 49, "WOOD_5")
    for y in range(2, 49, 8):
        d.hline(1, 124, y, "WOOD_7")
        for x in range(10 + (y % 3) * 12, 125, 32):
            d.vline(x, y, min(y + 7, 49), "WOOD_3")
    d.hline(1, 124, 51, "WOOD_10")
    for x in range(3, 124, 8):
        d.vline(x, 54, 59, "WOOD_1")
    return place(d, 128, 64)


FLOOR_SPEAKER = Prop("floor-speaker", floor_speaker, collides=True)
MIXING_CONSOLE = Prop("mixing-console", mixing_console, collides=True)
RECORD_WALL = Prop("record-wall", record_wall, collides=False, wall_mounted=True, kind="wall-decor")
DJ_COUNTER = Prop("turntable-counter", dj_counter, collides=True)
AMPLIFIER = Prop("amplifier", amplifier, collides=True)
DRUMS = Prop("drum-kit", drums, collides=True, footprint_w=2)
STAGE = Prop("stage-platform", stage, collides=False, underlay=True)
TILES = (FLOOR_SPEAKER, MIXING_CONSOLE, RECORD_WALL, DJ_COUNTER, AMPLIFIER, DRUMS, STAGE)
