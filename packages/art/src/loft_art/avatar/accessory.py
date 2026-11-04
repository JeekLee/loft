"""Accessory layer: glasses, headphones, beanie, cap (``none`` has no sheet).

Head-local like hair. Only glasses come near the eyes, and even they leave
the eye pixel itself clear (the lens shows beside it).
"""

from __future__ import annotations

from collections.abc import Callable

from .canvas import HeadPen

FRAME = "GREY_2"
LENS = "GLASS_3"
HEADPHONE_BAND = "GREY_7"  # light enough to show on black hair


def _glasses(h: HeadPen, facing: str) -> None:
    if facing == "down":
        for x0 in (10, 18):
            h.rect(x0, 7, x0 + 3, 10, FRAME)
            h.rect(x0 + 1, 8, x0 + 2, 9, None)
        h.rect(11, 8, 11, 9, LENS)  # lens beside each eye (eyes at x 12 / 19)
        h.rect(20, 8, 20, 9, LENS)
        h.rect(14, 8, 17, 8, FRAME)  # bridge
    elif facing == "right":
        h.rect(18, 7, 21, 10, FRAME)
        h.rect(19, 8, 20, 9, None)
        h.rect(19, 8, 19, 9, LENS)  # eye at x 20
        h.rect(15, 8, 17, 8, FRAME)  # arm to the ear
    # from behind the glasses are hidden


def _headphones(h: HeadPen, facing: str) -> None:
    band, hi, cup, cup_shade = HEADPHONE_BAND, "GREY_9", "PINK", "OUTFIT_PINK_SHADE"
    if facing in ("down", "up"):
        h.rect(9, -1, 22, -1, band)
        h.rect(11, -1, 14, -1, hi)
        h.rect(8, 0, 8, 5, band)
        h.rect(23, 0, 23, 5, band)
        # follow the skull's rounded top so no gap is trapped under the band
        h.points(((9, 0), (10, 0), (9, 1), (21, 0), (22, 0), (22, 1)), band)
        h.rect(6, 5, 8, 11, cup)  # square cups: a notched corner traps an
        h.rect(23, 5, 25, 11, cup)  # outline pixel against hair
        h.rect(8, 6, 8, 10, cup_shade)
        h.rect(23, 6, 23, 10, cup_shade)
    else:
        h.rect(11, -1, 19, -1, band)
        h.rect(12, -1, 14, -1, hi)
        h.rect(15, 0, 16, 5, band)
        h.rect(14, 5, 17, 11, cup, cut=1)  # over the ear, eye at x 20 stays clear
        h.rect(14, 6, 14, 10, cup_shade)


def _beanie(h: HeadPen, facing: str) -> None:
    """Knit: tall rounded dome, ribbed fold-up cuff, white pom-pom."""
    shade, base, light = "OUTFIT_GREEN_SHADE", "OUTFIT_GREEN", "OUTFIT_GREEN_LIGHT"
    x0, x1 = (8, 23) if facing != "right" else (7, 22)
    h.rect(x0, -2, x1, 3, base, cut=4)
    h.rect(x0 + 3, -1, x0 + 5, -1, light)
    h.rect(x0 - 1 if facing != "right" else x0, 3, x1 + 1 if facing != "right" else x1, 5, light)
    for x in range(x0, x1 + 1, 2):  # ribs
        h.rect(x, 3, x, 5, shade)
    pom = 14 if facing != "right" else 13
    h.rect(pom, -3, pom + 3, -2, "PAPER", cut=1)
    h.px(pom + 1, -2, "BONE")


def _cap(h: HeadPen, facing: str) -> None:
    """Baseball cap: low flat crown with a top button and front panel, and a
    dark stiff brim (seen from the front as a wide band, from the side as a
    bill sticking out)."""
    shade, base, light = "OUTFIT_BLUE_SHADE", "OUTFIT_BLUE", "OUTFIT_BLUE_LIGHT"
    brim = "PANTS"
    h.rect(8, -1, 23, 4, base, cut=2)
    h.rect(15, -1, 16, -1, shade)  # button
    if facing == "down":
        h.rect(12, 0, 19, 3, "PAPER")  # front panel
        h.rect(15, 1, 16, 2, "PINK")  # logo
        h.rect(7, 5, 24, 5, brim)
        h.rect(9, 6, 22, 6, brim)
        h.rect(8, 4, 23, 4, shade)
    elif facing == "right":
        h.rect(17, 0, 22, 3, "PAPER")
        h.rect(20, 1, 21, 2, "PINK")
        h.rect(19, 4, 27, 5, brim, cut=1)
        h.rect(8, 4, 18, 4, shade)
    else:
        h.rect(10, 1, 13, 1, light)
        h.rect(13, 4, 18, 4, shade)  # back strap
        h.rect(14, 3, 17, 3, "PAPER")


# (id, draw) — ids are a stable contract; append only. "none" has no sheet.
ACCESSORIES: tuple[tuple[str, Callable[[HeadPen, str], None]], ...] = (
    ("glasses", _glasses),
    ("headphones", _headphones),
    ("beanie", _beanie),
    ("cap", _cap),
)
