"""Sprite canvas on the 32-px grid, drawn by palette color name.

Coordinates are pixels, origin top-left, rectangles inclusive. Drawing outside
the canvas is clipped (handy for bobbing/offset poses); reading outside raises.
"""

from __future__ import annotations

from PIL import Image

from . import palette

TILE = 32
_CLEAR = (0, 0, 0, 0)


class SizeError(ValueError):
    """A sprite size that breaks the 32-px grid rule."""


def check_size(width: int, height: int) -> None:
    """Sprites, tiles and sheets are positive multiples of 32 on each side."""
    if width <= 0 or height <= 0 or width % TILE or height % TILE:
        raise SizeError(f"size {width}x{height} is not a positive multiple of {TILE}")


def check_frame_size(width: int, height: int) -> None:
    """Avatar frames are exactly one tile."""
    if (width, height) != (TILE, TILE):
        raise SizeError(f"frame size {width}x{height} must be {TILE}x{TILE}")


class Canvas:
    """RGBA sprite canvas whose pixels are palette colors or transparent.

    ``grid=False`` makes a scratch part of any size (to paste into a sprite);
    exporting still enforces the grid unless asked otherwise.
    """

    def __init__(self, width: int, height: int, *, grid: bool = True) -> None:
        if grid:
            check_size(width, height)
        elif width <= 0 or height <= 0:
            raise SizeError(f"size {width}x{height} must be positive")
        self._im = Image.new("RGBA", (width, height), _CLEAR)

    # -- construction -------------------------------------------------------
    @classmethod
    def from_image(cls, image: Image.Image, *, grid: bool = True) -> Canvas:
        im = palette.normalized(image)
        palette.check_image(im)
        c = cls(im.width, im.height, grid=grid)
        c._im = im.copy()
        return c

    def copy(self) -> Canvas:
        c = Canvas(self.width, self.height, grid=False)
        c._im = self._im.copy()
        return c

    # -- properties ---------------------------------------------------------
    @property
    def width(self) -> int:
        return self._im.width

    @property
    def height(self) -> int:
        return self._im.height

    @property
    def size(self) -> tuple[int, int]:
        return self._im.size

    def _inside(self, x: int, y: int) -> bool:
        return 0 <= x < self.width and 0 <= y < self.height

    # -- reading ------------------------------------------------------------
    def get(self, x: int, y: int) -> str | None:
        """Palette name at (x, y), or None if transparent."""
        if not self._inside(x, y):
            raise IndexError(f"({x}, {y}) is outside {self.width}x{self.height}")
        px = self._im.getpixel((x, y))
        if px[3] == 0:
            return None
        return palette.name_of(px)

    def is_filled(self, x: int, y: int) -> bool:
        return self._inside(x, y) and self._im.getpixel((x, y))[3] != 0

    def colors(self) -> list[str]:
        """Palette names used, in palette order."""
        used = {px for px in palette.pixels(self._im) if px[3] != 0}
        names = {palette.name_of(px) for px in used}
        return [n for n in palette.NAMES if n in names]

    def image(self) -> Image.Image:
        """A validated copy as a Pillow RGBA image."""
        palette.check_image(self._im)
        return self._im.copy()

    # -- drawing ------------------------------------------------------------
    def px(self, x: int, y: int, color: str | None) -> None:
        """Set one pixel to a palette color, or clear it with None."""
        value = _CLEAR if color is None else palette.rgba(color)
        if self._inside(x, y):
            self._im.putpixel((x, y), value)

    def rect(self, x0: int, y0: int, x1: int, y1: int, color: str | None, *, cut: int = 0) -> None:
        """Fill the inclusive rectangle; ``cut`` trims each corner by a
        triangle of that size (rounded corners)."""
        value = _CLEAR if color is None else palette.rgba(color)
        if x0 > x1:
            x0, x1 = x1, x0
        if y0 > y1:
            y0, y1 = y1, y0
        for y in range(max(y0, 0), min(y1, self.height - 1) + 1):
            for x in range(max(x0, 0), min(x1, self.width - 1) + 1):
                if cut:
                    dx = min(x - x0, x1 - x)
                    dy = min(y - y0, y1 - y)
                    if dx + dy < cut:
                        continue
                self._im.putpixel((x, y), value)

    def hline(self, x0: int, x1: int, y: int, color: str | None) -> None:
        self.rect(x0, y, x1, y, color)

    def vline(self, x: int, y0: int, y1: int, color: str | None) -> None:
        self.rect(x, y0, x, y1, color)

    def fill(self, color: str | None) -> None:
        self.rect(0, 0, self.width - 1, self.height - 1, color)

    def paste(self, other: Canvas, x: int, y: int) -> None:
        """Copy the filled pixels of ``other`` with its top-left at (x, y)."""
        src = other._im
        for sy in range(other.height):
            ty = y + sy
            if not 0 <= ty < self.height:
                continue
            for sx in range(other.width):
                tx = x + sx
                if not 0 <= tx < self.width:
                    continue
                px = src.getpixel((sx, sy))
                if px[3] != 0:
                    self._im.putpixel((tx, ty), px)

    def flipped(self) -> Canvas:
        """Horizontal mirror (e.g. right-facing from left-facing)."""
        c = Canvas(self.width, self.height, grid=False)
        c._im = self._im.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
        return c

    def __eq__(self, other: object) -> bool:
        if not isinstance(other, Canvas):
            return NotImplemented
        return self.size == other.size and self._im.tobytes() == other._im.tobytes()

    __hash__ = None  # type: ignore[assignment]
