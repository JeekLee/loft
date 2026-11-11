"""A3: interior grid tileset + fixtures image-collection tileset."""

import io
import json
import os
import posixpath
import subprocess
import sys

import pytest
from PIL import Image

from loft_art import palette
from loft_art.generators import interior as gen
from loft_art.grid import TILE
from loft_art.interior import tileset as ts
from loft_art.interior.doors import PLATE_CENTER
from loft_art.interior.floors import RUNNER_EDGE
from loft_art.registry import discover

# Pinned tile ids: maps reference these GIDs. Append-only — never edit a line.
PINNED_INTERIOR = [
    "wood-floor-1",
    "wood-floor-2",
    "wood-floor-3",
    "wood-floor-4",
    "carpet-red-1",
    "carpet-red-2",
    "runner-top",
    "runner-bottom",
    "runner-left",
    "runner-right",
    "runner-top-left",
    "runner-top-right",
    "runner-bottom-left",
    "runner-bottom-right",
    "booth-floor-1",
    "booth-floor-2",
    "wall-cream-top",
    "wall-cream-top-plain",
    "wall-cream",
    "wall-cream-wainscot",
    "wall-grey-top",
    "wall-grey-bottom",
    "acoustic-panel",
    "acoustic-panel-base",
    "glass-wall-cap",
    "glass-wall-post",
    "glass-wall-pane",
    "glass-wall-pane-top",
    "glass-wall-pane-bottom",
    "glass-wall-end-top",
    "glass-wall-end-bottom",
    "wall-void",
    # M2b: the map frame (side walls and bottom finish), warm then studio grey
    "frame-left",
    "frame-right",
    "frame-bottom",
    "frame-bottom-left",
    "frame-bottom-right",
    "frame-grey-left",
    "frame-grey-right",
    "frame-grey-bottom",
    "frame-grey-bottom-left",
    "frame-grey-bottom-right",
    # M2b fix round 1: the side wall beside the top wall rows (no baseboard there)
    "frame-left-wall",
    "frame-right-wall",
    "frame-grey-left-wall",
    "frame-grey-right-wall",
    "listening-floor-1",
    "listening-floor-2",
    "recording-floor-1",
    "recording-floor-2",
    "vinyl-floor-1",
    "vinyl-floor-2",
    "live-floor-1",
    "live-floor-2",
    "listening-wall-top",
    "listening-wall-base",
    "recording-wall-top",
    "recording-wall-base",
    "vinyl-wall-top",
    "vinyl-wall-base",
    "live-wall-top",
    "live-wall-base",
]
PINNED_FIXTURES = [
    "elevator",
    "studio-door-occupied",
    "studio-door-occupied-mint",
    "studio-door-occupied-amber",
    "studio-door-occupied-pink",
    "studio-door-locked",
    "studio-door-locked-mint",
    "studio-door-locked-amber",
    "studio-door-locked-pink",
    "studio-door-empty",
    "public-studio-door-1",
    "public-studio-door-2",
    "glass-door",
    "bulletin-board",
    "night-window",
    "wall-sconce",
    "album-frame-pink",
    "album-frame-blue",
    "album-frame-yellow",
    "album-frame-violet",
    "album-frame-mint",
    "music-note",
    "floor-sign",
]

TOP_KEYS = {"type", "version", "tiledversion", "name", "tilewidth", "tileheight", "tilecount"}
TOP_KEYS |= {"columns", "margin", "spacing", "tiles"}


@pytest.fixture(scope="module")
def outputs():
    out = {}
    for g in gen.GENERATORS:
        out.update(g.build())
    return out


def load(outputs, path):
    return json.loads(outputs[path].decode("utf-8"))


def png(outputs, path):
    return Image.open(io.BytesIO(outputs[path]))


def props(tile):
    return {p["name"]: (p["type"], p["value"]) for p in tile["properties"]}


# -- registration -----------------------------------------------------------
def test_generators_are_registered():
    names = {g.name for g in discover()}
    assert {"interior-tiles", "fixtures"} <= names


def test_outputs_live_in_a3_lane(outputs):
    for path in outputs:
        assert (
            path.startswith("apps/web/public/assets/art/tiles/")
            or path.startswith("apps/web/public/assets/art/fixtures/")
            or path in (ts.INTERIOR_TSJ, ts.FIXTURES_TSJ)
        ), path
    assert ts.INTERIOR_TSJ == "maps/tilesets/interior.tsj"
    assert ts.FIXTURES_TSJ == "maps/tilesets/fixtures.tsj"
    assert ts.INTERIOR_PNG == "apps/web/public/assets/art/tiles/interior.png"


# -- stable names / ids -----------------------------------------------------
def test_interior_ids_are_append_only():
    names = [t.name for t, _ in ts.GRID_TILES]
    assert names[: len(PINNED_INTERIOR)] == PINNED_INTERIOR
    assert len(set(names)) == len(names)


def test_fixture_ids_are_append_only():
    names = [t.name for t in ts.fixture_tiles()]
    assert names[: len(PINNED_FIXTURES)] == PINNED_FIXTURES
    assert len(set(names)) == len(names)


