"""Wall tiles.

Warm wall (corridor, 1F hall) is 3 tiles tall, top to bottom:
``wall-cream-top`` (ceiling band + grey duct rail), ``wall-cream``,
``wall-cream-wainscot`` (chair rail, wood panel, baseboard). Doors and the
elevator (64 px tall) stand on the lower two rows.

Studio control room wall is 2 tiles: ``wall-grey-top`` over
``wall-grey-bottom`` (wood trim, baseboard). Booth wall is 2 tiles of acoustic
foam: ``acoustic-panel`` over ``acoustic-panel-base``.
"""

from __future__ import annotations

from ..grid import TILE, Canvas
from ..outline import outline

_LAST = TILE - 1
CEILING = 10  # ceiling band height on top tiles


def _cream(c: Canvas, y0: int, y1: int) -> None:
    for y in range(y0, y1 + 1):
        for x in range(TILE):
            c.px(x, y, "WALL_CREAM_2" if (x + y) % 8 == 0 else "WALL_CREAM_3")


def duct_rail() -> Canvas:
    """The grey duct/rail strip along the top of the warm wall (one tile wide,
    one bracket), outlined automatically."""
    d = Canvas(TILE, 12, grid=False)
    d.rect(0, 2, _LAST, 8, "GREY_10")
    d.rect(0, 2, _LAST, 3, "GREY_12")
    d.rect(14, 1, 16, 10, "GREY_9")
    return outline(d)


def cream_top(*, duct: bool) -> Canvas:
    c = Canvas(TILE, TILE)
    c.rect(0, 0, _LAST, CEILING - 1, "CEILING_BAND")
    _cream(c, CEILING, _LAST)
    if duct:
        c.paste(duct_rail(), 0, CEILING - 1)
    return c


def cream() -> Canvas:
    c = Canvas(TILE, TILE)
    _cream(c, 0, _LAST)
    return c


def wainscot() -> Canvas:
    c = Canvas(TILE, TILE)
    _cream(c, 0, 1)
    c.hline(0, _LAST, 2, "WOOD_8")
    c.hline(0, _LAST, 3, "WOOD_7")
    c.rect(0, 4, _LAST, 27, "WOOD_6")  # boards on one base colour,
    for x in range(7, TILE, 8):  # thin dark joints every 8 px (mockup)
        c.vline(x, 4, 27, "WOOD_4")
    c.hline(0, _LAST, 28, "WOOD_4")
    c.rect(0, 29, _LAST, _LAST, "WOOD_PANEL_DARK")
    return c


def grey_top() -> Canvas:
    c = Canvas(TILE, TILE)
    c.fill("GREY_8")
    c.rect(0, 0, _LAST, 5, "STUDIO_WALL_LIGHT")
    return c


def grey_bottom() -> Canvas:
    c = Canvas(TILE, TILE)
    c.fill("GREY_8")
    c.rect(0, 6, _LAST, 7, "STUDIO_WOOD")
    c.hline(0, _LAST, 8, "TAN_1")
    c.rect(0, 28, _LAST, 29, "TAN_1")
    c.rect(0, 30, _LAST, _LAST, "WOOD_6")
    return c


def acoustic(*, base: bool) -> Canvas:
    """Woven acoustic foam: 8x8 blocks of alternating vertical/horizontal ribs."""
    ribs = ("DUSK_5", "DUSK_4", "DUSK_3")
    c = Canvas(TILE, TILE)
    for y in range(TILE):
        for x in range(TILE):
            vertical = (x // 8 + y // 8) % 2 == 0
            c.px(x, y, ribs[(x if vertical else y) % 8 % 3])
    if base:
        c.rect(0, 28, _LAST, 30, "DUSK_2")
        c.hline(0, _LAST, _LAST, "DUSK_1")
    return c


def void() -> Canvas:
    """Solid dark filler for outside the rooms."""
    c = Canvas(TILE, TILE)
    c.fill("DUSK_1")
    return c


# --- M2b map frame: side walls and the bottom finish, seen from above -------------------
# Each map is closed by a one-tile frame (validator rule `frame`). A side wall shows
# its cap, the bottom shows its cap over a baseboard edge; the trim (baseboard, panel,
# chair rail) faces the room, like the wainscot of the top wall. `side` names the
# frame piece: the left/right wall, the bottom row, or a bottom corner.
FRAME_SIDES = ("left", "right", "bottom", "bottom-left", "bottom-right")
# trim colours from the room edge outward; the rest of the tile is the cap
FRAME_WARM = ("CEILING_BAND", ("WOOD_PANEL_DARK", "WOOD_PANEL_DARK", "WOOD_6", "WOOD_6", "WOOD_7"))
FRAME_GREY = ("STUDIO_WALL_LIGHT", ("WOOD_6", "WOOD_6", "TAN_1", "STUDIO_WOOD", "STUDIO_WOOD"))


def _room_distance(side: str, x: int, y: int) -> int:
    """Pixels from (x, y) to the room-facing edge of a frame piece; for a bottom
    corner, the inner corner, so the trim of both arms meets in a mitred square."""
    to_right, to_left, to_top = _LAST - x, x, y
    return {
        "left": to_right,
        "right": to_left,
        "bottom": to_top,
        "bottom-left": max(to_right, to_top),
        "bottom-right": max(to_left, to_top),
    }[side]


def frame(side: str, tone: tuple[str, tuple[str, ...]] = FRAME_WARM) -> Canvas:
    cap, trim = tone
    c = Canvas(TILE, TILE)
    for y in range(TILE):
        for x in range(TILE):
            d = _room_distance(side, x, y)
            c.px(x, y, trim[d] if d < len(trim) else cap)
    return c
