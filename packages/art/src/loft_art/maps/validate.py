"""Map validator (``loft-art validate-maps``).

Rules are registered with ``@rule("name")`` into ``RULES`` and run in order on
every ``maps/*.tmj``; a new check is a new decorated function. Each rule yields
messages; ``validate_file`` turns them into ``Finding``s ("map: [rule] message").

Walk model — the binding contract is README "Walk model"; ``WalkGrid`` is its
reference implementation and ``loft-art build`` exports it per map as
``maps/conformance/<map>.walk.json`` for other consumers to assert against:
- the map is a grid of 32-px cells; a cell is **blocked** when its centre lies
  inside a ``collision`` rectangle ``[x, x+w) x [y, y+h)`` (half-open);
- a 4-neighbour **step** between two unblocked cells is allowed unless the
  segment joining their centres crosses a collision rectangle. So a thin wall
  (the 8-px glass strip) blocks the step across it without blocking the cells
  on either side.
- door and spawn rectangles cover the cells whose centres they contain; a
  point covers the cell it is in. A seat's cell may be blocked (it sits on the
  furniture) but must have an unblocked 4-neighbour, the cell you sit down from.
"""

from __future__ import annotations

import math
import re
from collections import deque
from collections.abc import Callable, Iterable, Iterator, Mapping
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from PIL import Image, ImageChops, ImageDraw

from ..grid import TILE
from .tmj import FLIP_H, FLIP_V, GID_MASK, MapError, MapObject, TiledMap, load_map

Cell = tuple[int, int]
Rect = tuple[float, float, float, float]

DOOR_TARGET = re.compile(r"^(elevator|exit|studio:[1-4]|public-studio:[12])$")
FACINGS = ("up", "down", "left", "right")
COLOR = re.compile(r"^#[0-9a-fA-F]{8}$")  # Tiled color property, #AARRGGBB
LIGHT_RADIUS = (0.0, 512.0)  # px, exclusive min, inclusive max
LIGHT_INTENSITY = (0.0, 1.0)  # exclusive min, inclusive max
GID_HEADROOM = 100  # spare ids each tileset keeps before the next firstgid (append-only ids)
SEAT_TOLERANCE = 2  # px between a seat point and its prop's seat surface (`seatY`)
# The avatar frame (32x32) is drawn with its feet at the bottom centre of the box.
SPRITE_W, SPRITE_H = TILE, TILE

PROPS_LAYER = "props"
STUDIO_DOOR = "studio-door-"  # fixtures tiles whose state the engine swaps
SLOTS = (1, 2, 3, 4)
# object kind (= object `type` = name of its object layer) -> allowed shapes
KINDS: dict[str, frozenset[str]] = {
    "spawn": frozenset({"point", "rectangle"}),
    "collision": frozenset({"rectangle"}),
    "door": frozenset({"rectangle"}),
    "elevator": frozenset({"rectangle"}),
    "board": frozenset({"rectangle"}),
    "computer": frozenset({"rectangle"}),
    "nowPlaying": frozenset({"rectangle", "point"}),
    "booth": frozenset({"rectangle"}),
    "seat": frozenset({"point", "rectangle"}),
    "light": frozenset({"point"}),
    "floorLabel": frozenset({"rectangle", "point"}),
    "nameplate": frozenset({"rectangle", "point"}),
}
# kind -> {property: (Tiled type, required)}; any other property is an error
PROPERTIES: dict[str, dict[str, tuple[str, bool]]] = {
    "door": {"target": ("string", True), "slot": ("int", False)},
    "seat": {"facing": ("string", True), "group": ("string", False), "seatOf": ("object", True)},
    "light": {"color": ("color", True), "radius": ("float", True), "intensity": ("float", True)},
    "nameplate": {"slot": ("int", True)},
}

# Per-map specs, keyed by file stem. Every map in maps/ needs one (`map-spec`):
# a renamed or new map must be added here, so it never skips the per-map checks.
# Sizes are inclusive (min, max) tile ranges. The design gives the hall as
# "12x7 안팎" (about 12x7) and the studio as exactly 8x7; the floor template's
# size is the builder's call (design §13), so it gets the same leeway as the hall.
# M2b adds the one-tile frame (rule `frame`): +2 columns, +1 row to every map.


@dataclass(frozen=True)
class MapSpec:
    width: tuple[int, int]
    height: tuple[int, int]
    kinds: tuple[str, ...] = ()  # at least one object of each
    doors: tuple[str, ...] = ()  # exactly one door with each target
    slots: tuple[int, ...] = ()  # studio slots: door rect + door prop + nameplate, once each