# -- palette and size rules -------------------------------------------------
def test_every_grid_tile_is_32_and_palette_compliant():
    for tile, canvas in ts.GRID_TILES:
        assert canvas.size == (TILE, TILE), tile.name
        palette.check_image(canvas.image())  # raises on off-palette / partial alpha


def test_every_fixture_is_grid_sized_and_palette_compliant():
    for t in ts.fixture_tiles():
        assert t.width % TILE == 0 and t.height % TILE == 0, t.name
        assert t.width > 0 and t.height > 0
        palette.check_image(t.canvas.image())


def test_pngs_decode_as_palette_rgba(outputs):
    for path, data in outputs.items():
        if path.endswith(".png"):
            im = Image.open(io.BytesIO(data))
            assert im.width % TILE == 0 and im.height % TILE == 0, path
            palette.check_image(im.convert("RGBA"))


# -- tile content sanity ----------------------------------------------------
def test_floors_and_solid_walls_are_opaque():
    for tile, canvas in ts.GRID_TILES:
        if tile.name.startswith("glass-wall"):
            continue
        assert all(canvas.is_filled(x, y) for y in range(TILE) for x in range(TILE)), tile.name


def test_glass_wall_segments_are_thin_and_on_the_left():
    for tile, canvas in ts.GRID_TILES:
        if not tile.name.startswith("glass-wall"):
            continue
        assert tile.kind == "wall" and tile.collides
        filled_x = {x for y in range(TILE) for x in range(TILE) if canvas.is_filled(x, y)}
        assert filled_x and max(filled_x) <= 7, tile.name


def test_floors_walk_and_walls_block():
    for tile, _ in ts.GRID_TILES:
        assert tile.kind in ("floor", "wall")
        assert tile.collides == (tile.kind == "wall"), tile.name


