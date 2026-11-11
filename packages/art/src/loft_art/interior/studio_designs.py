"""Distinct M18 room materials; deterministic, seamless 32px surfaces."""

from ..grid import TILE, Canvas


def floor(design: str, variant: int) -> Canvas:
    c = Canvas(TILE, TILE)
    base = {"listening": "TAN_2", "recording": "GREY_2", "vinyl": "WOOD_2", "live": "GREY_7"}[
        design
    ]
    c.fill(base)
    for y in range(TILE):
        for x in range(TILE):
            if design == "listening" and (x + 2 * y + variant) % 7 == 0:
                c.px(x, y, "TAN_3" if (x + y) % 3 else "TAN_1")
            elif design == "recording" and (x * 3 + y * 5 + variant) % 31 == 0:
                c.px(x, y, "GREY_3")
            elif design == "live" and (x * 13 + y * 7 + variant) % 53 == 0:
                c.px(x, y, "GREY_8" if x % 2 else "GREY_6")
    if design == "vinyl":
        for y in (0, 8, 16, 24):
            c.hline(0, 31, y, "WOOD_1")
            c.vline((y * 3 + variant * 11) % 32, y, y + 7, "WOOD_4")
            c.hline(4, 17, y + 3, "WOOD_3")
    if design == "live":
        c.hline(0, 31, 0, "GREY_6")
        c.vline(0, 0, 31, "GREY_6")
    return c


def wall(design: str, *, top: bool) -> Canvas:
    c = Canvas(TILE, TILE)
    base = {
        "listening": "WALL_CREAM_3",
        "recording": "GREY_2",
        "vinyl": "WOOD_2",
        "live": "GREY_5",
    }[design]
    c.fill(base)
    if design == "listening":
        for x in range(0, 32, 8):
            c.vline(x, 0, 31, "WALL_CREAM_2")
        if not top:
            c.rect(0, 16, 31, 31, "WOOD_5")
            c.hline(0, 31, 16, "WOOD_10")
            for x in range(2, 32, 8):
                c.vline(x, 18, 31, "WOOD_3")
    elif design == "recording":
        for y in range(0, 32, 8):
            for x in range(0, 32, 8):
                c.rect(x + 1, y + 1, x + 6, y + 6, "GREY_4")
                c.hline(x + 1, x + 6, y + 1, "GREY_6")
                c.vline(x + 1, y + 1, y + 6, "GREY_5")
                c.hline(x + 2, x + 5, y + 5, "GREY_1")
    elif design == "vinyl":
        for x in (0, 16):
            c.vline(x, 0, 31, "WOOD_1")
            c.vline(x + 2, 0, 31, "WOOD_4")
        if not top:
            c.hline(0, 31, 28, "GOLD_PALE")
            c.rect(0, 29, 31, 31, "WOOD_1")
    else:
        for y in (0, 16):
            c.hline(0, 31, y, "GREY_3")
            c.vline(8 if y == 0 else 24, y, y + 15, "GREY_3")
        if not top:
            c.rect(0, 28, 31, 31, "GREY_2")
    if top:
        c.hline(0, 31, 0, "OUTLINE")
        c.hline(0, 31, 2, "WOOD_10" if design == "listening" else "GREY_4")
    return c
