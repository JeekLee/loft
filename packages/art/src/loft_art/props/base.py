"""Prop spec, drawing helpers and the tileset exporter shared by all props.

Conventions (tileset contract, M2a global constraints):
- Sprites are drawn at 1x on a canvas whose sides are multiples of 32.
- Floor props stand on the bottom edge (Tiled anchors tile objects
  bottom-left): the drawing ends one row above the bottom, the generated
  outline takes the last row.
- Ceiling pieces (pendants, rail light; ``ceiling: true``) hang from the
  canvas top row: the object's top edge is the ceiling line, i.e. place the
  object bottom at ceiling y + sprite height. They are wall-mounted (drawn
  behind avatars, not y-sorted), so place them over wall areas only, never
  over walkable floor.
- No glow is ever drawn; light sources show only their body (the engine adds
  ``light`` objects).
"""

from __future__ import annotations

from collections.abc import Callable, Sequence
from dataclasses import dataclass

from ..grid import TILE, Canvas
from ..outline import outline
from ..paths import ART, TILESETS
from ..sheet import png_bytes
from ..tiled import SpriteTile, collection_tileset, tileset_bytes


@dataclass(frozen=True)
class Prop:
    """One tile of an image-collection tileset."""

    name: str
    draw: Callable[[], Canvas]
    collides: bool
    footprint_w: int | None = None  # default: the sprite width in tiles
    footprint_h: int = 1
    kind: str = "prop"  # prop | wall-decor
    wall_mounted: bool = False
    seat_facing: str | None = None  # set => seat
    seat_y: int | None = None  # seats: sprite row of the seat surface (the sit `feet` y)
    footprint_x: int | None = None
    underlay: bool = False  # rugs: drawn under avatars, never y-sorted above them
    ceiling: bool = False  # hangs from the canvas top row; place over walls only
    seat_part: str | None = None  # back | front; split furniture on one foot line
    part_facing: str | None = None
    image_set: str | None = None  # image lives in another set's dir (shared sprite)


def part(width: int, height: int) -> Canvas:
    """A scratch drawing of any size, pasted into a grid canvas with ``place``."""
    return Canvas(width, height, grid=False)


def place(
    drawing: Canvas,
    width: int,
    height: int,
    *,
    x: int | None = None,
    top: int | None = None,
    color: str = "OUTLINE",
) -> Canvas:
    """Paste ``drawing`` into a ``width`` x ``height`` grid canvas and outline it.

    Default: centered horizontally, standing on the bottom edge (one free row
    for the outline). ``top`` hangs it from that row instead (ceiling pieces).
    """
    c = Canvas(width, height)
    left = (width - drawing.width) // 2 if x is None else x
    y = height - 1 - drawing.height if top is None else top
    c.paste(drawing, left, y)
    return outline(c, color)


def image_path(set_name: str, prop: Prop) -> str:
    return f"{ART}/props/{prop.image_set or set_name}/{prop.name}.png"


def tileset_outputs(set_name: str, props: Sequence[Prop]) -> dict[str, bytes]:
    """PNGs (those owned by this set) plus ``maps/tilesets/<set_name>.tsj``."""
    tsj = f"{TILESETS}/{set_name}.tsj"
    out: dict[str, bytes] = {}
    tiles = []
    for p in props:
        canvas = p.draw()
        path = image_path(set_name, p)
        if p.image_set is None or p.image_set == set_name:
            out[path] = png_bytes(canvas)
        tiles.append(
            SpriteTile(
                name=p.name,
                kind=p.kind,
                collides=p.collides,
                image=path,
                canvas=canvas,
                footprint_w=p.footprint_w or canvas.width // TILE,
                footprint_h=p.footprint_h,
                wall_mounted=p.wall_mounted,
                seat_facing=p.seat_facing,
                footprint_x=p.footprint_x,
                extra={"ceiling": p.ceiling, "underlay": p.underlay}
                | ({"seatY": p.seat_y} if p.seat_y is not None else {})
                | ({"seatPart": p.seat_part, "partFacing": p.part_facing} if p.seat_part else {}),
            )
        )
    out[tsj] = tileset_bytes(collection_tileset(name=set_name, tsj_path=tsj, tiles=tiles))
    return out
