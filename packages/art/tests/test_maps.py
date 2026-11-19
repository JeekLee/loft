"""A5: map validator (``loft-art validate-maps``) and composer (``render-map``).

``tests/fixtures/mini.tmj`` is a tiny valid map (6x5). Each bad-map case
copies it into a temp ``maps/`` dir (with ``tilesets`` linked to the repo's),
breaks one thing and expects the matching rule to fail. The three real maps
must pass; map-specific rules are checked by breaking copies of them.
"""

from __future__ import annotations

import copy
import json
import subprocess
from collections.abc import Callable
from pathlib import Path

import pytest
from PIL import Image

from loft_art import cli
from loft_art.generators import map_conformance
from loft_art.maps import validate as v
from loft_art.maps.conformance import walk_vector
from loft_art.maps.render import render_map
from loft_art.maps.tmj import load_map

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[2]
MAPS = REPO / "maps"
MINI = json.loads((HERE / "fixtures" / "mini.tmj").read_text())
REAL = (
    "hall-1f",
    "floor-template",
    "studio",
    "studio-listening",
    "studio-recording",
    "studio-vinyl",
    "studio-live",
)
# the fixture is not a real map: the tests give it its own spec
SPECS = {**v.MAP_SPECS, "mini": v.MapSpec(width=(6, 6), height=(5, 5))}


def write_map(tmp_path: Path, data: dict, name: str = "mini") -> Path:
    maps = tmp_path / "maps"
    maps.mkdir(exist_ok=True)
    link = maps / "tilesets"
    if not link.exists():
        link.symlink_to(MAPS / "tilesets", target_is_directory=True)
    path = maps / f"{name}.tmj"
    path.write_text(json.dumps(data, indent=2))
    return path


def layer(data: dict, name: str) -> dict:
    return next(lyr for lyr in data["layers"] if lyr["name"] == name)


def obj(data: dict, layer_name: str, i: int = 0) -> dict:
    return layer(data, layer_name)["objects"][i]


def prop(o: dict, name: str) -> dict:
    return next(p for p in o["properties"] if p["name"] == name)


def png(path: Path) -> Image.Image:
    with Image.open(path) as im:
        return im.convert("RGBA")


def rules_failing(path: Path) -> set[str]:
    return {e.rule for e in v.validate_file(path, SPECS)}


def add_layer(d: dict, name: str, objects: list[dict]) -> None:
    d["layers"].append(
        {"draworder": "topdown", "id": 90 + len(d["layers"]), "name": name, "objects": objects,
         "opacity": 1, "type": "objectgroup", "visible": True, "x": 0, "y": 0}
    )  # fmt: skip


def mk(oid: int, kind: str, **fields) -> dict:
    return {"id": oid, "name": "", "rotation": 0, "type": kind, "visible": True,
            "x": 0, "y": 0, "width": 0, "height": 0, **fields}  # fmt: skip


# --- the good fixture and the real maps pass -------------------------------------------


def test_mini_fixture_is_valid(tmp_path):
    assert v.validate_file(write_map(tmp_path, MINI), SPECS) == []


def test_unknown_map_stem_fails(tmp_path):
    # no MAP_SPECS entry (e.g. a renamed map): must not silently skip per-map checks
    assert {e.rule for e in v.validate_file(write_map(tmp_path, MINI, "hall-2f"))} == {"map-spec"}


@pytest.mark.parametrize("name", REAL)
def test_real_maps_are_valid(name):
    errors = v.validate_file(MAPS / f"{name}.tmj")
    assert errors == [], "\n".join(map(str, errors))


def test_validate_maps_cli_passes_on_the_repo(capsys):
    assert cli.main(["validate-maps"]) == 0
    out = capsys.readouterr().out
    for name in REAL:
        assert f"ok: {name}.tmj" in out


def test_validate_maps_cli_fails_and_names_the_rule(tmp_path, capsys):
    bad = copy.deepcopy(MINI)
    layer(bad, "spawn")["objects"] = []
    write_map(tmp_path, bad)
    assert cli.main(["validate-maps", "--maps-dir", str(tmp_path / "maps")]) == 1
    assert "mini.tmj: [spawn]" in capsys.readouterr().out


def test_validate_maps_cli_fails_on_an_empty_dir(tmp_path):
    assert cli.main(["validate-maps", "--maps-dir", str(tmp_path)]) == 1


# --- each rule fails on a crafted bad map ----------------------------------------------


def _set(path: list, value) -> Callable[[dict], None]:
    def mutate(d: dict) -> None:
        target = d
        for key in path[:-1]:
            target = target[key]
        target[path[-1]] = value

    return mutate


def no_spawn(d):
    layer(d, "spawn")["objects"] = []


def spawn_on_wall(d):
    obj(d, "spawn").update(x=16, y=16)


