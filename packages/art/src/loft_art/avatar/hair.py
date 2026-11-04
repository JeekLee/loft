"""Hair layer: six styles, drawn once in the plum ramp and palette-swapped
to the eight hair colors.

Shapes are head-local (y from the skull top, x in frame columns) and drawn
through a :class:`HeadPen`, so hair follows the head in every frame. No style
covers the eyes in any view: front fringes stop at row 7, side views keep the
face (x >= 17, rows >= 7) clear and the back hair behind the ear (x <= 15).
"""

from __future__ import annotations

from collections.abc import Callable
from functools import cache

from ..palette import HAIR_COLORS
from .canvas import HeadPen
from .pose import SKULL, SKULL_CUT, Point

MASTER = HAIR_COLORS["plum"]
B, S, L = MASTER.base, MASTER.shade, MASTER.light


@cache
def skull() -> frozenset[Point]:
    x0, y0, x1, y1 = SKULL
    return frozenset(
        (x, y)
        for y in range(y0, y1 + 1)
        for x in range(x0, x1 + 1)
        if min(x - x0, x1 - x) + min(y - y0, y1 - y) >= SKULL_CUT
    )


def _skull_where(h: HeadPen, keep: Callable[[int, int], bool], color: str = B) -> None:
    h.points(sorted(p for p in skull() if keep(*p)), color)


def _bumps(h: HeadPen, xs: range, y: int, color: str = B) -> None:
    """Pairs of pixels every third column (curly outline)."""
    for x in xs:
        h.rect(x, y, x + 1, y, color)


# -- front (facing down) ------------------------------------------------------


def _front(h: HeadPen, style: str) -> None:
    if style == "buzz":
        _skull_where(h, lambda x, y: y <= 3)
        h.rect(8, 4, 9, 4, B)
        h.rect(22, 4, 23, 4, B)
        h.rect(11, 1, 14, 1, L)
        return
    _skull_where(h, lambda x, y: y <= 5)
    h.rect(11, 1, 14, 1, L)
    if style in ("short", "ponytail", "curly"):
        h.rect(8, 5, 9, 10, B)  # sideburns
        h.rect(22, 5, 23, 10, B)
        for x in (11, 14, 17, 20):  # fringe tips
            h.px(x, 6, B)
    if style in ("bob", "long"):
        # the curtains meet the skull's cut chin corners: fill them, or a
        # swinging arm closes the gap into a trapped outline pixel
        h.px(10, 13, S)
        h.px(21, 13, S)
    if style == "bob":
        h.rect(7, 3, 9, 13, B, cut=1)
        h.rect(22, 3, 24, 13, B, cut=1)
        h.rect(10, 6, 21, 6, B)  # straight fringe
        h.rect(9, 9, 9, 13, S)
        h.rect(22, 9, 22, 13, S)
    if style == "long":
        h.rect(7, 4, 9, 17, B)
        h.rect(22, 4, 24, 17, B)
        h.rect(10, 13, 10, 17, B)  # over the shoulders, closing the
        h.rect(21, 13, 21, 17, B)  # shoulder notch between torso and arm
        h.rect(8, 18, 9, 18, B)  # tapered ends
        h.rect(22, 18, 23, 18, B)
        h.rect(9, 8, 9, 17, S)
        h.rect(22, 8, 22, 17, S)
        for x in (11, 14, 17, 20):
            h.px(x, 6, B)
    if style == "ponytail":
        # tail hanging behind the neck, peeking out below the hats
        h.rect(24, 8, 26, 14, B, cut=1)
        h.rect(24, 8, 24, 9, S)  # tie
        h.rect(25, 12, 25, 13, S)
    if style == "curly":
        _bumps(h, range(9, 23, 3), -1)
        for y in (2, 3, 5, 6, 8, 9):
            h.px(7, y, B)
            h.px(24, y, B)
        for x, y in ((10, 2), (13, 3), (17, 2), (20, 3), (15, 4)):
            h.px(x, y, L)


# -- side (facing right; face on the right, back of the head on the left) ----


