"""The two A3 tilesets, in their fixed, append-only tile order.

Tile id = position in ``GRID_TILES`` / ``fixture_tiles()``. Maps reference
these ids: append new tiles at the end, never reorder or remove.

Collision: floor tiles walk, wall tiles block. Fixtures and wall decor are all
wall-mounted on wall rows that already block, so they never collide
themselves (``collides: false``); their footprint is the whole sprite. Door
state is one sprite per state (``doorState`` on ``studio-door-*``).
"""

from __future__ import annotations

from ..grid import TILE, Canvas
from ..paths import ART, TILESETS
from ..sheet import pack, png_bytes
from ..tiled import GridTile, SpriteTile, collection_tileset, grid_tileset, tileset_bytes
from . import board, doors, elevator, floors, glass_wall, studio_designs, wall_decor, walls, window

INTERIOR_PNG = f"{ART}/tiles/interior.png"
INTERIOR_TSJ = f"{TILESETS}/interior.tsj"
FIXTURES_DIR = f"{ART}/fixtures"
FIXTURES_TSJ = f"{TILESETS}/fixtures.tsj"
COLUMNS = 8


def _floor(name: str, canvas: Canvas) -> tuple[GridTile, Canvas]:
    return GridTile(name, "floor", collides=False), canvas


def _wall(name: str, canvas: Canvas) -> tuple[GridTile, Canvas]:
    return GridTile(name, "wall", collides=True), canvas


GRID_TILES: tuple[tuple[GridTile, Canvas], ...] = (
    *(_floor(f"wood-floor-{i}", floors.wood(i)) for i in range(1, 5)),
    *(_floor(f"carpet-red-{i}", floors.carpet(i)) for i in range(1, 3)),
    _floor("runner-top", floors.runner(top=True)),
    _floor("runner-bottom", floors.runner(bottom=True)),
    _floor("runner-left", floors.runner(left=True)),
    _floor("runner-right", floors.runner(right=True)),
    _floor("runner-top-left", floors.runner(top=True, left=True)),
    _floor("runner-top-right", floors.runner(top=True, right=True)),
    _floor("runner-bottom-left", floors.runner(bottom=True, left=True)),
    _floor("runner-bottom-right", floors.runner(bottom=True, right=True)),
    *(_floor(f"booth-floor-{i}", floors.booth(i)) for i in range(1, 3)),
    _wall("wall-cream-top", walls.cream_top(duct=True)),
    _wall("wall-cream-top-plain", walls.cream_top(duct=False)),
    _wall("wall-cream", walls.cream()),
    _wall("wall-cream-wainscot", walls.wainscot()),
    _wall("wall-grey-top", walls.grey_top()),
    _wall("wall-grey-bottom", walls.grey_bottom()),
    _wall("acoustic-panel", walls.acoustic(base=False)),
    _wall("acoustic-panel-base", walls.acoustic(base=True)),
    *(
        _wall(f"glass-wall-{k}", glass_wall.piece(k))
        for k in ("cap", "post", "pane", "pane-top", "pane-bottom", "end-top", "end-bottom")
    ),
    _wall("wall-void", walls.void()),
    *(_wall(f"frame-{side}", walls.frame(side)) for side in walls.FRAME_SIDES),
    *(
        _wall(f"frame-grey-{side}", walls.frame(side, walls.FRAME_GREY))
        for side in walls.FRAME_SIDES
    ),
    *(_wall(f"frame-{side}", walls.frame(side)) for side in walls.FRAME_WALL_SIDES),
    *(
        _wall(f"frame-grey-{side}", walls.frame(side, walls.FRAME_GREY))
        for side in walls.FRAME_WALL_SIDES
    ),
    *(
        _floor(f"{design}-floor-{variant}", studio_designs.floor(design, variant))
        for design in ("listening", "recording", "vinyl", "live")
        for variant in (1, 2)
    ),
    *(
        _wall(f"{design}-wall-{part}", studio_designs.wall(design, top=part == "top"))
        for design in ("listening", "recording", "vinyl", "live")
        for part in ("top", "base")
    ),
)


