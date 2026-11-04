"""Thin vertical glass wall between studio control room and booth.

Each piece is 8 px wide at the LEFT edge of its cell (x 0..7, outline
included) and transparent elsewhere, so it goes on a tile layer above the
floor/wall layer. Flip the tile horizontally in Tiled to use the right edge.
Stack top to bottom: ``cap`` (on the wall), ``pane-top``/``pane``/
``pane-bottom`` or ``post``, ``end-top`` above a doorway gap, ``end-bottom``
below it.
"""

from __future__ import annotations

from ..grid import TILE, Canvas
from ..outline import outline

_LAST = TILE - 1
X0, X1 = 1, 6  # inner columns; the automatic outline adds x 0 and x 7


def _post(c: Canvas, y0: int, y1: int) -> None:
    c.rect(X0, y0, X1, y1, "GREY_6")
    c.vline(X0, y0, y1, "GREY_7")


def _glass(c: Canvas, y0: int, y1: int) -> None:
    for y in range(y0, y1 + 1):
        for x in range(X0, X1 + 1):
            c.px(x, y, "GLASS_4" if (x + y) % 16 in (0, 1) else "GLASS_2")


def piece(kind: str) -> Canvas:
    c = Canvas(TILE, TILE)
    if kind == "cap":
        _post(c, 12, _LAST)
        c.rect(X0, 12, X1, 13, "GREY_9")
    elif kind == "post":
        _post(c, 0, _LAST)
    elif kind == "pane":
        _glass(c, 0, _LAST)
    elif kind == "pane-top":
        _post(c, 0, 3)
        c.hline(X0, X1, 4, "GREY_4")
        _glass(c, 5, _LAST)
    elif kind == "pane-bottom":
        _glass(c, 0, 26)
        c.hline(X0, X1, 27, "GREY_4")
        _post(c, 28, _LAST)
    elif kind == "end-top":
        _post(c, 0, 23)
    elif kind == "end-bottom":
        _post(c, 4, _LAST)
    else:
        raise ValueError(f"unknown glass wall piece {kind!r}")
    return outline(c)
