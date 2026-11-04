"""Read Tiled ``.tmj`` maps and the external ``.tsj`` tilesets they reference.

Only what the validator and the composer need: tile layers (GIDs), object
layers (objects with their custom properties) and a GID -> tile lookup
(image, size, properties). Loading is lenient: structural problems are left
for the validator rules to report; only an unreadable map file raises.
"""

from __future__ import annotations

import json
from dataclasses import dataclass, field
from functools import cached_property
from pathlib import Path
from typing import Any

from PIL import Image

FLIP_H = 0x80000000
FLIP_V = 0x40000000
FLIP_D = 0x20000000
ROT_HEX = 0x10000000
GID_MASK = ~(FLIP_H | FLIP_V | FLIP_D | ROT_HEX) & 0xFFFFFFFF


class MapError(ValueError):
    """A map file that cannot be read at all."""


@dataclass(frozen=True)
class Tile:
    """One tile of a tileset, as seen from a map."""

    tileset: str
    local_id: int
    image_path: Path
    width: int
    height: int
    # grid tilesets: the cell of the sheet; image collections: None (whole image)
    cell: tuple[int, int, int, int] | None
    properties: dict[str, Any]

    @property
    def name(self) -> str:
        return str(self.properties.get("name", f"{self.tileset}#{self.local_id}"))

    def prop(self, key: str, default: Any = None) -> Any:
        return self.properties.get(key, default)

    def image(self) -> Image.Image:
        return _tile_image(self.image_path, self.cell)


# Decoded tileset images, keyed by (path, mtime_ns, size): a file rewritten in a
# long-lived process (e.g. `build` then `render-map` in one test run) is re-read.
_IMAGES: dict[tuple[Path, int, int], Image.Image] = {}


def _load_image(path: Path) -> Image.Image:
    st = path.stat()
    key = (path, st.st_mtime_ns, st.st_size)
    if key not in _IMAGES:
        for old in [k for k in _IMAGES if k[0] == path]:
            del _IMAGES[old]
        with Image.open(path) as im:
            _IMAGES[key] = im.convert("RGBA")
    return _IMAGES[key]


def _tile_image(path: Path, cell: tuple[int, int, int, int] | None) -> Image.Image:
    im = _load_image(path)
    return im.crop(cell) if cell else im


@dataclass
class TilesetRef:
    firstgid: int
    source: str | None
    raw: dict[str, Any]
    path: Path | None = None
    data: dict[str, Any] | None = None
    error: str | None = None
    tiles: dict[int, Tile] = field(default_factory=dict)


@dataclass(frozen=True)
class MapObject:
    raw: dict[str, Any]
    layer: str

    @property
    def id(self) -> int:
        return int(self.raw.get("id", 0))

    @property
    def type(self) -> str:
        return str(self.raw.get("type") or self.raw.get("class") or "")

    @property
    def x(self) -> float:
        return float(self.raw.get("x", 0))

    @property
    def y(self) -> float:
        return float(self.raw.get("y", 0))

    @property
    def width(self) -> float:
        return float(self.raw.get("width", 0))

    @property
    def height(self) -> float:
        return float(self.raw.get("height", 0))

    @property
    def is_point(self) -> bool:
        return bool(self.raw.get("point"))

    @property
    def gid(self) -> int | None:
        g = self.raw.get("gid")
        return None if g is None else int(g)

    @property
    def shape(self) -> str:
        for key in ("point", "ellipse", "polygon", "polyline", "text", "capsule"):
            if self.raw.get(key):
                return key
        return "tile" if self.gid is not None else "rectangle"

    @property
    def properties(self) -> list[dict[str, Any]]:
        return list(self.raw.get("properties") or [])

    def prop(self, key: str, default: Any = None) -> Any:
        for p in self.properties:
            if p.get("name") == key:
                return p.get("value")
        return default

    def rect(self) -> tuple[float, float, float, float]:
        """(x0, y0, x1, y1) in map pixels; tile objects are anchored bottom-left."""
        if self.gid is not None:
            return (self.x, self.y - self.height, self.x + self.width, self.y)
        return (self.x, self.y, self.x + self.width, self.y + self.height)

    def anchor(self) -> tuple[float, float]:
        """The point that places a point/rect marker: a point, or the rect centre."""
        if self.is_point:
            return (self.x, self.y)
        x0, y0, x1, y1 = self.rect()
        return ((x0 + x1) / 2, (y0 + y1) / 2)

    def describe(self) -> str:
        name = self.raw.get("name") or ""
        label = f" {name!r}" if name else ""
        return f"{self.type or '?'} #{self.id}{label} at ({self.x:g},{self.y:g})"