def door_bad_target(d):
    prop(obj(d, "door"), "target")["value"] = "studio:5"


def door_missing_target(d):
    obj(d, "door")["properties"] = []


def door_on_wall(d):
    obj(d, "door")["y"] = 32


def seat_bad_facing(d):
    prop(obj(d, "seat"), "facing")["value"] = "north"


def seat_wrong_chair_facing(d):
    prop(obj(d, "seat"), "facing")["value"] = "down"


def seat_no_facing(d):
    obj(d, "seat")["properties"] = [{"name": "group", "type": "string", "value": "bar"}]


def seat_boxed_in(d):
    obj(d, "seat").update(x=16, y=16)  # inside the wall, all neighbours are wall


def seat_too_big(d):
    obj(d, "seat").update(point=False, x=128, y=96, width=64, height=32)


def wall_splits_map(d):
    layer(d, "collision")["objects"].append(
        {"height": 160, "id": 99, "name": "", "rotation": 0, "type": "collision",
         "visible": True, "width": 32, "x": 96, "y": 0}
    )  # fmt: skip


def thin_wall_splits_map(d):
    layer(d, "collision")["objects"].append(
        {"height": 160, "id": 99, "name": "", "rotation": 0, "type": "collision",
         "visible": True, "width": 8, "x": 96, "y": 0}
    )  # fmt: skip


def bad_layer_gid(d):
    layer(d, "floor")["data"][14] = 9999


def bad_object_gid(d):
    obj(d, "props")["gid"] = 9999


def stretched_tile_object(d):
    obj(d, "props")["width"] = 64


def door_target_wrong_type(d):
    obj(d, "door")["properties"] = [{"name": "target", "type": "int", "value": 1}]


def unknown_property(d):
    obj(d, "door")["properties"].append({"name": "traget", "type": "string", "value": "x"})


def light_intensity_out_of_range(d):
    prop(obj(d, "light"), "intensity")["value"] = 1.5


def light_radius_zero(d):
    prop(obj(d, "light"), "radius")["value"] = 0


def light_bad_color(d):
    prop(obj(d, "light"), "color")["value"] = "red"


def light_missing_radius(d):
    o = obj(d, "light")
    o["properties"] = [p for p in o["properties"] if p["name"] != "radius"]


def collision_ellipse(d):
    obj(d, "collision", 1)["ellipse"] = True


def collision_empty(d):
    obj(d, "collision", 1)["width"] = 0


def prop_footprint_uncovered(d):
    del layer(d, "collision")["objects"][1]  # the stool's rect


def wall_uncovered(d):
    obj(d, "collision", 0)["height"] = 40


def object_type_mismatch(d):
    obj(d, "door")["type"] = "dor"


def unknown_object_layer(d):
    layer(d, "light")["name"] = "lights"


def missing_tileset_file(d):
    d["tilesets"][1]["source"] = "tilesets/nope.tsj"


def absolute_tileset_source(d):
    d["tilesets"][1]["source"] = str(MAPS / "tilesets" / "fixtures.tsj")


def embedded_tileset(d):
    d["tilesets"][3] = {"firstgid": 3001, "name": "studio", "tiles": []}


def wrong_tile_size(d):
    d["tilewidth"] = 16


def infinite_map(d):
    d["infinite"] = True


def short_layer_data(d):
    layer(d, "floor")["data"] = layer(d, "floor")["data"][:-1]


def tile_object_outside_props(d):
    stool = layer(d, "props")["objects"].pop()
    layer(d, "light")["objects"].append(stool)


def tile_object_with_properties(d):
    obj(d, "props")["properties"] = [{"name": "slot", "type": "int", "value": 1}]


def studio_door_bad_slot(d):
    layer(d, "props")["objects"].append(
        mk(40, "", gid=1001 + 9, x=0, y=64, width=32, height=64,
           properties=[{"name": "slot", "type": "string", "value": "1"}])
    )  # fmt: skip


def firstgid_overlap(d):
    d["tilesets"][1]["firstgid"] = 20


def firstgid_no_headroom(d):
    d["tilesets"][1]["firstgid"] = 40  # interior has 32 tiles: only 7 spare ids


def seat_floating(d):
    obj(d, "seat")["y"] = 99  # 6 px above the stool top


def seat_off_furniture(d):
    obj(d, "seat")["x"] = 112  # the cell left of the stool


def booth_as_point(d):
    add_layer(d, "booth", [mk(41, "booth", x=96, y=112, point=True)])


def booth_rotated(d):
    add_layer(d, "booth", [mk(41, "booth", x=96, y=96, width=32, height=32, rotation=45)])