def _side(h: HeadPen, style: str) -> None:
    if style == "buzz":
        _skull_where(h, lambda x, y: y <= 3 or (x <= 14 and y <= 11))
        h.rect(11, 1, 14, 1, L)
        return
    # the whole back of the head down to the nape, behind the ear (x 16)
    _skull_where(h, lambda x, y: y <= 5 or x <= 15)
    if style in ("short", "ponytail", "curly"):
        h.rect(11, 13, 15, 13, S)  # short nape
    else:  # bob, long: fuller, one pixel out from the skull
        h.rect(7, 3, 7, 13, B)
        h.rect(8, 10, 10, 13, B)  # fill the skull's cut corner (no trapped outline)
    h.rect(11, 1, 14, 1, L)
    h.px(18, 6, B)  # fringe tips, well above the eye
    h.px(21, 6, B)
    if style == "bob":
        h.rect(8, 13, 14, 13, S)
    if style == "long":
        # falls behind the shoulder down the back
        h.rect(8, 14, 14, 17, B)
        h.rect(9, 18, 13, 18, B)
        h.rect(13, 8, 13, 17, S)
        h.rect(10, 14, 10, 18, S)
    if style == "ponytail":
        h.rect(4, 4, 7, 7, B, cut=1)  # tail from the back of the crown...
        h.rect(3, 7, 6, 11, B, cut=1)  # ...hanging down and back
        h.rect(4, 12, 5, 13, B)
        h.rect(7, 4, 8, 6, S)  # tie
        h.rect(5, 8, 5, 11, S)
    if style == "curly":
        _bumps(h, range(9, 21, 3), -1)
        for y in (2, 3, 5, 6, 8, 9, 11):
            h.px(7, y, B)
        h.px(19, 6, B)
        h.px(22, 6, B)
        for x, y in ((10, 3), (13, 2), (11, 7), (17, 3)):
            h.px(x, y, L)


# -- back (facing up) ----------------------------------------------------------


def _back(h: HeadPen, style: str) -> None:
    """From behind. Hair below the skull stays inside x 10..21 (torso plus the
    inner arm column) and ends at row 17, above the hem in every pose."""
    if style == "buzz":
        _skull_where(h, lambda x, y: y <= 10)
        h.rect(11, 1, 15, 1, L)
        return
    _skull_where(h, lambda x, y: True)
    h.rect(11, 1, 15, 1, L)
    if style == "short":
        h.rect(10, 12, 21, 12, S)
    if style in ("bob", "long"):
        h.rect(7, 3, 7, 13, B)
        h.rect(24, 3, 24, 13, B)
        h.rect(8, 10, 23, 13, B)  # square off the skull's cut corners
    if style == "bob":
        h.rect(8, 13, 23, 13, S)  # blunt chin-length ends
        h.rect(7, 12, 7, 13, S)
        h.rect(24, 12, 24, 13, S)
    if style == "long":
        h.rect(10, 14, 21, 16, B)  # falls down the back, between the arms
        h.rect(11, 17, 20, 17, B)
        h.rect(7, 11, 7, 13, S)
        h.rect(24, 11, 24, 13, S)
        for x in (12, 16, 19):  # strands
            h.rect(x, 8, x, 16, S)
    if style == "ponytail":
        # strands drawn back from the temples to the tie, tail down the back
        for x, y in ((11, 2), (11, 3), (12, 4), (12, 5), (13, 6), (13, 7), (14, 8), (14, 9)):
            h.px(x, y, S)
            h.px(31 - x, y, S)
        h.rect(14, 10, 17, 10, S)  # tie
        h.rect(14, 11, 17, 16, B, cut=1)
        h.rect(15, 17, 16, 17, B)
        h.rect(15, 11, 16, 15, L)
    if style == "curly":
        _bumps(h, range(9, 23, 3), -1)
        for y in (2, 3, 5, 6, 8, 9, 11, 12):
            h.px(7, y, B)
            h.px(24, y, B)
        _bumps(h, range(10, 22, 3), 14)
        for x, y in ((10, 3), (14, 5), (19, 3), (12, 9), (18, 8)):
            h.px(x, y, L)


# (id, ...) — ids are a stable contract; append only.
HAIR_STYLES: tuple[str, ...] = ("buzz", "short", "bob", "long", "ponytail", "curly")
_FACINGS = {"down": _front, "right": _side, "up": _back}


def draw_hair(h: HeadPen, facing: str, style: str) -> None:
    if style not in HAIR_STYLES:
        raise ValueError(f"unknown hair style {style!r}")
    _FACINGS[facing](h, style)