MAP_SPECS: dict[str, MapSpec] = {
    "hall-1f": MapSpec(
        width=(13, 15),
        height=(7, 9),
        kinds=("nowPlaying", "elevator", "board"),
        doors=("elevator", "public-studio:1", "public-studio:2"),
    ),
    "floor-template": MapSpec(
        width=(16, 18),
        height=(6, 9),
        kinds=("elevator", "floorLabel"),
        doors=("elevator", "studio:1", "studio:2", "studio:3", "studio:4"),
        slots=(1, 2, 3, 4),
    ),
    "studio": MapSpec(width=(10, 10), height=(8, 8), kinds=("booth", "computer"), doors=("exit",)),
}

# --- registry ---------------------------------------------------------------------------


# a rule gets the map and its spec (None for a map with no MAP_SPECS entry)
Check = Callable[[TiledMap, "MapSpec | None"], Iterable[str]]


@dataclass(frozen=True)
class Rule:
    name: str
    check: Check


RULES: list[Rule] = []


def rule(name: str) -> Callable[[Check], Check]:
    def register(fn: Check) -> Check:
        if any(r.name == name for r in RULES):
            raise ValueError(f"duplicate rule {name!r}")
        RULES.append(Rule(name, fn))
        return fn

    return register


@dataclass(frozen=True)
class Finding:
    map: str
    rule: str
    message: str

    def __str__(self) -> str:
        return f"{self.map}: [{self.rule}] {self.message}"


def validate_map(m: TiledMap, specs: Mapping[str, MapSpec] = MAP_SPECS) -> list[Finding]:
    file = m.path.name
    spec = specs.get(m.name)
    return [Finding(file, r.name, msg) for r in RULES for msg in r.check(m, spec)]


def validate_file(path: Path | str, specs: Mapping[str, MapSpec] = MAP_SPECS) -> list[Finding]:
    try:
        m = load_map(path)
    except MapError as e:
        return [Finding(Path(path).name, "map-header", str(e))]
    return validate_map(m, specs)


def validate_dir(
    maps_dir: Path, specs: Mapping[str, MapSpec] = MAP_SPECS
) -> dict[str, list[Finding]]:
    return {p.name: validate_file(p, specs) for p in sorted(maps_dir.glob("*.tmj"))}


# --- geometry ---------------------------------------------------------------------------


def cell_of(x: float, y: float) -> Cell:
    return (math.floor(x / TILE), math.floor(y / TILE))


def centre(cell: Cell) -> tuple[float, float]:
    return (cell[0] * TILE + TILE / 2, cell[1] * TILE + TILE / 2)


def _inside(px: float, py: float, r: Rect) -> bool:
    return r[0] <= px < r[2] and r[1] <= py < r[3]


def cells_of(o: MapObject) -> list[Cell]:
    """Cells an object marks: the point's cell, or the cells whose centre the rect holds."""
    if o.is_point:
        return [cell_of(o.x, o.y)]
    r = o.rect()
    cells = []
    for cy in range(math.floor(r[1] / TILE), math.ceil(r[3] / TILE)):
        for cx in range(math.floor(r[0] / TILE), math.ceil(r[2] / TILE)):
            if _inside(*centre((cx, cy)), r):
                cells.append((cx, cy))
    return cells


def neighbours(cell: Cell) -> Iterator[Cell]:
    x, y = cell
    yield from ((x, y - 1), (x + 1, y), (x, y + 1), (x - 1, y))


def _valid_rect(o: MapObject) -> bool:
    return o.shape == "rectangle" and o.width > 0 and o.height > 0 and not o.raw.get("rotation")


class WalkGrid:
    """The collision grid of a map (see the module doc for the walk model)."""

    def __init__(self, width: int, height: int, rects: Iterable[Rect]):
        self.width, self.height = width, height
        self.rects = list(rects)

    @classmethod
    def from_map(cls, m: TiledMap) -> WalkGrid:
        return cls(m.width, m.height, [o.rect() for o in m.of_type("collision") if _valid_rect(o)])

    def in_bounds(self, cell: Cell) -> bool:
        return 0 <= cell[0] < self.width and 0 <= cell[1] < self.height

    def walkable(self, cell: Cell) -> bool:
        if not self.in_bounds(cell):
            return False
        cx, cy = centre(cell)
        return not any(_inside(cx, cy, r) for r in self.rects)

    def can_step(self, a: Cell, b: Cell) -> bool:
        if abs(a[0] - b[0]) + abs(a[1] - b[1]) != 1:
            return False
        if not (self.walkable(a) and self.walkable(b)):
            return False
        (ax, ay), (bx, by) = centre(a), centre(b)
        lo_x, hi_x, lo_y, hi_y = min(ax, bx), max(ax, bx), min(ay, by), max(ay, by)
        for x0, y0, x1, y1 in self.rects:
            if ay == by and y0 <= ay < y1 and x0 < hi_x and x1 > lo_x:
                return False
            if ax == bx and x0 <= ax < x1 and y0 < hi_y and y1 > lo_y:
                return False
        return True

    def reachable(self, start: Iterable[Cell]) -> set[Cell]:
        seen = {c for c in start if self.walkable(c)}
        queue = deque(sorted(seen))
        while queue:
            cur = queue.popleft()
            for nxt in neighbours(cur):
                if nxt not in seen and self.can_step(cur, nxt):
                    seen.add(nxt)
                    queue.append(nxt)
        return seen