def nameplate_slot_wrong_type(d):
    bad = [{"name": "slot", "type": "string", "value": "1"}]
    add_layer(d, "nameplate", [mk(42, "nameplate", x=8, y=8, width=16, height=8, properties=bad)])


def door_slot_mismatch(d):
    obj(d, "door")["properties"].append({"name": "slot", "type": "int", "value": 2})


def light_not_point(d):
    obj(d, "light").update(point=False, width=16, height=16)


def light_outside_map(d):
    obj(d, "light")["x"] = 1000


def seat_empty_group(d):
    prop(obj(d, "seat"), "group")["value"] = ""


def frame_open(d):
    layer(d, "collision")["objects"] = [
        o for o in layer(d, "collision")["objects"] if o["name"] != "frame right"
    ]  # the foot could walk up to the map's right edge


def frame_too_thin(d):
    next(o for o in layer(d, "collision")["objects"] if o["name"] == "frame left")["width"] = 8


def frame_gap(d):
    next(o for o in layer(d, "collision")["objects"] if o["name"] == "frame bottom")["width"] = 127


def seat_on_the_frame(d):
    # a stool against the right frame with its seat point 8 px from the map edge: the
    # frame, the seat and its surface are all valid, only the seated sprite leaves the map
    obj(d, "props").update(x=160)
    obj(d, "seat")["x"] = 184
    del layer(d, "collision")["objects"][1]  # the frame covers the stool now


def elevator_unreachable(d):
    add_layer(d, "elevator", [mk(44, "elevator", x=128, y=0, width=32, height=32)])  # in the wall


GLASS_PANE = 1 + 26  # interior `glass-wall-pane`: drawn at x 0..7 of its cell
FLIP_H = 0x80000000


def glass_layer(d, gid):
    data = [0] * (6 * 5)
    data[3 * 6 + 3] = gid  # cell (3,3), inside the frame
    glass = {"data": data, "height": 5, "id": 80, "name": "glass", "opacity": 1,
             "type": "tilelayer", "visible": True, "width": 6, "x": 0, "y": 0}  # fmt: skip
    d["layers"].insert(1, glass)
    layer(d, "collision")["objects"].append(
        mk(43, "collision", x=96, y=96, width=8, height=32)  # the left 8-px strip
    )


def glass_flipped_uncovered(d):
    glass_layer(d, GLASS_PANE | FLIP_H)  # drawn at the right edge, rect still on the left


BAD_CASES = {
    "board_no_approach": (
        lambda d: add_layer(d, "board", [mk(800, "board", x=-1000, y=-1000, width=32, height=32)]),
        "client-interactions",
    ),
    "no_spawn": (no_spawn, "spawn"),
    "spawn_on_wall": (spawn_on_wall, "spawn"),
    "door_bad_target": (door_bad_target, "doors"),
    "door_missing_target": (door_missing_target, "properties"),
    "door_on_wall": (door_on_wall, "doors"),
    "seat_bad_facing": (seat_bad_facing, "seats"),
    "seat_wrong_chair_facing": (seat_wrong_chair_facing, "seat-facing"),
    "seat_no_facing": (seat_no_facing, "properties"),
    "seat_boxed_in": (seat_boxed_in, "seats"),
    "seat_too_big": (seat_too_big, "seats"),
    "wall_splits_map": (wall_splits_map, "reachability"),
    "thin_wall_splits_map": (thin_wall_splits_map, "reachability"),
    "bad_layer_gid": (bad_layer_gid, "gids"),
    "bad_object_gid": (bad_object_gid, "gids"),
    "stretched_tile_object": (stretched_tile_object, "tile-objects"),
    "door_target_wrong_type": (door_target_wrong_type, "properties"),
    "unknown_property": (unknown_property, "properties"),
    "light_intensity_out_of_range": (light_intensity_out_of_range, "lights"),
    "light_radius_zero": (light_radius_zero, "lights"),
    "light_bad_color": (light_bad_color, "properties"),
    "light_missing_radius": (light_missing_radius, "properties"),
    "collision_ellipse": (collision_ellipse, "collision"),
    "collision_empty": (collision_empty, "collision"),
    "prop_footprint_uncovered": (prop_footprint_uncovered, "collision-complete"),
    "wall_uncovered": (wall_uncovered, "collision-complete"),
    "object_type_mismatch": (object_type_mismatch, "object-types"),
    "unknown_object_layer": (unknown_object_layer, "object-types"),
    "missing_tileset_file": (missing_tileset_file, "tilesets"),
    "absolute_tileset_source": (absolute_tileset_source, "tilesets"),
    "embedded_tileset": (embedded_tileset, "tilesets"),
    "wrong_tile_size": (wrong_tile_size, "map-header"),
    "infinite_map": (infinite_map, "map-header"),
    "short_layer_data": (short_layer_data, "map-header"),
    "tile_object_outside_props": (tile_object_outside_props, "tile-objects"),
    "tile_object_with_properties": (tile_object_with_properties, "tile-objects"),
    "studio_door_bad_slot": (studio_door_bad_slot, "tile-objects"),
    "firstgid_overlap": (firstgid_overlap, "tilesets"),
    "firstgid_no_headroom": (firstgid_no_headroom, "tilesets"),
    "seat_owner": (lambda d: obj(d, "seat")["properties"].pop(), "seat-owner"),
    "seat_floating": (seat_floating, "seat-surface"),
    "seat_off_furniture": (seat_off_furniture, "seat-surface"),
    "booth_as_point": (booth_as_point, "object-types"),
    "booth_rotated": (booth_rotated, "object-types"),
    "nameplate_slot_wrong_type": (nameplate_slot_wrong_type, "properties"),
    "door_slot_mismatch": (door_slot_mismatch, "doors"),
    "light_not_point": (light_not_point, "lights"),
    "light_outside_map": (light_outside_map, "lights"),
    "seat_empty_group": (seat_empty_group, "seats"),
    "glass_flipped_uncovered": (glass_flipped_uncovered, "collision-complete"),
    "frame_open": (frame_open, "frame"),
    "frame_gap": (frame_gap, "frame"),
    "frame_too_thin": (frame_too_thin, "sprite-inside"),
    "frame_open_sprite": (frame_open, "sprite-inside"),
    "elevator_unreachable": (elevator_unreachable, "reachability"),
    "seat_on_the_frame": (seat_on_the_frame, "sprite-inside"),
}


