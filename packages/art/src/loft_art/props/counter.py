"""LP bar counter: straight segments, end caps and an L return toward the room,
so a counter of any length fits the 12-tile hall. Segments tile seamlessly
(side edges carry no outline). The ORDER sign stands on a segment."""

from __future__ import annotations

from ..grid import Canvas
from ..outline import outline
from .base import Prop

TOP, TOP_HI, EDGE = "WOOD_9", "WOOD_10", "WOOD_8"
STRIP = "WARM_LIGHT"  # under-counter LED strip (the strip itself, no glow)
PANEL, INSET = "WOOD_7", "WOOD_5"
LEG = 16  # width of the L return in px


def _run(c: Canvas, x0: int, x1: int, y: int = 0) -> None:
    """Counter run seen from the room side: top, LED strip, front panel."""
    c.rect(x0, y + 1, x1, y + 7, TOP)
    c.rect(x0, y + 1, x1, y + 2, TOP_HI)
    c.rect(x0, y + 8, x1, y + 10, STRIP)
    c.rect(x0, y + 11, x1, y + 30, PANEL)
    for x in range(3, 32, 16):  # recessed panels, 16-px pitch: seamless
        a, b = max(x, x0 + 2), min(x + 9, x1 - 2)
        if a <= b:
            c.rect(a, y + 13, b, y + 28, INSET)


def _seg(x0: int = 0, x1: int = 31) -> Canvas:
    c = Canvas(32, 32)
    _run(c, x0, x1)
    return outline(c)


def straight() -> Canvas:
    return _seg()


def end_left() -> Canvas:
    return _seg(x0=1)


def end_right() -> Canvas:
    return _seg(x1=30)


def _leg_top(c: Canvas, y0: int, y1: int) -> None:
    c.rect(1, y0, LEG, y1, TOP)
    c.rect(1, y0, 2, y1, TOP_HI)
    c.vline(LEG, y0, y1, EDGE)


def corner_left() -> Canvas:
    """Where the run turns toward the room; the return continues below."""
    c = Canvas(32, 32)
    _run(c, LEG + 1, 31)
    c.rect(1, 1, LEG, 7, TOP)
    c.rect(1, 1, LEG, 2, TOP_HI)
    _leg_top(c, 1, 31)
    c.rect(1, 1, LEG - 1, 2, TOP_HI)
    return outline(c)


def leg_left() -> Canvas:
    c = Canvas(32, 32)
    _leg_top(c, 0, 31)
    return outline(c)


def leg_end_left() -> Canvas:
    """End of the return, its front face toward the room."""
    c = Canvas(32, 32)
    _leg_top(c, 0, 12)
    c.rect(1, 13, LEG, 15, STRIP)
    c.rect(1, 16, LEG, 30, PANEL)
    c.rect(3, 18, LEG - 2, 28, INSET)
    return outline(c)


def order_sign() -> Canvas:
    """A segment with the pink ORDER sign standing on its top (one sprite, so
    the sign never y-sorts behind the counter)."""
    c = Canvas(32, 64)
    _run(c, 0, 31, y=32)
    c.rect(9, 20, 22, 31, "PINK", cut=1)  # sign board
    for y in (23, 26):
        c.hline(11, 20, y, "PAPER_WARM")  # "ORDER" lettering, abstracted
    c.rect(15, 32, 16, 35, "GREY_4")  # stand
    return outline(c)


PROPS = (
    Prop("bar-counter", straight, collides=True),
    Prop("bar-counter-end-left", end_left, collides=True),
    Prop("bar-counter-end-right", end_right, collides=True),
    Prop("bar-counter-corner-left", corner_left, collides=True),
    Prop("bar-counter-leg-left", leg_left, collides=True),
    Prop("bar-counter-leg-end-left", leg_end_left, collides=True),
    Prop("bar-counter-corner-right", lambda: corner_left().flipped(), collides=True),
    Prop("bar-counter-leg-right", lambda: leg_left().flipped(), collides=True),
    Prop("bar-counter-leg-end-right", lambda: leg_end_left().flipped(), collides=True),
    Prop("bar-counter-order-sign", order_sign, collides=True),
)
