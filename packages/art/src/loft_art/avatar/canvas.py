"""A 32x32 avatar frame that refuses to lose pixels.

Plain :class:`~loft_art.grid.Canvas` clips silently; an avatar frame must not.
``FrameCanvas`` records every pixel drawn outside the frame and ``frame()``
raises :class:`ClipError` for it. With an outline, a filled pixel on the 1-px
border ring is also an error (its outline would be cut); outline pixels may
sit on the ring.

Clipping rule (tested on every composited combination): every pixel on a
frame's border ring is transparent or ``OUTLINE``.
"""

from __future__ import annotations

from collections.abc import Iterable

from ..grid import TILE, Canvas
from ..outline import outline

Point = tuple[int, int]


class ClipError(ValueError):
    """Part of an avatar frame would be cut off by the 32x32 frame."""


def on_ring(x: int, y: int) -> bool:
    return x in (0, TILE - 1) or y in (0, TILE - 1)


class FrameCanvas:
    def __init__(self) -> None:
        self._c = Canvas(TILE, TILE)
        self._outside: list[Point] = []

    # -- drawing (frame coordinates) ----------------------------------------
    def px(self, x: int, y: int, color: str | None) -> None:
        if 0 <= x < TILE and 0 <= y < TILE:
            self._c.px(x, y, color)
        elif color is not None:
            self._outside.append((x, y))

    def rect(self, x0: int, y0: int, x1: int, y1: int, color: str | None, *, cut: int = 0) -> None:
        """Inclusive rectangle; ``cut`` trims corner triangles (like Canvas)."""
        x0, x1 = sorted((x0, x1))
        y0, y1 = sorted((y0, y1))
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                if cut and min(x - x0, x1 - x) + min(y - y0, y1 - y) < cut:
                    continue
                self.px(x, y, color)

    def clear(self, points: Iterable[Point]) -> None:
        for x, y in points:
            self.px(x, y, None)

    # -- reading ------------------------------------------------------------
    def is_filled(self, x: int, y: int) -> bool:
        return self._c.is_filled(x, y)

    def filled(self) -> frozenset[Point]:
        return frozenset(
            (x, y) for y in range(TILE) for x in range(TILE) if self._c.is_filled(x, y)
        )

    # -- export -------------------------------------------------------------
    def frame(self, *, outline_color: str | None = None, keep_out: Iterable[Point] = ()) -> Canvas:
        """The finished 32x32 frame.

        ``outline_color`` adds the automatic outline (A1 ``outline``);
        outline pixels that fall on ``keep_out`` (the body silhouette, for
        upper layers) are dropped so lines only appear on the outer edge.
        """
        if self._outside:
            raise ClipError(f"pixels drawn outside the frame: {sorted(self._outside)[:5]}")
        if outline_color is None:
            return self._c.copy()
        ring = sorted(p for p in self.filled() if on_ring(*p))
        if ring:
            raise ClipError(f"filled pixels on the border ring (outline would be cut): {ring[:5]}")
        out = outline(self._c, outline_color)
        for x, y in keep_out:
            if not self._c.is_filled(x, y):
                out.px(x, y, None)
        return out


class HeadPen:
    """Draws in head-local coordinates: y is relative to the skull top, x is
    the frame x. Head layers drawn through it follow the head rigidly."""

    def __init__(self, canvas: FrameCanvas, top: int) -> None:
        self._c = canvas
        self._top = top

    def px(self, x: int, y: int, color: str | None) -> None:
        self._c.px(x, y + self._top, color)

    def rect(self, x0: int, y0: int, x1: int, y1: int, color: str | None, *, cut: int = 0) -> None:
        self._c.rect(x0, y0 + self._top, x1, y1 + self._top, color, cut=cut)

    def points(self, points: Iterable[Point], color: str | None) -> None:
        for x, y in points:
            self.px(x, y, color)