def test_sprite_inside_fails_alone_at_map_level(tmp_path):
    bad = copy.deepcopy(MINI)
    seat_on_the_frame(bad)
    assert rules_failing(write_map(tmp_path, bad)) == {"sprite-inside"}


@pytest.mark.parametrize("case", sorted(BAD_CASES))
def test_rule_fails_on_bad_map(tmp_path, case):
    mutate, rule = BAD_CASES[case]
    bad = copy.deepcopy(MINI)
    mutate(bad)
    assert rule in rules_failing(write_map(tmp_path, bad))


def test_every_rule_has_a_failing_case():
    covered = {rule for _, rule in BAD_CASES.values()} | {
        "required",
        "size",
        "map-spec",
        "studio-design",
        "exit-door-clearance",  # Intersection/touching fixtures live in test_exit_doors.py.
    }
    assert covered >= {r.name for r in v.RULES}


def test_glass_strip_coverage_is_flip_aware(tmp_path):
    d = copy.deepcopy(MINI)
    glass_layer(d, GLASS_PANE)  # unflipped: the left strip rect covers it
    assert "collision-complete" not in rules_failing(write_map(tmp_path, d))


def test_thin_wall_blocks_the_step_but_not_the_cells(tmp_path):
    d = copy.deepcopy(MINI)
    thin_wall_splits_map(d)
    m = load_map(write_map(tmp_path, d))
    grid = v.WalkGrid.from_map(m)
    assert grid.walkable((3, 3)) and grid.walkable((2, 3))
    assert not grid.can_step((2, 3), (3, 3))
    assert grid.can_step((3, 3), (3, 2))


# --- map-specific rules, on broken copies of the real maps ------------------------------


def real(name: str) -> dict:
    return json.loads((MAPS / f"{name}.tmj").read_text())


def drop_objects(d: dict, kind: str, pred=lambda o: True) -> None:
    for lyr in d["layers"]:
        if lyr["type"] == "objectgroup":
            lyr["objects"] = [o for o in lyr["objects"] if not (o["type"] == kind and pred(o))]


def target_is(t):
    return lambda o: any(p["name"] == "target" and p["value"] == t for p in o["properties"])


def duplicate_door(d, t):
    door = next(
        o for lyr in d["layers"] if lyr["type"] == "objectgroup"
        for o in lyr["objects"] if o["type"] == "door" and target_is(t)(o)
    )  # fmt: skip
    layer(d, "door")["objects"].append({**door, "id": 9999})


