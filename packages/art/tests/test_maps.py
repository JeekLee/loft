"""A5: map validator (``loft-art validate-maps``) and composer (``render-map``).

``tests/fixtures/mini.tmj`` is a tiny valid map (6x5). Each bad-map case
copies it into a temp ``maps/`` dir (with ``tilesets`` linked to the repo's),
breaks one thing and expects the matching rule to fail. The three real maps
must pass; map-specific rules are checked by breaking copies of them.
"""

from __future__ import annotations

import copy
import json
from collections.abc import Callable
from pathlib import Path

import pytest
from PIL import Image

from loft_art import cli
from loft_art.maps import validate as v
from loft_art.maps.render import render_map
from loft_art.maps.tmj import load_map

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[2]
MAPS = REPO / "maps"
MINI = json.loads((HERE / "fixtures" / "mini.tmj").read_text())
REAL = ("hall-1f", "floor-template", "studio")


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
    return {e.rule for e in v.validate_file(path)}


# --- the good fixture and the real maps pass -------------------------------------------


def test_mini_fixture_is_valid(tmp_path):
    assert v.validate_file(write_map(tmp_path, MINI)) == []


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
    d["tilesets"][3] = {"firstgid": 83, "name": "studio", "tiles": []}


def wrong_tile_size(d):
    d["tilewidth"] = 16


def infinite_map(d):
    d["infinite"] = True


def short_layer_data(d):
    layer(d, "floor")["data"] = layer(d, "floor")["data"][:-1]


BAD_CASES = {
    "no_spawn": (no_spawn, "spawn"),
    "spawn_on_wall": (spawn_on_wall, "spawn"),
    "door_bad_target": (door_bad_target, "doors"),
    "door_missing_target": (door_missing_target, "properties"),
    "door_on_wall": (door_on_wall, "doors"),
    "seat_bad_facing": (seat_bad_facing, "seats"),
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
}


@pytest.mark.parametrize("case", sorted(BAD_CASES))
def test_rule_fails_on_bad_map(tmp_path, case):
    mutate, rule = BAD_CASES[case]
    bad = copy.deepcopy(MINI)
    mutate(bad)
    assert rule in rules_failing(write_map(tmp_path, bad))


def test_every_rule_has_a_failing_case():
    covered = {rule for _, rule in BAD_CASES.values()} | {"required", "size"}
    assert covered >= {r.name for r in v.RULES}


def test_thin_wall_blocks_the_step_but_not_the_cells(tmp_path):
    d = copy.deepcopy(MINI)
    thin_wall_splits_map(d)
    m = load_map(write_map(tmp_path, d))
    grid = v.WalkGrid.from_map(m)
    assert grid.walkable((3, 3)) and grid.walkable((2, 3))
    assert not grid.can_step((2, 3), (3, 3))
    assert grid.can_step((3, 3), (3, 4))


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
}


@pytest.mark.parametrize("case", sorted(REQUIRED_CASES))
def test_required_objects_per_map(tmp_path, case):
    name, mutate = REQUIRED_CASES[case]
    d = real(name)
    mutate(d)
    assert "required" in rules_failing(write_map(tmp_path, d, name))


@pytest.mark.parametrize("name", REAL)
def test_map_size_matches_design(tmp_path, name):
    d = real(name)
    d["width"] += 1
    for lyr in d["layers"]:
        if lyr["type"] == "tilelayer":
            lyr["width"] += 1
            w = lyr["width"]
            rows = [[*lyr["data"][i : i + w - 1], 0] for i in range(0, len(lyr["data"]), w - 1)]
            lyr["data"] = [g for row in rows for g in row]
    assert "size" in rules_failing(write_map(tmp_path, d, name))


def test_real_map_sizes():
    sizes = {
        n: (load_map(MAPS / f"{n}.tmj").width, load_map(MAPS / f"{n}.tmj").height) for n in REAL
    }
    assert sizes == {"hall-1f": (12, 7), "floor-template": (15, 7), "studio": (8, 7)}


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
    plant_gid = 56 + 24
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


def test_render_map_cli_writes_only_the_given_path(tmp_path):
    path = write_map(tmp_path, MINI)
    out = tmp_path / "out" / "mini.png"
    assert cli.main(["render-map", str(path), str(out), "--scale", "2", "--debug"]) == 0
    assert png(out).size == (6 * 64, 5 * 64)
    assert sorted(p.name for p in out.parent.iterdir()) == ["mini.png"]
