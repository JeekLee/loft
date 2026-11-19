"""#612 door art, wall clearance and unchanged interaction geometry."""

import hashlib
import json
from pathlib import Path

import pytest

from loft_art.maps.tmj import load_map
from loft_art.maps.validate import validate_file
from loft_art.props import exit_doors

REPO = Path(__file__).resolve().parents[3]
DESIGNS = ("default", "listening", "recording", "vinyl", "live")


@pytest.mark.parametrize("design", DESIGNS)
def test_real_exit_is_unique_valid_and_preserves_other_object_layers(design):
    stem = "studio" if design == "default" else f"studio-{design}"
    path = REPO / "maps" / f"{stem}.tmj"
    assert validate_file(path) == []
    m = load_map(path)
    doors = [o for o in m.objects if o.gid and m.tile(o.gid).name.endswith("-exit-door")]
    assert len(doors) == 1
    door = doors[0]
    assert m.tile(door.gid).name == f"{design}-exit-door"
    assert (door.x, door.y, door.width, door.height) == (m.of_type("door")[0].x, 64, 32, 64)
    assert not any(o.gid and m.tile(o.gid).name == "glass-door" for o in m.objects)
    baseline = json.loads(
        (Path(__file__).parent / "fixtures/pre-612-object-layers.json").read_text()
    )
    assert {
        layer["name"]: hashlib.sha256(json.dumps(layer, sort_keys=True).encode()).hexdigest()
        for layer in m.layers
        if layer["type"] == "objectgroup" and layer["name"] != "props"
    } == baseline[stem]


@pytest.mark.parametrize(
    "offset, fails", [(0, False), (1, True), (63, True), (64, True), (96, False)]
)
def test_wall_overlap_fixture_rejects_intersection_but_allows_touching(tmp_path, offset, fails):
    raw = json.loads((REPO / "maps/studio-vinyl.tmj").read_text())
    (tmp_path / "tilesets").symlink_to(REPO / "maps/tilesets", target_is_directory=True)
    plate = next(
        o
        for layer in raw["layers"]
        if layer["name"] == "props"
        for o in layer["objects"]
        if o["name"] == "framed-record-plate"
    )
    plate["x"] += offset
    path = tmp_path / "studio-vinyl.tmj"
    path.write_text(json.dumps(raw))
    findings = [f for f in validate_file(path) if f.rule == "exit-door-clearance"]
    assert bool(findings) == fails


def test_vinyl_record_plate_replaces_only_the_overlapping_shelf():
    m = load_map(REPO / "maps/studio-vinyl.tmj")
    plate = next(o for o in m.objects if o.gid and m.tile(o.gid).name == "framed-record-plate")
    assert plate.rect() == (224, 0, 288, 64)
    assert [o.x for o in m.objects if o.gid and m.tile(o.gid).name == "record-wall"] == [128]


def test_native_art_keeps_approved_design_signatures():
    assert exit_doors.door_default().get(6, 10) == "EXIT_GLASS_LIGHT"
    assert exit_doors.door_listening().get(23, 35) == "EXIT_BRASS_LIGHT"
    assert exit_doors.door_recording().get(11, 3) == "SKIN_1"
    assert exit_doors.door_recording().get(14, 18) == "GLASS_2"
    assert exit_doors.door_vinyl().get(13, 16) == "AMBER"
    assert exit_doors.door_vinyl().get(5, 58) == "EXIT_BRASS"
    assert exit_doors.door_live().get(6, 37) == "GREY_10"
    assert exit_doors.records_plate().size == (64, 64)