REQUIRED_CASES = {
    "hall-no-nowPlaying": ("hall-1f", lambda d: drop_objects(d, "nowPlaying")),
    "hall-no-elevator": ("hall-1f", lambda d: drop_objects(d, "elevator")),
    "hall-no-board": ("hall-1f", lambda d: drop_objects(d, "board")),
    "hall-no-door-ps1": (
        "hall-1f",
        lambda d: drop_objects(d, "door", target_is("public-studio:1")),
    ),
    "hall-no-door-ps2": (
        "hall-1f",
        lambda d: drop_objects(d, "door", target_is("public-studio:2")),
    ),
    "hall-no-door-elevator": ("hall-1f", lambda d: drop_objects(d, "door", target_is("elevator"))),
    "floor-no-studio-3": (
        "floor-template",
        lambda d: drop_objects(d, "door", target_is("studio:3")),
    ),
    "floor-twice-studio-2": ("floor-template", lambda d: duplicate_door(d, "studio:2")),
    "floor-no-elevator": ("floor-template", lambda d: drop_objects(d, "elevator")),
    "floor-no-door-elevator": (
        "floor-template",
        lambda d: drop_objects(d, "door", target_is("elevator")),
    ),
    "floor-no-floorLabel": ("floor-template", lambda d: drop_objects(d, "floorLabel")),
    "floor-no-nameplate": ("floor-template", lambda d: drop_objects(d, "nameplate")),
    "studio-no-booth": ("studio", lambda d: drop_objects(d, "booth")),
    "studio-no-exit": ("studio", lambda d: drop_objects(d, "door", target_is("exit"))),
    "floor-door-without-slot": ("floor-template", lambda d: drop_slot(d, "door", 3)),
    "floor-door-prop-without-slot": ("floor-template", lambda d: drop_slot(d, "", 2)),
}


def drop_slot(d: dict, kind: str, slot: int) -> None:
    for lyr in d["layers"]:
        for o in lyr.get("objects", []):
            props = o.get("properties", [])
            if o["type"] == kind and {"name": "slot", "type": "int", "value": slot} in props:
                o["properties"] = [p for p in props if p["name"] != "slot"]
                return
    raise AssertionError(f"no {kind!r} object with slot {slot}")


@pytest.mark.parametrize("case", sorted(REQUIRED_CASES))
def test_required_objects_per_map(tmp_path, case):
    name, mutate = REQUIRED_CASES[case]
    d = real(name)
    mutate(d)
    assert "required" in rules_failing(write_map(tmp_path, d, name))


def widen(d: dict, extra: int) -> dict:
    w0 = d["width"]
    d["width"] += extra
    for lyr in d["layers"]:
        if lyr["type"] == "tilelayer":
            lyr["width"] += extra
            rows = [lyr["data"][i : i + w0] for i in range(0, len(lyr["data"]), w0)]
            lyr["data"] = [g for row in rows for g in [*row, *[0] * extra]]
    return d


@pytest.mark.parametrize(("name", "extra", "ok"), [
    ("hall-1f", 1, True),  # "12x7 안팎" + frame: 15 wide is still the design's size
    ("hall-1f", 2, False),
    ("floor-template", 1, True),
    ("floor-template", 2, False),
    ("studio", 1, False),  # the design fixes the studio at 8x7 (+ frame: 10x8)
])  # fmt: skip
def test_map_size_matches_design(tmp_path, name, extra, ok):
    d = widen(real(name), extra)
    assert ("size" not in rules_failing(write_map(tmp_path, d, name))) == ok


def test_real_map_sizes():
    sizes = {
        n: (load_map(MAPS / f"{n}.tmj").width, load_map(MAPS / f"{n}.tmj").height) for n in REAL
    }
    # M2b: the M2 rooms (12x7, 15x7, 8x7) plus a one-tile frame left, right and bottom
    assert sizes == {
        "hall-1f": (14, 8),
        "floor-template": (17, 8),
        "studio": (10, 8),
        "studio-listening": (12, 9),
        "studio-recording": (13, 10),
        "studio-vinyl": (12, 10),
        "studio-live": (16, 12),
    }


@pytest.mark.parametrize("name", REAL)
def test_real_maps_are_framed(name):
    """M2b: the outer ring is blocked, so the 32x32 avatar never hangs off the map."""
    vec = json.loads((MAPS / "conformance" / f"{name}.walk.json").read_text())
    rows = vec["rows"]
    assert set(rows[0]) == set(rows[-1]) == {"#"}
    assert all(row[0] == row[-1] == "#" for row in rows)
    m = load_map(MAPS / f"{name}.tmj")
    names = {m.tile(g).name for lyr in m.tile_layers() for g in lyr["data"] if g}
    assert {"frame-left", "frame-right", "frame-bottom"} <= {n.replace("-grey", "") for n in names}
    # the side walls beside the top wall rows carry no baseboard (it runs along the floor only)
    walls = next(lyr for lyr in m.tile_layers() if lyr["name"] == "walls")["data"]
    for y in range(m.height - 1):
        inner = m.tile(walls[y * m.width + 1])
        top_wall = inner is not None and not inner.name.startswith("frame-")
        for x, side in ((0, "left"), (m.width - 1, "right")):
            got = m.tile(walls[y * m.width + x]).name.replace("-grey", "")
            assert got == f"frame-{side}" + ("-wall" if top_wall else ""), (name, x, y)