# --- rules ------------------------------------------------------------------------------


@rule("map-header")
def _map_header(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    raw = m.raw
    if raw.get("type") != "map":
        yield "top-level type must be 'map'"
    if raw.get("orientation") != "orthogonal":
        yield "orientation must be orthogonal"
    if raw.get("infinite"):
        yield "map must not be infinite"
    if (m.tilewidth, m.tileheight) != (TILE, TILE):
        yield f"tile size {m.tilewidth}x{m.tileheight}, expected {TILE}x{TILE}"
    if m.width <= 0 or m.height <= 0:
        yield f"bad map size {m.width}x{m.height}"
    for lyr in m.tile_layers():
        name = lyr.get("name")
        data = lyr.get("data")
        if lyr.get("encoding") not in (None, "csv") or not isinstance(data, list):
            yield f"tile layer {name!r}: data must be a plain JSON array (CSV encoding)"
            continue
        if (lyr.get("width"), lyr.get("height")) != (m.width, m.height):
            yield f"tile layer {name!r}: size differs from the map"
        if len(data) != m.width * m.height:
            yield f"tile layer {name!r}: {len(data)} cells, expected {m.width * m.height}"


@rule("tilesets")
def _tilesets(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    if not m.tilesets:
        yield "no tilesets"
    prev_end = 1
    prev_label = ""
    for ts in sorted(m.tilesets, key=lambda t: t.firstgid):
        label = ts.source or f"firstgid {ts.firstgid}"
        if ts.error:
            yield ts.error
            continue
        src = ts.source or ""
        if Path(src).is_absolute() or not re.fullmatch(r"tilesets/[a-z0-9-]+\.tsj", src):
            yield f"tileset source {src!r} must be a relative 'tilesets/<name>.tsj'"
        if ts.firstgid < prev_end:
            yield f"tileset {label}: firstgid {ts.firstgid} overlaps the previous tileset"
        elif prev_label and ts.firstgid < prev_end + GID_HEADROOM:
            yield (
                f"tileset {prev_label}: only {ts.firstgid - prev_end} spare ids before "
                f"{label} (firstgid {ts.firstgid}); keep >= {GID_HEADROOM} so appended "
                "tiles never renumber the map"
            )
        prev_label = label
        count = int((ts.data or {}).get("tilecount", 0))
        prev_end = ts.firstgid + count
        for tile in ts.tiles.values():
            if not tile.image_path.is_file():
                yield f"tileset {label}: image missing for tile {tile.name!r}"


def _gids(m: TiledMap) -> Iterator[tuple[str, int]]:
    for lyr in m.tile_layers():
        data = lyr.get("data")
        if not isinstance(data, list):
            continue
        for i, gid in enumerate(data):
            if isinstance(gid, int) and gid:
                yield (f"layer {lyr.get('name')!r} cell {i}", gid)
            elif not isinstance(gid, int):
                yield (f"layer {lyr.get('name')!r} cell {i}", -1)
    for o in m.objects:
        if o.gid is not None:
            yield (o.describe(), o.gid)


@rule("gids")
def _gids_resolve(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    for where, gid in _gids(m):
        if gid < 0 or m.tile(gid) is None:
            yield f"{where}: GID {gid & GID_MASK if gid >= 0 else gid} resolves to no tile"


@rule("tile-objects")
def _tile_objects(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    for o in m.objects:
        if o.gid is None:
            continue
        if o.layer != PROPS_LAYER:
            yield f"{o.describe()}: tile objects belong in the {PROPS_LAYER!r} layer"
        if o.raw.get("rotation"):
            yield f"{o.describe()}: rotated tile objects are not supported"
        tile = m.tile(o.gid)
        for p in o.properties:
            key = p.get("name")
            if key == "seatOf" and tile and tile.prop("seatPart") == "front":
                if p.get("type") != "object" or not _type_ok("object", p.get("value")):
                    yield f"{o.describe()}: seatOf must be an object reference"
            elif key == "slot" and tile and tile.name.startswith(STUDIO_DOOR):
                if p.get("type") != "int" or p.get("value") not in SLOTS:
                    yield f"{o.describe()}: slot must be an int in {SLOTS}"
            else:
                yield f"{o.describe()}: tile object property {key!r} is not allowed"
        if tile and (o.width, o.height) != (tile.width, tile.height):
            yield (
                f"{o.describe()} ({tile.name}): size {o.width:g}x{o.height:g} "
                f"differs from the sprite {tile.width}x{tile.height}"
            )


@rule("object-types")
def _object_types(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    for lyr in m.object_layers():
        name = lyr.get("name")
        if name != PROPS_LAYER and name not in KINDS:
            yield f"unknown object layer {name!r} (allowed: {PROPS_LAYER}, {', '.join(KINDS)})"
    for o in m.objects:
        if o.layer == PROPS_LAYER:
            if o.gid is None:
                yield f"{o.describe()}: the {PROPS_LAYER!r} layer holds tile objects only"
            continue
        if o.layer in KINDS and o.type != o.layer:
            yield f"{o.describe()}: object type must be {o.layer!r} (its layer)"
        if o.type in KINDS and o.type not in ("collision", "door", "seat", "light"):
            if o.shape not in KINDS[o.type]:
                yield f"{o.describe()}: shape {o.shape} not allowed ({sorted(KINDS[o.type])})"
            if o.raw.get("rotation"):
                yield f"{o.describe()}: must not be rotated"


def _type_ok(tiled_type: str, value: Any) -> bool:
    if tiled_type == "string":
        return isinstance(value, str)
    if tiled_type in ("int", "object"):
        return isinstance(value, int) and not isinstance(value, bool)
    if tiled_type == "float":
        return isinstance(value, int | float) and not isinstance(value, bool)
    if tiled_type == "bool":
        return isinstance(value, bool)
    if tiled_type == "color":
        return isinstance(value, str) and bool(COLOR.match(value))
    return False


@rule("properties")
def _properties(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    for o in m.objects:
        if o.gid is not None:
            continue
        schema = PROPERTIES.get(o.type, {})
        seen: set[str] = set()
        for p in o.properties:
            key = p.get("name")
            if key in seen:
                yield f"{o.describe()}: duplicate property {key!r}"
            seen.add(key)
            if key not in schema:
                yield f"{o.describe()}: unknown property {key!r}"
                continue
            want = schema[key][0]
            if p.get("type", "string") != want or not _type_ok(want, p.get("value")):
                yield (
                    f"{o.describe()}: property {key!r} must be a {want} "
                    f"(got {p.get('type', 'string')} {p.get('value')!r})"
                )
        for key, (want, required) in schema.items():
            if required and key not in seen:
                yield f"{o.describe()}: missing {want} property {key!r}"


@rule("collision")
def _collision(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    for o in m.of_type("collision"):
        if not _valid_rect(o):
            yield f"{o.describe()}: must be an unrotated rectangle with a positive size"
            continue
        x0, y0, x1, y1 = o.rect()
        if x0 < 0 or y0 < 0 or x1 > m.width * TILE or y1 > m.height * TILE:
            yield f"{o.describe()}: extends outside the map"


def _collision_mask(m: TiledMap) -> Image.Image:
    mask = Image.new("L", (m.width * TILE, m.height * TILE), 0)
    draw = ImageDraw.Draw(mask)
    for x0, y0, x1, y1 in WalkGrid.from_map(m).rects:
        draw.rectangle((x0, y0, x1 - 1, y1 - 1), fill=255)
    return mask


def _uncovered(mask: Image.Image, need: Image.Image, at: tuple[int, int]) -> int:
    """Pixels set in ``need`` (L, 0/255) placed at ``at`` that ``mask`` does not cover."""
    canvas = Image.new("L", mask.size, 0)
    canvas.paste(need, at)
    missing = ImageChops.subtract(canvas, mask)
    return missing.histogram()[255]


@rule("collision-complete")
def _collision_complete(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    """Explicit collision must cover every drawn pixel of a colliding grid tile and
    every colliding prop's footprint (the server never reads tileset flags)."""
    mask = _collision_mask(m)
    for lyr in m.tile_layers():
        data = lyr.get("data")
        if not isinstance(data, list) or len(data) != m.width * m.height:
            continue
        for i, gid in enumerate(data):
            tile = m.tile(gid) if isinstance(gid, int) else None
            if not tile or not tile.prop("collides") or not tile.image_path.is_file():
                continue
            alpha = tile.image().getchannel("A").point(lambda a: 255 if a else 0)
            if gid & FLIP_H:
                alpha = alpha.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
            if gid & FLIP_V:
                alpha = alpha.transpose(Image.Transpose.FLIP_TOP_BOTTOM)
            cell = (i % m.width, i // m.width)
            n = _uncovered(mask, alpha, (cell[0] * TILE, cell[1] * TILE))
            if n:
                yield (
                    f"layer {lyr.get('name')!r} cell {cell} ({tile.name}) collides "
                    f"but {n} drawn px are outside every collision rect"
                )
    for o in m.objects:
        tile = m.tile(o.gid) if o.gid is not None else None
        if not tile or not tile.prop("collides"):
            continue
        fw, fh = int(tile.prop("footprintW", 1)), int(tile.prop("footprintH", 1))
        fx = int(tile.prop("footprintX", 0) or 0)
        x0 = o.x + fx * TILE
        if (o.gid or 0) & FLIP_H:
            x0 = o.x + o.width - (fx + fw) * TILE
        need = Image.new("L", (fw * TILE, fh * TILE), 255)
        n = _uncovered(mask, need, (round(x0), round(o.y - fh * TILE)))
        if n:
            yield f"{o.describe()} ({tile.name}): {n} footprint px outside every collision rect"


@rule("spawn")
def _spawn(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    spawns = m.of_type("spawn")
    if not spawns:
        yield "no spawn object"
    grid = WalkGrid.from_map(m)
    for o in spawns:
        cells = cells_of(o)
        if not cells:
            yield f"{o.describe()}: covers no cell centre"
        for c in cells:
            if not grid.walkable(c):
                yield f"{o.describe()}: cell {c} is blocked or outside the map"


@rule("doors")
def _doors(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    grid = WalkGrid.from_map(m)
    for o in m.of_type("door"):
        if not _valid_rect(o):
            yield f"{o.describe()}: must be an unrotated rectangle over its approach tile(s)"
            continue
        target = o.prop("target")
        if not isinstance(target, str) or not DOOR_TARGET.match(target):
            yield (
                f"{o.describe()}: target {target!r} not one of elevator | exit | "
                "studio:<1-4> | public-studio:<1|2>"
            )
        slot = o.prop("slot")
        if slot is not None and target != f"studio:{slot}":
            yield f"{o.describe()}: slot {slot!r} does not match target {target!r}"
        cells = cells_of(o)
        if not cells:
            yield f"{o.describe()}: covers no cell centre"
        for c in cells:
            if not grid.walkable(c):
                yield f"{o.describe()}: approach cell {c} is blocked or outside the map"


def seat_cell(o: MapObject) -> Cell:
    return cell_of(*o.anchor())


@rule("seats")
def _seats(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    grid = WalkGrid.from_map(m)
    for o in m.of_type("seat"):
        if o.shape not in KINDS["seat"] or o.raw.get("rotation"):
            yield f"{o.describe()}: must be a point or an unrotated rectangle"
            continue
        if not o.is_point and not (0 < o.width <= TILE and 0 < o.height <= TILE):
            yield f"{o.describe()}: a seat rect is at most one tile"
        facing = o.prop("facing")
        if facing is not None and facing not in FACINGS:
            yield f"{o.describe()}: facing {facing!r} not in {FACINGS}"
        group = o.prop("group")
        if group is not None and not (isinstance(group, str) and group):
            yield f"{o.describe()}: group must be a non-empty string"
        cell = seat_cell(o)
        if not grid.in_bounds(cell):
            yield f"{o.describe()}: outside the map"
        elif not any(grid.walkable(n) for n in neighbours(cell)):
            yield f"{o.describe()}: no walkable 4-neighbour to sit down from"


def seat_prop(m: TiledMap, o: MapObject) -> tuple[MapObject, Any] | None:
    """Resolve only the explicitly linked owner, never overlapping bounding boxes."""
    owner = o.prop("seatOf")
    if not _type_ok("object", owner):
        return None
    owners = [p for p in m.objects if p.id == owner]
    p = owners[0] if len(owners) == 1 and owners[0].layer == PROPS_LAYER else None
    tile = m.tile(p.gid) if p and p.gid is not None else None
    if p is None or tile is None or not tile.prop("seat"):
        return None
    x, y = o.anchor()
    x0, y0, x1, y1 = p.rect()
    return (p, tile) if x0 <= x < x1 and y0 <= y < y1 else None


@rule("seat-owner")
def _seat_owner(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    for o in m.of_type("seat"):
        if seat_prop(m, o) is None:
            yield f"{o.describe()}: seatOf must reference its containing seat prop"
    for o in m.objects:
        tile = m.tile(o.gid) if o.gid is not None else None
        if tile is None or tile.prop("seatPart") != "back":
            continue
        fronts = [p for p in m.objects if p.layer == PROPS_LAYER and p.prop("seatOf") == o.id]
        if len(fronts) != 1:
            yield f"{o.describe()}: split seat needs exactly one front part"
            continue
        front = fronts[0]
        ft = m.tile(front.gid) if front.gid is not None else None
        if (
            ft is None
            or ft.prop("seatPart") != "front"
            or ft.prop("partFacing") != tile.prop("partFacing")
            or front.rect() != o.rect()
        ):
            yield f"{o.describe()}: front part must share its owner's facing and rectangle"
    for o in m.objects:
        tile = m.tile(o.gid) if o.gid is not None else None
        if tile is None or tile.prop("seatPart") != "front":
            continue
        owner = next(
            (p for p in m.objects if p.id == o.prop("seatOf") and p.layer == PROPS_LAYER), None
        )
        ot = m.tile(owner.gid) if owner and owner.gid is not None else None
        if not _type_ok("object", o.prop("seatOf")) or ot is None or ot.prop("seatPart") != "back":
            yield f"{o.describe()}: front part seatOf must reference a split seat back"


@rule("seat-facing")
def _seat_facing(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    """Match the seat anchor to its chair prop, never to a rug or nearby table."""
    for o in m.of_type("seat"):
        found = seat_prop(m, o)
        if found is None:
            continue  # seat-surface reports missing furniture
        p, tile = found
        expected = tile.prop("seatFacing")
        if o.prop("facing") != expected:
            yield (
                f"{o.describe()}: facing {o.prop('facing')!r} must match "
                f"{p.describe()} ({tile.name}) seatFacing {expected!r}"
            )


@rule("seat-surface")
def _seat_surface(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    """A seat sits on a seat prop, at its seat surface: the sit frame's `feet`
    go on the seat point, so a point off the surface floats or sinks the sitter."""
    for o in m.of_type("seat"):
        found = seat_prop(m, o)
        if found is None:
            yield f"{o.describe()}: not on a seat prop (a `props` tile with `seat`)"
            continue
        p, tile = found
        seat_y = tile.prop("seatY")
        if not isinstance(seat_y, int):
            yield f"{o.describe()}: seat prop {tile.name!r} has no int `seatY`"
            continue
        surface = p.rect()[1] + seat_y
        y = o.anchor()[1]
        if abs(y - surface) > SEAT_TOLERANCE:
            yield (
                f"{o.describe()}: y {y:g} is {y - surface:+g} px from the seat surface of "
                f"{tile.name!r} (y {surface:g} = prop top + seatY {seat_y}); "
                f"keep within {SEAT_TOLERANCE} px"
            )


def client_approaches(m: TiledMap, o: MapObject, grid: WalkGrid) -> set[Cell]:
    """Feet (cell centre) within the half-open interaction rectangle grown by 32px."""
    x0, y0, x1, y1 = o.rect()
    return {
        (x, y)
        for y in range(m.height)
        for x in range(m.width)
        if grid.walkable((x, y))
        and x0 - TILE <= x * TILE + TILE / 2 < x1 + TILE
        and y0 - TILE <= y * TILE + TILE / 2 < y1 + TILE
    }


@rule("client-interactions")
def _client_interactions(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    grid = WalkGrid.from_map(m)
    for kind in ("board", "computer"):
        objects = m.of_type(kind)
        if len(objects) > 1:
            yield f"at most one {kind} per map"
        for o in objects:
            if not _valid_rect(o):
                yield f"{o.describe()}: must be an unrotated positive rectangle"
            elif not client_approaches(m, o, grid):
                yield f"{o.describe()}: no walkable approach within 32px reach"


@rule("reachability")
def _reachability(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    grid = WalkGrid.from_map(m)
    for s in m.of_type("spawn"):
        start = [c for c in cells_of(s) if grid.walkable(c)]
        if not start:
            continue  # reported by `spawn`
        reach = grid.reachable(start)
        for d in m.of_type("door"):
            for c in cells_of(d):
                if grid.walkable(c) and c not in reach:
                    yield f"{s.describe()} cannot reach {d.describe()} cell {c}"
        for seat in m.of_type("seat"):
            around = [n for n in neighbours(seat_cell(seat)) if grid.walkable(n)]
            if around and not any(n in reach for n in around):
                yield f"{s.describe()} cannot reach a cell next to {seat.describe()}"
        for kind in ("board", "computer"):
            for o in m.of_type(kind):
                if not client_approaches(m, o, grid) & reach:
                    yield f"{s.describe()} cannot reach {o.describe()} within 32px"
        for el in m.of_type("elevator"):  # a click target on the blocked sprite
            near = {n for c in cells_of(el) for n in (c, *neighbours(c)) if grid.walkable(n)}
            if not near & reach:
                yield f"{s.describe()} cannot reach a cell on or next to {el.describe()}"


@rule("frame")
def _frame(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    """M2b: every map is closed by collision on its outer ring of cells (the drawn
    top wall, side walls and bottom finish). So no ring cell is walkable and no
    walk step, or continuous move, reaches the map edge."""
    grid = WalkGrid.from_map(m)
    mask = _collision_mask(m)
    w, h = m.width, m.height
    ring = sorted({(x, y) for x in range(w) for y in (0, h - 1)}
                  | {(x, y) for y in range(h) for x in (0, w - 1)})  # fmt: skip
    cell = Image.new("L", (TILE, TILE), 255)
    for c in ring:
        if grid.walkable(c):
            yield f"outer-ring cell {c} is walkable: close the frame with a collision rect"
        elif n := _uncovered(mask, cell, (c[0] * TILE, c[1] * TILE)):
            yield f"outer-ring cell {c}: {n} px outside every collision rect"


def sprite_box_escapes(grid: WalkGrid, points: Iterable[tuple[float, float]] = ()) -> Iterator[str]:
    """Walkable points (the server's: an integer point in a walkable cell and in no
    collision rect, plus the given seat points) whose avatar box, 32x32 with the
    feet at its bottom centre, leaves the map rectangle."""
    wpx, hpx = grid.width * TILE, grid.height * TILE
    walk = Image.new("L", (wpx, hpx), 0)
    draw = ImageDraw.Draw(walk)
    for cy in range(grid.height):
        for cx in range(grid.width):
            if grid.walkable((cx, cy)):
                draw.rectangle((cx * TILE, cy * TILE, cx * TILE + TILE - 1, cy * TILE + TILE - 1),
                               fill=255)  # fmt: skip
    for x0, y0, x1, y1 in grid.rects:
        draw.rectangle((x0, y0, x1 - 1, y1 - 1), fill=0)
    # feet at the integer point (x, y) draw the box [x - 16, x + 16) x [y - 32, y); the band
    # treats a point as its pixel [x, x + 1), so the right edge is checked 1 px stricter
    half = SPRITE_W // 2
    band = Image.new("L", (wpx, hpx), 255)
    ImageDraw.Draw(band).rectangle((half, SPRITE_H, wpx - half - 1, hpx - 1), fill=0)
    bad = ImageChops.darker(walk, band)
    if box := bad.getbbox():
        n = bad.histogram()[255]
        yield (
            f"{n} walkable px (within {box}) put the {SPRITE_W}x{SPRITE_H} avatar partly "
            "outside the map: frame the map edge with collision"
        )
    for x, y in points:
        if not (half <= x <= wpx - half and SPRITE_H <= y <= hpx):
            yield f"seat point ({x:g}, {y:g}) puts the avatar partly outside the map"


@rule("sprite-inside")
def _sprite_inside(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    """M2b R1: the walk model stays foot-point, so the frame must keep the whole
    avatar sprite inside the map from every point the server accepts."""
    yield from sprite_box_escapes(WalkGrid.from_map(m), [o.anchor() for o in m.of_type("seat")])


@rule("lights")
def _lights(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    for o in m.of_type("light"):
        if not o.is_point:
            yield f"{o.describe()}: must be a point"
        radius, intensity = o.prop("radius"), o.prop("intensity")
        if _type_ok("float", radius) and not (LIGHT_RADIUS[0] < radius <= LIGHT_RADIUS[1]):
            lo, hi = LIGHT_RADIUS
            yield f"{o.describe()}: radius {radius} not in ({lo:g}, {hi:g}]"
        if _type_ok("float", intensity) and not (
            LIGHT_INTENSITY[0] < intensity <= LIGHT_INTENSITY[1]
        ):
            yield f"{o.describe()}: intensity {intensity} not in (0, 1]"
        if not (0 <= o.x <= m.width * TILE and 0 <= o.y <= m.height * TILE):
            yield f"{o.describe()}: outside the map"


@rule("map-spec")
def _map_spec(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    if spec is None:
        yield f"no map spec for {m.name!r}: add it to MAP_SPECS (size and required objects)"


@rule("required")
def _required(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    if spec is None:
        return
    for kind in spec.kinds:
        if not m.of_type(kind):
            yield f"{m.name} needs a {kind!r} object"
    targets = [o.prop("target") for o in m.of_type("door")]
    for t in spec.doors:
        n = targets.count(t)
        if n != 1:
            yield f"{m.name} needs exactly one door with target {t!r} (found {n})"
    if not spec.slots:
        return
    door_slots = [o.prop("slot") for o in m.of_type("door") if o.prop("slot") is not None]
    plates = [o.prop("slot") for o in m.of_type("nameplate")]
    props = [o.prop("slot") for o in m.objects if o.gid is not None and o.prop("slot") is not None]
    for s in spec.slots:
        for what, found in (("door", door_slots), ("nameplate", plates), ("door prop", props)):
            n = found.count(s)
            if n != 1:
                yield f"{m.name} needs exactly one {what} with slot {s} (found {n})"


@rule("size")
def _size(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    if spec is None:
        return
    (w0, w1), (h0, h1) = spec.width, spec.height
    if not (w0 <= m.width <= w1 and h0 <= m.height <= h1):
        yield (f"{m.name} is {m.width}x{m.height} tiles; its spec allows {w0}..{w1} x {h0}..{h1}")


STUDIO_DESIGNS = ("studio-listening", "studio-recording", "studio-vinyl", "studio-live")
for _design in STUDIO_DESIGNS:
    MAP_SPECS[_design] = MapSpec(
        width=(10, 16), height=(8, 12), kinds=("computer", "seat", "booth"), doors=("exit",)
    )


@rule("studio-design")
def _studio_design(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    """R8/R9: one top-wall exit, connected floor, bounded interactive layout."""
    if m.name not in STUDIO_DESIGNS:
        return
    for kind, low, high in [
        ("computer", 1, 1),
        ("door", 1, 1),
        ("spawn", 1, 1),
        ("seat", 1, 10),
        ("light", 0, 12),
    ]:
        if not low <= len(m.of_type(kind)) <= high:
            yield f"{kind} count must be {low}..{high}"
    required = {
        "floor",
        "walls",
        "glass",
        "props",
        "collision",
        "spawn",
        "door",
        "seat",
        "light",
        "computer",
        "booth",
    }
    if missing := required - {layer.get("name") for layer in m.layers}:
        yield f"missing layers: {sorted(missing)}"
    doors, spawns = m.of_type("door"), m.of_type("spawn")
    if len(doors) != 1 or len(spawns) != 1:
        return
    door, spawn = doors[0], spawns[0]
    if door.y != 2 * TILE or door.width != TILE or door.height != TILE or door.x % TILE:
        yield "exit must be one tile directly in front of the top wall (y=64)"
    if (spawn.x, spawn.y, spawn.width, spawn.height) != (door.x, door.y + TILE, TILE, TILE):
        yield "spawn must be the walkable tile directly below the exit"
    exit_doors = [
        o
        for o in m.objects
        if o.gid
        and m.tile(o.gid)
        and m.tile(o.gid).name == m.name.removeprefix("studio-") + "-exit-door"
    ]
    if not any(o.x == door.x and o.y == door.y for o in exit_doors):
        yield "exit needs its design exit-door sprite in the top wall"
    grid = WalkGrid.from_map(m)
    reachable = grid.reachable(cells_of(spawn))
    walkable = {(x, y) for y in range(m.height) for x in range(m.width) if grid.walkable((x, y))}
    if unreachable := walkable - reachable:
        yield f"disconnected walkable cells: {sorted(unreachable)}"
    if not any(c in reachable for booth in m.of_type("booth") for c in cells_of(booth)):
        yield "booth needs a reachable unblocked cell for the performer"
    from ..generators.web_maps import map_bytes, tileset_outputs, web_map

    if len(map_bytes(web_map(m.raw, tileset_outputs(), used_only=True))) > 60 * 1024:
        yield "web map exceeds 60 KB"


@rule("exit-door-clearance")
def _exit_door_clearance(m: TiledMap, spec: MapSpec | None) -> Iterator[str]:
    """Wall props must leave the full exit sprite rectangle unobscured.

    Use half-open rectangles: a decoration touching the door edge is legal.
    Include the legacy glass door so older layouts get the same protection.
    """
    props = [(o, m.tile(o.gid)) for o in m.objects if o.layer == "props" and o.gid]
    exits = [
        o
        for o, tile in props
        if tile and (tile.name == "glass-door" or tile.name.endswith("-exit-door"))
    ]
    for door in exits:
        dx0, dy0, dx1, dy1 = door.rect()
        for obj, tile in props:
            if obj.id == door.id or not tile or not tile.prop("wallMounted"):
                continue
            x0, y0, x1, y1 = obj.rect()
            if x0 < dx1 and dx0 < x1 and y0 < dy1 and dy0 < y1:
                yield f"{obj.describe()}: wall prop intersects exit-door #{door.id}"