def grid_sheet() -> Canvas:
    frames = [c for _, c in GRID_TILES]
    sheet = pack(frames, COLUMNS)
    if sheet.width != COLUMNS * TILE or sheet.height % TILE:  # pad to full rows
        full = Canvas(COLUMNS * TILE, -(-sheet.height // TILE) * TILE)
        full.paste(sheet, 0, 0)
        sheet = full
    return sheet


def _sprite(name: str, kind: str, canvas: Canvas, **extra: str) -> SpriteTile:
    return SpriteTile(
        name=name,
        kind=kind,
        collides=False,
        image=f"{FIXTURES_DIR}/{name}.png",
        canvas=canvas,
        footprint_w=canvas.width // TILE,
        footprint_h=canvas.height // TILE,
        wall_mounted=True,
        extra=extra,
    )


def fixture_tiles() -> list[SpriteTile]:
    tiles = [_sprite("elevator", "fixture", elevator.elevator())]
    for state in ("occupied", "locked"):
        for plate in doors.PLATE_COLORS[:4]:
            name = f"studio-door-{state}" + ("" if plate == "violet" else f"-{plate}")
            tiles.append(
                _sprite(
                    name,
                    "fixture",
                    doors.studio_door(state, plate),
                    doorState=state,
                    photoRect=",".join(map(str, doors.PHOTO_RECT)),
                )
            )
    tiles.append(
        _sprite("studio-door-empty", "fixture", doors.studio_door("empty"), doorState="empty")
    )
    tiles += [
        _sprite("public-studio-door-1", "fixture", doors.public_studio_door(1)),
        _sprite("public-studio-door-2", "fixture", doors.public_studio_door(2)),
        _sprite("glass-door", "fixture", doors.glass_door()),
        _sprite("bulletin-board", "fixture", board.bulletin_board()),
        _sprite("night-window", "wall-decor", window.night_window()),
        _sprite("wall-sconce", "wall-decor", wall_decor.sconce()),
        *(
            _sprite(f"album-frame-{color}", "wall-decor", wall_decor.album_frame(color))
            for color in wall_decor.ALBUM_COLORS
        ),
        _sprite("music-note", "wall-decor", wall_decor.music_note()),
        _sprite("floor-sign", "wall-decor", wall_decor.floor_sign()),
    ]
    for state in ("occupied", "locked"):
        for plate in doors.PLATE_COLORS[4:]:
            name = f"studio-door-{state}-{plate}"
            tiles.append(
                _sprite(
                    name,
                    "fixture",
                    doors.studio_door(state, plate),
                    doorState=state,
                    photoRect=",".join(map(str, doors.PHOTO_RECT)),
                )
            )
    # R25: retain the exact pre-M12 door art while the management flag is off.
    for state in ("occupied", "locked"):
        for plate in doors.PLATE_COLORS[:4]:
            suffix = "" if plate == "violet" else f"-{plate}"
            name = f"studio-door-{state}{suffix}-legacy"
            tiles.append(
                _sprite(
                    name,
                    "fixture",
                    doors.studio_door(state, plate, customized=False),
                    doorState=state,
                )
            )
    return tiles


def build_interior() -> dict[str, bytes]:
    sheet = grid_sheet()
    tsj = grid_tileset(
        name="interior",
        tsj_path=INTERIOR_TSJ,
        image_path=INTERIOR_PNG,
        image=sheet,
        tiles=[t for t, _ in GRID_TILES],
    )
    return {INTERIOR_PNG: png_bytes(sheet), INTERIOR_TSJ: tileset_bytes(tsj)}


def build_fixtures() -> dict[str, bytes]:
    tiles = fixture_tiles()
    for tile in tiles:
        if "photoRect" in tile.extra:
            doors.validate_photo_window(tile.canvas)
    out = {t.image: png_bytes(t.canvas) for t in tiles}
    out[FIXTURES_TSJ] = tileset_bytes(
        collection_tileset(name="fixtures", tsj_path=FIXTURES_TSJ, tiles=tiles)
    )
    return out