def test_sprite_box_rule_checks_every_walkable_point():
    # foot at x 16 (pixel 16 uncovered) keeps the box [0, 32): ok; pixel 15 would not
    grid = v.WalkGrid(3, 3, [(0, 0, 96, 32), (0, 0, 16, 96), (80, 0, 96, 96), (0, 64, 96, 96)])
    assert list(v.sprite_box_escapes(grid)) == []
    grid = v.WalkGrid(3, 3, [(0, 0, 96, 32), (0, 0, 15, 96), (80, 0, 96, 96), (0, 64, 96, 96)])
    assert list(v.sprite_box_escapes(grid))


@pytest.mark.parametrize("name", REAL)
def test_real_maps_reference_the_shared_tilesets(name):
    d = real(name)
    assert all(ts["source"].startswith("tilesets/") for ts in d["tilesets"])
    kinds = {
        o["type"] for lyr in d["layers"] if lyr["type"] == "objectgroup" for o in lyr["objects"]
    }
    assert {"spawn", "collision", "door", "seat", "light"} <= kinds


# --- renderer ---------------------------------------------------------------------------


def test_render_size_and_pixels(tmp_path):
    path = write_map(tmp_path, MINI)
    im = render_map(load_map(path), scale=1)
    assert im.size == (6 * 32, 5 * 32)
    wood = png(REPO / "apps/web/public/assets/art/tiles/interior.png")
    assert im.getpixel((5, 70)) == wood.getpixel((5, 6))  # floor cell (0,2) = wood-floor-1
    stool = png(REPO / "apps/web/public/assets/art/props/lpbar/bar-stool.png")
    xs, ys = next((x, y) for y in range(32) for x in range(32) if stool.getpixel((x, y))[3])
    assert im.getpixel((128 + xs, 96 + ys)) == stool.getpixel((xs, ys))


def test_render_scale_and_debug(tmp_path):
    m = load_map(write_map(tmp_path, MINI))
    plain = render_map(m, scale=3)
    assert plain.size == (6 * 96, 5 * 96)
    debug = render_map(m, scale=3, debug=True)
    assert debug.size == plain.size and debug.tobytes() != plain.tobytes()
    assert render_map(m, scale=3).tobytes() == plain.tobytes()  # deterministic


def test_render_draws_props_in_depth_order(tmp_path):
    d = copy.deepcopy(MINI)
    # a plant one tile lower, overlapping the stool: listed first, drawn last (lower bottom y)
    plant_gid = 2001 + 24
    layer(d, "props")["objects"].insert(
        0, {"gid": plant_gid, "height": 32, "id": 50, "name": "", "rotation": 0, "type": "",
            "visible": True, "width": 32, "x": 128, "y": 140}
    )  # fmt: skip
    im = render_map(load_map(write_map(tmp_path, d)), scale=1)
    plant = png(REPO / "apps/web/public/assets/art/props/lpbar/potted-plant.png")
    for y in range(32):
        for x in range(32):
            if plant.getpixel((x, y))[3]:
                assert im.getpixel((128 + x, 108 + y)) == plant.getpixel((x, y))


def repo_state() -> tuple[str, list[tuple[str, int, int]]]:
    """git status of the whole repo plus (name, size, mtime) of every file in maps/."""
    status = subprocess.run(
        ["git", "-C", str(REPO), "status", "--porcelain", "--untracked-files=all", "--ignored"],
        check=True, capture_output=True, text=True,
    ).stdout  # fmt: skip
    files = sorted(
        (str(p.relative_to(MAPS)), p.stat().st_size, p.stat().st_mtime_ns)
        for p in MAPS.rglob("*") if p.is_file()
    )  # fmt: skip
    return status, files


def test_render_map_cli_writes_only_the_given_path(tmp_path):
    path = write_map(tmp_path, MINI)
    out = tmp_path / "out" / "mini.png"
    before = repo_state()
    real_before = sorted(p.name for p in tmp_path.iterdir())
    for args in ([str(path)], [str(MAPS / "studio.tmj")]):
        assert cli.main(["render-map", *args, str(out), "--scale", "2", "--debug"]) == 0
    assert png(out).size == (10 * 64, 8 * 64)  # the framed studio
    assert sorted(p.name for p in out.parent.iterdir()) == ["mini.png"]
    assert sorted(p.name for p in tmp_path.iterdir()) == sorted([*real_before, "out"])
    assert repo_state() == before  # nothing in the repo (maps/ included) was touched


# --- walk-model conformance vectors (maps/conformance/<map>.walk.json) ------------------