@dataclass
class TiledMap:
    path: Path
    raw: dict[str, Any]
    tilesets: list[TilesetRef]

    @property
    def name(self) -> str:
        return self.path.stem

    @property
    def width(self) -> int:
        return int(self.raw.get("width", 0))

    @property
    def height(self) -> int:
        return int(self.raw.get("height", 0))

    @property
    def tilewidth(self) -> int:
        return int(self.raw.get("tilewidth", 0))

    @property
    def tileheight(self) -> int:
        return int(self.raw.get("tileheight", 0))

    @property
    def layers(self) -> list[dict[str, Any]]:
        return list(self.raw.get("layers") or [])

    def tile_layers(self) -> list[dict[str, Any]]:
        return [lyr for lyr in self.layers if lyr.get("type") == "tilelayer"]

    def object_layers(self) -> list[dict[str, Any]]:
        return [lyr for lyr in self.layers if lyr.get("type") == "objectgroup"]

    @cached_property
    def objects(self) -> list[MapObject]:
        return [
            MapObject(o, str(lyr.get("name", "")))
            for lyr in self.object_layers()
            for o in lyr.get("objects") or []
        ]

    def of_type(self, kind: str) -> list[MapObject]:
        return [o for o in self.objects if o.type == kind]

    def tile(self, gid: int) -> Tile | None:
        """The tile for a (possibly flipped) GID, or None if it resolves to nothing."""
        gid &= GID_MASK
        if gid == 0:
            return None
        owner = None
        for ts in self.tilesets:
            if ts.firstgid <= gid and (owner is None or ts.firstgid > owner.firstgid):
                owner = ts
        if owner is None:
            return None
        return owner.tiles.get(gid - owner.firstgid)


def _properties(raw: list[dict[str, Any]] | None) -> dict[str, Any]:
    return {p["name"]: p.get("value") for p in raw or [] if "name" in p}


def _load_tileset(map_dir: Path, raw: dict[str, Any]) -> TilesetRef:
    ref = TilesetRef(firstgid=int(raw.get("firstgid", 0)), source=raw.get("source"), raw=raw)
    if not isinstance(ref.source, str):
        ref.error = "tileset is embedded; reference an external tilesets/*.tsj"
        return ref
    path = map_dir / ref.source
    ref.path = path
    try:
        ref.data = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        ref.error = f"cannot read tileset {ref.source!r}: {e}"
        return ref
    data = ref.data
    name = str(data.get("name", path.stem))
    base = path.parent
    entries = {int(t["id"]): t for t in data.get("tiles") or []}
    if data.get("image"):  # grid tileset
        tw, th = int(data["tilewidth"]), int(data["tileheight"])
        columns = int(data.get("columns") or 1)
        image = (base / data["image"]).resolve()
        for i in range(int(data.get("tilecount", 0))):
            cx, cy = (i % columns) * tw, (i // columns) * th
            ref.tiles[i] = Tile(
                name, i, image, tw, th, (cx, cy, cx + tw, cy + th),
                _properties(entries.get(i, {}).get("properties")),
            )  # fmt: skip
    else:  # image collection
        for i, t in entries.items():
            ref.tiles[i] = Tile(
                name, i, (base / t["image"]).resolve(),
                int(t["imagewidth"]), int(t["imageheight"]), None,
                _properties(t.get("properties")),
            )  # fmt: skip
    return ref


def load_map(path: Path | str) -> TiledMap:
    path = Path(path)
    try:
        raw = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise MapError(f"cannot read map {path}: {e}") from e
    if not isinstance(raw, dict):
        raise MapError(f"{path}: not a Tiled JSON map")
    tilesets = [_load_tileset(path.parent, ts) for ts in raw.get("tilesets") or []]
    return TiledMap(path, raw, tilesets)
