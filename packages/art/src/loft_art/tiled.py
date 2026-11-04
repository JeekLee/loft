"""Tiled ``.tsj`` tileset writers (tileset contract, M2a global constraints).

- Grid tileset: one image cut into 32x32 cells; tiles carry ``name``,
  ``kind`` (floor|wall), ``collides``.
- Image-collection tileset: one image per tile (sizes multiples of 32) with
  ``name``, ``kind`` (fixture|prop|wall-decor), ``collides``, ``footprintW``,
  ``footprintH``, ``wallMounted``, ``seat`` (+ ``seatFacing`` for seats) and
  optional ``footprintX``.

Tile ids are the index in the ``tiles`` list you pass: keep that list fixed
in code and only append (maps reference GIDs); ``loft-art build`` and
``--check`` fail if an existing ``.tsj`` loses or reorders tiles. Image sizes
come from the ``Canvas`` you also export, so they cannot drift. Paths are given
repo-relative (POSIX); ``image`` fields are written relative to the ``.tsj``.
"""

from __future__ import annotations

import posixpath
from collections.abc import Mapping, Sequence
from dataclasses import dataclass, field
from typing import Any

from .grid import TILE, Canvas
from .sheet import json_bytes

TILED_VERSION = "1.11.2"
TILED_FORMAT_VERSION = "1.10"

GRID_KINDS = ("floor", "wall")
COLLECTION_KINDS = ("fixture", "prop", "wall-decor")
FACINGS = ("up", "down", "left", "right")

PropValue = bool | int | float | str


class TilesetError(ValueError):
    """A tileset that breaks the tileset contract."""


@dataclass(frozen=True)
class GridTile:
    name: str
    kind: str
    collides: bool
    extra: Mapping[str, PropValue] = field(default_factory=dict)


@dataclass(frozen=True)
class SpriteTile:
    name: str
    kind: str
    collides: bool
    image: str  # repo-relative path of the PNG (a generator output path)
    canvas: Canvas  # the sprite written to ``image``; its size is the tile size
    footprint_w: int
    footprint_h: int
    wall_mounted: bool = False
    seat_facing: str | None = None  # set => seat: true
    footprint_x: int | None = None
    extra: Mapping[str, PropValue] = field(default_factory=dict)

    @property
    def width(self) -> int:
        return self.canvas.width

    @property
    def height(self) -> int:
        return self.canvas.height


def relative_image_path(tsj_path: str, image_path: str) -> str:
    """Image path relative to the directory of the ``.tsj`` (Tiled convention)."""
    return posixpath.relpath(image_path, posixpath.dirname(tsj_path))


def _prop_type(value: PropValue) -> str:
    if isinstance(value, bool):
        return "bool"
    if isinstance(value, int):
        return "int"
    if isinstance(value, float):
        return "float"
    if isinstance(value, str):
        return "string"
    raise TilesetError(f"unsupported property value {value!r}")


def tiled_properties(props: Mapping[str, PropValue]) -> list[dict[str, Any]]:
    """Tiled custom properties array, sorted by name."""
    return [{"name": k, "type": _prop_type(props[k]), "value": props[k]} for k in sorted(props)]


def _merge(base: dict[str, PropValue], extra: Mapping[str, PropValue], tile: str) -> dict:
    clash = sorted(set(base) & set(extra))
    if clash:
        raise TilesetError(f"tile {tile!r}: extra properties override contract keys {clash}")
    return {**base, **extra}


def _check_names(names: Sequence[str]) -> None:
    if not names:
        raise TilesetError("a tileset needs at least one tile")
    seen: set[str] = set()
    for n in names:
        if not n:
            raise TilesetError("tile name must not be empty")
        if n in seen:
            raise TilesetError(f"duplicate tile name {n!r}")
        seen.add(n)