@pytest.mark.parametrize("family", ["frame", "frame-grey"])
def test_frame_tiles_meet_without_seams(family):
    """Side walls and the bottom finish: an outline on the map edge, a cap with a
    highlight, the trim on the room side, and the arms continue through the corners."""
    t = {tile.name: c for tile, c in ts.GRID_TILES}
    left, right, bottom = t[f"{family}-left"], t[f"{family}-right"], t[f"{family}-bottom"]
    bl, br = t[f"{family}-bottom-left"], t[f"{family}-bottom-right"]
    lw, rw = t[f"{family}-left-wall"], t[f"{family}-right-wall"]
    last = TILE - 1
    for y in range(TILE):
        for x in range(TILE):
            assert right.get(x, y) == left.get(last - x, y)  # right mirrors left
            assert rw.get(x, y) == lw.get(last - x, y)
            assert bottom.get(x, y) == left.get(last - y, x)  # bottom: trim on top
            assert br.get(x, y) == bl.get(last - x, y)
    for k in range(TILE):  # the corner continues both arms
        assert bl.get(last, k) == bottom.get(0, k)
        assert bl.get(k, 0) == left.get(k, last)
    # a closed edge: outline on the map edge (both edges of a corner)
    assert {left.get(0, y) for y in range(TILE)} == {lw.get(0, 0)} == {"OUTLINE"}
    assert {bottom.get(x, last) for x in range(TILE)} == {"OUTLINE"}
    assert {bl.get(0, k) for k in range(TILE)} | {bl.get(k, last) for k in range(TILE)} == {
        "OUTLINE"
    }
    # the cap is its own tone: not the ceiling band, not the outline, and lit on the room side
    cap = left.get(TILE // 2, 0)
    assert cap not in ("CEILING_BAND", "OUTLINE", "WALL_CREAM_3")
    row = [left.get(x, 0) for x in range(TILE)]
    assert len(set(row)) >= 5  # outline, shadow, cap, highlight, trim
    assert left.get(last, 0) != lw.get(last, 0)  # the baseboard runs only along the floor
    assert {lw.get(x, y) for y in range(TILE) for x in range(TILE)} >= {"OUTLINE", cap}


def test_runner_edges_are_gold():
    tiles = {t.name: c for t, c in ts.GRID_TILES}
    assert tiles["runner-top"].get(5, RUNNER_EDGE) == "RUNNER_GOLD"
    assert tiles["runner-bottom"].get(5, TILE - 1 - RUNNER_EDGE) == "RUNNER_GOLD"
    assert tiles["runner-left"].get(RUNNER_EDGE, 20) == "RUNNER_GOLD"
    assert tiles["runner-right"].get(TILE - 1 - RUNNER_EDGE, 20) == "RUNNER_GOLD"


def test_door_states_cover_occupied_locked_empty():
    states = {}
    for t in ts.fixture_tiles():
        if t.name.startswith("studio-door"):
            states.setdefault(t.extra["doorState"], []).append(t.name)
    assert set(states) == {"occupied", "locked", "empty"}
    assert states["empty"] == ["studio-door-empty"]


def test_occupied_plate_is_lit_and_empty_plate_is_dark():
    sprites = {t.name: t.canvas for t in ts.fixture_tiles()}
    occ, empty = sprites["studio-door-occupied"], sprites["studio-door-empty"]
    x, y = PLATE_CENTER
    assert occ.get(x, y) == "VIOLET"
    assert empty.get(x, y) not in ("VIOLET", "MINT", "AMBER", "PINK")
    locked = sprites["studio-door-locked"]
    assert "GOLD" in locked.colors() and "GOLD" not in occ.colors()  # padlock


# -- tileset JSON -----------------------------------------------------------
def test_interior_tsj_is_valid_tiled_json(outputs):
    tsj = load(outputs, ts.INTERIOR_TSJ)
    assert set(tsj) >= TOP_KEYS
    assert tsj["type"] == "tileset" and tsj["name"] == "interior"
    assert (tsj["tilewidth"], tsj["tileheight"]) == (TILE, TILE)
    image_path = posixpath.normpath(
        posixpath.join(posixpath.dirname(ts.INTERIOR_TSJ), tsj["image"])
    )
    assert image_path == ts.INTERIOR_PNG and image_path in outputs
    im = png(outputs, image_path)
    assert (tsj["imagewidth"], tsj["imageheight"]) == im.size
    assert tsj["columns"] == im.width // TILE
    assert tsj["tilecount"] == (im.width // TILE) * (im.height // TILE)
    assert [t["id"] for t in tsj["tiles"]] == list(range(len(tsj["tiles"])))
    for tile in tsj["tiles"]:
        p = props(tile)
        assert p["name"][0] == "string" and p["name"][1]
        assert p["kind"] == ("string", p["kind"][1]) and p["kind"][1] in ("floor", "wall")
        assert p["collides"][0] == "bool"


def test_interior_sheet_cells_match_tiles(outputs):
    im = png(outputs, ts.INTERIOR_PNG).convert("RGBA")
    cols = im.width // TILE
    for i, (_, canvas) in enumerate(ts.GRID_TILES):
        x, y = (i % cols) * TILE, (i // cols) * TILE
        assert im.crop((x, y, x + TILE, y + TILE)).tobytes() == canvas.image().tobytes()


def test_fixtures_tsj_is_valid_tiled_json(outputs):
    tsj = load(outputs, ts.FIXTURES_TSJ)
    assert set(tsj) >= TOP_KEYS
    assert tsj["type"] == "tileset" and tsj["name"] == "fixtures"
    assert tsj["columns"] == 0 and tsj["objectalignment"] == "bottomleft"
    assert tsj["tilecount"] == len(tsj["tiles"])
    for tile in tsj["tiles"]:
        p = props(tile)
        path = posixpath.normpath(posixpath.join(posixpath.dirname(ts.FIXTURES_TSJ), tile["image"]))
        assert path.startswith(ts.FIXTURES_DIR + "/") and path in outputs, path
        assert png(outputs, path).size == (tile["imagewidth"], tile["imageheight"])
        assert p["name"][0] == "string"
        assert p["kind"][0] == "string" and p["kind"][1] in ("fixture", "wall-decor")
        assert p["collides"][0] == "bool"
        assert p["wallMounted"] == ("bool", True)
        assert p["footprintW"][0] == "int" and p["footprintH"][0] == "int"
        # fixtures sit on wall rows: the footprint is the whole sprite
        assert p["footprintW"][1] * TILE == tile["imagewidth"], p["name"]
        assert p["footprintH"][1] * TILE == tile["imageheight"], p["name"]
        if p["name"][1].startswith("studio-door"):
            assert p["doorState"][0] == "string"
            assert p["doorState"][1] in ("occupied", "locked", "empty")


def test_fixture_ids_are_sequential(outputs):
    tsj = load(outputs, ts.FIXTURES_TSJ)
    assert [t["id"] for t in tsj["tiles"]] == list(range(len(tsj["tiles"])))
    assert [props(t)["name"][1] for t in tsj["tiles"]] == [t.name for t in ts.fixture_tiles()]


def test_every_fixture_png_is_listed_in_the_tileset(outputs):
    tsj = load(outputs, ts.FIXTURES_TSJ)
    listed = {
        posixpath.normpath(posixpath.join(posixpath.dirname(ts.FIXTURES_TSJ), t["image"]))
        for t in tsj["tiles"]
    }
    produced = {p for p in outputs if p.startswith(ts.FIXTURES_DIR + "/")}
    assert listed == produced


# -- determinism ------------------------------------------------------------
def test_build_twice_is_byte_identical(outputs):
    again = {}
    for g in gen.GENERATORS:
        again.update(g.build())
    assert again == outputs


def test_build_is_identical_across_processes(outputs):
    code = (
        "import hashlib,sys\n"
        "from loft_art.generators import interior as g\n"
        "out={}\n"
        "[out.update(x.build()) for x in g.GENERATORS]\n"
        "for k in sorted(out): print(k, hashlib.sha256(out[k]).hexdigest())\n"
    )
    env = {**os.environ, "PYTHONHASHSEED": "12345"}
    got = subprocess.run(
        [sys.executable, "-c", code], env=env, capture_output=True, text=True, check=True
    ).stdout
    import hashlib

    want = "".join(f"{k} {hashlib.sha256(outputs[k]).hexdigest()}\n" for k in sorted(outputs))
    assert got == want