def brute_force_walk(raw: dict) -> tuple[set, set]:
    """An independent reading of the README walk model, straight from the JSON:
    blocked cells, and blocked steps found by sampling each centre-to-centre
    segment every 0.5 px (exact for integer rects and centres)."""
    rects = [
        (o["x"], o["y"], o["x"] + o["width"], o["y"] + o["height"])
        for lyr in raw["layers"] if lyr["type"] == "objectgroup"
        for o in lyr["objects"] if o["type"] == "collision"
    ]  # fmt: skip
    w, h = raw["width"], raw["height"]

    def inside(px, py):
        return any(x0 <= px < x1 and y0 <= py < y1 for x0, y0, x1, y1 in rects)

    blocked = {(x, y) for y in range(h) for x in range(w) if inside(32 * x + 16, 32 * y + 16)}
    steps = set()
    for y in range(h):
        for x in range(w):
            for nx, ny in ((x + 1, y), (x, y + 1)):
                if nx >= w or ny >= h or (x, y) in blocked or (nx, ny) in blocked:
                    continue
                (ax, ay), (bx, by) = (32 * x + 16, 32 * y + 16), (32 * nx + 16, 32 * ny + 16)
                samples = [(ax + (bx - ax) * k / 64, ay + (by - ay) * k / 64) for k in range(65)]
                if any(inside(px, py) for px, py in samples):
                    steps.add(((x, y), (nx, ny)))
    return blocked, steps


@pytest.mark.parametrize("name", REAL)
def test_conformance_vector_matches_the_walk_model(name):
    vec = json.loads((MAPS / "conformance" / f"{name}.walk.json").read_text())
    m = load_map(MAPS / f"{name}.tmj")
    assert vec == walk_vector(m)  # committed vector = validate.py's WalkGrid
    blocked, steps = brute_force_walk(real(name))  # = an independent implementation
    assert {tuple(c) for c in vec["blockedCells"]} == blocked
    assert {(tuple(a), tuple(b)) for a, b in vec["blockedSteps"]} == steps
    assert ["".join("#" if (x, y) in blocked else "." for x in range(m.width))
            for y in range(m.height)] == vec["rows"]  # fmt: skip
    assert (vec["model"], vec["width"], vec["height"]) == ("loft-walk-v2", m.width, m.height)


def test_studio_glass_wall_blocks_only_its_steps():
    vec = json.loads((MAPS / "conformance" / "studio.walk.json").read_text())
    assert vec["blockedSteps"] == [[[6, 2], [7, 2]], [[6, 3], [7, 3]], [[6, 4], [7, 4]]]
    assert vec["rows"][5][6:8] == ".."  # the doorway (6,5) -> (7,5) is open


def test_conformance_generator_covers_every_map(tmp_path):
    out = map_conformance.build()
    assert sorted(out) == [
        f"maps/conformance/{n}.walk.json"
        for n in sorted(REAL, key=lambda name: name + ".walk.json")
    ]
    d = copy.deepcopy(MINI)
    thin_wall_splits_map(d)
    built = map_conformance.build(write_map(tmp_path, d).parent)
    vec = json.loads(built["maps/conformance/mini.walk.json"])
    assert [[2, 3], [3, 3]] in vec["blockedSteps"]