def _header(name: str, tilewidth: int, tileheight: int, tilecount: int) -> dict[str, Any]:
    return {
        "type": "tileset",
        "tiledversion": TILED_VERSION,
        "version": TILED_FORMAT_VERSION,
        "name": name,
        "tilewidth": tilewidth,
        "tileheight": tileheight,
        "tilecount": tilecount,
        "margin": 0,
        "spacing": 0,
    }


def grid_tileset(
    *,
    name: str,
    tsj_path: str,
    image_path: str,
    image: Canvas,
    tiles: Sequence[GridTile],
) -> dict[str, Any]:
    """Grid tileset dict; tile i is cell i of ``image`` (the sheet written to
    ``image_path``), row-major."""
    image_width, image_height = image.size
    if image_width <= 0 or image_height <= 0 or image_width % TILE or image_height % TILE:
        raise TilesetError(f"image {image_width}x{image_height} is not a multiple of {TILE}")
    columns = image_width // TILE
    tilecount = columns * (image_height // TILE)
    _check_names([t.name for t in tiles])
    if len(tiles) > tilecount:
        raise TilesetError(f"{len(tiles)} tiles do not fit in {tilecount} cells")
    entries = []
    for i, t in enumerate(tiles):
        if t.kind not in GRID_KINDS:
            raise TilesetError(f"tile {t.name!r}: kind {t.kind!r} not in {GRID_KINDS}")
        props = _merge({"name": t.name, "kind": t.kind, "collides": t.collides}, t.extra, t.name)
        entries.append({"id": i, "properties": tiled_properties(props)})
    return {
        **_header(name, TILE, TILE, tilecount),
        "columns": columns,
        "image": relative_image_path(tsj_path, image_path),
        "imagewidth": image_width,
        "imageheight": image_height,
        "tiles": entries,
    }


def collection_tileset(*, name: str, tsj_path: str, tiles: Sequence[SpriteTile]) -> dict[str, Any]:
    """Image-collection tileset dict; tile i is ``tiles[i]``."""
    _check_names([t.name for t in tiles])
    entries = []
    for i, t in enumerate(tiles):
        if t.kind not in COLLECTION_KINDS:
            raise TilesetError(f"tile {t.name!r}: kind {t.kind!r} not in {COLLECTION_KINDS}")
        if t.width <= 0 or t.height <= 0 or t.width % TILE or t.height % TILE:
            raise TilesetError(f"tile {t.name!r}: size {t.width}x{t.height} not a multiple of 32")
        fx = t.footprint_x or 0
        if not (
            t.footprint_w >= 1
            and t.footprint_h >= 1
            and fx >= 0
            and fx + t.footprint_w <= t.width // TILE
            and t.footprint_h <= t.height // TILE
        ):
            raise TilesetError(f"tile {t.name!r}: footprint does not fit the sprite")
        if t.seat_facing is not None and t.seat_facing not in FACINGS:
            raise TilesetError(f"tile {t.name!r}: seatFacing {t.seat_facing!r} not in {FACINGS}")
        base: dict[str, PropValue] = {
            "name": t.name,
            "kind": t.kind,
            "collides": t.collides,
            "footprintW": t.footprint_w,
            "footprintH": t.footprint_h,
            "wallMounted": t.wall_mounted,
        }
        if t.seat_facing is not None:  # seat properties only on seats
            base["seat"] = True
            base["seatFacing"] = t.seat_facing
        if t.footprint_x is not None:
            base["footprintX"] = t.footprint_x
        entries.append(
            {
                "id": i,
                "image": relative_image_path(tsj_path, t.image),
                "imagewidth": t.width,
                "imageheight": t.height,
                "properties": tiled_properties(_merge(base, t.extra, t.name)),
            }
        )
    return {
        **_header(name, max(t.width for t in tiles), max(t.height for t in tiles), len(tiles)),
        "columns": 0,
        "grid": {"height": 1, "orientation": "orthogonal", "width": 1},
        "objectalignment": "bottomleft",
        "tiles": entries,
    }


def tileset_bytes(tileset: Mapping[str, Any]) -> bytes:
    """Deterministic ``.tsj`` file bytes."""
    return json_bytes(tileset)