def test_conformance_vector_lists_object_cells():
    """v2: door/spawn/seat cells, so a loader asserts its object parsing too."""
    vec = json.loads((MAPS / "conformance" / "floor-template.walk.json").read_text())
    walkable = {(x, y) for y, row in enumerate(vec["rows"]) for x, c in enumerate(row) if c == "."}
    targets = sorted(d["target"] for d in vec["doorCells"])
    assert targets == ["elevator", "studio:1", "studio:2", "studio:3", "studio:4"]
    for d in vec["doorCells"]:
        assert d["cells"] and {tuple(c) for c in d["cells"]} <= walkable
        if d["target"].startswith("studio:"):
            assert d["slot"] == int(d["target"].split(":")[1])
    assert vec["spawnCells"] and {tuple(c) for c in vec["spawnCells"]} <= walkable
    for s in vec["seatCells"]:
        x, y = s["cell"]
        assert (x, y) not in walkable  # on the (colliding) bench
        assert [s["point"][0] // 32, s["point"][1] // 32] == s["cell"]
        assert s["facing"] in ("up", "down", "left", "right")


def test_hall_lower_floor_is_open_for_gathering():
    """H3: retain the hall footprint and bar while clearing the lower carpet."""
    data = json.loads((MAPS / "hall-1f.tmj").read_text())
    assert (data["width"], data["height"]) == (14, 8)
    assert [o["id"] for o in layer(data, "props")["objects"]] == list(range(1, 24))
    assert [o["id"] for o in layer(data, "seat")["objects"]] == list(range(52, 57))
    vector = walk_vector(load_map(MAPS / "hall-1f.tmj"))
    assert vector["rows"][5:7] == ["#............#", "#............#"]
    # The cafe lights remain as ambient pools on the open carpet.
    assert [o["id"] for o in layer(data, "light")["objects"]] == list(range(64, 70))


def test_corridor_elevator_plant_is_removed():
    data = json.loads((MAPS / "floor-template.tmj").read_text())
    assert 17 not in [o["id"] for o in layer(data, "props")["objects"]]
    assert 21 not in [o["id"] for o in layer(data, "collision")["objects"]]
    assert 19 in [o["id"] for o in layer(data, "props")["objects"]]
    vector = walk_vector(load_map(MAPS / "floor-template.tmj"))
    assert [3, 3] not in vector["blockedCells"]


@pytest.mark.parametrize("name", REAL)
def test_each_seat_facing_matches_its_position_matched_chair(tmp_path, name):
    data = json.loads((MAPS / f"{name}.tmj").read_text())
    for seat in layer(data, "seat")["objects"]:
        bad = copy.deepcopy(data)
        changed = next(o for o in layer(bad, "seat")["objects"] if o["id"] == seat["id"])
        original = prop(changed, "facing")["value"]
        prop(changed, "facing")["value"] = "down" if original == "up" else "up"
        errors = v.validate_file(write_map(tmp_path, bad, name))
        matching = [e for e in errors if e.rule == "seat-facing"]
        assert len(matching) == 1
        assert "seatFacing" in str(matching[0])


def test_studio_floor_contacts_match_collision_bottoms():
    m = load_map(MAPS / "studio.tmj")
    for prop_id, collision_name in [(4, "bookshelf"), (6, "speaker L"), (8, "speaker R")]:
        p = next(o for o in m.objects if o.id == prop_id)
        collision = next(o for o in m.of_type("collision") if o.raw.get("name") == collision_name)
        assert p.y == collision.y + collision.height == 96


@pytest.mark.parametrize("owner", [None, 9999, 5, True, "9"])
def test_seat_owner_rejects_missing_dangling_nonseat_and_bad_types(tmp_path, owner):
    d = real("studio")
    s = obj(d, "seat")
    s["properties"] = [p for p in s["properties"] if p["name"] != "seatOf"]
    if owner is not None:
        s["properties"].append({"name": "seatOf", "type": "object", "value": owner})
    assert "seat-owner" in rules_failing(write_map(tmp_path, d, "studio"))


def test_seat_owner_cannot_point_at_another_seat_prop(tmp_path):
    d = real("studio")
    s = obj(d, "seat")
    s["properties"] = [p for p in s["properties"] if p["name"] != "seatOf"]
    s["properties"].append({"name": "seatOf", "type": "object", "value": 11})
    assert "seat-owner" in rules_failing(write_map(tmp_path, d, "studio"))


@pytest.mark.parametrize("fault", ["missing", "duplicate", "misaligned", "orphan", "wrong-facing"])
def test_split_front_requires_one_aligned_owner(tmp_path, fault):
    d = real("studio")
    props = layer(d, "props")["objects"]
    front = next(p for p in props if p["name"] == "leather-sofa-front")
    if fault == "missing":
        props.remove(front)
    elif fault == "duplicate":
        props.append({**front, "id": 999})
    elif fault == "misaligned":
        front["x"] += 1
    elif fault == "orphan":
        prop(front, "seatOf")["value"] = 999
    else:
        # Chair and sofa now both face up. Mutate only the loaded fixture's
        # facing so this remains an orientation test, not a size/type test.
        m = load_map(write_map(tmp_path, d, "studio"))
        tile = m.tile(front["gid"])
        tile.properties["partFacing"] = "down" if tile.prop("partFacing") == "up" else "up"
        assert "seat-owner" in {e.rule for e in v.validate_map(m, SPECS)}
        return
    assert "seat-owner" in rules_failing(write_map(tmp_path, d, "studio"))


def test_seat_owner_reference_must_be_unambiguous(tmp_path):
    d = real("studio")
    props = layer(d, "props")["objects"]
    props.append(copy.deepcopy(next(p for p in props if p["id"] == 9)))
    assert "seat-owner" in rules_failing(write_map(tmp_path, d, "studio"))


@pytest.mark.parametrize("kind", ["board", "computer"])
@pytest.mark.parametrize("bad", ["duplicate", "point", "unreachable"])
def test_client_interaction_rects(tmp_path, kind, bad):
    d = copy.deepcopy(MINI)
    objects = [mk(800, kind, x=64, y=32, width=32, height=32)]
    if bad == "duplicate":
        objects.append(mk(801, kind, x=64, y=32, width=32, height=32))
    elif bad == "point":
        objects[0].update(point=True, width=0, height=0)
    else:
        objects[0].update(x=-1000, y=-1000)
    add_layer(d, kind, objects)
    assert "client-interactions" in rules_failing(write_map(tmp_path, d))
